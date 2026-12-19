package com.jc.laclave.ui.i18n

import java.util.Locale

/**
 * 全局强类型多语言文案契约接口：
 * - 编译期强制所有语言实现完整覆盖全部键与复数函数
 */
interface AppStrings {
    val language: AppLanguage
    val locale: Locale get() = language.locale

    // ---- 通用操作 ----
    val cancel: String
    val confirm: String
    val save: String
    val saveChanges: String
    val delete: String
    val close: String
    val back: String
    val execute: String

    // ---- 默认预设与未分类 ----
    val defaultPresetCategories: List<String>
    val uncategorized: String
    val vaultLayoutAdjustedToast: String

    // ---- 顶栏导航 ----
    val navSearch: String
    val navVault: String
    val cdExitApp: String
    val cdSettings: String

    // ---- 开屏 / PIN / 生物识别 ----
    val splashTapFingerprintOrPin: String
    val splashTapFaceOrPin: String
    val splashTapPinUnlock: String
    val cdFaceAuth: String
    val cdFingerprintAuth: String
    val cdPinAuth: String
    val bioTitle: String
    val bioUsePin: String
    val bioSubtitleFingerprint: String
    val bioSubtitleFace: String
    val bioSubtitleGeneric: String
    val pinTitleVerifyLaunch: String
    val pinTitleVerifyOpenExport: String
    val pinTitleVerifyOld: String
    val pinTitleSetNew: String
    val pinTitleConfirmNew: String
    val pinSubtitleEnterToUnlock: String
    val pinSubtitleConfirmOpenExport: String
    val pinSubtitleVerifyBeforeChange: String
    val pinSubtitleConfirmAgain: String
    val pinDefaultHint: String
    val pinExitApp: String
    val pinCancelAction: String
    fun pinSubtitleLockedOut(seconds: Int): String
    fun pinSubtitleEnterNewDigits(digits: Int): String

    // ---- 首页搜索 / 快捷 TOTP / 密码卡片 ----
    val searchPlaceholder: String
    val searchNoResult: String
    val searchSwipeUpToCancel: String
    val searchTapCardToReturn: String
    val searchResultsHeader: String
    fun searchResultsHeaderLimited(maxVisible: Int): String
    val quickTotpCollapse: String
    val quickTotpHintTapCopy: String
    val quickTotpHintHoldSort: String
    val quickTotpEmptyTitle: String
    val quickTotpEmptySubtitle: String
    val cardLabelAccount: String
    val cardLabelPassword: String
    val cardLabelExtra: String
    val cdAutofillConfigured: String
    val cdTotpConfigured: String
    val cdCopyAccount: String
    val cdCopyPassword: String
    val cdHidePassword: String
    val cdShowPassword: String
    val cdCopyTotp: String
    val cdCopyExtraLine: String

    // ---- 仓库页 ----
    val vaultEmpty: String
    val vaultBackToCategories: String
    val cdFilterAutofill: String
    val cdFilterTotp: String
    val vaultSortOldest: String
    val vaultSortNewest: String
    val vaultSortTitleAz: String
    val vaultFilterEmpty: String
    val vaultClearFilter: String
    val cdVaultSortMode: String
    val vaultEditCategoryTitle: String
    val vaultCategoryNamePlaceholder: String
    val vaultCategoryNameTooLong: String
    val vaultColorOccupied: String
    val vaultQuickMoveTitle: String
    val vaultFastCatEditHintToast: String

    // ---- 设置页 ----
    val settingsHeaderSuffix: String
    val settingsGroupGlobalPrefs: String
    val settingsFontSize: String
    val settingsFontSmall: String
    val settingsFontStandard: String
    val settingsFontLarge: String
    val settingsLanguage: String
    val settingsPalette: String
    val settingsPaletteClassic: String
    val settingsPaletteSoft: String
    val settingsDarkMode: String
    val settingsHaptics: String

    val settingsGroupQuickEdit: String
    val settingsFastCatEdit: String
    val settingsFastCatEditSub: String
    val settingsReassignColors: String
    val settingsReassignColorsSub: String

