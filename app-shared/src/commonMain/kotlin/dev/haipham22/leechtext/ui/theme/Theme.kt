package dev.haipham22.leechtext.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import dev.haipham22.leechtext.resources.Res
import dev.haipham22.leechtext.resources.hanken_grotesk_400
import dev.haipham22.leechtext.resources.hanken_grotesk_600
import dev.haipham22.leechtext.resources.jetbrains_mono_400
import dev.haipham22.leechtext.resources.literata_400
import dev.haipham22.leechtext.resources.noticia_text_400
import dev.haipham22.leechtext.resources.roboto_400
import dev.haipham22.leechtext.resources.roboto_condensed_400
import dev.haipham22.leechtext.resources.space_grotesk_600
import dev.haipham22.leechtext.resources.space_grotesk_700
import org.jetbrains.compose.resources.Font

/**
 * Teal Archivist — design system đã duyệt trên Google Stitch
 * (project 4250987222274687179, asset "Teal Archivist" v3, light only).
 * Spec đầy đủ: docs/stitch-design.md
 */
private val TealArchivistLight: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF006A63),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF27847C),
        onPrimaryContainer = Color(0xFF000606),
        secondary = Color(0xFF466460),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFC5E6E1),
        onSecondaryContainer = Color(0xFF4A6865),
        tertiary = Color(0xFF8E4C30),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFAC6446),
        onTertiaryContainer = Color(0xFFFFFFFF),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF93000A),
        background = Color(0xFFF7FAF8),
        onBackground = Color(0xFF181C1C),
        surface = Color(0xFFF7FAF8),
        onSurface = Color(0xFF181C1C),
        surfaceVariant = Color(0xFFE0E3E2),
        onSurfaceVariant = Color(0xFF3E4947),
        outline = Color(0xFF6E7977),
        outlineVariant = Color(0xFFBDC9C6),
        inverseSurface = Color(0xFF2D3131),
        inverseOnSurface = Color(0xFFEEF1F0),
        inversePrimary = Color(0xFF80D5CC),
        surfaceDim = Color(0xFFD7DBD9),
        surfaceBright = Color(0xFFF7FAF8),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF1F4F3),
        surfaceContainer = Color(0xFFEBEFED),
        surfaceContainerHigh = Color(0xFFE6E9E7),
        surfaceContainerHighest = Color(0xFFE0E3E2),
    )

/** Fonts subset tiếng Việt — subset thiếu glyph nào Skia tự fallback hệ thống. */
@Composable
fun DisplayFont() = FontFamily(
    Font(Res.font.space_grotesk_600, FontWeight.SemiBold),
    Font(Res.font.space_grotesk_700, FontWeight.Bold),
)

@Composable
private fun BodyFont() = FontFamily(
    Font(Res.font.hanken_grotesk_400, FontWeight.Normal),
    Font(Res.font.hanken_grotesk_600, FontWeight.SemiBold),
)

/** Mono cho số liệu: chương, phần trăm, URL (mọi con số đo đếm đều mono theo design). */
@Composable
fun MonoFont() = FontFamily(Font(Res.font.jetbrains_mono_400, FontWeight.Normal))

/** Danh sách phông chữ hỗ trợ cho toàn bộ giao diện app (Cá nhân hoá -> Văn bản). */
val UiFontOptions: List<Pair<String, String>> =
    listOf(
        "system" to "Hệ thống (iOS / Windows)",
        "roboto" to "Roboto",
        "hanken" to "Hanken Grotesk",
        "roboto_condensed" to "Roboto Condensed",
        "literata" to "Literata (Có chân)",
        "noticia" to "Noticia Text (Có chân)",
    )

fun isValidUiFontKey(key: String): Boolean =
    key in setOf("system", "roboto", "hanken", "roboto_condensed", "literata", "noticia") ||
        (key.startsWith("file:") && key.length > 5)

fun uiFontLabel(key: String): String =
    when {
        key.startsWith("file:") -> key.removePrefix("file:").substringBeforeLast('.')
        else -> UiFontOptions.firstOrNull { it.first == key }?.second ?: "Hệ thống (iOS / Windows)"
    }

