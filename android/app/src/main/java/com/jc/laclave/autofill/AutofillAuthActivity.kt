package com.jc.laclave.autofill

import android.app.Activity
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.jc.laclave.core.autofill.AssistStructureParser
import com.jc.laclave.core.autofill.AutofillMatchResult
import com.jc.laclave.core.autofill.ParsedAutofillForm
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.security.SecureClipboardManager
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpGenerator
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.components.FloatingAlertBanner
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.AppStringsRegistry
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.theme.LaClaveTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 自动填充透明认证与轻量选择 Activity（继承 TransparentVaultAuthActivity 复用安全认证骨架）：
 * - 单条精确/主域命中直接回填 Dataset；多命中、未命中或 HTTP 降级弹出底部选择器
 */
@RequiresApi(Build.VERSION_CODES.O)
class AutofillAuthActivity : TransparentVaultAuthActivity() {

    companion object {
        const val EXTRA_SAVE_TOKEN = "com.jc.laclave.autofill.EXTRA_SAVE_TOKEN"
        const val EXTRA_MASKED_SKIP_TIP = "com.jc.laclave.autofill.EXTRA_MASKED_SKIP_TIP"
    }

    private var parsedForm: ParsedAutofillForm? = null
    private var saveToken: String? = null
    private var isSaveMode by mutableStateOf(false)
    private var saveTarget by mutableStateOf<ParsedAutofillTarget?>(null)
    private var saveDecision by mutableStateOf<AutofillSaveDecision?>(null)
    private var saveTitleInput by mutableStateOf("")
    private var saveAccountInput by mutableStateOf("")
    private var savePasswordLength by mutableStateOf(0)
    private var saveShowPassword by mutableStateOf(false)
    private var savePasswordPreview by mutableStateOf("")
    private var saveRequiresManualPassword by mutableStateOf(false)
    private var saveManualPasswordInput by mutableStateOf("")

    private var callingAppLabel: String? = null
    private var isTotpOnlyMode by mutableStateOf(false)

    private var trustedMatches by mutableStateOf<List<AutofillMatchResult>>(emptyList())
    private var unverifiedSuggestions by mutableStateOf<List<PassNoteDto>>(emptyList())
    private var allNotes by mutableStateOf<List<PassNoteDto>>(emptyList())
    private var searchQuery by mutableStateOf("")
    private var rememberBinding by mutableStateOf(true)
    private var requiresHttpWarning by mutableStateOf(false)
    private var isSubmitting by mutableStateOf(false)

    override fun biometricSubtitle(): String = when {
        isSaveMode -> AppStringsRegistry.current.afBioSubSave
        isTotpOnlyMode -> AppStringsRegistry.current.afBioSubTotp
        else -> AppStringsRegistry.current.afBioSubFill
    }