    val settingsGroupAutofill: String
    val cdAutofillGuide: String
    val settingsAutofillService: String
    val settingsAutofillServiceSubEnabled: String
    val settingsAutofillServiceSubDisabled: String
    val settingsAutofillInline: String
    val settingsAutofillInlineSub: String
    val settingsAutofillOnlyBound: String
    val settingsAutofillOnlyBoundSub: String
    val settingsAutofillAutoLearn: String
    val settingsAutofillAutoLearnSub: String
    val settingsAutofillSavePrompt: String
    val settingsAutofillSavePromptSub: String
    val settingsAutofillCompatBrowser: String
    val settingsAutofillCompatBrowserLarge: String
    val settingsAutofillCompatBrowserSub: String
    val settingsAutofillNotSupportedToast: String
    val settingsAutofillOpenSettingsFailToast: String
    val settingsAutofillEnableFirstToast: String
    val settingsAutofillDisableFailToast: String

    val settingsGroupTotp: String
    val settingsTotpQuickExpand: String
    val settingsTotpAutoCopy: String
    val settingsTotpAutoCopySub: String
    val settingsTotpManage: String
    val settingsTotpManageSub: String
    val settingsTotpExport: String
    val settingsTotpExportSub: String
    val settingsTotpImport: String
    val settingsTotpImportSub: String

    val settingsGroupSecurity: String
    val settingsBioUnlock: String
    val settingsBioNoHardwareSub: String
    val settingsBioFingerprintSub: String
    val settingsBioFaceSub: String
    val settingsBioNoHardwareToast: String
    val settingsPinStandard: String
    val settingsPinStandardSub: String
    val settingsPin4: String
    val settingsPin6: String
    val settingsChangePin: String
    val settingsChangePinSub: String
    val settingsShuffleKeypad: String
    val settingsShuffleKeypadSub: String
    val settingsAllowScreenshot: String
    val settingsAllowScreenshotSub: String
    val settingsAllowPasswordCopy: String
    val settingsAllowPasswordCopySub: String

    val settingsGroupData: String
    val settingsCryptoExport: String
    val settingsCryptoExportSub: String
    val settingsCryptoImport: String
    val settingsCryptoImportSub: String
    val settingsOpenFormatExport: String
    val settingsOpenFormatExportSub: String
    val settingsThirdPartyImport: String
    val settingsThirdPartyImportSub: String
    val settingsSmartConvert: String
    val settingsSmartConvertSub: String

    val settingsFooterAbout: String
    val settingsFooterUpdate: String
    val settingsFooterJumpReleaseToast: String

    // ---- 顶层全局确认弹窗 ----
    val confirmDeleteNoteTitle: String
    val confirmDeleteNoteMessage: String
    val confirmDeleteNoteAction: String
    val confirmReassignColorsTitle: String
    val confirmReassignColorsMessage: String
    val confirmReassignColorsAction: String
    val confirmDisableBioTitle: String
    val confirmDisableBioMessage: String
    val confirmDisableBioAction: String
    val migratingDataLabel: String

    // ---- 编辑器与顶部三抽屉 ----
    val editorNewAccount: String
    val editorEditAccount: String
    val editorAutofillConfigured: String
    val editorConfigureAutofill: String
    val editorFieldTitle: String
    val editorFieldTitlePlaceholder: String
    val editorFieldCategory: String
    val editorCustomCategoryPlaceholder: String
    val editorCustomCategoryOption: String
    val editorPaletteFullToast: String
    val editorColorLabelUnlocked: String
    val editorColorLabelBound: String
    val editorColorBoundToast: String
    val editorFieldAccount: String
    val editorFieldAccountPlaceholder: String
    val editorFieldPassword: String
    val editorLowSecurityHint: String
    val editorFieldPasswordPlaceholder: String
    val editorTotpAdd: String
    val editorFieldExtra: String
    val editorFieldExtraMaxLinesToast: String
    val editorFieldExtraPlaceholder: String
    val editorConfirmSave: String
    val editorMissingFieldsToast: String
    val cdCancelCustomCategory: String
    val cdCustomPasswordGen: String

    val autofillDrawerTitle: String
    val autofillTabApps: String
    val autofillTabDomains: String
    val autofillSearchAppsPlaceholder: String
    val autofillLoadingApps: String
    val autofillNoMatchingApps: String
    val autofillRecommended: String
    val autofillManualPackageLabel: String
    val autofillManualPackagePlaceholder: String
    val autofillInvalidPackageToast: String
    val autofillAdd: String
    val autofillDomainPlaceholder: String
    val autofillInvalidDomainToast: String
    val autofillDomainPasteHint: String
    val drawerSaveConfig: String
    val cdClear: String
    val cdRemove: String
    val cdSelected: String

