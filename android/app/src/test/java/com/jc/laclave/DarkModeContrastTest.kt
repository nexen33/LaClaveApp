package com.jc.laclave

import androidx.compose.ui.graphics.Color
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.settings.SettingsGroupId
import com.jc.laclave.ui.settings.resolveSettingsGroupColors
import com.jc.laclave.ui.theme.DARK_PALETTE_MAP
import com.jc.laclave.ui.theme.adaptRgbForDark
import com.jc.laclave.ui.theme.darkHexFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 深色模式视觉规范与 WCAG 2.1 对比度契约单元测试：
 * 1. 验证 VibrantColors.PALETTE 16 个规范浅色存储键值零变动
 * 2. 验证 16 色深色映射及常用语义色对 L1/L2 表面及深墨反色字 (#0E1014) 对比度 >= 4.5:1
 * 3. 验证主/次文本在 5 级冷岩灰表面上的可读性达标
 * 4. 验证未收录自定义色值的 HSL 兜底收敛算法稳定满足 >= 4.5:1
 */
class DarkModeContrastTest {

    private companion object {
        const val LIGHT_BG_L0 = "#F5F5F7"
        const val LIGHT_SURFACE_WHITE = "#FFFFFF"
        const val DARK_BG_L0 = "#111317"
        const val DARK_LOWEST_L05 = "#15171C"
        const val DARK_SURFACE_L1 = "#1B1D22"
        const val DARK_CONTAINER_L2 = "#22252C"
        const val DARK_HIGH_L25 = "#24272E"
        const val DARK_ON_SURFACE = "#ECEFF4"
        const val DARK_ON_SURFACE_VARIANT = "#9BA1AE"
        const val DARK_ON_ACCENT = "#0E1014"
    }

    private fun linearizeChannel(channel255: Int): Double {
        val srgb = channel255 / 255.0
        return if (srgb <= 0.03928) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(hex: String): Double {
        val clean = hex.trim().removePrefix("#")
        require(clean.length == 6) { "Invalid hex: $hex" }
        val r = clean.substring(0, 2).toInt(16)
        val g = clean.substring(2, 4).toInt(16)
        val b = clean.substring(4, 6).toInt(16)
        return 0.2126 * linearizeChannel(r) + 0.7152 * linearizeChannel(g) + 0.0722 * linearizeChannel(b)
    }

    private fun contrastRatio(hexA: String, hexB: String): Double {
        val lumA = relativeLuminance(hexA)
        val lumB = relativeLuminance(hexB)
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun canonicalPaletteRemainsUnchanged() {
        val expected = listOf(
            "#FF3B30", "#FF9500", "#FFCC00", "#4CD964", "#5AC8FA", "#007AFF", "#5856D6", "#FF2D55",
            "#AF52DE", "#FF8A65", "#4DD0E1", "#AED581", "#F06292", "#BA68C8", "#4DB6AC", "#7986CB"
        )
        assertEquals(expected, VibrantColors.PALETTE)
        assertEquals(16, DARK_PALETTE_MAP.size)
    }

    @Test
    fun allSixteenDarkColorsMeetWcagContrastTargets() {
        VibrantColors.PALETTE.forEach { lightHex ->
            val darkHex = darkHexFor(lightHex)
            assertNotNull("Missing dark mapping for $lightHex", darkHex)
            val mapped = darkHex!!

            val vsL1 = contrastRatio(mapped, DARK_SURFACE_L1)
            val vsL2 = contrastRatio(mapped, DARK_CONTAINER_L2)
            val vsHigh = contrastRatio(mapped, DARK_HIGH_L25)
            val vsOnAccent = contrastRatio(mapped, DARK_ON_ACCENT)

            assertTrue("$lightHex -> $mapped vs L1=$vsL1 < 4.5", vsL1 >= 4.5)
            assertTrue("$lightHex -> $mapped vs L2=$vsL2 < 4.5", vsL2 >= 4.5)
            assertTrue("$lightHex -> $mapped vs High=$vsHigh < 4.5", vsHigh >= 4.5)
            assertTrue("$lightHex -> $mapped vs onAccent=$vsOnAccent < 4.5", vsOnAccent >= 4.5)
        }
    }

    @Test
    fun darkSurfaceTypographyMeetsContrastTargets() {
        listOf(DARK_BG_L0, DARK_LOWEST_L05, DARK_SURFACE_L1, DARK_CONTAINER_L2).forEach { bgHex ->
            val primaryCr = contrastRatio(DARK_ON_SURFACE, bgHex)
            val secondaryCr = contrastRatio(DARK_ON_SURFACE_VARIANT, bgHex)
            assertTrue("Primary text vs $bgHex = $primaryCr < 7.0", primaryCr >= 7.0)
            assertTrue("Secondary text vs $bgHex = $secondaryCr < 4.5", secondaryCr >= 4.5)
        }
    }

    @Test
    fun hslFallbackProducesReadableColorsForCustomHexes() {
        val extremeCustomHexes = listOf("#0000FF", "#800000", "#101010", "#FFFF00", "#004400")
        extremeCustomHexes.forEach { hex ->
            val clean = hex.removePrefix("#")
            val r = clean.substring(0, 2).toInt(16)
            val g = clean.substring(2, 4).toInt(16)
            val b = clean.substring(4, 6).toInt(16)
            val (ar, ag, ab) = adaptRgbForDark(r, g, b)
            val adaptedHex = "#%02X%02X%02X".format(ar, ag, ab)
            val crL1 = contrastRatio(adaptedHex, DARK_SURFACE_L1)
            val crOnInk = contrastRatio(adaptedHex, DARK_ON_ACCENT)
            assertTrue("Fallback $hex -> $adaptedHex vs L1=$crL1 < 4.5", crL1 >= 4.5)
            assertTrue("Fallback $hex -> $adaptedHex vs onInk=$crOnInk < 4.5", crOnInk >= 4.5)
        }
    }

    @Test
    fun semanticAccentColorsMeetWcagContrastTargets() {
        val semanticHexes = listOf("#34C759", "#FFB74D", "#9575CD", "#A10022", "#D32F2F")
        semanticHexes.forEach { lightHex ->
            val mapped = darkHexFor(lightHex)
            assertNotNull("Missing dark semantic mapping for $lightHex", mapped)
            val crL1 = contrastRatio(mapped!!, DARK_SURFACE_L1)
            val crL2 = contrastRatio(mapped, DARK_CONTAINER_L2)
            val crOnInk = contrastRatio(mapped, DARK_ON_ACCENT)
            assertTrue("$lightHex -> $mapped vs L1=$crL1 < 4.5", crL1 >= 4.5)
            assertTrue("$lightHex -> $mapped vs L2=$crL2 < 4.5", crL2 >= 4.5)
            assertTrue("$lightHex -> $mapped vs onAccent=$crOnInk < 4.5", crOnInk >= 4.5)
        }
    }

    private fun Color.toHexRgb(): String {
        val r = (red * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = (green * 255f + 0.5f).toInt().coerceIn(0, 255)
        val b = (blue * 255f + 0.5f).toInt().coerceIn(0, 255)
        return "#%02X%02X%02X".format(r, g, b)
    }

    @Test
    fun allSettingsGroupsMeetWcagContrastInClassicAndSoftPalettes() {
        for (mode in listOf("classic", "soft")) {
            for (group in SettingsGroupId.entries) {
                val lightColors = resolveSettingsGroupColors(group, mode, isDark = false)
                val lightHeaderHex = lightColors.headerTitle.toHexRgb()
                val lightCrL0 = contrastRatio(lightHeaderHex, LIGHT_BG_L0)
                val lightCrWhite = contrastRatio(lightHeaderHex, LIGHT_SURFACE_WHITE)
                // 浅色分组加粗大标题满足 WCAG AA Large Text (>= 3.0:1)
                assertTrue(
                    "Light header $group ($mode) $lightHeaderHex vs L0=$lightCrL0 < 3.0",
                    lightCrL0 >= 3.0
                )
                assertTrue(
                    "Light header $group ($mode) $lightHeaderHex vs White=$lightCrWhite < 3.0",
                    lightCrWhite >= 3.0
                )

                val darkColors = resolveSettingsGroupColors(group, mode, isDark = true)
                val darkAccentHex = darkColors.accent.toHexRgb()
                val darkHeaderHex = darkColors.headerTitle.toHexRgb()
                listOf("accent" to darkAccentHex, "header" to darkHeaderHex).forEach { (role, hex) ->
                    val crL1 = contrastRatio(hex, DARK_SURFACE_L1)
                    val crL2 = contrastRatio(hex, DARK_CONTAINER_L2)
                    val crOnAccent = contrastRatio(hex, DARK_ON_ACCENT)
                    assertTrue("Dark $role $group ($mode) $hex vs L1=$crL1 < 4.5", crL1 >= 4.5)
                    assertTrue("Dark $role $group ($mode) $hex vs L2=$crL2 < 4.5", crL2 >= 4.5)
                    assertTrue("Dark $role $group ($mode) $hex vs onAccent=$crOnAccent < 4.5", crOnAccent >= 4.5)
                }
            }
        }
    }
}
