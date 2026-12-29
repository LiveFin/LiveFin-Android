package com.livefin.android.data.storage

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.livefin.android.data.model.DownloadQuality
import com.livefin.android.data.model.DownloadedMediaItem
import com.livefin.android.data.model.ScheduledReminderRecord
import com.livefin.android.data.model.StreamingQuality
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredCredentials(
    val serverUrl: String,
    val username: String,
    val accessToken: String,
    val userId: String
)

/**
 * Device-isolated secure credential & preference store matching LiveFin iOS KeychainHelper.
 * Uses Android Keystore AES-256-GCM to encrypt session credentials on-device without backup.
 */
class SecureStorage(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("livefin_secure_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val deviceId: String by lazy {
        prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_DEVICE_ID, it).apply()
        }
    }

    val deviceName: String
        get() = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Android Device" }

    fun saveCredentials(creds: StoredCredentials) {
        val prefix = "${deviceId}_"
        prefs.edit()
            .putString("${prefix}server", encrypt(creds.serverUrl))
            .putString("${prefix}username", encrypt(creds.username))
            .putString("${prefix}token", encrypt(creds.accessToken))
            .putString("${prefix}userId", encrypt(creds.userId))
            .apply()
    }

    fun loadCredentials(): StoredCredentials? {
        val prefix = "${deviceId}_"
        val server = prefs.getString("${prefix}server", null)?.let(::decrypt) ?: return null
        val username = prefs.getString("${prefix}username", null)?.let(::decrypt) ?: ""
        val token = prefs.getString("${prefix}token", null)?.let(::decrypt) ?: return null
        val userId = prefs.getString("${prefix}userId", null)?.let(::decrypt) ?: return null
        if (server.isBlank() || token.isBlank() || userId.isBlank()) return null
        return StoredCredentials(server, username, token, userId)
    }

    fun loadPrimaryServerUrl(): String? {
        val prefix = "${deviceId}_"
        return prefs.getString("${prefix}server", null)?.let(::decrypt)
    }

    fun clearCredentials() {
        val prefix = "${deviceId}_"
        prefs.edit()
            .remove("${prefix}server")
            .remove("${prefix}username")
            .remove("${prefix}token")
            .remove("${prefix}userId")
            .apply()
    }

    fun getRecentServers(): List<String> {
        val raw = prefs.getString(KEY_RECENT_SERVERS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    fun addRecentServer(url: String) {
        val normalized = url.trim().trimEnd('/')
        if (normalized.isBlank()) return
        val updated = (listOf(normalized) + getRecentServers().filterNot { it.equals(normalized, true) })
            .take(5)
        prefs.edit()
            .putString(KEY_RECENT_SERVERS, json.encodeToString(updated))
            .putString(KEY_LAST_USED_SERVER, normalized)
            .apply()
    }

    fun removeRecentServer(url: String) {
        val updated = getRecentServers().filterNot { it.equals(url, true) }
        prefs.edit().putString(KEY_RECENT_SERVERS, json.encodeToString(updated)).apply()
    }

    fun getLastUsedServer(): String = prefs.getString(KEY_LAST_USED_SERVER, "") ?: ""

    var streamingQuality: StreamingQuality
        get() = StreamingQuality.fromLabel(prefs.getString(KEY_STREAMING_QUALITY, null))
        set(value) { prefs.edit().putString(KEY_STREAMING_QUALITY, value.label).apply() }

    var downloadQuality: DownloadQuality
        get() = DownloadQuality.fromLabel(prefs.getString(KEY_DOWNLOAD_QUALITY, null))
        set(value) { prefs.edit().putString(KEY_DOWNLOAD_QUALITY, value.label).apply() }

    var alternativeServerUrl: String
        get() = prefs.getString(KEY_ALT_SERVER_URL, "") ?: ""
        set(value) { prefs.edit().putString(KEY_ALT_SERVER_URL, value.trim()).apply() }

    var lastWatchedChannelId: String?
        get() = prefs.getString(KEY_LAST_CHANNEL_ID, null)
        set(value) { prefs.edit().putString(KEY_LAST_CHANNEL_ID, value).apply() }

    var activeAppIconKey: String
        get() = prefs.getString(KEY_APP_ICON, "default") ?: "default"
        set(value) { prefs.edit().putString(KEY_APP_ICON, value).apply() }

    fun loadDownloads(): List<DownloadedMediaItem> {
        val raw = prefs.getString(KEY_DOWNLOADS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<DownloadedMediaItem>>(raw) }
            .getOrDefault(emptyList())
            .filter { File(it.filePath).exists() }
    }

    fun saveDownloads(items: List<DownloadedMediaItem>) {
        prefs.edit().putString(KEY_DOWNLOADS, json.encodeToString(items)).apply()
    }

    fun loadReminders(): List<ScheduledReminderRecord> {
        val raw = prefs.getString(KEY_REMINDERS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ScheduledReminderRecord>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveReminders(items: List<ScheduledReminderRecord>) {
        prefs.edit().putString(KEY_REMINDERS, json.encodeToString(items)).apply()
    }

    fun downloadsDirectory(): File =
        File(context.filesDir, "downloads").apply { if (!exists()) mkdirs() }

    fun guideCacheDirectory(): File =
        File(context.cacheDir, "GuideCache").apply { if (!exists()) mkdirs() }

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        }
    }.getOrNull()

    private fun encrypt(plain: String): String {
        val key = getOrCreateKey() ?: return "raw:${Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)}"
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            "enc:${Base64.encodeToString(combined, Base64.NO_WRAP)}"
        }.getOrElse {
            "raw:${Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)}"
        }
    }

    private fun decrypt(encoded: String): String? {
        if (encoded.startsWith("raw:")) {
            return runCatching {
                String(Base64.decode(encoded.removePrefix("raw:"), Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrNull()
        }
        val payload = encoded.removePrefix("enc:")
        val key = getOrCreateKey() ?: return null
        return runCatching {
            val combined = Base64.decode(payload, Base64.NO_WRAP)
            val ivLen = combined[0].toInt() and 0xFF
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "livefin_credentials_aes_key"
        private const val KEY_DEVICE_ID = "livefin_device_id"
        private const val KEY_RECENT_SERVERS = "recentServers"
        private const val KEY_LAST_USED_SERVER = "lastUsedServer"
        private const val KEY_STREAMING_QUALITY = "streamingQuality"
        private const val KEY_DOWNLOAD_QUALITY = "downloadQuality"
        private const val KEY_ALT_SERVER_URL = "alternativeServerURL"
        private const val KEY_LAST_CHANNEL_ID = "lastWatchedChannelId"
        private const val KEY_APP_ICON = "activeAppIcon"
        private const val KEY_DOWNLOADS = "offlineDownloads"
        private const val KEY_REMINDERS = "scheduledReminders"
    }
}
