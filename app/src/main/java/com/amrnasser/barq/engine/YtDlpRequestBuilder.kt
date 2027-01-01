package com.amrnasser.barq.engine

import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.DownloadTaskItem
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.Locale

object YtDlpRequestBuilder {
    fun buildFormatString(qualityKey: String, codecPref: String, fpsPref: String, audioLang: String): String {
        val lang = audioLang.trim().lowercase()
        val useLang = lang.isNotBlank() && lang != "original"

        if (qualityKey == "mp3") {
            return if (useLang) "bestaudio[language^=$lang]/bestaudio/best" else "bestaudio/best"
        }

        val h = if (qualityKey.toIntOrNull() != null) "[height<=$qualityKey]" else ""
        val vc = if (codecPref == "vp9") "[vcodec^=vp9]" else "[vcodec^=avc1]"

        val vSelectors = when (fpsPref) {
            "max30" -> listOf("bestvideo$h[fps<=30]$vc", "bestvideo$h[fps<=30]", "bestvideo$h$vc", "bestvideo$h")
            "force60" -> listOf("bestvideo$h[fps>30]$vc", "bestvideo$h[fps>30]", "bestvideo$h$vc", "bestvideo$h")
            else -> listOf("bestvideo$h$vc", "bestvideo$h")
        }

        val aSelectors = if (useLang) {
            listOf("bestaudio[language^=$lang][ext=m4a]", "bestaudio[language^=$lang]", "bestaudio[ext=m4a]", "bestaudio")
        } else {
            listOf("bestaudio[ext=m4a]", "bestaudio")
        }

        val parts = mutableListOf<String>()
        for (vs in vSelectors) {
            for (asel in aSelectors) {
                parts += "$vs+$asel"
            }
        }
        parts += "best$h"
        parts += "best"
        return parts.joinToString("/")
    }

    fun buildDownloadRequest(task: DownloadTaskItem, config: AppConfig, archiveFile: File): YoutubeDLRequest {
        val cleanUrl = UrlInspector.normalizeUrl(task.url)
        val req = YoutubeDLRequest(cleanUrl).apply {
            addOption("--no-playlist")
            addOption("--continue")
            addOption("--no-mtime")
            // ضروري لأن --print يفعّل --quiet تلقائياً ويخفي التقدم والدمج بدون هذين الخيارين
            addOption("--no-quiet")
            addOption("--progress")
            addOption("--newline")
            addOption("--no-colors")
            // منع تسجيل البث المباشر النشط بالخطأ لحماية الباقة
            addOption("--match-filter", "!is_live")
            addOption("--force-ipv4")
            addOption("--trim-filenames", "140")
            addOption("--socket-timeout", "15")
            addOption("--retries", "5")
            addOption("--fragment-retries", "5")
            addOption("--concurrent-fragments", task.segmentsCount.coerceIn(1, 16).toString())
            addOption("--print", "before_dl:BARQ_TITLE|%(title)s")
            addOption("--print", "after_move:BARQ_FILE|%(filepath)s")
        }

        val cleanCustom = if (task.customFileName.isNotBlank()) {
            TempFileCleaner.sanitizeFileStem(task.customFileName).replace("%", "%%")
        } else ""

        val outTemplate = if (cleanCustom.isNotBlank()) {
            if (task.index != null) File(task.targetDir, String.format(Locale.US, "%02d - %s.%%(ext)s", task.index, cleanCustom)).absolutePath
            else File(task.targetDir, "$cleanCustom.%(ext)s").absolutePath
        } else {
            if (task.index != null) File(task.targetDir, String.format(Locale.US, "%02d - %%(title)s.%%(ext)s", task.index)).absolutePath
            else File(task.targetDir, "%(title)s.%(ext)s").absolutePath
        }
        req.addOption("-o", outTemplate)

        if (task.clipSection.isNotBlank()) {
            val sec = task.clipSection.trim().let { if (it.startsWith("*")) it else "*$it" }
            req.addOption("--download-sections", sec)
        }

        val fmt = task.customFormatSpec.ifBlank {
            buildFormatString(task.qualityKey, task.codecPref, task.fpsPref, task.audioLang)
        }
        req.addOption("-f", fmt)

        if (task.qualityKey == "mp3") {
            req.addOption("-x")
            req.addOption("--audio-format", "mp3")
            req.addOption("--audio-quality", "192K")
        } else {
            req.addOption("--merge-output-format", "mp4")
            if (task.downloadSubtitles && task.embedSubtitles) {
                req.addOption("--embed-subs")
            }
        }

        if (task.speedLimitKbps > 0) {
            req.addOption("--limit-rate", "${task.speedLimitKbps}K")
        }

        if (task.embedMetadata) {
            req.addOption("--embed-metadata")
            req.addOption("--embed-chapters")
        }

        if (task.embedThumbnail) {
            req.addOption("--embed-thumbnail")
            req.addOption("--convert-thumbnails", "jpg")
        }

        if (task.writeDescription) req.addOption("--write-description")
        if (task.writeInfoJson || task.writeComments) req.addOption("--write-info-json")
        if (task.writeComments) {
            req.addOption("--write-comments")
            val mc = if (task.maxComments <= 0) "all" else task.maxComments.toString()
            req.addOption("--extractor-args", "youtube:max_comments=$mc,all,$mc,10")
        }

        if (task.downloadSubtitles) {
            req.addOption("--write-subs")
            if (task.downloadAutoSubtitles) req.addOption("--write-auto-subs")
            req.addOption("--sub-langs", task.subtitleLangs.ifBlank { "ar,en" })
            req.addOption("--sub-format", "srt/best")
        }

        if (task.useArchive) {
            req.addOption("--download-archive", archiveFile.absolutePath)
        }

        if (config.useProxy && config.proxyUrl.isNotBlank()) {
            req.addOption("--proxy", config.proxyUrl.trim())
        }

        if (config.cookiesFilePath.isNotBlank() && File(config.cookiesFilePath).exists()) {
            req.addOption("--cookies", config.cookiesFilePath)
            if (config.cookieUserAgent.isNotBlank()) {
                req.addOption("--user-agent", config.cookieUserAgent)
            }
        }

        return req
    }
}