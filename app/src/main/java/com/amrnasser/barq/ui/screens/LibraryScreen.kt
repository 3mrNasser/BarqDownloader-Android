package com.amrnasser.barq.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.amrnasser.barq.data.MediaStorageHelper
import com.amrnasser.barq.i18n.BarqStrings
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.models.FormatHelper
import com.amrnasser.barq.models.LibraryRecord
import com.amrnasser.barq.ui.BarqViewModel
import com.amrnasser.barq.ui.theme.LocalBarqPalette
import java.io.File
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(vm: BarqViewModel) {
    val pal = LocalBarqPalette.current
    val cfg by vm.config.collectAsState()
    val records by vm.libraryRecords.collectAsState()
    val aiState by vm.aiState.collectAsState()
    val search by vm.librarySearch.collectAsState()
    val filter by vm.libraryFilter.collectAsState()
    val context = LocalContext.current
    val isAr = cfg.language != "en"

    val filtered = remember(records, search, filter) {
        val q = search.trim().lowercase()
        records.filter { rec ->
            val matchType = when (filter) {
                "video" -> !rec.isAudio
                "audio" -> rec.isAudio
                else -> true
            }
            val matchQuery = q.isEmpty() ||
                rec.title.lowercase().contains(q) ||
                rec.channel.lowercase().contains(q) ||
                rec.description.lowercase().contains(q) ||
                rec.fileName.lowercase().contains(q)
            matchType && matchQuery
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // شريط تقدم عزل الموسيقى الحي عند تشغيل الطابور
        if (aiState.isRunning || aiState.queuedIds.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = pal.secondarySoft,
                border = BorderStroke(1.dp, pal.secondaryLight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = pal.secondaryText, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = aiState.activeTitle.ifBlank { if (isAr) "جاري عزل الموسيقى..." else "Isolating vocals..." },
                                color = pal.text,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val qNote = if (aiState.queuedIds.isNotEmpty()) {
                                if (isAr) "  •  بالدور: ${aiState.queuedIds.size}" else "  •  Queued: ${aiState.queuedIds.size}"
                            } else ""
                            Text(
                                text = "${aiState.statusText}$qNote",
                                color = pal.secondaryText,
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = { vm.cancelCurrentAi() }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text(BarqStrings.get(cfg.language, "btn_cancel_ai"), color = pal.dangerText, fontSize = 11.5.sp)
                        }
                        if (aiState.queuedIds.isNotEmpty()) {
                            TextButton(onClick = { vm.clearAiQueue() }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Text(BarqStrings.get(cfg.language, "btn_clear_ai_queue"), color = pal.textMuted, fontSize = 11.5.sp)
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (aiState.progress / 100f).coerceIn(0f, 1f) },
                        color = pal.secondary,
                        trackColor = pal.progBg,
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { vm.setLibrarySearch(it) },
            placeholder = { Text(BarqStrings.get(cfg.language, "lib_search"), fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to "filter_all", "video" to "filter_video", "audio" to "filter_audio").forEach { (k, labelKey) ->
                FilterChip(
                    selected = filter == k,
                    onClick = { vm.setLibraryFilter(k) },
                    label = { Text(BarqStrings.get(cfg.language, labelKey), fontSize = 12.sp) }
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = BarqStrings.get(cfg.language, "lib_empty"),
                    color = pal.textMuted,
                    fontSize = 13.5.sp,
                    modifier = Modifier.padding(24.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filtered, key = { it.id }) { rec ->
                    val exists = remember(rec.filePath) { MediaStorageHelper.recordExists(context, rec.filePath) }
                    val aiBadge = when {
                        aiState.activeRecordId == rec.id -> if (isAr) "✨ جاري العزل (${ltr("${aiState.progress}%")})" else "✨ Isolating (${aiState.progress}%)"
                        rec.id in aiState.queuedIds -> if (isAr) "⏳ في طابور العزل" else "⏳ Queued for AI"
                        else -> ""
                    }
                    LibraryItemCard(
                        rec = rec,
                        exists = exists,
                        isAr = isAr,
                        aiBadge = aiBadge,
                        onOpenDetails = { vm.openLibraryDetails(rec) },
                        onPlay = { openMediaFile(context, rec, false) },
                        onRemoveMusic = { vm.enqueueLibraryAi(rec) },
                        onShare = { openMediaFile(context, rec, true) },
                        onRemove = { vm.removeLibraryItem(rec.id, deleteMediaFile = false) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryItemCard(
    rec: LibraryRecord,
    exists: Boolean,
    isAr: Boolean,
    aiBadge: String,
    onOpenDetails: () -> Unit,
    onPlay: () -> Unit,
    onRemoveMusic: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit
) {
    val pal = LocalBarqPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = pal.card,
        border = BorderStroke(1.dp, if (aiBadge.isNotBlank()) pal.secondaryLight else pal.border),
        modifier = Modifier.fillMaxWidth().clickable { onOpenDetails() }
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(pal.thumbBg),
                contentAlignment = Alignment.Center
            ) {
                if (rec.thumbPath.isNotBlank() && File(rec.thumbPath).exists()) {
                    AsyncImage(
                        model = File(rec.thumbPath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = if (rec.isAudio) "MP3" else "VIDEO",
                        color = pal.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = rec.title,
                    color = pal.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val fpsTag = if (!rec.isAudio && (rec.fps ?: 0.0) >= 45.0) "@${rec.fps!!.roundToInt()}fps" else ""
                val codecTag = if (!rec.isAudio && rec.vcodec != "—") " • ${ltr(rec.vcodec)}" else ""
                Text(
                    text = "${ltr(rec.resolution + fpsTag)}$codecTag • ${FormatHelper.formatDuration(rec.duration)} • ${FormatHelper.formatBytes(rec.fileSize.toDouble())}",
                    color = pal.textMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (aiBadge.isNotBlank()) {
                    Text(aiBadge, color = pal.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                } else if (!exists) {
                    Text(
                        text = if (isAr) "⚠ الملف غير موجود" else "⚠ File missing",
                        color = pal.warnText,
                        fontSize = 11.sp
                    )
                } else if (rec.channel != "—") {
                    Text(
                        text = rec.channel,
                        color = pal.accentText,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row {
                IconButton(onClick = onPlay, enabled = exists, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = pal.accent, modifier = Modifier.size(21.dp))
                }
                IconButton(onClick = onRemoveMusic, enabled = exists && aiBadge.isBlank(), modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI Remove Music", tint = pal.secondaryText, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onShare, enabled = exists, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share", tint = pal.textMuted, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = pal.dangerText, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

internal fun openMediaFile(context: Context, rec: LibraryRecord, share: Boolean) {
    val uri: Uri = try {
        if (rec.filePath.startsWith("content://")) {
            Uri.parse(rec.filePath)
        } else {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(rec.filePath))
        }
    } catch (_: Exception) {
        Toast.makeText(context, "Cannot access file", Toast.LENGTH_SHORT).show()
        return
    }

    val mime = if (rec.isAudio) "audio/*" else "video/*"
    val intent = if (share) {
        Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, rec.title))
    }.onFailure {
        Toast.makeText(context, "No compatible app found", Toast.LENGTH_SHORT).show()
    }
}

internal fun openLocalAudioFile(context: Context, file: File, title: String) {
    if (!file.exists()) {
        Toast.makeText(context, "Preview file not found", Toast.LENGTH_SHORT).show()
        return
    }
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull() ?: return

    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "audio/wav")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, title))
    }.onFailure {
        Toast.makeText(context, "No audio player found", Toast.LENGTH_SHORT).show()
    }
}