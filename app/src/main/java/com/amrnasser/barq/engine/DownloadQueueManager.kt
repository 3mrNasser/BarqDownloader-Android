package com.amrnasser.barq.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.amrnasser.barq.data.ConfigStore
import com.amrnasser.barq.data.LibraryStore
import com.amrnasser.barq.data.MediaStorageHelper
import com.amrnasser.barq.data.WebCookieExporter
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.DownloadStatus
import com.amrnasser.barq.models.DownloadTaskItem
import com.amrnasser.barq.models.FormatHelper
import com.amrnasser.barq.models.PlaylistEntryItem
import com.amrnasser.barq.models.QualityOptionItem
import com.amrnasser.barq.models.QualityPromptPayload
import com.amrnasser.barq.models.TaskCustomOptions
import com.amrnasser.barq.service.DownloadForegroundService
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

enum class EngineStatus { INITIALIZING, READY, ERROR }

class DownloadQueueManager(
    private val context: Context,
    private val configStore: ConfigStore,
    private val libraryStore: LibraryStore,
    private val aiQueueManager: AiQueueManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scheduleMutex = Mutex()
    private val promptMutex = Mutex()
    private val updateMutex = Mutex()

    private class RunningJob {
        var job: Job? = null
        val pauseRequested = AtomicBoolean(false)
        val cancelRequested = AtomicBoolean(false)
    }

    private val runningJobs = ConcurrentHashMap<String, RunningJob>()
    private val activeDownloadSlotIds = ConcurrentHashMap.newKeySet<String>()

    private val _engineStatus = MutableStateFlow(EngineStatus.INITIALIZING)
    val engineStatus: StateFlow<EngineStatus> = _engineStatus.asStateFlow()

    private val _engineError = MutableStateFlow("")
    val engineError: StateFlow<String> = _engineError.asStateFlow()

    private val _ytdlpVersion = MutableStateFlow("")
    val ytdlpVersion: StateFlow<String> = _ytdlpVersion.asStateFlow()

    private val _tasks = MutableStateFlow<List<DownloadTaskItem>>(emptyList())
    val tasks: StateFlow<List<DownloadTaskItem>> = _tasks.asStateFlow()

    private val _activePrompt = MutableStateFlow<QualityPromptPayload?>(null)
    val activePrompt: StateFlow<QualityPromptPayload?> = _activePrompt.asStateFlow()
    private var promptDeferred: CompletableDeferred<QualityOptionItem?>? = null

    private fun isAr(): Boolean = configStore.current().language != "en"
    private fun tr(ar: String, en: String): String = if (isAr()) ar else en

    fun initializeEngine() {
        scope.launch {
            _engineStatus.value = EngineStatus.INITIALIZING
            try {
                YoutubeDL.getInstance().init(context)
                runCatching { FFmpeg.getInstance().init(context) }
                runCatching { Aria2c.getInstance().init(context) }
                _ytdlpVersion.value = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull().orEmpty()
                _engineStatus.value = EngineStatus.READY
                _engineError.value = ""
                schedulePending()
                if (configStore.current().autoUpdateYtDlp) {
                    launch { runCatching { updateYtDlp(configStore.current().ytdlpChannel) } }
                }
            } catch (e: Exception) {
                _engineStatus.value = EngineStatus.ERROR
                _engineError.value = e.message ?: "Unknown init error"
            }
        }
    }

    suspend fun updateYtDlp(channelKey: String): Result<String> = withContext(Dispatchers.IO) {
        updateMutex.withLock {
            runCatching {
                val channel = when (channelKey.lowercase()) {
                    "nightly" -> YoutubeDL.UpdateChannel._NIGHTLY
                    "master" -> YoutubeDL.UpdateChannel._MASTER
                    else -> YoutubeDL.UpdateChannel._STABLE
                }
                val status = YoutubeDL.getInstance().updateYoutubeDL(context, channel)
                val ver = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull().orEmpty()
                if (ver.isNotBlank()) _ytdlpVersion.value = ver
                when (status) {
                    YoutubeDL.UpdateStatus.DONE ->
                        tr("تم تحديث yt-dlp بنجاح ($ver) ✓", "yt-dlp updated successfully ($ver) ✓")
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE ->
                        tr("yt-dlp على أحدث إصدار بالفعل ($ver)", "yt-dlp is already up to date ($ver)")
                    else ->
                        tr("اكتمل فحص التحديث ($ver)", "Update check completed ($ver)")
                }
            }
        }
    }

    fun enqueueSingle(
        url: String,
        title: String? = null,
        overrideQuality: String? = null,
        customOptions: TaskCustomOptions? = null,
        customFormatSpec: String = ""
    ) {
        val cfg = configStore.current()
        val stagingRoot = MediaStorageHelper.getStagingRoot(context)
        val quality = customOptions?.qualityKey?.takeIf { it.isNotBlank() } ?: overrideQuality ?: cfg.quality
        val task = createTask(
            url = url,
            title = title ?: url,
            targetDir = stagingRoot.absolutePath,
            quality = quality,
            index = null,
            groupId = null,
            playlistTitle = "",
            cfg = cfg,
            customOptions = customOptions
        ).copy(customFormatSpec = customFormatSpec)
        _tasks.update { listOf(task) + it }
        ensureServiceRunning()
        schedulePending()
    }

    fun enqueuePlaylistEntries(
        playlistTitle: String,
        subFolderName: String,
        entries: List<PlaylistEntryItem>,
        qualityKey: String,
        customOptions: TaskCustomOptions? = null
    ) {
        val cfg = configStore.current()
        val safeFolder = TempFileCleaner.sanitizeFolderName(subFolderName.ifBlank { playlistTitle })
        val plDir = File(MediaStorageHelper.getStagingRoot(context), safeFolder).apply { mkdirs() }
        val groupId = UUID.randomUUID().toString().replace("-", "").take(10)

        val created = entries.map { e ->
            createTask(
                url = e.url,
                title = e.title,
                targetDir = plDir.absolutePath,
                quality = qualityKey,
                index = e.index,
                groupId = groupId,
                playlistTitle = safeFolder,
                cfg = cfg,
                customOptions = customOptions
            )
        }
        if (created.isEmpty()) return
        _tasks.update { created + it }
        ensureServiceRunning()
        schedulePending()
    }

    private fun createTask(
        url: String,
        title: String,
        targetDir: String,
        quality: String,
        index: Int?,
        groupId: String?,
        playlistTitle: String,
        cfg: AppConfig,
        customOptions: TaskCustomOptions?
    ): DownloadTaskItem {
        val task = DownloadTaskItem(
            url = url,
            title = title,
            targetDir = targetDir,
            customFileName = customOptions?.customFileName.orEmpty(),
            clipSection = customOptions?.clipSection.orEmpty(),
            autoRemoveMusicOverride = customOptions?.autoRemoveMusic,
            qualityKey = quality,
            codecPref = cfg.codec,
            fpsPref = cfg.fpsPref,
            audioLang = cfg.audioLang,
            segmentsCount = customOptions?.segmentsCount ?: cfg.segmentsCount,
            speedLimitKbps = customOptions?.speedLimitKbps ?: cfg.speedLimitKbps,
            embedMetadata = cfg.embedMetadata,
            embedThumbnail = cfg.embedThumbnail,
            writeDescription = cfg.writeDescription,
            writeInfoJson = cfg.writeInfoJson,
            writeComments = cfg.writeComments,
            maxComments = cfg.maxComments,
            downloadSubtitles = cfg.downloadSubtitles,
            downloadAutoSubtitles = cfg.downloadAutoSubtitles,
            embedSubtitles = cfg.embedSubtitles,
            subtitleLangs = cfg.subtitleLangs,
            useArchive = customOptions?.useArchive ?: cfg.useArchive,
            index = index,
            groupId = groupId,
            playlistTitle = playlistTitle,
            stageText = tr("في الانتظار", "Queued"),
            detailText = tr("في الدور...", "Waiting in queue...")
        )
        return task.copy(metaInfoText = buildMetaInfo(task, cfg))
    }

    fun applyTaskOptions(taskId: String, opts: TaskCustomOptions) {
        val cfg = configStore.current()
        updateTask(taskId) { cur ->
            if (cur.status == DownloadStatus.DOWNLOADING || cur.status == DownloadStatus.COMPLETED) return@updateTask cur
            val next = cur.copy(
                customFileName = TempFileCleaner.sanitizeFileStem(opts.customFileName),
                qualityKey = opts.qualityKey.ifBlank { cur.qualityKey },
                customFormatSpec = if (opts.qualityKey.isNotBlank() && opts.qualityKey != cur.qualityKey) "" else cur.customFormatSpec,
                segmentsCount = opts.segmentsCount?.coerceIn(1, 16) ?: cur.segmentsCount,
                speedLimitKbps = opts.speedLimitKbps?.coerceAtLeast(0) ?: cur.speedLimitKbps,
                clipSection = opts.clipSection.trim(),
                autoRemoveMusicOverride = opts.autoRemoveMusic,
                useArchive = opts.useArchive ?: cur.useArchive
            )
            next.copy(metaInfoText = buildMetaInfo(next, cfg))
        }
    }

    fun submitQualitySelection(option: QualityOptionItem?) {
        _activePrompt.value = null
        promptDeferred?.complete(option)
        promptDeferred = null
    }

    fun schedulePending() {
        if (_engineStatus.value != EngineStatus.READY) return
        scope.launch {
            scheduleMutex.withLock {
                val limit = configStore.current().maxConcurrentDownloads.coerceIn(1, 10)
                val available = limit - activeDownloadSlotIds.size
                if (available <= 0) return@withLock

                val queued = _tasks.value
                    .filter { it.status == DownloadStatus.QUEUED && !runningJobs.containsKey(it.id) }
                    .take(available)

                for (t in queued) {
                    val rj = RunningJob()
                    runningJobs[t.id] = rj
                    activeDownloadSlotIds.add(t.id)
                    ensureServiceRunning()
                    rj.job = scope.launch { runTask(t.id, rj) }
                }
            }
        }
    }

    private suspend fun runTask(taskId: String, rj: RunningJob) {
        fun releaseDownloadSlot() {
            if (activeDownloadSlotIds.remove(taskId)) {
                schedulePending()
            }
        }

        try {
            var task = getTask(taskId) ?: return
            val cfg = configStore.current()
            File(task.targetDir).mkdirs()

            val skipPreProbe = UrlInspector.isInstagramUrl(task.url) && task.qualityKey != "ask"
            val needQualityCheck = !skipPreProbe && task.customFormatSpec.isBlank() &&
                (task.qualityKey == "ask" || task.qualityKey.toIntOrNull() != null)

            if (needQualityCheck) {
                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.DOWNLOADING,
                        stageKey = "fetch",
                        stageText = tr("فحص الجودات...", "Checking qualities..."),
                        isIndeterminate = true,
                        detailText = tr("قراءة الجودات المتاحة للفيديو...", "Reading available formats...")
                    )
                }

                val jsonRes = UrlInspector.probeSingleVideoJson(task.url, cfg)
                if (rj.pauseRequested.get() || rj.cancelRequested.get()) throw CancellationException()

                jsonRes.getOrNull()?.let { root ->
                    val pTitle = root["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: task.title
                    val pChannel = root["channel"]?.jsonPrimitive?.contentOrNull
                        ?: root["uploader"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val pDur = root["duration"]?.jsonPrimitive?.doubleOrNull
                    updateTask(taskId) { it.copy(title = pTitle) }

                    val avail = QualityResolver.extractAvailableQualities(root, task.audioLang, cfg.language)
                    if (avail.isNotEmpty()) {
                        var askUser = task.qualityKey == "ask"
                        var fbReason = ""
                        var chosen: QualityOptionItem? = null

                        val reqTier = task.qualityKey.toIntOrNull()
                        if (!askUser && reqTier != null) {
                            val (action, opt, reason) = QualityResolver.resolveQualityPolicy(
                                reqTier, avail, cfg.missingQualityPolicy, task.codecPref, task.fpsPref
                            )
                            if (action == "use" && opt != null) {
                                chosen = opt
                                fbReason = reason
                            } else {
                                askUser = true
                                fbReason = reason
                            }
                        }

                        if (askUser) {
                            chosen = promptMutex.withLock {
                                updateTask(taskId) {
                                    it.copy(
                                        stageKey = "paused",
                                        stageText = tr("اختيار الجودة...", "Select quality..."),
                                        detailText = tr("في انتظار اختيار الجودة...", "Waiting for quality selection...")
                                    )
                                }
                                val deferred = CompletableDeferred<QualityOptionItem?>()
                                promptDeferred = deferred
                                _activePrompt.value = QualityPromptPayload(
                                    taskId = taskId,
                                    title = pTitle,
                                    channel = pChannel,
                                    duration = pDur,
                                    playlistTitle = task.playlistTitle,
                                    index = task.index,
                                    requestedQuality = task.qualityKey,
                                    missingRequested = task.qualityKey != "ask",
                                    fallbackReason = fbReason,
                                    options = avail
                                )
                                deferred.await()
                            }

                            if (chosen == null) {
                                updateTask(taskId) {
                                    it.copy(
                                        status = DownloadStatus.CANCELLED,
                                        stageKey = "cancelled",
                                        stageText = tr("ملغي", "Cancelled"),
                                        isIndeterminate = false,
                                        detailText = tr("تم إلغاء اختيار الجودة", "Quality selection cancelled")
                                    )
                                }
                                return
                            }
                        }

                        if (chosen != null) {
                            updateTask(taskId) { cur ->
                                val next = cur.copy(
                                    qualityKey = chosen.qualityKey,
                                    customFormatSpec = chosen.formatSpec
                                )
                                next.copy(
                                    metaInfoText = buildMetaInfo(next, cfg),
                                    detailText = if (fbReason.isNotBlank())
                                        tr("تبديل تلقائي إلى ${chosen.label}", "Auto-switched to ${chosen.label}")
                                    else cur.detailText
                                )
                            }
                        }
                    }
                }
            }

            task = getTask(taskId) ?: return
            if (rj.pauseRequested.get() || rj.cancelRequested.get()) throw CancellationException()

            updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.DOWNLOADING,
                    stageKey = "fetch",
                    stageText = tr("جلب البيانات...", "Fetching..."),
                    isIndeterminate = true,
                    detailText = tr("بدء الاتصال والتحميل...", "Connecting...")
                )
            }

            val req = YtDlpRequestBuilder.buildDownloadRequest(task, cfg, MediaStorageHelper.getArchiveFile(context))
            var detectedFile = ""
            var skippedArchive = false
            var skippedLive = false
            var streamDestCount = 0
            var currentStreamIsAudio = task.qualityKey == "mp3"

            val resp = YoutubeDL.getInstance().execute(req, taskId) { progress, etaSec, line ->
                val trimmed = line.trim()
                if (trimmed.contains("has already been recorded in the archive", true)) {
                    skippedArchive = true
                }
                if (trimmed.contains("does not pass filter (!is_live)", true)) {
                    skippedLive = true
                }
                if (trimmed.startsWith("BARQ_TITLE|")) {
                    val t = trimmed.removePrefix("BARQ_TITLE|").trim()
                    if (t.isNotBlank()) updateTask(taskId) { it.copy(title = t) }
                    return@execute
                }
                if (trimmed.startsWith("BARQ_FILE|")) {
                    val fp = trimmed.removePrefix("BARQ_FILE|").trim()
                    if (fp.isNotBlank()) detectedFile = fp
                    return@execute
                }
                if (trimmed.startsWith("[download] Destination:", true)) {
                    streamDestCount++
                    val low = trimmed.lowercase()
                    currentStreamIsAudio = task.qualityKey == "mp3" ||
                        (streamDestCount >= 2) ||
                        low.endsWith(".m4a") || low.endsWith(".opus") || low.endsWith(".mp3")
                    return@execute
                }

                when {
                    trimmed.contains("[Merger]", true) -> updateTask(taskId) {
                        it.copy(stageKey = "merge", stageText = tr("3. دمج (FFmpeg)", "3. Merging"), isIndeterminate = true, detailText = tr("جاري دمج الفيديو والصوت...", "Merging video & audio..."))
                    }
                    trimmed.contains("[ExtractAudio]", true) -> updateTask(taskId) {
                        it.copy(stageKey = "convert", stageText = tr("3. تحويل MP3", "3. Converting MP3"), isIndeterminate = true, detailText = tr("جاري استخراج الصوت...", "Extracting audio..."))
                    }
                    trimmed.contains("[Metadata]", true) || trimmed.contains("[EmbedThumbnail]", true) || trimmed.contains("[EmbedSubtitle]", true) -> updateTask(taskId) {
                        it.copy(stageKey = "metadata", stageText = tr("4. البيانات والغلاف", "4. Metadata"), isIndeterminate = true, detailText = tr("تضمين البيانات داخل الملف...", "Embedding metadata..."))
                    }
                    progress >= 0f -> {
                        val pct = progress.toInt().coerceIn(0, 99)
                        val cleanDetail = if (trimmed.startsWith("[download]", true)) {
                            ltr(trimmed.removePrefix("[download]").trim().replace(Regex("\\s+"), " "))
                        } else {
                            val etaStr = if (etaSec > 0) " • ETA ${FormatHelper.formatDuration(etaSec.toDouble())}" else ""
                            "${ltr("$pct%")}$etaStr"
                        }
                        val isAud = currentStreamIsAudio
                        updateTask(taskId) { cur ->
                            val stKey = if (isAud) "audio" else "video"
                            val stLbl = if (isAud) tr("2. الصوت", "2. Audio") else tr("1. الفيديو", "1. Video")
                            cur.copy(
                                status = DownloadStatus.DOWNLOADING,
                                stageKey = stKey,
                                stageText = stLbl,
                                isIndeterminate = false,
                                progress = pct,
                                detailText = cleanDetail
                            )
                        }
                    }
                    trimmed.startsWith("[download]", true) && trimmed.contains(" at ", true) -> {
                        val cleanDetail = ltr(trimmed.removePrefix("[download]").trim().replace(Regex("\\s+"), " "))
                        val isAud = currentStreamIsAudio
                        updateTask(taskId) { cur ->
                            cur.copy(
                                status = DownloadStatus.DOWNLOADING,
                                stageKey = if (isAud) "audio" else "video",
                                stageText = if (isAud) tr("2. الصوت", "2. Audio") else tr("1. الفيديو", "1. Video"),
                                isIndeterminate = true,
                                detailText = cleanDetail
                            )
                        }
                    }
                }
            }

            if (rj.pauseRequested.get() || rj.cancelRequested.get()) throw CancellationException()

            if (detectedFile.isBlank()) {
                resp.out.lineSequence().forEach { ln ->
                    if (ln.startsWith("BARQ_FILE|")) detectedFile = ln.removePrefix("BARQ_FILE|").trim()
                    if (ln.contains("has already been recorded in the archive", true)) skippedArchive = true
                    if (ln.contains("does not pass filter (!is_live)", true)) skippedLive = true
                }
            }

            if (skippedLive) {
                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        stageKey = "failed",
                        stageText = tr("بث مباشر", "Live Stream"),
                        isIndeterminate = false,
                        detailText = tr(
                            "هذا بث مباشر نشط — تم إيقافه تلقائياً لحماية الباقة (يمكنك تحميله بعد انتهاء البث).",
                            "Active live stream blocked automatically to protect mobile data (download after stream ends)."
                        )
                    )
                }
                return
            }

            val latestTask = getTask(taskId) ?: return
            var finalExportedPath = detectedFile
            var finalSize = 0L
            var wasAiDone = false

            if (!skippedArchive && detectedFile.isNotBlank() && File(detectedFile).exists()) {
                val stagedFile = File(detectedFile)
                val isAudio = latestTask.qualityKey == "mp3"
                SidecarOrganizer.organize(stagedFile.absolutePath)

                val shouldRemoveMusic = latestTask.autoRemoveMusicOverride ?: cfg.autoRemoveMusic
                if (shouldRemoveMusic) {
                    releaseDownloadSlot()

                    val replaceOrig = cfg.aiSaveMode == "replace"
                    val aiInputPath: String
                    if (!replaceOrig) {
                        val origRec = MediaStorageHelper.exportAndBuildRecord(
                            context = context,
                            stagedFile = stagedFile,
                            thumbsDir = libraryStore.thumbsDir,
                            sidecarsRoot = libraryStore.sidecarsRoot,
                            subFolder = latestTask.playlistTitle,
                            fallbackTitle = latestTask.effectiveName,
                            webpageUrl = latestTask.url,
                            isAudioHint = isAudio
                        )
                        libraryStore.addOrReplace(origRec)
                        aiInputPath = origRec.filePath
                    } else {
                        aiInputPath = stagedFile.absolutePath
                    }

                    updateTask(taskId) {
                        it.copy(
                            stageKey = "nomusic",
                            stageText = tr("5. إزالة الموسيقى (في الدور)", "5. Remove Music (Queued)"),
                            isIndeterminate = true,
                            detailText = tr("في انتظار دور عزل الموسيقى...", "Waiting in AI queue...")
                        )
                    }

                    val outcome = try {
                        aiQueueManager.withAiLock {
                            AiVocalSeparator.isolateToStagedFile(
                                context = context,
                                inputPathOrUri = aiInputPath,
                                originalFileName = stagedFile.name,
                                config = cfg
                            ) { pct, msg ->
                                updateTask(taskId) { cur ->
                                    cur.copy(
                                        stageKey = "nomusic",
                                        stageText = tr("5. إزالة الموسيقى (${ltr("$pct%")})", "5. Remove Music ($pct%)"),
                                        isIndeterminate = false,
                                        progress = pct.coerceIn(0, 99),
                                        detailText = msg
                                    )
                                }
                            }
                        }
                    } catch (ce: CancellationException) {
                        if (replaceOrig && stagedFile.exists()) {
                            val origRec = MediaStorageHelper.exportAndBuildRecord(
                                context = context,
                                stagedFile = stagedFile,
                                thumbsDir = libraryStore.thumbsDir,
                                sidecarsRoot = libraryStore.sidecarsRoot,
                                subFolder = latestTask.playlistTitle,
                                fallbackTitle = latestTask.effectiveName,
                                webpageUrl = latestTask.url,
                                isAudioHint = isAudio
                            )
                            libraryStore.addOrReplace(origRec)
                        }
                        throw ce
                    }

                    if (outcome.ok && outcome.outputFile != null && outcome.outputFile.exists()) {
                        finalSize = outcome.outputFile.length()
                        val suffix = tr(" [بدون موسيقى]", " [No Music]")
                        val cleanRec = MediaStorageHelper.exportAndBuildRecord(
                            context = context,
                            stagedFile = outcome.outputFile,
                            thumbsDir = libraryStore.thumbsDir,
                            sidecarsRoot = libraryStore.sidecarsRoot,
                            subFolder = latestTask.playlistTitle,
                            fallbackTitle = "${latestTask.effectiveName}$suffix",
                            webpageUrl = latestTask.url,
                            isAudioHint = isAudio
                        )
                        libraryStore.addOrReplace(cleanRec)
                        finalExportedPath = cleanRec.filePath
                        wasAiDone = true
                        if (replaceOrig && stagedFile.exists()) runCatching { stagedFile.delete() }
                        if (outcome.outputFile.exists()) runCatching { outcome.outputFile.delete() }
                    } else {
                        if (replaceOrig && stagedFile.exists()) {
                            val origRec = MediaStorageHelper.exportAndBuildRecord(
                                context = context,
                                stagedFile = stagedFile,
                                thumbsDir = libraryStore.thumbsDir,
                                sidecarsRoot = libraryStore.sidecarsRoot,
                                subFolder = latestTask.playlistTitle,
                                fallbackTitle = latestTask.effectiveName,
                                webpageUrl = latestTask.url,
                                isAudioHint = isAudio
                            )
                            libraryStore.addOrReplace(origRec)
                        }
                        updateTask(taskId) {
                            it.copy(
                                status = DownloadStatus.FAILED,
                                stageKey = "failed",
                                stageText = tr("فشل العزل", "AI Failed"),
                                isIndeterminate = false,
                                errorMessage = outcome.error,
                                detailText = outcome.error.take(200)
                            )
                        }
                        return
                    }
                } else {
                    updateTask(taskId) {
                        it.copy(
                            stageKey = "metadata",
                            stageText = tr("حفظ الملف...", "Saving..."),
                            isIndeterminate = true,
                            detailText = tr("جاري الحفظ في Downloads/Barq...", "Saving to Downloads/Barq...")
                        )
                    }
                    finalSize = stagedFile.length()
                    val record = MediaStorageHelper.exportAndBuildRecord(
                        context = context,
                        stagedFile = stagedFile,
                        thumbsDir = libraryStore.thumbsDir,
                        sidecarsRoot = libraryStore.sidecarsRoot,
                        subFolder = latestTask.playlistTitle,
                        fallbackTitle = latestTask.effectiveName,
                        webpageUrl = latestTask.url,
                        isAudioHint = isAudio
                    )
                    finalExportedPath = record.filePath
                    libraryStore.addOrReplace(record)
                }
            }

            updateTask(taskId) { cur ->
                val doneDetail = if (skippedArchive) {
                    tr("تم تخطيه لوجوده في الأرشيف مسبقاً", "Skipped (already in archive)")
                } else {
                    val sz = if (finalSize > 0) " • ${FormatHelper.formatBytes(finalSize.toDouble())}" else ""
                    val aiTag = if (wasAiDone) tr(" • بدون موسيقى ✨", " • No Music ✨") else ""
                    tr("تم الحفظ في Downloads/Barq$sz$aiTag", "Saved to Downloads/Barq$sz$aiTag")
                }
                cur.copy(
                    status = DownloadStatus.COMPLETED,
                    stageKey = "done",
                    stageText = if (skippedArchive) tr("في الأرشيف ✓", "In Archive ✓") else tr("اكتمل ✓", "Completed ✓"),
                    isIndeterminate = false,
                    progress = 100,
                    finalFilePath = finalExportedPath,
                    finalFileSizeBytes = finalSize,
                    wasArchived = skippedArchive,
                    wasAiProcessed = wasAiDone,
                    detailText = doneDetail
                )
            }
        } catch (_: CancellationException) {
            applyStopState(taskId, rj)
        } catch (e: Exception) {
            if (rj.pauseRequested.get() || rj.cancelRequested.get()) {
                applyStopState(taskId, rj)
            } else {
                val msg = WebCookieExporter.formatYtDlpError(e.message, isAr())
                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        stageKey = "failed",
                        stageText = tr("فشل", "Failed"),
                        isIndeterminate = false,
                        errorMessage = msg,
                        detailText = if (msg.length > 220) msg.take(220) + "..." else msg
                    )
                }
            }
        } finally {
            runningJobs.remove(taskId)
            releaseDownloadSlot()
        }
    }

    private fun applyStopState(taskId: String, rj: RunningJob) {
        val isCancel = rj.cancelRequested.get()
        updateTask(taskId) { cur ->
            if (isCancel) {
                cur.copy(
                    status = DownloadStatus.CANCELLED,
                    stageKey = "cancelled",
                    stageText = tr("ملغي", "Cancelled"),
                    isIndeterminate = false,
                    detailText = tr("تم إلغاء التحميل", "Download cancelled")
                )
            } else {
                cur.copy(
                    status = DownloadStatus.PAUSED,
                    stageKey = "paused",
                    stageText = tr("متوقف مؤقتاً", "Paused"),
                    isIndeterminate = false,
                    detailText = tr("متوقف مؤقتاً — اضغط ▶ للاستئناف", "Paused — tap ▶ to resume")
                )
            }
        }
    }

    fun togglePause(taskId: String) {
        val t = getTask(taskId) ?: return
        when (t.status) {
            DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> pauseTask(taskId)
            DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELLED -> resumeTask(taskId)
            DownloadStatus.COMPLETED -> Unit
        }
    }

    fun toggleGroupPause(groupId: String) {
        val groupItems = _tasks.value.filter { it.groupId == groupId }
        val anyRunningOrQueued = groupItems.any { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
        groupItems.forEach { item ->
            if (anyRunningOrQueued && (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED)) {
                pauseTask(item.id)
            } else if (!anyRunningOrQueued && (item.status == DownloadStatus.PAUSED || item.status == DownloadStatus.FAILED || item.status == DownloadStatus.CANCELLED)) {
                resumeTask(item.id)
            }
        }
    }

    fun cancelOrRemoveGroup(groupId: String) {
        val groupItems = _tasks.value.filter { it.groupId == groupId }
        val anyActive = groupItems.any { runningJobs.containsKey(it.id) }
        groupItems.forEach { item ->
            val rj = runningJobs[item.id]
            if (rj != null) {
                rj.cancelRequested.set(true)
                runCatching { YoutubeDL.getInstance().destroyProcessById(item.id) }
                rj.job?.cancel()
            }
        }
        if (!anyActive) {
            _tasks.update { list -> list.filterNot { it.groupId == groupId } }
        }
    }

    fun pauseTask(taskId: String) {
        val rj = runningJobs[taskId]
        if (rj != null) {
            rj.pauseRequested.set(true)
            runCatching { YoutubeDL.getInstance().destroyProcessById(taskId) }
            rj.job?.cancel()
        } else {
            updateTask(taskId) {
                if (it.status == DownloadStatus.QUEUED) {
                    it.copy(
                        status = DownloadStatus.PAUSED,
                        stageKey = "paused",
                        stageText = tr("متوقف مؤقتاً", "Paused"),
                        detailText = tr("متوقف مؤقتاً — اضغط ▶ للاستئناف", "Paused — tap ▶ to resume")
                    )
                } else it
            }
        }
    }

    fun resumeTask(taskId: String) {
        updateTask(taskId) {
            it.copy(
                status = DownloadStatus.QUEUED,
                stageKey = "idle",
                stageText = tr("في الانتظار", "Queued"),
                detailText = tr("في الدور للاستكمال...", "Queued to resume...")
            )
        }
        ensureServiceRunning()
        schedulePending()
    }

    fun cancelOrRemoveTask(taskId: String) {
        val rj = runningJobs[taskId]
        if (rj != null) {
            rj.cancelRequested.set(true)
            runCatching { YoutubeDL.getInstance().destroyProcessById(taskId) }
            rj.job?.cancel()
            return
        }
        _tasks.update { list -> list.filterNot { it.id == taskId } }
    }

    fun pauseAll() {
        _tasks.value
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .forEach { pauseTask(it.id) }
    }

    fun resumeAll() {
        _tasks.value
            .filter { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED }
            .forEach { resumeTask(it.id) }
    }

    fun clearCompleted() {
        _tasks.update { list ->
            list.filterNot { it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.CANCELLED }
        }
    }

    fun cleanAllTempFiles(): TempCleanupResult {
        val stagingRoot = MediaStorageHelper.getStagingRoot(context)
        val queueIdle = _tasks.value.none {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.PAUSED ||
                it.status == DownloadStatus.QUEUED
        }
        if (queueIdle) {
            var deleted = 0
            var skipped = 0
            var freed = 0L
            stagingRoot.walkBottomUp().forEach { f ->
                if (f == stagingRoot) return@forEach
                if (f.isFile) {
                    val sz = f.length()
                    if (f.delete()) { deleted++; freed += sz } else { skipped++ }
                } else if (f.isDirectory && f.listFiles().isNullOrEmpty()) {
                    f.delete()
                }
            }
            return TempCleanupResult(deleted, freed, skipped)
        }
        val protectedStems = _tasks.value
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED }
            .flatMap { listOfNotNull(it.customFileName.takeIf(String::isNotBlank), it.title.takeIf(String::isNotBlank)) }
            .map { TempFileCleaner.sanitizeFileStem(it) }
        return TempFileCleaner.cleanupAllTempFiles(listOf(stagingRoot), protectedStems)
    }

    private fun ensureServiceRunning() {
        runCatching {
            val intent = Intent(context, DownloadForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun getTask(id: String): DownloadTaskItem? = _tasks.value.firstOrNull { it.id == id }

    private fun updateTask(id: String, transform: (DownloadTaskItem) -> DownloadTaskItem) {
        _tasks.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    private fun buildMetaInfo(task: DownloadTaskItem, cfg: AppConfig): String {
        val parts = mutableListOf<String>()
        val qLabel = when (task.qualityKey) {
            "mp3" -> "MP3"
            "best" -> tr("أعلى جودة", "Best")
            "ask" -> tr("اختيار يدوي", "Ask")
            else -> if (task.qualityKey.toIntOrNull() != null) ltr("${task.qualityKey}p") else task.qualityKey
        }
        parts += qLabel
        if (task.clipSection.isNotBlank()) parts += ltr("✂ ${task.clipSection}")
        if (task.autoRemoveMusicOverride ?: cfg.autoRemoveMusic) parts += tr("✨ إزالة الموسيقى", "✨ No Music")
        if (task.speedLimitKbps > 0) parts += ltr("⚡ ${task.speedLimitKbps} KB/s")
        if (task.customFileName.isNotBlank()) parts += "✎ ${task.customFileName}"
        return parts.joinToString("  •  ")
    }
}