@Composable
fun uiFontFamily(key: String): FontFamily =
    when {
        key.startsWith("file:") -> AppThemePref.userFontFamilyResolver?.invoke(key.removePrefix("file:")) ?: FontFamily.Default
        key == "roboto" -> FontFamily(Font(Res.font.roboto_400, FontWeight.Normal))
        key == "hanken" -> BodyFont()
        key == "roboto_condensed" -> FontFamily(Font(Res.font.roboto_condensed_400, FontWeight.Normal))
        key == "literata" -> FontFamily(Font(Res.font.literata_400, FontWeight.Normal))
        key == "noticia" -> FontFamily(Font(Res.font.noticia_text_400, FontWeight.Normal))
        else -> FontFamily.Default
    }

private fun TextStyle.scaledWith(
    family: FontFamily,
    scale: Float,
): TextStyle =
    copy(
        fontFamily = family,
        fontSize = if (fontSize.isSpecified) fontSize * scale else fontSize,
        lineHeight = if (lineHeight.isSpecified) lineHeight * scale else lineHeight,
    )

@Composable
private fun appTypography(
    fontKey: String,
    scale: Float,
): Typography {
    val s = scale.coerceIn(0.85f, 1.35f)
    val body = uiFontFamily(fontKey)
    val display = if (fontKey == "hanken") DisplayFont() else body
    val base = Typography()
    return base.copy(
        displayLarge = base.displayLarge.scaledWith(display, s),
        displayMedium = base.displayMedium.scaledWith(display, s),
        displaySmall = base.displaySmall.scaledWith(display, s),
        headlineLarge = base.headlineLarge.scaledWith(display, s).copy(letterSpacing = (-0.01).em),
        headlineMedium = base.headlineMedium.scaledWith(display, s).copy(letterSpacing = (-0.01).em),
        headlineSmall = base.headlineSmall.scaledWith(display, s).copy(letterSpacing = (-0.01).em),
        titleLarge = base.titleLarge.scaledWith(display, s).copy(letterSpacing = (-0.01).em),
        titleMedium = base.titleMedium.scaledWith(display, s),
        titleSmall = base.titleSmall.scaledWith(body, s),
        bodyLarge = base.bodyLarge.scaledWith(body, s),
        bodyMedium = base.bodyMedium.scaledWith(body, s),
        bodySmall = base.bodySmall.scaledWith(body, s),
        labelLarge = base.labelLarge.scaledWith(body, s),
        labelMedium = base.labelMedium.scaledWith(body, s),
        labelSmall = base.labelSmall.scaledWith(body, s),
    )
}

/**
 * Teal Archivist dark — cùng seed teal #006A63, tonal M3 dark. Dùng khi hệ
 * thống bật Dark Mode (iOS/Android); desktop luôn light.
 */
private val TealArchivistDark: ColorScheme =
    darkColorScheme(
        primary = Color(0xFF80D5CC),
        onPrimary = Color(0xFF003733),
        primaryContainer = Color(0xFF004F49),
        onPrimaryContainer = Color(0xFF9CF1E7),
        secondary = Color(0xFFAFCFC9),
        onSecondary = Color(0xFF1F3532),
        secondaryContainer = Color(0xFF354B48),
        onSecondaryContainer = Color(0xFFC5E6E1),
        tertiary = Color(0xFFFFB68C),
        onTertiary = Color(0xFF54220B),
        tertiaryContainer = Color(0xFF6F3817),
        onTertiaryContainer = Color(0xFFFFDCC4),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF0E1514),
        onBackground = Color(0xFFDDE4E1),
        surface = Color(0xFF0E1514),
        onSurface = Color(0xFFDDE4E1),
        surfaceVariant = Color(0xFF3F4947),
        onSurfaceVariant = Color(0xFFBEC9C6),
        outline = Color(0xFF889390),
        outlineVariant = Color(0xFF3F4947),
        inverseSurface = Color(0xFFDDE4E1),
        inverseOnSurface = Color(0xFF2B3230),
        inversePrimary = Color(0xFF006A63),
        surfaceDim = Color(0xFF0E1514),
        surfaceBright = Color(0xFF343C3A),
        surfaceContainerLowest = Color(0xFF090F0E),
        surfaceContainerLow = Color(0xFF131A19),
        surfaceContainer = Color(0xFF1A211F),
        surfaceContainerHigh = Color(0xFF1E2624),
        surfaceContainerHighest = Color(0xFF29312F),
    )

/**
 * Tiện ích parse mã màu hex (#RRGGBB hoặc #AARRGGBB) an toàn — fallback về vBook Blue #0288D1.
 */
