package com.amrnasser.barq.models

import com.amrnasser.barq.i18n.ltr
import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.UUID

@Serializable
data class AppConfig(
    val language: String = "ar",
    val theme: String = "system",
    val quality: String = "720",
    val missingQualityPolicy: String = "ask",
    val codec: String = "vp9",
    val fpsPref: String = "prefer60",
    val audioLang: String = "original",
    val segmentsCount: Int = 4,
    val maxConcurrentDownloads: Int = 2,
    val speedLimitKbps: Int = 0,
    val maxPlaylistVideos: Int = 0,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val writeDescription: Boolean = false,
    val writeInfoJson: Boolean = false,
    val writeComments: Boolean = false,
    val maxComments: Int = 100,
    val downloadSubtitles: Boolean = false,
    val downloadAutoSubtitles: Boolean = false,
    val embedSubtitles: Boolean = true,
    val subtitleLangs: String = "ar,en",
    val useArchive: Boolean = false,
    val useProxy: Boolean = false,
    val proxyUrl: String = "",
    val cookiesFilePath: String = "",
    val cookieUserAgent: String = "",
    val playlistMode: Boolean = false,
    val ytdlpChannel: String = "stable",
    val autoUpdateYtDlp: Boolean = true,
    val autoCheckAppUpdate: Boolean = true,
    // إعدادات عزل الموسيقى بالذكاء الاصطناعي
    val autoRemoveMusic: Boolean = false,
    val aiModel: String = "UVR-MDX-NET-Voc_FT_INT8.onnx",
    val aiOverlap: String = "0.25",
    val aiSaveMode: String = "keep",
    val aiDevice: String = "auto",
    val aiThreads: Int = 0
)

enum class DownloadStatus {
    QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED
}

data class TaskCustomOptions(
    val customFileName: String = "",
    val targetDir: String = "",
    val qualityKey: String = "",
    val segmentsCount: Int? = null,
    val speedLimitKbps: Int? = null,
    val clipSection: String = "",
    val autoRemoveMusic: Boolean? = null,
    val useArchive: Boolean? = null
) {
    val hasAnyOverride: Boolean
        get() = customFileName.isNotBlank() ||
            targetDir.isNotBlank() ||
            qualityKey.isNotBlank() ||
            segmentsCount != null ||
            speedLimitKbps != null ||
            clipSection.isNotBlank() ||
            autoRemoveMusic != null ||
            useArchive != null
}

data class DownloadTaskItem(
    val id: String = UUID.randomUUID().toString().replace("-", "").take(10),
    val groupId: String? = null,
    val index: Int? = null,
    val playlistTitle: String = "",
    val url: String,
    val targetDir: String,
    val customFileName: String = "",
    val clipSection: String = "",
    val autoRemoveMusicOverride: Boolean? = null,
    val qualityKey: String = "720",
    val codecPref: String = "vp9",
    val fpsPref: String = "prefer60",
    val audioLang: String = "original",
    val customFormatSpec: String = "",
    val segmentsCount: Int = 4,
    val speedLimitKbps: Int = 0,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val writeDescription: Boolean = false,
    val writeInfoJson: Boolean = false,
    val writeComments: Boolean = false,
    val maxComments: Int = 100,
    val downloadSubtitles: Boolean = false,
    val downloadAutoSubtitles: Boolean = false,
    val embedSubtitles: Boolean = true,
    val subtitleLangs: String = "ar,en",
    val useArchive: Boolean = false,
    val title: String = url,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val stageKey: String = "idle",
    val stageText: String = "",
    val progress: Int = 0,
    val isIndeterminate: Boolean = false,
    val detailText: String = "",
    val metaInfoText: String = "",
    val errorMessage: String = "",
    val finalFilePath: String = "",
    val finalFileSizeBytes: Long = 0L,
    val wasArchived: Boolean = false,
    val wasAiProcessed: Boolean = false
) {
    val effectiveName: String get() = customFileName.ifBlank { title }
    val displayTitle: String get() = if (index != null) "${ltr("#%02d".format(Locale.US, index))}  $effectiveName" else effectiveName
}

