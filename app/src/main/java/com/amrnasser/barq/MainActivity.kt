package com.amrnasser.barq

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.amrnasser.barq.data.MediaStorageHelper
import com.amrnasser.barq.i18n.BarqStrings
import com.amrnasser.barq.models.TaskCustomOptions
import com.amrnasser.barq.ui.BarqViewModel
import com.amrnasser.barq.ui.dialogs.AppUpdateDialog
import com.amrnasser.barq.ui.dialogs.ArchiveViewerDialog
import com.amrnasser.barq.ui.dialogs.CookieLoginDialog
import com.amrnasser.barq.ui.dialogs.DownloadOptionsDialog
import com.amrnasser.barq.ui.dialogs.LibraryDetailDialog
import com.amrnasser.barq.ui.dialogs.PlaylistSelectDialog
import com.amrnasser.barq.ui.dialogs.QualitySelectDialog
import com.amrnasser.barq.ui.dialogs.ShareQuickSheetDialog
import com.amrnasser.barq.ui.dialogs.ThemePickerDialog
import com.amrnasser.barq.ui.screens.DownloadsScreen
import com.amrnasser.barq.ui.screens.LibraryScreen
import com.amrnasser.barq.ui.screens.SettingsScreen
import com.amrnasser.barq.ui.screens.openMediaFile
import com.amrnasser.barq.ui.theme.BarqTheme
import com.amrnasser.barq.ui.theme.LocalBarqPalette
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_PREFILL_URL = "com.amrnasser.barq.EXTRA_PREFILL_URL"
        const val EXTRA_AUTO_INSPECT = "com.amrnasser.barq.EXTRA_AUTO_INSPECT"
    }

    private val vm: BarqViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNeededPermissions()
        handleIncomingIntent(intent)

        setContent {
            val cfg by vm.config.collectAsState()
            val dir = if (cfg.language == "en") LayoutDirection.Ltr else LayoutDirection.Rtl

            BarqTheme(themePref = cfg.theme) {
                val pal = LocalBarqPalette.current
                val view = LocalView.current
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !pal.isDark
                    controller.isAppearanceLightNavigationBars = !pal.isDark
                }

                CompositionLocalProvider(LocalLayoutDirection provides dir) {
                    BarqRootScreen(vm = vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val prefill = intent?.getStringExtra(EXTRA_PREFILL_URL)
        if (!prefill.isNullOrBlank()) {
            val autoInspect = intent.getBooleanExtra(EXTRA_AUTO_INSPECT, false)
            vm.openFromShareSheet(prefill, autoInspect)
            return
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            vm.onSharedTextReceived(intent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            perms += Manifest.permission.WRITE_EXTERNAL_STORAGE
        }
        if (perms.isNotEmpty()) {
            permissionLauncher.launch(perms.toTypedArray())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarqRootScreen(vm: BarqViewModel) {
    val pal = LocalBarqPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val cfg by vm.config.collectAsState()
    val aiState by vm.aiState.collectAsState()
    val libCount = vm.libraryRecords.collectAsState().value.size
    val snackbarMsg by vm.snackbarMsg.collectAsState()
    val qualityPrompt by vm.activeQualityPrompt.collectAsState()
    val playlistProbe by vm.playlistProbe.collectAsState()
    val shareUrl by vm.shareSheetUrl.collectAsState()
    val showOptions by vm.showOptionsDialog.collectAsState()
    val editingTask by vm.editingTask.collectAsState()
    val showThemes by vm.showThemeDialog.collectAsState()
    val showCookieWeb by vm.showCookieWebDialog.collectAsState()
    val selectedLibRec by vm.selectedLibraryRecord.collectAsState()
    val showArchive by vm.showArchiveDialog.collectAsState()
    val archiveLines by vm.archiveLines.collectAsState()
    val availableUpdate by vm.availableUpdate.collectAsState()
    val updateProgress by vm.updateDownloadProgress.collectAsState()
    val pendingOpts by vm.pendingOptions.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        delay(2500L)
        if (vm.config.value.autoCheckAppUpdate) {
            vm.checkForAppUpdate(silent = true)
        }
    }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let {
            snackbarHostState.showSnackbar(it)
            vm.consumeSnackbar()
        }
    }

    Scaffold(
        containerColor = pal.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pal.surface,
                    titleContentColor = pal.text
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_barq_logo),
                            contentDescription = "Barq",
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = BarqStrings.get(cfg.language, "app_full_title"),
                            color = pal.accentText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = pal.surface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                    label = { Text(BarqStrings.get(cfg.language, "tab_dl")) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.VideoLibrary, contentDescription = null) },
                    label = { Text("${BarqStrings.get(cfg.language, "tab_lib")} ($libCount)") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text(BarqStrings.get(cfg.language, "tab_set")) }
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (selectedTab) {
                0 -> DownloadsScreen(vm)
                1 -> LibraryScreen(vm)
                2 -> SettingsScreen(vm)
            }
        }
    }

    shareUrl?.let { url ->
        ShareQuickSheetDialog(
            url = url,
            config = cfg,
            onDownloadNow = { q ->
                selectedTab = 0
                vm.startDownloadFromInput(overrideUrl = url, overrideQuality = q)
            },
            onInspect = {
                selectedTab = 0
                vm.inspectUrl(overrideUrl = url)
            },
            onDismiss = { vm.dismissShareSheet() }
        )
    }

    qualityPrompt?.let { payload ->
        QualitySelectDialog(
            payload = payload,
            lang = cfg.language,
            onSelected = { vm.submitQualityChoice(it) },
            onCancel = { vm.submitQualityChoice(null) }
        )
    }

    playlistProbe?.let { probe ->
        PlaylistSelectDialog(
            probe = probe,
            config = cfg,
            onConfirm = { sub, chosen -> vm.enqueuePlaylistSelection(probe.title, sub, chosen) },
            onDismiss = { vm.dismissPlaylistDialog() }
        )
    }

    if (showOptions) {
        DownloadOptionsDialog(
            initial = pendingOpts,
            config = cfg,
            isEditingExisting = false,
            onSave = { vm.savePendingOptions(it) },
            onReset = { vm.resetPendingOptions() },
            onDismiss = { vm.setShowOptionsDialog(false) }
        )
    }

    editingTask?.let { task ->
        DownloadOptionsDialog(
            initial = TaskCustomOptions(
                customFileName = task.customFileName,
                qualityKey = task.qualityKey,
                segmentsCount = task.segmentsCount,
                speedLimitKbps = task.speedLimitKbps,
                clipSection = task.clipSection,
                autoRemoveMusic = task.autoRemoveMusicOverride,
                useArchive = task.useArchive
            ),
            config = cfg,
            isEditingExisting = true,
            onSave = { opts -> vm.saveEditedTaskOptions(task.id, opts) },
            onReset = {},
            onDismiss = { vm.dismissEditTask() }
        )
    }

    if (showThemes) {
        ThemePickerDialog(
            currentThemeKey = cfg.theme,
            lang = cfg.language,
            onSelect = { key ->
                vm.updateConfig { it.copy(theme = key) }
                vm.setShowThemeDialog(false)
            },
            onDismiss = { vm.setShowThemeDialog(false) }
        )
    }

    if (showCookieWeb) {
        CookieLoginDialog(
            lang = cfg.language,
            onSaved = { path, count, ua -> vm.onWebCookiesSaved(path, count, ua) },
            onError = { msg -> vm.showCookieError(msg) },
            onDismiss = { vm.setShowCookieWebDialog(false) }
        )
    }

    selectedLibRec?.let { rec ->
        val exists = remember(rec.filePath) { MediaStorageHelper.recordExists(context, rec.filePath) }
        LibraryDetailDialog(
            record = rec,
            config = cfg,
            aiState = aiState,
            exists = exists,
            onPlay = { openMediaFile(context, rec, false) },
            onRemoveMusic = { vm.enqueueLibraryAi(rec) },
            onCancelAi = { vm.cancelCurrentAi() },
            onShare = { openMediaFile(context, rec, true) },
            onCopyUrl = {
                if (rec.webpageUrl.isNotBlank()) {
                    clipboard.setText(AnnotatedString(rec.webpageUrl))
                    vm.showMessage(if (cfg.language == "ar") "تم نسخ الرابط ✓" else "URL copied ✓")
                }
            },
            onDeleteEntry = { vm.removeLibraryItem(rec.id, deleteMediaFile = false) },
            onDeleteDisk = { vm.removeLibraryItem(rec.id, deleteMediaFile = true) },
            onDismiss = { vm.closeLibraryDetails() }
        )
    }

    if (showArchive) {
        ArchiveViewerDialog(
            lines = archiveLines,
            lang = cfg.language,
            onClear = { vm.clearArchive() },
            onDismiss = { vm.dismissArchiveDialog() }
        )
    }

    availableUpdate?.let { upd ->
        AppUpdateDialog(
            info = upd,
            downloadProgress = updateProgress,
            lang = cfg.language,
            onInstall = { vm.downloadAndInstallUpdate() },
            onDismiss = { vm.dismissUpdateDialog() }
        )
    }
}