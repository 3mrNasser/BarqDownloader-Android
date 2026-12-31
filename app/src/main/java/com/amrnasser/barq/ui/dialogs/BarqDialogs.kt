package com.amrnasser.barq.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.amrnasser.barq.engine.TempFileCleaner
import com.amrnasser.barq.i18n.BarqStrings
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.FormatHelper
import com.amrnasser.barq.models.PlaylistEntryItem
import com.amrnasser.barq.models.ProbeResult
import com.amrnasser.barq.models.QualityOptionItem
import com.amrnasser.barq.models.QualityPromptPayload
import com.amrnasser.barq.models.TaskCustomOptions
import com.amrnasser.barq.ui.theme.BarqThemes
import com.amrnasser.barq.ui.theme.LocalBarqPalette

val QUALITY_ITEMS = listOf(
    Triple("best", "أعلى جودة متاحة", "Best Available"),
    Triple("ask", "اختيار يدوي (اسألني)", "Ask Every Time"),
    Triple("2160", "4K (2160p)", "4K (2160p)"),
    Triple("1440", "2K (1440p)", "2K (1440p)"),
    Triple("1080", "1080p Full HD", "1080p Full HD"),
    Triple("720", "720p HD", "720p HD"),
    Triple("480", "480p", "480p"),
    Triple("360", "360p", "360p"),
    Triple("mp3", "صوت فقط (MP3)", "Audio Only (MP3)")
)

