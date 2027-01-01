package com.amrnasser.barq.data

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import java.io.File

data class LoginSite(
    val id: String,
    val arName: String,
    val enName: String,
    val loginUrl: String,
    val cookieDomains: List<Pair<String, String>>,
    val authCookieNames: Set<String>
)

object WebCookieExporter {
    val sites: List<LoginSite> = listOf(
        LoginSite(
            id = "instagram",
            arName = "إنستجرام",
            enName = "Instagram",
            loginUrl = "https://www.instagram.com/accounts/login/",
            cookieDomains = listOf(
                "https://www.instagram.com/" to ".instagram.com",
                "https://i.instagram.com/" to ".instagram.com",
                "https://m.instagram.com/" to ".instagram.com",
                "https://instagram.com/" to ".instagram.com"
            ),
            authCookieNames = setOf("sessionid")
        ),
        LoginSite(
            id = "youtube",
            arName = "يوتيوب",
            enName = "YouTube",
            loginUrl = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https://m.youtube.com/",
            cookieDomains = listOf(
                "https://www.youtube.com/" to ".youtube.com",
                "https://m.youtube.com/" to ".youtube.com",
                "https://www.google.com/" to ".google.com",
                "https://accounts.google.com/" to ".google.com"
            ),
            authCookieNames = setOf("SAPISID", "__Secure-3PAPISID", "SID")
        ),
        LoginSite(
            id = "tiktok",
            arName = "تيك توك",
            enName = "TikTok",
            loginUrl = "https://www.tiktok.com/login",
            cookieDomains = listOf(
                "https://www.tiktok.com/" to ".tiktok.com",
                "https://m.tiktok.com/" to ".tiktok.com"
            ),
            authCookieNames = setOf("sessionid", "sessionid_ss", "sid_tt")
        ),
        LoginSite(
            id = "facebook",
            arName = "فيسبوك",
            enName = "Facebook",
            loginUrl = "https://m.facebook.com/login/",
            cookieDomains = listOf(
                "https://m.facebook.com/" to ".facebook.com",
                "https://www.facebook.com/" to ".facebook.com"
            ),
            authCookieNames = setOf("c_user", "xs")
        ),
        LoginSite(
            id = "x",
            arName = "إكس (X)",
            enName = "X / Twitter",
            loginUrl = "https://x.com/i/flow/login",
            cookieDomains = listOf(
                "https://x.com/" to ".x.com",
                "https://twitter.com/" to ".twitter.com"
            ),
            authCookieNames = setOf("auth_token")
        )
    )

    fun exportCookiesForSite(
        context: Context,
        site: LoginSite,
        currentWebUrl: String? = null,
        isAr: Boolean = true
    ): Result<Pair<String, Int>> = runCatching {
        val cm = CookieManager.getInstance()
        cm.flush()

        val dest = File(context.filesDir, "cookies.txt")
        val merged = linkedMapOf<Pair<String, String>, String>()

        if (dest.exists()) {
            dest.readLines(Charsets.UTF_8).forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                    val cols = trimmed.split('\t')
                    if (cols.size >= 7) {
                        merged[cols[0] to cols[5]] = trimmed
                    }
                }
            }
        }

        val expiry = (System.currentTimeMillis() / 1000L) + 31_536_000L
        val targets = site.cookieDomains.toMutableList()
        if (!currentWebUrl.isNullOrBlank()) {
            val host = runCatching { Uri.parse(currentWebUrl).host?.lowercase() }.getOrNull()
            if (!host.isNullOrBlank()) {
                val rootDom = "." + host.removePrefix("www.").removePrefix("m.")
                targets += (currentWebUrl to rootDom)
            }
        }

        val capturedNames = mutableSetOf<String>()
        for ((queryUrl, netscapeDomain) in targets) {
            val rawCookie = cm.getCookie(queryUrl) ?: continue
            rawCookie.split(";").forEach { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) return@forEach
                val name = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (name.isEmpty() || value.isEmpty()) return@forEach
                merged[netscapeDomain to name] = "$netscapeDomain\tTRUE\t/\tTRUE\t$expiry\t$name\t$value"
                capturedNames += name
            }
        }

        val hasAuthSession = site.authCookieNames.isEmpty() ||
            site.authCookieNames.any { req -> capturedNames.any { it.equals(req, ignoreCase = true) } }

        if (!hasAuthSession) {
            val siteName = if (isAr) site.arName else site.enName
            val need = site.authCookieNames.first()
            error(
                if (isAr)
                    "لم تكتمل جلسة الدخول في $siteName بعد (كوكي $need غير موجود). أكمل تسجيل الدخول حتى تفتح الصفحة الرئيسية ثم اضغط حفظ الكوكيز."
                else
                    "$siteName login session not detected yet (missing '$need'). Finish logging in until the home feed loads, then tap Save."
            )
        }

        val sb = StringBuilder()
        sb.appendLine("# Netscape HTTP Cookie File")
        sb.appendLine("# Generated by Barq Downloader")
        merged.values.forEach { sb.appendLine(it) }
        dest.writeText(sb.toString(), Charsets.UTF_8)
        dest.absolutePath to capturedNames.size
    }

    fun detectLoggedInSites(cookiesPath: String): List<String> {
        if (cookiesPath.isBlank()) return emptyList()
        val file = File(cookiesPath)
        if (!file.exists()) return emptyList()
        val found = mutableSetOf<Pair<String, String>>()
        runCatching {
            file.readLines(Charsets.UTF_8).forEach { line ->
                val t = line.trim()
                if (t.isNotEmpty() && !t.startsWith("#")) {
                    val cols = t.split('\t')
                    if (cols.size >= 7 && cols[6].isNotBlank()) {
                        found += cols[0].lowercase() to cols[5]
                    }
                }
            }
        }
        return sites.filter { site ->
            val domTokens = site.cookieDomains.map { it.second.trimStart('.').lowercase() }.distinct()
            found.any { (dom, name) ->
                domTokens.any { tok -> dom.contains(tok) } &&
                    site.authCookieNames.any { it.equals(name, ignoreCase = true) }
            }
        }.map { it.enName }
    }

    fun clearAllCookies(context: Context) {
        runCatching { File(context.filesDir, "cookies.txt").delete() }
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
    }

    fun formatYtDlpError(raw: String?, isAr: Boolean): String {
        val cleaned = (raw ?: "").replace(Regex("\u001B\\[[0-9;]*m"), "").trim()
        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val errorLine = lines.lastOrNull { it.startsWith("ERROR:", ignoreCase = true) }
            ?: lines.lastOrNull { it.contains("ERROR:", ignoreCase = true) }
            ?: lines.lastOrNull()
            ?: if (isAr) "فشل التحميل" else "Download failed"

        val lower = errorLine.lowercase()
        val needsLogin = lower.contains("rate-limit") ||
            lower.contains("login required") ||
            lower.contains("cookies") ||
            lower.contains("sign in") ||
            lower.contains("authentication") ||
            lower.contains("not available")

        return if (needsLogin) {
            val hint = if (isAr) {
                " • تأكد من تحديث yt-dlp وتسجيل الدخول في (الإعدادات ← متصفح الكوكيز)"
            } else {
                " • Update yt-dlp and sign in via Settings > Built-in Cookie Browser"
            }
            errorLine + hint
        } else {
            errorLine
        }
    }
}