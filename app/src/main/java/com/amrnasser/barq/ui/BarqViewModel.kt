package com.amrnasser.barq.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amrnasser.barq.BarqApp
import com.amrnasser.barq.data.MediaStorageHelper
import com.amrnasser.barq.data.WebCookieExporter
import com.amrnasser.barq.engine.AppUpdateInfo
import com.amrnasser.barq.engine.AppUpdateService
import com.amrnasser.barq.engine.UrlInspector
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.DownloadTaskItem
import com.amrnasser.barq.models.FormatHelper
import com.amrnasser.barq.models.LibraryRecord
import com.amrnasser.barq.models.PlaylistEntryItem
import com.amrnasser.barq.models.ProbeResult
import com.amrnasser.barq.models.QualityOptionItem
import com.amrnasser.barq.models.TaskCustomOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BarqViewModel(application: Application) : AndroidViewModel(application) {
    private val app = BarqApp.instance
    val config = app.configStore.config
    val tasks = app.queueManager.tasks
    val engineStatus = app.queueManager.engineStatus
    val engineError = app.queueManager.engineError
    val ytdlpVersion = app.queueManager.ytdlpVersion
    val activeQualityPrompt = app.queueManager.activePrompt
    val libraryRecords = app.libraryStore.records
    val aiState = app.aiQueueManager.state
    val aiBenchState = app.aiQueueManager.benchState

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _pendingOptions = MutableStateFlow(TaskCustomOptions())
    val pendingOptions: StateFlow<TaskCustomOptions> = _pendingOptions.asStateFlow()

    private val _editingTask = MutableStateFlow<DownloadTaskItem?>(null)
    val editingTask: StateFlow<DownloadTaskItem?> = _editingTask.asStateFlow()

    private val _isProbing = MutableStateFlow(false)
    val isProbing: StateFlow<Boolean> = _isProbing.asStateFlow()

    private val _playlistProbe = MutableStateFlow<ProbeResult?>(null)
    val playlistProbe: StateFlow<ProbeResult?> = _playlistProbe.asStateFlow()

    private val _shareSheetUrl = MutableStateFlow<String?>(null)
    val shareSheetUrl: StateFlow<String?> = _shareSheetUrl.asStateFlow()

    private val _showOptionsDialog = MutableStateFlow(false)
    val showOptionsDialog: StateFlow<Boolean> = _showOptionsDialog.asStateFlow()

    private val _showThemeDialog = MutableStateFlow(false)
    val showThemeDialog: StateFlow<Boolean> = _showThemeDialog.asStateFlow()

    private val _showCookieWebDialog = MutableStateFlow(false)
    val showCookieWebDialog: StateFlow<Boolean> = _showCookieWebDialog.asStateFlow()

    private val _selectedLibraryRecord = MutableStateFlow<LibraryRecord?>(null)
    val selectedLibraryRecord: StateFlow<LibraryRecord?> = _selectedLibraryRecord.asStateFlow()

    private val _archiveCount = MutableStateFlow(0)
    val archiveCount: StateFlow<Int> = _archiveCount.asStateFlow()

    private val _showArchiveDialog = MutableStateFlow(false)
    val showArchiveDialog: StateFlow<Boolean> = _showArchiveDialog.asStateFlow()

    private val _archiveLines = MutableStateFlow<List<String>>(emptyList())
    val archiveLines: StateFlow<List<String>> = _archiveLines.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateDownloadProgress = MutableStateFlow<Int?>(null)
    val updateDownloadProgress: StateFlow<Int?> = _updateDownloadProgress.asStateFlow()

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    private val _snackbarMsg = MutableStateFlow<String?>(null)
    val snackbarMsg: StateFlow<String?> = _snackbarMsg.asStateFlow()

    private val _librarySearch = MutableStateFlow("")
    val librarySearch: StateFlow<String> = _librarySearch.asStateFlow()

    private val _libraryFilter = MutableStateFlow("all")
    val libraryFilter: StateFlow<String> = _libraryFilter.asStateFlow()

    init {
        refreshArchiveCount()
        viewModelScope.launch {
            aiState.collect { st ->
                st.lastEventMessage?.let { msg ->
                    _snackbarMsg.value = msg
                    app.aiQueueManager.consumeEventMessage()
                }
            }
        }
    }

    private fun isAr() = config.value.language != "en"
    private fun tr(ar: String, en: String) = if (isAr()) ar else en

    fun setUrlInput(value: String) { _urlInput.value = value }
    fun setLibrarySearch(value: String) { _librarySearch.value = value }
    fun setLibraryFilter(value: String) { _libraryFilter.value = value }
    fun setShowOptionsDialog(show: Boolean) { _showOptionsDialog.value = show }
    fun setShowThemeDialog(show: Boolean) { _showThemeDialog.value = show }
    fun setShowCookieWebDialog(show: Boolean) { _showCookieWebDialog.value = show }
    fun openLibraryDetails(rec: LibraryRecord) { _selectedLibraryRecord.value = rec }
    fun closeLibraryDetails() { _selectedLibraryRecord.value = null }
    fun startEditTask(task: DownloadTaskItem) { _editingTask.value = task }
    fun dismissEditTask() { _editingTask.value = null }
    fun consumeSnackbar() { _snackbarMsg.value = null }
    fun dismissPlaylistDialog() { _playlistProbe.value = null }
    fun dismissShareSheet() { _shareSheetUrl.value = null }
    fun dismissArchiveDialog() { _showArchiveDialog.value = false }
    fun dismissUpdateDialog() {
        if (_updateDownloadProgress.value == null) _availableUpdate.value = null
    }

    fun showMessage(msg: String) { _snackbarMsg.value = msg }

    fun openFromShareSheet(url: String, autoInspect: Boolean) {
        _urlInput.value = url
        if (autoInspect) inspectUrl(url)
    }

    fun onSharedTextReceived(raw: String?) {
        val extracted = UrlInspector.extractFirstUrl(raw) ?: return
        _urlInput.value = extracted
        _shareSheetUrl.value = extracted
    }

    fun updateConfig(transform: (AppConfig) -> AppConfig) {
        viewModelScope.launch {
            app.configStore.update(transform)
            app.queueManager.schedulePending()
        }
    }

    fun savePendingOptions(opts: TaskCustomOptions) {
        _pendingOptions.value = opts
        _showOptionsDialog.value = false
    }

    fun resetPendingOptions() {
        _pendingOptions.value = TaskCustomOptions()
        _showOptionsDialog.value = false
    }

    fun saveEditedTaskOptions(taskId: String, opts: TaskCustomOptions) {
        app.queueManager.applyTaskOptions(taskId, opts)
        _editingTask.value = null
        _snackbarMsg.value = tr("تم تحديث خيارات المهمة ✓", "Task options updated ✓")
    }

    fun startDownloadFromInput(overrideUrl: String? = null, overrideQuality: String? = null) {
        val raw = (overrideUrl ?: _urlInput.value).trim()
        val url = UrlInspector.extractFirstUrl(raw) ?: raw
        if (!UrlInspector.isValidHttpUrl(url)) {
            _snackbarMsg.value = tr("الرابط غير صالح — أدخل رابط http أو https", "Invalid URL — enter a valid http/https link")
            return
        }

        val cfg = config.value
        val customOpts = _pendingOptions.value.takeIf { it.hasAnyOverride }

        if (cfg.playlistMode || UrlInspector.isLikelyPlaylistUrl(url)) {
            inspectUrl(url)
            return
        }

        app.queueManager.enqueueSingle(url, overrideQuality = overrideQuality, customOptions = customOpts)
        _pendingOptions.value = TaskCustomOptions()
        if (overrideUrl == null) _urlInput.value = ""
        _shareSheetUrl.value = null
        _snackbarMsg.value = tr("تمت الإضافة لقائمة التحميل ⚡", "Added to download queue ⚡")
    }

    fun inspectUrl(overrideUrl: String? = null) {
        val raw = (overrideUrl ?: _urlInput.value).trim()
        val url = UrlInspector.extractFirstUrl(raw) ?: raw
        if (!UrlInspector.isValidHttpUrl(url)) {
            _snackbarMsg.value = tr("الرابط غير صالح", "Invalid URL")
            return
        }
        _shareSheetUrl.value = null
        viewModelScope.launch {
            _isProbing.value = true
            val res = UrlInspector.probeUrl(url, config.value)
            _isProbing.value = false
            res.onSuccess { probe ->
                if (probe.isPlaylist && probe.entries.isNotEmpty()) {
                    _playlistProbe.value = probe
                } else {
                    val customOpts = _pendingOptions.value.takeIf { it.hasAnyOverride }
                    app.queueManager.enqueueSingle(probe.url, title = probe.title, customOptions = customOpts)
                    _pendingOptions.value = TaskCustomOptions()
                    if (overrideUrl == null) _urlInput.value = ""
                    _snackbarMsg.value = tr("بدأ تحميل: ${probe.title}", "Downloading: ${probe.title}")
                }
            }.onFailure { err ->
                _snackbarMsg.value = WebCookieExporter.formatYtDlpError(err.message, isAr())
            }
        }
    }

    fun enqueuePlaylistSelection(title: String, subFolder: String, entries: List<PlaylistEntryItem>) {
        val opts = _pendingOptions.value.takeIf { it.hasAnyOverride }
        val q = opts?.qualityKey?.takeIf { it.isNotBlank() } ?: config.value.quality
        app.queueManager.enqueuePlaylistEntries(title, subFolder, entries, q, opts)
        _playlistProbe.value = null
        _pendingOptions.value = TaskCustomOptions()
        _urlInput.value = ""
        _snackbarMsg.value = tr("تمت إضافة ${entries.size} فيديو للتحميل ⚡", "Queued ${entries.size} playlist videos ⚡")
    }

    fun submitQualityChoice(opt: QualityOptionItem?) = app.queueManager.submitQualitySelection(opt)
    fun toggleTaskPause(id: String) = app.queueManager.togglePause(id)
    fun cancelOrRemoveTask(id: String) = app.queueManager.cancelOrRemoveTask(id)
    fun toggleGroupPause(groupId: String) = app.queueManager.toggleGroupPause(groupId)
    fun cancelOrRemoveGroup(groupId: String) = app.queueManager.cancelOrRemoveGroup(groupId)
    fun pauseAll() = app.queueManager.pauseAll()
    fun resumeAll() = app.queueManager.resumeAll()
    fun clearCompleted() = app.queueManager.clearCompleted()
    fun retryEngineInit() = app.queueManager.initializeEngine()

    fun enqueueLibraryAi(record: LibraryRecord) {
        val msg = app.aiQueueManager.enqueueLibraryRecord(record)
        _snackbarMsg.value = msg
    }

    fun cancelCurrentAi() = app.aiQueueManager.cancelCurrent()
    fun clearAiQueue() = app.aiQueueManager.clearQueue()
    fun downloadAiModel(fileName: String) = app.aiQueueManager.downloadModelNow(fileName)
    fun deleteAiModel(fileName: String) = app.aiQueueManager.deleteModelNow(fileName)

    fun toggleAiBenchmark(durationSec: Int, useLibrarySource: Boolean) {
        val srcRecord = if (useLibrarySource) {
            _selectedLibraryRecord.value?.takeIf { MediaStorageHelper.recordExists(app, it.filePath) }
                ?: libraryRecords.value.firstOrNull { MediaStorageHelper.recordExists(app, it.filePath) }
        } else null
        app.aiQueueManager.toggleBenchmark(durationSec, srcRecord)
    }

    fun removeLibraryItem(id: String, deleteMediaFile: Boolean = false) {
        viewModelScope.launch {
            app.libraryStore.remove(id, deleteMediaFile)
            if (_selectedLibraryRecord.value?.id == id) _selectedLibraryRecord.value = null
            _snackbarMsg.value = if (deleteMediaFile) {
                tr("تم حذف الملف والسجل نهائياً", "File and record deleted")
            } else {
                tr("تمت الإزالة من سجل المكتبة", "Removed from library history")
            }
        }
    }

    fun refreshArchiveCount() {
        _archiveCount.value = MediaStorageHelper.getArchiveCount(app)
    }

    fun openArchiveDialog() {
        _archiveLines.value = MediaStorageHelper.readArchiveLines(app)
        _archiveCount.value = MediaStorageHelper.getArchiveCount(app)
        _showArchiveDialog.value = true
    }

    fun clearArchive() {
        MediaStorageHelper.clearArchive(app)
        _archiveLines.value = emptyList()
        _archiveCount.value = 0
        _showArchiveDialog.value = false
        _snackbarMsg.value = tr("تم مسح سجل الأرشيف بنجاح ✓", "Archive cleared ✓")
    }

    fun importCookies(uri: Uri) {
        viewModelScope.launch {
            MediaStorageHelper.importCookiesFromUri(app, uri)
                .onSuccess { path ->
                    updateConfig { it.copy(cookiesFilePath = path) }
                    _snackbarMsg.value = tr("تم استيراد ملف cookies.txt بنجاح ✓", "cookies.txt imported ✓")
                }
                .onFailure {
                    _snackbarMsg.value = tr("فشل قراءة ملف الكوكيز", "Failed to read cookies file")
                }
        }
    }

    fun onWebCookiesSaved(path: String, count: Int, userAgent: String = "") {
        _showCookieWebDialog.value = false
        updateConfig { it.copy(cookiesFilePath = path, cookieUserAgent = userAgent) }
        _snackbarMsg.value = tr("تم حفظ $count كوكيز جلسة بنجاح ✓ — جرّب التحميل الآن", "Saved $count session cookies ✓ — ready to download")
    }

    fun showCookieError(msg: String) {
        _snackbarMsg.value = msg
    }

    fun clearCookies() {
        WebCookieExporter.clearAllCookies(app)
        updateConfig { it.copy(cookiesFilePath = "", cookieUserAgent = "") }
        _snackbarMsg.value = tr("تم مسح الكوكيز بنجاح", "Cookies cleared")
    }

    fun cleanTempFiles() {
        val res = app.queueManager.cleanAllTempFiles()
        val freed = FormatHelper.formatBytes(res.freedBytes.toDouble())
        _snackbarMsg.value = tr(
            "تم حذف ${res.deletedCount} ملف مؤقت ($freed)",
            "Cleaned ${res.deletedCount} temp file(s) ($freed)"
        )
    }

    fun updateYtDlpNow() {
        if (_isUpdatingEngine.value) return
        viewModelScope.launch {
            _isUpdatingEngine.value = true
            val res = app.queueManager.updateYtDlp(config.value.ytdlpChannel)
            _isUpdatingEngine.value = false
            res.onSuccess { _snackbarMsg.value = it }
                .onFailure { _snackbarMsg.value = tr("فشل التحديث: ${it.message}", "Update failed: ${it.message}") }
        }
    }

    fun checkForAppUpdate(silent: Boolean) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            val res = AppUpdateService.checkForUpdate(config.value)
            _isCheckingUpdate.value = false
            res.onSuccess { info ->
                if (info != null) {
                    _availableUpdate.value = info
                } else if (!silent) {
                    val cur = AppUpdateService.currentVersionName()
                    _snackbarMsg.value = tr("أنت على أحدث إصدار (v$cur) ✓", "You are on the latest version (v$cur) ✓")
                }
            }.onFailure { err ->
                if (!silent) {
                    val msg = err.message.orEmpty()
                    _snackbarMsg.value = if (msg.contains("404")) {
                        tr("لا توجد إصدارات منشورة بعد (الحالي: v${AppUpdateService.currentVersionName()})", "No GitHub releases published yet (v${AppUpdateService.currentVersionName()})")
                    } else {
                        tr("تعذر فحص التحديثات: $msg", "Update check failed: $msg")
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = _availableUpdate.value ?: return
        if (_updateDownloadProgress.value != null) return
        viewModelScope.launch {
            _updateDownloadProgress.value = 0
            val res = AppUpdateService.downloadAndVerifyApk(app, info, config.value) { pct ->
                _updateDownloadProgress.value = pct
            }
            _updateDownloadProgress.value = null
            res.onSuccess { apkFile ->
                _availableUpdate.value = null
                AppUpdateService.launchApkInstaller(app, apkFile).onFailure {
                    _snackbarMsg.value = tr("تعذر فتح مثبّت التحديث: ${it.message}", "Failed to open installer: ${it.message}")
                }
            }.onFailure { err ->
                _snackbarMsg.value = tr("فشل تحميل التحديث: ${err.message}", "Update download failed: ${err.message}")
            }
        }
    }
}