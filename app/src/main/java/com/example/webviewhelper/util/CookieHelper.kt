package com.example.webviewhelper.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.webkit.CookieManager

data class CookieEntry(
    val name: String,
    val value: String,
    val isLikelySessionOrToken: Boolean
)

data class CookieSnapshot(
    val url: String,
    val rawCookieHeader: String,
    val entries: List<CookieEntry>
) {
    val sessionOrTokenEntries: List<CookieEntry>
        get() = entries.filter { it.isLikelySessionOrToken }

    fun formatSessionOrTokenOnly(): String {
        return sessionOrTokenEntries.joinToString("; ") { "${it.name}=${it.value}" }
    }
}

object CookieHelper {

    // সাধারণ সেশন ও টোকেন কুকি শনাক্ত করার কীওয়ার্ড (কেস-ইনসেন্সিটিভ)
    private val sessionKeywords = listOf(
        "session", "sess", "sid", "token", "auth", "jwt", "csrf", "xsrf"
    )

    fun readCookiesForUrl(url: String?): CookieSnapshot? {
        if (url.isNullOrBlank()) return null

        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()
        val raw = cookieManager.getCookie(url) ?: return null
        if (raw.isBlank()) return null

        val entries = raw.split(";")
            .map { it.trim() }
            .filter { it.contains("=") }
            .map { part ->
                val separatorIndex = part.indexOf('=')
                val name = part.substring(0, separatorIndex).trim()
                val value = part.substring(separatorIndex + 1).trim()
                val lowerName = name.lowercase()
                val isSessionLike = sessionKeywords.any { keyword -> lowerName.contains(keyword) }
                CookieEntry(
                    name = name,
                    value = value,
                    isLikelySessionOrToken = isSessionLike
                )
            }

        return CookieSnapshot(
            url = url,
            rawCookieHeader = raw,
            entries = entries
        )
    }

    /**
     * ব্যবহারকারীর ক্লিকেই কেবল ক্লিপবোর্ডে সংবেদনশীল কুকি/টোকেন কপি করে।
     * Android 13+ ডিভাইসে EXTRA_IS_SENSITIVE সেট করে প্রিভিউ লুকিয়ে রাখে।
     */
    fun copySensitiveText(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
    }

    fun clearAllCookies(onComplete: () -> Unit) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.removeAllCookies {
            cookieManager.flush()
            onComplete()
        }
    }
}
