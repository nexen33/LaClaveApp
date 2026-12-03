package com.jc.laclave.ui.state

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.KeystoreEnvelopeManager
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.PinAuthEngine
import com.jc.laclave.core.migration.LegacyV1ToRoomMigrator
import com.jc.laclave.core.security.AutoLockCoordinator
import com.jc.laclave.core.security.LockoutStateMachine
import com.jc.laclave.core.security.SecureClipboardManager
import com.jc.laclave.data.backup.BackupCryptoService
import com.jc.laclave.data.backup.PublicBackupStorage
import com.jc.laclave.data.db.LaClaveDatabase
import com.jc.laclave.data.parser.SmartParagraphParser
import com.jc.laclave.data.prefs.AppPreferencesRepo
import com.jc.laclave.data.prefs.AppSettings
import com.jc.laclave.data.vault.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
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

@OptIn(FlowPreview::class)
class LaClaveViewModel(application: Application) : AndroidViewModel(application) {

    private val db = LaClaveDatabase.getInstance(application)
    private val prefsRepo = AppPreferencesRepo(application)
    private val vaultRepo = VaultRepository(db.vaultDao())
    private val pinVerifyMutex = Mutex()
    private val exportPayloadMutex = Mutex()

    private var alertJob: Job? = null
    private var lockoutTickJob: Job? = null
    private var pendingExportContent: String? = null

    var onRequestAppExit: (() -> Unit)? = null