    val totpDrawerTitle: String
    val totpBackToConfig: String
    val totpAddFromExisting: String
    val totpModeManual: String
    val totpModeCamera: String
    val totpModeAdded: String
    val totpCameraDeniedToast: String
    val totpManualInputPlaceholder: String
    val totpValidOtpAuth: String
    val totpValidBase32: String
    val totpTapGrantCamera: String
    val totpDefaultIssuer: String
    val totpUnnamedIssuer: String
    fun totpDigitsPeriod(digits: Int, period: Int): String
    val totpSelectExistingHeader: String
    val totpRecommendedBadge: String
    val totpBoundBadge: String
    val totpQrMigrationHintError: String
    val totpQrInvalidError: String
    val totpCameraStartError: String
    val totpCameraBindError: String
    val cdSwitchManual: String
    val cdSwitchCamera: String
    val cdDeleteTotp: String
    val cdVerifyGenerate: String

    val pwdGenTitle: String
    val pwdGenSaved: String
    val pwdGenSaveSettings: String
    val pwdGenLength: String
    fun pwdGenLengthUnit(length: Int): String
    val pwdGenIncludeChars: String
    val pwdGenUpper: String
    val pwdGenLower: String
    val pwdGenDigits: String
    val pwdGenSymbols: String
    val pwdGenUsePassword: String
    val pwdGenMinOneCharsetToast: String
    val cdRegeneratePassword: String
    val cdDecreaseLength: String
    val cdIncreaseLength: String
    fun cdLengthSlider(length: Int): String

    // ---- 设置页弹窗与指南 ----
    val aboutBackToIntro: String
    val aboutChangelog: String
    val aboutCurrentTag: String
    val aboutV130Items: List<String>

    val guideIntro: String
    fun guideItemRef(index: Int): String
    val guideFaqPairs: List<Pair<String, List<Pair<String, Int?>>>>

    val smartConvertTitle: String
    val smartConvertSubtitle: String
    val smartConvertPlaceholder: String
    val smartConvertParseBtn: String
    val smartConvertEmptyToast: String
    val smartConvertDoneTitle: String
    fun smartConvertFoundPrefix(): String
    fun smartConvertFoundSuffix(count: Int): String
    fun smartConvertMergedDuplicates(count: Int): String
    val smartConvertTargetHint: String
    val smartConvertBackEdit: String
    val smartConvertConfirmImport: String

    val backupDiscoveredTitle: String
    val backupUseDiscovered: String
    val backupManualPick: String
    val backupExportTitle: String
    val backupImportTitle: String
    val backupExportSubtitle: String
    val backupImportSubtitle: String
    val backupExportKeyPlaceholder: String
    val backupImportKeyPlaceholder: String
    val backupConfirmKeyPlaceholder: String
    val backupKeyMismatch: String
    val backupCarryLabel: String
    val backupCarryAutofill: String
    val backupCarryAllTotp: String
    val backupCarryBoundTotp: String
    val backupDerivingStatus: String
    val backupProcessing: String
    val backupPackAction: String
    val backupDecryptAction: String
    val backupKeyEmptyToast: String
    val backupExportKeyMismatchToast: String

    val openExportTitle: String
    fun openExportAccountCount(count: Int): String
    val openExportJsonTab: String
    val openExportCsvTab: String
    val openExportJsonDesc: String
    val openExportCsvDesc: String
    val openExportWarnTitle: String
    val openExportWarnBody: String
    val plaintextRiskAck: String
    val openExportProcessing: String
    val openExportConfirmAction: String

    val thirdPartyImportTitle: String
    val importAutoDetectLabel: String
    fun thirdPartyDetectedSource(sourceName: String): String
    val thirdPartySelectSourceHint: String
    val thirdPartyParsingStatus: String
    val thirdPartyMetricNew: String
    val thirdPartyMetricTotp: String
    val thirdPartyMetricAutofill: String
    fun thirdPartyCountUnit(count: Int): String
    fun thirdPartyEnrichedSummary(count: Int): String
    fun thirdPartyDuplicateSummary(count: Int): String
    fun thirdPartySkippedSummary(count: Int): String
    val thirdPartyPlaintextReminder: String
    val thirdPartyImporting: String
    val thirdPartyConfirmMerge: String

