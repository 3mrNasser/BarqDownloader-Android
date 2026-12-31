package com.amrnasser.barq.engine

import java.io.File

data class TempCleanupResult(val deletedCount: Int, val freedBytes: Long, val skippedCount: Int)

object TempFileCleaner {
    private val invalidChars = Regex("""[<>:"/\\|?*\u0000-\u001F]""")

    fun isTempFileName(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".ytdl") ||
            lower.endsWith(".part") ||
            lower.contains(".part-frag") ||
            lower.contains(".temp.") ||
            lower.endsWith(".ytdl.part")
    }

    fun sanitizeFileStem(name: String?): String {
        if (name.isNullOrBlank()) return ""
        val cleaned = invalidChars.replace(name.trim(), "_").trim(' ', '.')
        return if (cleaned.length > 140) cleaned.take(140).trimEnd(' ', '.') else cleaned
    }

    fun sanitizeFolderName(name: String?): String {
        val cleaned = sanitizeFileStem(name).take(100)
        return cleaned.ifBlank { "Playlist" }
    }

    fun cleanupAllTempFiles(rootDirs: Collection<File>, protectedStems: Collection<String>): TempCleanupResult {
        val prot = protectedStems.map { it.trim() }.filter { it.length >= 2 }.distinctBy { it.lowercase() }
        var deleted = 0
        var skipped = 0
        var freed = 0L

        for (dir in rootDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            dir.walkTopDown().maxDepth(3).forEach { file ->
                if (!file.isFile || !isTempFileName(file.name)) return@forEach
                val isProtected = prot.any { ps ->
                    file.name.startsWith("$ps.", true) || (ps.length >= 6 && file.name.startsWith(ps, true))
                }
                if (isProtected) {
                    skipped++
                    return@forEach
                }
                val size = file.length()
                if (file.delete()) {
                    deleted++
                    freed += size
                } else {
                    skipped++
                }
            }
        }
        return TempCleanupResult(deleted, freed, skipped)
    }
}