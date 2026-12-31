package com.amrnasser.barq.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import com.amrnasser.barq.i18n.ltr
import com.amrnasser.barq.models.AppConfig
import com.amrnasser.barq.models.FormatHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class AiModelSpec(
    val fileName: String,
    val arTitle: String,
    val enTitle: String,
    val downloadUrl: String,
    val isInt8: Boolean = false,
    val nFft: Int = 6144,
    val hopLength: Int = 1024,
    val dimF: Int = 3072,
    val dimT: Int = 256,
    val compensate: Float = 1.035f,
    val approxMb: Int = 67
)

data class AiIsolationOutcome(
    val ok: Boolean,
    val outputFile: File? = null,
    val error: String = "",
    val activeProvider: String = "CPU",
    val elapsedSec: Double = 0.0
)

data class AiBenchmarkOutcome(
    val elapsedSeconds: Double,
    val sampleSeconds: Double,
    val ratio: Double,
    val outputWavPath: String,
    val sourceLabel: String,
    val activeProvider: String
)

object AiVocalSeparator {
    private val audioOnlyExts = setOf("mp3", "m4a", "opus", "wav", "flac", "ogg", "aac")

    val models: List<AiModelSpec> = listOf(
        AiModelSpec(
            fileName = "UVR-MDX-NET-Voc_FT_INT8.onnx",
            arTitle = "Voc_FT (INT8 — الأسرع والأخف للهاتف • موصى به)",
            enTitle = "Voc_FT (INT8 — Fastest for Mobile • Recommended)",
            downloadUrl = "https://github.com/3mrNasser/BarqDownloader-Android/releases/download/ai-models/UVR-MDX-NET-Voc_FT_INT8.onnx",
            isInt8 = true,
            nFft = 6144, hopLength = 1024, dimF = 3072, dimT = 256, compensate = 1.035f, approxMb = 18
        ),
        AiModelSpec(
            fileName = "Kim_Vocal_2_INT8.onnx",
            arTitle = "Kim_Vocal_2 (INT8 — سريع ونقي)",
            enTitle = "Kim_Vocal_2 (INT8 — Fast & Clean)",
            downloadUrl = "https://github.com/3mrNasser/BarqDownloader-Android/releases/download/ai-models/Kim_Vocal_2_INT8.onnx",
            isInt8 = true,
            nFft = 6144, hopLength = 1024, dimF = 3072, dimT = 256, compensate = 1.009f, approxMb = 18
        ),
        AiModelSpec(
            fileName = "UVR-MDX-NET-Voc_FT.onnx",
            arTitle = "Voc_FT (FP32 — أعلى نقاء • أبطأ)",
            enTitle = "Voc_FT (FP32 — Max Quality • Slower)",
            downloadUrl = "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/UVR-MDX-NET-Voc_FT.onnx",
            isInt8 = false,
            nFft = 6144, hopLength = 1024, dimF = 3072, dimT = 256, compensate = 1.035f, approxMb = 67
        ),
        AiModelSpec(
            fileName = "Kim_Vocal_2.onnx",
            arTitle = "Kim_Vocal_2 (FP32 — دقة كاملة)",
            enTitle = "Kim_Vocal_2 (FP32 — Full Precision)",
            downloadUrl = "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/Kim_Vocal_2.onnx",
            isInt8 = false,
            nFft = 6144, hopLength = 1024, dimF = 3072, dimT = 256, compensate = 1.009f, approxMb = 67
        )
    )

    fun specFor(fileName: String): AiModelSpec =
        models.firstOrNull { it.fileName.equals(fileName, true) } ?: models.first()

    fun getModelsDir(context: Context): File = File(context.filesDir, "ai_models").apply { mkdirs() }

    fun getModelFile(context: Context, fileName: String): File = File(getModelsDir(context), fileName)

    fun isModelDownloaded(context: Context, fileName: String): Boolean {
        val spec = specFor(fileName)
        val f = getModelFile(context, spec.fileName)
        val minBytes = if (spec.isInt8) 8L * 1024 * 1024 else 40L * 1024 * 1024
        return f.exists() && f.length() > minBytes
    }

    fun deleteModel(context: Context, fileName: String): Boolean =
        runCatching { getModelFile(context, fileName).delete() }.getOrDefault(false)

    fun getBenchmarkPreviewFile(context: Context): File = File(context.filesDir, "ai_test_result.wav")