data class QualityOptionItem(
    val tier: Int,
    val qualityKey: String,
    val label: String,
    val resolution: String,
    val fps: Int,
    val codec: String,
    val ext: String,
    val sizeBytes: Long,
    val hasAudio: Boolean,
    val formatSpec: String,
    val tbr: Double,
    val isAudio: Boolean,
    val isWatermark: Boolean = false
) {
    val fpsDisplay: String get() = if (fps > 0) ltr("$fps fps") else "—"
    val codecDisplay: String get() = if (isAudio) codec else ltr("$codec ($ext)")
    val sizeDisplay: String get() = if (sizeBytes > 0) FormatHelper.formatBytes(sizeBytes.toDouble()) else "—"
}

data class QualityPromptPayload(
    val taskId: String,
    val title: String,
    val channel: String = "",
    val duration: Double? = null,
    val playlistTitle: String = "",
    val index: Int? = null,
    val requestedQuality: String,
    val missingRequested: Boolean,
    val fallbackReason: String = "",
    val options: List<QualityOptionItem>
)

data class PlaylistEntryItem(
    val index: Int,
    val videoId: String = "",
    val title: String,
    val duration: Double? = null,
    val url: String,
    val sizeBytes: Long? = null,
    val isExactSize: Boolean = false
)

data class ProbeResult(
    val isPlaylist: Boolean,
    val url: String,
    val singleVideoUrl: String? = null,
    val isMix: Boolean = false,
    val title: String,
    val channel: String = "",
    val duration: Double? = null,
    val entries: List<PlaylistEntryItem> = emptyList()
)

@Serializable
data class LibraryRecord(
    val id: String = UUID.randomUUID().toString().replace("-", "").take(12),
    val videoId: String = "",
    val filePath: String,
    val fileName: String,
    val title: String,
    val channel: String = "—",
    val uploadDate: String = "—",
    val description: String = "",
    val webpageUrl: String = "",
    val duration: Double? = null,
    val fileSize: Long = 0L,
    val resolution: String = "—",
    val fps: Double? = null,
    val vcodec: String = "—",
    val acodec: String = "—",
    val hasEmbeddedCover: Boolean = false,
    val chaptersCount: Int = 0,
    val subtitlesStreams: Int = 0,
    val commentsCount: Int = 0,
    val embeddedTags: Map<String, String> = emptyMap(),
    val infoJsonPath: String = "",
    val descriptionPath: String = "",
    val isAudio: Boolean = false,
    val downloadedAt: String = "",
    val thumbPath: String = ""
)

object FormatHelper {
    fun formatBytes(bytes: Double): String {
        if (bytes <= 0.0) return ltr("0 MB")
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = bytes
        var u = 0
        while (v >= 1024.0 && u < units.lastIndex) {
            v /= 1024.0
            u++
        }
        return ltr(String.format(Locale.US, "%.1f %s", v, units[u]))
    }

    fun formatDuration(sec: Double?): String {
        if (sec == null || sec <= 0.0 || sec.isNaN()) return ltr("--:--")
        val total = sec.toLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) ltr(String.format(Locale.US, "%02d:%02d:%02d", h, m, s))
        else ltr(String.format(Locale.US, "%02d:%02d", m, s))
    }

    fun formatUploadDate(raw: String?): String {
        val clean = raw.orEmpty().trim()
        if (clean.length == 8 && clean.all(Char::isDigit)) {
            return ltr("${clean.substring(0, 4)}-${clean.substring(4, 6)}-${clean.substring(6, 8)}")
        }
        return if (clean.isEmpty()) "—" else ltr(clean)
    }

    fun estimateSizeBytes(duration: Double?, qualityKey: String, codecPref: String, fpsPref: String): Long? {
        if (duration == null || duration <= 0.0 || qualityKey == "ask") return null
        var mbPerMin = when (qualityKey to codecPref) {
            "best" to "vp9" -> 15.0
            "best" to "h264" -> 22.0
            "2160" to "vp9" -> 48.0
            "2160" to "h264" -> 70.0
            "1440" to "vp9" -> 28.0
            "1440" to "h264" -> 40.0
            "1080" to "vp9" -> 14.5
            "1080" to "h264" -> 21.0
            "720" to "vp9" -> 8.0
            "720" to "h264" -> 12.5
            "480" to "vp9" -> 4.5
            "480" to "h264" -> 6.0
            "360" to "vp9" -> 2.8
            "360" to "h264" -> 3.6
            else -> if (qualityKey == "mp3") 1.45 else 8.5
        }
        if (fpsPref == "max30" && qualityKey in setOf("best", "2160", "1440", "1080", "720")) {
            mbPerMin *= 0.72
        }
        return ((duration / 60.0) * mbPerMin * 1024 * 1024).toLong()
    }
}