fun parseHexColorOrDefault(
    hex: String,
    fallback: Color = Color(0xFF0288D1),
): Color {
    val clean = hex.trim().removePrefix("#")
    return runCatching {
        when (clean.length) {
            6 -> Color(0xFF000000L or clean.toLong(16))
            8 -> Color(clean.toLong(16))
            else -> fallback
        }
    }.getOrDefault(fallback)
}

/** Pha trộn tuyến tính hai màu (ratio = 0 -> a, ratio = 1 -> b). */
private fun blendColors(
    a: Color,
    b: Color,
    ratio: Float,
): Color {
    val r = ratio.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * r,
        green = a.green + (b.green - a.green) * r,
        blue = a.blue + (b.blue - a.blue) * r,
        alpha = a.alpha + (b.alpha - a.alpha) * r,
    )
}

/**
 * Trạng thái Cá nhân hoá toàn app (chủ đề, kiểu giao diện, màu nhấn, Liquid Glass, nền, AMOLED, lái xe).
 * mutableState — đổi ngay lập tức không cần restart; persist qua setting.json.
 */
object AppThemePref {
    var value by androidx.compose.runtime.mutableStateOf("system")
        private set
    var uiStyle by androidx.compose.runtime.mutableStateOf("material3")
        private set
    var accentColorHex by androidx.compose.runtime.mutableStateOf("#0288D1")
        private set
    var liquidGlassMode by androidx.compose.runtime.mutableStateOf("translucent")
        private set
    var appBackground by androidx.compose.runtime.mutableStateOf("none")
        private set
    var amoledDark by androidx.compose.runtime.mutableStateOf(false)
        private set
    var drivingMode by androidx.compose.runtime.mutableStateOf(false)
        private set
    var drivingDimScreen by androidx.compose.runtime.mutableStateOf(true)
        private set
    var uiFont by androidx.compose.runtime.mutableStateOf("system")
        private set
    var uiFontScale by androidx.compose.runtime.mutableStateOf(1.0f)
        private set
    var keepScreenOnReadingAudio by androidx.compose.runtime.mutableStateOf(true)
        private set

    /** Hook nạp font người dùng tự thêm (.ttf/.otf) — đăng ký từ SliceApp (sharedMain). */
    var userFontFamilyResolver: ((String) -> FontFamily?)? = null

    val accentColor: Color
        get() = parseHexColorOrDefault(accentColorHex)

    private var loaded = false

    /** Đọc setting 1 lần đầu composition — các lần đổi đi qua các setter bên dưới. */
    fun initFromSettings() {
        if (loaded) return
        loaded = true
        reloadFromSettings()
    }

    /** Nạp lại toàn bộ cấu hình giao diện (dùng sau khi khôi phục sao lưu hoặc reset). */
    fun reloadFromSettings() {
        val s = dev.haipham22.leechtext.util.SettingsRepository.load()
        value = s.appTheme.takeIf { it in setOf("system", "light", "dark", "auto_time") } ?: "system"
        uiStyle = s.uiStyle.takeIf { it in setOf("material3", "liquid_glass", "flat", "eink") } ?: "material3"
        accentColorHex = s.accentColor.ifBlank { "#0288D1" }
        liquidGlassMode = s.liquidGlassMode.takeIf { it in setOf("translucent", "tinted") } ?: "translucent"
        appBackground = s.appBackground.takeIf { it in setOf("none", "soft", "warm") } ?: "none"
        amoledDark = s.amoledDark
        drivingMode = s.drivingMode
        drivingDimScreen = s.drivingDimScreen
        uiFont = s.uiFont.takeIf { isValidUiFontKey(it) } ?: "system"
        uiFontScale = s.uiFontScale.coerceIn(0.85f, 1.35f)
        keepScreenOnReadingAudio = s.keepScreenOnReadingAudio
    }

    fun set(v: String) {
        value = v
        persist { it.copy(appTheme = v) }
    }

    fun updateUiStyle(style: String) {
        uiStyle = style
        persist { it.copy(uiStyle = style) }
    }

    fun updateAccentColor(hex: String) {
        accentColorHex = hex
        persist { it.copy(accentColor = hex) }
    }

    fun updateLiquidGlassMode(mode: String) {
        liquidGlassMode = mode
        persist { it.copy(liquidGlassMode = mode) }
    }

