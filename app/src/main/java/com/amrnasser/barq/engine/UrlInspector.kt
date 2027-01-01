package com.amrnasser.barq.engine

import android.net.Uri
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.PlaylistEntryItem
import com.amrnasser.barq.models.ProbeResult
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

object UrlInspector {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val urlRegex = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val igMediaRegex = Regex("""/(reel|reels|p|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        return urlRegex.find(text.trim())?.value?.trimEnd('.', ',', ')', ']', '"', '\'')
    }

    fun isInstagramUrl(url: String?): Boolean {
        val host = runCatching { Uri.parse(url.orEmpty()).host?.lowercase() }.getOrNull().orEmpty()
        return host == "instagram.com" || host.endsWith(".instagram.com") || host == "instagr.am"
    }

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed
        if (isInstagramUrl(trimmed)) {
            val match = igMediaRegex.find(uri.path.orEmpty())
            if (match != null) {
                val type = match.groupValues[1].lowercase().let { if (it == "reels") "reel" else it }
                val code = match.groupValues[2]
                return "https://www.instagram.com/$type/$code/"
            }
        }
        return trimmed
    }

    fun isValidHttpUrl(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val t = text.trim()
        if (t.any { it.isWhitespace() }) return false
        val uri = runCatching { Uri.parse(t) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    }

    fun isLikelyPlaylistUrl(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        if (!uri.getQueryParameter("list").isNullOrBlank()) return true

        val path = uri.path?.lowercase()?.trimEnd('/').orEmpty()
        if (host.contains("tiktok.com") && (path.contains("/video/") || path.contains("/photo/"))) return false
        if (listOf("/watch", "/shorts/", "/reel/", "/reels/", "/status/", "/video/").any { path.contains(it) }) return false

        return listOf("/playlist", "/channel/", "/@", "/c/", "/user/", "/sets/").any { path.contains(it) }
    }

    fun getSingleVideoUrl(url: String): String? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val v = uri.getQueryParameter("v")
        val list = uri.getQueryParameter("list")
        return if (!v.isNullOrBlank() && !list.isNullOrBlank()) "https://www.youtube.com/watch?v=$v" else null
    }

    fun isYouTubeMixUrl(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val list = uri.getQueryParameter("list").orEmpty()
        return list.startsWith("RD") || list.startsWith("UL") || list.startsWith("PU")
    }

    suspend fun probeUrl(rawUrl: String, config: AppConfig): Result<ProbeResult> = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        if (!isValidHttpUrl(url)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid URL"))
        }

        runCatching {
            val isPlGuess = isLikelyPlaylistUrl(url)
            val req = YoutubeDLRequest(url).apply {
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--force-ipv4")
                addOption("--socket-timeout", "15")
                if (isPlGuess) {
                    addOption("--flat-playlist")
                    addOption("--ignore-errors")
                    val limit = when {
                        config.maxPlaylistVideos > 0 -> config.maxPlaylistVideos
                        isYouTubeMixUrl(url) -> 100
                        else -> 0
                    }
                    if (limit > 0) addOption("--playlist-end", limit.toString())
                } else {
                    addOption("--no-playlist")
                }
                appendAuth(this, config)
            }

            val resp = YoutubeDL.getInstance().execute(req)
            val root = json.parseToJsonElement(resp.out).jsonObject
            val isYt = url.contains("youtube.com", true) || url.contains("youtu.be", true)
            val entriesEl = root["entries"] as? JsonArray

            if (entriesEl != null) {
                val entries = mutableListOf<PlaylistEntryItem>()
                var idx = 1
                for (el in entriesEl) {
                    val obj = el as? JsonObject ?: continue
                    val title = obj.str("title").ifBlank { if (config.language == "ar") "فيديو $idx" else "Video $idx" }
                    if (title == "[Deleted video]" || title == "[Private video]") continue
                    val eid = obj.str("id")
                    var eUrl = obj.str("webpage_url").ifBlank { obj.str("url") }
                    if (eUrl.isNotBlank() && !eUrl.startsWith("http", true)) {
                        eUrl = if (isYt) "https://www.youtube.com/watch?v=$eUrl" else eUrl
                    } else if (eUrl.isBlank() && eid.isNotBlank() && isYt) {
                        eUrl = "https://www.youtube.com/watch?v=$eid"
                    }
                    if (eUrl.isBlank()) continue

                    val exact = maxOf(obj.long("filesize"), obj.long("filesize_approx"))
                    entries += PlaylistEntryItem(
                        index = idx++,
                        videoId = eid,
                        title = title,
                        duration = obj.dblNullable("duration"),
                        url = eUrl,
                        sizeBytes = if (exact > 0) exact else null,
                        isExactSize = exact > 0
                    )
                }

                if (entries.size <= 1 && getSingleVideoUrl(url) == null) {
                    val first = entries.firstOrNull()
                    ProbeResult(
                        isPlaylist = false,
                        url = first?.url ?: url,
                        title = first?.title ?: root.str("title").ifBlank { "Video" },
                        duration = first?.duration ?: root.dblNullable("duration")
                    )
                } else {
                    ProbeResult(
                        isPlaylist = true,
                        url = url,
                        singleVideoUrl = getSingleVideoUrl(url),
                        isMix = isYouTubeMixUrl(url),
                        title = root.str("title").ifBlank { "Playlist" },
                        entries = entries
                    )
                }
            } else {
                ProbeResult(
                    isPlaylist = false,
                    url = url,
                    title = root.str("title").ifBlank { "Video" },
                    channel = root.str("channel").ifBlank { root.str("uploader") },
                    duration = root.dblNullable("duration")
                )
            }
        }
    }

    suspend fun probeSingleVideoJson(rawUrl: String, config: AppConfig): Result<JsonObject> = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        runCatching {
            val req = YoutubeDLRequest(url).apply {
                addOption("--no-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--force-ipv4")
                addOption("--socket-timeout", "15")
                appendAuth(this, config)
            }
            val resp = YoutubeDL.getInstance().execute(req)
            json.parseToJsonElement(resp.out).jsonObject
        }
    }

    private fun appendAuth(req: YoutubeDLRequest, config: AppConfig) {
        if (config.useProxy && config.proxyUrl.isNotBlank()) {
            req.addOption("--proxy", config.proxyUrl.trim())
        }
        if (config.cookiesFilePath.isNotBlank() && File(config.cookiesFilePath).exists()) {
            req.addOption("--cookies", config.cookiesFilePath)
            if (config.cookieUserAgent.isNotBlank()) {
                req.addOption("--user-agent", config.cookieUserAgent)
            }
        }
    }

    private fun JsonObject.str(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.long(key: String): Long = this[key]?.jsonPrimitive?.longOrNull ?: 0L
    private fun JsonObject.dblNullable(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull
}