    val totpExportTitle: String
    fun totpExportCount(count: Int): String
    val totpExportEncryptedTab: String
    val totpExportPlainTab: String
    val totpExportKeyPlaceholder: String
    val totpExportConfirmPlaceholder: String
    val totpExportPlainWarnTitle: String
    val totpExportPlainWarnBody: String
    val totpExportGeneratingStatus: String
    val totpExportPlainAction: String
    val totpExportKeyEmptyToast: String
    val totpImportTitle: String
    val totpImportGoogleSubtitle: String
    val totpImportSelectSubtitle: String
    fun totpImportGoogleBatchProgress(scanned: Int, total: Int): String
    val totpImportTapCamera: String
    val totpImportPickQrHint: String
    val totpImportParsingQr: String
    val totpImportPickQrFile: String
    val totpImportPasteAction: String
    val totpImportPasteTitle: String
    val totpImportPasteSubtitle: String
    val totpImportPastePlaceholder: String
    val totpImportParsing: String
    val totpImportParseBtn: String
    val totpImportPasteEmptyToast: String
    val totpImportDecryptTitle: String
    val totpImportDecryptDefaultHint: String
    val totpImportDecryptPlaceholder: String
    val totpImportDecryptingStatus: String
    val totpImportDecryptBtn: String
    val totpImportDecryptEmptyToast: String

    val totpManageTitle: String
    val totpManageClearAll: String
    val totpManageEmpty: String
    val cdDeleteItem: String
    val totpManageDeleteOneTitle: String
    val totpManageDeleteBoundDesc: String
    val totpManageDeleteUnboundDesc: String
    val totpManageConfirmDelete: String
    val totpManageClearAllTitle: String
    fun totpManageClearAllDesc(total: Int, bound: Int): String
    fun totpManageConfirmClear(countdown: Int): String

    // ---- 自动填充服务与浮窗 ----
    val afInlineTotpTitle: String
    val afDropdownTotpTitle: String
    val afDropdownTotpSubtitle: String
    val afInlineUnlockTitle: String
    val afDropdownUnlockTitle: String
    val afDropdownUnlockSubtitle: String
    val afInlineLinkFillTitle: String
    val afDropdownLinkFillTitle: String
    val afDropdownLinkFillSubtitle: String
    fun afSaveUiDescription(source: String): String
    val afCredentialFallbackSub: String
    val afTotpFallbackSub: String
    val afCancelSave: String
    val afCancelFill: String
    val afBioSubSave: String
    val afBioSubTotp: String
    val afBioSubFill: String
    val afMaskedSkippedToast: String
    val afAlreadyExistsToast: String
    val afInvalidTotpToast: String
    val afEnterTitleToast: String
    val afEnterPasswordToast: String
    val afMaskedCharErrorToast: String
    val afSaveExpiredToast: String
    val afSaveFailedToast: String
    val afAutoCopiedTotpToast: String
    val afPickerTitleTotp: String
    val afPickerTitleFill: String
    val afPickerHttpWarning: String
    val afPickerSearchPlaceholder: String
    val afPickerAllAccounts: String
    val afPickerBoundMatches: String
    val afPickerNoSearchMatch: String
    val afPickerHttpDowngradeBadge: String
    val afPickerEmptyTotp: String
    val afPickerEmptyAccounts: String
    val afPickerAutoLearnLabel: String
    val afSaveTitleUpdate: String
    val afSaveTitleNew: String
    fun afSaveTargetHttp(target: String): String
    fun afSaveTargetBound(target: String): String
    val afSaveTitlePlaceholder: String
    val afSaveMaskedPwdPlaceholder: String
    val afSaveNotNow: String
    val afSaveConfirmUpdate: String
    val cdBackspace: String
    val cdClearSearch: String