    val autoLock = AutoLockCoordinator(
        scope = viewModelScope,
        onLock = { auto -> lockApp(auto) },
        onAutoExit = { onRequestAppExit?.invoke() }
    )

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
                showAlert("安全密码库加载失败，请使用离线备份恢复", isBottom = true)
            }
            refreshLockoutStatus()
            val isDefault = prefsRepo.getPinAuth() == null
            _uiState.update { it.copy(isMigrationReady = true, isDefaultPin = isDefault) }
        }

        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }

        viewModelScope.launch {
            vaultRepo.notes.collect { notes ->
                _uiState.update { it.copy(notes = notes) }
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

    private suspend fun refreshLockoutStatus() {
        val state = prefsRepo.getLockoutState()
        val status = LockoutStateMachine.checkIsLocked(state)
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
                val status = LockoutStateMachine.checkIsLocked(prefsRepo.getLockoutState())
                _uiState.update {
                    it.copy(isLockedOut = status.isLocked, lockoutRemainingSeconds = status.remainingSeconds)
                }
                if (!status.isLocked) break
            }
        }
    }

    fun onBiometricAuthenticated() {
        viewModelScope.launch {
            val status = LockoutStateMachine.checkIsLocked(prefsRepo.getLockoutState())
            if (status.isLocked) {
                showAlert("系统安全锁定中，请等待 ${status.remainingSeconds} 秒！", isBottom = true)
                openPinDialog(PinModalMode.VERIFY_LAUNCH)
                return@launch
            }
            unlockVaultAndEnter()
        }
    }

    private suspend fun unlockVaultAndEnter(prefetchedWrap: com.jc.laclave.core.crypto.KeyWrapInfoDto? = null) {
        val wrap = prefetchedWrap ?: prefsRepo.getKeyWrap()
        if (wrap == null) {
            showAlert("安全密钥缺失，请使用备份恢复", isBottom = true)
            return
        }
        var dek: ByteArray? = null
        try {
            dek = withContext(Dispatchers.IO) {
                KeystoreEnvelopeManager.unwrapDek(wrap.wrappedDek, wrap.wrapIv)
            }
            vaultRepo.unlockWithDek(dek)
            val newDrawer = _uiState.value.isEditorOpen && _uiState.value.editingNoteId == null
            _uiState.update {
                it.copy(isAuthPassed = true, isAutoLocked = false, pinDialog = PinDialogState())
            }
            autoLock.onUnlocked(newDrawer)
        } catch (_: Exception) {
            showAlert("无法解密本地密码库，请使用离线备份恢复", isBottom = true)
        } finally {
            AesGcmCipher.wipe(dek)
        }
    }

    fun submitPinInput(rawPin: String) {
        viewModelScope.launch {
            pinVerifyMutex.withLock {
                val dlg = _uiState.value.pinDialog
                val snapshot = prefsRepo.getPinVerifySnapshot()
                val status = LockoutStateMachine.checkIsLocked(snapshot.lockout)
                if (status.isLocked) {
                    showAlert("连续错误过多，系统已锁定 ${status.remainingSeconds} 秒！", isBottom = true)
                    return@withLock
                }

                when (dlg.mode) {
                    PinModalMode.VERIFY_LAUNCH, PinModalMode.CHANGE_OLD, PinModalMode.FORCE_CHANGE_OLD -> {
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
                            _uiState.update {
                                it.copy(
                                    isLockedOut = false,
                                    lockoutRemainingSeconds = 0,
                                    pinDialog = it.pinDialog.copy(isVerifying = false, isVerifiedSuccess = true)
                                )
                            }
                            viewModelScope.launch { prefsRepo.saveLockoutState(LockoutStateMachine.recordSuccess()) }
                            when (dlg.mode) {
                                PinModalMode.VERIFY_LAUNCH -> unlockVaultAndEnter(prefetchedWrap)
                                PinModalMode.CHANGE_OLD -> _uiState.update {
                                    it.copy(pinDialog = dlg.copy(mode = PinModalMode.CHANGE_NEW, isVerifying = false, isVerifiedSuccess = false))
                                }
                                PinModalMode.FORCE_CHANGE_OLD -> _uiState.update {
                                    it.copy(pinDialog = dlg.copy(mode = PinModalMode.FORCE_CHANGE_NEW, isVerifying = false, isVerifiedSuccess = false))
                                }
                                else -> Unit
                            }
                        } else {
                            val (nextState, nextStatus) = LockoutStateMachine.recordFailedAttempt(snapshot.lockout)
                            _uiState.update {
                                it.copy(
                                    isLockedOut = nextStatus.isLocked,
                                    lockoutRemainingSeconds = nextStatus.remainingSeconds,
                                    pinDialog = it.pinDialog.copy(
                                        isVerifying = false,
                                        errorNonce = it.pinDialog.errorNonce + 1
                                    )
                                )
                            }
                            viewModelScope.launch { prefsRepo.saveLockoutState(nextState) }
                            if (nextStatus.isLocked) {
                                startLockoutTicker()
                                showAlert("连续错误过多，系统已锁定 ${nextStatus.remainingSeconds} 秒！", isBottom = true)
                            } else {
                                val base = if (dlg.mode == PinModalMode.VERIFY_LAUNCH) "密码错误！" else "原密码错误！"
                                val msg = when {
                                    nextState.failedAttempts < 5 && (5 - nextState.failedAttempts) <= 2 ->
                                        "密码错误！还可尝试 ${5 - nextState.failedAttempts} 次将锁定 1 分钟"
                                    nextState.failedAttempts in 5..9 ->
                                        "密码错误！还可尝试 ${10 - nextState.failedAttempts} 次将锁定 3 分钟"
                                    else -> base
                                }
                                showAlert(msg, isBottom = false)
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
                                val newLen = dlg.targetLength
                                if (newLen != null) {
                                    prefsRepo.updateSettings { it.copy(pinLength = newLen) }
                                }
                                _uiState.update { it.copy(pinDialog = PinDialogState(), isDefaultPin = false) }
                                showAlert(if (newLen != null) "标准与密码均已更新！" else "密码修改成功！", isBottom = false)
                            } finally {
                                AesGcmCipher.wipe(chars)
                            }
                        } else {
                            showAlert("两次不一致，请重试", isBottom = false)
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
        autoLock.onLockedCleanup()
        viewModelScope.launch { vaultRepo.lockAndWipeMemory() }
        _uiState.update {
            it.copy(
                isAuthPassed = false,
                isAutoLocked = isAutoLocked,
                visiblePasswordIds = emptySet(),
                expandedHomeCardId = null,
                expandedVaultCardIds = emptySet(),
                isEditorOpen = false,
                editingNoteId = null,
                deleteConfirmNoteId = null,
                quickMoveNoteId = null,
                editingCategoryName = null,
                showAboutDialog = false,
                showColorReassignConfirm = false,
                showBioDisableConfirm = false,
                pinDialog = PinDialogState(),
                cryptoDialog = CryptoDialogState()
            )
        }
    }

    fun onUserActivity() {
        val st = _uiState.value
        autoLock.onUserActivity(st.isAuthPassed, st.isEditorOpen && st.editingNoteId == null)
    }

    fun selectTab(tab: MainTab) {
        _uiState.update {
            it.copy(activeTab = tab, expandedHomeCardId = null, isEditorOpen = false, editingNoteId = null)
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
        _uiState.update { it.copy(isEditorOpen = true, editingNoteId = noteId) }
        autoLock.onSceneChanged(_uiState.value.isAuthPassed, noteId == null)
    }

    fun closeEditor() {
        _uiState.update { it.copy(isEditorOpen = false, editingNoteId = null) }
        autoLock.onSceneChanged(_uiState.value.isAuthPassed, false)
    }

    fun saveNote(note: PassNoteDto) {
        viewModelScope.launch {
            vaultRepo.upsertNote(note)
            _uiState.update { it.copy(isEditorOpen = false, editingNoteId = null) }
            autoLock.onSceneChanged(_uiState.value.isAuthPassed, false)
            showAlert("已保存", isBottom = true)
        }
    }

    fun requestDeleteNote(id: Long?) {
        _uiState.update { it.copy(deleteConfirmNoteId = id) }
    }

    fun confirmDeleteNote() {
        val id = _uiState.value.deleteConfirmNoteId ?: return
        viewModelScope.launch {
            vaultRepo.deleteNote(id)
            _uiState.update {
                it.copy(deleteConfirmNoteId = null, isEditorOpen = false, editingNoteId = null)
            }
            autoLock.onSceneChanged(_uiState.value.isAuthPassed, false)
            showAlert("账号已删除", isBottom = true)
        }
    }

    fun openQuickMoveCategory(noteId: Long?) = _uiState.update { it.copy(quickMoveNoteId = noteId) }

    fun moveNoteToCategory(noteId: Long, targetCategory: String, colorHex: String) {
        val note = _uiState.value.notes.find { it.id == noteId } ?: return
        viewModelScope.launch {
            vaultRepo.upsertNote(note.copy(category = targetCategory, color = colorHex))
            _uiState.update { it.copy(quickMoveNoteId = null) }
            showAlert("已移至 $targetCategory", isBottom = true)
        }
    }

    fun openEditCategory(catName: String?) = _uiState.update { it.copy(editingCategoryName = catName) }

    fun saveCategoryEdit(oldName: String, newName: String, colorHex: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) {
            showAlert("分类名称不能为空", isBottom = false)
            return
        }
        viewModelScope.launch {
            vaultRepo.renameCategory(oldName, clean, colorHex)
            _uiState.update { state ->
                state.copy(
                    editingCategoryName = null,
                    selectedVaultCategory = if (state.selectedVaultCategory == oldName) clean else state.selectedVaultCategory
                )
            }
            showAlert("分类已更新", isBottom = false)
        }
    }

    fun reassignCategoryColors() {
        viewModelScope.launch {
            vaultRepo.reassignCategoryColors()
            showAlert("颜色已全部随机重分配！", isBottom = false)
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

    fun closePinDialog() = _uiState.update { it.copy(pinDialog = PinDialogState()) }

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
            showAlert("读取文件失败", isBottom = true)
            return
        }
        viewModelScope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    PublicBackupStorage.readBackupText(context, android.net.Uri.parse(uriStr))
                }
                openCryptoDialog(CryptoDialogMode.IMPORT, raw)
            } catch (_: Exception) {
                showAlert("读取文件失败", isBottom = true)
            }
        }
    }

    fun exportBackupToDocuments(
        context: Context,
        password: String,
        onFallbackCreateFile: (suggestedName: String) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = true)) }
            val pwdChars = password.toCharArray()
            try {
                val payload = withContext(Dispatchers.Default) {
                    BackupCryptoService.exportModernBackup(_uiState.value.notes, pwdChars)
                }
                val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                val fileName = "LaClave_$today.laclave"
                val savedDirect = withContext(Dispatchers.IO) {
                    PublicBackupStorage.saveBackupToDocuments(context, fileName, payload)
                }
                if (savedDirect) {
                    _uiState.update { it.copy(cryptoDialog = CryptoDialogState()) }
                    showAlert("已加密导出至 Documents/LaClave 🔒", isBottom = true, durationMs = 6000L)
                } else {
                    exportPayloadMutex.withLock { pendingExportContent = payload }
                    autoLock.isSystemIntentActive = true
                    onFallbackCreateFile(fileName)
                }
            } catch (e: Exception) {
                showAlert("导出失败: ${e.message ?: "加密异常"}", isBottom = true)
                _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = false)) }
            } finally {
                AesGcmCipher.wipe(pwdChars)
            }
        }
    }

    fun consumePendingExportPayload(): String? {
        val data = pendingExportContent
        pendingExportContent = null
        return data
    }

    fun finishExportResult(success: Boolean, errorMsg: String? = null) {
        _uiState.update { it.copy(cryptoDialog = CryptoDialogState()) }
        if (success) showAlert("已加密导出至自选路径 🔒", isBottom = true, durationMs = 4500L)
        else if (errorMsg != null) showAlert(errorMsg, isBottom = true)
    }

    fun executeImportBackup(password: String) {
        val raw = _uiState.value.cryptoDialog.importRawPayload
        viewModelScope.launch {
            _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = true)) }
            val pwdChars = password.toCharArray()
            try {
                val res = withContext(Dispatchers.Default) {
                    BackupCryptoService.importBackupSmart(raw, pwdChars)
                }
                vaultRepo.mergeImportedNotes(res.notes)
                val label = if (res.version == 1) "旧版格式" else "V2安全格式"
                _uiState.update { it.copy(cryptoDialog = CryptoDialogState()) }
                showAlert("成功恢复 ${res.notes.size} 条账号 🔓 ($label)", isBottom = true)
            } catch (e: Exception) {
                _uiState.update { it.copy(cryptoDialog = it.cryptoDialog.copy(isProcessing = false)) }
                showAlert("❌ ${e.message ?: "解密失败：密钥错误或文件损坏"}", isBottom = true)
            } finally {
                AesGcmCipher.wipe(pwdChars)
            }
        }
    }

    fun parseSmartConvert(rawText: String) {
        val existingColor = _uiState.value.notes.firstOrNull { it.category == "未分类" }?.color
        val parsed = SmartParagraphParser.parse(rawText, existingColor)
        if (parsed.isEmpty()) {
            showAlert("未识别到有效格式", isBottom = false)
            return
        }
        _uiState.update {
            it.copy(
                cryptoDialog = it.cryptoDialog.copy(
                    mode = CryptoDialogMode.SMART_CONVERT_CONFIRM,
                    parsedSmartNotes = parsed
                )
            )
        }
    }

    fun confirmSmartConvertAppend() {
        val parsed = _uiState.value.cryptoDialog.parsedSmartNotes
        viewModelScope.launch {
            vaultRepo.mergeImportedNotes(parsed)
            _uiState.update { it.copy(cryptoDialog = CryptoDialogState()) }
            showAlert("成功导入 ${parsed.size} 条记录！", isBottom = false)
        }
    }

    fun setShowAboutDialog(show: Boolean) = _uiState.update { it.copy(showAboutDialog = show) }

    fun setShowColorReassignConfirm(show: Boolean) = _uiState.update { it.copy(showColorReassignConfirm = show) }

    fun setShowBioDisableConfirm(show: Boolean) = _uiState.update { it.copy(showBioDisableConfirm = show) }

    fun confirmDisableBiometric() {
        _uiState.update { it.copy(showBioDisableConfirm = false) }
        updateSettings { it.copy(bioEnabled = false) }
        showAlert("生物识别已关闭", isBottom = true)
    }

    fun copySensitive(context: Context, text: String, alertMessage: String) {
        SecureClipboardManager.copySensitive(context, text)
        showAlert(alertMessage, isBottom = false)
    }

    fun showAlert(message: String, isBottom: Boolean = false, durationMs: Long = 2000L) {
        val severity = when {
            listOf("失败", "错误", "占用", "绑定", "拒绝", "不能", "最多", "为空").any { message.contains(it) } -> AlertSeverity.ERROR
            listOf("已", "成功", "恢复").any { message.contains(it) } -> AlertSeverity.SUCCESS
            else -> AlertSeverity.INFO
        }
        _uiState.update { it.copy(alertBanner = AlertBannerState(message, isBottom, severity)) }
        alertJob?.cancel()
        alertJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(alertBanner = null) }
        }
    }
}

