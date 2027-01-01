package com.amrnasser.barq.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amrnasser.barq.data.WebCookieExporter
import com.amrnasser.barq.engine.AiVocalSeparator
import com.amrnasser.barq.engine.AppUpdateService
import com.amrnasser.barq.i18n.BarqStrings
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.models.FormatHelper
import com.amrnasser.barq.ui.BarqViewModel
import com.amrnasser.barq.ui.dialogs.QUALITY_ITEMS
import com.amrnasser.barq.ui.theme.BarqThemes
import com.amrnasser.barq.ui.theme.LocalBarqPalette
import java.util.Locale

private val MISSING_POLICIES = listOf(
    Triple("ask", "السؤال كل مرة (افتراضي)", "Ask every time (Default)"),
    Triple("highest", "أعلى جودة متاحة", "Highest available"),
    Triple("lowest", "أقل جودة متاحة", "Lowest available"),
    Triple("next_higher", "الأعلى مباشرةً (أو السؤال)", "Next higher (or ask)"),
    Triple("next_lower", "الأقل مباشرةً (أو السؤال)", "Next lower (or ask)")
)

private val CODEC_ITEMS = listOf(
    Triple("vp9", "أصغر حجم (VP9 أولاً)", "Smallest Size (VP9)"),
    Triple("h264", "أعلى توافق (H.264 أولاً)", "Best Compatibility (H.264)")
)

private val AUDIO_LANGS = listOf(
    Triple("original", "الصوت الأصلي", "Original Audio"),
    Triple("ar", "العربية (ar)", "Arabic (ar)"),
    Triple("en", "الإنجليزية (en)", "English (en)"),
    Triple("fr", "الفرنسية (fr)", "French (fr)"),
    Triple("es", "الإسبانية (es)", "Spanish (es)"),
    Triple("tr", "التركية (tr)", "Turkish (tr)")
)

private val UPDATE_CHANNELS = listOf(
    Triple("stable", "stable (مستقر)", "stable"),
    Triple("nightly", "nightly (يومي)", "nightly"),
    Triple("master", "master (أحدث كود)", "master")
)

private val AI_OVERLAP_ITEMS = listOf(
    Triple("0.25", "سريع — موصى به (0.25)", "Fast — Recommended (0.25)"),
    Triple("0.50", "متوازن (0.50)", "Balanced (0.50)"),
    Triple("0.75", "دقة عالية — أبطأ (0.75)", "High Accuracy — Slower (0.75)")
)

private val AI_SAVE_MODES = listOf(
    Triple("keep", "حفظ نسخة (_NoMusic) والإبقاء على الأصلي", "Save copy (_NoMusic) & keep original"),
    Triple("replace", "استبدال الملف الأصلي", "Replace original file")
)

private val AI_DEVICES = listOf(
    Triple("auto", "تلقائي (CPU لـ INT8 و XNNPACK لـ FP32)", "Auto (CPU for INT8, XNNPACK for FP32)"),
    Triple("xnnpack", "XNNPACK (الأسرع لموديلات FP32 على ARM)", "XNNPACK (Best for FP32 on ARM)"),
    Triple("cpu", "المعالج (CPU — الأفضل لـ INT8 والأكثر استقراراً)", "CPU (Best for INT8 & Most Stable)"),
    Triple("nnapi", "تسريع العتاد (NNAPI — مع تراجع تلقائي)", "Hardware NNAPI (auto fallback)")
)

