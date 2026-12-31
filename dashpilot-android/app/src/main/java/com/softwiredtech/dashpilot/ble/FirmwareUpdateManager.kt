package com.softwiredtech.dashpilot.ble

import android.content.Context
import android.util.Log
import com.softwiredtech.dashpilot.api.FirmwareManifest
import com.softwiredtech.dashpilot.api.FirmwareUpdateRepository
import com.softwiredtech.dashpilot.api.ReleaseTrack
import com.softwiredtech.dashpilot.datamodel.dash.getCarModel
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
        private const val KEY_TRACK = "release_track"
        private const val KEY_LISTEN_ONLY = "listen_only"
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

    private val _releaseTrack = MutableStateFlow(
        ReleaseTrack.entries.firstOrNull { it.name == prefs.getString(KEY_TRACK, null) } ?: ReleaseTrack.PROD
    )
    val releaseTrack: StateFlow<ReleaseTrack> = _releaseTrack
    private val _listenOnly = MutableStateFlow(prefs.getBoolean(KEY_LISTEN_ONLY, false))
    val listenOnly: StateFlow<Boolean> = _listenOnly

    private var checkGeneration = 0

    init {
        ota.onUploaded = {
            _localFirmware.value = uploadingLocal
            prefs.edit().putBoolean(KEY_LOCAL, uploadingLocal).apply()
        }
    }

    fun setReleaseTrack(track: ReleaseTrack) {
        _releaseTrack.value = track
        prefs.edit().putString(KEY_TRACK, track.name).apply()
    }

    fun setListenOnly(listenOnly: Boolean) {
        _listenOnly.value = listenOnly
        prefs.edit().putBoolean(KEY_LISTEN_ONLY, listenOnly).apply()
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
        val generation = ++checkGeneration
        val track = _releaseTrack.value
        val listenOnly = _listenOnly.value
        _check.value = Check.Checking
        val manifest = FirmwareUpdateRepository.fetchManifest(getCarModel(manager.context), track, listenOnly)
        if (generation != checkGeneration) return
        if (manifest == null) {
            _check.value = Check.Error(manager.context.getString(R.string.fw_error_unreachable))
            return
        }
        val current = installedVersion.value ?: versionReader.await()
        if (generation != checkGeneration) return
        if (current == null) {
            Log.w(TAG, "Installed version unknown; offering update anyway")
            _check.value = Check.Available(manifest)
            return
        }
        _check.value = if (_localFirmware.value || track.offers(manifest.version, current, listenOnly)) {
            Check.Available(manifest)
        } else {
            Check.UpToDate
        }
    }

    /**
     * Download the firmware described by [manifest], verify its SHA-256 if the
     * manifest provides one, then start the BLE upload. Progress is reported
     * via [downloadProgress] during download and [otaState] during upload.
     */
    suspend fun install(manifest: FirmwareManifest) {
        try {
            _downloadProgress.value = 0f
            val bytes = FirmwareUpdateRepository.downloadBinary(manifest.url) { p ->
                _downloadProgress.value = p
            }
            _downloadProgress.value = null

            val expected = manifest.sha256?.trim()?.lowercase()
            if (!expected.isNullOrEmpty()) {
                val actual = sha256Hex(bytes)
                if (actual != expected) {
                    _check.value = Check.Error(manager.context.getString(R.string.fw_error_integrity))
                    return
                }
            }
            uploadingLocal = false
            ota.start(bytes)
        } catch (e: Exception) {
            _downloadProgress.value = null
            _check.value = Check.Error(manager.context.getString(R.string.fw_error_download, e.message))
        }
    }

    fun installLocal(bytes: ByteArray): Boolean {
        if (bytes.firstOrNull() != ESP_IMAGE_MAGIC) return false
        uploadingLocal = true
        ota.start(bytes)
        return true
    }

    fun cancel() {
        ota.cancel()
        _downloadProgress.value = null
    }

    fun dispose() {
        ota.cancel()
        versionReader.dispose()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
