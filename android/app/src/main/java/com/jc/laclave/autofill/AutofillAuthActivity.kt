package com.jc.laclave.autofill

import android.app.Activity
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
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
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.jc.laclave.LaClaveApp
import com.jc.laclave.core.autofill.AssistStructureParser
import com.jc.laclave.core.autofill.AutofillMatchResult
import com.jc.laclave.core.autofill.ParsedAutofillForm
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.KeystoreEnvelopeManager
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.PinAuthEngine
import com.jc.laclave.core.security.BiometricAuthHelper
import com.jc.laclave.core.security.LockoutStateMachine
import com.jc.laclave.core.security.SecureClipboardManager
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpGenerator
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.prefs.AppPreferencesRepo
import com.jc.laclave.data.prefs.AppSettings
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.components.FloatingAlertBanner
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.AppStringsRegistry
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.AlertBannerState
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.state.PinDialogState
import com.jc.laclave.ui.state.PinModalMode
import com.jc.laclave.ui.theme.LaClaveTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 透明认证与轻量选择 Activity：
 * - 独立解包局部临时 DEK 并在 finally 立即清零，不写入也不污染主 App 会话
 * - 单条精确/主域命中直接回填 Dataset；多命中、未命中或 HTTP 降级弹出底部选择器
 */
@RequiresApi(Build.VERSION_CODES.O)
class AutofillAuthActivity : FragmentActivity() {

    companion object {
        const val EXTRA_SAVE_TOKEN = "com.jc.laclave.autofill.EXTRA_SAVE_TOKEN"
        const val EXTRA_MASKED_SKIP_TIP = "com.jc.laclave.autofill.EXTRA_MASKED_SKIP_TIP"
    }

    private lateinit var app: LaClaveApp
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
    private var hasPromptedBiometric = false
    private var readyForAuth by mutableStateOf(false)
    private var settings by mutableStateOf(AppSettings())

    private var isAuthPassed by mutableStateOf(false)
    private var showPinSheet by mutableStateOf(false)
    private var isBiometricPromptActive by mutableStateOf(false)
    private var pinDialogState by mutableStateOf(PinDialogState(isOpen = false, mode = PinModalMode.VERIFY_LAUNCH))
    private var isLockedOut by mutableStateOf(false)
    private var lockoutRemainingSeconds by mutableStateOf(0)
    private var showDefaultPinHint by mutableStateOf(false)
    private var alertBanner by mutableStateOf<AlertBannerState?>(null)

    private var trustedMatches by mutableStateOf<List<AutofillMatchResult>>(emptyList())
    private var unverifiedSuggestions by mutableStateOf<List<PassNoteDto>>(emptyList())
    private var allNotes by mutableStateOf<List<PassNoteDto>>(emptyList())
    private var searchQuery by mutableStateOf("")
    private var rememberBinding by mutableStateOf(true)
    private var requiresHttpWarning by mutableStateOf(false)
    private var isSubmitting by mutableStateOf(false)
    private var isClosingSheet by mutableStateOf(false)

    private var alertJob: Job? = null
    private var lockoutTickJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppStringsRegistry.ensureLoaded(applicationContext)
        applyAutofillScreenshotPolicy()

