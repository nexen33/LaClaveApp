package com.jc.laclave.ui.state

import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.prefs.AppSettings

enum class MainTab { HOME, VAULT, SETTINGS }

enum class PinModalMode {
    VERIFY_LAUNCH,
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
    val extra: String = ""
)

data class LaClaveUiState(
    val isMigrationReady: Boolean = false,
    val isAuthPassed: Boolean = false,
    val isAutoLocked: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val activeTab: MainTab = MainTab.HOME,
    val notes: List<PassNoteDto> = emptyList(),
    val searchQuery: String = "",
    val debouncedQuery: String = "",
    val expandedHomeCardId: Long? = null,
    val selectedVaultCategory: String? = null,
    val expandedVaultCardIds: Set<Long> = emptySet(),
    val visiblePasswordIds: Set<Long> = emptySet(),
    val isEditorOpen: Boolean = false,
    val editingNoteId: Long? = null,
    val editorUris: List<String> = emptyList(),
    val editorDraft: EditorDraft? = null,
    val showAutofillBindingDialog: Boolean = false,
    val autofillBindingAccentHex: String? = null,
    val autofillBindingDraftUris: List<String>? = null,
    val deleteConfirmNoteId: Long? = null,
    val quickMoveNoteId: Long? = null,
    val editingCategoryName: String? = null,
    val pinDialog: PinDialogState = PinDialogState(),
    val cryptoDialog: CryptoDialogState = CryptoDialogState(),
    val showAboutDialog: Boolean = false,
    val showAutofillGuideDialog: Boolean = false,
    val showColorReassignConfirm: Boolean = false,
    val showBioDisableConfirm: Boolean = false,
    val isLockedOut: Boolean = false,
    val lockoutRemainingSeconds: Int = 0,
    val isDefaultPin: Boolean = false,
    val showDefaultPinHint: Boolean = false,
    val alertBanner: AlertBannerState? = null
)