    fun estimateIsolationInfo(config: AppConfig, durationSec: Double? = null): Pair<String, String> {
        val isAr = config.language != "en"
        val spec = specFor(config.aiModel)
        val totalCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val effThreads = if (config.aiThreads > 0) min(totalCores, config.aiThreads) else max(2, totalCores - 1)

        val ov = config.aiOverlap.toDoubleOrNull()?.coerceIn(0.1, 0.85) ?: 0.25
        val ovMult = 0.75 / max(0.15, 1.0 - ov)
        var (minR, maxR) = if (spec.isInt8) {
            (if (spec.fileName.contains("voc_ft", true)) 1.15 to 2.0 else 1.05 to 1.85)
        } else {
            (if (spec.fileName.contains("voc_ft", true)) 2.1 to 3.4 else 1.9 to 3.0)
        }
        minR *= ovMult
        maxR *= ovMult

        val effDev = resolveEffectiveDevice(config.aiDevice, spec)
        if (effDev == "xnnpack" && !spec.isInt8) {
            minR *= 0.82
            maxR *= 0.85
        } else if (effDev == "nnapi") {
            minR *= 0.80
            maxR *= 0.90
        } else if (effThreads < totalCores) {
            val factor = (totalCores.toDouble() / effThreads.toDouble()).pow(0.65)
            minR *= factor
            maxR *= factor
        }

        fun fmt(s: Double): String = when {
            s < 60 -> ltr("${max(5, s.roundToInt())}s")
            s < 3600 -> ltr(String.format(Locale.US, "%.1fm", s / 60.0))
            else -> ltr(String.format(Locale.US, "%dh %02dm", (s / 3600).toInt(), ((s % 3600) / 60).toInt()))
        }

        val devTag = when (effDev) {
            "xnnpack" -> "XNNPACK (${effThreads}T)"
            "nnapi" -> "NNAPI"
            else -> "CPU (${effThreads}T)"
        } + if (spec.isInt8) " • INT8" else " • FP32"
        val ratio = ltr(String.format(Locale.US, "%.1fx – %.1fx", minR, maxR))

        val settingsTxt = if (isAr) {
            "⏱ الوقت المتوقع على الهاتف ($devTag): تقريباً $ratio من طول الملف\n• مقطع 2 دقيقة ≈ ${fmt(120 * minR)} – ${fmt(120 * maxR)}   |   5 دقائق ≈ ${fmt(300 * minR)} – ${fmt(300 * maxR)}"
        } else {
            "⏱ Est. on mobile ($devTag): ~$ratio of media length\n• 2m clip ≈ ${fmt(120 * minR)} – ${fmt(120 * maxR)}   |   5m clip ≈ ${fmt(300 * minR)} – ${fmt(300 * maxR)}"
        }

        val itemTxt = if (durationSec != null && durationSec > 0.0) {
            if (isAr) {
                "⏱ متوقع لهذا الملف (${FormatHelper.formatDuration(durationSec)}): ${fmt(durationSec * minR)} – ${fmt(durationSec * maxR)} • ($devTag)"
            } else {
                "⏱ Est. for this file (${FormatHelper.formatDuration(durationSec)}): ${fmt(durationSec * minR)} – ${fmt(durationSec * maxR)} • ($devTag)"
            }
        } else {
            "⏱ $ratio ($devTag)"
        }
        return settingsTxt to itemTxt
    }

    private fun resolveEffectiveDevice(pref: String, spec: AiModelSpec): String {
        return when (pref.trim().lowercase()) {
            "xnnpack" -> "xnnpack"
            "nnapi" -> "nnapi"
            "cpu" -> "cpu"
            else -> if (spec.isInt8) "cpu" else "xnnpack"
        }
    }