@Composable
fun SettingsScreen(vm: BarqViewModel) {
    val pal = LocalBarqPalette.current
    val context = LocalContext.current
    val cfg by vm.config.collectAsState()
    val aiState by vm.aiState.collectAsState()
    val benchState by vm.aiBenchState.collectAsState()
    val isUpdating by vm.isUpdatingEngine.collectAsState()
    val ytdlpVer by vm.ytdlpVersion.collectAsState()
    val isCheckingAppUpd by vm.isCheckingUpdate.collectAsState()
    val archiveCount by vm.archiveCount.collectAsState()
    val isAr = cfg.language != "en"

    var benchDur by remember { mutableIntStateOf(30) }
    var benchSrc by remember { mutableStateOf("library") }

    LaunchedEffect(Unit) { vm.refreshArchiveCount() }

    val cookiesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCookies(uri)
    }

    val selectedModelSpec = remember(cfg.aiModel) { AiVocalSeparator.specFor(cfg.aiModel) }
    val modelInstalled = remember(cfg.aiModel, aiState.modelVersionTick) {
        AiVocalSeparator.isModelDownloaded(context, selectedModelSpec.fileName)
    }
    val aiEstText = remember(cfg.aiModel, cfg.aiOverlap, cfg.aiDevice, cfg.aiThreads, cfg.language) {
        AiVocalSeparator.estimateIsolationInfo(cfg).first
    }
    val previewFile = remember(benchState.result) { AiVocalSeparator.getBenchmarkPreviewFile(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1) عام والمظهر
        SectionCard(title = BarqStrings.get(cfg.language, "sec_general")) {
            val currentThemeMeta = BarqThemes.catalog.firstOrNull { it.key == cfg.theme }
            Row(
                Modifier.fillMaxWidth().clickable { vm.setShowThemeDialog(true) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = pal.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(BarqStrings.get(cfg.language, "lbl_theme"), color = pal.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text(
                            currentThemeMeta?.let { if (isAr) it.arName else it.enName } ?: cfg.theme,
                            color = pal.textMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            HorizontalDivider(color = pal.border)
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_lang"),
                selectedKey = cfg.language,
                options = listOf(Triple("ar", "العربية", "Arabic"), Triple("en", "English", "English")),
                isAr = isAr,
                onSelect = { lang -> vm.updateConfig { it.copy(language = lang) } }
            )
        }

        // 2) التحميل والأداء
        SectionCard(title = BarqStrings.get(cfg.language, "sec_download")) {
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_parallel"),
                selectedKey = cfg.maxConcurrentDownloads.toString(),
                options = (1..10).map { Triple(it.toString(), it.toString(), it.toString()) },
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(maxConcurrentDownloads = v.toIntOrNull() ?: 2) } }
            )
            HorizontalDivider(color = pal.border)
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_segments"),
                selectedKey = cfg.segmentsCount.toString(),
                options = (1..16).map { Triple(it.toString(), it.toString(), it.toString()) },
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(segmentsCount = v.toIntOrNull() ?: 4) } }
            )
            HorizontalDivider(color = pal.border)
            NumberSettingField(
                label = BarqStrings.get(cfg.language, "lbl_speed_limit"),
                value = cfg.speedLimitKbps,
                onSave = { v -> vm.updateConfig { it.copy(speedLimitKbps = v) } }
            )
            HorizontalDivider(color = pal.border)
            NumberSettingField(
                label = BarqStrings.get(cfg.language, "lbl_max_pl_videos"),
                value = cfg.maxPlaylistVideos,
                onSave = { v -> vm.updateConfig { it.copy(maxPlaylistVideos = v) } }
            )
        }

        // 3) الجودة والصوت
        SectionCard(title = BarqStrings.get(cfg.language, "sec_quality")) {
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_def_quality"),
                selectedKey = cfg.quality,
                options = QUALITY_ITEMS,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(quality = v) } }
            )
            HorizontalDivider(color = pal.border)
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_missing_quality"),
                selectedKey = cfg.missingQualityPolicy,
                options = MISSING_POLICIES,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(missingQualityPolicy = v) } }
            )
            HorizontalDivider(color = pal.border)
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_codec"),
                selectedKey = cfg.codec,
                options = CODEC_ITEMS,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(codec = v) } }
            )
            HorizontalDivider(color = pal.border)
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_audio_lang"),
                selectedKey = cfg.audioLang,
                options = AUDIO_LANGS,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(audioLang = v) } }
            )
        }

        // 4) إزالة الموسيقى بالذكاء الاصطناعي (ONNX Runtime Mobile)
        SectionCard(title = BarqStrings.get(cfg.language, "sec_ai"), accentSecondary = true) {
            SwitchRow(BarqStrings.get(cfg.language, "chk_auto_nomusic"), cfg.autoRemoveMusic) { v ->
                vm.updateConfig { it.copy(autoRemoveMusic = v) }
            }
            HorizontalDivider(color = pal.border)

            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_ai_model"),
                selectedKey = cfg.aiModel,
                options = AiVocalSeparator.models.map { Triple(it.fileName, it.arTitle, it.enTitle) },
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(aiModel = v) } }
            )

            Surface(
                shape = RoundedCornerShape(9.dp),
                color = pal.cardAlt,
                border = BorderStroke(1.dp, if (modelInstalled) pal.secondaryLight else pal.border),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            if (modelInstalled) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = pal.accentText, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isAr) "الموديل مثبّت وجاهز (~${selectedModelSpec.approxMb} MB)" else "Model ready (~${selectedModelSpec.approxMb} MB)",
                                    color = pal.accentText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Text(
                                    text = if (isAr) "غير محمّل (~${selectedModelSpec.approxMb} MB — يُحمّل مرة واحدة)" else "Not downloaded (~${selectedModelSpec.approxMb} MB)",
                                    color = pal.warnText,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        if (modelInstalled) {
                            TextButton(onClick = { vm.deleteAiModel(selectedModelSpec.fileName) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, tint = pal.dangerText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(BarqStrings.get(cfg.language, "btn_ai_del_model"), color = pal.dangerText, fontSize = 12.sp)
                            }
                        } else {
                            Button(
                                enabled = !aiState.isDownloadingModel,
                                onClick = { vm.downloadAiModel(selectedModelSpec.fileName) },
                                colors = ButtonDefaults.buttonColors(containerColor = pal.secondary, contentColor = pal.secondaryOn)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(BarqStrings.get(cfg.language, "btn_ai_dl_model"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (aiState.isDownloadingModel) {
                        LinearProgressIndicator(
                            progress = { (aiState.modelDownloadProgress / 100f).coerceIn(0f, 1f) },
                            color = pal.secondary,
                            trackColor = pal.progBg,
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Text(aiState.modelDownloadStatus, color = pal.secondaryText, fontSize = 11.5.sp)
                    }
                }
            }

            HorizontalDivider(color = pal.border)
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_ai_overlap"),
                selectedKey = cfg.aiOverlap,
                options = AI_OVERLAP_ITEMS,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(aiOverlap = v) } }
            )
            HorizontalDivider(color = pal.border)
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_ai_save_mode"),
                selectedKey = cfg.aiSaveMode,
                options = AI_SAVE_MODES,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(aiSaveMode = v) } }
            )
            HorizontalDivider(color = pal.border)
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_ai_device"),
                selectedKey = cfg.aiDevice,
                options = AI_DEVICES,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(aiDevice = v) } }
            )
            HorizontalDivider(color = pal.border)
            val totalCores = remember { Runtime.getRuntime().availableProcessors().coerceAtLeast(1) }
            val threadOpts = remember(totalCores) {
                buildList {
                    add(Triple("0", "تلقائي ($totalCores أنوية)", "Auto ($totalCores cores)"))
                    for (n in 1..totalCores) add(Triple(n.toString(), "$n", "$n"))
                }
            }
            DropdownSettingRow(
                label = BarqStrings.get(cfg.language, "lbl_ai_threads"),
                selectedKey = cfg.aiThreads.toString(),
                options = threadOpts,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(aiThreads = v.toIntOrNull() ?: 0) } }
            )

            Text(aiEstText, color = pal.textMuted, fontSize = 11.5.sp, modifier = Modifier.padding(vertical = 4.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = pal.cardAlt,
                border = BorderStroke(1.dp, pal.border),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = pal.secondaryText, modifier = Modifier.size(18.dp))
                        Text(BarqStrings.get(cfg.language, "lbl_ai_bench"), color = pal.text, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                    DropdownSettingRow(
                        label = if (isAr) "مدة العينة" else "Sample Length",
                        selectedKey = benchDur.toString(),
                        options = listOf(
                            Triple("30", "30 ثانية (الأسرع)", "30 Seconds (Fastest)"),
                            Triple("60", "60 ثانية (أدق)", "60 Seconds (More Accurate)")
                        ),
                        isAr = isAr,
                        onSelect = { benchDur = it.toIntOrNull() ?: 30 }
                    )
                    DropdownSettingRow(
                        label = if (isAr) "مصدر العينة" else "Sample Source",
                        selectedKey = benchSrc,
                        options = listOf(
                            Triple("library", "آخر ملف في المكتبة (إن وُجد)", "Latest Library Media (if any)"),
                            Triple("synthetic", "صوت تجريبي مولّد", "Generated Test Audio")
                        ),
                        isAr = isAr,
                        onSelect = { benchSrc = it }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { vm.toggleAiBenchmark(benchDur, benchSrc == "library") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (benchState.isRunning) pal.dangerBg else pal.secondary,
                                contentColor = if (benchState.isRunning) pal.dangerText else pal.secondaryOn
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (benchState.isRunning) Icons.Rounded.Stop else Icons.Rounded.Speed,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                BarqStrings.get(cfg.language, if (benchState.isRunning) "btn_ai_bench_stop" else "btn_ai_bench_run"),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                        }
                        if (!benchState.isRunning && previewFile.exists()) {
                            OutlinedButton(
                                onClick = { openLocalAudioFile(context, previewFile, "Barq AI Benchmark") }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(BarqStrings.get(cfg.language, "btn_ai_bench_play"), fontSize = 12.sp)
                            }
                        }
                    }

                    if (benchState.isRunning) {
                        LinearProgressIndicator(
                            progress = { (benchState.progress / 100f).coerceIn(0f, 1f) },
                            color = pal.secondary,
                            trackColor = pal.progBg,
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Text(benchState.statusText, color = pal.secondaryText, fontSize = 11.5.sp)
                    } else if (benchState.error.isNotBlank()) {
                        Text(benchState.error, color = pal.dangerText, fontSize = 11.5.sp)
                    } else if (benchState.result != null) {
                        val r = benchState.result!!
                        val ratioStr = ltr(String.format(Locale.US, "%.2fx", r.ratio))
                        val est4m = FormatHelper.formatDuration(r.ratio * 240.0)
                        val summary = if (isAr) {
                            "✓ النتيجة (${r.activeProvider}): عزل ${FormatHelper.formatDuration(r.sampleSeconds)} استغرق ${FormatHelper.formatDuration(r.elapsedSeconds)} • السرعة $ratioStr • ملف 4 دقائق ≈ $est4m"
                        } else {
                            "✓ Result (${r.activeProvider}): ${FormatHelper.formatDuration(r.sampleSeconds)} took ${FormatHelper.formatDuration(r.elapsedSeconds)} • Ratio $ratioStr • 4m file ≈ $est4m"
                        }
                        Text(summary, color = pal.accentText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 5) الترجمة والبيانات
        SectionCard(title = BarqStrings.get(cfg.language, "sec_meta")) {
            SwitchRow(BarqStrings.get(cfg.language, "chk_embed_meta"), cfg.embedMetadata) { v ->
                vm.updateConfig { it.copy(embedMetadata = v) }
            }
            SwitchRow(BarqStrings.get(cfg.language, "chk_embed_thumb"), cfg.embedThumbnail) { v ->
                vm.updateConfig { it.copy(embedThumbnail = v) }
            }
            SwitchRow(BarqStrings.get(cfg.language, "chk_write_desc"), cfg.writeDescription) { v ->
                vm.updateConfig { it.copy(writeDescription = v) }
            }
            SwitchRow(BarqStrings.get(cfg.language, "chk_write_json"), cfg.writeInfoJson) { v ->
                vm.updateConfig { it.copy(writeInfoJson = v) }
            }
            SwitchRow(BarqStrings.get(cfg.language, "chk_write_comments"), cfg.writeComments) { v ->
                vm.updateConfig { it.copy(writeComments = v) }
            }
            if (cfg.writeComments) {
                NumberSettingField(
                    label = BarqStrings.get(cfg.language, "lbl_max_comments"),
                    value = cfg.maxComments,
                    onSave = { v -> vm.updateConfig { it.copy(maxComments = v) } }
                )
            }
            HorizontalDivider(color = pal.border)
            SwitchRow(BarqStrings.get(cfg.language, "chk_dl_subs"), cfg.downloadSubtitles) { v ->
                vm.updateConfig { it.copy(downloadSubtitles = v) }
            }
            if (cfg.downloadSubtitles) {
                SwitchRow(BarqStrings.get(cfg.language, "chk_dl_auto_subs"), cfg.downloadAutoSubtitles) { v ->
                    vm.updateConfig { it.copy(downloadAutoSubtitles = v) }
                }
                SwitchRow(BarqStrings.get(cfg.language, "chk_embed_subs"), cfg.embedSubtitles) { v ->
                    vm.updateConfig { it.copy(embedSubtitles = v) }
                }
                OutlinedTextField(
                    value = cfg.subtitleLangs,
                    onValueChange = { v -> vm.updateConfig { it.copy(subtitleLangs = v) } },
                    label = { Text(BarqStrings.get(cfg.language, "lbl_sub_langs")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
            }
        }

        // 6) الأرشيف
        SectionCard(title = BarqStrings.get(cfg.language, "sec_archive")) {
            SwitchRow(BarqStrings.get(cfg.language, "chk_enable_archive"), cfg.useArchive) { v ->
                vm.updateConfig { it.copy(useArchive = v) }
            }
            HorizontalDivider(color = pal.border)
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Archive, contentDescription = null, tint = pal.accent, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isAr) "المسجّل في الأرشيف: $archiveCount" else "Recorded entries: $archiveCount",
                        color = pal.textMuted,
                        fontSize = 12.5.sp
                    )
                }
                OutlinedButton(onClick = { vm.openArchiveDialog() }) {
                    Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(BarqStrings.get(cfg.language, "btn_view_archive"), fontSize = 12.sp)
                }
            }
        }

        // 7) الشبكة والكوكيز
        SectionCard(title = BarqStrings.get(cfg.language, "sec_network")) {
            SwitchRow(BarqStrings.get(cfg.language, "chk_proxy"), cfg.useProxy) { v ->
                vm.updateConfig { it.copy(useProxy = v) }
            }
            if (cfg.useProxy) {
                OutlinedTextField(
                    value = cfg.proxyUrl,
                    onValueChange = { v -> vm.updateConfig { it.copy(proxyUrl = v) } },
                    label = { Text(BarqStrings.get(cfg.language, "lbl_proxy_url")) },
                    placeholder = { Text("http://127.0.0.1:10808") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                )
            }
            HorizontalDivider(color = pal.border)
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val loggedSites = remember(cfg.cookiesFilePath) {
                    WebCookieExporter.detectLoggedInSites(cfg.cookiesFilePath)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Cookie, contentDescription = null, tint = pal.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (cfg.cookiesFilePath.isNotBlank())
                                (if (isAr) "ملف cookies.txt جاهز ✓" else "cookies.txt imported ✓")
                            else
                                (if (isAr) "بدون ملف كوكيز" else "No cookies file"),
                            color = if (cfg.cookiesFilePath.isNotBlank()) pal.accentText else pal.textMuted,
                            fontSize = 13.sp
                        )
                        if (cfg.cookiesFilePath.isNotBlank()) {
                            Text(
                                text = if (loggedSites.isNotEmpty())
                                    (if (isAr) "جلسات نشطة: ${loggedSites.joinToString(" • ")}" else "Active sessions: ${loggedSites.joinToString(" • ")}")
                                else
                                    (if (isAr) "⚠ لا توجد جلسة دخول فعالة (أعد تسجيل الدخول)" else "⚠ No active login session found"),
                                color = if (loggedSites.isNotEmpty()) pal.textMuted else pal.warnText,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                if (cfg.cookiesFilePath.isNotBlank()) {
                    TextButton(onClick = { vm.clearCookies() }) {
                        Text(if (isAr) "مسح" else "Clear", color = pal.dangerText)
                    }
                }
                OutlinedButton(onClick = { cookiesPicker.launch(arrayOf("text/*", "*/*")) }) {
                    Text(if (isAr) "استيراد" else "Import")
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { vm.setShowCookieWebDialog(true) },
                colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isAr) "تسجيل الدخول وحفظ الكوكيز (متصفح مدمج)" else "Login & Save Cookies (Built-in Browser)",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 8) التنظيف والتحديثات (برق + yt-dlp + Temp)
        SectionCard(title = BarqStrings.get(cfg.language, "sec_maintenance")) {
            Text(
                text = if (isAr) "إصدار برق الحالي: ${ltr("v${AppUpdateService.currentVersionName()}")}"
                else "Current Barq version: v${AppUpdateService.currentVersionName()}",
                color = pal.textMuted,
                fontSize = 12.sp
            )
            SwitchRow(BarqStrings.get(cfg.language, "chk_auto_app_update"), cfg.autoCheckAppUpdate) { v ->
                vm.updateConfig { it.copy(autoCheckAppUpdate = v) }
            }
            OutlinedButton(
                enabled = !isCheckingAppUpd,
                onClick = { vm.checkForAppUpdate(silent = false) },
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isCheckingAppUpd) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(BarqStrings.get(cfg.language, "btn_check_app_update"))
                }
            }
            HorizontalDivider(color = pal.border, modifier = Modifier.padding(vertical = 6.dp))
            if (ytdlpVer.isNotBlank()) {
                Text(
                    text = "yt-dlp: ${ltr(ytdlpVer)}",
                    color = pal.accentText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            SwitchRow(
                if (isAr) "تحديث yt-dlp تلقائياً عند بدء التشغيل" else "Auto-update yt-dlp on startup",
                cfg.autoUpdateYtDlp
            ) { v -> vm.updateConfig { it.copy(autoUpdateYtDlp = v) } }
            DropdownSettingRow(
                label = if (isAr) "فرع تحديث yt-dlp" else "yt-dlp Update Channel",
                selectedKey = cfg.ytdlpChannel,
                options = UPDATE_CHANNELS,
                isAr = isAr,
                onSelect = { v -> vm.updateConfig { it.copy(ytdlpChannel = v) } }
            )
            Spacer(Modifier.height(6.dp))
            Button(
                enabled = !isUpdating,
                onClick = { vm.updateYtDlpNow() },
                colors = ButtonDefaults.buttonColors(containerColor = pal.accent, contentColor = pal.accentOn),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isUpdating) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = pal.accentOn)
                } else {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(BarqStrings.get(cfg.language, "btn_update_ytdlp"), fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { vm.cleanTempFiles() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(BarqStrings.get(cfg.language, "btn_clean_temp"))
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SectionCard(title: String, accentSecondary: Boolean = false, content: @Composable () -> Unit) {
    val pal = LocalBarqPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = pal.card,
        border = BorderStroke(1.dp, pal.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                color = if (accentSecondary) pal.secondaryText else pal.accentText,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp
            )
            Spacer(Modifier.height(4.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val pal = LocalBarqPalette.current
    Row(
        Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = pal.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DropdownSettingRow(
    label: String,
    selectedKey: String,
    options: List<Triple<String, String, String>>,
    isAr: Boolean,
    onSelect: (String) -> Unit
) {
    val pal = LocalBarqPalette.current
    var expanded by remember { mutableStateOf(false) }
    val curText = options.firstOrNull { it.first == selectedKey }?.let { if (isAr) it.second else it.third } ?: selectedKey

    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = true }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = pal.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(curText, color = pal.accentText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (k, ar, en) ->
                DropdownMenuItem(
                    text = { Text(if (isAr) ar else en) },
                    onClick = { onSelect(k); expanded = false }
                )
            }
        }
    }
}

@Composable
private fun NumberSettingField(label: String, value: Int, onSave: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            val digits = raw.filter(Char::isDigit).take(6)
            text = digits
            onSave(digits.toIntOrNull() ?: 0)
        },
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    )
}