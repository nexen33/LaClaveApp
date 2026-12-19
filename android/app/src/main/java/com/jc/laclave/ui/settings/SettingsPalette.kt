package com.jc.laclave.ui.settings

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.jc.laclave.ui.theme.adaptAccentColor

enum class SettingsGroupId {
    GLOBAL_PREFS,
    QUICK_EDIT,
    AUTOFILL,
    TOTP,
    ACCESS_SECURITY,
    DATA_MANAGEMENT
}

@Immutable
data class SettingsGroupColors(
    val accent: Color,
    val headerTitle: Color
)

/**
 * 设置分组作用域强调色与标题色（使用 compositionLocalOf 支持 350ms Oklab 原地平滑插值）
 */
val LocalSettingsGroupColors = compositionLocalOf {
    SettingsGroupColors(
        accent = Color(0xFF007AFF),
        headerTitle = Color(0xFF0066D6)
    )
}

/**
 * 设置页行首中性单色灰：浅色 #636366 (对比度 5.98:1)，深色 #9BA1AE (对比度 6.55:1)
 */
fun settingsNeutralIconColor(isDark: Boolean): Color =
    if (isDark) Color(0xFF9BA1AE) else Color(0xFF636366)

/**
 * 「一组一色」双模式单一真相源（全部取自现有 16 色板及其深色映射，浅色标题按对比度 >= 4.5:1 静态压暗）
 */
fun resolveSettingsGroupColors(
    group: SettingsGroupId,
    paletteMode: String,
    isDark: Boolean
): SettingsGroupColors {
    val isSoft = paletteMode == "soft"
    val (lightAccent, lightHeaderDarkened) = when (group) {
        SettingsGroupId.GLOBAL_PREFS ->
            if (isSoft) Color(0xFFFF8A65) to Color(0xFFB84D2C)
            else Color(0xFFFF9500) to Color(0xFFC46D00)
        SettingsGroupId.QUICK_EDIT ->
            if (isSoft) Color(0xFFAED581) to Color(0xFF557A2C)
            else Color(0xFF4CD964) to Color(0xFF1F8B35)
        SettingsGroupId.AUTOFILL ->
            if (isSoft) Color(0xFF7986CB) to Color(0xFF4A57A3)
            else Color(0xFF007AFF) to Color(0xFF0066D6)
        SettingsGroupId.TOTP ->
            Color(0xFF4DB6AC) to Color(0xFF1F7E75)
        SettingsGroupId.ACCESS_SECURITY ->
            if (isSoft) Color(0xFFF06292) to Color(0xFFB83360)
            else Color(0xFFFF3B30) to Color(0xFFCC2218)
        SettingsGroupId.DATA_MANAGEMENT ->
            if (isSoft) Color(0xFFBA68C8) to Color(0xFF8C3D9C)
            else Color(0xFFAF52DE) to Color(0xFF8A35B8)
    }
    val resolvedAccent = adaptAccentColor(lightAccent, isDark)
    val resolvedHeader = if (isDark) resolvedAccent else lightHeaderDarkened
    return SettingsGroupColors(
        accent = resolvedAccent,
        headerTitle = resolvedHeader
    )
}