    override fun hasSensitiveUiContentVisible(): Boolean =
        isAuthPassed && isSaveMode && saveShowPassword &&
            (if (saveRequiresManualPassword) saveManualPasswordInput.isNotEmpty() else savePasswordLength > 0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        isTotpOnlyMode = intent.getBooleanExtra(LaClaveAutofillService.EXTRA_TOTP_ONLY, false) ||
            intent.action == LaClaveAutofillService.ACTION_FILL_TOTP
        val isMaskedSkipTip = intent.getBooleanExtra(EXTRA_MASKED_SKIP_TIP, false)
        saveToken = intent.getStringExtra(EXTRA_SAVE_TOKEN)
        val incomingToken = saveToken
        val pendingStructure: AssistStructure?
        if (isMaskedSkipTip) {
            pendingStructure = null
        } else if (incomingToken != null) {
            val staged = PendingAutofillSaveStore.peek(incomingToken)
            if (staged == null) {
                cancelAndFinish()
                return
            }
            isSaveMode = true
            saveTarget = staged.target
            callingAppLabel = staged.callingAppLabel
            savePasswordLength = staged.passwordChars.size
            pendingStructure = null
        } else {
            val structure = IntentCompat.getParcelableExtra(
                intent,
                AutofillManager.EXTRA_ASSIST_STRUCTURE,
                AssistStructure::class.java
            )
            if (structure == null) {
                cancelAndFinish()
                return
            }
            pendingStructure = structure
        }

        lifecycleScope.launch {
            if (isMaskedSkipTip) {
                settings = app.prefsRepo.getSettingsSnapshot()
                AppStringsRegistry.update(applicationContext, settings.appLanguage)
                showAlert(AppStringsRegistry.current.afMaskedSkippedToast, AlertSeverity.ERROR)
                delay(1100L)
                finishWithoutTransition(Activity.RESULT_OK)
                return@launch
            }
            if (pendingStructure != null) {
                val parsed = withContext(Dispatchers.Default) {
                    AssistStructureParser.parse(pendingStructure, this@AutofillAuthActivity)
                }
                if (parsed.target == null || !parsed.hasFillableFields) {
                    cancelAndFinish()
                    return@launch
                }
                parsedForm = parsed
                val pkg = (parsed.target as? ParsedAutofillTarget.App)?.packageName
                    ?: pendingStructure.activityComponent?.packageName
                callingAppLabel = withContext(Dispatchers.IO) {
                    pkg?.let { resolveAppLabel(it) }
                }
            }
            loadAuthStateAndPrompt()
        }

        setContent {
            val isDark = settings.themeMode == "dark"
            val strings = AppLanguage.fromCode(settings.appLanguage).strings
            LaunchedEffect(
                showPinSheet,
                isBiometricPromptActive,
                isAuthPassed,
                isSaveMode,
                saveShowPassword,
                saveRequiresManualPassword,
                saveManualPasswordInput,
                savePasswordLength,
                settings.allowScreenshot
            ) {
                applyScreenshotPolicy()
            }
            CompositionLocalProvider(LocalAppStrings provides strings) {
                LaClaveTheme(isDark = isDark, fontSizeMode = settings.fontSizeMode) {
                    BackHandler(enabled = !isClosingSheet) { cancelAndFinish() }
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (showPinSheet && !isAuthPassed) {
                            AutofillBottomPinSheet(
                                state = pinDialogState,
                                isDark = isDark,
                                pinLength = settings.pinLength,
                                shuffleEnabled = settings.shuffleKeypadEnabled,
                                isLockedOut = isLockedOut,
                                remainingSeconds = lockoutRemainingSeconds,
                                cancelLabel = if (isSaveMode) strings.afCancelSave else strings.afCancelFill,
                                showDefaultPinHint = showDefaultPinHint,
                                visible = !isClosingSheet,
                                onDismiss = { cancelAndFinish() },
                                onPinComplete = ::submitPinInput
                            )
                        }

                        if (isAuthPassed && !isSaveMode) {
                            val activeForm = parsedForm
                            val activeTarget = activeForm?.target
                            if (activeTarget != null) {
                                AutofillPickerOverlay(
                                    isDark = isDark,
                                    target = activeTarget,
                                    callingAppLabel = callingAppLabel,
                                    trustedMatches = trustedMatches,
                                    unverifiedSuggestions = unverifiedSuggestions,
                                    allNotes = allNotes,
                                    searchQuery = searchQuery,
                                    requiresHttpWarning = requiresHttpWarning,
                                    canAutoLearnAny = AutofillResolutionPolicy.canOfferAutoLearn(
                                        target = activeTarget,
                                        note = null,
                                        autoLearnSettingEnabled = settings.autofillAutoLearnEnabled
                                    ),
                                    rememberBinding = rememberBinding,
                                    isSubmitting = isSubmitting,
                                    visible = !isClosingSheet,
                                    isTotpOnlyMode = isTotpOnlyMode,
                                    onQueryChange = { searchQuery = it },
                                    onToggleRemember = { rememberBinding = it },
                                    onSelectNote = ::onNoteSelected,
                                    onDismiss = { cancelAndFinish() }
                                )
                            }
                        }

                        if (isAuthPassed && isSaveMode && saveDecision != null && saveTarget != null) {
                            AutofillSaveConfirmOverlay(
                                isDark = isDark,
                                target = saveTarget!!,
                                callingAppLabel = callingAppLabel,
                                decision = saveDecision!!,
                                titleInput = saveTitleInput,
                                accountInput = saveAccountInput,
                                passwordLength = savePasswordLength,
                                showPassword = saveShowPassword,
                                passwordPreview = savePasswordPreview,
                                requiresManualPassword = saveRequiresManualPassword,
                                manualPasswordInput = saveManualPasswordInput,
                                isSubmitting = isSubmitting,
                                visible = !isClosingSheet,
                                onTitleChange = { saveTitleInput = it },
                                onAccountChange = { saveAccountInput = it },
                                onManualPasswordChange = { saveManualPasswordInput = it },
                                onToggleShowPassword = {
                                    if (saveRequiresManualPassword) {
                                        saveShowPassword = !saveShowPassword
                                    } else if (!saveShowPassword) {
                                        savePasswordPreview = saveToken?.let { t ->
                                            PendingAutofillSaveStore.peek(t)?.passwordChars?.concatToString()
                                        }.orEmpty()
                                        saveShowPassword = true
                                    } else {
                                        saveShowPassword = false
                                        savePasswordPreview = ""
                                    }
                                },
                                onConfirm = ::confirmSaveCredential,
                                onDismiss = { cancelAndFinish() }
                            )
                        }

                        FloatingAlertBanner(alert = alertBanner)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        savePasswordPreview = ""
        saveManualPasswordInput = ""
        if (!isChangingConfigurations) {
            saveToken?.let { PendingAutofillSaveStore.discard(it) }
        }
        super.onDestroy()
    }

    override suspend fun onVaultAuthenticated() {
        if (app.prefsRepo.getKeyWrap() == null) {
            showAlert(AppStringsRegistry.current.toastKeyMissingRestore, AlertSeverity.ERROR)
            delay(1200L)
            cancelAndFinish()
            return
        }

        val decryptedNotes = try {
            withEphemeralDek { dek ->
                val entities = app.database.vaultDao().getActiveEntries()
                val urisByEntryId = app.database.vaultEntryUriDao().getAllUris().groupBy { it.entryId }
                entities.map { entity ->
                    val noteUris = urisByEntryId[entity.id].orEmpty().mapNotNull { row ->
                        runCatching { VaultCryptoMapper.decryptUriValue(row, dek) }.getOrNull()
                    }.distinct()
                    VaultCryptoMapper.toDto(entity, dek).copy(uris = noteUris)
                }
            }
        } catch (_: Exception) {
            showAlert(AppStringsRegistry.current.toastDecryptVaultFailed, AlertSeverity.ERROR)
            delay(1200L)
            cancelAndFinish()
            return
        }

        val activeForm = parsedForm
        val token = saveToken
        if (isSaveMode && token != null) {
            val staged = PendingAutofillSaveStore.peek(token)
            if (staged == null) {
                showAlert(AppStringsRegistry.current.afSaveExpiredToast, AlertSeverity.INFO)
                delay(900L)
                cancelAndFinish()
                return
            }
            val pwdStr = String(staged.passwordChars)
            val decision = AutofillSaveResolutionPolicy.resolve(
                existingNotes = decryptedNotes,
                target = staged.target,
                account = staged.account,
                password = pwdStr,
                callingAppLabel = staged.callingAppLabel
            )
            when (decision) {
                is AutofillSaveDecision.AlreadyUpToDate -> {
                    PendingAutofillSaveStore.discard(token)
                    val s = AppStringsRegistry.current
                    if (decision.isMaskedLengthFallback) {
                        showAlert(s.afMaskedSkippedToast, AlertSeverity.ERROR)
                    } else {
                        showAlert(s.afAlreadyExistsToast, AlertSeverity.INFO)
                    }
                    delay(1000L)
                    setResult(Activity.RESULT_OK)
                    finish()
                }
                is AutofillSaveDecision.UpdateExisting -> {
                    val needsManual = staged.isSuspectedMaskedPassword
                    saveTitleInput = decision.existingNote.title
                    saveAccountInput = decision.existingNote.account.ifBlank { staged.account }
                    saveRequiresManualPassword = needsManual
                    saveManualPasswordInput = ""
                    saveShowPassword = needsManual
                    saveDecision = decision
                    showPinSheet = false
                    isAuthPassed = true
                }
                is AutofillSaveDecision.CreateNew -> {
                    val needsManual = staged.isSuspectedMaskedPassword
                    saveTitleInput = decision.suggestedTitle
                    saveAccountInput = staged.account
                    saveRequiresManualPassword = needsManual
                    saveManualPasswordInput = ""
                    saveShowPassword = needsManual
                    saveDecision = decision
                    showPinSheet = false
                    isAuthPassed = true
                }
            }
            return
        }

        val target = activeForm?.target ?: run {
            cancelAndFinish()
            return
        }
        val candidatePool = if (isTotpOnlyMode) {
            decryptedNotes.filter { !it.totpUri.isNullOrBlank() }
        } else {
            decryptedNotes
        }
        val matches = VaultMatcher.matchForAutofill(candidatePool, target)
        val matchedIds = matches.map { it.note.id }.toSet()
        val suggestions = VaultMatcher.rankUnverifiedSuggestions(
            notes = candidatePool.filterNot { it.id in matchedIds },
            appLabel = callingAppLabel,
            packageName = (target as? ParsedAutofillTarget.App)?.packageName,
            webHost = (target as? ParsedAutofillTarget.Web)?.normalized?.host
        )
        val isInsecureHttp = (target as? ParsedAutofillTarget.Web)?.normalized?.isInsecureHttp == true

        when (val decision = AutofillResolutionPolicy.decide(matches, suggestions, isInsecureHttp)) {
            is AutofillResolutionMode.DirectFill -> {
                val matchedNote = decision.match.note
                if (isTotpOnlyMode) {
                    val code = generateLiveTotp(matchedNote)
                    val dataset = if (code != null) {
                        AutofillPresentationFactory.buildTotpFillDataset(
                            context = this,
                            otpAutofillIds = activeForm.otpAutofillIds,
                            note = matchedNote,
                            code = code
                        )
                    } else null
                    if (dataset != null) {
                        setResult(Activity.RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset))
                    } else {
                        showAlert(AppStringsRegistry.current.afInvalidTotpToast, AlertSeverity.ERROR)
                        delay(900L)
                        setResult(Activity.RESULT_CANCELED)
                    }
                    finish()
                    return
                }
                val dataset = AutofillPresentationFactory.buildFillDataset(this, activeForm, matchedNote)
                if (dataset != null) {
                    RecentAutofillFillTracker.recordFill(
                        targetCanonicalUri = target.canonicalUri,
                        account = matchedNote.account,
                        passwordLength = matchedNote.password.orEmpty().length,
                        elapsedRealtimeMs = SystemClock.elapsedRealtime()
                    )
                    maybeAutoCopyTotpOnCredentialFill(matchedNote, activeForm)
                    val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset)
                    setResult(Activity.RESULT_OK, reply)
                } else {
                    setResult(Activity.RESULT_CANCELED)
                }
                finish()
            }
            is AutofillResolutionMode.ShowPicker -> {
                allNotes = candidatePool
                trustedMatches = decision.trustedMatches
                unverifiedSuggestions = decision.suggestions
                requiresHttpWarning = decision.requiresHttpWarning
                showPinSheet = false
                isAuthPassed = true
            }
        }
    }

    private fun confirmSaveCredential() {
        if (isSubmitting) return
        val token = saveToken ?: return
        val decision = saveDecision ?: return
        val cleanTitle = saveTitleInput.trim()
        val cleanAccount = saveAccountInput.trim()
        if (cleanTitle.isBlank()) {
            showAlert(AppStringsRegistry.current.afEnterTitleToast, AlertSeverity.ERROR)
            return
        }
        val manualPwdSnapshot = saveManualPasswordInput
        if (saveRequiresManualPassword) {
            if (manualPwdSnapshot.isEmpty()) {
                showAlert(AppStringsRegistry.current.afEnterPasswordToast, AlertSeverity.ERROR)
                return
            }
            if (AutofillSaveResolutionPolicy.isSuspectedMaskedPassword(manualPwdSnapshot)) {
                showAlert(AppStringsRegistry.current.afMaskedCharErrorToast, AlertSeverity.ERROR)
                return
            }
        }

        isSubmitting = true
        savePasswordPreview = ""
        lifecycleScope.launch {
            val staged = PendingAutofillSaveStore.consume(token)
            if (app.prefsRepo.getKeyWrap() == null || staged == null) {
                AesGcmCipher.wipe(staged?.passwordChars)
                showAlert(AppStringsRegistry.current.afSaveExpiredToast, AlertSeverity.ERROR)
                delay(900L)
                cancelAndFinish()
                return@launch
            }

            try {
                withEphemeralDek { dek ->
                    val now = System.currentTimeMillis()
                    val passwordStr = if (saveRequiresManualPassword) manualPwdSnapshot else String(staged.passwordChars)
                    val noteToSave = when (decision) {
                        is AutofillSaveDecision.UpdateExisting -> decision.existingNote.copy(
                            title = cleanTitle,
                            account = cleanAccount,
                            password = passwordStr,
                            updatedAt = now,
                            uris = decision.mergedUris
                        )
                        is AutofillSaveDecision.CreateNew -> PassNoteDto(
                            id = now,
                            title = cleanTitle,
                            category = decision.suggestedCategory,
                            color = decision.suggestedColorHex,
                            account = cleanAccount,
                            password = passwordStr,
                            extra = "",
                            updatedAt = now,
                            uris = decision.initialUris
                        )
                        is AutofillSaveDecision.AlreadyUpToDate -> return@withEphemeralDek
                    }

                    val catColor = noteToSave.color ?: VibrantColors.PALETTE[0]
                    app.database.vaultDao().saveCategoriesAndEntries(
                        categories = listOf(CategoryEntity(name = noteToSave.category, colorHex = catColor, updatedAt = now)),
                        entries = listOf(VaultCryptoMapper.toEntity(noteToSave, dek, now))
                    )
                    for (uri in noteToSave.uris) {
                        val (normalized, uriType) = UriNormalizer.normalizeAnyUri(uri) ?: continue
                        val uriEntity = VaultCryptoMapper.toUriEntity(
                            entryId = noteToSave.id,
                            normalizedUri = normalized,
                            uriType = uriType,
                            dekBytes = dek,
                            isAutoLearned = false,
                            nowMs = now
                        )
                        app.database.vaultEntryUriDao().upsertUriIdempotent(uriEntity)
                    }
                }
                app.prefsRepo.markFirstSetupCompleted()
                app.vaultRepo.refreshAllFromDiskIfUnlocked()
                saveManualPasswordInput = ""
                setResult(Activity.RESULT_OK)
                finish()
            } catch (_: Exception) {
                isSubmitting = false
                showAlert(AppStringsRegistry.current.afSaveFailedToast, AlertSeverity.ERROR)
            } finally {
                AesGcmCipher.wipe(staged.passwordChars)
            }
        }
    }

    private fun onNoteSelected(note: PassNoteDto) {
        if (isSubmitting) return
        val activeForm = parsedForm ?: return
        val target = activeForm.target ?: run {
            cancelAndFinish()
            return
        }
        isSubmitting = true

        lifecycleScope.launch {
            val shouldLearn = rememberBinding && AutofillResolutionPolicy.canOfferAutoLearn(
                target = target,
                note = note,
                autoLearnSettingEnabled = settings.autofillAutoLearnEnabled
            )
            if (shouldLearn) {
                persistAutoLearnedUri(note.id, target)
            }
            if (isTotpOnlyMode) {
                val code = generateLiveTotp(note)
                val dataset = if (code != null) {
                    AutofillPresentationFactory.buildTotpFillDataset(
                        context = this@AutofillAuthActivity,
                        otpAutofillIds = activeForm.otpAutofillIds,
                        note = note,
                        code = code
                    )
                } else null
                if (dataset != null) {
                    val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset)
                    setResult(Activity.RESULT_OK, reply)
                    finish()
                } else {
                    isSubmitting = false
                    showAlert(AppStringsRegistry.current.afInvalidTotpToast, AlertSeverity.ERROR)
                }
                return@launch
            }
            val dataset = AutofillPresentationFactory.buildFillDataset(this@AutofillAuthActivity, activeForm, note)
            if (dataset != null) {
                RecentAutofillFillTracker.recordFill(
                    targetCanonicalUri = target.canonicalUri,
                    account = note.account,
                    passwordLength = note.password.orEmpty().length,
                    elapsedRealtimeMs = SystemClock.elapsedRealtime()
                )
                maybeAutoCopyTotpOnCredentialFill(note, activeForm)
                val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset)
                setResult(Activity.RESULT_OK, reply)
            } else {
                setResult(Activity.RESULT_CANCELED)
            }
            finish()
        }
    }

    private fun generateLiveTotp(note: PassNoteDto): String? {
        val rawUri = note.totpUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val config = OtpAuthParser.parseOtpAuthUri(rawUri) ?: return null
        return TotpGenerator.generateSnapshot(config)?.code
    }

    private fun maybeAutoCopyTotpOnCredentialFill(note: PassNoteDto, form: ParsedAutofillForm) {
        if (!settings.autofillAutoCopyTotpEnabled) return
        if (form.passwordAutofillId == null && form.newPasswordAutofillId == null) return
        // 三栏同屏场景已直接填充 OTP 输入框，避免冗余剪贴板写入与提示
        if (form.otpAutofillIds.isNotEmpty()) return
        val rawUri = note.totpUri?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val config = OtpAuthParser.parseOtpAuthUri(rawUri) ?: return
        val nowMs = System.currentTimeMillis()
        val snapshot = TotpGenerator.generateSnapshot(config, nowMs) ?: return
        val ttlMs = if (config.isHotp || config.period <= 0) {
            SecureClipboardManager.CLIPBOARD_CLEAR_DELAY_MS
        } else {
            SecureClipboardManager.computeTotpRemainingTtlMs(config.period, nowMs)
        }
        if (SecureClipboardManager.copySensitive(this, snapshot.code, markSensitive = false, ttlMs = ttlMs)) {
            Toast.makeText(applicationContext, AppStringsRegistry.current.afAutoCopiedTotpToast, Toast.LENGTH_SHORT).show()
        }
    }

    private suspend fun persistAutoLearnedUri(entryId: Long, target: ParsedAutofillTarget) {
        if (app.prefsRepo.getKeyWrap() == null) return
        val uriType = if (target is ParsedAutofillTarget.App) UriNormalizer.URI_TYPE_APP else UriNormalizer.URI_TYPE_WEB
        try {
            withEphemeralDek { dek ->
                val entity = VaultCryptoMapper.toUriEntity(
                    entryId = entryId,
                    normalizedUri = target.canonicalUri,
                    uriType = uriType,
                    dekBytes = dek,
                    isAutoLearned = true
                )
                app.database.vaultEntryUriDao().upsertUriIdempotent(entity)
            }
            app.prefsRepo.markFirstSetupCompleted()
            app.vaultRepo.refreshAllFromDiskIfUnlocked()
        } catch (_: Exception) {
            // 自动记忆失败不得阻断本次凭据填充
        }
    }

    private fun cancelAndFinish() {
        cancelWithSheetAnimation {
            savePasswordPreview = ""
            saveManualPasswordInput = ""
            saveToken?.let { PendingAutofillSaveStore.discard(it) }
            finishWithoutTransition(Activity.RESULT_CANCELED)
        }
    }
}
