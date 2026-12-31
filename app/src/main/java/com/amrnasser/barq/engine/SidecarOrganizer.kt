package com.amrnasser.barq.engine

import java.io.File

object SidecarOrganizer {
    private val subtitleExts = listOf(
        ".srt", ".vtt", ".ass", ".ssa", ".lrc", ".ttml",
        ".srv1", ".srv2", ".srv3", ".json3", ".sbv", ".sub"
    )

    fun organize(mediaFilePath: String) {
        val mediaFile = File(mediaFilePath)
        if (!mediaFile.exists()) return
        val baseDir = mediaFile.parentFile ?: return
        val mediaName = mediaFile.name
        val stem = mediaFile.nameWithoutExtension
        val prefix = "$stem."

        baseDir.listFiles()?.forEach { file ->
            if (!file.isFile || file.name.equals(mediaName, true)) return@forEach
            if (!file.name.startsWith(prefix, true)) return@forEach

            val suffix = file.name.substring(stem.length).lowercase()
            val subFolder = when {
                suffix == ".description" -> "descriptions"
                suffix == ".info.json" -> "info_json"
                suffix == ".live_chat.json" -> "subtitles"
                subtitleExts.any { suffix.endsWith(it) } -> "subtitles"
                else -> ""
            }
            if (subFolder.isEmpty()) return@forEach

            runCatching {
                val destDir = File(baseDir, subFolder).apply { mkdirs() }
                val destFile = File(destDir, file.name)
                if (destFile.exists()) destFile.delete()
                if (!file.renameTo(destFile)) {
                    file.copyTo(destFile, overwrite = true)
                    file.delete()
                }
            }
        }
    }
}