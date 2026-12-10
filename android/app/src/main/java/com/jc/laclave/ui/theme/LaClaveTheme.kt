package com.jc.laclave.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jc.laclave.R

// 仅包含 Regular 字重，配合 FontWeight.Normal 防止 Android 合成发虚假粗体
val PacificoFontFamily = FontFamily(Font(R.font.pacifico_regular, weight = FontWeight.Normal))

// 统一对齐原版 CSS fontWeight: 'bold' (700)
val LaClaveBoldWeight = FontWeight.Bold

object LaClaveMotion {
    fun <T> spatialSpring() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMedium
    )
}

@Immutable
data class LaClaveDimensions(
    val textXs: TextUnit,
    val textSm: TextUnit,
    val textBase: TextUnit,
    val textLg: TextUnit,
    val textXl: TextUnit,
    val text2xl: TextUnit,
    val text3xl: TextUnit,
    val iconSm: Dp,
    val iconBase: Dp,
    val iconLg: Dp,
    val iconXl: Dp
)

// 对齐原版 App.tsx:31-78 (--text-* / --icon-* × setTextZoom(83))
private val SmallDimensions = LaClaveDimensions(
    textXs = 10.0.sp,
    textSm = 11.6.sp,
    textBase = 13.3.sp,
    textLg = 14.9.sp,
    textXl = 16.6.sp,
    text2xl = 19.9.sp,
    text3xl = 23.2.sp,
    iconSm = 15.dp,
    iconBase = 20.dp,
    iconLg = 23.dp,
    iconXl = 40.dp
)

private val StandardDimensions = LaClaveDimensions(
    textXs = 11.6.sp,
    textSm = 13.3.sp,
    textBase = 14.9.sp,
    textLg = 16.6.sp,
    textXl = 18.3.sp,
    text2xl = 21.6.sp,
    text3xl = 24.9.sp,
    iconSm = 18.dp,
    iconBase = 23.dp,
    iconLg = 27.dp,
    iconXl = 43.dp
)

private val LargeDimensions = LaClaveDimensions(
    textXs = 13.3.sp,
    textSm = 14.9.sp,
    textBase = 16.6.sp,
    textLg = 18.3.sp,
    textXl = 19.9.sp,
    text2xl = 23.2.sp,
    text3xl = 26.6.sp,
    iconSm = 20.dp,
    iconBase = 25.dp,
    iconLg = 28.dp,
    iconXl = 45.dp
)

val LocalLaClaveDimens = compositionLocalOf { StandardDimensions }
val LocalFontSizeMode = staticCompositionLocalOf { "standard" }
val LocalIsDarkTheme = staticCompositionLocalOf { false }

val DarkAccentOnColor = Color(0xFF0E1014)

val DARK_PALETTE_MAP: Map<String, String> = mapOf(
    "#FF3B30" to "#FF6E66",
    "#FF9500" to "#FFB047",
    "#FFCC00" to "#F5CE42",
    "#4CD964" to "#63D97C",
    "#5AC8FA" to "#6FD0F7",
    "#007AFF" to "#64AEFF",
    "#5856D6" to "#9492F5",
    "#FF2D55" to "#FF6B88",
    "#AF52DE" to "#C884F0",
    "#FF8A65" to "#FFA080",
    "#4DD0E1" to "#66D6E4",
    "#AED581" to "#B8DC8C",
    "#F06292" to "#F285AA",
    "#BA68C8" to "#CF8CE0",
    "#4DB6AC" to "#66C7BD",
    "#7986CB" to "#97A3E3"
)

private val DARK_SEMANTIC_ACCENT_MAP: Map<String, String> = mapOf(
    "#34C759" to "#63D97C",
    "#FFB74D" to "#FFC168",
    "#9575CD" to "#B39DDB",
    "#A10022" to "#FF6E66",
    "#D32F2F" to "#FF6E66"
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF007AFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF001D36),
    secondary = Color(0xFF5856D6),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E2FF),
    onSecondaryContainer = Color(0xFF16134A),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFF5F5F7),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFFE5E5EA),
    error = Color(0xFFA10022),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF64AEFF),
    onPrimary = DarkAccentOnColor,
    primaryContainer = Color(0xFF1D3554),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFFC884F0),
    onSecondary = DarkAccentOnColor,
    secondaryContainer = Color(0xFF3E2452),
    onSecondaryContainer = Color(0xFFF4D9FF),
    background = Color(0xFF111317),
    onBackground = Color(0xFFECEFF4),
    surface = Color(0xFF1B1D22),
    onSurface = Color(0xFFECEFF4),
    surfaceVariant = Color(0xFF22252C),
    onSurfaceVariant = Color(0xFF9BA1AE),
    surfaceContainerLowest = Color(0xFF15171C),
    surfaceContainerLow = Color(0xFF1B1D22),
    surfaceContainer = Color(0xFF22252C),
    surfaceContainerHigh = Color(0xFF2B2F38),
    surfaceContainerHighest = Color(0xFF343944),
    outline = Color(0xFF383D49),
    outlineVariant = Color(0xFF2D313B),
    error = Color(0xFFFF6E66),
    onError = DarkAccentOnColor
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

