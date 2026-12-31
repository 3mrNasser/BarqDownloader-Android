package com.amrnasser.barq.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class BarqPalette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val card: Color,
    val cardAlt: Color,
    val inputBg: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val textMuted: Color,
    val textDisabled: Color,
    val accent: Color,
    val accentHover: Color,
    val accentSoft: Color,
    val accentText: Color,
    val accentOn: Color,
    val secondary: Color,
    val secondaryLight: Color,
    val secondaryHover: Color,
    val secondarySoft: Color,
    val secondaryText: Color,
    val secondaryOn: Color,
    val dangerBg: Color,
    val dangerBorder: Color,
    val dangerText: Color,
    val warnText: Color,
    val warnBorder: Color,
    val secBg: Color,
    val progBg: Color,
    val thumbBg: Color,
    val infoText: Color
)

data class ThemeMeta(
    val key: String,
    val arName: String,
    val enName: String
)

private fun hex(v: String): Color = Color(android.graphics.Color.parseColor(v))

private fun darkPalette(
    accent: String, accentHover: String, accentSoft: String, accentText: String,
    sec: String, secLight: String, secHover: String, secSoft: String, secText: String,
    bg: String = "#0D1117", surface: String = "#131822", card: String = "#181E29",
    cardAlt: String = "#141A24", inputBg: String = "#1E2533", border: String = "#273042",
    borderStrong: String = "#364259", text: String = "#E6EDF6", textMuted: String = "#8B98AD",
    textDisabled: String = "#5C687D", secBg: String = "#1F2634",
    accentOn: String = "#FFFFFF", secondaryOn: String = "#FFFFFF"
) = BarqPalette(
    isDark = true,
    bg = hex(bg), surface = hex(surface), card = hex(card), cardAlt = hex(cardAlt),
    inputBg = hex(inputBg), border = hex(border), borderStrong = hex(borderStrong),
    text = hex(text), textMuted = hex(textMuted), textDisabled = hex(textDisabled),
    accent = hex(accent), accentHover = hex(accentHover), accentSoft = hex(accentSoft),
    accentText = hex(accentText), accentOn = hex(accentOn),
    secondary = hex(sec), secondaryLight = hex(secLight), secondaryHover = hex(secHover),
    secondarySoft = hex(secSoft), secondaryText = hex(secText), secondaryOn = hex(secondaryOn),
    dangerBg = hex("#331B22"), dangerBorder = hex("#6E2836"), dangerText = hex("#FCA5A5"),
    warnText = hex("#FBBF24"), warnBorder = hex("#B45309"),
    secBg = hex(secBg), progBg = hex("#232B3A"), thumbBg = hex("#0A0D12"), infoText = hex("#93C5FD")
)

private fun lightPalette(
    accent: String, accentHover: String, accentSoft: String, accentText: String,
    sec: String, secLight: String, secHover: String, secSoft: String, secText: String,
    bg: String = "#F4F6FA", surface: String = "#FFFFFF", card: String = "#FFFFFF",
    cardAlt: String = "#F8FAFC", inputBg: String = "#F8FAFC", border: String = "#DCE3EE",
    borderStrong: String = "#C7D2E3", text: String = "#0F172A", textMuted: String = "#475569",
    textDisabled: String = "#94A3B8", secBg: String = "#EFF3F8",
    accentOn: String = "#FFFFFF", secondaryOn: String = "#FFFFFF"
) = BarqPalette(
    isDark = false,
    bg = hex(bg), surface = hex(surface), card = hex(card), cardAlt = hex(cardAlt),
    inputBg = hex(inputBg), border = hex(border), borderStrong = hex(borderStrong),
    text = hex(text), textMuted = hex(textMuted), textDisabled = hex(textDisabled),
    accent = hex(accent), accentHover = hex(accentHover), accentSoft = hex(accentSoft),
    accentText = hex(accentText), accentOn = hex(accentOn),
    secondary = hex(sec), secondaryLight = hex(secLight), secondaryHover = hex(secHover),
    secondarySoft = hex(secSoft), secondaryText = hex(secText), secondaryOn = hex(secondaryOn),
    dangerBg = hex("#FEE2E2"), dangerBorder = hex("#FCA5A5"), dangerText = hex("#B91C1C"),
    warnText = hex("#B45309"), warnBorder = hex("#D97706"),
    secBg = hex(secBg), progBg = hex("#E2E8F0"), thumbBg = hex("#E2E8F0"), infoText = hex("#2563EB")
)

