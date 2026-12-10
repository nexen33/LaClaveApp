package com.jc.laclave

import com.jc.laclave.autofill.AutofillAuthPromptStrategy
import com.jc.laclave.autofill.AutofillProbeRateLimiter
import com.jc.laclave.autofill.AutofillRequestCodeGenerator
import com.jc.laclave.autofill.AutofillResolutionMode
import com.jc.laclave.autofill.AutofillResolutionPolicy
import com.jc.laclave.core.autofill.AutofillMatchResult
import com.jc.laclave.core.autofill.AutofillMatchTier
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.PassNoteDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillServiceLogicTest {

    @Test
    fun resolutionPolicy_directFillsOnlySingleSafeMatch() {
        val note1 = PassNoteDto(1L, "GitHub", "开发", null, "dev@gh.io", "pwd1", uris = listOf("https://github.com"))
        val note2 = PassNoteDto(2L, "GitHub Work", "开发", null, "work@gh.io", "pwd2", uris = listOf("https://github.com"))

        val singleSafe = AutofillResolutionPolicy.decide(
            trustedMatches = listOf(AutofillMatchResult(note1, AutofillMatchTier.EXACT, "https://github.com", false)),
            suggestions = emptyList(),
            isInsecureHttp = false
        )
        assertTrue(singleSafe is AutofillResolutionMode.DirectFill)
        assertEquals(1L, (singleSafe as AutofillResolutionMode.DirectFill).match.note.id)

        // HTTP 降级站点严禁静默直填，必须弹选择器警告
        val singleHttpDowngrade = AutofillResolutionPolicy.decide(
            trustedMatches = listOf(AutofillMatchResult(note1, AutofillMatchTier.EXACT, "https://github.com", true)),
            suggestions = emptyList(),
            isInsecureHttp = true
        )
        assertTrue(singleHttpDowngrade is AutofillResolutionMode.ShowPicker)
        assertTrue((singleHttpDowngrade as AutofillResolutionMode.ShowPicker).requiresHttpWarning)

        // 多条命中必须弹选择器
        val multiMatch = AutofillResolutionPolicy.decide(
            trustedMatches = listOf(
                AutofillMatchResult(note1, AutofillMatchTier.EXACT, "https://github.com", false),
                AutofillMatchResult(note2, AutofillMatchTier.EXACT, "https://github.com", false)
            ),
            suggestions = emptyList(),
            isInsecureHttp = false
        )
        assertTrue(multiMatch is AutofillResolutionMode.ShowPicker)
    }

    @Test
    fun resolutionPolicy_canOfferAutoLearnBlocksHttpAndDuplicates() {
        val httpsTarget = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("https://github.com")!!)
        val httpTarget = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("http://github.com")!!)
        val appTarget = ParsedAutofillTarget.App("com.tencent.mm", "androidapp://com.tencent.mm")

        val boundNote = PassNoteDto(1L, "GH", "开发", null, "a", "p", uris = listOf("https://github.com"))
        val unboundNote = PassNoteDto(2L, "GH2", "开发", null, "b", "p", uris = emptyList())

        assertTrue(AutofillResolutionPolicy.canOfferAutoLearn(httpsTarget, unboundNote, autoLearnSettingEnabled = true))
        assertTrue(AutofillResolutionPolicy.canOfferAutoLearn(appTarget, unboundNote, autoLearnSettingEnabled = true))
        assertFalse(AutofillResolutionPolicy.canOfferAutoLearn(httpsTarget, boundNote, autoLearnSettingEnabled = true))
        assertFalse(AutofillResolutionPolicy.canOfferAutoLearn(httpTarget, unboundNote, autoLearnSettingEnabled = true))
        assertFalse(AutofillResolutionPolicy.canOfferAutoLearn(httpsTarget, unboundNote, autoLearnSettingEnabled = false))
    }

    @Test
    fun requestCodeGenerator_producesMonotonicUniqueIds() {
        val ids = (1..20).map { AutofillRequestCodeGenerator.nextRequestCode() }
        assertEquals(20, ids.distinct().size)
        assertTrue(ids.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun probeRateLimiter_allowsNormalBurstsAndBlocksOracleFlood() {
        val limiter = AutofillProbeRateLimiter(windowMs = 10_000L, maxProbes = 30)
        val baseTime = 1_000_000L
        repeat(30) { idx ->
            assertTrue("Expected probe #$idx allowed", limiter.tryAcquire(baseTime + idx * 100L))
        }
        assertFalse("31st probe within 10s window must be blocked", limiter.tryAcquire(baseTime + 5_000L))
        // 超过 10s 窗口后滑出最老请求，恢复正常放行
        assertTrue(limiter.tryAcquire(baseTime + 10_000L))
    }

    @Test
    fun resolutionPolicy_distinguishesPromptCopyAndSilentMode() {
        val configured = AutofillResolutionPolicy.resolveAuthPrompt(
            hasConfiguredMatch = true,
            onlyBoundEnabled = false
        )
        assertTrue(configured is AutofillAuthPromptStrategy.ShowAuth)
        assertEquals("解锁 La Clave 以填充", (configured as AutofillAuthPromptStrategy.ShowAuth).inlineTitle)

        val configuredSilentToggleOn = AutofillResolutionPolicy.resolveAuthPrompt(
            hasConfiguredMatch = true,
            onlyBoundEnabled = true
        )
        assertTrue(configuredSilentToggleOn is AutofillAuthPromptStrategy.ShowAuth)

        val unboundVisible = AutofillResolutionPolicy.resolveAuthPrompt(
            hasConfiguredMatch = false,
            onlyBoundEnabled = false
        )
        assertTrue(unboundVisible is AutofillAuthPromptStrategy.ShowAuth)
        assertEquals("解锁 La Clave 关联填充", (unboundVisible as AutofillAuthPromptStrategy.ShowAuth).inlineTitle)

        val unboundSilent = AutofillResolutionPolicy.resolveAuthPrompt(
            hasConfiguredMatch = false,
            onlyBoundEnabled = true
        )
        assertEquals(AutofillAuthPromptStrategy.Silent, unboundSilent)
    }

    @Test
    fun compatBrowserInvisibleSave_appliesOnlyToNonChromeTrustedBrowsersWhenEnabled() {
        assertFalse(
            AutofillResolutionPolicy.shouldUseCompatBrowserInvisibleSave(
                callingPackageName = "com.android.chrome",
                isTrustedBrowser = true,
                compatBrowserSaveEnabled = true
            )
        )
        assertFalse(
            AutofillResolutionPolicy.shouldUseCompatBrowserInvisibleSave(
                callingPackageName = "com.native.app",
                isTrustedBrowser = false,
                compatBrowserSaveEnabled = true
            )
        )
        assertFalse(
            AutofillResolutionPolicy.shouldUseCompatBrowserInvisibleSave(
                callingPackageName = "com.opera.browser",
                isTrustedBrowser = true,
                compatBrowserSaveEnabled = false
            )
        )
        assertTrue(
            AutofillResolutionPolicy.shouldUseCompatBrowserInvisibleSave(
                callingPackageName = "com.opera.browser",
                isTrustedBrowser = true,
                compatBrowserSaveEnabled = true
            )
        )
    }
}

