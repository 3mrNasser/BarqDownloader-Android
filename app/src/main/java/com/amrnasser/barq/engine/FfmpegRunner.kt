package com.amrnasser.barq.engine

import android.content.Context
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
        cachedBinary?.takeIf { it.exists() && it.canExecute() }?.let { return it }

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
            ).firstOrNull { it.exists() && it.isFile }

            val found = direct ?: root.walkTopDown()
                .maxDepth(6)
                .firstOrNull { it.isFile && it.name == "ffmpeg" }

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
            root.walkTopDown().maxDepth(5).forEach { f ->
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
            ?: return@withContext FfmpegResult(false, -1, "FFmpeg binary not initialized yet")

        val cmd = ArrayList<String>(args.size + 1).apply {
            add(bin.absolutePath)
            addAll(args)
        }
        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = buildLdLibraryPath(context)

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