object BarqThemes {
    val palettes: Map<String, BarqPalette> = mapOf(
        // Dark Group (9)
        "dark_blue" to darkPalette("#3B82F6", "#2563EB", "#14233C", "#93C5FD", "#0EA5E9", "#38BDF8", "#0284C7", "#112736", "#7DD3FC"),
        "dark_deep_blue" to darkPalette("#1D4ED8", "#2563EB", "#112247", "#93C5FD", "#1E40AF", "#3B82F6", "#1D4ED8", "#0F1E3D", "#60A5FA",
            bg = "#070E1A", surface = "#0B1528", card = "#0F1C34", cardAlt = "#0C172B", inputBg = "#142340",
            border = "#1D3154", borderStrong = "#2B4675", text = "#E2ECFC", textMuted = "#8AA2C7", secBg = "#142442"),
        "dark_glow" to darkPalette("#00D2FF", "#38E4FF", "#09293B", "#67E8F9", "#0EA5E9", "#22D3EE", "#0284C7", "#0B2239", "#7DD3FC",
            bg = "#050A12", surface = "#08101C", card = "#0D1726", cardAlt = "#0A1320", inputBg = "#112033",
            border = "#19334D", borderStrong = "#234B6E", text = "#ECFAFF", textMuted = "#86B4CC", secBg = "#102236", accentOn = "#031926"),
        "dark_crimson_neon" to darkPalette("#FF2A6D", "#FF4782", "#33111E", "#FF7AA8", "#9333EA", "#B668FF", "#7E22CE", "#241236", "#D8B4FE",
            bg = "#0E0E10", surface = "#141417", card = "#18181B", cardAlt = "#131316", inputBg = "#202024",
            border = "#2B2B30", borderStrong = "#3D3D45", text = "#F4F4F5", textMuted = "#A1A1AA", secBg = "#222227"),
        "dark_pink" to darkPalette("#EC4899", "#F472B6", "#331426", "#F9A8D4", "#D946EF", "#E879F9", "#C026D3", "#2D1436", "#F0ABFC",
            bg = "#120D14", surface = "#18111B", card = "#1F1624", cardAlt = "#1A121E", inputBg = "#281C2E",
            border = "#382640", borderStrong = "#4E3559", text = "#F8ECF5", textMuted = "#B395B8", secBg = "#291D30"),
        "dark_indigo" to darkPalette("#6366F1", "#4F46E5", "#1B1E38", "#A5B4FC", "#5B5CE6", "#818CF8", "#4338CA", "#191C36", "#C7D2FE"),
        "dark_emerald" to darkPalette("#10B981", "#059669", "#122B24", "#34D399", "#7C3AED", "#8B5CF6", "#6D28D9", "#1F1730", "#C4B5FD", accentOn = "#061A13"),
        "dark_frost" to darkPalette("#5E81AC", "#81A1C1", "#263242", "#88C0D0", "#4C7399", "#88C0D0", "#5E81AC", "#22303D", "#8FBCBB",
            bg = "#242933", surface = "#292F3B", card = "#2E3440", cardAlt = "#272C36", inputBg = "#353C4A",
            border = "#3B4252", borderStrong = "#4C566A", text = "#ECEFF4", textMuted = "#A5B1C2", secBg = "#353C4A"),
        "dark_oled" to darkPalette("#3B82F6", "#2563EB", "#0E1B30", "#93C5FD", "#6366F1", "#818CF8", "#4F46E5", "#14162E", "#A5B4FC",
            bg = "#05070A", surface = "#0A0D12", card = "#0F131A", cardAlt = "#0B0E14", inputBg = "#141923",
            border = "#1E2533", borderStrong = "#2B3548", secBg = "#141923"),

        // Neon Signature Dark Group (6)
        "dark_obsidian_gold" to darkPalette("#E8B86D", "#F3C882", "#2B2316", "#F3C882", "#C9964C", "#E8B86D", "#B5833B", "#241D13", "#F5D399",
            bg = "#0D0C0B", surface = "#131210", card = "#191714", cardAlt = "#141311", inputBg = "#211E1A",
            border = "#2E2A24", borderStrong = "#423C33", text = "#F4EFE6", textMuted = "#A39A8B", secBg = "#221F1B",
            accentOn = "#17120A", secondaryOn = "#17120A"),
        "dark_arctic_ice" to darkPalette("#38BDF8", "#56CAFA", "#0F283B", "#7DD3FC", "#2563EB", "#60A5FA", "#1D4ED8", "#122240", "#93C5FD",
            bg = "#070E17", surface = "#0C1522", card = "#111E2E", cardAlt = "#0D1826", inputBg = "#16263A",
            border = "#1F344D", borderStrong = "#2E4A6B", text = "#EAF4FC", textMuted = "#8CA8C4", secBg = "#16263B", accentOn = "#051624"),
        "dark_rose_nebula" to darkPalette("#F469B0", "#F884C0", "#30152A", "#F9A8D4", "#A78BFA", "#C4B5FD", "#8B5CF6", "#241A3B", "#DDD6FE",
            bg = "#110B17", surface = "#171020", card = "#1F162B", cardAlt = "#191224", inputBg = "#281D36",
            border = "#362748", borderStrong = "#4B3763", text = "#F6EFFB", textMuted = "#A996BA", secBg = "#281D36",
            accentOn = "#1D0814", secondaryOn = "#140D24"),
        "dark_sunset_ember" to darkPalette("#FB923C", "#FDA75E", "#331E12", "#FDBA74", "#F472B6", "#F9A8D4", "#EC4899", "#301624", "#FBCFE8",
            bg = "#120C0A", surface = "#1A120F", card = "#221814", cardAlt = "#1C1310", inputBg = "#2B1F1A",
            border = "#3C2B24", borderStrong = "#523B32", text = "#FAF1EC", textMuted = "#B39B90", secBg = "#2B1F1A",
            accentOn = "#1C0E05", secondaryOn = "#1F0914"),
        "dark_ocean_depth" to darkPalette("#20DFC1", "#45EAD0", "#0E2E2B", "#5EEAD4", "#38BDF8", "#7DD3FC", "#0EA5E9", "#102738", "#93C5FD",
            bg = "#071313", surface = "#0B1C1B", card = "#102624", cardAlt = "#0C1F1E", inputBg = "#15312F",
            border = "#1E423F", borderStrong = "#2B5955", text = "#E8F8F6", textMuted = "#8AB3AE", secBg = "#14302E",
            accentOn = "#041917", secondaryOn = "#051724"),
        "dark_graphite_lime" to darkPalette("#9BE529", "#B1ED52", "#223012", "#BEF264", "#38BDF8", "#7DD3FC", "#0EA5E9", "#122836", "#7DD3FC",
            bg = "#0E110F", surface = "#141916", card = "#1A211D", cardAlt = "#151B18", inputBg = "#212B25",
            border = "#2D3B32", borderStrong = "#3E5245", text = "#EFF6F0", textMuted = "#95A89B", secBg = "#212B25",
            accentOn = "#111C04", secondaryOn = "#051724"),

        // Light Group (8)
        "light_blue" to lightPalette("#2563EB", "#1D4ED8", "#E8F0FE", "#1D4ED8", "#0284C7", "#0EA5E9", "#0369A1", "#E0F2FE", "#0369A1"),
        "light_vivid" to lightPalette("#007BFF", "#0062D6", "#E0F2FF", "#0062D6", "#00B4D8", "#38BDF8", "#0096C7", "#DCF7FF", "#0284C7",
            bg = "#F2F8FF", cardAlt = "#F7FBFF", inputBg = "#FFFFFF", border = "#CDE2FA", borderStrong = "#9CC4F2",
            text = "#0B192C", textMuted = "#3D5A78", secBg = "#E8F3FF"),
        "light_sky_mint" to lightPalette("#1987CC", "#126BA3", "#DCF0FC", "#0F5F94", "#18A957", "#22C55E", "#128A45", "#DCFCE7", "#15803D",
            bg = "#E3F0FA", surface = "#F7FAFD", cardAlt = "#EDF5FC", inputBg = "#FFFFFF", border = "#BBD7EE", borderStrong = "#8BBCE0",
            text = "#0F2C44", textMuted = "#3B6280", secBg = "#E5F1FA"),
        "light_pink" to lightPalette("#DB2777", "#BE185D", "#FCE7F3", "#BE185D", "#C026D3", "#E879F9", "#A21CAF", "#FAE8FF", "#A21CAF",
            bg = "#FDF2F8", cardAlt = "#FFF7FB", inputBg = "#FFF9FC", border = "#F5CFE2", borderStrong = "#E9A8CA",
            text = "#2B1020", textMuted = "#6E445C", secBg = "#FCEBF4"),
        "light_indigo" to lightPalette("#4F46E5", "#4338CA", "#EEF2FF", "#4338CA", "#5B5CE6", "#6366F1", "#4338CA", "#E0E7FF", "#4338CA"),
        "light_emerald" to lightPalette("#059669", "#047857", "#E6F7F1", "#047857", "#6D28D9", "#7C3AED", "#5B21B6", "#F3EEFF", "#6D28D9"),
        "light_warm" to lightPalette("#2563EB", "#1D4ED8", "#EAE4D7", "#1D4ED8", "#B45309", "#D97706", "#92400E", "#F5EAD6", "#92400E",
            bg = "#F4EFE6", surface = "#FBF8F3", card = "#FFFDF9", cardAlt = "#F6F1E8", inputBg = "#F8F4EC",
            border = "#E2D9C8", borderStrong = "#D0C4AE", text = "#1F242D", textMuted = "#5C584F", secBg = "#EFE9DC"),
        "light_frost" to lightPalette("#4C7399", "#3E6182", "#E3ECF5", "#3B5B7A", "#5E81AC", "#81A1C1", "#4C7399", "#E5EEF7", "#3B5B7A",
            bg = "#ECEFF4", surface = "#F8F9FB", cardAlt = "#E5E9F0", inputBg = "#F5F7FA",
            border = "#D8DEE9", borderStrong = "#C3CCD9", text = "#2E3440", textMuted = "#4C566A", secBg = "#E5E9F0")
    )

