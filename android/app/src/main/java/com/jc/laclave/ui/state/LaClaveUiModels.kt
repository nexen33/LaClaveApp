package com.jc.laclave.ui.state

import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.totp.ImportedTotpDto
import com.jc.laclave.core.totp.TotpImportSource
import com.jc.laclave.data.prefs.AppSettings

enum class MainTab { HOME, VAULT, SETTINGS }

enum class PinModalMode {
    VERIFY_LAUNCH,
    VERIFY_OPEN_EXPORT,
    CHANGE_OLD,
    CHANGE_NEW,
    CHANGE_CONFIRM,
    FORCE_CHANGE_OLD,
    FORCE_CHANGE_NEW,
    FORCE_CHANGE_CONFIRM
}

enum class CryptoDialogMode {
    EXPORT,
    IMPORT,
    SMART_IMPORT,
    SMART_CONVERT,
    SMART_CONVERT_CONFIRM
}

data class PinDialogState(
    val isOpen: Boolean = false,
    val mode: PinModalMode = PinModalMode.VERIFY_LAUNCH,
    val targetLength: Int? = null,
    val tempPin: String = "",
    val isVerifying: Boolean = false,
    val isVerifiedSuccess: Boolean = false,
    val errorNonce: Int = 0
)

data class CryptoDialogState(
    val isOpen: Boolean = false,
    val mode: CryptoDialogMode = CryptoDialogMode.EXPORT,
    val importRawPayload: String = "",
    val discoveredFileName: String = "",
    val discoveredFileUri: String = "",
    val parsedSmartNotes: List<PassNoteDto> = emptyList(),
    val smartMergedDuplicateCount: Int = 0,
    val isProcessing: Boolean = false
)

enum class TotpExchangeDialogMode {
    EXPORT,
    IMPORT_PICKER,
    IMPORT_GOOGLE_QR,
    IMPORT_PASTE,
    IMPORT_PASSWORD
}

data class TotpExchangeDialogState(
    val isOpen: Boolean = false,
    val mode: TotpExchangeDialogMode = TotpExchangeDialogMode.EXPORT,
    val selectedSource: TotpImportSource = TotpImportSource.AUTO,
    val exportableCount: Int = 0,
    val passwordHint: String = "",
    val isProcessing: Boolean = false,
    val googleBatchId: Int? = null,
    val googleBatchSize: Int = 0,
    val googleScannedBatchIndices: Set<Int> = emptySet(),
    val googleAccumulatedAdded: Int = 0,
    val googleAccumulatedDuplicates: Int = 0,
    val googleAccumulatedSkipped: Int = 0
)

enum class ThirdPartyImportDialogStep {
    SOURCE_PICKER,
    PREVIEW
}

data class ThirdPartyImportDialogState(
    val isOpen: Boolean = false,
    val step: ThirdPartyImportDialogStep = ThirdPartyImportDialogStep.SOURCE_PICKER,
    val selectedSource: com.jc.laclave.data.parser.ThirdPartyVaultSource = com.jc.laclave.data.parser.ThirdPartyVaultSource.AUTO,
    val isProcessing: Boolean = false,
    val previewResult: com.jc.laclave.data.parser.ThirdPartyVaultImportOutcome.Success? = null
)

enum class AlertSeverity { SUCCESS, ERROR, INFO }

data class AlertBannerState(
    val message: String,
    val isBottom: Boolean,
    val severity: AlertSeverity
)

data class EditorDraft(
    val editingNoteId: Long? = null,
    val title: String = "",
    val selectedCategory: String = "银行",
    val isCustomCategory: Boolean = false,
    val customCategoryName: String = "",
    val selectedColorHex: String = "#007AFF",
    val account: String = "",
    val password: String = "",
    val extra: String = "",
    val totpUri: String? = null,
    val selectedPoolTotpId: Long? = null
)

data class LaClaveUiState(
    val isMigrationReady: Boolean = false,
    val isAuthPassed: Boolean = false,
    val isAutoLocked: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val activeTab: MainTab = MainTab.HOME,
    val notes: List<PassNoteDto> = emptyList(),
    val importedTotps: List<ImportedTotpDto> = emptyList(),
    val passkeys: List<PasskeyCredentialDto> = emptyList(),
    val searchQuery: String = "",
    val debouncedQuery: String = "",
    val expandedHomeCardId: Long? = null,
    val selectedVaultCategory: String? = null,
    val expandedVaultCardIds: Set<Long> = emptySet(),
    val visiblePasswordIds: Set<Long> = emptySet(),
    val isEditorOpen: Boolean = false,
    val editingNoteId: Long? = null,
    val editorUris: List<String> = emptyList(),
    val editorTotpUri: String? = null,
    val editorPoolTotpId: Long? = null,
    val editorDraft: EditorDraft? = null,
    val showAutofillBindingDialog: Boolean = false,
    val autofillBindingAccentHex: String? = null,
    val autofillBindingDraftUris: List<String>? = null,
    val showTotpConfigDrawer: Boolean = false,
    val totpConfigAccentHex: String? = null,
    val hasTotpConfigDraft: Boolean = false,
    val totpConfigDraftUri: String? = null,
    val totpConfigDraftPoolId: Long? = null,
    val showPasswordGenDrawer: Boolean = false,
    val passwordGenAccentHex: String? = null,
    val showPasskeyDetailDrawer: Boolean = false,
    val passkeyDetailAccentHex: String? = null,
    val generatedPasswordNonce: Long = 0L,
    val deleteConfirmNoteId: Long? = null,
    val quickMoveNoteId: Long? = null,
    val editingCategoryName: String? = null,
    val pinDialog: PinDialogState = PinDialogState(),
    val cryptoDialog: CryptoDialogState = CryptoDialogState(),
    val totpExchangeDialog: TotpExchangeDialogState = TotpExchangeDialogState(),
    val thirdPartyImportDialog: ThirdPartyImportDialogState = ThirdPartyImportDialogState(),
    val showOpenFormatExportDialog: Boolean = false,
    val isOpenFormatExportProcessing: Boolean = false,
    val showAboutDialog: Boolean = false,
    val showAutofillGuideDialog: Boolean = false,
    val showTotpManagementDialog: Boolean = false,
    val showPasskeyManagementDialog: Boolean = false,
    val showColorReassignConfirm: Boolean = false,
    val showBioDisableConfirm: Boolean = false,
    val isLockedOut: Boolean = false,
    val lockoutRemainingSeconds: Int = 0,
    val isDefaultPin: Boolean = false,
    val showDefaultPinHint: Boolean = false,
    val hapticConfirmNonce: Int = 0,
    val hapticRejectNonce: Int = 0,
    val hapticTickNonce: Int = 0,
    val alertBanner: AlertBannerState? = null
)

