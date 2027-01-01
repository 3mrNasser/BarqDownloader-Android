package com.amrnasser.barq.engine

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

data class FfmpegResult(val ok: Boolean, val exitCode: Int, val stderrTail: String)

object FfmpegRunner {
    @Volatile
    private var cachedBinary: File? = null

    fun findFfmpegBinary(context: Context): File? {
        cachedBinary?.takeIf { it.exists() }?.let { return it }

        runCatching { FFmpeg.getInstance().init(context) }

        val nativeDir = context.applicationInfo.nativeLibraryDir?.let { File(it) }
        if (nativeDir != null && nativeDir.exists()) {
            val libFfmpeg = File(nativeDir, "libffmpeg.so")
            if (libFfmpeg.exists()) {
                cachedBinary = libFfmpeg
                return libFfmpeg
            }
            nativeDir.listFiles()?.firstOrNull {
                it.name == "ffmpeg" || it.name == "libffmpeg.so"
            }?.let {
                cachedBinary = it
                return it
            }
        }

        val searchRoots = listOf(
            File(context.noBackupFilesDir, "youtubedl-android"),
            File(context.filesDir, "youtubedl-android")
        )
        for (root in searchRoots) {
            if (!root.exists()) continue
            val direct = listOf(
                File(root, "packages/ffmpeg/usr/bin/ffmpeg"),
                File(root, "packages/ffmpeg/bin/ffmpeg"),
                File(root, "ffmpeg/usr/bin/ffmpeg"),
                File(root, "ffmpeg/bin/ffmpeg")
            ).firstOrNull { it.exists() }

            val found = direct ?: root.walkTopDown()
                .maxDepth(6)
                .firstOrNull { (it.name == "ffmpeg" || it.name == "libffmpeg.so") && it.exists() }

            if (found != null) {
                runCatching { found.setExecutable(true, false) }
                cachedBinary = found
                return found
            }
        }
        return null
    }

    private fun buildLdLibraryPath(context: Context): String {
        val dirs = linkedSetOf<String>()
        val roots = listOf(
            File(context.noBackupFilesDir, "youtubedl-android"),
            File(context.filesDir, "youtubedl-android")
        )
        for (root in roots) {
            if (!root.exists()) continue
            listOf(
                File(root, "packages/ffmpeg/usr/lib"),
                File(root, "packages/python/usr/lib"),
                File(root, "packages/aria2c/usr/lib")
            ).filter { it.isDirectory }.forEach { dirs += it.absolutePath }

            root.walkTopDown().maxDepth(6).forEach { f ->
                if (f.isDirectory && f.name == "lib") {
                    dirs += f.absolutePath
                }
            }
        }
        context.applicationInfo.nativeLibraryDir?.takeIf { it.isNotBlank() }?.let { dirs += it }
        System.getenv("LD_LIBRARY_PATH")?.takeIf { it.isNotBlank() }?.let { dirs += it }
        return dirs.joinToString(":")
    }

    suspend fun run(context: Context, args: List<String>): FfmpegResult = withContext(Dispatchers.IO) {
        val bin = findFfmpegBinary(context)
            ?: return@withContext FfmpegResult(
                false, -1,
                "FFmpeg binary not found (nativeDir=${context.applicationInfo.nativeLibraryDir})"
            )

        val cmd = ArrayList<String>(args.size + 1).apply {
            add(bin.absolutePath)
            addAll(args)
        }
        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = buildLdLibraryPath(context)
        pb.environment()["TMPDIR"] = context.cacheDir.absolutePath

        val proc = pb.start()
        val lines = ArrayDeque<String>(24)
        try {
            val readerJob = Thread {
                runCatching {
                    proc.inputStream.bufferedReader(Charsets.UTF_8).use { br ->
                        var line: String?
                        while (br.readLine().also { line = it } != null) {
                            synchronized(lines) {
                                if (lines.size >= 20) lines.removeFirst()
                                lines.addLast(line!!.trim())
                            }
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            while (proc.isAlive) {
                try {
                    currentCoroutineContext().ensureActive()
                } catch (ce: CancellationException) {
                    runCatching { proc.destroyForcibly() }
                    throw ce
                }
                Thread.sleep(80)
            }
            readerJob.join(1500)
            val code = proc.exitValue()
            val tail = synchronized(lines) { lines.joinToString("\n").takeLast(450) }
            FfmpegResult(code == 0, code, tail)
        } catch (ce: CancellationException) {
            runCatching { proc.destroyForcibly() }
            throw ce
        } catch (e: Exception) {
            runCatching { proc.destroyForcibly() }
            FfmpegResult(false, -1, e.message ?: "FFmpeg execution error")
        }
    }
}