    val catalog: List<ThemeMeta> = listOf(
        ThemeMeta("system", "تلقائي حسب النظام (أزرق — افتراضي)", "System Default (Blue)"),
        ThemeMeta("dark_blue", "داكن • أزرق كلاسيكي (Ocean Blue)", "Dark • Ocean Blue"),
        ThemeMeta("dark_deep_blue", "داكن • أزرق داكن (Deep Navy)", "Dark • Deep Navy"),
        ThemeMeta("dark_glow", "داكن • سماوي لامع (Cyber Glow)", "Dark • Cyber Glow"),
        ThemeMeta("dark_crimson_neon", "داكن • نيون قرمزي (Crimson Neon)", "Dark • Crimson Neon"),
        ThemeMeta("dark_pink", "داكن • وردي ناعم (Rose Pink)", "Dark • Rose Pink"),
        ThemeMeta("dark_indigo", "داكن • بنفسجي مائل للأزرق (Indigo)", "Dark • Indigo"),
        ThemeMeta("dark_emerald", "داكن • أخضر زمردي (Emerald)", "Dark • Emerald"),
        ThemeMeta("dark_frost", "داكن • أزرق رمادي هادئ (Frost Slate)", "Dark • Frost Slate"),
        ThemeMeta("dark_oled", "داكن • أسود نقي (AMOLED Blue)", "Dark • AMOLED Blue"),
        ThemeMeta("dark_obsidian_gold", "داكن نيون • أسود وذهبي (Obsidian Gold)", "Dark Neon • Obsidian Gold"),
        ThemeMeta("dark_arctic_ice", "داكن نيون • أزرق جليدي (Arctic Ice)", "Dark Neon • Arctic Ice"),
        ThemeMeta("dark_rose_nebula", "داكن نيون • وردي فضائي (Rose Nebula)", "Dark Neon • Rose Nebula"),
        ThemeMeta("dark_sunset_ember", "داكن نيون • برتقالي غروب (Sunset Ember)", "Dark Neon • Sunset Ember"),
        ThemeMeta("dark_ocean_depth", "داكن نيون • أعماق المحيط (Ocean Depth)", "Dark Neon • Ocean Depth"),
        ThemeMeta("dark_graphite_lime", "داكن نيون • جرافيت ليموني (Graphite Lime)", "Dark Neon • Graphite Lime"),
        ThemeMeta("light_blue", "فاتح • أزرق سماوي (Clean Blue)", "Light • Clean Blue"),
        ThemeMeta("light_vivid", "فاتح • فاتح لامع (Crystal Bright)", "Light • Crystal Bright"),
        ThemeMeta("light_sky_mint", "فاتح • سماوي وأخضر (Sky Mint)", "Light • Sky Mint"),
        ThemeMeta("light_pink", "فاتح • وردي ناعم (Blossom Pink)", "Light • Blossom Pink"),
        ThemeMeta("light_indigo", "فاتح • بنفسجي مائل للأزرق (Soft Indigo)", "Light • Soft Indigo"),
        ThemeMeta("light_emerald", "فاتح • أخضر زمردي (Mint Emerald)", "Light • Mint Emerald"),
        ThemeMeta("light_warm", "فاتح • ورقي دافئ (Warm Paper)", "Light • Warm Paper"),
        ThemeMeta("light_frost", "فاتح • رمادي ثلجي (Frost Light)", "Light • Frost Light")
    )