@Composable
fun ShareQuickSheetDialog(
    url: String,
    config: AppConfig,
    onDownloadNow: (qualityKey: String) -> Unit,
    onInspect: () -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val isAr = config.language != "en"
    var selectedQuality by remember { mutableStateOf(config.quality) }
    var qExpanded by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.card,
            border = BorderStroke(1.5.dp, pal.accent),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isAr) "⚡ برق • رابط مشارَك" else "⚡ Barq • Shared Link",
                    color = pal.accentText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = pal.cardAlt,
                    border = BorderStroke(1.dp, pal.border)
                ) {
                    Text(
                        text = ltr(url),
                        color = pal.textMuted,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp).fillMaxWidth()
                    )
                }

                Box {
                    val curLabel = QUALITY_ITEMS.firstOrNull { it.first == selectedQuality }
                        ?.let { if (isAr) it.second else it.third } ?: selectedQuality
                    OutlinedButton(onClick = { qExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("${BarqStrings.get(config.language, "lbl_quality")}: $curLabel", color = pal.text)
                    }
                    DropdownMenu(expanded = qExpanded, onDismissRequest = { qExpanded = false }) {
                        QUALITY_ITEMS.forEach { (k, ar, en) ->
                            DropdownMenuItem(
                                text = { Text(if (isAr) ar else en) },
                                onClick = { selectedQuality = k; qExpanded = false }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onInspect, modifier = Modifier.weight(1f)) {
                        Text(BarqStrings.get(config.language, "btn_inspect"), color = pal.text)
                    }
                    Button(
                        onClick = { onDownloadNow(selectedQuality) },
                        colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(BarqStrings.get(config.language, "btn_add_dl"), fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(BarqStrings.get(config.language, "btn_cancel"), color = pal.textMuted)
                }
            }
        }
    }
}

@Composable
fun QualitySelectDialog(
    payload: QualityPromptPayload,
    lang: String,
    onSelected: (QualityOptionItem) -> Unit,
    onCancel: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val isAr = lang != "en"

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.card,
            border = BorderStroke(1.dp, pal.borderStrong),
            modifier = Modifier.fillMaxWidth(0.94f)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = BarqStrings.get(lang, "qual_title"),
                    color = pal.accentText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                if (payload.missingRequested) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = pal.dangerBg,
                        border = BorderStroke(1.dp, pal.warnBorder)
                    ) {
                        Text(
                            text = BarqStrings.get(lang, "qual_missing"),
                            color = pal.warnText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp).fillMaxWidth()
                        )
                    }
                }
                Text(
                    text = payload.title,
                    color = pal.text,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(payload.options) { opt ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = pal.cardAlt,
                            border = BorderStroke(1.dp, pal.border),
                            modifier = Modifier.fillMaxWidth().clickable { onSelected(opt) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = opt.label,
                                        color = if (opt.tier >= 1440) pal.secondaryText else pal.accentText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "${ltr(opt.resolution)}  •  ${opt.fpsDisplay}  •  ${opt.codecDisplay}",
                                        color = pal.textMuted,
                                        fontSize = 11.5.sp
                                    )
                                }
                                Text(
                                    text = opt.sizeDisplay,
                                    color = pal.text,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) {
                        Text(if (isAr) "إلغاء التحميل" else "Cancel", color = pal.dangerText)
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistSelectDialog(
    probe: ProbeResult,
    config: AppConfig,
    onConfirm: (subFolder: String, selected: List<PlaylistEntryItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val isAr = config.language != "en"
    var subFolder by remember { mutableStateOf(TempFileCleaner.sanitizeFolderName(probe.title)) }
    var search by remember { mutableStateOf("") }
    val selectedMap = remember(probe.url) {
        mutableStateMapOf<Int, Boolean>().apply {
            probe.entries.forEach { put(it.index, true) }
        }
    }

    val filtered = remember(search, probe.entries) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) probe.entries else probe.entries.filter { it.title.lowercase().contains(q) }
    }
    val selectedCount = selectedMap.values.count { it }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.card,
            border = BorderStroke(1.dp, pal.borderStrong),
            modifier = Modifier.fillMaxWidth(0.95f)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${probe.title} (${probe.entries.size})",
                    color = pal.accentText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedTextField(
                    value = subFolder,
                    onValueChange = { subFolder = it },
                    label = { Text(if (isAr) "اسم مجلد البلايليست" else "Playlist Subfolder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text(if (isAr) "بحث..." else "Search...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { probe.entries.forEach { selectedMap[it.index] = true } }) {
                        Text(BarqStrings.get(config.language, "pl_sel_all"))
                    }
                    TextButton(onClick = { probe.entries.forEach { selectedMap[it.index] = false } }) {
                        Text(BarqStrings.get(config.language, "pl_clear"))
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 310.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered, key = { it.index }) { entry ->
                        val checked = selectedMap[entry.index] == true
                        val estBytes = entry.sizeBytes ?: FormatHelper.estimateSizeBytes(
                            entry.duration, config.quality, config.codec, config.fpsPref
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(pal.cardAlt)
                                .clickable { selectedMap[entry.index] = !checked }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { selectedMap[entry.index] = it })
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "${ltr("#${entry.index}")}  ${entry.title}",
                                    color = pal.text,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sz = estBytes?.let { FormatHelper.formatBytes(it.toDouble()) } ?: "—"
                                Text(
                                    text = "${FormatHelper.formatDuration(entry.duration)}  •  $sz",
                                    color = pal.textMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) {
                        Text(BarqStrings.get(config.language, "btn_cancel"), color = pal.dangerText)
                    }
                    Button(
                        enabled = selectedCount > 0,
                        onClick = {
                            val chosen = probe.entries.filter { selectedMap[it.index] == true }
                            onConfirm(subFolder, chosen)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn)
                    ) {
                        Text("${BarqStrings.get(config.language, "pl_dl_selected")} ($selectedCount)")
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadOptionsDialog(
    initial: TaskCustomOptions,
    config: AppConfig,
    isEditingExisting: Boolean = false,
    onSave: (TaskCustomOptions) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val isAr = config.language != "en"
    var fileName by remember { mutableStateOf(initial.customFileName) }
    var clip by remember { mutableStateOf(initial.clipSection) }
    var quality by remember { mutableStateOf(initial.qualityKey.ifBlank { config.quality }) }
    var segmentsText by remember { mutableStateOf((initial.segmentsCount ?: config.segmentsCount).toString()) }
    var speedText by remember { mutableStateOf((initial.speedLimitKbps ?: config.speedLimitKbps).toString()) }
    var aiMode by remember {
        mutableStateOf(
            when (initial.autoRemoveMusic) {
                true -> "on"
                false -> "off"
                null -> "default"
            }
        )
    }
    var useArchive by remember { mutableStateOf(initial.useArchive ?: config.useArchive) }
    var qMenu by remember { mutableStateOf(false) }
    var aiMenu by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.card,
            border = BorderStroke(1.dp, pal.borderStrong),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = BarqStrings.get(config.language, if (isEditingExisting) "opts_edit_task" else "opts_title"),
                    color = pal.accentText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp
                )
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text(BarqStrings.get(config.language, "opts_filename")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = clip,
                    onValueChange = { clip = it },
                    label = { Text(BarqStrings.get(config.language, "opts_clip")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Box {
                    val qLbl = QUALITY_ITEMS.firstOrNull { it.first == quality }?.let { if (isAr) it.second else it.third } ?: quality
                    OutlinedButton(onClick = { qMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("${BarqStrings.get(config.language, "lbl_quality")}: $qLbl", color = pal.text)
                    }
                    DropdownMenu(expanded = qMenu, onDismissRequest = { qMenu = false }) {
                        QUALITY_ITEMS.forEach { (k, ar, en) ->
                            DropdownMenuItem(text = { Text(if (isAr) ar else en) }, onClick = { quality = k; qMenu = false })
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = segmentsText,
                        onValueChange = { segmentsText = it.filter(Char::isDigit).take(2) },
                        label = { Text(if (isAr) "الأجزاء (1-16)" else "Fragments") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = speedText,
                        onValueChange = { speedText = it.filter(Char::isDigit).take(6) },
                        label = { Text(if (isAr) "السرعة KB/s" else "Speed KB/s") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // تخصيص إزالة الموسيقى (AI) لهذا التحميل
                Box {
                    val aiOptions = listOf(
                        "default" to (if (isAr) {
                            if (config.autoRemoveMusic) "حسب الإعداد العام (مفعّل)" else "حسب الإعداد العام (معطّل)"
                        } else {
                            if (config.autoRemoveMusic) "Follow global (On)" else "Follow global (Off)"
                        }),
                        "on" to (if (isAr) "تفعيل إزالة الموسيقى لهذا التحميل ✨" else "Enable AI music removal ✨"),
                        "off" to (if (isAr) "تعطيل لهذا التحميل" else "Disable for this download")
                    )
                    val curAiLbl = aiOptions.firstOrNull { it.first == aiMode }?.second ?: ""
                    OutlinedButton(onClick = { aiMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("${BarqStrings.get(config.language, "sec_ai")}: $curAiLbl", color = pal.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = aiMenu, onDismissRequest = { aiMenu = false }) {
                        aiOptions.forEach { (k, lbl) ->
                            DropdownMenuItem(text = { Text(lbl) }, onClick = { aiMode = k; aiMenu = false })
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { useArchive = !useArchive }) {
                    Checkbox(checked = useArchive, onCheckedChange = { useArchive = it })
                    Text(BarqStrings.get(config.language, "chk_enable_archive"), color = pal.text, fontSize = 13.sp)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (!isEditingExisting) {
                        TextButton(onClick = onReset) {
                            Text(BarqStrings.get(config.language, "btn_reset"), color = pal.warnText)
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = onDismiss) { Text(BarqStrings.get(config.language, "btn_cancel"), color = pal.textMuted) }
                        Button(
                            onClick = {
                                val seg = segmentsText.toIntOrNull()?.coerceIn(1, 16)
                                val spd = speedText.toIntOrNull()?.coerceAtLeast(0)
                                val aiOpt = when (aiMode) { "on" -> true; "off" -> false; else -> null }
                                onSave(
                                    TaskCustomOptions(
                                        customFileName = fileName.trim(),
                                        qualityKey = if (isEditingExisting || quality != config.quality) quality else "",
                                        segmentsCount = if (isEditingExisting || (seg != null && seg != config.segmentsCount)) seg else null,
                                        speedLimitKbps = if (isEditingExisting || (spd != null && spd != config.speedLimitKbps)) spd else null,
                                        clipSection = clip.trim(),
                                        autoRemoveMusic = aiOpt,
                                        useArchive = if (isEditingExisting || useArchive != config.useArchive) useArchive else null
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn)
                        ) {
                            Text(BarqStrings.get(config.language, "btn_save"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ThemePickerDialog(
    currentThemeKey: String,
    lang: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val isAr = lang != "en"
    val sysDark = isSystemInDarkTheme()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.card,
            border = BorderStroke(1.dp, pal.borderStrong),
            modifier = Modifier.fillMaxWidth(0.92f)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = BarqStrings.get(lang, "lbl_theme"),
                    color = pal.accentText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                HorizontalDivider(color = pal.border)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(BarqThemes.catalog) { meta ->
                        val preview = BarqThemes.resolve(meta.key, sysDark)
                        val selected = currentThemeKey == meta.key
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) pal.accentSoft else pal.cardAlt)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) pal.accent else pal.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelect(meta.key) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(preview.card)
                                    .border(1.dp, preview.borderStrong, RoundedCornerShape(7.dp))
                                    .padding(4.dp)
                            ) {
                                Box(Modifier.weight(1f).height(20.dp).background(preview.bg, RoundedCornerShape(3.dp)))
                                Spacer(Modifier.width(2.dp))
                                Box(Modifier.weight(1f).height(20.dp).background(preview.accent, RoundedCornerShape(3.dp)))
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = if (isAr) meta.arName else meta.enName,
                                color = if (selected) pal.accentText else pal.text,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(BarqStrings.get(lang, "btn_cancel"), color = pal.textMuted)
                }
            }
        }
    }
}