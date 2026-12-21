package com.softwiredtech.dashpilot.ble

import android.bluetooth.BluetoothGatt
import android.content.Context
import android.util.Log
import com.softwiredtech.dashpilot.api.FirmwareManifest
import com.softwiredtech.dashpilot.api.FirmwareUpdateRepository
import com.softwiredtech.dashpilot.datamodel.dash.getCarModel
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.util.SemVer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.security.MessageDigest
import com.softwiredtech.dashpilot.R

/**
 * Orchestrates the end-to-end firmware update flow:
 *  1. read the installed version over BLE (CADA0005),
 *  2. fetch the release manifest from the server,
 *  3. SemVer-compare to decide if an update is available,
 *  4. download the binary (with progress),
 *  5. hand the bytes to the existing [DashKitOtaUpdate] BLE upload path.
 *
 * A single instance should be created per connected [DashKitBleManager] and
 * disposed when the screen leaves composition.
 */
class FirmwareUpdateManager(
    private val manager: DashKitBleManager
) {
    companion object {
        private const val TAG = "FwUpdateManager"
        private const val PREFS = "dashkit_firmware"
        private const val KEY_LOCAL = "local_firmware_installed"
        private const val ESP_IMAGE_MAGIC: Byte = 0xE9.toByte()
    }

    sealed class Check {
        object Idle : Check()
        object Checking : Check()
        object UpToDate : Check()
        data class Available(val manifest: FirmwareManifest) : Check()
        data class Error(val message: String) : Check()
    }

    private val ota = DashKitOtaUpdate(manager)
    private val versionReader = DashKitFirmwareVersion(manager)

    val otaState: StateFlow<OtaState> = ota.state
    val installedVersion: StateFlow<String?> = versionReader.version

    private val _check = MutableStateFlow<Check>(Check.Idle)
    val check: StateFlow<Check> = _check

    private val _downloadProgress = MutableStateFlow<Float?>(null)
    val downloadProgress: StateFlow<Float?> = _downloadProgress

    private val prefs = manager.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _localFirmware = MutableStateFlow(prefs.getBoolean(KEY_LOCAL, false))
    val localFirmware: StateFlow<Boolean> = _localFirmware
    private var uploadingLocal = false

    // Owns the download so it outlives the settings screen and Cancel Update
    // can stop it.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var installJob: Job? = null

    init {
        ota.onUploaded = {
            _localFirmware.value = uploadingLocal
            prefs.edit().putBoolean(KEY_LOCAL, uploadingLocal).apply()
        }
    }

    /** Begin reading the installed firmware version over BLE. */
    fun start() {
        versionReader.read()
    }

    /**
     * Fetch the manifest and compare with the installed version. Reads the
     * installed version first (waiting briefly if it hasn't arrived yet).
     */
    suspend fun checkForUpdate() {
        _check.value = Check.Checking
        val manifest = FirmwareUpdateRepository.fetchManifest(getCarModel(manager.context))
        if (manifest == null) {
            _check.value = Check.Error(manager.context.getString(R.string.fw_error_unreachable))
            return
        }
        val current = installedVersion.value ?: versionReader.await()
        if (current == null) {
            Log.w(TAG, "Installed version unknown; offering update anyway")
            _check.value = Check.Available(manifest)
            return
        }
        _check.value = if (_localFirmware.value || SemVer.isNewer(manifest.version, current)) {
            Check.Available(manifest)
        } else {
            Check.UpToDate
        }
    }

    /**
     * Download the firmware described by [manifest], verify its SHA-256 if the
     * manifest provides one, then start the BLE upload. Progress is reported
     * via [downloadProgress] during download and [otaState] during upload.
     * [cancel] stops the download too.
     */
    fun install(manifest: FirmwareManifest) {
        val session = installSession() ?: return
        _downloadProgress.value = 0f
        installJob = scope.launch { download(manifest, session) }
    }

    private fun installSession(): BluetoothGatt? {
        if (!scope.isActive || installJob != null || otaState.value != OtaState.Idle) return null
        return ota.installSession()
    }

    private suspend fun download(manifest: FirmwareManifest, session: BluetoothGatt) {
        val job = currentCoroutineContext().job
        try {
            val bytes = FirmwareUpdateRepository.downloadBinary(manifest.url) { progress ->
                // OkHttp can deliver a final callback after the next download starts.
                scope.launch {
                    if (installJob === job && job.isActive) _downloadProgress.value = progress
                }
            }
            job.ensureActive()

            val expected = manifest.sha256?.trim()?.lowercase()
            if (!expected.isNullOrEmpty()) {
                val actual = sha256Hex(bytes)
                if (actual != expected) {
                    Log.e(TAG, "SHA-256 mismatch: expected $expected, got $actual")
                    _check.value = Check.Error(manager.context.getString(R.string.fw_error_integrity))
                    return
                }
            }
            uploadingLocal = false
            ota.start(bytes, session)
        } catch (e: CancellationException) {
            // Cancel Update stops the download on purpose: nothing to report.
            throw e
        } catch (e: Exception) {
            job.ensureActive()
            Log.e(TAG, "Download failed", e)
            _check.value = Check.Error(manager.context.getString(R.string.fw_error_download_failed))
        } finally {
            if (installJob === job) {
                installJob = null
                _downloadProgress.value = null
            }
        }
    }

    /** Return a file error only if the selected image is invalid. */
    fun installLocal(bytes: ByteArray): Int? {
        val session = installSession() ?: return null
        if (bytes.firstOrNull() != ESP_IMAGE_MAGIC) return R.string.fw_error_not_firmware
        uploadingLocal = true
        ota.start(bytes, session)
        return null
    }

    fun cancel() {
        cancelDownload()
        ota.cancel()
    }

    private fun cancelDownload() {
        installJob?.cancel()
        installJob = null
        _downloadProgress.value = null
    }

    fun dismissError() = ota.dismissError()

    fun dispose() {
        cancelDownload()
        scope.cancel()
        ota.dispose()
        versionReader.dispose()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