    suspend fun downloadModel(
        context: Context,
        modelName: String,
        config: AppConfig,
        onProgress: (Int, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val spec = specFor(modelName)
        val dest = getModelFile(context, spec.fileName)
        if (isModelDownloaded(context, spec.fileName)) {
            onProgress(100, if (config.language != "en") "الموديل جاهز ✓" else "Model ready ✓")
            return@withContext Result.success(dest)
        }

        val tmp = File(dest.parentFile, "${spec.fileName}.part")
        runCatching {
            val isAr = config.language != "en"
            onProgress(1, if (isAr) "جاري الاتصال لتحميل موديل ${spec.fileName}..." else "Connecting to download ${spec.fileName}...")

            val url = URL(spec.downloadUrl)
            val proxy = buildProxy(config)
            val conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection()) as HttpURLConnection
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "BarqDownloader-Android")

            try {
                if (conn.responseCode == 404 && spec.isInt8) {
                    error(
                        if (isAr)
                            "ملف INT8 غير منشور بعد — شغّل Workflow (Publish AI INT8 Models) مرة واحدة من تبويب Actions في GitHub."
                        else
                            "INT8 model not published yet — run the 'Publish AI INT8 Models' GitHub Actions workflow once."
                    )
                }
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPct = -1
                        var r: Int
                        while (input.read(buf).also { r = it } > 0) {
                            currentCoroutineContext().ensureActive()
                            out.write(buf, 0, r)
                            done += r
                            if (total > 0) {
                                val pct = ((done * 100L) / total).toInt().coerceIn(0, 99)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    val msg = if (isAr) {
                                        "تحميل الموديل (${FormatHelper.formatBytes(done.toDouble())} / ${FormatHelper.formatBytes(total.toDouble())})"
                                    } else {
                                        "Downloading model (${FormatHelper.formatBytes(done.toDouble())} / ${FormatHelper.formatBytes(total.toDouble())})"
                                    }
                                    onProgress(pct, msg)
                                }
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            onProgress(100, if (isAr) "تم تحميل الموديل بنجاح ✓" else "Model downloaded ✓")
            dest
        }.onFailure {
            runCatching { tmp.delete() }
        }
    }

    suspend fun isolateToStagedFile(
        context: Context,
        inputPathOrUri: String,
        originalFileName: String,
        config: AppConfig,
        onProgress: (Int, String) -> Unit
    ): AiIsolationOutcome = withContext(Dispatchers.IO) {
        val isAr = config.language != "en"
        fun tr(ar: String, en: String) = if (isAr) ar else en

        val tmpDir = File(context.cacheDir, "barq_ai_${UUID.randomUUID().toString().take(8)}").apply { mkdirs() }
        val startNs = System.nanoTime()

        try {
            val spec = specFor(config.aiModel)
            if (!isModelDownloaded(context, spec.fileName)) {
                val dl = downloadModel(context, spec.fileName, config) { p, msg ->
                    onProgress((p * 0.15f).toInt().coerceIn(1, 15), msg)
                }
                if (dl.isFailure) {
                    return@withContext AiIsolationOutcome(
                        ok = false,
                        error = tr("فشل تحميل موديل الـ AI: ${dl.exceptionOrNull()?.message}", "Model download failed: ${dl.exceptionOrNull()?.message}")
                    )
                }
            }
            val modelFile = getModelFile(context, spec.fileName)

            val localSource: File = if (inputPathOrUri.startsWith("content://")) {
                onProgress(16, tr("1/3 • قراءة الملف من الذاكرة...", "1/3 • Reading media file..."))
                val ext = resolveExtension(context, inputPathOrUri, originalFileName)
                val copied = File(tmpDir, "source.$ext")
                context.contentResolver.openInputStream(Uri.parse(inputPathOrUri))?.use { inp ->
                    FileOutputStream(copied).use { out -> inp.copyTo(out) }
                } ?: return@withContext AiIsolationOutcome(false, error = tr("تعذر قراءة الملف من الذاكرة.", "Cannot read media file."))
                copied
            } else {
                val f = File(inputPathOrUri)
                if (!f.exists()) return@withContext AiIsolationOutcome(false, error = tr("الملف غير موجود على الجهاز.", "File not found."))
                f
            }

            currentCoroutineContext().ensureActive()

            val inputWav = File(tmpDir, "input.wav")
            val vocalsWav = File(tmpDir, "vocals.wav")
            onProgress(18, tr("1/3 • استخراج الصوت المؤقت (WAV)...", "1/3 • Extracting temporary WAV..."))
            val extRes = FfmpegRunner.run(
                context,
                listOf("-y", "-i", localSource.absolutePath, "-vn", "-acodec", "pcm_s16le", "-ar", "44100", "-ac", "2", inputWav.absolutePath)
            )
            if (!extRes.ok || !inputWav.exists()) {
                return@withContext AiIsolationOutcome(
                    false,
                    error = tr("فشل استخراج الصوت عبر FFmpeg:\n${extRes.stderrTail}", "FFmpeg extraction failed:\n${extRes.stderrTail}")
                )
            }

            val activeProv = runMdxOnnxSeparation(
                modelFile = modelFile,
                spec = spec,
                inputWav = inputWav,
                outputWav = vocalsWav,
                config = config
            ) { sepPct, detail ->
                val mapped = 20 + (sepPct * 0.72f).toInt()
                onProgress(mapped.coerceIn(20, 92), detail)
            }

            currentCoroutineContext().ensureActive()

            onProgress(94, tr("3/3 • دمج الصوت الصافي وحفظ الملف...", "3/3 • Muxing clean vocals..."))
            val extLow = localSource.extension.lowercase().ifBlank { "mp4" }
            val stemClean = originalFileName.substringBeforeLast('.').ifBlank { localSource.nameWithoutExtension }
            val outStem = if (stemClean.endsWith("_NoMusic", true)) "${stemClean}_2" else "${stemClean}_NoMusic"
            val stagingDir = File(context.cacheDir, "barq_ai_ready").apply { mkdirs() }
            val finalStaged = File(stagingDir, "$outStem.$extLow")

            val muxArgs = buildMuxArgs(localSource.absolutePath, vocalsWav.absolutePath, extLow, finalStaged.absolutePath)
            var muxRes = FfmpegRunner.run(context, muxArgs)
            if (!muxRes.ok || !finalStaged.exists()) {
                val fbArgs = if (extLow in audioOnlyExts) {
                    listOf("-y", "-i", vocalsWav.absolutePath, "-b:a", "192k", finalStaged.absolutePath)
                } else {
                    listOf("-y", "-i", localSource.absolutePath, "-i", vocalsWav.absolutePath, "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", finalStaged.absolutePath)
                }
                muxRes = FfmpegRunner.run(context, fbArgs)
                if (!muxRes.ok || !finalStaged.exists()) {
                    return@withContext AiIsolationOutcome(
                        false,
                        error = tr("فشل دمج الصوت الصافي عبر FFmpeg:\n${muxRes.stderrTail}", "FFmpeg mux failed:\n${muxRes.stderrTail}")
                    )
                }
            }

            val elapsedSec = (System.nanoTime() - startNs) / 1_000_000_000.0
            onProgress(100, tr("اكتمل عزل الموسيقى ✓ ($activeProv)", "Vocal isolation completed ✓ ($activeProv)"))
            AiIsolationOutcome(ok = true, outputFile = finalStaged, activeProvider = activeProv, elapsedSec = elapsedSec)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            AiIsolationOutcome(false, error = e.message ?: tr("فشل عزل الموسيقى", "AI vocal isolation failed"))
        } finally {
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    suspend fun runBenchmark(
        context: Context,
        durationSec: Int,
        sourcePathOrUri: String?,
        sourceTitle: String,
        config: AppConfig,
        onProgress: (Int, String) -> Unit
    ): Result<AiBenchmarkOutcome> = withContext(Dispatchers.IO) {
        val isAr = config.language != "en"
        fun tr(ar: String, en: String) = if (isAr) ar else en
        val tmpDir = File(context.cacheDir, "barq_bench_${UUID.randomUUID().toString().take(8)}").apply { mkdirs() }

        try {
            val spec = specFor(config.aiModel)
            if (!isModelDownloaded(context, spec.fileName)) {
                val dl = downloadModel(context, spec.fileName, config) { p, msg ->
                    onProgress((p * 0.25f).toInt().coerceIn(1, 25), msg)
                }
                if (dl.isFailure) return@withContext Result.failure(dl.exceptionOrNull() ?: Exception("Model download failed"))
            }

            val sampleWav = File(tmpDir, "sample.wav")
            val vocalsWav = File(tmpDir, "vocals.wav")
            val usedLabel: String

            if (!sourcePathOrUri.isNullOrBlank()) {
                onProgress(26, tr("تجهيز عينة $durationSec ثانية من المكتبة...", "Preparing ${durationSec}s library sample..."))
                val localIn = if (sourcePathOrUri.startsWith("content://")) {
                    val tmpSrc = File(tmpDir, "lib_src.mp4")
                    context.contentResolver.openInputStream(Uri.parse(sourcePathOrUri))?.use { inp ->
                        FileOutputStream(tmpSrc).use { out -> inp.copyTo(out) }
                    } ?: error("Cannot read library file")
                    tmpSrc
                } else File(sourcePathOrUri)

                val cutRes = FfmpegRunner.run(
                    context,
                    listOf("-y", "-i", localIn.absolutePath, "-t", durationSec.toString(), "-vn", "-acodec", "pcm_s16le", "-ar", "44100", "-ac", "2", sampleWav.absolutePath)
                )
                if (!cutRes.ok || !sampleWav.exists()) error(tr("فشل قص العينة:\n${cutRes.stderrTail}", "Failed to cut sample:\n${cutRes.stderrTail}"))
                usedLabel = sourceTitle.ifBlank { localIn.name }
            } else {
                onProgress(26, tr("توليد صوت تجريبي ($durationSec ثانية)...", "Generating ${durationSec}s test audio..."))
                val genRes = FfmpegRunner.run(
                    context,
                    listOf("-y", "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100:duration=$durationSec", "-acodec", "pcm_s16le", "-ar", "44100", "-ac", "2", sampleWav.absolutePath)
                )
                if (!genRes.ok || !sampleWav.exists()) error(tr("فشل توليد العينة:\n${genRes.stderrTail}", "Failed to generate audio:\n${genRes.stderrTail}"))
                usedLabel = tr("صوت تجريبي مولّد", "Generated Test Audio")
            }

            val pcmData = readStereoWav(sampleWav)
            val actualDur = max(1.0, pcmData.first.size / 44100.0)

            val t0 = System.nanoTime()
            val provider = runMdxOnnxSeparation(
                modelFile = getModelFile(context, spec.fileName),
                spec = spec,
                inputWav = sampleWav,
                outputWav = vocalsWav,
                config = config
            ) { sepPct, msg ->
                onProgress(28 + (sepPct * 0.70f).toInt(), msg)
            }
            val elapsed = max(0.5, (System.nanoTime() - t0) / 1_000_000_000.0)

            val previewFile = getBenchmarkPreviewFile(context)
            vocalsWav.copyTo(previewFile, overwrite = true)
            onProgress(100, tr("اكتمل اختبار السرعة ✓", "Benchmark completed ✓"))

            Result.success(
                AiBenchmarkOutcome(
                    elapsedSeconds = elapsed,
                    sampleSeconds = actualDur,
                    ratio = elapsed / actualDur,
                    outputWavPath = previewFile.absolutePath,
                    sourceLabel = usedLabel,
                    activeProvider = provider
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    private suspend fun runMdxOnnxSeparation(
        modelFile: File,
        spec: AiModelSpec,
        inputWav: File,
        outputWav: File,
        config: AppConfig,
        onProgress: (Int, String) -> Unit
    ): String {
        val isAr = config.language != "en"
        fun tr(ar: String, en: String) = if (isAr) ar else en

        onProgress(2, tr("2/3 • قراءة الصوت وتجهيز موديل ONNX...", "2/3 • Loading audio & ONNX model..."))
        val (inLeft, inRight) = readStereoWav(inputWav)
        val totalSamples = inLeft.size
        if (totalSamples == 0) error("Empty audio stream")

        val totalCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val threads = if (config.aiThreads > 0) config.aiThreads.coerceIn(1, totalCores) else max(2, totalCores - 1)
        val effDev = resolveEffectiveDevice(config.aiDevice, spec)

        val env = OrtEnvironment.getEnvironment()
        val precTag = if (spec.isInt8) "INT8" else "FP32"
        var activeProvider = "CPU ${threads}T ($precTag)"

        fun createSession(mode: String): OrtSession {
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(threads)
                setInterOpNumThreads(1)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                when (mode) {
                    "xnnpack" -> addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
                    "nnapi" -> addNnapi()
                }
            }
            return try {
                env.createSession(modelFile.absolutePath, opts)
            } finally {
                runCatching { opts.close() }
            }
        }

        val session: OrtSession = when (effDev) {
            "xnnpack" -> try {
                activeProvider = "XNNPACK ${threads}T ($precTag)"
                createSession("xnnpack")
            } catch (_: Throwable) {
                activeProvider = "CPU ${threads}T ($precTag)"
                createSession("cpu")
            }
            "nnapi" -> try {
                activeProvider = "NNAPI ($precTag)"
                createSession("nnapi")
            } catch (_: Throwable) {
                activeProvider = "CPU ${threads}T ($precTag • fallback)"
                createSession("cpu")
            }
            else -> createSession("cpu")
        }

        session.use { sess ->
            val inputName = sess.inputNames.first()
            val inputInfo = sess.inputInfo[inputName]?.info as? TensorInfo
            val shape = inputInfo?.shape
            val dimF = shape?.getOrNull(2)?.toInt()?.takeIf { it > 0 } ?: spec.dimF
            val dimT = shape?.getOrNull(3)?.toInt()?.takeIf { it > 0 } ?: spec.dimT
            val nFft = spec.nFft
            val hop = spec.hopLength
            val halfFft = nFft / 2
            val chunkSize = hop * (dimT - 1)
            val trim = halfFft

            val overlap = config.aiOverlap.toDoubleOrNull()?.coerceIn(0.1, 0.85) ?: 0.25
            val validChunk = max(hop * 4, chunkSize - 2 * trim)
            val step = max(hop * 2, (validChunk * (1.0 - overlap)).toInt())

            val starts = mutableListOf<Int>()
            var pos = 0
            while (pos < totalSamples) {
                starts += pos
                if (pos + validChunk >= totalSamples) break
                pos += step
            }

            val outLeft = FloatArray(totalSamples)
            val outRight = FloatArray(totalSamples)
            val outWeight = FloatArray(totalSamples)

            val chunkWin = FloatArray(validChunk) { i ->
                val edge = min(validChunk / 4, trim)
                when {
                    i < edge -> (i + 1).toFloat() / edge.toFloat()
                    i >= validChunk - edge -> (validChunk - i).toFloat() / edge.toFloat()
                    else -> 1.0f
                }
            }

            val fft = MdxFft(nFft)
            val frameRe = FloatArray(nFft)
            val frameIm = FloatArray(nFft)
            val paddedLen = chunkSize + nFft
            val padL = FloatArray(paddedLen)
            val padR = FloatArray(paddedLen)
            val recL = FloatArray(paddedLen)
            val recR = FloatArray(paddedLen)
            val normArr = FloatArray(paddedLen)

            val tensorSize = 4 * dimF * dimT
            val inputFlat = FloatArray(tensorSize)
            val outputFlat = FloatArray(tensorSize)
            val tensorShape = longArrayOf(1L, 4L, dimF.toLong(), dimT.toLong())

            val chStride = dimF * dimT
            val startNs = System.nanoTime()

            for ((cIdx, startPos) in starts.withIndex()) {
                currentCoroutineContext().ensureActive()

                padL.fill(0f)
                padR.fill(0f)
                val srcOrigin = startPos - trim
                for (i in 0 until chunkSize) {
                    val sIdx = srcOrigin + i
                    if (sIdx in 0 until totalSamples) {
                        padL[halfFft + i] = inLeft[sIdx]
                        padR[halfFft + i] = inRight[sIdx]
                    }
                }

                for (t in 0 until dimT) {
                    val fStart = t * hop

                    for (n in 0 until nFft) {
                        frameRe[n] = padL[fStart + n] * fft.hannWindow[n]
                        frameIm[n] = 0f
                    }
                    fft.fft(frameRe, frameIm)
                    for (f in 0 until dimF) {
                        val idx = f * dimT + t
                        inputFlat[idx] = frameRe[f]
                        inputFlat[chStride + idx] = frameIm[f]
                    }

                    for (n in 0 until nFft) {
                        frameRe[n] = padR[fStart + n] * fft.hannWindow[n]
                        frameIm[n] = 0f
                    }
                    fft.fft(frameRe, frameIm)
                    for (f in 0 until dimF) {
                        val idx = f * dimT + t
                        inputFlat[2 * chStride + idx] = frameRe[f]
                        inputFlat[3 * chStride + idx] = frameIm[f]
                    }
                }

                OnnxTensor.createTensor(env, FloatBuffer.wrap(inputFlat), tensorShape).use { inTensor ->
                    sess.run(mapOf(inputName to inTensor)).use { results ->
                        val outTensor = results[0] as OnnxTensor
                        outTensor.floatBuffer.get(outputFlat)
                    }
                }

                recL.fill(0f)
                recR.fill(0f)
                normArr.fill(0f)

                for (t in 0 until dimT) {
                    val fStart = t * hop

                    frameRe.fill(0f)
                    frameIm.fill(0f)
                    frameRe[0] = outputFlat[t]
                    frameIm[0] = outputFlat[chStride + t]
                    for (f in 1 until dimF) {
                        val idx = f * dimT + t
                        val rVal = outputFlat[idx]
                        val iVal = outputFlat[chStride + idx]
                        frameRe[f] = rVal
                        frameIm[f] = iVal
                        frameRe[nFft - f] = rVal
                        frameIm[nFft - f] = -iVal
                    }
                    fft.ifft(frameRe, frameIm)
                    for (n in 0 until nFft) {
                        val w = fft.hannWindow[n]
                        recL[fStart + n] += frameRe[n] * w
                        normArr[fStart + n] += fft.hannWindowSq[n]
                    }

                    frameRe.fill(0f)
                    frameIm.fill(0f)
                    frameRe[0] = outputFlat[2 * chStride + t]
                    frameIm[0] = outputFlat[3 * chStride + t]
                    for (f in 1 until dimF) {
                        val idx = f * dimT + t
                        val rVal = outputFlat[2 * chStride + idx]
                        val iVal = outputFlat[3 * chStride + idx]
                        frameRe[f] = rVal
                        frameIm[f] = iVal
                        frameRe[nFft - f] = rVal
                        frameIm[nFft - f] = -iVal
                    }
                    fft.ifft(frameRe, frameIm)
                    for (n in 0 until nFft) {
                        recR[fStart + n] += frameRe[n] * fft.hannWindow[n]
                    }
                }

                val outOffsetInRec = halfFft + trim
                for (i in 0 until validChunk) {
                    val dstIdx = startPos + i
                    if (dstIdx >= totalSamples) break
                    val rIdx = outOffsetInRec + i
                    val denom = normArr[rIdx]
                    if (denom > 1e-8f) {
                        val w = chunkWin[i]
                        outLeft[dstIdx] += (recL[rIdx] / denom) * w
                        outRight[dstIdx] += (recR[rIdx] / denom) * w
                        outWeight[dstIdx] += w
                    }
                }

                val pct = (((cIdx + 1) * 100) / starts.size).coerceIn(1, 99)
                val elapsed = (System.nanoTime() - startNs) / 1_000_000_000.0
                val eta = if (cIdx + 1 < starts.size) (elapsed / (cIdx + 1)) * (starts.size - (cIdx + 1)) else 0.0
                val msg = tr(
                    "2/3 • عزل الموسيقى (${ltr("$pct%")} • $activeProvider) • متبقي ~${FormatHelper.formatDuration(eta)}",
                    "2/3 • Isolating vocals ($pct% • $activeProvider) • ETA ~${FormatHelper.formatDuration(eta)}"
                )
                onProgress(pct, msg)
            }

            val comp = spec.compensate
            for (i in 0 until totalSamples) {
                val w = outWeight[i]
                if (w > 1e-6f) {
                    outLeft[i] = (outLeft[i] / w) * comp
                    outRight[i] = (outRight[i] / w) * comp
                }
            }

            writeStereoWav(outputWav, outLeft, outRight, 44100)
            return activeProvider
        }
    }

    private fun buildMuxArgs(inputPath: String, vocalsWavPath: String, extLow: String, outPath: String): List<String> {
        return if (extLow in audioOnlyExts) {
            when (extLow) {
                "wav" -> listOf("-y", "-i", vocalsWavPath, "-c:a", "copy", outPath)
                "mp3" -> listOf(
                    "-y", "-i", inputPath, "-i", vocalsWavPath,
                    "-map", "1:a:0", "-map", "0:v?", "-map_metadata", "0",
                    "-c:v", "copy", "-c:a", "libmp3lame", "-b:a", "192k", "-id3v2_version", "3", outPath
                )
                else -> listOf(
                    "-y", "-i", inputPath, "-i", vocalsWavPath,
                    "-map", "1:a:0", "-map_metadata", "0",
                    "-c:a", "aac", "-b:a", "192k", outPath
                )
            }
        } else {
            val ac = if (extLow == "webm") "libopus" else "aac"
            listOf(
                "-y", "-i", inputPath, "-i", vocalsWavPath,
                "-map", "0:v", "-map", "1:a:0", "-map", "0:s?",
                "-map_metadata", "0", "-map_chapters", "0",
                "-c:v", "copy", "-c:s", "copy", "-c:a", ac, "-b:a", "192k", outPath
            )
        }
    }

    private fun readStereoWav(file: File): Pair<FloatArray, FloatArray> {
        BufferedInputStream(FileInputStream(file), 65536).use { inp ->
            val header = ByteArray(12)
            if (inp.read(header) < 12) error("Invalid WAV header")

            var channels = 2
            var dataSize = -1
            val chunkHdr = ByteArray(8)

            while (true) {
                val read = inp.read(chunkHdr)
                if (read < 8) break
                val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                val size = ByteBuffer.wrap(chunkHdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                if (id == "fmt ") {
                    val fmtBytes = ByteArray(size)
                    readFully(inp, fmtBytes)
                    channels = ByteBuffer.wrap(fmtBytes, 2, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt().coerceAtLeast(1)
                } else if (id == "data") {
                    dataSize = size
                    break
                } else {
                    var toSkip = size.toLong() + (size and 1)
                    while (toSkip > 0) {
                        val s = inp.skip(toSkip)
                        if (s <= 0) break
                        toSkip -= s
                    }
                }
            }

            if (dataSize <= 0) error("WAV data chunk not found")
            val frameBytes = channels * 2
            val totalFrames = dataSize / frameBytes
            val left = FloatArray(totalFrames)
            val right = FloatArray(totalFrames)

            val rawBuf = ByteArray(frameBytes * 4096)
            var frameIdx = 0
            var remaining = dataSize
            val scale = 1.0f / 32768.0f

            while (remaining > 0 && frameIdx < totalFrames) {
                val want = min(rawBuf.size, remaining)
                val got = inp.read(rawBuf, 0, want)
                if (got <= 0) break
                remaining -= got
                val usable = (got / frameBytes) * frameBytes
                var b = 0
                while (b < usable && frameIdx < totalFrames) {
                    val lSample = ((rawBuf[b + 1].toInt() shl 8) or (rawBuf[b].toInt() and 0xFF)).toShort()
                    left[frameIdx] = lSample * scale
                    if (channels >= 2) {
                        val rSample = ((rawBuf[b + 3].toInt() shl 8) or (rawBuf[b + 2].toInt() and 0xFF)).toShort()
                        right[frameIdx] = rSample * scale
                    } else {
                        right[frameIdx] = left[frameIdx]
                    }
                    b += frameBytes
                    frameIdx++
                }
            }
            return left to right
        }
    }

    private fun writeStereoWav(file: File, left: FloatArray, right: FloatArray, sampleRate: Int) {
        val totalFrames = left.size
        val dataBytes = totalFrames * 4
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(2)
            putInt(sampleRate)
            putInt(sampleRate * 4)
            putShort(4)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes)
        }.array()

        BufferedOutputStream(FileOutputStream(file), 65536).use { out ->
            out.write(header)
            val buf = ByteArray(16384)
            var b = 0
            for (i in 0 until totalFrames) {
                val li = (left[i].coerceIn(-1.0f, 1.0f) * 32767.0f).roundToInt().coerceIn(-32768, 32767)
                val ri = (right[i].coerceIn(-1.0f, 1.0f) * 32767.0f).roundToInt().coerceIn(-32768, 32767)
                buf[b++] = (li and 0xFF).toByte()
                buf[b++] = ((li ushr 8) and 0xFF).toByte()
                buf[b++] = (ri and 0xFF).toByte()
                buf[b++] = ((ri ushr 8) and 0xFF).toByte()
                if (b == buf.size) {
                    out.write(buf, 0, b)
                    b = 0
                }
            }
            if (b > 0) out.write(buf, 0, b)
        }
    }

    private fun readFully(inp: BufferedInputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val r = inp.read(target, offset, target.size - offset)
            if (r <= 0) break
            offset += r
        }
    }

    private fun resolveExtension(context: Context, uriStr: String, fileName: String): String {
        val fromName = fileName.substringAfterLast('.', "").lowercase()
        if (fromName.length in 2..5) return fromName
        val mime = runCatching { context.contentResolver.getType(Uri.parse(uriStr)) }.getOrNull()
        val fromMime = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        return fromMime?.takeIf { it.isNotBlank() } ?: "mp4"
    }

    private fun buildProxy(config: AppConfig): Proxy? {
        if (!config.useProxy || config.proxyUrl.isBlank()) return null
        return runCatching {
            val uri = Uri.parse(config.proxyUrl.trim())
            val host = uri.host ?: return null
            val port = if (uri.port > 0) uri.port else 8080
            val type = if (uri.scheme?.startsWith("socks", true) == true) Proxy.Type.SOCKS else Proxy.Type.HTTP
            Proxy(type, InetSocketAddress(host, port))
        }.getOrNull()
    }
}