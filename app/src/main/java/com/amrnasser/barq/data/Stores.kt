package com.amrnasser.barq.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.FormatHelper
import com.amrnasser.barq.models.LibraryRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private val Context.barqDataStore by preferencesDataStore(name = "barq_prefs")

class ConfigStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val configKey = stringPreferencesKey("app_config_json")

    private val _config = MutableStateFlow(AppConfig())
    val config: StateFlow<AppConfig> = _config.asStateFlow()

    fun current(): AppConfig = _config.value

    suspend fun load() {
        val prefs = context.barqDataStore.data.first()
        val raw = prefs[configKey]
        if (!raw.isNullOrBlank()) {
            runCatching { json.decodeFromString<AppConfig>(raw) }
                .onSuccess { _config.value = it }
        }
    }

    suspend fun update(transform: (AppConfig) -> AppConfig) {
        val next = transform(_config.value)
        _config.value = next
        val encoded = json.encodeToString(next)
        context.barqDataStore.edit { it[configKey] = encoded }
    }
}

class LibraryStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val file = File(context.filesDir, "library.json")
    val thumbsDir: File = File(context.filesDir, "library_thumbs").apply { mkdirs() }
    val sidecarsRoot: File = File(context.filesDir, "library_sidecars").apply { mkdirs() }

    private val _records = MutableStateFlow<List<LibraryRecord>>(emptyList())
    val records: StateFlow<List<LibraryRecord>> = _records.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext
        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            json.decodeFromString<List<LibraryRecord>>(raw)
        }.onSuccess { _records.value = it }
    }

    suspend fun addOrReplace(record: LibraryRecord) {
        val updated = listOf(record) + _records.value.filterNot { it.id == record.id || it.filePath == record.filePath }
        _records.value = updated
        persist(updated)
    }

    suspend fun remove(id: String, deleteMediaFile: Boolean = false) {
        val target = _records.value.firstOrNull { it.id == id }
        val updated = _records.value.filterNot { it.id == id }
        _records.value = updated
        if (target != null) {
            if (target.thumbPath.isNotBlank()) runCatching { File(target.thumbPath).delete() }
            runCatching { File(sidecarsRoot, target.id).deleteRecursively() }
            if (deleteMediaFile) {
                MediaStorageHelper.deleteMediaFile(context, target.filePath)
            }
        }
        persist(updated)
    }

    private suspend fun persist(list: List<LibraryRecord>) = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(context.filesDir, "library.json.tmp")
            tmp.writeText(json.encodeToString(list), Charsets.UTF_8)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }
}

object MediaStorageHelper {
    private val audioExts = setOf("mp3", "m4a", "opus", "wav", "flac", "ogg", "aac")
    private val sidecarJson = Json { ignoreUnknownKeys = true; isLenient = true }

    fun getStagingRoot(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        return File(base, "BarqStaging").apply { mkdirs() }
    }

    fun getArchiveFile(context: Context): File = File(context.filesDir, "archive.txt")

    fun getArchiveCount(context: Context): Int {
        val f = getArchiveFile(context)
        if (!f.exists()) return 0
        return runCatching { f.readLines(Charsets.UTF_8).count { it.isNotBlank() } }.getOrDefault(0)
    }

    fun readArchiveLines(context: Context, maxLines: Int = 300): List<String> {
        val f = getArchiveFile(context)
        if (!f.exists()) return emptyList()
        return runCatching {
            f.readLines(Charsets.UTF_8).map { it.trim() }.filter { it.isNotEmpty() }.takeLast(maxLines).reversed()
        }.getOrDefault(emptyList())
    }

    fun clearArchive(context: Context): Boolean = runCatching {
        val f = getArchiveFile(context)
        if (f.exists()) f.delete() else true
    }.getOrDefault(false)

    fun importCookiesFromUri(context: Context, uri: Uri): Result<String> = runCatching {
        val dest = File(context.filesDir, "cookies.txt")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: error("Cannot read selected file")
        dest.absolutePath
    }

