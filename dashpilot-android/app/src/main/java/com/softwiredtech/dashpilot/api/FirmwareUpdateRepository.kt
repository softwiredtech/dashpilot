package com.softwiredtech.dashpilot.api

import android.util.Log
import com.google.gson.Gson
import com.softwiredtech.dashpilot.datamodel.dash.CarModel
import com.softwiredtech.dashpilot.util.SemVer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * A single firmware release as described by the update manifest hosted on the
 * server. Only [version] and [url] are required; the rest are optional.
 */
data class FirmwareManifest(
    val version: String,
    val url: String,
    val sha256: String? = null,
    val notes: String? = null,
    val minAppVersion: String? = null
)

enum class ReleaseTrack {
    PROD, DEV;

    // The version string names the track and variant (see tools/publish_ota.sh
    // in the firmware repo): "0.3.3", "0.3.3-dev.<commit>", either with "+listen-only".
    fun offers(manifestVersion: String, installed: String, listenOnly: Boolean): Boolean {
        if (manifestVersion == installed) return false
        if (this == DEV) return true
        val onSelection = !installed.substringBefore('+').contains("-dev") &&
            installed.endsWith("+listen-only") == listenOnly
        return !onSelection || SemVer.isNewer(manifestVersion, installed)
    }
}

/**
 * Fetches the firmware update manifest and downloads firmware binaries.
 *
 * Each car has its own manifest ([manifestUrl]). The manifest must be a JSON
 * object of the shape:
 *
 *   {
 *     "version": "1.2.3",
 *     "url": "https://.../dashkit-1.2.3.bin",
 *     "sha256": "<optional hex digest of the .bin>",
 *     "notes": "<optional human-readable release notes>",
 *     "minAppVersion": "<optional minimum DashPilot app version>"
 *   }
 */
object FirmwareUpdateRepository {
    private const val TAG = "FirmwareUpdateRepo"

    // Folders and tokens must match tools/publish_ota.sh in the firmware repo.
    // Legacy prod keeps the original folder older apps read.
    fun manifestUrl(
        model: CarModel,
        track: ReleaseTrack = ReleaseTrack.PROD,
        listenOnly: Boolean = false
    ): String {
        val folder = when (track) {
            ReleaseTrack.PROD -> when (model) {
                CarModel.TESLA_LEGACY -> "dashkit"
                CarModel.TESLA_JUNIPER -> "dashkit-juniper"
            }
            ReleaseTrack.DEV -> when (model) {
                CarModel.TESLA_LEGACY -> "dev"
                CarModel.TESLA_JUNIPER -> "dev-juniper"
            }
        }
        val token = when (track) {
            ReleaseTrack.PROD -> "68bcc03a-3951-454d-8f35-f5ab06c0ed0a"
            ReleaseTrack.DEV -> "e5f55d13-c79e-46de-ba0b-e2585351a34e"
        }
        val file = if (listenOnly) "manifest-readonly.json" else "manifest.json"
        return "https://firebasestorage.googleapis.com/v0/b/dashkit-connect.firebasestorage.app/o/" +
            "$folder%2F$file?alt=media&token=$token"
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val gson = Gson()

    /** Download and parse [model]'s update manifest. Returns null on any failure. */
    suspend fun fetchManifest(
        model: CarModel,
        track: ReleaseTrack = ReleaseTrack.PROD,
        listenOnly: Boolean = false
    ): FirmwareManifest? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(manifestUrl(model, track, listenOnly)).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e(TAG, "Manifest fetch failed: HTTP ${response.code}")
                    return@withContext null
                }
                val body = response.body?.string() ?: return@withContext null
                gson.fromJson(body, FirmwareManifest::class.java)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Manifest fetch error: ${e.message}")
            null
        }
    }

    /**
     * Download the firmware binary at [url], reporting fractional progress
     * (0f..1f) via [onProgress] when the content length is known. Throws on
     * failure so the caller can surface an error.
     */
    suspend fun downloadBinary(
        url: String,
        onProgress: (Float) -> Unit = {}
    ): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Download failed: HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty response body")
            val total = body.contentLength()
            val source = body.byteStream()
            val out = ByteArrayOutputStream(if (total > 0) total.toInt() else 64 * 1024)
            val buffer = ByteArray(16 * 1024)
            var read: Int
            var downloaded = 0L
            while (source.read(buffer).also { read = it } != -1) {
                out.write(buffer, 0, read)
                downloaded += read
                if (total > 0) onProgress(downloaded.toFloat() / total.toFloat())
            }
            out.toByteArray()
        }
    }
}
