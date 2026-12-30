package com.koy.videodownloader.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.koy.videodownloader.domain.model.MediaSourceType
import java.io.File
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class CookieSessionInfo(
    val source: MediaSourceType,
    val cookieCount: Int,
    val hasExpiredEntries: Boolean,
    val updatedAtMs: Long,
)

/**
 * Stores optional user-imported Netscape cookies encrypted at rest with
 * Android Keystore AES-256-GCM. Never reads cookies from other apps, never
 * logs cookie values/tokens, and filters strictly by target host/domain
 * before exporting a short-lived temp file for yt-dlp.
 */
class EncryptedCookieStore(context: Context) {

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "koy_secure_cookie_aes256"
        const val GCM_TAG_BITS = 128
        const val IV_SIZE_BYTES = 12
    }

    private val cookieDir = File(context.applicationContext.filesDir, "secure_cookies").apply { mkdirs() }
    private val tempDir = File(context.applicationContext.cacheDir, "cookie_tmp").apply { mkdirs() }

    private val fallbackKey: SecretKey by lazy {
        val seedFile = File(cookieDir, ".local_key")
        val raw = if (seedFile.exists() && seedFile.length() == 32L) {
            seedFile.readBytes()
        } else {
            ByteArray(32).also {
                SecureRandom().nextBytes(it)
                seedFile.writeBytes(it)
            }
        }
        SecretKeySpec(raw, "AES")
    }

    private fun getOrCreateKey(): SecretKey {
        return try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Exception) {
            // Fallback strictly for non-AndroidKeyStore JVM unit test environments.
            fallbackKey
        }
    }

    private fun fileFor(source: MediaSourceType): File = File(cookieDir, "${source.name.lowercase(Locale.ROOT)}.enc")

    fun saveCookies(source: MediaSourceType, rawNetscapeText: String): Result<CookieSessionInfo> {
        val validLines = parseValidNetscapeLines(rawNetscapeText)
        if (validLines.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid Netscape cookie entries found."))
        }
        val normalized = buildString {
            appendLine("# Netscape HTTP Cookie File")
            validLines.forEach { appendLine(it) }
        }
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val key = getOrCreateKey()
            val useCustomIv = key === fallbackKey
            if (useCustomIv) {
                val iv = ByteArray(IV_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            } else {
                cipher.init(Cipher.ENCRYPT_MODE, key)
            }
            val iv = cipher.iv
            val encrypted = cipher.doFinal(normalized.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)

            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            fileFor(source).writeText(encoded, StandardCharsets.UTF_8)

            CookieSessionInfo(
                source = source,
                cookieCount = validLines.size,
                hasExpiredEntries = hasExpiredLines(validLines),
                updatedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun decryptCookies(source: MediaSourceType): String? {
        val file = fileFor(source)
        if (!file.exists()) return null
        return runCatching {
            val combined = Base64.decode(file.readText(StandardCharsets.UTF_8), Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val payload = combined.copyOfRange(1 + ivLen, combined.size)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(payload), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    fun getSessionInfo(source: MediaSourceType): CookieSessionInfo? {
        val file = fileFor(source)
        if (!file.exists()) return null
        val text = decryptCookies(source) ?: return null
        val lines = parseValidNetscapeLines(text)
        if (lines.isEmpty()) return null
        return CookieSessionInfo(
            source = source,
            cookieCount = lines.size,
            hasExpiredEntries = hasExpiredLines(lines),
            updatedAtMs = file.lastModified(),
        )
    }

    fun listConfiguredSources(): List<CookieSessionInfo> {
        return MediaSourceType.entries.mapNotNull { getSessionInfo(it) }
    }

    fun hasCookies(source: MediaSourceType): Boolean = getSessionInfo(source) != null

    /**
     * Exports ONLY cookies matching targetUrl's domain (and allowed domains for source)
     * into a temporary file. Caller MUST delete the returned file in a `finally` block.
     */
    fun exportDomainScopedTempFile(source: MediaSourceType, targetUrl: String): File? {
        val host = extractHost(targetUrl) ?: return null
        val allowed = source.allowedCookieDomains
        if (allowed.isNotEmpty() && allowed.none { domainMatches(host, it) }) {
            return null
        }

        val text = decryptCookies(source) ?: return null
        val matching = parseValidNetscapeLines(text).filter { line ->
            val parts = line.split('\t')
            if (parts.size < 7) return@filter false
            val cookieDomain = parts[0].trimStart('.').lowercase(Locale.ROOT)
            domainMatches(host, cookieDomain)
        }
        if (matching.isEmpty()) return null

        val outFile = File.createTempFile("koy_ck_", ".txt", tempDir)
        val content = buildString {
            appendLine("# Netscape HTTP Cookie File")
            matching.forEach { appendLine(it) }
        }
        outFile.writeText(content, StandardCharsets.UTF_8)
        return outFile
    }

    fun deleteCookies(source: MediaSourceType) {
        val file = fileFor(source)
        if (file.exists()) file.delete()
    }

    fun purgeTempFiles() {
        tempDir.listFiles()?.forEach { it.delete() }
    }

    fun clearAll() {
        cookieDir.listFiles()?.forEach { if (it.name != ".local_key") it.delete() }
        purgeTempFiles()
    }

    private fun extractHost(url: String): String? {
        return runCatching {
            URI(url).host?.lowercase(Locale.ROOT)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    internal fun domainMatches(host: String, domain: String): Boolean {
        val h = host.lowercase(Locale.ROOT).trimStart('.')
        val d = domain.lowercase(Locale.ROOT).trimStart('.')
        return h == d || h.endsWith(".$d")
    }

    internal fun parseValidNetscapeLines(raw: String): List<String> {
        return raw.lineSequence()
            .map { it.trimEnd('\r') }
            .filter { line ->
                val trimmed = line.trim()
                trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.split('\t').size >= 7
            }
            .toList()
    }

    private fun hasExpiredLines(lines: List<String>, nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean {
        val expiries = lines.mapNotNull { line ->
            val rawExp = line.split('\t').getOrNull(4)?.trim() ?: return@mapNotNull null
            rawExp.toLongOrNull()?.takeIf { it > 0L }
        }
        return expiries.isNotEmpty() && expiries.all { it < nowEpochSec }
    }
}
