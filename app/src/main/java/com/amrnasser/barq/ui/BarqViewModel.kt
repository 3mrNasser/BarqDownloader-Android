package com.amrnasser.barq.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amrnasser.barq.BarqApp
import com.amrnasser.barq.data.MediaStorageHelper
import com.amrnasser.barq.engine.UrlInspector
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.FormatHelper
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
    val activeQualityPrompt = app.queueManager.activePrompt
    val libraryRecords = app.libraryStore.records

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _pendingOptions = MutableStateFlow(TaskCustomOptions())
    val pendingOptions: StateFlow<TaskCustomOptions> = _pendingOptions.asStateFlow()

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

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    private val _snackbarMsg = MutableStateFlow<String?>(null)
    val snackbarMsg: StateFlow<String?> = _snackbarMsg.asStateFlow()

    private val _librarySearch = MutableStateFlow("")
    val librarySearch: StateFlow<String> = _librarySearch.asStateFlow()

    private val _libraryFilter = MutableStateFlow("all")
    val libraryFilter: StateFlow<String> = _libraryFilter.asStateFlow()

    private fun isAr() = config.value.language != "en"
    private fun tr(ar: String, en: String) = if (isAr()) ar else en

    fun setUrlInput(value: String) { _urlInput.value = value }
    fun setLibrarySearch(value: String) { _librarySearch.value = value }
    fun setLibraryFilter(value: String) { _libraryFilter.value = value }
    fun setShowOptionsDialog(show: Boolean) { _showOptionsDialog.value = show }
    fun setShowThemeDialog(show: Boolean) { _showThemeDialog.value = show }
    fun setShowCookieWebDialog(show: Boolean) { _showCookieWebDialog.value = show }
    fun consumeSnackbar() { _snackbarMsg.value = null }
    fun dismissPlaylistDialog() { _playlistProbe.value = null }
    fun dismissShareSheet() { _shareSheetUrl.value = null }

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
                _snackbarMsg.value = tr("تعذر فحص الرابط: ${err.message}", "Failed to inspect URL: ${err.message}")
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
    fun pauseAll() = app.queueManager.pauseAll()
    fun resumeAll() = app.queueManager.resumeAll()
    fun clearCompleted() = app.queueManager.clearCompleted()
    fun retryEngineInit() = app.queueManager.initializeEngine()

    fun removeLibraryItem(id: String) {
        viewModelScope.launch { app.libraryStore.remove(id) }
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

    fun onWebCookiesSaved(path: String, count: Int) {
        _showCookieWebDialog.value = false
        updateConfig { it.copy(cookiesFilePath = path) }
        _snackbarMsg.value = tr("تم حفظ $count كوكيز بنجاح ✓ — جرّب التحميل الآن", "Saved $count cookies ✓ — ready to download")
    }

    fun showCookieError(msg: String) {
        _snackbarMsg.value = msg
    }

    fun clearCookies() {
        com.amrnasser.barq.data.WebCookieExporter.clearAllCookies(app)
        updateConfig { it.copy(cookiesFilePath = "") }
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
}