    fun updateAppBackground(bg: String) {
        appBackground = bg
        persist { it.copy(appBackground = bg) }
    }

    fun updateAmoledDark(enabled: Boolean) {
        amoledDark = enabled
        persist { it.copy(amoledDark = enabled) }
    }

    fun updateDrivingMode(enabled: Boolean) {
        drivingMode = enabled
        persist { it.copy(drivingMode = enabled) }
    }

    fun updateDrivingDimScreen(enabled: Boolean) {
        drivingDimScreen = enabled
        persist { it.copy(drivingDimScreen = enabled) }
    }

    fun updateUiFont(font: String) {
        val valid = font.takeIf { isValidUiFontKey(it) } ?: "system"
        uiFont = valid
        persist { it.copy(uiFont = valid) }
    }

    fun updateUiFontScale(scale: Float) {
        val clamped = scale.coerceIn(0.85f, 1.35f)
        uiFontScale = clamped
        persist { it.copy(uiFontScale = clamped) }
    }

    fun updateKeepScreenOnReadingAudio(enabled: Boolean) {
        keepScreenOnReadingAudio = enabled
        persist { it.copy(keepScreenOnReadingAudio = enabled) }
    }

    private fun persist(transform: (dev.haipham22.leechtext.util.AppSettings) -> dev.haipham22.leechtext.util.AppSettings) {
        val repo = dev.haipham22.leechtext.util.SettingsRepository
        repo.save(transform(repo.load()))
    }
}

