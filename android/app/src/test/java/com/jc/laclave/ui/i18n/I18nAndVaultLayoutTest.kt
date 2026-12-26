package com.jc.laclave.ui.i18n

import com.jc.laclave.autofill.AutofillAuthPromptStrategy
import com.jc.laclave.autofill.AutofillResolutionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class I18nAndVaultLayoutTest {

    @Test
    fun zhAlwaysLocksTwoColumnLayout() {
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("zh", emptyList()))
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("zh", listOf("Banking", "Cryptocurrency")))
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("zh", listOf("银行", "社交")))
    }

    @Test
    fun enAndDeEmptyVaultUsesSingleColumn() {
        assertTrue(VaultLayoutPolicy.useSingleColumnVaultLayout("en", emptyList()))
        assertTrue(VaultLayoutPolicy.useSingleColumnVaultLayout("de", emptyList()))
    }

    @Test
    fun enAndDeShortLatinCategoriesStayTwoColumnAcrossFontSizes() {
        // 100% CJK -> 2 columns
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("en", listOf("银行", "邮箱", "社交"), "large"))
        // Short Latin categories (max 7 chars: "Banking") stay 2 columns across S / M / L
        val shortLatin = listOf("Banking", "Email", "Other", "Work")
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("en", shortLatin, "small"))
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("en", shortLatin, "standard"))
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("en", shortLatin, "large"))
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("de", listOf("Banking", "E-Mail", "Arbeit"), "large"))
    }

    @Test
    fun enAndDeSwitchesToSingleColumnByFontSizeLengthThreshold() {
        // 8-char Latin ("Finanzen"): S(>=10) -> 2 cols, M(>=9) -> 2 cols, L(>=8) -> 1 col
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("de", listOf("Finanzen"), "small"))
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("de", listOf("Finanzen"), "standard"))
        assertTrue(VaultLayoutPolicy.useSingleColumnVaultLayout("de", listOf("Finanzen"), "large"))

        // 9-char Latin ("Sonstiges"): S(>=10) -> 2 cols, M(>=9) -> 1 col, L(>=8) -> 1 col
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("de", listOf("Sonstiges"), "small"))
        assertTrue(VaultLayoutPolicy.useSingleColumnVaultLayout("de", listOf("Sonstiges"), "standard"))
        assertTrue(VaultLayoutPolicy.useSingleColumnVaultLayout("de", listOf("Sonstiges"), "large"))

        // 10-char Latin ("Finanzamt1"): S/M/L all -> 1 col
        assertTrue(VaultLayoutPolicy.useSingleColumnVaultLayout("en", listOf("银行", "Cryptocurrency"), "small"))
        assertTrue(VaultLayoutPolicy.useSingleColumnVaultLayout("de", listOf("银行", "邮箱", "Finanzamt1"), "small"))
    }

    @Test
    fun emojiCodePointsDoNotFalselyTriggerTenCharOverflow() {
        // 5 surrogate-pair emojis = 10 UTF-16 chars but only 5 Unicode code points
        val fiveEmojis = "\uD83D\uDD10\uD83D\uDD11\uD83D\uDEE1\uD83D\uDCB3\uD83C\uDFE6"
        assertEquals(10, fiveEmojis.length)
        assertEquals(5, fiveEmojis.codePointCount(0, fiveEmojis.length))
        assertFalse(VaultLayoutPolicy.useSingleColumnVaultLayout("en", listOf("银行", fiveEmojis)))
    }

    @Test
    fun categoryLengthLimitRespectsLanguageAndCrossLanguageEdits() {
        assertTrue(VaultLayoutPolicy.isValidCategoryNameLength("银行理财卡", null, "zh"))
        assertFalse(VaultLayoutPolicy.isValidCategoryNameLength("银行理财卡片", null, "zh"))
        // Editing an existing long EN category while temporarily in ZH must not be blocked
        assertTrue(VaultLayoutPolicy.isValidCategoryNameLength("Streaming Services", "Streaming Services", "zh"))
        // EN/DE weighted Latin limit <= 16 (CJK = 2, Latin = 1)
        assertEquals(16, VaultLayoutPolicy.weightedLatinLength("1234567890123456"))
        assertTrue(VaultLayoutPolicy.isValidCategoryNameLength("1234567890123456", null, "en"))
        assertFalse(VaultLayoutPolicy.isValidCategoryNameLength("12345678901234567", null, "en"))
        assertEquals(16, VaultLayoutPolicy.weightedLatinLength("银行Bank12345678"))
        assertTrue(VaultLayoutPolicy.isValidCategoryNameLength("银行Bank12345678", null, "de"))
        assertFalse(VaultLayoutPolicy.isValidCategoryNameLength("银行Bank123456789", null, "de"))
    }

    @Test
    fun allThreeLanguagePacksAreCompleteAndPluralsWork() {
        for (lang in AppLanguage.entries) {
            val s = lang.strings
            assertEquals(lang, s.language)
            assertTrue(s.defaultPresetCategories.size == 3)
            assertTrue(s.settingsLanguage.isNotBlank())
            assertTrue(s.vaultLayoutAdjustedToast.isNotBlank())
            assertTrue(s.pinSubtitleLockedOut(15).contains("15"))
            assertTrue(s.pinSubtitleEnterNewDigits(6).contains("6"))
            assertTrue(s.searchResultsHeader.isNotBlank())
            assertTrue(s.searchResultsHeaderLimited(5).contains("5"))
        }
        assertEquals("为您检索到以下账号 (仅显示前5个)：", ZhStrings.searchResultsHeaderLimited(5))
        assertEquals("Matching accounts (top 5):", EnStrings.searchResultsHeaderLimited(5))
        assertEquals("Passende Konten (Top 5):", DeStrings.searchResultsHeaderLimited(5))
        assertEquals("Wrong PIN. 1 attempt\nbefore 1 min lock", EnStrings.toastPinWrongAttemptsLeft(1, 1))
        assertEquals("Wrong PIN. 2 attempts\nbefore 3 mins lock", EnStrings.toastPinWrongAttemptsLeft(2, 3))
        assertEquals("Falsche PIN. Noch 1 Versuch\nvor 1 Minute Sperre", DeStrings.toastPinWrongAttemptsLeft(1, 1))
        assertEquals("Falsche PIN. Noch 2 Versuche\nvor 3 Minuten Sperre", DeStrings.toastPinWrongAttemptsLeft(2, 3))
        assertEquals("Imported 1 account", EnStrings.toastSmartImportSuccess(1))
        assertEquals("Imported 4 accounts", EnStrings.toastSmartImportSuccess(4))
        assertEquals("1 Konto importiert", DeStrings.toastSmartImportSuccess(1))
        assertEquals("4 Konten importiert", DeStrings.toastSmartImportSuccess(4))
        assertEquals(AppLanguage.ZH, AppLanguage.fromCode(null))
        assertEquals(AppLanguage.ZH, AppLanguage.fromCode("unknown"))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("en"))
        assertEquals(AppLanguage.DE, AppLanguage.fromCode("DE"))
    }

    @Test
    fun allStringPropertiesAcrossThreeLanguagesAreNonBlankAndEnDeContainNoCjk() {
        val cjkRegex = Regex("[\u4E00-\u9FFF]")
        val getters = AppStrings::class.java.methods.filter {
            it.parameterCount == 0 && it.returnType == String::class.java && it.name.startsWith("get")
        }
        assertTrue("Expected AppStrings to expose String properties", getters.size >= 150)
        for (lang in AppLanguage.entries) {
            val s = lang.strings
            for (getter in getters) {
                val value = getter.invoke(s) as String
                assertTrue("${lang.code}.${getter.name} must not be blank", value.isNotBlank())
                if (lang != AppLanguage.ZH) {
                    assertFalse(
                        "${lang.code}.${getter.name} must not contain CJK: $value",
                        cjkRegex.containsMatchIn(value)
                    )
                }
            }
        }
    }

    @Test
    fun allFormatterFunctionsAcrossThreeLanguagesProduceValidOutput() {
        val cjkRegex = Regex("[\u4E00-\u9FFF]")
        for (lang in AppLanguage.entries) {
            val s = lang.strings
            val outputs = listOf(
                s.pinSubtitleLockedOut(30),
                s.pinSubtitleEnterNewDigits(6),
                s.searchResultsHeaderLimited(5),
                s.totpDigitsPeriod(6, 30),
                s.pwdGenLengthUnit(16),
                s.cdLengthSlider(16),
                s.guideItemRef(2),
                s.smartConvertFoundSuffix(4),
                s.smartConvertMergedDuplicates(2),
                s.openExportAccountCount(12),
                s.thirdPartyDetectedSource("Bitwarden"),
                s.thirdPartyCountUnit(3),
                s.thirdPartyEnrichedSummary(2),
                s.thirdPartyPasskeySummary(2),
                s.thirdPartyPasskeySummary(1),
                s.thirdPartyDuplicateSummary(1),
                s.thirdPartySkippedSummary(1),
                s.totpExportCount(7),
                s.totpImportGoogleBatchProgress(1, 3),
                s.totpManageClearAllDesc(10, 4),
                s.totpManageConfirmClear(5),
                s.totpManageConfirmClear(0),
                s.passkeyManageConfirmDeleteCountdown(3),
                s.passkeyManageConfirmDeleteCountdown(0),
                s.passkeyManageClearAllDesc(6, 2),
                s.passkeyManageClearAllDesc(4, 0),
                s.afSaveUiDescription("github.com"),
                s.afSaveTargetHttp("http://example.com"),
                s.afSaveTargetBound("github.com"),
                s.toastLockedOut(20),
                s.toastTooManyFailuresLocked(60),
                s.toastPinWrongAttemptsLeft(2, 1),
                s.toastMovedToCategory("Work"),
                s.toastExportFailed("IO"),
                s.toastTotpExportFailed("IO"),
                s.toastGoogleBatchNext(1, 2),
                s.toastGoogleBatchAddedNext(1, 2, 5),
                s.toastGoogleQrParseFailed("err"),
                s.toastTotpImportSummary(3, 1, 0, 4, "2FAS"),
                s.toastTotpImportSummary(0, 4, 0, 4, "2FAS"),
                s.toastTotpImportSummary(0, 0, 2, 0, "2FAS"),
                s.toastTotpImportFailed("err"),
                s.toastRestoreV1Success(10),
                s.toastRestoreV2Success(10, 3),
                s.toastDecryptFailed("err"),
                s.toastFileTooLarge("10MB"),
                s.toastThirdPartyEmptyOrSkipped(2, 0),
                s.toastThirdPartyEmptyOrSkipped(0, 3),
                s.toastThirdPartyEmptyOrSkipped(0, 0),
                s.toastThirdPartyParseFailed("err"),
                s.toastThirdPartyImportSuccess(5, 2, 1),
                s.toastThirdPartySaveFailed("err"),
                s.toastSmartImportSuccess(4),
                s.toastOpenExportDocsSuccess(8),
                s.toastOpenExportCustomSuccess(8)
            )
            for (out in outputs) {
                assertTrue("${lang.code} formatter output must not be blank", out.isNotBlank())
                if (lang != AppLanguage.ZH) {
                    assertFalse("${lang.code} formatter output must not contain CJK: $out", cjkRegex.containsMatchIn(out))
                }
            }
        }
    }

    @Test
    fun autofillResolutionPolicyRespectsActiveLanguageRegistry() {
        try {
            AppStringsRegistry.update(null, "en")
            val enPrompt = AutofillResolutionPolicy.resolveAuthPrompt(hasConfiguredMatch = true, onlyBoundEnabled = false)
            assertTrue(enPrompt is AutofillAuthPromptStrategy.ShowAuth)
            assertEquals(EnStrings.afInlineUnlockTitle, (enPrompt as AutofillAuthPromptStrategy.ShowAuth).inlineTitle)

            AppStringsRegistry.update(null, "de")
            val dePrompt = AutofillResolutionPolicy.resolveAuthPrompt(hasConfiguredMatch = false, onlyBoundEnabled = false)
            assertTrue(dePrompt is AutofillAuthPromptStrategy.ShowAuth)
            assertEquals(DeStrings.afDropdownLinkFillTitle, (dePrompt as AutofillAuthPromptStrategy.ShowAuth).dropdownTitle)
        } finally {
            AppStringsRegistry.update(null, "zh")
        }
    }

    @Test
    fun autoLockSubtitlesRespectSingleLineLengthBudgetInEnAndDe() {
        val maxRefLen = EnStrings.settingsPinStandardSub.length // "Changing resets PIN" = 19
        assertTrue(EnStrings.settingsForegroundAutoLockSub.length <= maxRefLen)
        assertTrue(EnStrings.settingsBackgroundAutoLockSub.length <= maxRefLen)
        assertTrue(DeStrings.settingsForegroundAutoLockSub.length <= maxRefLen)
        assertTrue(DeStrings.settingsBackgroundAutoLockSub.length <= maxRefLen)
        assertTrue(ZhStrings.vaultHoldCardToEditHint.isNotBlank())
        assertTrue(EnStrings.vaultHoldCardToEditHint.isNotBlank())
        assertTrue(DeStrings.vaultHoldCardToEditHint.isNotBlank())
    }
}
