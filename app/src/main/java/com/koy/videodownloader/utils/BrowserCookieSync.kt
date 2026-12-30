package com.koy.videodownloader.utils

import android.webkit.CookieManager
import com.koy.videodownloader.domain.model.MediaSourceType
import com.koy.videodownloader.security.CookieSessionInfo
import com.koy.videodownloader.security.EncryptedCookieStore

/**
 * Syncs cookies strictly from Koy's OWN in-app WebView CookieManager into EncryptedCookieStore
 * when the user explicitly taps "Save Browser Login" / "Sync Session".
 * Never reads cookies or credentials from any other app.
 */
object BrowserCookieSync {

    const val YOUTUBE_HOME_URL = "https://m.youtube.com"
    const val YOUTUBE_SIGN_IN_URL =
        "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F"

    private val AUTH_COOKIE_NAMES = setOf("SID", "SAPISID", "__Secure-3PSID", "__Secure-1PSID", "HSID")

    /**
     * Converts a raw HTTP Cookie header string ("name=value; name2=value2") into
     * Netscape cookie file lines accepted by EncryptedCookieStore & yt-dlp.
     */
    fun convertHeaderToNetscape(
        cookieHeader: String?,
        domain: String,
        expiryEpochSec: Long = (System.currentTimeMillis() / 1000L) + 60L * 60L * 24L * 30L,
    ): String {
        val raw = cookieHeader?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val normalizedDomain = if (domain.startsWith('.')) domain else ".$domain"
        return buildString {
            raw.split(';').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@forEach
                val name = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (name.isEmpty() || value.isEmpty()) return@forEach
                val secure = if (name.startsWith("__Secure-") || name.startsWith("__Host-")) "TRUE" else "TRUE"
                appendLine("$normalizedDomain\tTRUE\t/\t$secure\t$expiryEpochSec\t$name\t$value")
            }
        }
    }

    fun hasYouTubeBrowserSession(): Boolean {
        val header = runCatching {
            CookieManager.getInstance().getCookie("https://www.youtube.com")
                ?: CookieManager.getInstance().getCookie("https://m.youtube.com")
        }.getOrNull().orEmpty()
        if (header.isBlank()) return false
        val names = header.split(';')
            .mapNotNull { it.substringBefore('=', "").trim().takeIf(String::isNotEmpty) }
            .toSet()
        return names.any { it in AUTH_COOKIE_NAMES }
    }

    fun syncYouTubeSessionFromBrowser(cookieStore: EncryptedCookieStore): Result<CookieSessionInfo> {
        val manager = runCatching { CookieManager.getInstance() }.getOrElse {
            return Result.failure(it)
        }
        runCatching { manager.flush() }
        val ytHeader = manager.getCookie("https://www.youtube.com").orEmpty()
        val mYtHeader = manager.getCookie("https://m.youtube.com").orEmpty()
        val mergedLines = buildString {
            append(convertHeaderToNetscape(ytHeader, ".youtube.com"))
            if (mYtHeader.isNotBlank() && mYtHeader != ytHeader) {
                append(convertHeaderToNetscape(mYtHeader, ".youtube.com"))
            }
        }
        if (mergedLines.isBlank()) {
            return Result.failure(IllegalStateException("No YouTube login cookies found yet. Sign in first in Koy Browser."))
        }
        return cookieStore.saveCookies(MediaSourceType.YOUTUBE, mergedLines)
    }

    fun syncCurrentDomainFromBrowser(url: String, cookieStore: EncryptedCookieStore): Result<CookieSessionInfo> {
        val low = url.lowercase()
        val (source, domain) = when {
            "youtube.com" in low || "youtu.be" in low || "accounts.google.com" in low ->
                return syncYouTubeSessionFromBrowser(cookieStore)
            "facebook.com" in low || "fb.watch" in low -> MediaSourceType.FACEBOOK to ".facebook.com"
            "tiktok.com" in low -> MediaSourceType.TIKTOK to ".tiktok.com"
            else -> {
                val host = runCatching { java.net.URI(url).host?.lowercase()?.trimStart('.') }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: return Result.failure(IllegalArgumentException("Open a valid website before syncing session cookies."))
                MediaSourceType.GENERIC to ".$host"
            }
        }
        val manager = CookieManager.getInstance()
        runCatching { manager.flush() }
        val header = manager.getCookie("https://${domain.trimStart('.')}").orEmpty()
        val netscape = convertHeaderToNetscape(header, domain)
        if (netscape.isBlank()) {
            return Result.failure(IllegalStateException("No login cookies found for ${source.displayName} yet."))
        }
        return cookieStore.saveCookies(source, netscape)
    }

    fun signOutYouTube(cookieStore: EncryptedCookieStore, onComplete: () -> Unit = {}) {
        cookieStore.deleteCookies(MediaSourceType.YOUTUBE)
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies {
                cm.flush()
                onComplete()
            }
        }.onFailure { onComplete() }
    }
}
