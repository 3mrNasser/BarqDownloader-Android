package com.amrnasser.barq.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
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
import com.amrnasser.barq.models.LibraryRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    suspend fun remove(id: String) {
        val target = _records.value.firstOrNull { it.id == id }
        val updated = _records.value.filterNot { it.id == id }
        _records.value = updated
        if (target != null && target.thumbPath.isNotBlank()) {
            runCatching { File(target.thumbPath).delete() }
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

    fun getStagingRoot(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        return File(base, "BarqStaging").apply { mkdirs() }
    }

    fun getArchiveFile(context: Context): File = File(context.filesDir, "archive.txt")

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

    fun exportAndBuildRecord(
        context: Context,
        stagedFile: File,
        thumbsDir: File,
        subFolder: String,
        fallbackTitle: String,
        webpageUrl: String,
        isAudioHint: Boolean
    ): LibraryRecord {
        val ext = stagedFile.extension.lowercase()
        val isAudio = isAudioHint || ext in audioExts
        val size = stagedFile.length()

        var durationSec: Double? = null
        var resolution = if (isAudio) ext.uppercase().ifBlank { "MP3" } else "—"
        var extractedTitle = ""
        var extractedChannel = "—"

        val recordId = java.util.UUID.randomUUID().toString().replace("-", "").take(12)
        val thumbFile = File(thumbsDir, "$recordId.jpg")
        var thumbPath = ""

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

            extractedTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
            if (!artist.isNullOrBlank()) extractedChannel = artist

            val picBytes = retriever.embeddedPicture
            if (picBytes != null && picBytes.isNotEmpty()) {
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

        val exportedPath = exportToPublicDownloads(context, stagedFile, subFolder)
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

        return LibraryRecord(
            id = recordId,
            filePath = exportedPath,
            fileName = stagedFile.name,
            title = extractedTitle.ifBlank { fallbackTitle.ifBlank { stagedFile.nameWithoutExtension } },
            channel = extractedChannel,
            webpageUrl = webpageUrl,
            duration = durationSec,
            fileSize = size,
            resolution = resolution,
            isAudio = isAudio,
            downloadedAt = dateStr,
            thumbPath = thumbPath
        )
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