    fun resolve(pref: String, systemDark: Boolean): BarqPalette {
        val key = when (val norm = pref.trim().lowercase()) {
            "dark" -> "dark_blue"
            "light" -> "light_blue"
            "system", "" -> if (systemDark) "dark_blue" else "light_blue"
            else -> if (palettes.containsKey(norm)) norm else if (systemDark) "dark_blue" else "light_blue"
        }
        return palettes[key] ?: palettes.getValue("dark_blue")
    }

    fun badgeColors(stageKey: String, isDark: Boolean): Pair<Color, Color> {
        val map = if (isDark) darkBadges else lightBadges
        return map[stageKey] ?: map.getValue("idle")
    }

    private val darkBadges = mapOf(
        "idle" to (hex("#232A34") to hex("#9CA3AF")),
        "fetch" to (hex("#1E3A5F") to hex("#93C5FD")),
        "video" to (hex("#064E3B") to hex("#34D399")),
        "audio" to (hex("#164E63") to hex("#67E8F9")),
        "combined" to (hex("#064E3B") to hex("#34D399")),
        "merge" to (hex("#78350F") to hex("#FCD34D")),
        "convert" to (hex("#78350F") to hex("#FCD34D")),
        "metadata" to (hex("#3B1D60") to hex("#DDD6FE")),
        "thumb" to (hex("#3B1D60") to hex("#DDD6FE")),
        "nomusic" to (hex("#581C87") to hex("#F3E8FF")),
        "done" to (hex("#065F46") to hex("#A7F3D0")),
        "paused" to (hex("#4B3612") to hex("#FDE68A")),
        "failed" to (hex("#7F1D1D") to hex("#FCA5A5")),
        "cancelled" to (hex("#2B2F36") to hex("#9CA3AF"))
    )