private fun buildPersonalizedColorScheme(
    dark: Boolean,
    uiStyle: String,
    accent: Color,
    liquidGlassMode: String,
    appBackground: String,
    amoledDark: Boolean,
): ColorScheme {
    // 1. E-Ink: tương phản trắng-đen thuần tối đa cho màn hình giấy điện tử
    if (uiStyle == "eink") {
        return if (dark) {
            darkColorScheme(
                primary = Color.White,
                onPrimary = Color.Black,
                primaryContainer = Color(0xFF222222),
                onPrimaryContainer = Color.White,
                secondary = Color(0xFFDDDDDD),
                onSecondary = Color.Black,
                secondaryContainer = Color(0xFF1A1A1A),
                onSecondaryContainer = Color.White,
                background = Color.Black,
                onBackground = Color.White,
                surface = Color.Black,
                onSurface = Color.White,
                surfaceVariant = Color(0xFF181818),
                onSurfaceVariant = Color(0xFFCCCCCC),
                outline = Color.White,
                outlineVariant = Color(0xFF555555),
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color(0xFF0A0A0A),
                surfaceContainer = Color(0xFF141414),
                surfaceContainerHigh = Color(0xFF1C1C1C),
                surfaceContainerHighest = Color(0xFF262626),
            )
        } else {
            lightColorScheme(
                primary = Color.Black,
                onPrimary = Color.White,
                primaryContainer = Color(0xFFEEEEEE),
                onPrimaryContainer = Color.Black,
                secondary = Color(0xFF222222),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFEAEAEA),
                onSecondaryContainer = Color.Black,
                background = Color.White,
                onBackground = Color.Black,
                surface = Color.White,
                onSurface = Color.Black,
                surfaceVariant = Color(0xFFF2F2F2),
                onSurfaceVariant = Color(0xFF333333),
                outline = Color.Black,
                outlineVariant = Color(0xFF999999),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Color.White,
                surfaceContainer = Color(0xFFF7F7F7),
                surfaceContainerHigh = Color(0xFFEDEDED),
                surfaceContainerHighest = Color(0xFFE0E0E0),
            )
        }
    }

    val base = if (dark) TealArchivistDark else TealArchivistLight
    val effectivePrimary = if (dark) blendColors(accent, Color.White, 0.25f) else accent
    val onPrimaryColor = if (dark) Color(0xFF001E2E) else Color.White
    val primaryContainerColor =
        if (dark) blendColors(accent, Color.Black, 0.55f) else blendColors(accent, Color.White, 0.80f)
    val onPrimaryContainerColor =
        if (dark) blendColors(accent, Color.White, 0.82f) else blendColors(accent, Color.Black, 0.55f)
    val secondaryContainerColor =
        if (dark) blendColors(accent, Color(0xFF181D20), 0.72f) else blendColors(accent, Color.White, 0.86f)

    // 2. Điều chỉnh nền theo kiểu giao diện (Liquid Glass / Phẳng / Material 3) + Nền + AMOLED
    val glassRatio = if (liquidGlassMode == "tinted") 0.14f else 0.06f
    val lightBg =
        when {
            uiStyle == "liquid_glass" -> blendColors(Color(0xFFF6F9FC), accent, glassRatio)
            appBackground == "warm" -> Color(0xFFF8F4EC)
            appBackground == "soft" -> Color(0xFFF1F5F9)
            uiStyle == "flat" -> Color(0xFFFFFFFF)
            else -> base.background
        }
    val darkBg =
        when {
            amoledDark -> Color.Black
            uiStyle == "liquid_glass" -> blendColors(Color(0xFF0C1116), accent, glassRatio)
            appBackground == "warm" -> Color(0xFF161310)
            appBackground == "soft" -> Color(0xFF0E131B)
            else -> base.background
        }

    val bg = if (dark) darkBg else lightBg
    val lowest =
        when {
            dark && amoledDark -> Color.Black
            dark -> blendColors(bg, Color.Black, 0.2f)
            uiStyle == "flat" -> Color.White
            else -> blendColors(bg, Color.White, 0.65f)
        }
    val low =
        when {
            dark && amoledDark -> Color(0xFF0A0A0A)
            dark -> blendColors(bg, Color.White, 0.04f)
            uiStyle == "liquid_glass" -> blendColors(Color.White, accent, glassRatio * 0.75f)
            uiStyle == "flat" -> Color(0xFFFAFAFA)
            else -> blendColors(bg, Color.Black, 0.025f)
        }
    val mid =
        when {
            dark && amoledDark -> Color(0xFF111111)
            dark -> blendColors(bg, Color.White, 0.07f)
            uiStyle == "liquid_glass" -> blendColors(Color.White, accent, glassRatio * 1.1f)
            uiStyle == "flat" -> Color(0xFFF4F5F6)
            else -> blendColors(bg, Color.Black, 0.045f)
        }
    val high =
        when {
            dark && amoledDark -> Color(0xFF171717)
            dark -> blendColors(bg, Color.White, 0.10f)
            uiStyle == "liquid_glass" -> blendColors(Color.White, accent, glassRatio * 1.4f)
            uiStyle == "flat" -> Color(0xFFECEEEF)
            else -> blendColors(bg, Color.Black, 0.065f)
        }
    val highest =
        when {
            dark && amoledDark -> Color(0xFF1F1F1F)
            dark -> blendColors(bg, Color.White, 0.14f)
            else -> blendColors(bg, Color.Black, 0.09f)
        }

    return base.copy(
        primary = effectivePrimary,
        onPrimary = onPrimaryColor,
        primaryContainer = primaryContainerColor,
        onPrimaryContainer = onPrimaryContainerColor,
        secondaryContainer = secondaryContainerColor,
        onSecondaryContainer = if (dark) Color(0xFFE3EEF5) else blendColors(accent, Color.Black, 0.45f),
        background = bg,
        surface = bg,
        surfaceBright = if (dark) blendColors(bg, Color.White, 0.12f) else bg,
        surfaceDim = if (dark) bg else blendColors(bg, Color.Black, 0.08f),
        surfaceContainerLowest = lowest,
        surfaceContainerLow = low,
        surfaceContainer = mid,
        surfaceContainerHigh = high,
        surfaceContainerHighest = highest,
    )
}

/** Theme app — áp dụng toàn bộ cấu hình Cá nhân hoá ([AppThemePref]). */
@Composable
fun LeechTextTheme(content: @Composable () -> Unit) {
    AppThemePref.initFromSettings()
    val dark =
        when (AppThemePref.value) {
            "dark" -> true
            "light" -> false
            "auto_time" -> {
                val hour = dev.haipham22.leechtext.util.localHourOfDay()
                hour !in 6..18
            }
            else -> isSystemInDarkTheme()
        }
    val scheme =
        buildPersonalizedColorScheme(
            dark = dark,
            uiStyle = AppThemePref.uiStyle,
            accent = AppThemePref.accentColor,
            liquidGlassMode = AppThemePref.liquidGlassMode,
            appBackground = AppThemePref.appBackground,
            amoledDark = AppThemePref.amoledDark,
        )
    MaterialTheme(
        colorScheme = scheme,
        typography = appTypography(AppThemePref.uiFont, AppThemePref.uiFontScale),
        content = content,
    )
}