        app = LaClaveApp.from(this)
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
                setResult(Activity.RESULT_OK)
                finish()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                } else {
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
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

            val loadedSettings = app.prefsRepo.getSettingsSnapshot()
            val lockStatus = LockoutStateMachine.checkIsLocked(
                state = app.prefsRepo.getLockoutState(),
                elapsedRealtimeMs = SystemClock.elapsedRealtime(),
                bootCount = readBootCount()
            )
            val hasEntries = withContext(Dispatchers.IO) { app.database.vaultDao().hasActiveEntries() }
            var firstSetupDone = app.prefsRepo.hasCompletedFirstSetup()
            if (hasEntries && !firstSetupDone) {
                app.prefsRepo.markFirstSetupCompleted()
                firstSetupDone = true
            }
            val isDefaultFlag = app.prefsRepo.getIsDefaultPinFlag()
            showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                isDefaultPin = isDefaultFlag ?: false,
                hasCompletedFirstSetup = firstSetupDone,
                hasActiveEntries = hasEntries
            )
            settings = loadedSettings
            AppStringsRegistry.update(applicationContext, loadedSettings.appLanguage)
            isLockedOut = lockStatus.isLocked
            lockoutRemainingSeconds = lockStatus.remainingSeconds
            if (lockStatus.isLocked) startLockoutTicker()
            readyForAuth = true
            if (hasWindowFocus()) maybeTriggerAuthPrompt()

            if (isDefaultFlag == null) {
                val pinAuth = app.prefsRepo.getPinAuth()
                val is1234 = if (pinAuth == null) {
                    true
                } else {
                    withContext(Dispatchers.Default) {
                        val chars = "1234".toCharArray()
                        try {
                            PinAuthEngine.verifyPinAuth(chars, pinAuth)
                        } finally {
                            AesGcmCipher.wipe(chars)
                        }
                    }
                }
                app.prefsRepo.saveIsDefaultPinFlag(is1234)
                showDefaultPinHint = AppPreferencesRepo.shouldShowDefaultPinHint(
                    isDefaultPin = is1234,
                    hasCompletedFirstSetup = firstSetupDone,
                    hasActiveEntries = hasEntries
                )
            }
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
                applyAutofillScreenshotPolicy()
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            if (isBiometricPromptActive) {
                isBiometricPromptActive = false
                applyAutofillScreenshotPolicy()
            }
            SecureClipboardManager.checkAndClearExpiredClipboard(
                context = this,
                isFromBackgroundReceiver = false,
                hasWindowFocus = true
            )
            maybeTriggerAuthPrompt()
        }
    }

    private fun applyAutofillScreenshotPolicy() {
        val hasVisibleSavePassword = isAuthPassed && isSaveMode && saveShowPassword &&
            (if (saveRequiresManualPassword) saveManualPasswordInput.isNotEmpty() else savePasswordLength > 0)
        val shouldBlock = showPinSheet || isBiometricPromptActive ||
            (!settings.allowScreenshot && hasVisibleSavePassword)
        if (shouldBlock) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onDestroy() {
        savePasswordPreview = ""
        saveManualPasswordInput = ""
        if (!isChangingConfigurations) {
            saveToken?.let { PendingAutofillSaveStore.discard(it) }
        }
        BiometricAuthHelper.resetPromptState()
        super.onDestroy()
    }

    private fun maybeTriggerAuthPrompt() {
        if (!readyForAuth || hasPromptedBiometric || isAuthPassed || showPinSheet) return
        hasPromptedBiometric = true
        if (settings.bioEnabled && !isLockedOut && BiometricAuthHelper.canAuthenticate(this)) {
            isBiometricPromptActive = true
            applyAutofillScreenshotPolicy()
            BiometricAuthHelper.authenticate(
                activity = this,
                onSuccess = {
                    isBiometricPromptActive = false
                    applyAutofillScreenshotPolicy()
                    onAuthenticated()
                },
                onFallbackToPin = {
                    isBiometricPromptActive = false
                    openPinFallback()
                },
                subtitleOverride = when {
                    isSaveMode -> AppStringsRegistry.current.afBioSubSave
                    isTotpOnlyMode -> AppStringsRegistry.current.afBioSubTotp
                    else -> AppStringsRegistry.current.afBioSubFill
                }
            )
        } else {
            openPinFallback()
        }
    }

    private fun openPinFallback() {
        showPinSheet = true
        pinDialogState = PinDialogState(isOpen = true, mode = PinModalMode.VERIFY_LAUNCH)
    }

    private fun onAuthenticated() {
        lifecycleScope.launch {
            val status = LockoutStateMachine.checkIsLocked(
                state = app.prefsRepo.getLockoutState(),
                elapsedRealtimeMs = SystemClock.elapsedRealtime(),
                bootCount = readBootCount()
            )
            if (status.isLocked) {
                isLockedOut = true
                lockoutRemainingSeconds = status.remainingSeconds
                startLockoutTicker()
                openPinFallback()
                showAlert(AppStringsRegistry.current.toastLockedOut(status.remainingSeconds), AlertSeverity.ERROR)
                return@launch
            }
            resolveVaultAndProceed()
        }
    }

    private fun submitPinInput(rawPin: String) {
        lifecycleScope.launch {
            app.pinVerifyMutex.withLock {
                val snapshot = app.prefsRepo.getPinVerifySnapshot()
                val elapsedNow = SystemClock.elapsedRealtime()
                val bootCount = readBootCount()
                val status = LockoutStateMachine.checkIsLocked(snapshot.lockout, elapsedRealtimeMs = elapsedNow, bootCount = bootCount)
                if (status.isLocked) {
                    isLockedOut = true
                    lockoutRemainingSeconds = status.remainingSeconds
                    startLockoutTicker()
                    showAlert(AppStringsRegistry.current.toastTooManyFailuresLocked(status.remainingSeconds), AlertSeverity.ERROR)
                    return@withLock
                }

                pinDialogState = pinDialogState.copy(isVerifying = true)
                val pinChars = rawPin.toCharArray()
                val record = snapshot.pinAuth
                val matched = try {
                    withContext(Dispatchers.Default) {
                        if (record != null) PinAuthEngine.verifyPinAuth(pinChars, record)
                        else rawPin == "1234"
                    }
                } finally {
                    AesGcmCipher.wipe(pinChars)
                }

                if (matched) {
                    isLockedOut = false
                    lockoutRemainingSeconds = 0
                    pinDialogState = pinDialogState.copy(isVerifying = false, isVerifiedSuccess = true)
                    app.prefsRepo.saveLockoutState(LockoutStateMachine.recordSuccess())
                    resolveVaultAndProceed()
                } else {
                    val (nextState, nextStatus) = LockoutStateMachine.recordFailedAttempt(
                        currentState = snapshot.lockout,
                        elapsedRealtimeMs = elapsedNow,
                        bootCount = bootCount
                    )
                    app.prefsRepo.saveLockoutState(nextState)
                    isLockedOut = nextStatus.isLocked
                    lockoutRemainingSeconds = nextStatus.remainingSeconds
                    pinDialogState = pinDialogState.copy(
                        isVerifying = false,
                        errorNonce = pinDialogState.errorNonce + 1
                    )
                    if (nextStatus.isLocked) {
                        startLockoutTicker()
                        showAlert(AppStringsRegistry.current.toastTooManyFailuresLocked(nextStatus.remainingSeconds), AlertSeverity.ERROR)
                    } else {
                        val s = AppStringsRegistry.current
                        val msg = when {
                            nextState.failedAttempts < 5 && (5 - nextState.failedAttempts) <= 2 ->
                                s.toastPinWrongAttemptsLeft(5 - nextState.failedAttempts, 1)
                            nextState.failedAttempts in 5..9 ->
                                s.toastPinWrongAttemptsLeft(10 - nextState.failedAttempts, 3)
                            else -> s.toastPinWrong
                        }
                        showAlert(msg, AlertSeverity.ERROR)
                    }
                }
            }
        }
    }

    private suspend fun resolveVaultAndProceed() {
        val wrap = app.prefsRepo.getKeyWrap()
        if (wrap == null) {
            showAlert(AppStringsRegistry.current.toastKeyMissingRestore, AlertSeverity.ERROR)
            delay(1200L)
            cancelAndFinish()
            return
        }

        var ephemeralDek: ByteArray? = null
        val decryptedNotes = try {
            withContext(Dispatchers.IO) {
                ephemeralDek = KeystoreEnvelopeManager.unwrapDek(wrap.wrappedDek, wrap.wrapIv)
                val dek = checkNotNull(ephemeralDek)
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
        } finally {
            AesGcmCipher.wipe(ephemeralDek)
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
            val wrap = app.prefsRepo.getKeyWrap()
            val staged = PendingAutofillSaveStore.consume(token)
            if (wrap == null || staged == null) {
                AesGcmCipher.wipe(staged?.passwordChars)
                showAlert(AppStringsRegistry.current.afSaveExpiredToast, AlertSeverity.ERROR)
                delay(900L)
                cancelAndFinish()
                return@launch
            }

            var ephemeralDek: ByteArray? = null
            try {
                withContext(Dispatchers.IO) {
                    ephemeralDek = KeystoreEnvelopeManager.unwrapDek(wrap.wrappedDek, wrap.wrapIv)
                    val dek = checkNotNull(ephemeralDek)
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
                        is AutofillSaveDecision.AlreadyUpToDate -> return@withContext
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
                AesGcmCipher.wipe(ephemeralDek)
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
        val remainingMs = SecureClipboardManager.computeTotpRemainingTtlMs(config.period, nowMs)
        if (SecureClipboardManager.copySensitive(this, snapshot.code, markSensitive = false, ttlMs = remainingMs)) {
            Toast.makeText(applicationContext, AppStringsRegistry.current.afAutoCopiedTotpToast, Toast.LENGTH_SHORT).show()
        }
    }

    private suspend fun persistAutoLearnedUri(entryId: Long, target: ParsedAutofillTarget) {
        val wrap = app.prefsRepo.getKeyWrap() ?: return
        val uriType = if (target is ParsedAutofillTarget.App) UriNormalizer.URI_TYPE_APP else UriNormalizer.URI_TYPE_WEB
        var ephemeralDek: ByteArray? = null
        try {
            withContext(Dispatchers.IO) {
                ephemeralDek = KeystoreEnvelopeManager.unwrapDek(wrap.wrappedDek, wrap.wrapIv)
                val dek = checkNotNull(ephemeralDek)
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
        } finally {
            AesGcmCipher.wipe(ephemeralDek)
        }
    }

    private fun startLockoutTicker() {
        if (lockoutTickJob?.isActive == true) return
        lockoutTickJob = lifecycleScope.launch {
            while (true) {
                delay(1000L)
                val status = LockoutStateMachine.checkIsLocked(
                    state = app.prefsRepo.getLockoutState(),
                    elapsedRealtimeMs = SystemClock.elapsedRealtime(),
                    bootCount = readBootCount()
                )
                isLockedOut = status.isLocked
                lockoutRemainingSeconds = status.remainingSeconds
                if (!status.isLocked) break
            }
        }
    }

    private fun readBootCount(): Int = runCatching {
        Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)
    }.getOrDefault(0)

    private fun resolveAppLabel(pkg: String): String? = runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun showAlert(message: String, severity: AlertSeverity) {
        alertBanner = AlertBannerState(message, isBottom = false, severity = severity)
        alertJob?.cancel()
        alertJob = lifecycleScope.launch {
            delay(2000L)
            alertBanner = null
        }
    }

    private fun cancelAndFinish() {
        if (isClosingSheet) return
        val hasVisibleSheet = (showPinSheet && !isAuthPassed) || isAuthPassed
        if (!hasVisibleSheet) {
            finishCanceledImmediately()
            return
        }
        isClosingSheet = true
        lifecycleScope.launch {
            delay(AUTOFILL_SHEET_EXIT_DURATION_MS + 5L)
            finishCanceledImmediately()
        }
    }

    private fun finishCanceledImmediately() {
        savePasswordPreview = ""
        saveManualPasswordInput = ""
        saveToken?.let { PendingAutofillSaveStore.discard(it) }
        setResult(Activity.RESULT_CANCELED)
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