    private val lightBadges = mapOf(
        "idle" to (hex("#E2E8F0") to hex("#475569")),
        "fetch" to (hex("#DBEAFE") to hex("#1D4ED8")),
        "video" to (hex("#D1FAE5") to hex("#047857")),
        "audio" to (hex("#CFFAFE") to hex("#0E7490")),
        "combined" to (hex("#D1FAE5") to hex("#047857")),
        "merge" to (hex("#FEF3C7") to hex("#B45309")),
        "convert" to (hex("#FEF3C7") to hex("#B45309")),
        "metadata" to (hex("#EDE9FE") to hex("#6D28D9")),
        "thumb" to (hex("#EDE9FE") to hex("#6D28D9")),
        "nomusic" to (hex("#F3E8FF") to hex("#7E22CE")),
        "done" to (hex("#DCFCE7") to hex("#15803D")),
        "paused" to (hex("#FEF3C7") to hex("#B45309")),
        "failed" to (hex("#FEE2E2") to hex("#B91C1C")),
        "cancelled" to (hex("#E2E8F0") to hex("#475569"))
    )
}

val LocalBarqPalette = staticCompositionLocalOf { BarqThemes.palettes.getValue("dark_blue") }

@Composable
fun BarqTheme(
    themePref: String,
    content: @Composable () -> Unit
) {
    val palette = BarqThemes.resolve(themePref, isSystemInDarkTheme())
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentOn,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accentText,
            secondary = palette.secondary,
            onSecondary = palette.secondaryOn,
            secondaryContainer = palette.secondarySoft,
            onSecondaryContainer = palette.secondaryText,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.card,
            onSurfaceVariant = palette.textMuted,
            outline = palette.border,
            outlineVariant = palette.borderStrong,
            error = palette.dangerText,
            errorContainer = palette.dangerBg
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentOn,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accentText,
            secondary = palette.secondary,
            onSecondary = palette.secondaryOn,
            secondaryContainer = palette.secondarySoft,
            onSecondaryContainer = palette.secondaryText,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.card,
            onSurfaceVariant = palette.textMuted,
            outline = palette.border,
            outlineVariant = palette.borderStrong,
            error = palette.dangerText,
            errorContainer = palette.dangerBg
        )
    }

    CompositionLocalProvider(LocalBarqPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}