package com.amrnasser.barq.ui.screens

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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amrnasser.barq.engine.EngineStatus
import com.amrnasser.barq.i18n.BarqStrings
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.models.DownloadStatus
import com.amrnasser.barq.models.DownloadTaskItem
import com.amrnasser.barq.ui.BarqViewModel
import com.amrnasser.barq.ui.dialogs.QUALITY_ITEMS
import com.amrnasser.barq.ui.theme.BarqThemes
import com.amrnasser.barq.ui.theme.LocalBarqPalette
import kotlin.math.roundToInt

private val FPS_ITEMS = listOf(
    Triple("prefer60", "60 فريم لو متاح", "Prefer 60 FPS"),
    Triple("max30", "30 فريم كحد أقصى", "Max 30 FPS"),
    Triple("force60", "أولوية 60 فريم", "Prioritize 60 FPS")
)

private sealed interface QueueEntry {
    val key: String
    data class Single(val task: DownloadTaskItem) : QueueEntry {
        override val key: String = "s_${task.id}"
    }
    data class Group(
        val groupId: String,
        val title: String,
        val items: List<DownloadTaskItem>
    ) : QueueEntry {
        override val key: String = "g_$groupId"
    }
}

@Composable
fun DownloadsScreen(vm: BarqViewModel) {
    val pal = LocalBarqPalette.current
    val cfg by vm.config.collectAsState()
    val urlInput by vm.urlInput.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val isProbing by vm.isProbing.collectAsState()
    val engineStatus by vm.engineStatus.collectAsState()
    val engineError by vm.engineError.collectAsState()
    val pendingOpts by vm.pendingOptions.collectAsState()

    val clipboard = LocalClipboardManager.current
    val isAr = cfg.language != "en"
    var qExpanded by remember { mutableStateOf(false) }
    var fExpanded by remember { mutableStateOf(false) }
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    val queueEntries = remember(tasks) {
        val seenGroups = HashSet<String>()
        val out = mutableListOf<QueueEntry>()
        for (t in tasks) {
            val gid = t.groupId
            if (gid == null) {
                out += QueueEntry.Single(t)
            } else if (seenGroups.add(gid)) {
                val children = tasks.filter { it.groupId == gid }.sortedBy { it.index ?: Int.MAX_VALUE }
                out += QueueEntry.Group(
                    groupId = gid,
                    title = t.playlistTitle.ifBlank { "Playlist" },
                    items = children
                )
            }
        }
        out
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (engineStatus != EngineStatus.READY) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (engineStatus == EngineStatus.ERROR) pal.dangerBg else pal.accentSoft,
                border = BorderStroke(1.dp, if (engineStatus == EngineStatus.ERROR) pal.dangerBorder else pal.accent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (engineStatus == EngineStatus.INITIALIZING) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = pal.accent)
                        Text(BarqStrings.get(cfg.language, "engine_init"), color = pal.accentText, fontSize = 12.5.sp)
                    } else {
                        Text(
                            "${BarqStrings.get(cfg.language, "engine_err")}: $engineError",
                            color = pal.dangerText,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { vm.retryEngineInit() }) {
                            Text(if (isAr) "إعادة" else "Retry", color = pal.dangerText)
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = pal.card,
            border = BorderStroke(1.dp, pal.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { vm.setUrlInput(it) },
                    placeholder = { Text(BarqStrings.get(cfg.language, "url_ph"), fontSize = 13.sp) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = {
                            clipboard.getText()?.text?.let { vm.setUrlInput(it) }
                        }) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste", tint = pal.accentText)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { vm.setShowOptionsDialog(true) },
                        border = BorderStroke(1.dp, if (pendingOpts.hasAnyOverride) pal.accent else pal.borderStrong),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Options",
                            tint = if (pendingOpts.hasAnyOverride) pal.accent else pal.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    OutlinedButton(
                        enabled = !isProbing && engineStatus == EngineStatus.READY,
                        onClick = { vm.inspectUrl() },
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isProbing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(BarqStrings.get(cfg.language, "btn_inspect"), maxLines = 1)
                        }
                    }
                    Button(
                        enabled = !isProbing && engineStatus == EngineStatus.READY,
                        onClick = { vm.startDownloadFromInput() },
                        colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn),
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(BarqStrings.get(cfg.language, "btn_add_dl"), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(Modifier.weight(1f)) {
                        val qLabel = QUALITY_ITEMS.firstOrNull { it.first == cfg.quality }
                            ?.let { if (isAr) it.second else it.third } ?: cfg.quality
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = pal.inputBg,
                            border = BorderStroke(1.dp, pal.borderStrong),
                            modifier = Modifier.fillMaxWidth().clickable { qExpanded = true }
                        ) {
                            Text(
                                text = qLabel,
                                color = pal.text,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        DropdownMenu(expanded = qExpanded, onDismissRequest = { qExpanded = false }) {
                            QUALITY_ITEMS.forEach { (k, ar, en) ->
                                DropdownMenuItem(
                                    text = { Text(if (isAr) ar else en) },
                                    onClick = { vm.updateConfig { it.copy(quality = k) }; qExpanded = false }
                                )
                            }
                        }
                    }

                    Box(Modifier.weight(1f)) {
                        val fLabel = FPS_ITEMS.firstOrNull { it.first == cfg.fpsPref }
                            ?.let { if (isAr) it.second else it.third } ?: cfg.fpsPref
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = pal.inputBg,
                            border = BorderStroke(1.dp, pal.borderStrong),
                            modifier = Modifier.fillMaxWidth().clickable { fExpanded = true }
                        ) {
                            Text(
                                text = fLabel,
                                color = pal.text,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        DropdownMenu(expanded = fExpanded, onDismissRequest = { fExpanded = false }) {
                            FPS_ITEMS.forEach { (k, ar, en) ->
                                DropdownMenuItem(
                                    text = { Text(if (isAr) ar else en) },
                                    onClick = { vm.updateConfig { it.copy(fpsPref = k) }; fExpanded = false }
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { vm.updateConfig { it.copy(playlistMode = !it.playlistMode) } }
                    ) {
                        Checkbox(
                            checked = cfg.playlistMode,
                            onCheckedChange = { checked -> vm.updateConfig { it.copy(playlistMode = checked) } }
                        )
                        Text(if (isAr) "قائمة" else "List", color = pal.textMuted, fontSize = 12.sp)
                    }
                }
            }
        }

        if (tasks.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeCnt = tasks.count { it.status == DownloadStatus.DOWNLOADING }
                Text(
                    text = if (isAr) "الطابور (${tasks.size}) • نشط: $activeCnt" else "Queue (${tasks.size}) • Active: $activeCnt",
                    color = pal.textMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row {
                    TextButton(onClick = { vm.pauseAll() }) { Text(BarqStrings.get(cfg.language, "btn_pause_all"), fontSize = 12.sp) }
                    TextButton(onClick = { vm.resumeAll() }) { Text(BarqStrings.get(cfg.language, "btn_resume_all"), fontSize = 12.sp) }
                    TextButton(onClick = { vm.clearCompleted() }) { Text(BarqStrings.get(cfg.language, "btn_clear_done"), fontSize = 12.sp) }
                }
            }
        }

        if (queueEntries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = BarqStrings.get(cfg.language, "dl_empty"),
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
                items(queueEntries, key = { it.key }) { entry ->
                    when (entry) {
                        is QueueEntry.Single -> DownloadTaskCard(
                            task = entry.task,
                            isChild = false,
                            onEdit = { vm.startEditTask(entry.task) },
                            onTogglePause = { vm.toggleTaskPause(entry.task.id) },
                            onCancelRemove = { vm.cancelOrRemoveTask(entry.task.id) }
                        )
                        is QueueEntry.Group -> PlaylistGroupCard(
                            group = entry,
                            isAr = isAr,
                            expanded = expandedGroups[entry.groupId] == true,
                            onToggleExpand = { expandedGroups[entry.groupId] = expandedGroups[entry.groupId] != true },
                            onToggleGroupPause = { vm.toggleGroupPause(entry.groupId) },
                            onCancelGroup = { vm.cancelOrRemoveGroup(entry.groupId) },
                            onEditItem = { vm.startEditTask(it) },
                            onToggleItemPause = { vm.toggleTaskPause(it) },
                            onCancelItem = { vm.cancelOrRemoveTask(it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistGroupCard(
    group: QueueEntry.Group,
    isAr: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleGroupPause: () -> Unit,
    onCancelGroup: () -> Unit,
    onEditItem: (DownloadTaskItem) -> Unit,
    onToggleItemPause: (String) -> Unit,
    onCancelItem: (String) -> Unit
) {
    val pal = LocalBarqPalette.current
    val total = group.items.size
    val done = group.items.count { it.status == DownloadStatus.COMPLETED }
    val active = group.items.count { it.status == DownloadStatus.DOWNLOADING }
    val queued = group.items.count { it.status == DownloadStatus.QUEUED }
    val paused = group.items.count { it.status == DownloadStatus.PAUSED }
    val failed = group.items.count { it.status == DownloadStatus.FAILED }
    val overallPct = if (total > 0) {
        group.items.map { if (it.status == DownloadStatus.COMPLETED) 100 else it.progress }.average().roundToInt()
    } else 0

    val badgeKey = when {
        done == total -> "done"
        active > 0 -> "video"
        queued > 0 -> "idle"
        paused > 0 -> "paused"
        failed > 0 -> "failed"
        else -> "cancelled"
    }
    val (badgeBg, badgeFg) = BarqThemes.badgeColors(badgeKey, pal.isDark)

    val subText = when {
        done == total -> if (isAr) "اكتمل تحميل جميع الفيديوهات ($total)" else "All $total videos completed"
        active > 0 -> if (isAr) "نشط: $active • مكتمل: $done • متبقي: ${queued + paused}" else "Active: $active • Done: $done • Remaining: ${queued + paused}"
        paused > 0 && queued == 0 -> if (isAr) "متوقف مؤقتاً ($paused) — اضغط ▶ للاستئناف" else "$paused paused — tap ▶ to resume"
        failed > 0 && queued == 0 -> if (isAr) "مكتمل: $done • فشل: $failed" else "Done: $done • Failed: $failed"
        else -> if (isAr) "في الانتظار: $queued • مكتمل: $done" else "Queued: $queued • Done: $done"
    }
    val showPause = done < total
    val isPauseIcon = active > 0 || queued > 0

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = pal.card,
        border = BorderStroke(1.3.dp, pal.accent),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().clickable { onToggleExpand() }
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Expand",
                    tint = pal.accentText,
                    modifier = Modifier.size(22.dp)
                )
                Icon(
                    imageVector = Icons.Rounded.PlaylistPlay,
                    contentDescription = null,
                    tint = pal.accent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (isAr) "بلايليست: ${group.title}" else "Playlist: ${group.title}",
                    color = pal.accentText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(ltr("$done/$total"), color = badgeFg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            LinearProgressIndicator(
                progress = { (overallPct / 100f).coerceIn(0f, 1f) },
                color = pal.accent,
                trackColor = pal.progBg,
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = subText,
                    color = pal.textMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (showPause) {
                    IconButton(onClick = onToggleGroupPause, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (isPauseIcon) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Pause/Resume Group",
                            tint = pal.text,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(onClick = onCancelGroup, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel Group", tint = pal.dangerText, modifier = Modifier.size(20.dp))
                }
            }

            if (expanded) {
                HorizontalDivider(color = pal.border)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.items.forEach { child ->
                        DownloadTaskCard(
                            task = child,
                            isChild = true,
                            onEdit = { onEditItem(child) },
                            onTogglePause = { onToggleItemPause(child.id) },
                            onCancelRemove = { onCancelItem(child.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskItem,
    isChild: Boolean,
    onEdit: () -> Unit,
    onTogglePause: () -> Unit,
    onCancelRemove: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val badgeKey = when (task.status) {
        DownloadStatus.DOWNLOADING -> task.stageKey
        DownloadStatus.COMPLETED -> "done"
        DownloadStatus.PAUSED -> "paused"
        DownloadStatus.FAILED -> "failed"
        DownloadStatus.CANCELLED -> "cancelled"
        DownloadStatus.QUEUED -> "idle"
    }
    val (badgeBg, badgeFg) = BarqThemes.badgeColors(badgeKey, pal.isDark)
    val canEdit = task.status != DownloadStatus.DOWNLOADING && task.status != DownloadStatus.COMPLETED
    var expandDetail by remember(task.id) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(if (isChild) 9.dp else 12.dp),
        color = if (isChild) pal.cardAlt else pal.card,
        border = BorderStroke(1.dp, pal.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(if (isChild) 10.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = task.displayTitle,
                    color = pal.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isChild) 12.5.sp else 13.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(task.stageText, color = badgeFg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (task.metaInfoText.isNotBlank()) {
                Text(task.metaInfoText, color = pal.accentText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            if (task.isIndeterminate) {
                LinearProgressIndicator(
                    color = pal.accent,
                    trackColor = pal.progBg,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                )
            } else {
                LinearProgressIndicator(
                    progress = { (task.progress / 100f).coerceIn(0f, 1f) },
                    color = if (task.status == DownloadStatus.FAILED) pal.dangerText else pal.accent,
                    trackColor = pal.progBg,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = task.detailText,
                    color = if (task.status == DownloadStatus.FAILED) pal.warnText else pal.textMuted,
                    fontSize = 11.5.sp,
                    maxLines = if (expandDetail) 12 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clickable { expandDetail = !expandDetail }
                )
                if (canEdit) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit Task", tint = pal.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
                if (task.status != DownloadStatus.COMPLETED) {
                    IconButton(onClick = onTogglePause, modifier = Modifier.size(34.dp)) {
                        val icon = when (task.status) {
                            DownloadStatus.PAUSED, DownloadStatus.CANCELLED -> Icons.Rounded.PlayArrow
                            DownloadStatus.FAILED -> Icons.Rounded.Refresh
                            else -> Icons.Rounded.Pause
                        }
                        Icon(icon, contentDescription = "Pause/Resume", tint = pal.text, modifier = Modifier.size(20.dp))
                    }
                }
                IconButton(onClick = onCancelRemove, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = pal.dangerText, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}