fun onAccentColor(isDark: Boolean): Color = if (isDark) DarkAccentOnColor else Color.White

fun darkHexFor(lightHex: String): String? {
    val norm = lightHex.trim().uppercase()
    return DARK_PALETTE_MAP[norm] ?: DARK_SEMANTIC_ACCENT_MAP[norm]
}

/**
 * 纯 Kotlin HSL 兜底收敛：对未列入 16 色表的自定义色值收敛饱和度并提亮至 L1/L2 可读区间
 */
fun adaptRgbForDark(r: Int, g: Int, b: Int): Triple<Int, Int, Int> {
    val rf = (r.coerceIn(0, 255)) / 255f
    val gf = (g.coerceIn(0, 255)) / 255f
    val bf = (b.coerceIn(0, 255)) / 255f
    val max = maxOf(rf, gf, bf)
    val min = minOf(rf, gf, bf)
    val delta = max - min
    var h = 0f
    if (delta > 1e-5f) {
        h = when (max) {
            rf -> ((gf - bf) / delta) % 6f
            gf -> (bf - rf) / delta + 2f
            else -> (rf - gf) / delta + 4f
        }
        h /= 6f
        if (h < 0f) h += 1f
    }
    val lOrig = (max + min) / 2f
    val sOrig = if (delta <= 1e-5f) 0f else delta / (1f - kotlin.math.abs(2f * lOrig - 1f)).coerceAtLeast(1e-5f)
    val s = sOrig.coerceAtMost(0.72f)
    val l = lOrig.coerceIn(0.64f, 0.76f)
    if (s <= 1e-5f) {
        val v = (l * 255f).toInt().coerceIn(0, 255)
        return Triple(v, v, v)
    }
    val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
    val p = 2f * l - q
    fun hueToRgb(tRaw: Float): Float {
        var t = tRaw
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 0.5f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }
    var outR = (hueToRgb(h + 1f / 3f) * 255f).toInt().coerceIn(0, 255)
    var outG = (hueToRgb(h) * 255f).toInt().coerceIn(0, 255)
    var outB = (hueToRgb(h - 1f / 3f) * 255f).toInt().coerceIn(0, 255)

    // 若深蓝等高饱和低亮度色相按 0.64~0.76 仍未满足对 L1 (#1B1D22) 4.5:1，逐步提亮 L
    fun relLum(ri: Int, gi: Int, bi: Int): Double {
        fun lin(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin(ri) + 0.7152 * lin(gi) + 0.0722 * lin(bi)
    }
    var curL = l
    val surfLum = 0.01175 // #1B1D22 相对亮度
    while ((relLum(outR, outG, outB) + 0.05) / (surfLum + 0.05) < 4.55 && curL < 0.92f) {
        curL = (curL + 0.04f).coerceAtMost(0.92f)
        val q2 = if (curL < 0.5f) curL * (1f + s) else curL + s - curL * s
        val p2 = 2f * curL - q2
        fun hue2(tRaw: Float): Float {
            var t = tRaw
            if (t < 0f) t += 1f
            if (t > 1f) t -= 1f
            return when {
                t < 1f / 6f -> p2 + (q2 - p2) * 6f * t
                t < 0.5f -> q2
                t < 2f / 3f -> p2 + (q2 - p2) * (2f / 3f - t) * 6f
                else -> p2
            }
        }
        outR = (hue2(h + 1f / 3f) * 255f).toInt().coerceIn(0, 255)
        outG = (hue2(h) * 255f).toInt().coerceIn(0, 255)
        outB = (hue2(h - 1f / 3f) * 255f).toInt().coerceIn(0, 255)
    }
    return Triple(outR, outG, outB)
}

fun adaptAccentColor(color: Color, isDark: Boolean): Color {
    if (!isDark) return color
    val r = (color.red * 255f + 0.5f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f + 0.5f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f + 0.5f).toInt().coerceIn(0, 255)
    val key = "#%02X%02X%02X".format(r, g, b)
    val mappedHex = darkHexFor(key)
    if (mappedHex != null) {
        val mr = mappedHex.substring(1, 3).toInt(16)
        val mg = mappedHex.substring(3, 5).toInt(16)
        val mb = mappedHex.substring(5, 7).toInt(16)
        return Color(red = mr / 255f, green = mg / 255f, blue = mb / 255f, alpha = color.alpha)
    }
    val (ar, ag, ab) = adaptRgbForDark(r, g, b)
    return Color(red = ar / 255f, green = ag / 255f, blue = ab / 255f, alpha = color.alpha)
}

fun parseHexColor(
    hex: String?,
    fallback: Color = Color(0xFFFF3B30),
    isDark: Boolean = false
): Color {
    val rawColor = if (hex.isNullOrBlank()) {
        fallback
    } else {
        if (isDark) {
            val mappedHex = darkHexFor(hex)
            if (mappedHex != null) {
                return try {
                    Color(android.graphics.Color.parseColor(mappedHex))
                } catch (_: Exception) {
                    adaptAccentColor(fallback, isDark = true)
                }
            }
        }
        try {
            Color(android.graphics.Color.parseColor(hex.trim()))
        } catch (_: Exception) {
            fallback
        }
    }
    return if (isDark) adaptAccentColor(rawColor, isDark = true) else rawColor
}

/**
 * 仅在 large 放大模式下将豁免控件与弹窗锁定为 standard 基准；
 * small 缩小模式下保持同步缩小 (1:1 复刻 App.tsx:81-95 .font-large .exempt-standard)
 */
@Composable
fun ExemptLargeOnlyFontScale(content: @Composable () -> Unit) {
    val mode = LocalFontSizeMode.current
    val effectiveDimens = if (mode == "large") StandardDimensions else LocalLaClaveDimens.current
    CompositionLocalProvider(LocalLaClaveDimens provides effectiveDimens, content = content)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LaClaveTheme(
    isDark: Boolean,
    fontSizeMode: String,
    content: @Composable () -> Unit
) {
    val targetStep = when (fontSizeMode) {
        "small" -> 0f
        "large" -> 2f
        else -> 1f
    }
    val animStep by animateFloatAsState(
        targetValue = targetStep,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "font_scale_step"
    )
    val dimens = when {
        animStep <= 0f -> SmallDimensions
        animStep >= 2f -> LargeDimensions
        animStep == 1f -> StandardDimensions
        animStep < 1f -> lerpDimensions(SmallDimensions, StandardDimensions, animStep)
        else -> lerpDimensions(StandardDimensions, LargeDimensions, animStep - 1f)
    }

    val currentDensity = LocalDensity.current
    val configuration = LocalConfiguration.current
    // 1:1 复刻 main.tsx:7-17 392dp 自适应缩放引擎
    val minDimDp = minOf(configuration.screenWidthDp, configuration.screenHeightDp).coerceAtLeast(1)
    val zoomRatio = (minDimDp / 392f).coerceIn(0.85f, 1.25f)

    // 锁定系统 fontScale=1f 并等比应用 392dp 视口缩放，禁用越界拉伸模糊
    CompositionLocalProvider(
        LocalDensity provides Density(density = currentDensity.density * zoomRatio, fontScale = 1f),
        LocalFontSizeMode provides fontSizeMode,
        LocalLaClaveDimens provides dimens,
        LocalIsDarkTheme provides isDark,
        LocalOverscrollFactory provides null
    ) {
        MaterialExpressiveTheme(
            colorScheme = if (isDark) DarkColors else LightColors,
            motionScheme = MotionScheme.expressive(),
            shapes = ExpressiveShapes
        ) {
            // 直接覆写 LocalTextStyle 对齐原版 index.css line-height: 1.5 (上下均分半行距)
            CompositionLocalProvider(
                LocalTextStyle provides TextStyle(
                    fontFamily = FontFamily.Default,
                    lineHeight = 1.5.em,
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.None
                    ),
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                content = content
            )
        }
    }
}

private fun lerpDimensions(a: LaClaveDimensions, b: LaClaveDimensions, t: Float): LaClaveDimensions {
    fun f(x: Float, y: Float) = x + (y - x) * t
    return LaClaveDimensions(
        textXs = f(a.textXs.value, b.textXs.value).sp,
        textSm = f(a.textSm.value, b.textSm.value).sp,
        textBase = f(a.textBase.value, b.textBase.value).sp,
        textLg = f(a.textLg.value, b.textLg.value).sp,
        textXl = f(a.textXl.value, b.textXl.value).sp,
        text2xl = f(a.text2xl.value, b.text2xl.value).sp,
        text3xl = f(a.text3xl.value, b.text3xl.value).sp,
        iconSm = f(a.iconSm.value, b.iconSm.value).dp,
        iconBase = f(a.iconBase.value, b.iconBase.value).dp,
        iconLg = f(a.iconLg.value, b.iconLg.value).dp,
        iconXl = f(a.iconXl.value, b.iconXl.value).dp
    )
}