    // ---- ViewModel / MainActivity 全局提示与报错 ----
    val toastSwipeAgainToExit: String
    val toastVaultLoadFailed: String
    fun toastLockedOut(seconds: Int): String
    fun toastTooManyFailuresLocked(seconds: Int): String
    val toastPinWrong: String
    val toastOldPinWrong: String
    fun toastPinWrongAttemptsLeft(left: Int, lockMinutes: Int): String
    val toastPinStandardUpdated: String
    val toastPinUpdated: String
    val toastPinMismatchRetry: String
    val toastKeyMissingRestore: String
    val toastDecryptVaultFailed: String
    val toastSaved: String
    val toastAccountDeleted: String
    fun toastMovedToCategory(category: String): String
    val toastCategoryNameEmpty: String
    val toastCategoryUpdated: String
    val toastColorsReassigned: String
    val toastReadFileFailed: String
    val toastBackupExportedDocs: String
    val toastBackupExportedCustom: String
    fun toastExportFailed(reason: String): String
    val toastNoExportableTotp: String
    val toastTotpExportedDocsEncrypted: String
    val toastTotpExportedDocsPlain: String
    val toastTotpExportedCustomEncrypted: String
    val toastTotpExportedCustomPlain: String
    fun toastTotpExportFailed(reason: String): String
    val toastQrNotDetectedInImage: String
    fun toastGoogleBatchNext(current: Int, total: Int): String
    fun toastGoogleBatchAddedNext(done: Int, total: Int, added: Int): String
    val toastGoogleQrNotFoundInImage: String
    val toastGoogleQrNotDetected: String
    fun toastGoogleQrParseFailed(reason: String): String
    fun toastTotpImportSummary(added: Int, duplicates: Int, skipped: Int, totalParsed: Int, sourceName: String): String
    val toastDecryptDataExpired: String
    fun toastTotpImportFailed(reason: String): String
    fun toastRestoreV1Success(notesCount: Int): String
    fun toastRestoreV2Success(notesCount: Int, totpCount: Int): String
    fun toastDecryptFailed(reason: String): String
    val toastImportUnencryptedRejected: String
    val toastNoFileManager: String
    val bioSubOpenExport: String
    fun toastFileTooLarge(limitLabel: String): String
    fun toastThirdPartyEmptyOrSkipped(duplicateCount: Int, skippedNonLoginCount: Int): String
    fun toastThirdPartyParseFailed(reason: String): String
    fun toastThirdPartyImportSuccess(newCount: Int, enrichedCount: Int, totpCount: Int): String
    fun toastThirdPartySaveFailed(reason: String): String
    val toastSmartFormatInvalid: String
    fun toastSmartImportSuccess(count: Int): String
    val toastTotpDeleted: String
    val toastTotpClearedAll: String
    val toastNoExportableAccounts: String
    fun toastOpenExportDocsSuccess(count: Int): String
    fun toastOpenExportCustomSuccess(count: Int): String
    val toastExportNotReady: String
    val toastOpenExportAuthExpired: String
    val toastBioDisabled: String
    val toastAccountCopied: String
    val toastPasswordCopied: String
    val toastPasswordCopiedShort: String
    val toastExtraCopied: String
    val toastTotpCopied: String

    // ---- M10.9.6 补齐：手动校验、来源名、默认占位与底层透传报错 ----
    val totpManualEmpty: String
    val totpManualInvalidUri: String
    val totpManualUseSettingsMigration: String
    val totpManualKeyTooShort: String
    val totpManualInvalidBase32: String

    val importSourceApple: String
    val importSourceGenericCsv: String
    val totpSourceGenericOtpAuth: String
    val untitledAccount: String
    val altAccountLabel: String
    val altAccount2Label: String

    val errBackupEmpty: String
    val errBackupKeyEmpty: String
    val errBackupUnencrypted: String
    val errBackupChecksumMismatch: String
    val errBackupTotpPoolMismatch: String
    val errBackupDecryptFailed: String
    val errLegacyInvalidEncoding: String
    val errLegacyMissingHeader: String
    val errLegacyEmptyResult: String
    val errLegacyDecryptFailed: String

    val errImportEmpty: String
    val errImportTooLarge: String
    val errImportEncodingUnsupported: String
    val errImportZipTooManyEntries: String
    val errImportZipEncrypted: String
    val errImportZipInvalidExportData: String
    val errImportZipInvalidDataJson: String
    val errImportZipNoData: String
    val errImportZipTooLarge: String
    val errImportOwnBackupUseRestore: String
    val errImportEncryptedJsonUnsupported: String
    val errImportJsonUnrecognized: String
    val errImportXmlUnsafe: String
    val errImportXmlCorrupt: String
    val errImportCsvIncomplete: String
    val errImportCsvUnknownHeader: String

    val errTotpNoExportable: String
    val errTotpExportKeyEmpty: String
    val errTotpFileTooLarge: String
    val errTotpFormatUnrecognized: String
    val errTotpZipEncryptedHint: String
    val errTotpZipNoValidData: String
    val errTotpZipNoTotp: String
    val errTotpZipTooLarge: String
    val errTotpContentUnrecognized: String
    val errTotpUnsupportedProtonEncrypted: String
    val errTotpUnsupportedEnteEncrypted: String
    val errTotpUnsupportedBwEncrypted: String
    val errTotpUnsupportedAegisEncrypted: String
    val errTotpJsonUnrecognized: String
    val errTotpBackupCorrupt: String
    val errTotpBackupChecksumMismatch: String
    val errTotpDecryptHintLaClave: String
    val errTotpDecryptHint2Fas: String
    val errTotpDecryptHintAndOtp: String
    val errTotpDecryptFailed: String
    val errTotp2FasDecryptFailed: String
    val errTotpAndOtpDecryptFailed: String
}
