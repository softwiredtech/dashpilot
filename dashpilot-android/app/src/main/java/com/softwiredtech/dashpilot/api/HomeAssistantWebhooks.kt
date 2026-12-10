package com.softwiredtech.dashpilot.api

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.KeyStore
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Home Assistant webhooks for multi-finger taps. The URL is a secret: https only, encrypted, never logged. */
object HomeAssistantWebhooks {
    const val CONTROL_PREFIX = "ha:"

    private const val TAG = "HAWebhook"
    private const val PREFS = "ha_webhooks"
    private const val KEY_IDS = "ids"
    private const val KEY_ALIAS = "dashpilot_ha_webhooks"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val MAX_LABEL = 40

    data class Hook(val id: String, val label: String, val maskedUrl: String)

    sealed class Result {
        data class Sent(val code: Int) : Result()
        data class HttpError(val code: Int) : Result()
        data class Failed(val reason: String) : Result()
        object NotSet : Result()
    }

    fun controlId(hookId: String) = CONTROL_PREFIX + hookId
    fun hookIdOf(controlId: String?): String? =
        controlId?.takeIf { it.startsWith(CONTROL_PREFIX) }?.removePrefix(CONTROL_PREFIX)?.takeIf { it.isNotEmpty() }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)   // a redirect could send the secret to another host
            .retryOnConnectionFailure(false)
            .build()
    }

    fun validate(raw: String): HttpUrl? {
        val url = raw.trim().toHttpUrlOrNull() ?: return null
        if (!url.isHttps) return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.query != null || url.fragment != null) return null
        val segments = url.pathSegments
        if (segments.size != 3 || segments[0] != "api" || segments[1] != "webhook") return null
        if (segments[2].isBlank()) return null
        return url
    }

    /** Masked URL for display. */
    fun mask(url: HttpUrl): String {
        val id = url.pathSegments[2]
        val tail = if (id.length > 8) id.takeLast(4) else ""
        val port = if (url.port != 443) ":${url.port}" else ""
        return "https://${url.host}$port/api/webhook/••••$tail"
    }

    /** Saved hooks, oldest first; one whose URL can't be decrypted is listed as not set. */
    fun list(context: Context): List<Hook> {
        val p = prefs(context)
        return ids(context).map { id ->
            Hook(id, p.getString(labelKey(id), null).orEmpty(), load(context, id)?.let(::mask).orEmpty())
        }
    }

    /** The new hook's id, or null if [url] is invalid or encryption failed. */
    fun add(context: Context, label: String, url: String): String? {
        val sealed = seal(url) ?: return null
        val id = newId(context)
        prefs(context).edit()
            .putString(urlKey(id), sealed)
            .putString(labelKey(id), label.trim().take(MAX_LABEL))
            .putString(KEY_IDS, (ids(context) + id).joinToString(","))
            .apply()
        return id
    }

    /** A blank [url] keeps the stored one. */
    fun update(context: Context, id: String, label: String, url: String): Boolean {
        if (id !in ids(context)) return false
        val edit = prefs(context).edit().putString(labelKey(id), label.trim().take(MAX_LABEL))
        if (url.isNotBlank()) {
            val sealed = seal(url) ?: return false
            edit.putString(urlKey(id), sealed)
        }
        edit.apply()
        return true
    }

    fun delete(context: Context, id: String) {
        prefs(context).edit()
            .remove(urlKey(id))
            .remove(labelKey(id))
            .putString(KEY_IDS, (ids(context) - id).joinToString(","))
            .apply()
    }

    /** One POST to the hook, no retries. */
    suspend fun fire(context: Context, id: String, fingers: Int?): Result = withContext(Dispatchers.IO) {
        val url = load(context, id) ?: return@withContext Result.NotSet
        val json = if (fingers != null) """{"source":"dashpilot","fingers":$fingers}"""
        else """{"source":"dashpilot","test":true}"""
        val request = Request.Builder().url(url).post(json.toRequestBody("application/json".toMediaType())).build()
        try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) Result.Sent(response.code) else Result.HttpError(response.code)
            }
        } catch (e: Exception) {
            // Never log the URL: it is the secret.
            Log.w(TAG, "webhook call failed: ${e.javaClass.simpleName}")
            Result.Failed(e.javaClass.simpleName)
        }
    }

    private fun seal(url: String): String? {
        val valid = validate(url) ?: return null
        return try {
            encrypt(valid.toString())
        } catch (e: Exception) {
            Log.w(TAG, "encrypt failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun load(context: Context, id: String): HttpUrl? {
        val sealed = prefs(context).getString(urlKey(id), null) ?: return null
        val plain = try {
            decrypt(sealed)
        } catch (e: Exception) {
            // Keystore key invalidated or missing: not set.
            Log.w(TAG, "decrypt failed: ${e.javaClass.simpleName}")
            return null
        }
        return validate(plain)
    }

    private fun ids(context: Context): List<String> =
        prefs(context).getString(KEY_IDS, null).orEmpty().split(',').filter { it.isNotBlank() }

    private fun newId(context: Context): String {
        val existing = ids(context).toSet()
        val random = SecureRandom()
        while (true) {
            val id = "%08x".format(random.nextInt())
            if (id !in existing) return id
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun urlKey(id: String) = "hook_url_$id"
    private fun labelKey(id: String) = "hook_label_$id"

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + sealed, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        require(bytes.size > GCM_IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(),
            GCMParameterSpec(GCM_TAG_BITS, bytes, 0, GCM_IV_BYTES)
        )
        val plain = cipher.doFinal(bytes, GCM_IV_BYTES, bytes.size - GCM_IV_BYTES)
        return String(plain, Charsets.UTF_8)
    }
}
