package com.amrnasser.barq.engine

import com.amrnasser.barq.models.QualityOptionItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object QualityResolver {
    private val audioOnlyExts = setOf(".mp3", ".m4a", ".opus", ".wav", ".flac", ".ogg", ".aac")

    fun classifyVideoQualityTier(width: Int, height: Int): Int {
        if (width > 0 && height > 0) {
            val shortS = min(width, height)
            val longS = max(width, height)
            return when {
                shortS >= 2000 || longS >= 3800 -> 2160
                shortS >= 1350 || longS >= 2500 -> 1440
                shortS >= 1000 || longS >= 1900 -> 1080
                shortS >= 680 || longS >= 1260 -> 720
                shortS >= 450 || longS >= 840 -> 480
                shortS >= 330 || longS >= 620 -> 360
                shortS >= 220 || longS >= 400 -> 240
                else -> shortS
            }
        }
        return height
    }

    fun shortCodecName(raw: String?): String {
        val vc = raw.orEmpty().lowercase()
        return when {
            vc.startsWith("av01") -> "AV1"
            vc.startsWith("vp9") || vc.startsWith("vp09") -> "VP9"
            vc.startsWith("avc1") || vc.contains("h264") -> "H.264"
            vc.startsWith("hev1") || vc.startsWith("hvc1") || vc.contains("h265") -> "HEVC"
            raw.isNullOrBlank() -> "—"
            else -> raw.substringBefore('.').uppercase()
        }
    }

    fun extractAvailableQualities(
        info: JsonObject,
        audioLang: String = "original",
        uiLang: String = "ar"
    ): List<QualityOptionItem> {
        val duration = info.dbl("duration")
        val lang = audioLang.trim().lowercase()
        val aSel = if (lang.isNotBlank() && lang != "original") {
            "bestaudio[language^=$lang][ext=m4a]/bestaudio[language^=$lang]/bestaudio[ext=m4a]/bestaudio"
        } else {
            "bestaudio[ext=m4a]/bestaudio"
        }

        val formats = (info["formats"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: return emptyList()

        val audioFormats = formats.filter { f ->
            val ac = f.str("acodec")
            val vc = f.str("vcodec")
            ac.isNotBlank() && ac != "none" && (vc.isBlank() || vc == "none")
        }

        var bestAudioSize = 0L
        if (audioFormats.isNotEmpty()) {
            val langMatches = if (lang != "original") {
                audioFormats.filter { it.str("language").startsWith(lang, true) }
            } else emptyList()
            val pool = langMatches.ifEmpty { audioFormats }
            val bestA = pool.maxByOrNull { max(it.dbl("abr"), it.dbl("tbr")) }
            if (bestA != null) {
                bestAudioSize = max(bestA.long("filesize"), bestA.long("filesize_approx"))
                val abr = max(bestA.dbl("abr"), bestA.dbl("tbr"))
                if (bestAudioSize == 0L && duration > 0 && abr > 0) {
                    bestAudioSize = ((abr * 1000.0 / 8.0) * duration).toLong()
                }
            }
        }

        val grouped = linkedMapOf<Triple<Int, Int, String>, QualityOptionItem>()

        for (f in formats) {
            val fid = f.str("format_id")
            val vc = f.str("vcodec")
            val ext = f.str("ext")
            if (fid.isBlank() || vc == "none") continue
            if (vc.isBlank() && ("." + ext.trimStart('.').lowercase()) in audioOnlyExts) continue

            val w = f.long("width").toInt()
            val h = f.long("height").toInt()
            val tier = classifyVideoQualityTier(w, h)
            if (tier <= 0) continue

            val fpsRaw = f.dbl("fps")
            val fpsInt = if (fpsRaw > 0) fpsRaw.roundToInt() else 0
            val fpsBucket = if (fpsInt >= 48) 60 else if (fpsInt > 0) 30 else 0
            val vcShort = shortCodecName(vc)
            val hasAudio = f.str("acodec") != "none"
            val isWm = "$fid ${f.str("format_note")}".contains("watermark", true)

            var vSize = max(f.long("filesize"), f.long("filesize_approx"))
            val tbr = max(f.dbl("vbr"), f.dbl("tbr"))
            if (vSize == 0L && duration > 0 && tbr > 0) {
                vSize = ((tbr * 1000.0 / 8.0) * duration).toLong()
            }

            val totalSize = if (hasAudio) vSize else if (vSize > 0) vSize + bestAudioSize else 0L
            val fmtSpec = if (hasAudio) fid else "$fid+$aSel/$fid"
            val resDim = if (w > 0 && h > 0) "${w}x${h}" else "${tier}p"
            val tierLbl = when {
                tier >= 2160 -> "4K (2160p)"
                tier >= 1440 -> "2K (1440p)"
                else -> "${tier}p"
            }

            val cand = QualityOptionItem(
                tier = tier,
                qualityKey = tier.toString(),
                label = tierLbl,
                resolution = resDim,
                fps = fpsInt,
                codec = vcShort,
                ext = ext.ifBlank { "mp4" }.uppercase(),
                sizeBytes = totalSize,
                hasAudio = hasAudio,
                formatSpec = fmtSpec,
                tbr = tbr,
                isAudio = false,
                isWatermark = isWm
            )

            val key = Triple(tier, fpsBucket, vcShort)
            val prev = grouped[key]
            if (prev == null ||
                (prev.isWatermark && !cand.isWatermark) ||
                (prev.isWatermark == cand.isWatermark &&
                    (cand.tbr > prev.tbr || (cand.sizeBytes > 0 && prev.sizeBytes == 0L)))
            ) {
                grouped[key] = cand
            }
        }

        fun codecRank(c: String) = when (c) {
            "VP9" -> 3
            "H.264" -> 2
            "AV1", "HEVC" -> 1
            else -> 0
        }

        val sorted = grouped.values.sortedWith(
            compareByDescending<QualityOptionItem> { it.tier }
                .thenByDescending { it.fps }
                .thenByDescending { codecRank(it.codec) }
                .thenByDescending { it.tbr }
        ).toMutableList()

        val mp3Size = if (bestAudioSize > 0) bestAudioSize else if (duration > 0) ((192.0 * 1000.0 / 8.0) * duration).toLong() else 0L
        sorted += QualityOptionItem(
            tier = 0,
            qualityKey = "mp3",
            label = if (uiLang == "ar") "MP3 (صوت فقط)" else "MP3 (Audio Only)",
            resolution = "Audio",
            fps = 0,
            codec = "MP3 • 192kbps",
            ext = "MP3",
            sizeBytes = mp3Size,
            hasAudio = true,
            formatSpec = "",
            tbr = 192.0,
            isAudio = true
        )
        return sorted
    }

    fun pickBestForTier(
        avail: List<QualityOptionItem>,
        targetTier: Int,
        codecPref: String = "vp9",
        fpsPref: String = "prefer60"
    ): QualityOptionItem? {
        val cands = avail.filter { !it.isAudio && it.tier == targetTier }
        if (cands.isEmpty()) return null
        val prefCodec = if (codecPref == "vp9") "VP9" else "H.264"

        return cands.maxWithOrNull(
            compareBy<QualityOptionItem>(
                { o ->
                    val fpsOk = if (fpsPref == "max30") (if (o.fps == 0 || o.fps <= 35) 1 else 0) else (if (o.fps >= 48) 1 else 0)
                    if (fpsPref == "force60" || fpsPref == "max30") fpsOk else 0
                },
                { o ->
                    when {
                        o.codec == prefCodec -> 3
                        o.codec == "VP9" || o.codec == "H.264" -> 2
                        else -> 1
                    }
                },
                { o -> if (fpsPref == "max30") -o.fps else o.fps },
                { o -> o.tbr }
            )
        )
    }

    fun resolveQualityPolicy(
        reqTier: Int,
        avail: List<QualityOptionItem>,
        missingPolicy: String,
        codecPref: String = "vp9",
        fpsPref: String = "prefer60"
    ): Triple<String, QualityOptionItem?, String> {
        val tiers = avail.filter { !it.isAudio && it.tier > 0 }.map { it.tier }.distinct().sorted()
        if (tiers.isEmpty()) return Triple("ask", null, "missing")

        if (reqTier in tiers) {
            return Triple("use", pickBestForTier(avail, reqTier, codecPref, fpsPref), "")
        }

        return when (missingPolicy.trim().lowercase()) {
            "highest" -> Triple("use", pickBestForTier(avail, tiers.last(), codecPref, fpsPref), "highest")
            "lowest" -> Triple("use", pickBestForTier(avail, tiers.first(), codecPref, fpsPref), "lowest")
            "next_higher" -> {
                val h = tiers.firstOrNull { it > reqTier }
                if (h != null) Triple("use", pickBestForTier(avail, h, codecPref, fpsPref), "next_higher")
                else Triple("ask", null, "no_higher")
            }
            "next_lower" -> {
                val l = tiers.lastOrNull { it < reqTier }
                if (l != null) Triple("use", pickBestForTier(avail, l, codecPref, fpsPref), "next_lower")
                else Triple("ask", null, "no_lower")
            }
            else -> Triple("ask", null, "missing")
        }
    }

    private fun JsonObject.str(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.dbl(key: String): Double = this[key]?.jsonPrimitive?.doubleOrNull ?: 0.0
    private fun JsonObject.long(key: String): Long = this[key]?.jsonPrimitive?.longOrNull ?: 0L
}