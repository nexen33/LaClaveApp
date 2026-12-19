package com.jc.laclave.autofill

import com.jc.laclave.core.autofill.AutofillMatchResult
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.ui.i18n.AppStringsRegistry
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.PassNoteDto
import java.util.concurrent.atomic.AtomicInteger

sealed class AutofillResolutionMode {
    data class DirectFill(val match: AutofillMatchResult) : AutofillResolutionMode()
    data class ShowPicker(
        val trustedMatches: List<AutofillMatchResult>,
        val suggestions: List<PassNoteDto>,
        val requiresHttpWarning: Boolean
    ) : AutofillResolutionMode()
}

sealed class AutofillAuthPromptStrategy {
    data class ShowAuth(
        val inlineTitle: String,
        val dropdownTitle: String,
        val dropdownSubtitle: String
    ) : AutofillAuthPromptStrategy()

    data object Silent : AutofillAuthPromptStrategy()
}

/**
 * 进程内滑动窗口存在性探测节流器：防范恶意进程通过高频触发 Autofill 枚举已保存域名/包名
 */
class AutofillProbeRateLimiter(
    private val windowMs: Long = 10_000L,
    private val maxProbes: Int = 30
) {
    private val lock = Any()
    private val timestamps = LongArray(maxProbes.coerceAtLeast(1))
    private var head = 0
    private var count = 0

    fun tryAcquire(nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        if (maxProbes <= 0) return false
        while (count > 0) {
            val oldestIdx = (head - count + timestamps.size) % timestamps.size
            if (nowMs - timestamps[oldestIdx] >= windowMs) {
                count--
            } else {
                break
            }
        }
        if (count >= maxProbes) return false
        timestamps[head] = nowMs
        head = (head + 1) % timestamps.size
        count++
        true
    }
}

/**
 * 填充裁决与自动记忆安全策略（纯 Kotlin 逻辑，可在 JVM 单元测试直接验证）
 */
object AutofillResolutionPolicy {

    fun resolveAuthPrompt(
        hasConfiguredMatch: Boolean,
        onlyBoundEnabled: Boolean
    ): AutofillAuthPromptStrategy {
        val s = AppStringsRegistry.current
        return when {
            hasConfiguredMatch -> AutofillAuthPromptStrategy.ShowAuth(
                inlineTitle = s.afInlineUnlockTitle,
                dropdownTitle = s.afDropdownUnlockTitle,
                dropdownSubtitle = s.afDropdownUnlockSubtitle
            )
            onlyBoundEnabled -> AutofillAuthPromptStrategy.Silent
            else -> AutofillAuthPromptStrategy.ShowAuth(
                inlineTitle = s.afInlineLinkFillTitle,
                dropdownTitle = s.afDropdownLinkFillTitle,
                dropdownSubtitle = s.afDropdownLinkFillSubtitle
            )
        }
    }

    /**
     * 仅对开启开关时的非 Chrome 可信浏览器挂载 FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE，避免干扰 Chrome 原生模式或原生 App
     */
    fun shouldUseCompatBrowserInvisibleSave(
        callingPackageName: String,
        isTrustedBrowser: Boolean,
        compatBrowserSaveEnabled: Boolean
    ): Boolean {
        if (!compatBrowserSaveEnabled || !isTrustedBrowser) return false
        return !callingPackageName.trim().equals("com.android.chrome", ignoreCase = true)
    }

    fun decide(
        trustedMatches: List<AutofillMatchResult>,
        suggestions: List<PassNoteDto>,
        isInsecureHttp: Boolean
    ): AutofillResolutionMode {
        if (trustedMatches.size == 1 && !trustedMatches[0].requiresHttpWarning && !isInsecureHttp) {
            return AutofillResolutionMode.DirectFill(trustedMatches[0])
        }
        val httpWarning = isInsecureHttp || trustedMatches.any { it.requiresHttpWarning }
        return AutofillResolutionMode.ShowPicker(
            trustedMatches = trustedMatches,
            suggestions = suggestions,
            requiresHttpWarning = httpWarning
        )
    }

    /**
     * 仅在设置开启、非 HTTP 明文站点、且该条目尚未绑定当前目标 URI 时允许展示“自动记忆”
     */
    fun canOfferAutoLearn(
        target: ParsedAutofillTarget?,
        note: PassNoteDto?,
        autoLearnSettingEnabled: Boolean
    ): Boolean {
        if (!autoLearnSettingEnabled || target == null) return false
        if (target is ParsedAutofillTarget.Web && target.normalized.isInsecureHttp) return false
        if (note == null) return true

        val targetCanonical = target.canonicalUri
        return note.uris.none { raw ->
            UriNormalizer.normalizeAnyUri(raw)?.first == targetCanonical
        }
    }
}

object AutofillRequestCodeGenerator {
    private val counter = AtomicInteger(10_000)
    fun nextRequestCode(): Int = counter.incrementAndGet()
}

