package com.amrnasser.barq

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.amrnasser.barq.engine.EngineStatus
import com.amrnasser.barq.engine.QualityResolver
import com.amrnasser.barq.engine.UrlInspector
import com.amrnasser.barq.engine.YtDlpRequestBuilder
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.FormatHelper
import com.amrnasser.barq.models.QualityOptionItem
import com.amrnasser.barq.ui.theme.BarqTheme
import com.amrnasser.barq.ui.theme.LocalBarqPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

class ShareSheetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val rawText = intent?.getStringExtra(Intent.EXTRA_TEXT)
        val url = UrlInspector.extractFirstUrl(rawText)
        if (url.isNullOrBlank()) {
            val isAr = BarqApp.instance.configStore.current().language != "en"
            Toast.makeText(
                this,
                if (isAr) "لم يتم العثور على رابط صالح" else "No valid URL found",
                Toast.LENGTH_SHORT
            ).show()
            finishSilently()
            return
        }

        setContent {
            val cfg by BarqApp.instance.configStore.config.collectAsState()
            val dir = if (cfg.language == "en") LayoutDirection.Ltr else LayoutDirection.Rtl

            BarqTheme(themePref = cfg.theme) {
                val pal = LocalBarqPalette.current
                val view = LocalView.current
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = false
                    controller.isAppearanceLightNavigationBars = !pal.isDark
                }

                CompositionLocalProvider(LocalLayoutDirection provides dir) {
                    ShareOverlaySheet(
                        url = url,
                        config = cfg,
                        onStartDownload = { targetUrl, title, qualityKey, formatSpec ->
                            BarqApp.instance.queueManager.enqueueSingle(
                                url = targetUrl,
                                title = title,
                                overrideQuality = qualityKey,
                                customFormatSpec = formatSpec
                            )
                            val isAr = cfg.language != "en"
                            Toast.makeText(
                                this@ShareSheetActivity,
                                if (isAr) "⚡ برق: بدأ التحميل في الخلفية" else "⚡ Barq: Downloading in background",
                                Toast.LENGTH_SHORT
                            ).show()
                            finishSilently()
                        },
                        onOpenFullApp = { targetUrl, autoInspect ->
                            val i = Intent(this@ShareSheetActivity, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                putExtra(MainActivity.EXTRA_PREFILL_URL, targetUrl)
                                putExtra(MainActivity.EXTRA_AUTO_INSPECT, autoInspect)
                            }
                            startActivity(i)
                            finishSilently()
                        },
                        onDismiss = { finishSilently() }
                    )
                }
            }
        }
    }

    private fun finishSilently() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

private data class SheetOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val sizeText: String,
    val isAudio: Boolean,
    val qualityKey: String,
    val formatSpec: String
)

