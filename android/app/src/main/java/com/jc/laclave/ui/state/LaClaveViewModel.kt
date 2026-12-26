package com.jc.laclave.ui.state

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jc.laclave.LaClaveApp
import com.jc.laclave.core.autofill.InstalledAppCatalog
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.KeystoreEnvelopeManager
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.PinAuthEngine
import com.jc.laclave.core.migration.LegacyV1ToRoomMigrator
import com.jc.laclave.core.security.AutoLockCoordinator
import com.jc.laclave.core.security.LockoutStateMachine
import com.jc.laclave.core.security.SecureClipboardManager
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpConfig
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.core.totp.TotpImportOutcome
import com.jc.laclave.core.totp.TotpImportSource
import com.jc.laclave.data.backup.BackupCryptoService
import com.jc.laclave.data.backup.OpenFormatVaultExportService
import com.jc.laclave.data.backup.OpenVaultExportFormat
import com.jc.laclave.data.backup.PublicBackupStorage
import com.jc.laclave.data.parser.SmartParagraphParser
import com.jc.laclave.data.prefs.AppPreferencesRepo
import com.jc.laclave.data.prefs.AppSettings
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.i18n.AppStringsRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

@OptIn(FlowPreview::class)
class LaClaveViewModel(application: Application) : AndroidViewModel(application) {

    private val app = LaClaveApp.from(application)
    private val db = app.database
    private val prefsRepo = app.prefsRepo
    private val vaultRepo = app.vaultRepo
    private val pinVerifyMutex = app.pinVerifyMutex
    private val exportPayloadMutex = Mutex()
    private val passkeyMutationMutex = Mutex()
    private var activeBackupCryptoJob: Job? = null
    private val totpExchangeMutex = Mutex()
    private val thirdPartyImportMutex = Mutex()
    private var activeThirdPartyImportJob: Job? = null
    private val openExportMutex = Mutex()
    private var activeOpenExportJob: Job? = null

    private data class OpenExportAuthGrant(
        val format: OpenVaultExportFormat,
        val expiresAtElapsedMs: Long
    )

    private var pendingOpenExportFormat: OpenVaultExportFormat? = null
    private var openExportAuthGrant: OpenExportAuthGrant? = null
    var onRequestCreateOpenExportFile: ((OpenVaultExportFormat, String) -> Unit)? = null

    private var alertJob: Job? = null
    private var lockoutTickJob: Job? = null
    private var pendingExportContent: String? = null
    private var pendingTotpExportContent: String? = null
    private var pendingTotpImportBytes: ByteArray? = null
    private var pendingThirdPartyNewNotes: List<PassNoteDto> = emptyList()
    private var pendingThirdPartyEnrichedNotes: List<PassNoteDto> = emptyList()
    private var pendingThirdPartyPasskeys: List<com.jc.laclave.data.parser.StagedThirdPartyPasskey> = emptyList()
    private var thirdPartyImportSessionId: Long = 0L
    private val lockEpoch = AtomicLong(0L)
    private var hasCompletedFirstSetupCached = false
    private var hasActiveEntriesCached = false

    private fun clearPendingThirdPartyImportStaging() {
        pendingThirdPartyNewNotes = emptyList()
        pendingThirdPartyEnrichedNotes = emptyList()
        pendingThirdPartyPasskeys = emptyList()
        thirdPartyImportSessionId++
    }

    var onRequestAppExit: (() -> Unit)? = null

    private var isSavingNote = false

    val autoLock = AutoLockCoordinator(
        scope = viewModelScope,
        clock = { android.os.SystemClock.elapsedRealtime() },
        onLock = { auto -> lockApp(auto) },
        onAutoExit = { onRequestAppExit?.invoke() }
    )

    override fun onCleared() {
        autoLock.onLockedCleanup()
        activeBackupCryptoJob?.cancel()
        activeBackupCryptoJob = null
        vaultRepo.lockAndWipeMemorySync()
        wipePendingTotpBuffers()
        clearPendingThirdPartyImportStaging()
        pendingExportContent = null
        onRequestAppExit = null
        onRequestCreateOpenExportFile = null
        super.onCleared()
    }

    private val _uiState = MutableStateFlow(LaClaveUiState())
    val uiState: StateFlow<LaClaveUiState> = _uiState.asStateFlow()

    init {
        initializeStorageAndFlows()
    }

    private fun initializeStorageAndFlows() {
        viewModelScope.launch {
            runCatching {
                LegacyV1ToRoomMigrator.migrateIfNeeded(getApplication(), db, prefsRepo)
            }.onFailure {
                showAlert(AppStringsRegistry.current.toastVaultLoadFailed, isBottom = true, severity = AlertSeverity.ERROR)
            }
            refreshLockoutStatus()
            val hasEntries = withContext(Dispatchers.IO) {
                db.vaultDao().hasActiveEntries() || db.passkeyCredentialDao().hasAny()
            }
            var firstSetupDone = prefsRepo.hasCompletedFirstSetup()
            if (hasEntries && !firstSetupDone) {
                prefsRepo.markFirstSetupCompleted()
                firstSetupDone = true
            }
            hasActiveEntriesCached = hasEntries
            hasCompletedFirstSetupCached = firstSetupDone
            val isDefaultFlag = prefsRepo.getIsDefaultPinFlag()
            val initialIsDefault = isDefaultFlag ?: false
            _uiState.update {
                it.copy(
                    isMigrationReady = true,
                    isDefaultPin = initialIsDefault,
                    showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                        isDefaultPin = initialIsDefault,
                        hasCompletedFirstSetup = firstSetupDone,
                        hasActiveEntries = hasEntries
                    )
                )
            }
            if (isDefaultFlag == null || isDefaultFlag == true) {
                viewModelScope.launch {
                    val snapshotPinAuth = prefsRepo.getPinAuth()
                    val is1234 = if (snapshotPinAuth == null) {
                        true
                    } else {
                        withContext(Dispatchers.Default) {
                            val chars = "1234".toCharArray()
                            try {
                                PinAuthEngine.verifyPinAuth(chars, snapshotPinAuth)
                            } finally {
                                AesGcmCipher.wipe(chars)
                            }
                        }
                    }
                    pinVerifyMutex.withLock {
                        // 仅当持久化哈希与快照一致时才落盘自愈，防止与用户并发改密产生写后写覆盖
                        val latestPinAuth = prefsRepo.getPinAuth()
                        if (latestPinAuth == snapshotPinAuth && (isDefaultFlag == null || is1234 != isDefaultFlag)) {
                            prefsRepo.saveIsDefaultPinFlag(is1234)
                            _uiState.update {
                                it.copy(
                                    isDefaultPin = is1234,
                                    showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                                        isDefaultPin = is1234,
                                        hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                                        hasActiveEntries = hasActiveEntriesCached
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
                val st = _uiState.value
                autoLock.updateTimeouts(
                    foregroundSeconds = settings.foregroundAutoLockSeconds,
                    backgroundSeconds = settings.backgroundAutoLockSeconds,
                    isAuthenticated = st.isAuthPassed,
                    isNewEntryDrawerOpen = st.isEditorOpen && st.editingNoteId == null
                )
            }
        }

        viewModelScope.launch {
            vaultRepo.notes.collect { notes ->
                val hasEntriesNow = notes.isNotEmpty() || vaultRepo.passkeys.value.isNotEmpty()
                if (hasEntriesNow && !hasCompletedFirstSetupCached) {
                    hasCompletedFirstSetupCached = true
                    prefsRepo.markFirstSetupCompleted()
                }
                _uiState.update { state ->
                    val nextHasEntries = if (state.isAuthPassed) hasEntriesNow else hasActiveEntriesCached
                    hasActiveEntriesCached = nextHasEntries
                    state.copy(
                        notes = if (state.isAuthPassed) notes else emptyList(),
                        showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                            isDefaultPin = state.isDefaultPin,
                            hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                            hasActiveEntries = nextHasEntries
                        )
                    )
                }
            }
        }

        viewModelScope.launch {
            vaultRepo.importedTotps.collect { pooled ->
                _uiState.update { state ->
                    state.copy(importedTotps = if (state.isAuthPassed) pooled else emptyList())
                }
            }
        }

        viewModelScope.launch {
            vaultRepo.passkeys.collect { list ->
                val hasEntriesNow = list.isNotEmpty() || vaultRepo.notes.value.isNotEmpty()
                if (hasEntriesNow && !hasCompletedFirstSetupCached) {
                    hasCompletedFirstSetupCached = true
                    prefsRepo.markFirstSetupCompleted()
                }
                _uiState.update { state ->
                    val nextHasEntries = if (state.isAuthPassed) hasEntriesNow else hasActiveEntriesCached
                    hasActiveEntriesCached = nextHasEntries
                    state.copy(
                        passkeys = if (state.isAuthPassed) list else emptyList(),
                        showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                            isDefaultPin = state.isDefaultPin,
                            hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                            hasActiveEntries = nextHasEntries
                        )
                    )
                }
            }
        }

        viewModelScope.launch {
            _uiState.map { it.searchQuery }
                .distinctUntilChanged()
                .debounce(500L)
                .collect { debounced ->
                    _uiState.update { it.copy(debouncedQuery = debounced) }
                }
        }
    }

    private fun readBootCount(): Int = runCatching {
        Settings.Global.getInt(getApplication<Application>().contentResolver, Settings.Global.BOOT_COUNT, 0)
    }.getOrDefault(0)

    private suspend fun refreshLockoutStatus() {
        val state = prefsRepo.getLockoutState()
        val status = LockoutStateMachine.checkIsLocked(
            state = state,
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            bootCount = readBootCount()
        )
        _uiState.update {
            it.copy(
                isLockedOut = status.isLocked,
                lockoutRemainingSeconds = status.remainingSeconds,
                pinDialog = if (status.isLocked && !it.isAuthPassed) {
                    PinDialogState(isOpen = true, mode = PinModalMode.VERIFY_LAUNCH)
                } else it.pinDialog
            )
        }
        if (status.isLocked) startLockoutTicker()
    }

    private fun startLockoutTicker() {
        if (lockoutTickJob?.isActive == true) return
        lockoutTickJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val status = LockoutStateMachine.checkIsLocked(
                    state = prefsRepo.getLockoutState(),
                    elapsedRealtimeMs = SystemClock.elapsedRealtime(),
                    bootCount = readBootCount()
                )
                _uiState.update {
                    it.copy(isLockedOut = status.isLocked, lockoutRemainingSeconds = status.remainingSeconds)
                }
                if (!status.isLocked) break
            }
        }
    }

    fun onBiometricAuthenticated() {
        viewModelScope.launch {
            val status = LockoutStateMachine.checkIsLocked(
                state = prefsRepo.getLockoutState(),
                elapsedRealtimeMs = SystemClock.elapsedRealtime(),
                bootCount = readBootCount()
            )
            if (status.isLocked) {
                showAlert(AppStringsRegistry.current.toastLockedOut(status.remainingSeconds), isBottom = true, severity = AlertSeverity.ERROR)
                openPinDialog(PinModalMode.VERIFY_LAUNCH)
                return@launch
            }
            unlockVaultAndEnter()
        }
    }

