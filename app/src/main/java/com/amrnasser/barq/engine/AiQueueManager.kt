package com.amrnasser.barq.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.amrnasser.barq.data.ConfigStore
import com.amrnasser.barq.data.LibraryStore
import com.amrnasser.barq.data.MediaStorageHelper
import com.amrnasser.barq.models.LibraryRecord
import com.amrnasser.barq.service.DownloadForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.ArrayDeque

data class AiQueueUiState(
    val activeRecordId: String? = null,
    val activeTitle: String = "",
    val progress: Int = 0,
    val statusText: String = "",
    val queuedIds: List<String> = emptyList(),
    val isDownloadingModel: Boolean = false,
    val modelDownloadProgress: Int = 0,
    val modelDownloadStatus: String = "",
    val modelVersionTick: Int = 0,
    val lastEventMessage: String? = null
) {
    val isRunning: Boolean get() = activeRecordId != null
}

data class AiBenchmarkUiState(
    val isRunning: Boolean = false,
    val progress: Int = 0,
    val statusText: String = "",
    val result: AiBenchmarkOutcome? = null,
    val error: String = ""
)

class AiQueueManager(
    private val context: Context,
    private val configStore: ConfigStore,
    private val libraryStore: LibraryStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val aiMutex = Mutex()
    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<LibraryRecord>()

    private var workerJob: Job? = null
    private var modelDownloadJob: Job? = null
    private var benchmarkJob: Job? = null

    private val _state = MutableStateFlow(AiQueueUiState())
    val state: StateFlow<AiQueueUiState> = _state.asStateFlow()

    private val _benchState = MutableStateFlow(AiBenchmarkUiState())
    val benchState: StateFlow<AiBenchmarkUiState> = _benchState.asStateFlow()

    private fun isAr(): Boolean = configStore.current().language != "en"
    private fun tr(ar: String, en: String): String = if (isAr()) ar else en

    /** قفل مشترك بين العزل التلقائي بعد التحميل وعزل المكتبة لضمان جلسة ONNX واحدة فقط بالذاكرة. */
    suspend fun <T> withAiLock(block: suspend () -> T): T = aiMutex.withLock { block() }

    fun consumeEventMessage() {
        _state.update { it.copy(lastEventMessage = null) }
    }

    fun enqueueLibraryRecord(record: LibraryRecord): String {
        val added: Boolean
        val queueSize: Int
        synchronized(queueLock) {
            val alreadyActive = _state.value.activeRecordId == record.id
            val alreadyQueued = pendingQueue.any { it.id == record.id }
            if (alreadyActive || alreadyQueued) {
                return tr("هذا الملف قيد المعالجة أو في طابور العزل بالفعل.", "This file is already being isolated or queued.")
            }
            pendingQueue.addLast(record)
            queueSize = pendingQueue.size
            added = true
            _state.update { it.copy(queuedIds = pendingQueue.map { r -> r.id }) }
        }
        if (added) {
            ensureServiceRunning()
            kickWorker()
        }
        return if (_state.value.activeRecordId != null) {
            tr("أُضيف لطابور عزل الموسيقى (في الانتظار: $queueSize)", "Added to AI isolation queue ($queueSize waiting)")
        } else {
            tr("بدأ عزل الموسيقى بالذكاء الاصطناعي ✨", "Started AI vocal isolation ✨")
        }
    }

    fun cancelCurrent() {
        workerJob?.cancel()
    }

    fun clearQueue() {
        synchronized(queueLock) {
            pendingQueue.clear()
            _state.update { it.copy(queuedIds = emptyList()) }
        }
    }

    private fun kickWorker() {
        if (workerJob?.isActive == true) return
        workerJob = scope.launch {
            while (true) {
                val next: LibraryRecord = synchronized(queueLock) {
                    val item = pendingQueue.pollFirst()
                    _state.update { it.copy(queuedIds = pendingQueue.map { r -> r.id }) }
                    item
                } ?: break

                processSingleRecord(next)
            }
            _state.update {
                it.copy(
                    activeRecordId = null,
                    activeTitle = "",
                    progress = 0,
                    statusText = ""
                )
            }
        }
    }

    private suspend fun processSingleRecord(record: LibraryRecord) {
        val cfg = configStore.current()
        val replaceOrig = cfg.aiSaveMode == "replace"

        _state.update {
            it.copy(
                activeRecordId = record.id,
                activeTitle = record.title,
                progress = 2,
                statusText = tr("تجهيز عزل الموسيقى...", "Preparing vocal isolation...")
            )
        }

        try {
            val outcome = withAiLock {
                AiVocalSeparator.isolateToStagedFile(
                    context = context,
                    inputPathOrUri = record.filePath,
                    originalFileName = record.fileName,
                    config = cfg
                ) { pct, msg ->
                    _state.update { cur ->
                        cur.copy(
                            progress = pct.coerceIn(0, 100),
                            statusText = msg,
                            modelVersionTick = if (pct >= 16) cur.modelVersionTick + 1 else cur.modelVersionTick
                        )
                    }
                }
            }

            if (outcome.ok && outcome.outputFile != null && outcome.outputFile.exists()) {
                val suffix = tr(" [بدون موسيقى]", " [No Music]")
                val cleanTitle = if (record.title.contains(suffix)) record.title else "${record.title}$suffix"
                val newRec = MediaStorageHelper.exportAndBuildRecord(
                    context = context,
                    stagedFile = outcome.outputFile,
                    thumbsDir = libraryStore.thumbsDir,
                    sidecarsRoot = libraryStore.sidecarsRoot,
                    subFolder = "",
                    fallbackTitle = cleanTitle,
                    webpageUrl = record.webpageUrl,
                    isAudioHint = record.isAudio
                )
                libraryStore.addOrReplace(newRec)
                if (replaceOrig) {
                    libraryStore.remove(record.id, deleteMediaFile = true)
                }
                if (outcome.outputFile.exists()) runCatching { outcome.outputFile.delete() }

                _state.update {
                    it.copy(
                        modelVersionTick = it.modelVersionTick + 1,
                        lastEventMessage = tr(
                            "اكتمل عزل الموسيقى: ${record.title} ✓ (${outcome.activeProvider})",
                            "Vocal isolation done: ${record.title} ✓ (${outcome.activeProvider})"
                        )
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        lastEventMessage = tr(
                            "فشل عزل الموسيقى: ${outcome.error}",
                            "AI isolation failed: ${outcome.error}"
                        )
                    )
                }
            }
        } catch (_: CancellationException) {
            _state.update {
                it.copy(
                    activeRecordId = null,
                    activeTitle = "",
                    progress = 0,
                    statusText = "",
                    lastEventMessage = tr("تم إلغاء عزل الموسيقى.", "AI vocal isolation cancelled.")
                )
            }
            // إذا كان هناك ملفات أخرى بالطابور، أعد تشغيل العامل للملف التالي
            val hasMore = synchronized(queueLock) { pendingQueue.isNotEmpty() }
            if (hasMore) {
                workerJob = null
                kickWorker()
            }
            throw CancellationException()
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    lastEventMessage = tr(
                        "خطأ أثناء العزل: ${e.message}",
                        "Isolation error: ${e.message}"
                    )
                )
            }
        }
    }

    fun downloadModelNow(modelFileName: String) {
        if (modelDownloadJob?.isActive == true) return
        val cfg = configStore.current()
        modelDownloadJob = scope.launch {
            _state.update {
                it.copy(
                    isDownloadingModel = true,
                    modelDownloadProgress = 0,
                    modelDownloadStatus = tr("جاري بدء تحميل الموديل...", "Starting model download...")
                )
            }
            val res = AiVocalSeparator.downloadModel(context, modelFileName, cfg) { pct, msg ->
                _state.update { it.copy(modelDownloadProgress = pct, modelDownloadStatus = msg) }
            }
            _state.update { cur ->
                cur.copy(
                    isDownloadingModel = false,
                    modelDownloadProgress = if (res.isSuccess) 100 else 0,
                    modelDownloadStatus = "",
                    modelVersionTick = cur.modelVersionTick + 1,
                    lastEventMessage = if (res.isSuccess) {
                        tr("تم تحميل موديل الـ AI بنجاح ✓", "AI model downloaded ✓")
                    } else {
                        tr("فشل تحميل الموديل: ${res.exceptionOrNull()?.message}", "Model download failed: ${res.exceptionOrNull()?.message}")
                    }
                )
            }
        }
    }

    fun deleteModelNow(modelFileName: String) {
        AiVocalSeparator.deleteModel(context, modelFileName)
        _state.update {
            it.copy(
                modelVersionTick = it.modelVersionTick + 1,
                lastEventMessage = tr("تم حذف ملف الموديل لتوفير المساحة.", "Model file deleted.")
            )
        }
    }

    fun toggleBenchmark(durationSec: Int, sourceRecord: LibraryRecord?) {
        if (benchmarkJob?.isActive == true) {
            benchmarkJob?.cancel()
            _benchState.update {
                it.copy(
                    isRunning = false,
                    progress = 0,
                    statusText = tr("تم إيقاف التجربة.", "Benchmark stopped.")
                )
            }
            return
        }

        val cfg = configStore.current()
        ensureServiceRunning()
        benchmarkJob = scope.launch {
            _benchState.value = AiBenchmarkUiState(
                isRunning = true,
                progress = 1,
                statusText = tr("تجهيز اختبار السرعة...", "Preparing benchmark...")
            )
            try {
                val res = withAiLock {
                    AiVocalSeparator.runBenchmark(
                        context = context,
                        durationSec = durationSec,
                        sourcePathOrUri = sourceRecord?.filePath,
                        sourceTitle = sourceRecord?.title.orEmpty(),
                        config = cfg
                    ) { pct, msg ->
                        _benchState.update { it.copy(progress = pct, statusText = msg) }
                    }
                }
                _state.update { it.copy(modelVersionTick = it.modelVersionTick + 1) }
                res.onSuccess { outcome ->
                    _benchState.value = AiBenchmarkUiState(
                        isRunning = false,
                        progress = 100,
                        statusText = tr("اكتمل القياس بنجاح ✓", "Benchmark completed ✓"),
                        result = outcome
                    )
                }.onFailure { err ->
                    _benchState.value = AiBenchmarkUiState(
                        isRunning = false,
                        progress = 0,
                        error = err.message ?: tr("فشل اختبار السرعة", "Benchmark failed")
                    )
                }
            } catch (_: CancellationException) {
                _benchState.update {
                    it.copy(isRunning = false, progress = 0, statusText = tr("تم إيقاف التجربة.", "Benchmark stopped."))
                }
            }
        }
    }

    private fun ensureServiceRunning() {
        runCatching {
            val intent = Intent(context, DownloadForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}