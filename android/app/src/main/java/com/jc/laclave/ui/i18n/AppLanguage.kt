package com.jc.laclave.ui.i18n

import java.util.Locale

/**
 * 应用内置语言定义：
 * - code 作为 DataStore 与同步镜像的唯一持久化键
 * - nativeLabel 固定采用各自母语自称，用于语言选择下拉列表
 */
enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
    val locale: Locale
) {
    ZH("zh", "简体中文", Locale.SIMPLIFIED_CHINESE),
    EN("en", "English", Locale.ENGLISH),
    DE("de", "Deutsch", Locale.GERMAN);

    val strings: AppStrings
        get() = when (this) {
            ZH -> ZhStrings
            EN -> EnStrings
            DE -> DeStrings
        }

    companion object {
        fun fromCode(code: String?): AppLanguage = when (code?.lowercase(Locale.ROOT)) {
            "en" -> EN
            "de" -> DE
            else -> ZH
        }
    }
}