    private suspend fun unlockVaultAndEnter(prefetchedWrap: com.jc.laclave.core.crypto.KeyWrapInfoDto? = null) {
        val epoch = lockEpoch.get()
        val wrap = prefetchedWrap ?: prefsRepo.getKeyWrap()
        if (wrap == null) {
            showAlert(AppStringsRegistry.current.toastKeyMissingRestore, isBottom = true, severity = AlertSeverity.ERROR)
            return
        }
        var dek: ByteArray? = null
        try {
            dek = withContext(Dispatchers.IO) {
                KeystoreEnvelopeManager.unwrapDek(wrap.wrappedDek, wrap.wrapIv)
            }
            if (lockEpoch.get() != epoch) return
            val decryptedNotes = vaultRepo.unlockWithDek(dek)
            if (lockEpoch.get() != epoch) {
                vaultRepo.lockAndWipeMemory()
                return
            }
            val currentTotps = vaultRepo.importedTotps.value
            val currentPasskeys = vaultRepo.passkeys.value
            val hasAnyNow = decryptedNotes.isNotEmpty() || currentPasskeys.isNotEmpty()
            if (hasAnyNow) {
                hasActiveEntriesCached = true
            }
            val newDrawer = _uiState.value.isEditorOpen && _uiState.value.editingNoteId == null
            _uiState.update {
                it.copy(
                    isAuthPassed = true,
                    isAutoLocked = false,
                    notes = decryptedNotes,
                    importedTotps = currentTotps,
                    passkeys = currentPasskeys,
                    pinDialog = PinDialogState(),
                    showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                        isDefaultPin = it.isDefaultPin,
                        hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                        hasActiveEntries = hasAnyNow || hasActiveEntriesCached
                    )
                )
            }
            autoLock.onUnlocked(newDrawer)
            InstalledAppCatalog.preloadAfterUnlock(viewModelScope, getApplication())
            viewModelScope.launch { PasswordStrengthAdvisor.ensureLoaded(getApplication()) }
            viewModelScope.launch { PasswordGenerator.ensureWordlistLoaded(getApplication()) }
        } catch (_: Exception) {
            showAlert(AppStringsRegistry.current.toastDecryptVaultFailed, isBottom = true, severity = AlertSeverity.ERROR)
        } finally {
            AesGcmCipher.wipe(dek)
        }
    }

    fun submitPinInput(rawPin: String) {
        viewModelScope.launch {
            pinVerifyMutex.withLock {
                val dlg = _uiState.value.pinDialog
                val snapshot = prefsRepo.getPinVerifySnapshot()
                val elapsedNow = SystemClock.elapsedRealtime()
                val bootCount = readBootCount()
                val status = LockoutStateMachine.checkIsLocked(
                    state = snapshot.lockout,
                    elapsedRealtimeMs = elapsedNow,
                    bootCount = bootCount
                )
                if (status.isLocked) {
                    showAlert(AppStringsRegistry.current.toastTooManyFailuresLocked(status.remainingSeconds), isBottom = true, severity = AlertSeverity.ERROR)
                    return@withLock
                }

                when (dlg.mode) {
                    PinModalMode.VERIFY_LAUNCH, PinModalMode.VERIFY_OPEN_EXPORT, PinModalMode.CHANGE_OLD, PinModalMode.FORCE_CHANGE_OLD -> {
                        _uiState.update { it.copy(pinDialog = it.pinDialog.copy(isVerifying = true)) }
                        val pinChars = rawPin.toCharArray()
                        val record = snapshot.pinAuth
                        val prefetchedWrap = if (dlg.mode == PinModalMode.VERIFY_LAUNCH) snapshot.keyWrap else null
                        val matched = try {
                            withContext(Dispatchers.Default) {
                                if (record != null) PinAuthEngine.verifyPinAuth(pinChars, record)
                                else rawPin == "1234"
                            }
                        } finally {
                            AesGcmCipher.wipe(pinChars)
                        }

                        if (matched) {
                            val actualIs1234 = rawPin == "1234"
                            if (actualIs1234 != _uiState.value.isDefaultPin) {
                                prefsRepo.saveIsDefaultPinFlag(actualIs1234)
                            }
                            _uiState.update {
                                it.copy(
                                    isLockedOut = false,
                                    lockoutRemainingSeconds = 0,
                                    isDefaultPin = actualIs1234,
                                    showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                                        isDefaultPin = actualIs1234,
                                        hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                                        hasActiveEntries = hasActiveEntriesCached
                                    ),
                                    hapticConfirmNonce = it.hapticConfirmNonce + 1,
                                    pinDialog = it.pinDialog.copy(isVerifying = false, isVerifiedSuccess = true)
                                )
                            }
                            prefsRepo.saveLockoutState(LockoutStateMachine.recordSuccess())
                            when (dlg.mode) {
                                PinModalMode.VERIFY_LAUNCH -> unlockVaultAndEnter(prefetchedWrap)
                                PinModalMode.VERIFY_OPEN_EXPORT -> {
                                    _uiState.update { it.copy(pinDialog = PinDialogState()) }
                                    issueOpenExportGrantAndLaunchSaf()
                                }
                                PinModalMode.CHANGE_OLD -> _uiState.update {
                                    it.copy(pinDialog = dlg.copy(mode = PinModalMode.CHANGE_NEW, isVerifying = false, isVerifiedSuccess = false))
                                }
                                PinModalMode.FORCE_CHANGE_OLD -> _uiState.update {
                                    it.copy(pinDialog = dlg.copy(mode = PinModalMode.FORCE_CHANGE_NEW, isVerifying = false, isVerifiedSuccess = false))
                                }
                                else -> Unit
                            }
                        } else {
                            val (nextState, nextStatus) = LockoutStateMachine.recordFailedAttempt(
                                currentState = snapshot.lockout,
                                elapsedRealtimeMs = elapsedNow,
                                bootCount = bootCount
                            )
                            _uiState.update {
                                it.copy(
                                    isLockedOut = nextStatus.isLocked,
                                    lockoutRemainingSeconds = nextStatus.remainingSeconds,
                                    hapticRejectNonce = it.hapticRejectNonce + 1,
                                    pinDialog = it.pinDialog.copy(
                                        isVerifying = false,
                                        errorNonce = it.pinDialog.errorNonce + 1
                                    )
                                )
                            }
                            prefsRepo.saveLockoutState(nextState)
                            if (nextStatus.isLocked) {
                                startLockoutTicker()
                                showAlert(AppStringsRegistry.current.toastTooManyFailuresLocked(nextStatus.remainingSeconds), isBottom = true, severity = AlertSeverity.ERROR)
                            } else {
                                val s = AppStringsRegistry.current
                                val base = if (dlg.mode == PinModalMode.VERIFY_LAUNCH || dlg.mode == PinModalMode.VERIFY_OPEN_EXPORT) {
                                    s.toastPinWrong
                                } else s.toastOldPinWrong
                                val msg = when {
                                    nextState.failedAttempts < 5 && (5 - nextState.failedAttempts) <= 2 ->
                                        s.toastPinWrongAttemptsLeft(5 - nextState.failedAttempts, 1)
                                    nextState.failedAttempts in 5..9 ->
                                        s.toastPinWrongAttemptsLeft(10 - nextState.failedAttempts, 3)
                                    else -> base
                                }
                                showAlert(msg, isBottom = false, severity = AlertSeverity.ERROR)
                            }
                        }
                    }
                    PinModalMode.CHANGE_NEW -> _uiState.update {
                        it.copy(pinDialog = dlg.copy(mode = PinModalMode.CHANGE_CONFIRM, tempPin = rawPin))
                    }
                    PinModalMode.FORCE_CHANGE_NEW -> _uiState.update {
                        it.copy(pinDialog = dlg.copy(mode = PinModalMode.FORCE_CHANGE_CONFIRM, tempPin = rawPin))
                    }
                    PinModalMode.CHANGE_CONFIRM, PinModalMode.FORCE_CHANGE_CONFIRM -> {
                        if (rawPin == dlg.tempPin) {
                            val chars = rawPin.toCharArray()
                            try {
                                val newAuth = withContext(Dispatchers.Default) { PinAuthEngine.derivePinAuth(chars) }
                                prefsRepo.savePinAuth(newAuth)
                                val is1234 = rawPin == "1234"
                                prefsRepo.saveIsDefaultPinFlag(is1234)
                                val newLen = dlg.targetLength
                                if (newLen != null) {
                                    prefsRepo.updateSettings { it.copy(pinLength = newLen) }
                                }
                                _uiState.update {
                                    it.copy(
                                        pinDialog = PinDialogState(),
                                        isDefaultPin = is1234,
                                        hapticConfirmNonce = it.hapticConfirmNonce + 1,
                                        showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                                            isDefaultPin = is1234,
                                            hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                                            hasActiveEntries = hasActiveEntriesCached
                                        )
                                    )
                                }
                                showAlert(
                                    if (newLen != null) AppStringsRegistry.current.toastPinStandardUpdated else AppStringsRegistry.current.toastPinUpdated,
                                    isBottom = false,
                                    severity = AlertSeverity.SUCCESS
                                )
                            } finally {
                                AesGcmCipher.wipe(chars)
                            }
                        } else {
                            showAlert(AppStringsRegistry.current.toastPinMismatchRetry, isBottom = false, severity = AlertSeverity.ERROR)
                            val backMode = if (dlg.mode == PinModalMode.FORCE_CHANGE_CONFIRM) {
                                PinModalMode.FORCE_CHANGE_NEW
                            } else PinModalMode.CHANGE_NEW
                            _uiState.update { it.copy(pinDialog = dlg.copy(mode = backMode, tempPin = "")) }
                        }
                    }
                }
            }
        }
    }

    fun refreshLockoutOnResume() {
        viewModelScope.launch { refreshLockoutStatus() }
    }

    fun lockApp(isAutoLocked: Boolean) {
        lockEpoch.incrementAndGet()
        autoLock.onLockedCleanup()
        wipePendingTotpBuffers()
        clearPendingThirdPartyImportStaging()
        pendingExportContent = null
        activeBackupCryptoJob?.cancel()
        activeBackupCryptoJob = null
        activeThirdPartyImportJob?.cancel()
        activeThirdPartyImportJob = null
        activeOpenExportJob?.cancel()
        activeOpenExportJob = null
        pendingOpenExportFormat = null
        openExportAuthGrant = null
        viewModelScope.launch { vaultRepo.lockAndWipeMemory() }
        // 对齐 v1.1.5 并延展至配置抽屉：锁定时保留编辑态与配置自动填充未保存草稿，解锁后无缝恢复
        _uiState.update {
            it.copy(
                isAuthPassed = false,
                isAutoLocked = isAutoLocked,
                notes = emptyList(),
                importedTotps = emptyList(),
                passkeys = emptyList(),
                visiblePasswordIds = emptySet(),
                expandedHomeCardId = null,
                expandedVaultCardIds = emptySet(),
                deleteConfirmNoteId = null,
                quickMoveNoteId = null,
                editingCategoryName = null,
                showAboutDialog = false,
                showAutofillGuideDialog = false,
                showTotpManagementDialog = false,
                showPasskeyManagementDialog = false,
                showOpenFormatExportDialog = false,
                isOpenFormatExportProcessing = false,
                showPasswordGenDrawer = false,
                passwordGenAccentHex = null,
                showPasskeyDetailDrawer = false,
                passkeyDetailAccentHex = null,
                generatedPasswordNonce = 0L,
                showColorReassignConfirm = false,
                showBioDisableConfirm = false,
                pinDialog = PinDialogState(),
                cryptoDialog = CryptoDialogState(),
                totpExchangeDialog = TotpExchangeDialogState(),
                thirdPartyImportDialog = ThirdPartyImportDialogState()
            )
        }
    }

    fun onUserActivity() {
        val st = _uiState.value
        autoLock.onUserActivity(st.isAuthPassed, st.isEditorOpen && st.editingNoteId == null)
    }

    fun selectTab(tab: MainTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                expandedHomeCardId = null,
                isEditorOpen = false,
                editingNoteId = null,
                editorUris = emptyList(),
                editorTotpUri = null,
                editorPoolTotpId = null,
                editorDraft = null,
                showAutofillBindingDialog = false,
                autofillBindingAccentHex = null,
                autofillBindingDraftUris = null,
                showTotpConfigDrawer = false,
                totpConfigAccentHex = null,
                totpConfigDraftUri = null,
                totpConfigDraftPoolId = null,
                showPasswordGenDrawer = false,
                passwordGenAccentHex = null,
                showPasskeyDetailDrawer = false,
                passkeyDetailAccentHex = null,
                generatedPasswordNonce = 0L
            )
        }
        autoLock.onSceneChanged(_uiState.value.isAuthPassed, false)
    }

    fun updateSearchQuery(query: String) {
        _uiState.update {
            it.copy(searchQuery = query, expandedHomeCardId = null)
        }
    }

    fun clearSearchImmediately() {
        _uiState.update {
            it.copy(searchQuery = "", debouncedQuery = "", expandedHomeCardId = null)
        }
    }

    fun toggleHomeCardExpand(id: Long) {
        _uiState.update {
            it.copy(expandedHomeCardId = if (it.expandedHomeCardId == id) null else id)
        }
    }

    fun toggleVaultCardExpand(id: Long) {
        _uiState.update { state ->
            val next = if (id in state.expandedVaultCardIds) state.expandedVaultCardIds - id else state.expandedVaultCardIds + id
            state.copy(expandedVaultCardIds = next)
        }
    }

    fun togglePasswordVisibility(id: Long) {
        _uiState.update { state ->
            val next = if (id in state.visiblePasswordIds) state.visiblePasswordIds - id else state.visiblePasswordIds + id
            state.copy(visiblePasswordIds = next)
        }
    }

    fun selectVaultCategory(category: String?) {
        _uiState.update { it.copy(selectedVaultCategory = category) }
    }

    fun openEditor(noteId: Long? = null) {
        InstalledAppCatalog.refreshIncrementalAsync(viewModelScope, getApplication())
        val notesSnapshot = _uiState.value.notes
        val targetNote = noteId?.let { id -> notesSnapshot.find { it.id == id } }
        val initialUris = targetNote?.uris.orEmpty()
        val categoryColorMap = linkedMapOf<String, String>()
        notesSnapshot.forEach { n ->
            if (!categoryColorMap.containsKey(n.category)) {
                categoryColorMap[n.category] = n.color ?: VibrantColors.PALETTE[0]
            }
        }
        val usedColors = categoryColorMap.values.toSet()
        val fallbackColor = VibrantColors.PALETTE.firstOrNull { it !in usedColors } ?: VibrantColors.PALETTE[0]
        val initialCategory = targetNote?.category
            ?: com.jc.laclave.ui.i18n.AppStringsRegistry.current.defaultPresetCategories.first()
        val initialColor = targetNote?.color ?: categoryColorMap[initialCategory] ?: fallbackColor
        val initialDraft = EditorDraft(
            editingNoteId = noteId,
            title = targetNote?.title ?: "",
            selectedCategory = initialCategory,
            isCustomCategory = false,
            customCategoryName = "",
            selectedColorHex = initialColor,
            account = targetNote?.account ?: "",
            password = targetNote?.password ?: "",
            extra = targetNote?.extra ?: "",
            totpUri = targetNote?.totpUri,
            selectedPoolTotpId = null
        )
        _uiState.update {
            it.copy(
                isEditorOpen = true,
                editingNoteId = noteId,
                editorUris = initialUris,
                editorTotpUri = targetNote?.totpUri,
                editorPoolTotpId = null,
                editorDraft = initialDraft,
                showAutofillBindingDialog = false,
                autofillBindingAccentHex = null,
                autofillBindingDraftUris = null,
                showTotpConfigDrawer = false,
                totpConfigAccentHex = null,
                hasTotpConfigDraft = false,
                totpConfigDraftUri = null,
                totpConfigDraftPoolId = null,
                showPasskeyDetailDrawer = false,
                passkeyDetailAccentHex = null,
                generatedPasswordNonce = 0L
            )
        }
        autoLock.onSceneChanged(_uiState.value.isAuthPassed, noteId == null)
    }

    fun updateEditorDraft(draft: EditorDraft) {
        _uiState.update {
            if (!it.isEditorOpen) it else it.copy(editorDraft = draft)
        }
    }

    fun closeEditor() {
        _uiState.update {
            it.copy(
                isEditorOpen = false,
                editingNoteId = null,
                editorUris = emptyList(),
                editorTotpUri = null,
                editorPoolTotpId = null,
                editorDraft = null,
                showAutofillBindingDialog = false,
                autofillBindingAccentHex = null,
                autofillBindingDraftUris = null,
                showTotpConfigDrawer = false,
                totpConfigAccentHex = null,
                hasTotpConfigDraft = false,
                totpConfigDraftUri = null,
                totpConfigDraftPoolId = null,
                showPasswordGenDrawer = false,
                passwordGenAccentHex = null,
                showPasskeyDetailDrawer = false,
                passkeyDetailAccentHex = null,
                generatedPasswordNonce = 0L
            )
        }
        autoLock.onSceneChanged(_uiState.value.isAuthPassed, false)
    }

    fun openAutofillBindingDialog(accentHex: String) {
        _uiState.update {
            it.copy(
                showAutofillBindingDialog = true,
                autofillBindingAccentHex = accentHex,
                autofillBindingDraftUris = it.editorUris
            )
        }
    }

    fun updateAutofillBindingDraftUris(uris: List<String>) {
        _uiState.update {
            if (!it.showAutofillBindingDialog) it else it.copy(autofillBindingDraftUris = uris.distinct())
        }
    }

    fun closeAutofillBindingDialog() {
        _uiState.update {
            it.copy(
                showAutofillBindingDialog = false,
                autofillBindingAccentHex = null,
                autofillBindingDraftUris = null
            )
        }
    }

    fun updateEditorUris(uris: List<String>) {
        _uiState.update {
            it.copy(
                editorUris = uris.distinct(),
                showAutofillBindingDialog = false,
                autofillBindingAccentHex = null,
                autofillBindingDraftUris = null
            )
        }
    }

    fun openTotpConfigDrawer(accentHex: String) {
        _uiState.update {
            it.copy(
                showTotpConfigDrawer = true,
                totpConfigAccentHex = accentHex,
                hasTotpConfigDraft = false,
                totpConfigDraftUri = it.editorTotpUri,
                totpConfigDraftPoolId = it.editorPoolTotpId
            )
        }
    }

    fun updateTotpConfigDraft(uri: String?, poolTotpId: Long?) {
        _uiState.update {
            if (!it.showTotpConfigDrawer) it
            else it.copy(
                hasTotpConfigDraft = true,
                totpConfigDraftUri = uri,
                totpConfigDraftPoolId = poolTotpId
            )
        }
    }

    fun closeTotpConfigDrawer() {
        _uiState.update {
            it.copy(
                showTotpConfigDrawer = false,
                totpConfigAccentHex = null,
                hasTotpConfigDraft = false,
                totpConfigDraftUri = null,
                totpConfigDraftPoolId = null
            )
        }
    }

    fun confirmEditorTotp(uri: String?, poolTotpId: Long?) {
        _uiState.update {
            it.copy(
                editorTotpUri = uri?.takeIf { s -> s.isNotBlank() },
                editorPoolTotpId = if (uri.isNullOrBlank()) null else poolTotpId,
                editorDraft = it.editorDraft?.copy(
                    totpUri = uri?.takeIf { s -> s.isNotBlank() },
                    selectedPoolTotpId = if (uri.isNullOrBlank()) null else poolTotpId
                ),
                showTotpConfigDrawer = false,
                totpConfigAccentHex = null,
                hasTotpConfigDraft = false,
                totpConfigDraftUri = null,
                totpConfigDraftPoolId = null
            )
        }
    }

    fun openPasswordGenDrawer(accentHex: String) {
        viewModelScope.launch { PasswordStrengthAdvisor.ensureLoaded(getApplication()) }
        viewModelScope.launch { PasswordGenerator.ensureWordlistLoaded(getApplication()) }
        _uiState.update {
            it.copy(
                showPasswordGenDrawer = true,
                passwordGenAccentHex = accentHex
            )
        }
    }

    fun closePasswordGenDrawer() {
        _uiState.update {
            it.copy(
                showPasswordGenDrawer = false,
                passwordGenAccentHex = null
            )
        }
    }

    fun openPasskeyDetailDrawer(accentHex: String) {
        _uiState.update {
            it.copy(
                showPasskeyDetailDrawer = true,
                passkeyDetailAccentHex = accentHex
            )
        }
    }

    fun closePasskeyDetailDrawer() {
        _uiState.update {
            it.copy(
                showPasskeyDetailDrawer = false,
                passkeyDetailAccentHex = null
            )
        }
    }

    fun setShowPasskeyManagementDialog(show: Boolean) {
        _uiState.update { it.copy(showPasskeyManagementDialog = show) }
    }

    fun linkPasskey(credentialId: String, entryId: Long) {
        viewModelScope.launch {
            passkeyMutationMutex.withLock {
                try {
                    val updated = vaultRepo.updatePasskeyBinding(credentialId, entryId)
                    if (updated) {
                        prefsRepo.updateSettings { settings ->
                            if (credentialId in settings.unlinkedPasskeyHistory) {
                                settings.copy(unlinkedPasskeyHistory = settings.unlinkedPasskeyHistory - credentialId)
                            } else settings
                        }
                        if (_uiState.value.isAuthPassed) {
                            _uiState.update { it.copy(hapticTickNonce = it.hapticTickNonce + 1) }
                            showAlert(AppStringsRegistry.current.toastPasskeyLinked, isBottom = false, severity = AlertSeverity.SUCCESS)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 锁屏临界点或存储异常时不闪退
                }
            }
        }
    }

    fun unlinkPasskey(credentialId: String) {
        viewModelScope.launch {
            passkeyMutationMutex.withLock {
                try {
                    val prevEntryId = vaultRepo.passkeys.value.firstOrNull { it.credentialId == credentialId }?.entryId
                    val updated = vaultRepo.updatePasskeyBinding(credentialId, null)
                    if (updated) {
                        if (prevEntryId != null) {
                            prefsRepo.updateSettings { settings ->
                                settings.copy(
                                    unlinkedPasskeyHistory = settings.unlinkedPasskeyHistory + (credentialId to prevEntryId)
                                )
                            }
                        }
                        if (_uiState.value.isAuthPassed) {
                            _uiState.update { it.copy(hapticTickNonce = it.hapticTickNonce + 1) }
                            showAlert(AppStringsRegistry.current.toastPasskeyUnlinked, isBottom = false, severity = AlertSeverity.SUCCESS)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 锁屏临界点或存储异常时不闪退
                }
            }
        }
    }

    fun deletePasskey(credentialId: String) {
        viewModelScope.launch {
            passkeyMutationMutex.withLock {
                try {
                    val deleted = vaultRepo.deletePasskey(credentialId)
                    if (deleted) {
                        prefsRepo.updateSettings { settings ->
                            if (credentialId in settings.unlinkedPasskeyHistory) {
                                settings.copy(unlinkedPasskeyHistory = settings.unlinkedPasskeyHistory - credentialId)
                            } else settings
                        }
                        if (_uiState.value.isAuthPassed) {
                            _uiState.update { it.copy(hapticConfirmNonce = it.hapticConfirmNonce + 1) }
                            showAlert(AppStringsRegistry.current.toastPasskeyDeleted, isBottom = false, severity = AlertSeverity.SUCCESS)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 锁屏临界点或存储异常时不闪退
                }
            }
        }
    }

    fun clearAllPasskeys() {
        viewModelScope.launch {
            passkeyMutationMutex.withLock {
                try {
                    val cleared = vaultRepo.clearAllPasskeys()
                    if (cleared > 0) {
                        prefsRepo.updateSettings { settings ->
                            if (settings.unlinkedPasskeyHistory.isNotEmpty()) {
                                settings.copy(unlinkedPasskeyHistory = emptyMap())
                            } else settings
                        }
                        if (_uiState.value.isAuthPassed) {
                            _uiState.update {
                                it.copy(
                                    showPasskeyDetailDrawer = false,
                                    passkeyDetailAccentHex = null,
                                    hapticConfirmNonce = it.hapticConfirmNonce + 1
                                )
                            }
                            showAlert(AppStringsRegistry.current.toastPasskeyClearedAll, isBottom = false, severity = AlertSeverity.SUCCESS)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 锁屏临界点或存储异常时不闪退
                }
            }
        }
    }

    fun applyGeneratedPasswordToEditor(password: String) {
        _uiState.update {
            it.copy(
                editorDraft = (it.editorDraft ?: EditorDraft(editingNoteId = it.editingNoteId)).copy(password = password),
                showPasswordGenDrawer = false,
                passwordGenAccentHex = null,
                generatedPasswordNonce = it.generatedPasswordNonce + 1L
            )
        }
    }

    suspend fun savePasswordGenConfigSuspending(config: PasswordGenConfig) {
        prefsRepo.updateSettings { it.copy(passwordGenConfigRaw = config.encodeCompact()) }
    }

    fun saveNote(note: PassNoteDto) {
        if (isSavingNote) return
        isSavingNote = true
        val consumePoolId = _uiState.value.editorPoolTotpId
        viewModelScope.launch {
            try {
                vaultRepo.upsertNote(note, consumePoolTotpId = consumePoolId)
                if (!hasCompletedFirstSetupCached) {
                    prefsRepo.markFirstSetupCompleted()
                    hasCompletedFirstSetupCached = true
                }
                hasActiveEntriesCached = true
                _uiState.update {
                    it.copy(
                        isEditorOpen = false,
                        editingNoteId = null,
                        editorUris = emptyList(),
                        editorTotpUri = null,
                        editorPoolTotpId = null,
                        editorDraft = null,
                        showAutofillBindingDialog = false,
                        autofillBindingAccentHex = null,
                        autofillBindingDraftUris = null,
                        showTotpConfigDrawer = false,
                        totpConfigAccentHex = null,
                        hasTotpConfigDraft = false,
                        totpConfigDraftUri = null,
                        totpConfigDraftPoolId = null,
                        showPasskeyDetailDrawer = false,
                        passkeyDetailAccentHex = null,
                        generatedPasswordNonce = 0L,
                        showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                            isDefaultPin = it.isDefaultPin,
                            hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                            hasActiveEntries = true
                        )
                    )
                }
                autoLock.onSceneChanged(_uiState.value.isAuthPassed, false)
                showAlert(AppStringsRegistry.current.toastSaved, isBottom = true, severity = AlertSeverity.SUCCESS)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 锁屏临界点或存储异常时不闪退
            } finally {
                isSavingNote = false
            }
        }
    }

    fun requestDeleteNote(id: Long?) {
        _uiState.update { it.copy(deleteConfirmNoteId = id) }
    }

    fun confirmDeleteNote() {
        val id = _uiState.value.deleteConfirmNoteId ?: return
        viewModelScope.launch {
            passkeyMutationMutex.withLock {
                try {
                    vaultRepo.deleteNote(id)
                    prefsRepo.updateSettings { settings ->
                        if (settings.unlinkedPasskeyHistory.values.any { v -> v == id }) {
                            settings.copy(
                                unlinkedPasskeyHistory = settings.unlinkedPasskeyHistory.filterValues { v -> v != id }
                            )
                        } else settings
                    }
                    val hasEntries = withContext(Dispatchers.IO) { db.vaultDao().hasActiveEntries() }
                    hasActiveEntriesCached = hasEntries
                    _uiState.update {
                        it.copy(
                            deleteConfirmNoteId = null,
                            isEditorOpen = false,
                            editingNoteId = null,
                            editorUris = emptyList(),
                            editorTotpUri = null,
                            editorPoolTotpId = null,
                            editorDraft = null,
                            showAutofillBindingDialog = false,
                            autofillBindingAccentHex = null,
                            autofillBindingDraftUris = null,
                            showTotpConfigDrawer = false,
                            totpConfigAccentHex = null,
                            hasTotpConfigDraft = false,
                            totpConfigDraftUri = null,
                            totpConfigDraftPoolId = null,
                            showPasskeyDetailDrawer = false,
                            passkeyDetailAccentHex = null,
                            generatedPasswordNonce = 0L,
                            showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                                isDefaultPin = it.isDefaultPin,
                                hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                                hasActiveEntries = hasEntries
                            )
                        )
                    }
                    autoLock.onSceneChanged(_uiState.value.isAuthPassed, false)
                    showAlert(AppStringsRegistry.current.toastAccountDeleted, isBottom = true, severity = AlertSeverity.SUCCESS)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 锁屏临界点或存储异常时不闪退
                }
            }
        }
    }

    fun openQuickMoveCategory(noteId: Long?) = _uiState.update { it.copy(quickMoveNoteId = noteId) }

    fun moveNoteToCategory(noteId: Long, targetCategory: String, colorHex: String) {
        val note = _uiState.value.notes.find { it.id == noteId } ?: return
        viewModelScope.launch {
            try {
                vaultRepo.upsertNote(note.copy(category = targetCategory, color = colorHex))
                _uiState.update { it.copy(quickMoveNoteId = null) }
                showAlert(AppStringsRegistry.current.toastMovedToCategory(targetCategory), isBottom = true, severity = AlertSeverity.SUCCESS)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 锁屏临界点或存储异常时不闪退
            }
        }
    }

    fun openEditCategory(catName: String?) = _uiState.update { it.copy(editingCategoryName = catName) }

    fun saveCategoryEdit(oldName: String, newName: String, colorHex: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) {
            showAlert(AppStringsRegistry.current.toastCategoryNameEmpty, isBottom = false, severity = AlertSeverity.ERROR)
            return
        }
        viewModelScope.launch {
            try {
                vaultRepo.renameCategory(oldName, clean, colorHex)
                _uiState.update { state ->
                    state.copy(
                        editingCategoryName = null,
                        selectedVaultCategory = if (state.selectedVaultCategory == oldName) clean else state.selectedVaultCategory
                    )
                }
                showAlert(AppStringsRegistry.current.toastCategoryUpdated, isBottom = false, severity = AlertSeverity.SUCCESS)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 锁屏临界点或存储异常时不闪退
            }
        }
    }

    fun reassignCategoryColors() {
        viewModelScope.launch {
            try {
                vaultRepo.reassignCategoryColors()
                showAlert(AppStringsRegistry.current.toastColorsReassigned, isBottom = false, severity = AlertSeverity.SUCCESS)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 锁屏临界点或存储异常时不闪退
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { prefsRepo.updateSettings(transform) }
    }

    fun openPinDialog(mode: PinModalMode, targetLength: Int? = null) {
        _uiState.update {
            it.copy(pinDialog = PinDialogState(isOpen = true, mode = mode, targetLength = targetLength))
        }
    }

    fun closePinDialog() {
        val currentMode = _uiState.value.pinDialog.mode
        if (currentMode == PinModalMode.VERIFY_OPEN_EXPORT) {
            cancelPendingOpenFormatExport()
        }
        _uiState.update { it.copy(pinDialog = PinDialogState()) }
    }

    fun openCryptoDialog(mode: CryptoDialogMode, rawPayload: String = "") {
        _uiState.update {
            it.copy(cryptoDialog = CryptoDialogState(isOpen = true, mode = mode, importRawPayload = rawPayload))
        }
    }

    fun openDiscoveredBackupDialog(fileName: String, uriString: String) {
        _uiState.update {
            it.copy(
                cryptoDialog = CryptoDialogState(
                    isOpen = true,
                    mode = CryptoDialogMode.SMART_IMPORT,
                    discoveredFileName = fileName,
                    discoveredFileUri = uriString
                )
            )
        }
    }

    fun closeCryptoDialog() = _uiState.update { it.copy(cryptoDialog = CryptoDialogState()) }

    fun scanLatestBackupOrPickFile(context: Context, onOpenManualPicker: () -> Unit) {
        viewModelScope.launch {
            val discovered = withContext(Dispatchers.IO) {
                PublicBackupStorage.findLatestBackup(context)
            }
            if (discovered != null) {
                openDiscoveredBackupDialog(discovered.fileName, discovered.uri.toString())
            } else {
                onOpenManualPicker()
            }
        }
    }

    fun loadDiscoveredBackupAndPromptPassword(context: Context) {
        val uriStr = _uiState.value.cryptoDialog.discoveredFileUri
        if (uriStr.isBlank()) {
            showAlert(AppStringsRegistry.current.toastReadFileFailed, isBottom = true, severity = AlertSeverity.ERROR)
            return
        }
        viewModelScope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    PublicBackupStorage.readBackupText(context, android.net.Uri.parse(uriStr))
                }
                openCryptoDialog(CryptoDialogMode.IMPORT, raw)
            } catch (_: Exception) {
                showAlert(AppStringsRegistry.current.toastReadFileFailed, isBottom = true, severity = AlertSeverity.ERROR)
            }
        }
    }

    fun exportBackupToDocuments(
        context: Context,
        password: String,
        options: com.jc.laclave.core.crypto.BackupExportOptions = com.jc.laclave.core.crypto.BackupExportOptions(),
        onFallbackCreateFile: (suggestedName: String) -> Unit
    ) {
        if (activeBackupCryptoJob?.isActive == true) return
        activeBackupCryptoJob = viewModelScope.launch {
            if (!exportPayloadMutex.tryLock()) return@launch
            try {
                _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = true)) }
                val pwdChars = password.toCharArray()
                try {
                    val snapshot = _uiState.value
                    val passkeyBackupItems = if (options.includePasskeys) {
                        vaultRepo.exportPasskeyBackupItems()
                    } else {
                        emptyList()
                    }
                    val payload = withContext(Dispatchers.Default) {
                        BackupCryptoService.exportModernBackup(
                            notes = snapshot.notes,
                            password = pwdChars,
                            options = options,
                            poolTotpUris = snapshot.importedTotps.map { it.uri },
                            quickTotpOrderKeys = snapshot.settings.totpQuickOrder,
                            passkeys = passkeyBackupItems
                        )
                    }
                    if (!_uiState.value.isAuthPassed) return@launch
                    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                    val fileName = "LaClave_$today.laclave"
                    val savedDirect = withContext(Dispatchers.IO) {
                        PublicBackupStorage.saveBackupToDocuments(context, fileName, payload)
                    }
                    if (!_uiState.value.isAuthPassed) return@launch
                    if (savedDirect) {
                        _uiState.update {
                            it.copy(
                                cryptoDialog = CryptoDialogState(),
                                hapticConfirmNonce = it.hapticConfirmNonce + 1
                            )
                        }
                        showAlert(AppStringsRegistry.current.toastBackupExportedDocs, isBottom = true, durationMs = 6000L, severity = AlertSeverity.SUCCESS)
                    } else {
                        pendingExportContent = payload
                        autoLock.isSystemIntentActive = true
                        onFallbackCreateFile(fileName)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showAlert(AppStringsRegistry.current.toastExportFailed(e.message ?: "Error"), isBottom = true, severity = AlertSeverity.ERROR)
                    _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = false)) }
                } finally {
                    AesGcmCipher.wipe(pwdChars)
                }
            } finally {
                exportPayloadMutex.unlock()
            }
        }
    }

    fun consumePendingExportPayload(): String? {
        val data = pendingExportContent
        pendingExportContent = null
        return data
    }

    fun finishExportResult(success: Boolean, errorMsg: String? = null) {
        _uiState.update {
            it.copy(
                cryptoDialog = CryptoDialogState(),
                hapticConfirmNonce = if (success) it.hapticConfirmNonce + 1 else it.hapticConfirmNonce
            )
        }
        if (success) showAlert(AppStringsRegistry.current.toastBackupExportedCustom, isBottom = true, durationMs = 4500L, severity = AlertSeverity.SUCCESS)
        else if (errorMsg != null) showAlert(errorMsg, isBottom = true, severity = AlertSeverity.ERROR)
    }

    private fun wipePendingTotpBuffers() {
        AesGcmCipher.wipe(pendingTotpImportBytes)
        pendingTotpImportBytes = null
        pendingTotpExportContent = null
    }

    private fun collectAllExportableTotps(): List<TotpConfig> {
        val state = _uiState.value
        val result = ArrayList<TotpConfig>()
        val seen = HashSet<String>()
        for (note in state.notes) {
            val rawUri = note.totpUri?.takeIf { it.isNotBlank() } ?: continue
            val parsed = OtpAuthParser.parseOtpAuthUri(rawUri) ?: continue
            val enriched = if (parsed.issuer.isBlank() || parsed.account.isBlank()) {
                parsed.copy(
                    issuer = parsed.issuer.ifBlank { note.title.trim() },
                    account = parsed.account.ifBlank { note.account.trim() }
                )
            } else {
                parsed
            }
            if (seen.add(TotpExchangeService.secretFingerprint(enriched))) {
                result.add(enriched)
            }
        }
        for (pooled in state.importedTotps) {
            if (seen.add(TotpExchangeService.secretFingerprint(pooled.config))) {
                result.add(pooled.config)
            }
        }
        return result
    }

    fun openTotpExportDialog() {
        val configs = collectAllExportableTotps()
        if (configs.isEmpty()) {
            showAlert(AppStringsRegistry.current.toastNoExportableTotp, isBottom = false, severity = AlertSeverity.INFO)
            return
        }
        wipePendingTotpBuffers()
        _uiState.update {
            it.copy(
                totpExchangeDialog = TotpExchangeDialogState(
                    isOpen = true,
                    mode = TotpExchangeDialogMode.EXPORT,
                    exportableCount = configs.size
                )
            )
        }
    }

    fun openTotpImportPicker() {
        wipePendingTotpBuffers()
        _uiState.update {
            it.copy(
                totpExchangeDialog = TotpExchangeDialogState(
                    isOpen = true,
                    mode = TotpExchangeDialogMode.IMPORT_PICKER,
                    selectedSource = TotpImportSource.AUTO
                )
            )
        }
    }

    fun openTotpImportPaste() {
        _uiState.update {
            it.copy(
                totpExchangeDialog = it.totpExchangeDialog.copy(
                    isOpen = true,
                    mode = TotpExchangeDialogMode.IMPORT_PASTE,
                    isProcessing = false
                )
            )
        }
    }

    fun openTotpGoogleQrImport() {
        wipePendingTotpBuffers()
        _uiState.update {
            it.copy(
                totpExchangeDialog = TotpExchangeDialogState(
                    isOpen = true,
                    mode = TotpExchangeDialogMode.IMPORT_GOOGLE_QR,
                    selectedSource = TotpImportSource.GOOGLE_AUTH
                )
            )
        }
    }

    fun selectTotpImportSource(source: TotpImportSource) {
        _uiState.update {
            it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(selectedSource = source))
        }
    }

    fun closeTotpExchangeDialog() {
        wipePendingTotpBuffers()
        _uiState.update { it.copy(totpExchangeDialog = TotpExchangeDialogState()) }
    }

    fun exportTotpToDocuments(
        context: Context,
        isEncrypted: Boolean,
        password: String,
        onFallbackCreateFile: (suggestedName: String) -> Unit
    ) {
        viewModelScope.launch {
            totpExchangeMutex.withLock {
                val configs = collectAllExportableTotps()
                if (configs.isEmpty()) {
                    _uiState.update { it.copy(totpExchangeDialog = TotpExchangeDialogState()) }
                    showAlert(AppStringsRegistry.current.toastNoExportableTotp, isBottom = false, severity = AlertSeverity.INFO)
                    return@withLock
                }
                _uiState.update {
                    it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isProcessing = true))
                }
                val pwdChars = password.toCharArray()
                try {
                    val payload = withContext(Dispatchers.Default) {
                        if (isEncrypted) TotpExchangeService.exportEncryptedTotp(configs, pwdChars)
                        else TotpExchangeService.exportPlainOtpAuth(configs)
                    }
                    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                    val ext = if (isEncrypted) "laclave-otp" else "txt"
                    val fileName = "LaClave_TOTP_$today.$ext"
                    val savedDirect = withContext(Dispatchers.IO) {
                        PublicBackupStorage.saveTotpExportToDocuments(context, fileName, payload)
                    }
                    if (savedDirect) {
                        wipePendingTotpBuffers()
                        _uiState.update {
                            it.copy(
                                totpExchangeDialog = TotpExchangeDialogState(),
                                hapticConfirmNonce = it.hapticConfirmNonce + 1
                            )
                        }
                        val s = AppStringsRegistry.current
                        val msg = if (isEncrypted) s.toastTotpExportedDocsEncrypted else s.toastTotpExportedDocsPlain
                        showAlert(msg, isBottom = true, durationMs = 5000L, severity = AlertSeverity.SUCCESS)
                    } else {
                        pendingTotpExportContent = payload
                        autoLock.isSystemIntentActive = true
                        onFallbackCreateFile(fileName)
                    }
                } catch (e: Exception) {
                    showAlert(AppStringsRegistry.current.toastTotpExportFailed(e.message ?: "Error"), isBottom = true, severity = AlertSeverity.ERROR)
                    _uiState.update {
                        it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isProcessing = false))
                    }
                } finally {
                    AesGcmCipher.wipe(pwdChars)
                }
            }
        }
    }

    fun consumePendingTotpExportPayload(): String? {
        val data = pendingTotpExportContent
        pendingTotpExportContent = null
        return data
    }

    fun finishTotpExportResult(success: Boolean, isEncrypted: Boolean, errorMsg: String? = null) {
        wipePendingTotpBuffers()
        _uiState.update {
            it.copy(
                totpExchangeDialog = TotpExchangeDialogState(),
                hapticConfirmNonce = if (success) it.hapticConfirmNonce + 1 else it.hapticConfirmNonce
            )
        }
        if (success) {
            val s = AppStringsRegistry.current
            val msg = if (isEncrypted) s.toastTotpExportedCustomEncrypted else s.toastTotpExportedCustomPlain
            showAlert(msg, isBottom = true, durationMs = 4500L, severity = AlertSeverity.SUCCESS)
        } else if (errorMsg != null) {
            showAlert(errorMsg, isBottom = true, severity = AlertSeverity.ERROR)
        }
    }

    fun handleTotpImportBytes(rawBytes: ByteArray, source: TotpImportSource) {
        viewModelScope.launch {
            totpExchangeMutex.withLock {
                executeTotpImportInternal(
                    rawBytes = rawBytes,
                    rawText = null,
                    source = source,
                    passwordChars = null
                )
            }
        }
    }

    fun handleTotpImportText(rawText: String) {
        viewModelScope.launch {
            totpExchangeMutex.withLock {
                val source = _uiState.value.totpExchangeDialog.selectedSource
                executeTotpImportInternal(
                    rawBytes = null,
                    rawText = rawText,
                    source = source,
                    passwordChars = null
                )
            }
        }
    }

    fun handleTotpQrImageBytes(bytes: ByteArray, source: TotpImportSource) {
        viewModelScope.launch {
            totpExchangeMutex.withLock {
                _uiState.update {
                    it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isOpen = true, isProcessing = true))
                }
                val decoded = withContext(Dispatchers.Default) {
                    com.jc.laclave.ui.editor.decodeQrTextFromImageBytes(bytes)
                }
                if (decoded.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isProcessing = false))
                    }
                    showAlert(AppStringsRegistry.current.toastQrNotDetectedInImage, isBottom = true, durationMs = 3000L, severity = AlertSeverity.ERROR)
                    return@withLock
                }
                val inGoogleQrMode = _uiState.value.totpExchangeDialog.mode == TotpExchangeDialogMode.IMPORT_GOOGLE_QR ||
                    source == TotpImportSource.GOOGLE_AUTH
                if (inGoogleQrMode) {
                    processGoogleQrPayloadInternal(decoded, fromImageFile = true)
                } else {
                    executeTotpImportInternal(
                        rawBytes = null,
                        rawText = decoded,
                        source = source,
                        passwordChars = null
                    )
                }
            }
        }
    }

    fun handleGoogleQrScannedText(rawText: String) {
        viewModelScope.launch {
            totpExchangeMutex.withLock {
                processGoogleQrPayloadInternal(rawText, fromImageFile = false)
            }
        }
    }

    private suspend fun processGoogleQrPayloadInternal(rawText: String, fromImageFile: Boolean) {
        val trimmed = rawText.trim()
        try {
            if (trimmed.startsWith("otpauth-migration://", ignoreCase = true)) {
                val batch = withContext(Dispatchers.Default) {
                    OtpAuthParser.parseGoogleMigrationUri(trimmed)
                }
                if (batch.batchSize <= 1) {
                    val added = if (batch.configs.isNotEmpty()) {
                        vaultRepo.importTotpsToPool(batch.configs)
                    } else 0
                    val duplicates = (batch.configs.size - added).coerceAtLeast(0)
                    wipePendingTotpBuffers()
                    _uiState.update {
                        it.copy(
                            totpExchangeDialog = TotpExchangeDialogState(),
                            hapticConfirmNonce = if (added > 0) it.hapticConfirmNonce + 1 else it.hapticConfirmNonce
                        )
                    }
                    val msg = AppStringsRegistry.current.toastTotpImportSummary(
                        added = added,
                        duplicates = duplicates,
                        skipped = batch.skippedCount,
                        totalParsed = batch.configs.size,
                        sourceName = TotpImportSource.GOOGLE_AUTH.displayName
                    )
                    showAlert(
                        msg,
                        isBottom = true,
                        durationMs = 4000L,
                        severity = if (added > 0) AlertSeverity.SUCCESS else AlertSeverity.INFO
                    )
                    return
                }

                // 多批次迁移码（>10 条账号拆分为多张二维码）
                val cur = _uiState.value.totpExchangeDialog
                val sameBatchSession = cur.googleBatchId != null &&
                    cur.googleBatchId == batch.batchId &&
                    cur.googleBatchSize == batch.batchSize
                if (sameBatchSession && batch.batchIndex in cur.googleScannedBatchIndices) {
                    _uiState.update {
                        it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isProcessing = false))
                    }
                    showAlert(
                        AppStringsRegistry.current.toastGoogleBatchNext(batch.batchIndex + 1, batch.batchSize),
                        isBottom = true,
                        durationMs = 2500L,
                        severity = AlertSeverity.INFO
                    )
                    return
                }

                val added = if (batch.configs.isNotEmpty()) {
                    vaultRepo.importTotpsToPool(batch.configs)
                } else 0
                val duplicates = (batch.configs.size - added).coerceAtLeast(0)
                val prevIndices = if (sameBatchSession) cur.googleScannedBatchIndices else emptySet()
                val prevAdded = if (sameBatchSession) cur.googleAccumulatedAdded else 0
                val prevDup = if (sameBatchSession) cur.googleAccumulatedDuplicates else 0
                val prevSkip = if (sameBatchSession) cur.googleAccumulatedSkipped else 0

                val nextIndices = prevIndices + batch.batchIndex
                val totalAdded = prevAdded + added
                val totalDup = prevDup + duplicates
                val totalSkip = prevSkip + batch.skippedCount

                if (nextIndices.size >= batch.batchSize) {
                    wipePendingTotpBuffers()
                    _uiState.update {
                        it.copy(
                            totpExchangeDialog = TotpExchangeDialogState(),
                            hapticConfirmNonce = if (totalAdded > 0) it.hapticConfirmNonce + 1 else it.hapticConfirmNonce
                        )
                    }
                    val msg = AppStringsRegistry.current.toastTotpImportSummary(
                        added = totalAdded,
                        duplicates = totalDup,
                        skipped = totalSkip,
                        totalParsed = totalAdded + totalDup,
                        sourceName = TotpImportSource.GOOGLE_AUTH.displayName
                    )
                    showAlert(
                        msg,
                        isBottom = true,
                        durationMs = 4000L,
                        severity = if (totalAdded > 0) AlertSeverity.SUCCESS else AlertSeverity.INFO
                    )
                } else {
                    _uiState.update {
                        it.copy(
                            totpExchangeDialog = it.totpExchangeDialog.copy(
                                isOpen = true,
                                mode = TotpExchangeDialogMode.IMPORT_GOOGLE_QR,
                                isProcessing = false,
                                googleBatchId = batch.batchId,
                                googleBatchSize = batch.batchSize,
                                googleScannedBatchIndices = nextIndices,
                                googleAccumulatedAdded = totalAdded,
                                googleAccumulatedDuplicates = totalDup,
                                googleAccumulatedSkipped = totalSkip
                            ),
                            hapticConfirmNonce = if (added > 0) it.hapticConfirmNonce + 1 else it.hapticConfirmNonce
                        )
                    }
                    showAlert(
                        AppStringsRegistry.current.toastGoogleBatchAddedNext(nextIndices.size, batch.batchSize, added),
                        isBottom = true,
                        durationMs = 3000L,
                        severity = if (added > 0) AlertSeverity.SUCCESS else AlertSeverity.INFO
                    )
                }
                return
            }

            if (trimmed.startsWith("otpauth://", ignoreCase = true) || trimmed.startsWith("steam://", ignoreCase = true)) {
                val single = OtpAuthParser.parseOtpAuthUri(trimmed)
                if (single != null) {
                    val added = vaultRepo.importTotpsToPool(listOf(single))
                    val duplicates = (1 - added).coerceAtLeast(0)
                    wipePendingTotpBuffers()
                    _uiState.update {
                        it.copy(
                            totpExchangeDialog = TotpExchangeDialogState(),
                            hapticConfirmNonce = if (added > 0) it.hapticConfirmNonce + 1 else it.hapticConfirmNonce
                        )
                    }
                    val msg = AppStringsRegistry.current.toastTotpImportSummary(
                        added = added,
                        duplicates = duplicates,
                        skipped = 0,
                        totalParsed = 1,
                        sourceName = TotpImportSource.GOOGLE_AUTH.displayName
                    )
                    showAlert(
                        msg,
                        isBottom = true,
                        durationMs = 4000L,
                        severity = if (added > 0) AlertSeverity.SUCCESS else AlertSeverity.INFO
                    )
                    return
                }
            }

            _uiState.update {
                it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isProcessing = false))
            }
            val s = AppStringsRegistry.current
            val notice = if (fromImageFile) s.toastGoogleQrNotFoundInImage else s.toastGoogleQrNotDetected
            showAlert(notice, isBottom = true, durationMs = 2600L, severity = AlertSeverity.ERROR)
        } catch (e: Exception) {
            _uiState.update {
                it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isProcessing = false))
            }
            showAlert(
                AppStringsRegistry.current.toastGoogleQrParseFailed(e.message ?: "Invalid format"),
                isBottom = true,
                durationMs = 3500L,
                severity = AlertSeverity.ERROR
            )
        }
    }

    fun submitTotpImportPassword(password: String) {
        val bytes = pendingTotpImportBytes ?: run {
            showAlert(AppStringsRegistry.current.toastDecryptDataExpired, isBottom = true, severity = AlertSeverity.ERROR)
            closeTotpExchangeDialog()
            return
        }
        viewModelScope.launch {
            totpExchangeMutex.withLock {
                val source = _uiState.value.totpExchangeDialog.selectedSource
                val pwdChars = password.toCharArray()
                try {
                    executeTotpImportInternal(
                        rawBytes = bytes,
                        rawText = null,
                        source = source,
                        passwordChars = pwdChars
                    )
                } finally {
                    AesGcmCipher.wipe(pwdChars)
                }
            }
        }
    }

    private suspend fun executeTotpImportInternal(
        rawBytes: ByteArray?,
        rawText: String?,
        source: TotpImportSource,
        passwordChars: CharArray?
    ) {
        _uiState.update {
            it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isOpen = true, isProcessing = true))
        }
        try {
            val outcome = withContext(Dispatchers.Default) {
                when {
                    rawBytes != null -> TotpExchangeService.importFromBytes(rawBytes, source, passwordChars)
                    rawText != null -> TotpExchangeService.importFromText(rawText, source, passwordChars)
                    else -> throw IllegalArgumentException("导入内容为空")
                }
            }
            when (outcome) {
                is TotpImportOutcome.Success -> {
                    val added = if (outcome.configs.isNotEmpty()) {
                        vaultRepo.importTotpsToPool(outcome.configs)
                    } else 0
                    val duplicates = (outcome.configs.size - added).coerceAtLeast(0)
                    wipePendingTotpBuffers()
                    _uiState.update {
                        it.copy(
                            totpExchangeDialog = TotpExchangeDialogState(),
                            hapticConfirmNonce = if (added > 0) it.hapticConfirmNonce + 1 else it.hapticConfirmNonce
                        )
                    }
                    val msg = AppStringsRegistry.current.toastTotpImportSummary(
                        added = added,
                        duplicates = duplicates,
                        skipped = outcome.skippedCount,
                        totalParsed = outcome.configs.size,
                        sourceName = outcome.detectedSource.displayName
                    )
                    showAlert(
                        msg,
                        isBottom = true,
                        durationMs = 4000L,
                        severity = if (added > 0) AlertSeverity.SUCCESS else AlertSeverity.INFO
                    )
                }

                is TotpImportOutcome.PasswordRequired -> {
                    if (rawBytes != null && rawBytes !== pendingTotpImportBytes) {
                        AesGcmCipher.wipe(pendingTotpImportBytes)
                        pendingTotpImportBytes = rawBytes.copyOf()
                    }
                    _uiState.update {
                        it.copy(
                            totpExchangeDialog = it.totpExchangeDialog.copy(
                                isOpen = true,
                                mode = TotpExchangeDialogMode.IMPORT_PASSWORD,
                                selectedSource = outcome.detectedSource,
                                passwordHint = outcome.hint,
                                isProcessing = false
                            )
                        )
                    }
                }

                is TotpImportOutcome.UnsupportedEncrypted -> {
                    wipePendingTotpBuffers()
                    _uiState.update {
                        it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isProcessing = false))
                    }
                    showAlert(outcome.guideMessage, isBottom = true, durationMs = 5000L, severity = AlertSeverity.INFO)
                }
            }
        } catch (e: Exception) {
            val inPasswordMode = _uiState.value.totpExchangeDialog.mode == TotpExchangeDialogMode.IMPORT_PASSWORD
            if (!inPasswordMode) {
                wipePendingTotpBuffers()
            }
            _uiState.update {
                it.copy(totpExchangeDialog = it.totpExchangeDialog.copy(isProcessing = false))
            }
            showAlert(
                AppStringsRegistry.current.toastTotpImportFailed(e.message ?: "Invalid format or password"),
                isBottom = true,
                durationMs = 3500L,
                severity = AlertSeverity.ERROR
            )
        } finally {
            if (rawBytes != null && rawBytes !== pendingTotpImportBytes) {
                AesGcmCipher.wipe(rawBytes)
            }
        }
    }

    fun executeImportBackup(password: String) {
        if (activeBackupCryptoJob?.isActive == true) return
        val raw = _uiState.value.cryptoDialog.importRawPayload
        activeBackupCryptoJob = viewModelScope.launch {
            if (!exportPayloadMutex.tryLock()) return@launch
            try {
                _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = true)) }
                val pwdChars = password.toCharArray()
                try {
                    val res = withContext(Dispatchers.Default) {
                        BackupCryptoService.importBackupSmart(raw, pwdChars)
                    }
                    if (!_uiState.value.isAuthPassed) return@launch

                    val restoredPoolConfigs = res.poolTotpUris.mapNotNull { OtpAuthParser.parseOtpAuthUri(it) }
                    val (_, restoredPasskeyCount) = vaultRepo.restoreBackupAtomicallyDetailed(
                        res.notes,
                        restoredPoolConfigs,
                        res.passkeys
                    )
                    if (!_uiState.value.isAuthPassed) return@launch

                    // 备份恢复后剪枝 unlinkedPasskeyHistory，剔除已重新绑定或失效的脏映射
                    passkeyMutationMutex.withLock {
                        if (!_uiState.value.isAuthPassed) return@withLock
                        val currentPasskeysById = vaultRepo.passkeys.value.associateBy { it.credentialId }
                        val validNoteIds = vaultRepo.notes.value.map { it.id }.toHashSet()
                        prefsRepo.updateSettings { settings ->
                            val cleaned = settings.unlinkedPasskeyHistory.filter { (credId, targetEntryId) ->
                                val pk = currentPasskeysById[credId]
                                pk != null && pk.entryId == null && targetEntryId in validNoteIds
                            }
                            if (cleaned != settings.unlinkedPasskeyHistory) {
                                settings.copy(unlinkedPasskeyHistory = cleaned)
                            } else settings
                        }
                    }

                    if (res.quickTotpOrderKeys.isNotEmpty()) {
                        val existingOrder = _uiState.value.settings.totpQuickOrder
                        val mergedOrder = (existingOrder + res.quickTotpOrderKeys).distinct()
                        if (mergedOrder != existingOrder) {
                            updateSettings { it.copy(totpQuickOrder = mergedOrder) }
                        }
                    }

                    if (res.notes.isNotEmpty() || restoredPoolConfigs.isNotEmpty() || restoredPasskeyCount > 0) {
                        if (!hasCompletedFirstSetupCached) {
                            prefsRepo.markFirstSetupCompleted()
                            hasCompletedFirstSetupCached = true
                        }
                        if (res.notes.isNotEmpty() || restoredPasskeyCount > 0) {
                            hasActiveEntriesCached = true
                        }
                    }

                    val restoredPoolDtos = restoredPoolConfigs.mapIndexed { idx, cfg ->
                        com.jc.laclave.core.totp.ImportedTotpDto(
                            id = -(idx + 1L),
                            uri = OtpAuthParser.toCanonicalUri(cfg),
                            config = cfg,
                            importedAt = 0L
                        )
                    }
                    val totpCount = TotpExchangeService.buildUnifiedTotpEntries(res.notes, restoredPoolDtos).size

                    _uiState.update {
                        it.copy(
                            cryptoDialog = CryptoDialogState(),
                            hapticConfirmNonce = it.hapticConfirmNonce + 1,
                            showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                                isDefaultPin = it.isDefaultPin,
                                hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                                hasActiveEntries = hasActiveEntriesCached
                            )
                        )
                    }
                    val s = AppStringsRegistry.current
                    val toastMsg = when {
                        res.version == 1 -> s.toastRestoreV1Success(res.notes.size)
                        restoredPasskeyCount > 0 -> s.toastRestoreV2WithPasskeySuccess(
                            res.notes.size,
                            totpCount,
                            restoredPasskeyCount
                        )
                        else -> s.toastRestoreV2Success(res.notes.size, totpCount)
                    }
                    showAlert(toastMsg, isBottom = true, durationMs = 4500L, severity = AlertSeverity.SUCCESS)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = false)) }
                    showAlert(AppStringsRegistry.current.toastDecryptFailed(e.message ?: ""), isBottom = true, severity = AlertSeverity.ERROR)
                } finally {
                    AesGcmCipher.wipe(pwdChars)
                }
            } finally {
                exportPayloadMutex.unlock()
            }
        }
    }

    fun openThirdPartyImportDialog() {
        activeThirdPartyImportJob?.cancel()
        activeThirdPartyImportJob = null
        clearPendingThirdPartyImportStaging()
        _uiState.update {
            it.copy(
                thirdPartyImportDialog = ThirdPartyImportDialogState(
                    isOpen = true,
                    step = ThirdPartyImportDialogStep.SOURCE_PICKER,
                    selectedSource = com.jc.laclave.data.parser.ThirdPartyVaultSource.AUTO
                )
            )
        }
    }

    fun closeThirdPartyImportDialog() {
        activeThirdPartyImportJob?.cancel()
        activeThirdPartyImportJob = null
        clearPendingThirdPartyImportStaging()
        _uiState.update { it.copy(thirdPartyImportDialog = ThirdPartyImportDialogState()) }
    }

    fun backToThirdPartySourcePicker() {
        activeThirdPartyImportJob?.cancel()
        activeThirdPartyImportJob = null
        clearPendingThirdPartyImportStaging()
        _uiState.update {
            it.copy(
                thirdPartyImportDialog = it.thirdPartyImportDialog.copy(
                    isOpen = true,
                    step = ThirdPartyImportDialogStep.SOURCE_PICKER,
                    isProcessing = false,
                    previewResult = null
                )
            )
        }
    }

    fun selectThirdPartyImportSource(source: com.jc.laclave.data.parser.ThirdPartyVaultSource) {
        _uiState.update {
            it.copy(thirdPartyImportDialog = it.thirdPartyImportDialog.copy(selectedSource = source))
        }
    }

    fun handleThirdPartyImportUri(
        context: Context,
        uri: android.net.Uri,
        source: com.jc.laclave.data.parser.ThirdPartyVaultSource
    ) {
        val prevJob = activeThirdPartyImportJob
        prevJob?.cancel()
        activeThirdPartyImportJob = viewModelScope.launch {
            prevJob?.join()
            if (!thirdPartyImportMutex.tryLock()) return@launch
            try {
                _uiState.update {
                    it.copy(
                        thirdPartyImportDialog = it.thirdPartyImportDialog.copy(
                            isOpen = true,
                            selectedSource = source,
                            isProcessing = true
                        )
                    )
                }
                var bytes: ByteArray? = null
                try {
                    val maxAllowed = com.jc.laclave.data.parser.ThirdPartyVaultImportService.MAX_IMPORT_BYTES
                    bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            try {
                                while (true) {
                                    val remaining = (maxAllowed + 1) - total
                                    val read = input.read(buf, 0, minOf(buf.size, remaining))
                                    if (read <= 0) break
                                    total += read
                                    if (total > maxAllowed) {
                                        throw IllegalArgumentException(AppStringsRegistry.current.toastFileTooLarge("10MB"))
                                    }
                                    out.write(buf, 0, read)
                                }
                                out.toByteArray()
                            } finally {
                                AesGcmCipher.wipe(buf)
                            }
                        } ?: throw IllegalArgumentException(AppStringsRegistry.current.toastReadFileFailed)
                    }
                    if (!_uiState.value.isAuthPassed) return@launch
                    val existingNotes = _uiState.value.notes
                    val existingPasskeyIds = _uiState.value.passkeys.map { it.credentialId }.toHashSet()
                    val outcome = withContext(Dispatchers.Default) {
                        com.jc.laclave.data.parser.ThirdPartyVaultImportService.parseAndPrepare(
                            rawBytes = bytes!!,
                            existingNotes = existingNotes,
                            source = source,
                            existingPasskeyIds = existingPasskeyIds
                        )
                    }
                    if (!_uiState.value.isAuthPassed) return@launch

                    when (outcome) {
                        is com.jc.laclave.data.parser.ThirdPartyVaultImportOutcome.Success -> {
                            if (outcome.totalActionableCount == 0) {
                                clearPendingThirdPartyImportStaging()
                                _uiState.update {
                                    it.copy(thirdPartyImportDialog = it.thirdPartyImportDialog.copy(isProcessing = false))
                                }
                                val msg = AppStringsRegistry.current.toastThirdPartyEmptyOrSkipped(
                                    duplicateCount = outcome.duplicateCount,
                                    skippedNonLoginCount = outcome.skippedNonLoginCount
                                )
                                showAlert(msg, isBottom = true, durationMs = 4000L, severity = AlertSeverity.INFO)
                            } else {
                                // 明文账密与私钥严格仅暂存于 ViewModel 私有字段，UI State 仅持有脱敏计数与预览项
                                pendingThirdPartyNewNotes = outcome.newNotes
                                pendingThirdPartyEnrichedNotes = outcome.enrichedNotes
                                pendingThirdPartyPasskeys = outcome.passkeys
                                thirdPartyImportSessionId++
                                _uiState.update {
                                    it.copy(
                                        thirdPartyImportDialog = it.thirdPartyImportDialog.copy(
                                            isOpen = true,
                                            step = ThirdPartyImportDialogStep.PREVIEW,
                                            isProcessing = false,
                                            previewResult = outcome.sanitizedForUi()
                                        )
                                    )
                                }
                            }
                        }

                        is com.jc.laclave.data.parser.ThirdPartyVaultImportOutcome.UnsupportedEncrypted -> {
                            clearPendingThirdPartyImportStaging()
                            _uiState.update {
                                it.copy(thirdPartyImportDialog = it.thirdPartyImportDialog.copy(isProcessing = false))
                            }
                            showAlert(outcome.guideMessage, isBottom = true, durationMs = 5000L, severity = AlertSeverity.INFO)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    clearPendingThirdPartyImportStaging()
                    _uiState.update {
                        it.copy(thirdPartyImportDialog = it.thirdPartyImportDialog.copy(isProcessing = false))
                    }
                    showAlert(
                        AppStringsRegistry.current.toastThirdPartyParseFailed(e.message ?: "Unknown format"),
                        isBottom = true,
                        durationMs = 4000L,
                        severity = AlertSeverity.ERROR
                    )
                } finally {
                    AesGcmCipher.wipe(bytes)
                }
            } finally {
                thirdPartyImportMutex.unlock()
            }
        }
    }

    fun confirmThirdPartyImport() {
        if (activeThirdPartyImportJob?.isActive == true) return
        val preview = _uiState.value.thirdPartyImportDialog.previewResult ?: return
        val sessionSnapshot = thirdPartyImportSessionId
        val stagedNew = pendingThirdPartyNewNotes
        val stagedEnriched = pendingThirdPartyEnrichedNotes
        val stagedPasskeys = pendingThirdPartyPasskeys
        activeThirdPartyImportJob = viewModelScope.launch {
            if (!thirdPartyImportMutex.tryLock()) return@launch
            try {
                if (!_uiState.value.isAuthPassed || sessionSnapshot != thirdPartyImportSessionId) return@launch
                _uiState.update {
                    it.copy(thirdPartyImportDialog = it.thirdPartyImportDialog.copy(isProcessing = true))
                }
                try {
                    val toMerge = stagedNew + stagedEnriched
                    val resolvedRecords = stagedPasskeys.map { staged ->
                        staged.record.copy(entryId = staged.ownerNoteId)
                    }
                    val importedPasskeyCount = vaultRepo.importThirdPartyVaultAtomically(
                        importedNotes = toMerge,
                        passkeyRecords = resolvedRecords
                    )
                    if (!_uiState.value.isAuthPassed) return@launch

                    if (toMerge.isNotEmpty() || importedPasskeyCount > 0) {
                        if (!hasCompletedFirstSetupCached) {
                            prefsRepo.markFirstSetupCompleted()
                            hasCompletedFirstSetupCached = true
                        }
                        hasActiveEntriesCached = true
                    }
                    clearPendingThirdPartyImportStaging()
                    _uiState.update {
                        it.copy(
                            thirdPartyImportDialog = ThirdPartyImportDialogState(),
                            hapticConfirmNonce = if (toMerge.isNotEmpty() || importedPasskeyCount > 0) {
                                it.hapticConfirmNonce + 1
                            } else it.hapticConfirmNonce,
                            showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                                isDefaultPin = it.isDefaultPin,
                                hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                                hasActiveEntries = hasActiveEntriesCached
                            )
                        )
                    }
                    if (toMerge.isEmpty() && importedPasskeyCount == 0) {
                        val infoMsg = AppStringsRegistry.current.toastThirdPartyEmptyOrSkipped(
                            duplicateCount = preview.duplicateCount,
                            skippedNonLoginCount = preview.skippedNonLoginCount
                        )
                        showAlert(infoMsg, isBottom = true, durationMs = 4000L, severity = AlertSeverity.INFO)
                    } else {
                        val msg = AppStringsRegistry.current.toastThirdPartyImportSuccess(
                            newCount = stagedNew.size,
                            enrichedCount = stagedEnriched.size,
                            totpCount = preview.totpCount,
                            passkeyCount = importedPasskeyCount
                        )
                        showAlert(msg, isBottom = true, durationMs = 4500L, severity = AlertSeverity.SUCCESS)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (_uiState.value.isAuthPassed) {
                        _uiState.update {
                            it.copy(thirdPartyImportDialog = it.thirdPartyImportDialog.copy(isProcessing = false))
                        }
                        showAlert(
                            AppStringsRegistry.current.toastThirdPartySaveFailed(e.message ?: "Storage error"),
                            isBottom = true,
                            severity = AlertSeverity.ERROR
                        )
                    }
                }
            } finally {
                if (!_uiState.value.thirdPartyImportDialog.isOpen) {
                    clearPendingThirdPartyImportStaging()
                }
                thirdPartyImportMutex.unlock()
            }
        }
    }

    fun parseSmartConvert(rawText: String) {
        val uncat = AppStringsRegistry.current.uncategorized
        val existingColor = _uiState.value.notes.firstOrNull {
            it.category == uncat || it.category == "未分类"
        }?.color
        val result = SmartParagraphParser.parse(rawText, existingColor)
        if (result.notes.isEmpty()) {
            showAlert(AppStringsRegistry.current.toastSmartFormatInvalid, isBottom = false, severity = AlertSeverity.ERROR)
            return
        }
        _uiState.update {
            it.copy(
                cryptoDialog = it.cryptoDialog.copy(
                    mode = CryptoDialogMode.SMART_CONVERT_CONFIRM,
                    parsedSmartNotes = result.notes,
                    smartMergedDuplicateCount = result.mergedDuplicateCount
                )
            )
        }
    }

    fun confirmSmartConvertAppend() {
        val parsed = _uiState.value.cryptoDialog.parsedSmartNotes
        viewModelScope.launch {
            if (!exportPayloadMutex.tryLock()) return@launch
            _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = true)) }
            try {
                vaultRepo.mergeImportedNotes(parsed)
                if (parsed.isNotEmpty()) {
                    if (!hasCompletedFirstSetupCached) {
                        prefsRepo.markFirstSetupCompleted()
                        hasCompletedFirstSetupCached = true
                    }
                    hasActiveEntriesCached = true
                }
                _uiState.update {
                    it.copy(
                        cryptoDialog = CryptoDialogState(),
                        hapticConfirmNonce = it.hapticConfirmNonce + 1,
                        showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                            isDefaultPin = it.isDefaultPin,
                            hasCompletedFirstSetup = hasCompletedFirstSetupCached,
                            hasActiveEntries = hasActiveEntriesCached
                        )
                    )
                }
                showAlert(AppStringsRegistry.current.toastSmartImportSuccess(parsed.size), isBottom = false, severity = AlertSeverity.SUCCESS)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = false)) }
            } finally {
                exportPayloadMutex.unlock()
            }
        }
    }

    fun setShowAboutDialog(show: Boolean) = _uiState.update { it.copy(showAboutDialog = show) }

    fun setShowAutofillGuideDialog(show: Boolean) = _uiState.update { it.copy(showAutofillGuideDialog = show) }

    fun setShowTotpManagementDialog(show: Boolean) = _uiState.update { it.copy(showTotpManagementDialog = show) }

    private var isTotpMutating = false
    private var lastHotpIncrementElapsedMs = 0L

    fun incrementHotpCounter(fingerprint: String) {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (isTotpMutating || nowElapsed - lastHotpIncrementElapsedMs < 500L) return
        lastHotpIncrementElapsedMs = nowElapsed
        isTotpMutating = true
        viewModelScope.launch {
            try {
                val nextCounterFromDb = vaultRepo.incrementHotpCounter(fingerprint)
                _uiState.update { st ->
                    val advanceIfMatch = { raw: String? ->
                        val parsed = raw?.takeIf { it.isNotBlank() }?.let { OtpAuthParser.parseOtpAuthUri(it) }
                        if (parsed != null && parsed.isHotp && TotpExchangeService.secretFingerprint(parsed) == fingerprint) {
                            val target = nextCounterFromDb
                                ?: if (parsed.counter < Long.MAX_VALUE) parsed.counter + 1L else parsed.counter
                            OtpAuthParser.toCanonicalUri(parsed.copy(counter = target))
                        } else {
                            raw
                        }
                    }
                    val nextEditorTotp = advanceIfMatch(st.editorTotpUri)
                    val nextDraftTotp = advanceIfMatch(st.editorDraft?.totpUri)
                    val nextConfigTotp = advanceIfMatch(st.totpConfigDraftUri)
                    st.copy(
                        editorTotpUri = nextEditorTotp,
                        editorDraft = st.editorDraft?.copy(totpUri = nextDraftTotp),
                        totpConfigDraftUri = nextConfigTotp
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 锁屏临界点或存储异常时不闪退
            } finally {
                isTotpMutating = false
            }
        }
    }

    fun deleteManagedTotp(fingerprint: String, orderKey: String) {
        if (isTotpMutating) return
        isTotpMutating = true
        viewModelScope.launch {
            try {
                val deleted = vaultRepo.deleteTotpByFingerprint(fingerprint)
                if (deleted) {
                    updateSettings { s ->
                        s.copy(totpQuickOrder = s.totpQuickOrder.filterNot { it == orderKey })
                    }
                    _uiState.update { st ->
                        val matchesDeleted = { raw: String? ->
                            raw?.takeIf { it.isNotBlank() }
                                ?.let { OtpAuthParser.parseOtpAuthUri(it) }
                                ?.let { TotpExchangeService.secretFingerprint(it) == fingerprint } == true
                        }
                        val clearEditor = matchesDeleted(st.editorTotpUri)
                        val clearDraft = matchesDeleted(st.totpConfigDraftUri)
                        st.copy(
                            editorTotpUri = if (clearEditor) null else st.editorTotpUri,
                            editorPoolTotpId = if (clearEditor) null else st.editorPoolTotpId,
                            editorDraft = if (clearEditor) st.editorDraft?.copy(totpUri = null, selectedPoolTotpId = null) else st.editorDraft,
                            totpConfigDraftUri = if (clearDraft) null else st.totpConfigDraftUri,
                            totpConfigDraftPoolId = if (clearDraft) null else st.totpConfigDraftPoolId,
                            hapticConfirmNonce = st.hapticConfirmNonce + 1
                        )
                    }
                    showAlert(AppStringsRegistry.current.toastTotpDeleted, isBottom = false, severity = AlertSeverity.SUCCESS)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 锁屏临界点或存储异常时不闪退
            } finally {
                isTotpMutating = false
            }
        }
    }

    fun clearAllManagedTotps() {
        if (isTotpMutating) return
        isTotpMutating = true
        viewModelScope.launch {
            try {
                val clearedCount = vaultRepo.clearAllTotps()
                if (clearedCount > 0) {
                    updateSettings { it.copy(totpQuickOrder = emptyList()) }
                    _uiState.update { st ->
                        st.copy(
                            editorTotpUri = null,
                            editorPoolTotpId = null,
                            editorDraft = st.editorDraft?.copy(totpUri = null, selectedPoolTotpId = null),
                            totpConfigDraftUri = null,
                            totpConfigDraftPoolId = null,
                            hasTotpConfigDraft = false,
                            hapticConfirmNonce = st.hapticConfirmNonce + 1
                        )
                    }
                    showAlert(AppStringsRegistry.current.toastTotpClearedAll, isBottom = false, severity = AlertSeverity.SUCCESS)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 锁屏临界点或存储异常时不闪退
            } finally {
                isTotpMutating = false
            }
        }
    }

    fun updateVaultSortMode(mode: String) {
        val clean = when (mode) {
            "title_az" -> "title_az"
            "created_desc" -> "created_desc"
            else -> "created_asc"
        }
        updateSettings { it.copy(vaultSortMode = clean) }
    }

    fun updateTotpQuickOrder(orderKeys: List<String>) {
        val clean = orderKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        updateSettings { it.copy(totpQuickOrder = clean) }
    }

    fun setShowColorReassignConfirm(show: Boolean) = _uiState.update { it.copy(showColorReassignConfirm = show) }

    // ── 开放格式离线导出（强制二次重认证 + 单次限时授权 + SAF 零临时文件直写） ──

    fun openOpenFormatExportDialog() {
        val state = _uiState.value
        if (!state.isAuthPassed) return
        if (state.notes.isEmpty()) {
            showAlert(AppStringsRegistry.current.toastNoExportableAccounts, isBottom = false, severity = AlertSeverity.INFO)
            return
        }
        _uiState.update { it.copy(showOpenFormatExportDialog = true) }
    }

    fun closeOpenFormatExportDialog() {
        if (_uiState.value.isOpenFormatExportProcessing) return
        _uiState.update { it.copy(showOpenFormatExportDialog = false) }
    }

    fun requestOpenFormatExportAuth(
        format: OpenVaultExportFormat,
        onRequestBiometricReauth: () -> Unit
    ) {
        val state = _uiState.value
        if (!state.isAuthPassed || state.isOpenFormatExportProcessing) return
        if (state.notes.isEmpty()) {
            _uiState.update { it.copy(showOpenFormatExportDialog = false) }
            showAlert(AppStringsRegistry.current.toastNoExportableAccounts, isBottom = false, severity = AlertSeverity.INFO)
            return
        }
        pendingOpenExportFormat = format
        openExportAuthGrant = null
        _uiState.update { it.copy(showOpenFormatExportDialog = false) }
        if (state.settings.bioEnabled && !state.isLockedOut) {
            onRequestBiometricReauth()
        } else {
            openPinDialog(PinModalMode.VERIFY_OPEN_EXPORT)
        }
    }

    fun onOpenExportBiometricSucceeded() {
        val state = _uiState.value
        if (!state.isAuthPassed || state.isLockedOut) {
            cancelPendingOpenFormatExport()
            return
        }
        issueOpenExportGrantAndLaunchSaf()
    }

    fun cancelPendingOpenFormatExport() {
        pendingOpenExportFormat = null
        openExportAuthGrant = null
    }

    private fun issueOpenExportGrantAndLaunchSaf() {
        val format = pendingOpenExportFormat ?: return
        pendingOpenExportFormat = null
        val state = _uiState.value
        if (!state.isAuthPassed) return
        val notesSnapshot = state.notes.toList()
        if (notesSnapshot.isEmpty()) {
            showAlert(AppStringsRegistry.current.toastNoExportableAccounts, isBottom = false, severity = AlertSeverity.INFO)
            return
        }
        if (!openExportMutex.tryLock()) return

        val suggestedName = OpenFormatVaultExportService.buildSuggestedFileName(format)
        val appCtx = getApplication<Application>().applicationContext
        _uiState.update { it.copy(isOpenFormatExportProcessing = true) }
        activeOpenExportJob = viewModelScope.launch {
            var directSaved = false
            try {
                directSaved = withContext(Dispatchers.IO) {
                    withContext(NonCancellable) {
                        PublicBackupStorage.saveOpenExportToDocuments(
                            context = appCtx,
                            fileName = suggestedName,
                            mimeType = format.mimeType
                        ) { os ->
                            OpenFormatVaultExportService.writeToStream(
                                outputStream = os,
                                format = format,
                                notes = notesSnapshot
                            )
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        isOpenFormatExportProcessing = false,
                        hapticConfirmNonce = if (directSaved) it.hapticConfirmNonce + 1 else it.hapticConfirmNonce
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(isOpenFormatExportProcessing = false) }
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isOpenFormatExportProcessing = false) }
            } finally {
                activeOpenExportJob = null
                if (openExportMutex.isLocked) openExportMutex.unlock()
            }

            if (directSaved) {
                showAlert(AppStringsRegistry.current.toastOpenExportDocsSuccess(notesSnapshot.size), isBottom = true, durationMs = 6000L, severity = AlertSeverity.SUCCESS)
            } else if (_uiState.value.isAuthPassed) {
                // 公共目录直写受限时降级至系统 SAF 手动选择保存位置兜底
                val expiresAt = SystemClock.elapsedRealtime() + 90_000L
                openExportAuthGrant = OpenExportAuthGrant(format = format, expiresAtElapsedMs = expiresAt)
                val launcher = onRequestCreateOpenExportFile
                if (launcher == null) {
                    openExportAuthGrant = null
                    showAlert(AppStringsRegistry.current.toastExportNotReady, isBottom = true, severity = AlertSeverity.ERROR)
                } else {
                    launcher(format, suggestedName)
                }
            }
        }
    }

    fun executeOpenFormatExportToUri(
        context: Context,
        uri: android.net.Uri?,
        expectedFormat: OpenVaultExportFormat
    ) {
        val grant = openExportAuthGrant
        openExportAuthGrant = null
        if (uri == null) return

        val appCtx = context.applicationContext
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!_uiState.value.isAuthPassed ||
            grant == null ||
            grant.format != expectedFormat ||
            nowElapsed > grant.expiresAtElapsedMs
        ) {
            deleteDocumentQuietly(appCtx, uri)
            showAlert(AppStringsRegistry.current.toastOpenExportAuthExpired, isBottom = true, severity = AlertSeverity.ERROR)
            return
        }

        if (!openExportMutex.tryLock()) {
            deleteDocumentQuietly(appCtx, uri)
            return
        }

        val notesSnapshot = _uiState.value.notes.toList()
        if (notesSnapshot.isEmpty()) {
            openExportMutex.unlock()
            deleteDocumentQuietly(appCtx, uri)
            showAlert(AppStringsRegistry.current.toastNoExportableAccounts, isBottom = true, severity = AlertSeverity.INFO)
            return
        }

        _uiState.update { it.copy(isOpenFormatExportProcessing = true) }
        activeOpenExportJob = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val stream = openTruncatingOutputStream(appCtx, uri)
                        ?: throw java.io.IOException("无法打开目标文件输出流")
                    withContext(NonCancellable) {
                        stream.use { os ->
                            OpenFormatVaultExportService.writeToStream(
                                outputStream = os,
                                format = expectedFormat,
                                notes = notesSnapshot
                            )
                            os.flush()
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        isOpenFormatExportProcessing = false,
                        hapticConfirmNonce = it.hapticConfirmNonce + 1
                    )
                }
                showAlert(AppStringsRegistry.current.toastOpenExportCustomSuccess(notesSnapshot.size), isBottom = false, severity = AlertSeverity.SUCCESS)
            } catch (e: kotlinx.coroutines.CancellationException) {
                deleteDocumentQuietly(appCtx, uri)
                _uiState.update { it.copy(isOpenFormatExportProcessing = false) }
                throw e
            } catch (e: Exception) {
                deleteDocumentQuietly(appCtx, uri)
                _uiState.update { it.copy(isOpenFormatExportProcessing = false) }
                showAlert(AppStringsRegistry.current.toastExportFailed(e.message ?: "I/O"), isBottom = true, severity = AlertSeverity.ERROR)
            } finally {
                activeOpenExportJob = null
                if (openExportMutex.isLocked) openExportMutex.unlock()
            }
        }
    }

    private fun openTruncatingOutputStream(context: Context, uri: android.net.Uri): java.io.OutputStream? {
        return try {
            context.contentResolver.openOutputStream(uri, "wt")
        } catch (_: IllegalArgumentException) {
            context.contentResolver.openOutputStream(uri, "w")
        } catch (_: UnsupportedOperationException) {
            context.contentResolver.openOutputStream(uri, "w")
        }
    }

    private fun deleteDocumentQuietly(context: Context, uri: android.net.Uri) {
        runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }
    }

    fun setShowBioDisableConfirm(show: Boolean) = _uiState.update { it.copy(showBioDisableConfirm = show) }

    fun confirmDisableBiometric() {
        _uiState.update { it.copy(showBioDisableConfirm = false) }
        updateSettings { it.copy(bioEnabled = false) }
        showAlert(AppStringsRegistry.current.toastBioDisabled, isBottom = true, severity = AlertSeverity.SUCCESS)
    }

    fun copySensitive(
        context: Context,
        text: String,
        alertMessage: String,
        markSensitive: Boolean = true,
        ttlMs: Long = SecureClipboardManager.CLIPBOARD_CLEAR_DELAY_MS
    ) {
        val copied = SecureClipboardManager.copySensitive(context, text, markSensitive = markSensitive, ttlMs = ttlMs)
        if (copied) {
            _uiState.update { it.copy(hapticTickNonce = it.hapticTickNonce + 1) }
            showAlert(alertMessage, isBottom = false, severity = AlertSeverity.SUCCESS)
        }
    }

    fun showAlert(
        message: String,
        isBottom: Boolean = false,
        durationMs: Long = 2000L,
        severity: AlertSeverity = AlertSeverity.INFO
    ) {
        _uiState.update { it.copy(alertBanner = AlertBannerState(message, isBottom, severity)) }
        alertJob?.cancel()
        alertJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(alertBanner = null) }
        }
    }
}