    fun recordExists(context: Context, filePath: String): Boolean {
        if (filePath.isBlank()) return false
        return if (filePath.startsWith("content://")) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(filePath), "r")?.use { true } ?: false
            }.getOrDefault(false)
        } else {
            File(filePath).exists()
        }
    }

    fun deleteMediaFile(context: Context, filePath: String): Boolean {
        if (filePath.isBlank()) return false
        return runCatching {
            if (filePath.startsWith("content://")) {
                context.contentResolver.delete(Uri.parse(filePath), null, null) > 0
            } else {
                File(filePath).delete()
            }
        }.getOrDefault(false)
    }

    fun readFormattedComments(record: LibraryRecord, maxShow: Int = 150): List<String> {
        if (record.infoJsonPath.isBlank()) return emptyList()
        val f = File(record.infoJsonPath)
        if (!f.exists()) return emptyList()
        return runCatching {
            val root = sidecarJson.parseToJsonElement(f.readText(Charsets.UTF_8)).jsonObject
            val arr = root["comments"] as? JsonArray ?: return emptyList()
            arr.take(maxShow).mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val author = obj["author"]?.jsonPrimitive?.contentOrNull ?: "User"
                val text = obj["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val likes = obj["like_count"]?.jsonPrimitive?.longOrNull ?: 0L
                if (text.isBlank()) null else "• $author (👍 $likes):\n$text"
            }
        }.getOrDefault(emptyList())
    }

    fun readFullDescription(record: LibraryRecord): String {
        if (record.description.isNotBlank()) return record.description
        if (record.descriptionPath.isNotBlank()) {
            val f = File(record.descriptionPath)
            if (f.exists()) {
                val txt = runCatching { f.readText(Charsets.UTF_8).trim() }.getOrDefault("")
                if (txt.isNotBlank()) return txt
            }
        }
        return ""
    }

    fun exportAndBuildRecord(
        context: Context,
        stagedFile: File,
        thumbsDir: File,
        sidecarsRoot: File,
        subFolder: String,
        fallbackTitle: String,
        webpageUrl: String,
        isAudioHint: Boolean
    ): LibraryRecord {
        val ext = stagedFile.extension.lowercase()
        val isAudio = isAudioHint || ext in audioExts
        val size = stagedFile.length()
        val recordId = UUID.randomUUID().toString().replace("-", "").take(12)
        val thumbFile = File(thumbsDir, "$recordId.jpg")
        val recSidecarDir = File(sidecarsRoot, recordId)

        var durationSec: Double? = null
        var resolution = if (isAudio) ext.uppercase().ifBlank { "MP3" } else "—"
        var extractedTitle = ""
        var extractedChannel = "—"
        var uploadDate = "—"
        var description = ""
        var videoId = ""
        var finalWebUrl = webpageUrl
        var fps: Double? = null
        var vcodec = "—"
        var acodec = "—"
        var hasEmbeddedCover = false
        var chaptersCount = 0
        var subtitlesStreams = 0
        var commentsCount = 0
        var thumbPath = ""
        var savedInfoJsonPath = ""
        var savedDescPath = ""
        val tags = linkedMapOf<String, String>()

        // 1) قراءة البيانات المضمّنة عبر MediaMetadataRetriever
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(stagedFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.let { if (it > 0) durationSec = it / 1000.0 }

            if (!isAudio) {
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                if (w > 0 && h > 0) resolution = "${w}x${h}"
            }

            fun captureTag(keyName: String, metaKey: Int) {
                val v = retriever.extractMetadata(metaKey)?.trim()
                if (!v.isNullOrBlank()) tags[keyName] = v
            }
            captureTag("title", MediaMetadataRetriever.METADATA_KEY_TITLE)
            captureTag("artist", MediaMetadataRetriever.METADATA_KEY_ARTIST)
            captureTag("author", MediaMetadataRetriever.METADATA_KEY_AUTHOR)
            captureTag("album", MediaMetadataRetriever.METADATA_KEY_ALBUM)
            captureTag("date", MediaMetadataRetriever.METADATA_KEY_DATE)
            captureTag("bitrate", MediaMetadataRetriever.METADATA_KEY_BITRATE)
            captureTag("mimetype", MediaMetadataRetriever.METADATA_KEY_MIMETYPE)

            extractedTitle = tags["title"].orEmpty()
            extractedChannel = tags["artist"] ?: tags["author"] ?: "—"
            if (tags.containsKey("date")) uploadDate = FormatHelper.formatUploadDate(tags["date"])

            val picBytes = retriever.embeddedPicture
            if (picBytes != null && picBytes.isNotEmpty()) {
                hasEmbeddedCover = true
                thumbFile.writeBytes(picBytes)
                thumbPath = thumbFile.absolutePath
            } else if (!isAudio) {
                val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    FileOutputStream(thumbFile).use { out -> frame.compress(Bitmap.CompressFormat.JPEG, 82, out) }
                    frame.recycle()
                    thumbPath = thumbFile.absolutePath
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        // 2) قراءة الكودك والفريمات ومسارات الترجمة عبر MediaExtractor
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(stagedFile.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
                when {
                    mime.startsWith("video/") && vcodec == "—" -> {
                        vcodec = friendlyCodecFromMime(mime)
                        if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            val fVal = runCatching { fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble() }
                                .recoverCatching { fmt.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble() }
                                .getOrNull()
                            if (fVal != null && fVal > 0.0) fps = fVal.roundToInt().toDouble()
                        }
                        if (resolution == "—" && fmt.containsKey(MediaFormat.KEY_WIDTH) && fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                            resolution = "${fmt.getInteger(MediaFormat.KEY_WIDTH)}x${fmt.getInteger(MediaFormat.KEY_HEIGHT)}"
                        }
                    }
                    mime.startsWith("audio/") && acodec == "—" -> {
                        acodec = friendlyCodecFromMime(mime)
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            tags["sample_rate"] = "${fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)} Hz"
                        }
                    }
                    mime.startsWith("text/") || mime.contains("subtitle") || mime.contains("cea-") -> {
                        subtitlesStreams++
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { extractor.release() }
        }

        // 3) حفظ وقراءة الملفات الملحقة (.description و .info.json) قبل حذف ملفات الـ Staging
        val baseDir = stagedFile.parentFile
        val stem = stagedFile.nameWithoutExtension
        if (baseDir != null) {
            val descCandidates = listOf(
                File(baseDir, "descriptions/$stem.description"),
                File(baseDir, "$stem.description")
            )
            descCandidates.firstOrNull { it.exists() }?.let { srcDesc ->
                recSidecarDir.mkdirs()
                val destDesc = File(recSidecarDir, "$stem.description")
                runCatching {
                    srcDesc.copyTo(destDesc, overwrite = true)
                    savedDescPath = destDesc.absolutePath
                    description = destDesc.readText(Charsets.UTF_8).trim()
                    srcDesc.delete()
                }
            }

            val jsonCandidates = listOf(
                File(baseDir, "info_json/$stem.info.json"),
                File(baseDir, "$stem.info.json")
            )
            jsonCandidates.firstOrNull { it.exists() }?.let { srcJson ->
                recSidecarDir.mkdirs()
                val destJson = File(recSidecarDir, "$stem.info.json")
                runCatching {
                    srcJson.copyTo(destJson, overwrite = true)
                    savedInfoJsonPath = destJson.absolutePath
                    val root = sidecarJson.parseToJsonElement(destJson.readText(Charsets.UTF_8)).jsonObject
                    videoId = root["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (extractedTitle.isBlank()) extractedTitle = root["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (extractedChannel == "—") {
                        extractedChannel = root["channel"]?.jsonPrimitive?.contentOrNull
                            ?: root["uploader"]?.jsonPrimitive?.contentOrNull ?: "—"
                    }
                    if (uploadDate == "—") uploadDate = FormatHelper.formatUploadDate(root["upload_date"]?.jsonPrimitive?.contentOrNull)
                    if (description.isBlank()) description = root["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (finalWebUrl.isBlank()) finalWebUrl = root["webpage_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    (root["chapters"] as? JsonArray)?.let { chaptersCount = it.size }
                    (root["comments"] as? JsonArray)?.let { commentsCount = it.size }
                    root["view_count"]?.jsonPrimitive?.longOrNull?.let { tags["views"] = it.toString() }
                    root["like_count"]?.jsonPrimitive?.longOrNull?.let { tags["likes"] = it.toString() }
                    srcJson.delete()
                }
            }
        }

        tags["vcodec"] = vcodec
        tags["acodec"] = acodec
        tags["resolution"] = resolution
        if (fps != null) tags["fps"] = "${fps.roundToInt()}"
        tags["chapters"] = chaptersCount.toString()
        tags["subtitles"] = subtitlesStreams.toString()

        val exportedPath = exportToPublicDownloads(context, stagedFile, subFolder)
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

        return LibraryRecord(
            id = recordId,
            videoId = videoId,
            filePath = exportedPath,
            fileName = stagedFile.name,
            title = extractedTitle.ifBlank { fallbackTitle.ifBlank { stagedFile.nameWithoutExtension } },
            channel = extractedChannel,
            uploadDate = uploadDate,
            description = description,
            webpageUrl = finalWebUrl,
            duration = durationSec,
            fileSize = size,
            resolution = resolution,
            fps = fps,
            vcodec = vcodec,
            acodec = acodec,
            hasEmbeddedCover = hasEmbeddedCover,
            chaptersCount = chaptersCount,
            subtitlesStreams = subtitlesStreams,
            commentsCount = commentsCount,
            embeddedTags = tags,
            infoJsonPath = savedInfoJsonPath,
            descriptionPath = savedDescPath,
            isAudio = isAudio,
            downloadedAt = dateStr,
            thumbPath = thumbPath
        )
    }

    private fun friendlyCodecFromMime(mime: String): String = when {
        mime.contains("avc") -> "H.264"
        mime.contains("hevc") -> "HEVC"
        mime.contains("vp9") -> "VP9"
        mime.contains("vp8") -> "VP8"
        mime.contains("av01") -> "AV1"
        mime.contains("mp4a") -> "AAC"
        mime.contains("mpeg") -> "MP3"
        mime.contains("opus") -> "OPUS"
        mime.contains("vorbis") -> "VORBIS"
        mime.contains("flac") -> "FLAC"
        else -> mime.substringAfter('/').uppercase()
    }

    private fun exportToPublicDownloads(context: Context, sourceFile: File, subFolder: String): String {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(sourceFile.extension.lowercase())
            ?: if (sourceFile.extension.equals("mp3", true)) "audio/mpeg" else "video/mp4"

        val relPath = buildString {
            append(Environment.DIRECTORY_DOWNLOADS)
            append("/Barq")
            if (subFolder.isNotBlank()) {
                append("/")
                append(subFolder)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }.getOrNull()
            if (uri != null) {
                return try {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: error("Failed opening MediaStore output")
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    sourceFile.delete()
                    uri.toString()
                } catch (_: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    sourceFile.absolutePath
                }
            }
            return sourceFile.absolutePath
        } else {
            return runCatching {
                val baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val targetDir = if (subFolder.isNotBlank()) File(baseDir, "Barq/$subFolder") else File(baseDir, "Barq")
                targetDir.mkdirs()
                val dest = File(targetDir, sourceFile.name)
                sourceFile.copyTo(dest, overwrite = true)
                sourceFile.delete()
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(mime), null)
                dest.absolutePath
            }.getOrElse { sourceFile.absolutePath }
        }
    }
}