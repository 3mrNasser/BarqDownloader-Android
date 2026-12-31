package com.amrnasser.barq.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.amrnasser.barq.BuildConfig
import com.amrnasser.barq.models.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val tagName: String,
    val releaseNotes: String,
    val assetName: String,
    val assetUrl: String,
    val checksumsUrl: String,
    val htmlUrl: String
)

object AppUpdateService {
    private const val GITHUB_OWNER = "3mrNasser"
    private const val GITHUB_REPO = "BarqDownloader-Android"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun currentVersionName(): String = BuildConfig.VERSION_NAME.substringBefore('-')

    suspend fun checkForUpdate(config: AppConfig): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val apiUrl = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
            val body = httpGetString(apiUrl, config)
            val root = json.parseToJsonElement(body).jsonObject

            val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty()

            val latestClean = cleanSemVer(tag)
            val currentClean = cleanSemVer(currentVersionName())
            if (latestClean.isEmpty() || compareSemVer(latestClean, currentClean) <= 0) {
                return@runCatching null
            }

            val assets = (root["assets"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            val isArm64 = Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", true) }

            var arm64Asset: Pair<String, String>? = null
            var universalAsset: Pair<String, String>? = null
            var anyApkAsset: Pair<String, String>? = null
            var checksumsUrl = ""

            for (a in assets) {
                val name = a["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val dl = a["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (dl.isBlank()) continue
                when {
                    name.equals("SHA256SUMS.txt", true) -> checksumsUrl = dl
                    name.endsWith(".apk", true) && name.contains("arm64-v8a", true) -> arm64Asset = name to dl
                    name.endsWith(".apk", true) && name.contains("universal", true) -> universalAsset = name to dl
                    name.endsWith(".apk", true) && anyApkAsset == null -> anyApkAsset = name to dl
                }
            }

            val chosen = if (isArm64) (arm64Asset ?: universalAsset ?: anyApkAsset) else (universalAsset ?: anyApkAsset)
            if (chosen == null) return@runCatching null

            AppUpdateInfo(
                currentVersion = "v$currentClean",
                latestVersion = "v$latestClean",
                tagName = tag,
                releaseNotes = notes,
                assetName = chosen.first,
                assetUrl = chosen.second,
                checksumsUrl = checksumsUrl,
                htmlUrl = htmlUrl
            )
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        info: AppUpdateInfo,
        config: AppConfig,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val destFile = File(updateDir, info.assetName)
            val tmpFile = File(updateDir, "${info.assetName}.part")

            val conn = openConnection(info.assetUrl, config, readTimeoutMs = 60_000)
            try {
                if (conn.responseCode !in 200..299) {
                    error("HTTP ${conn.responseCode}")
                }
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPct = -1
                        var read: Int
                        while (input.read(buf).also { read = it } > 0) {
                            out.write(buf, 0, read)
                            done += read
                            if (total > 0) {
                                val pct = ((done * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (info.checksumsUrl.isNotBlank()) {
                val sumsText = httpGetString(info.checksumsUrl, config)
                val expected = parseHashForFile(sumsText, info.assetName)
                if (expected.isNotBlank()) {
                    val actual = computeSha256(tmpFile)
                    if (!actual.equals(expected, ignoreCase = true)) {
                        tmpFile.delete()
                        error(
                            if (config.language == "ar")
                                "فشل التحقق من بصمة SHA256 — تم رفض ملف التحديث."
                            else
                                "SHA256 verification failed — update file rejected."
                        )
                    }
                }
            }

            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            onProgress(100)
            destFile
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Result<Unit> = runCatching {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    private fun openConnection(urlStr: String, config: AppConfig, readTimeoutMs: Int = 15_000): HttpURLConnection {
        val url = URL(urlStr)
        val proxy = buildProxy(config)
        val conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection()) as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = readTimeoutMs
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "BarqDownloader-Android/${currentVersionName()}")
        return conn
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

    private fun httpGetString(urlStr: String, config: AppConfig): String {
        val conn = openConnection(urlStr, config)
        return try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun cleanSemVer(raw: String): String =
        raw.trim().trimStart('v', 'V').substringBefore('-')

    private fun compareSemVer(a: String, b: String): Int {
        val pa = a.split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.').map { it.toIntOrNull() ?: 0 }
        val len = maxOf(pa.size, pb.size, 3)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun parseHashForFile(sumsText: String, fileName: String): String {
        for (rawLine in sumsText.lineSequence()) {
            val line = rawLine.trim('\uFEFF', ' ', '\t')
            if (line.isBlank()) continue
            val parts = line.split(Regex("\\s+"))
            if (parts.size >= 2 && parts[1].trimStart('*').equals(fileName, true)) {
                return parts[0].trim('\uFEFF')
            }
        }
        return ""
    }

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var r: Int
            while (input.read(buf).also { r = it } > 0) {
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}