@Composable
private fun ShareOverlaySheet(
    url: String,
    config: AppConfig,
    onStartDownload: (targetUrl: String, title: String?, qualityKey: String, formatSpec: String) -> Unit,
    onOpenFullApp: (targetUrl: String, autoInspect: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalBarqPalette.current
    val isAr = config.language != "en"
    val scope = rememberCoroutineScope()

    var visible by remember { mutableStateOf(false) }
    var isProbing by remember { mutableStateOf(false) }
    var probeError by remember { mutableStateOf<String?>(null) }
    var videoTitle by remember { mutableStateOf<String?>(null) }
    var videoDuration by remember { mutableStateOf<Double?>(null) }
    var probedOptions by remember { mutableStateOf<List<QualityOptionItem>?>(null) }

    val isPlaylist = remember(url) { UrlInspector.isLikelyPlaylistUrl(url) }
    val singleVideoUrl = remember(url) { UrlInspector.getSingleVideoUrl(url) }
    val effectiveVideoUrl = singleVideoUrl ?: url

    val presetOptions = remember(config.language, config.codec, config.fpsPref, config.audioLang) {
        fun fmt(q: String) = YtDlpRequestBuilder.buildFormatString(q, config.codec, config.fpsPref, config.audioLang)
        listOf(
            SheetOption(
                id = "preset_mp3",
                title = if (isAr) "صوت MP3" else "Classic MP3",
                subtitle = "192kbps • Audio",
                sizeText = "",
                isAudio = true,
                qualityKey = "mp3",
                formatSpec = ""
            ),
            SheetOption(
                id = "preset_best",
                title = if (isAr) "MP4 • أعلى جودة متاحة" else "MP4 • Best Available",
                subtitle = if (isAr) "أعلى دقة متوفرة للفيديو" else "Highest available resolution",
                sizeText = "",
                isAudio = false,
                qualityKey = "best",
                formatSpec = fmt("best")
            ),
            SheetOption(
                id = "preset_1080",
                title = "MP4 • 1080p Full HD",
                subtitle = if (config.codec == "vp9") "VP9 / MP4" else "H.264 / MP4",
                sizeText = "",
                isAudio = false,
                qualityKey = "1080",
                formatSpec = fmt("1080")
            ),
            SheetOption(
                id = "preset_720",
                title = "MP4 • 720p HD",
                subtitle = if (config.codec == "vp9") "VP9 / MP4" else "H.264 / MP4",
                sizeText = "",
                isAudio = false,
                qualityKey = "720",
                formatSpec = fmt("720")
            ),
            SheetOption(
                id = "preset_480",
                title = "MP4 • 480p",
                subtitle = if (isAr) "حجم متوسط" else "Medium size",
                sizeText = "",
                isAudio = false,
                qualityKey = "480",
                formatSpec = fmt("480")
            ),
            SheetOption(
                id = "preset_360",
                title = "MP4 • 360p",
                subtitle = if (isAr) "توفير البيانات" else "Data saver",
                sizeText = "",
                isAudio = false,
                qualityKey = "360",
                formatSpec = fmt("360")
            )
        )
    }

    val displayedOptions: List<SheetOption> = remember(probedOptions, presetOptions) {
        val real = probedOptions
        if (real.isNullOrEmpty()) {
            presetOptions
        } else {
            real.mapIndexed { idx, opt ->
                SheetOption(
                    id = "real_${idx}_${opt.qualityKey}_${opt.codec}_${opt.fps}",
                    title = if (opt.isAudio) opt.label else "MP4 • ${opt.label}",
                    subtitle = if (opt.isAudio) opt.codec else "${ltr(opt.resolution)} • ${opt.fpsDisplay} • ${opt.codecDisplay}",
                    sizeText = opt.sizeDisplay,
                    isAudio = opt.isAudio,
                    qualityKey = opt.qualityKey,
                    formatSpec = opt.formatSpec
                )
            }
        }
    }

    val defaultId = remember(config.quality) {
        when (config.quality) {
            "mp3" -> "preset_mp3"
            "1080" -> "preset_1080"
            "720" -> "preset_720"
            "480" -> "preset_480"
            "360" -> "preset_360"
            else -> "preset_best"
        }
    }
    var selectedId by remember { mutableStateOf(defaultId) }

    val selectedOption = displayedOptions.firstOrNull { it.id == selectedId }
        ?: displayedOptions.firstOrNull { !it.isAudio }
        ?: displayedOptions.first()

    fun dismissSmoothly() {
        scope.launch {
            visible = false
            delay(160)
            onDismiss()
        }
    }

    fun probeRealQualities() {
        if (isProbing) return
        scope.launch {
            isProbing = true
            probeError = null
            val status = BarqApp.instance.queueManager.engineStatus.first { it != EngineStatus.INITIALIZING }
            if (status == EngineStatus.ERROR) {
                isProbing = false
                probeError = if (isAr) "المحرك غير جاهز بعد" else "Engine not ready"
                return@launch
            }
            val res = UrlInspector.probeSingleVideoJson(effectiveVideoUrl, config)
            isProbing = false
            res.onSuccess { root ->
                val title = root["title"]?.jsonPrimitive?.contentOrNull
                if (!title.isNullOrBlank()) videoTitle = title
                videoDuration = root["duration"]?.jsonPrimitive?.doubleOrNull
                val opts = QualityResolver.extractAvailableQualities(root, config.audioLang, config.language)
                if (opts.isNotEmpty()) {
                    probedOptions = opts
                    val bestMatchIdx = opts.indexOfFirst { !it.isAudio && it.qualityKey == config.quality }
                        .takeIf { it >= 0 }
                        ?: opts.indexOfFirst { !it.isAudio }.takeIf { it >= 0 }
                        ?: 0
                    val chosen = opts[bestMatchIdx]
                    selectedId = "real_${bestMatchIdx}_${chosen.qualityKey}_${chosen.codec}_${chosen.fps}"
                } else {
                    probeError = if (isAr) "لم يتم العثور على جودات إضافية" else "No additional formats found"
                }
            }.onFailure { err ->
                probeError = err.message?.take(90) ?: (if (isAr) "تعذر فحص الجودات" else "Failed to fetch qualities")
            }
        }
    }

    LaunchedEffect(Unit) { visible = true }
    BackHandler { dismissSmoothly() }

    Box(modifier = Modifier.fillMaxSize()) {
        // خلفية شفافة معتمة — الضغط عليها يغلق النافذة ويعيدك مباشرة لتطبيقك
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { dismissSmoothly() }
                    )
            )
        }

        // الشاشة السفلية (Bottom Sheet)
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(tween(220)) { it } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(160)) { it } + fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = pal.card,
                border = BorderStroke(1.dp, pal.borderStrong),
                shadowElevation = 18.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // مقبض علوي (Drag Handle)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(pal.borderStrong)
                    )

                    // الشريط العلوي
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_barq_logo),
                            contentDescription = "Barq",
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (isAr) "تحميل" else "Download",
                                color = pal.text,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            val subText = if (videoTitle != null) {
                                val dur = videoDuration?.let { " • ${FormatHelper.formatDuration(it)}" }.orEmpty()
                                "${videoTitle}$dur"
                            } else {
                                ltr(url)
                            }
                            Text(
                                text = subText,
                                color = pal.textMuted,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // فتح داخل التطبيق الكامل (للخيارات الإضافية أو القص)
                        IconButton(
                            onClick = { onOpenFullApp(url, false) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = "More Options",
                                tint = pal.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { dismissSmoothly() },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = pal.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // شريط فحص البلايليست إن وُجدت
                    if (isPlaylist) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = pal.accentSoft,
                            border = BorderStroke(1.dp, pal.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFullApp(url, true) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.PlaylistPlay, contentDescription = null, tint = pal.accentText, modifier = Modifier.size(20.dp))
                                Text(
                                    text = if (isAr) "تم اكتشاف بلايليست — اضغط لاختيار الفيديوهات" else "Playlist detected — tap to select videos",
                                    color = pal.accentText,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // زر اختياري لجلب الجودات والأحجام الفعلية في مكانك
                    if (probedOptions == null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = pal.cardAlt,
                            border = BorderStroke(1.dp, pal.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isProbing) { probeRealQualities() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if (isProbing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = pal.accent
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (isAr) "جاري جلب الجودات والأحجام الفعلية..." else "Fetching real qualities & sizes...",
                                        color = pal.accentText,
                                        fontSize = 12.sp
                                    )
                                } else {
                                    Icon(Icons.Rounded.Search, contentDescription = null, tint = pal.accentText, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isAr) "فحص الجودات والأحجام الفعلية للفيديو" else "Fetch actual video qualities & sizes",
                                        color = pal.accentText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    if (!probeError.isNullOrBlank()) {
                        Text(
                            text = probeError!!,
                            color = pal.warnText,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // قائمة الخيارات مقسّمة لصوت وفيديو (نفس أسلوب Snaptube)
                    val audioItems = displayedOptions.filter { it.isAudio }
                    val videoItems = displayedOptions.filter { !it.isAudio }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 310.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (audioItems.isNotEmpty()) {
                            item {
                                Text(
                                    text = if (isAr) "الصوت" else "Music",
                                    color = pal.textMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                                )
                            }
                            items(audioItems, key = { it.id }) { item ->
                                SheetOptionRow(
                                    option = item,
                                    selected = selectedOption.id == item.id,
                                    onClick = { selectedId = item.id }
                                )
                            }
                        }

                        if (videoItems.isNotEmpty()) {
                            item {
                                HorizontalDivider(
                                    color = pal.border,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                                Text(
                                    text = if (isAr) "الفيديو" else "Video",
                                    color = pal.textMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            items(videoItems, key = { it.id }) { item ->
                                SheetOptionRow(
                                    option = item,
                                    selected = selectedOption.id == item.id,
                                    onClick = { selectedId = item.id }
                                )
                            }
                        }
                    }

                    // زر التحميل الرئيسي العريض بالأسفل
                    Button(
                        onClick = {
                            onStartDownload(
                                effectiveVideoUrl,
                                videoTitle,
                                selectedOption.qualityKey,
                                selectedOption.formatSpec
                            )
                        },
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = pal.accent,
                            contentColor = pal.accentOn
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isAr) "تحميل" else "Download",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetOptionRow(
    option: SheetOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    val pal = LocalBarqPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) pal.accentSoft.copy(alpha = 0.65f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (option.isAudio) Icons.Rounded.MusicNote else Icons.Rounded.Movie,
            contentDescription = null,
            tint = if (selected) pal.accentText else pal.textMuted,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = option.title,
                color = pal.text,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (option.subtitle.isNotBlank()) {
                Text(
                    text = option.subtitle,
                    color = pal.textMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (option.sizeText.isNotBlank() && option.sizeText != "—") {
            Text(
                text = option.sizeText,
                color = pal.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }

        // دائرة الاختيار بعلامة الصح (مثل Snaptube)
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) pal.accent else Color.Transparent)
                .border(
                    width = 1.6.dp,
                    color = if (selected) pal.accent else pal.borderStrong,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = pal.accentOn,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}