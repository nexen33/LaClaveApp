package com.jc.laclave.ui.i18n

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 全局语言注册表与冷启动同步镜像：
 * - 非 UI 线程（AutofillService / BiometricPrompt / 解析器）通过 @Volatile current 零阻塞读取
 * - 写入语言偏好时同步落盘轻量 SharedPreferences 镜像，确保系统直接拉起 AutofillService 时首帧即可命中用户语言
 */
object AppStringsRegistry {
    private const val PREF_NAME = "laclave_lang_mirror"
    private const val KEY_LANG = "app_language"

    @Volatile
    var currentLanguage: AppLanguage = AppLanguage.ZH
        private set

    val current: AppStrings
        get() = currentLanguage.strings

    fun ensureLoaded(context: Context): AppStrings {
        val code = runCatching {
            context.applicationContext
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LANG, AppLanguage.ZH.code)
        }.getOrNull()
        val lang = AppLanguage.fromCode(code)
        currentLanguage = lang
        return lang.strings
    }

    fun update(context: Context?, languageCode: String) {
        val lang = AppLanguage.fromCode(languageCode)
        currentLanguage = lang
        if (context != null) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LANG, lang.code)
                    .apply()
            }
        }
    }
}

val LocalAppStrings = compositionLocalOf<AppStrings> { ZhStrings }

/**
 * 提供语言切换文本透明度与微位移 lambda，严格在 Draw 阶段消费，避免动画帧触发全树重组，同时保持卡片与图标静止
 */
val LocalLangTextAlphaProvider = compositionLocalOf<() -> Float> { { 1f } }
val LocalLangTextOffsetYProvider = compositionLocalOf<() -> Float> { { 0f } }

@Composable
fun Modifier.langTextFade(): Modifier {
    val alphaProvider = LocalLangTextAlphaProvider.current
    val offsetYProvider = LocalLangTextOffsetYProvider.current
    return this.graphicsLayer {
        alpha = alphaProvider()
        translationY = offsetYProvider() * density
    }
}
