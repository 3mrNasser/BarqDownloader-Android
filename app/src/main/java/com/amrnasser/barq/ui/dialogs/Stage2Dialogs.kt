package com.amrnasser.barq.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.amrnasser.barq.data.MediaStorageHelper
import com.amrnasser.barq.engine.AiQueueUiState
import com.amrnasser.barq.engine.AiVocalSeparator
import com.amrnasser.barq.engine.AppUpdateInfo
import com.amrnasser.barq.i18n.BarqStrings
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.FormatHelper
import com.amrnasser.barq.models.LibraryRecord
import com.amrnasser.barq.ui.theme.LocalBarqPalette
import java.io.File
import kotlin.math.roundToInt

@Composable
fun LibraryDetailDialog(
    record: LibraryRecord,
    config: AppConfig,
    aiState: AiQueueUiState,
    exists: Boolean,
    onPlay: () -> Unit,
    onRemoveMusic: () -> Unit,
    onCancelAi: () -> Unit,
    onShare: () -> Unit,
    onCopyUrl: () -> Unit,
    onDeleteEntry: () -> Unit,
    onDeleteDisk: () -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val lang = config.language
    val isAr = lang != "en"
    var tabIndex by remember { mutableIntStateOf(0) }
    var confirmDiskDelete by remember { mutableStateOf(false) }

    val fullDescription = remember(record.id) { MediaStorageHelper.readFullDescription(record) }
    val comments = remember(record.id) { MediaStorageHelper.readFormattedComments(record) }
    val itemEst = remember(record.id, config) { AiVocalSeparator.estimateIsolationInfo(config, record.duration).second }

    val isThisActive = aiState.activeRecordId == record.id
    val isThisQueued = record.id in aiState.queuedIds

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = pal.bg,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(pal.surface)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = pal.text)
                    }
                    Text(
                        text = if (isAr) "تفاصيل الملف" else "Media Details",
                        color = pal.accentText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (record.webpageUrl.isNotBlank()) {
                        IconButton(onClick = onCopyUrl) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy URL", tint = pal.textMuted)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(155.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(pal.thumbBg),
                        contentAlignment = Alignment.Center
                    ) {
                        if (record.thumbPath.isNotBlank() && File(record.thumbPath).exists()) {
                            AsyncImage(
                                model = File(record.thumbPath),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = if (record.isAudio) "MP3 AUDIO" else "VIDEO",
                                color = pal.textMuted,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    Text(
                        text = record.title,
                        color = pal.text,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = pal.card,
                        border = BorderStroke(1.dp, pal.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val fpsTag = if (!record.isAudio && (record.fps ?: 0.0) >= 45.0) "@${record.fps!!.roundToInt()}fps" else ""
                            val line1 = listOf(
                                record.channel.takeIf { it != "—" },
                                record.uploadDate.takeIf { it != "—" },
                                FormatHelper.formatDuration(record.duration),
                                FormatHelper.formatBytes(record.fileSize.toDouble())
                            ).filterNotNull().joinToString("  •  ")

                            val line2 = buildList {
                                add(ltr("${record.resolution}$fpsTag"))
                                if (record.vcodec != "—") add(ltr(record.vcodec))
                                if (record.acodec != "—") add(ltr(record.acodec))
                                if (record.chaptersCount > 0) add(if (isAr) "${record.chaptersCount} فصل" else "${record.chaptersCount} chapters")
                                if (record.subtitlesStreams > 0) add(if (isAr) "${record.subtitlesStreams} ترجمة" else "${record.subtitlesStreams} subs")
                            }.joinToString("  •  ")

                            Text(line1, color = pal.text, fontSize = 12.sp)
                            Text(line2, color = pal.accentText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            if (exists) {
                                Text(itemEst, color = pal.secondaryText, fontSize = 11.sp)
                            } else {
                                Text(
                                    text = if (isAr) "⚠ الملف غير موجود على الجهاز حالياً" else "⚠ Media file not found on device",
                                    color = pal.warnText,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }

                    // صندوق حالة عزل الموسيقى لهذا الملف
                    if (isThisActive || isThisQueued) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = pal.secondarySoft,
                            border = BorderStroke(1.dp, pal.secondaryLight),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (isThisActive) aiState.statusText else (if (isAr) "في طابور عزل الموسيقى..." else "Queued for AI isolation..."),
                                        color = pal.secondaryText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isThisActive) {
                                        TextButton(onClick = onCancelAi, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                            Icon(Icons.Rounded.Stop, contentDescription = null, tint = pal.dangerText, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text(BarqStrings.get(lang, "btn_cancel_ai"), color = pal.dangerText, fontSize = 12.sp)
                                        }
                                    }
                                }
                                if (isThisActive) {
                                    LinearProgressIndicator(
                                        progress = { (aiState.progress / 100f).coerceIn(0f, 1f) },
                                        color = pal.secondary,
                                        trackColor = pal.progBg,
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }

                    // أزرار التشغيل وعزل الموسيقى والمشاركة
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = exists,
                            onClick = onPlay,
                            colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(BarqStrings.get(lang, "btn_play"), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1)
                        }
                        Button(
                            enabled = exists && !isThisActive && !isThisQueued,
                            onClick = onRemoveMusic,
                            colors = ButtonDefaults.buttonColors(containerColor = pal.secondary, contentColor = pal.secondaryOn),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1.35f)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(BarqStrings.get(lang, "btn_remove_music"), fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            enabled = exists,
                            onClick = onShare,
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                        }
                    }

                    val commentsTitle = if (record.commentsCount > 0) {
                        "${BarqStrings.get(lang, "det_tab_comments")} (${record.commentsCount})"
                    } else BarqStrings.get(lang, "det_tab_comments")

                    TabRow(
                        selectedTabIndex = tabIndex,
                        containerColor = pal.card,
                        contentColor = pal.accentText
                    ) {
                        Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = {
                            Text(BarqStrings.get(lang, "det_tab_desc"), fontSize = 12.sp, maxLines = 1)
                        })
                        Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = {
                            Text(BarqStrings.get(lang, "det_tab_tags"), fontSize = 12.sp, maxLines = 1)
                        })
                        Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = {
                            Text(commentsTitle, fontSize = 12.sp, maxLines = 1)
                        })
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = pal.cardAlt,
                        border = BorderStroke(1.dp, pal.border),
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    ) {
                        when (tabIndex) {
                            0 -> {
                                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                                    Text(
                                        text = fullDescription.ifBlank {
                                            if (isAr) "لا يوجد وصف محفوظ — فعّل خيار (حفظ الوصف) أو (.info.json) من الإعدادات للتنزيلات القادمة."
                                            else "No saved description — enable Description or .info.json in Settings for future downloads."
                                        },
                                        color = if (fullDescription.isNotBlank()) pal.text else pal.textMuted,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                            1 -> {
                                val entries = remember(record.id) {
                                    buildList {
                                        add("file_name" to record.fileName)
                                        add("downloaded_at" to record.downloadedAt)
                                        if (record.videoId.isNotBlank()) add("video_id" to record.videoId)
                                        if (record.webpageUrl.isNotBlank()) add("url" to record.webpageUrl)
                                        add("embedded_cover" to record.hasEmbeddedCover.toString())
                                        record.embeddedTags.forEach { (k, v) -> add(k to v) }
                                    }
                                }
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(entries) { (k, v) ->
                                        Column {
                                            Text(ltr(k), color = pal.accentText, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            Text(ltr(v), color = pal.text, fontSize = 12.sp)
                                            HorizontalDivider(color = pal.border, modifier = Modifier.padding(top = 4.dp))
                                        }
                                    }
                                }
                            }
                            else -> {
                                if (comments.isEmpty()) {
                                    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = if (isAr) "لا توجد تعليقات محفوظة — فعّل خيار (حفظ التعليقات) من الإعدادات."
                                            else "No saved comments — enable Save Comments in Settings.",
                                            color = pal.textMuted,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(comments) { c ->
                                            Text(c, color = pal.text, fontSize = 12.sp)
                                            HorizontalDivider(color = pal.border)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onDeleteEntry,
                            border = BorderStroke(1.dp, pal.borderStrong),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = pal.textMuted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(BarqStrings.get(lang, "btn_delete"), color = pal.text, fontSize = 12.sp, maxLines = 1)
                        }
                        if (exists) {
                            OutlinedButton(
                                onClick = { confirmDiskDelete = true },
                                border = BorderStroke(1.dp, pal.dangerBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = pal.dangerText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(BarqStrings.get(lang, "btn_delete_disk"), color = pal.dangerText, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDiskDelete) {
        AlertDialog(
            onDismissRequest = { confirmDiskDelete = false },
            title = { Text(if (isAr) "تأكيد الحذف النهائي" else "Confirm Permanent Delete") },
            text = {
                Text(
                    if (isAr) "هل تريد حذف ملف الفيديو/الصوت نهائياً من ذاكرة الهاتف أيضاً؟"
                    else "Permanently delete this media file from device storage as well?"
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDiskDelete = false; onDeleteDisk() }) {
                    Text(if (isAr) "حذف نهائياً" else "Delete", color = pal.dangerText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiskDelete = false }) {
                    Text(BarqStrings.get(lang, "btn_cancel"))
                }
            }
        )
    }
}

@Composable
fun ArchiveViewerDialog(
    lines: List<String>,
    lang: String,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val isAr = lang != "en"
    var confirmClear by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.card,
            border = BorderStroke(1.dp, pal.borderStrong),
            modifier = Modifier.fillMaxWidth(0.92f)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isAr) "الأرشيف (${lines.size} سجل)" else "Download Archive (${lines.size} entries)",
                    color = pal.accentText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp
                )
                HorizontalDivider(color = pal.border)
                if (lines.isEmpty()) {
                    Text(
                        text = if (isAr) "ملف الأرشيف فارغ حالياً." else "Archive file is currently empty.",
                        color = pal.textMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(lines) { line ->
                            Text(ltr(line), color = pal.text, fontSize = 12.sp)
                            HorizontalDivider(color = pal.border)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (lines.isNotEmpty()) {
                        TextButton(onClick = { confirmClear = true }) {
                            Text(BarqStrings.get(lang, "btn_clear_archive"), color = pal.dangerText)
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    TextButton(onClick = onDismiss) {
                        Text(if (isAr) "إغلاق" else "Close", color = pal.accentText)
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(if (isAr) "مسح الأرشيف" else "Clear Archive") },
            text = {
                Text(
                    if (isAr) "سيتم حذف قائمة المعرّفات المحفوظة، ما يسمح بإعادة تحميل الفيديوهات السابقة. هل أنت متأكد؟"
                    else "This clears all recorded video IDs so previously downloaded videos can be downloaded again. Continue?"
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear() }) {
                    Text(BarqStrings.get(lang, "btn_clear_archive"), color = pal.dangerText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(BarqStrings.get(lang, "btn_cancel")) }
            }
        )
    }
}

@Composable
fun AppUpdateDialog(
    info: AppUpdateInfo,
    downloadProgress: Int?,
    lang: String,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val isAr = lang != "en"

    Dialog(onDismissRequest = { if (downloadProgress == null) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.card,
            border = BorderStroke(1.5.dp, pal.accent),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isAr) "⚡ تحديث جديد لتطبيق برق" else "⚡ New Barq Update Available",
                    color = pal.accentText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Text(
                    text = "${ltr(info.currentVersion)}  →  ${ltr(info.latestVersion)}",
                    color = pal.text,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                if (info.releaseNotes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = pal.cardAlt,
                        border = BorderStroke(1.dp, pal.border),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp)
                    ) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                            Text(info.releaseNotes.trim(), color = pal.textMuted, fontSize = 12.sp)
                        }
                    }
                }

                if (downloadProgress != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                            color = pal.accent,
                            trackColor = pal.progBg,
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = if (isAr) "جاري التحميل والتحقق (SHA256): ${ltr("$downloadProgress%")}"
                            else "Downloading & verifying (SHA256): $downloadProgress%",
                            color = pal.textMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (downloadProgress == null) {
                        TextButton(onClick = onDismiss) {
                            Text(if (isAr) "لاحقاً" else "Later", color = pal.textMuted)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Button(
                        enabled = downloadProgress == null,
                        onClick = onInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "تحميل وتثبيت" else "Download & Install", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}