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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amrnasser.barq.engine.AppUpdateService
import com.amrnasser.barq.i18n.BarqStrings
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.ui.BarqViewModel
import com.amrnasser.barq.ui.dialogs.QUALITY_ITEMS
import com.amrnasser.barq.ui.theme.BarqThemes
import com.amrnasser.barq.ui.theme.LocalBarqPalette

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

@Composable
fun SettingsScreen(vm: BarqViewModel) {
    val pal = LocalBarqPalette.current
    val cfg by vm.config.collectAsState()
    val isUpdating by vm.isUpdatingEngine.collectAsState()
    val isCheckingAppUpd by vm.isCheckingUpdate.collectAsState()
    val archiveCount by vm.archiveCount.collectAsState()
    val isAr = cfg.language != "en"

    LaunchedEffect(Unit) { vm.refreshArchiveCount() }

    val cookiesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCookies(uri)
    }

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

        // 4) الترجمة والبيانات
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

        // 5) الأرشيف (Archive)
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

        // 6) الشبكة والكوكيز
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Cookie, contentDescription = null, tint = pal.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (cfg.cookiesFilePath.isNotBlank())
                            (if (isAr) "ملف cookies.txt جاهز ✓" else "cookies.txt imported ✓")
                        else
                            (if (isAr) "بدون ملف كوكيز" else "No cookies file"),
                        color = if (cfg.cookiesFilePath.isNotBlank()) pal.accentText else pal.textMuted,
                        fontSize = 13.sp
                    )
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

        // 7) إزالة الموسيقى بالـ AI (تمهيد المرحلة 3)
        SectionCard(title = BarqStrings.get(cfg.language, "sec_ai"), accentSecondary = true) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = pal.secondaryText, modifier = Modifier.size(22.dp))
                Text(BarqStrings.get(cfg.language, "ai_stage3_note"), color = pal.textMuted, fontSize = 12.5.sp)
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