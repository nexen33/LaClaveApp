package com.jc.laclave.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.jc.laclave.LaClaveApp
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.KeystoreEnvelopeManager
import com.jc.laclave.core.crypto.PinAuthEngine
import com.jc.laclave.core.security.BiometricAuthHelper
import com.jc.laclave.core.security.LockoutStateMachine
import com.jc.laclave.core.security.SecureClipboardManager
import com.jc.laclave.data.prefs.AppPreferencesRepo
import com.jc.laclave.data.prefs.AppSettings
import com.jc.laclave.ui.i18n.AppStringsRegistry
import com.jc.laclave.ui.state.AlertBannerState
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.state.PinDialogState
import com.jc.laclave.ui.state.PinModalMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 透明认证 Activity 共享安全基类（AutofillAuthActivity 与 PasskeyAuthActivity 共用）：
 * - 统一托管 Class 3 强生物识别、PIN 串行防爆破校验、FLAG_SECURE 与后台多任务防截屏
 * - 统一提供 withEphemeralDek 局部临时密钥原语，确保用毕在 finally 立即物理擦除且不污染主 App 会话
 */
abstract class TransparentVaultAuthActivity : FragmentActivity() {

    protected lateinit var app: LaClaveApp
    protected var settings by mutableStateOf(AppSettings())
    protected var readyForAuth by mutableStateOf(false)
    protected var isAuthPassed by mutableStateOf(false)
    protected var showPinSheet by mutableStateOf(false)
    protected var isBiometricPromptActive by mutableStateOf(false)
    protected var pinDialogState by mutableStateOf(PinDialogState(isOpen = false, mode = PinModalMode.VERIFY_LAUNCH))
    protected var isLockedOut by mutableStateOf(false)
    protected var lockoutRemainingSeconds by mutableStateOf(0)
    protected var showDefaultPinHint by mutableStateOf(false)
    protected var alertBanner by mutableStateOf<AlertBannerState?>(null)
    protected var isClosingSheet by mutableStateOf(false)
    protected var isAuthenticatingVault by mutableStateOf(false)

    private var hasPromptedBiometric = false
    private var lostFocusWhileBiometricActive = false
    private val hasFinished = AtomicBoolean(false)
    private var alertJob: Job? = null
    private var lockoutTickJob: Job? = null

    protected abstract fun biometricSubtitle(): String
    protected abstract suspend fun onVaultAuthenticated()
    protected open fun hasSensitiveUiContentVisible(): Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppStringsRegistry.ensureLoaded(applicationContext)
        app = LaClaveApp.from(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { window.setHideOverlayWindows(true) }
        }
        window.decorView.filterTouchesWhenObscured = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        applyScreenshotPolicy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            if (isBiometricPromptActive) {
                lostFocusWhileBiometricActive = true
            }
            return
        }
        if (isBiometricPromptActive && lostFocusWhileBiometricActive) {
            lostFocusWhileBiometricActive = false
            isBiometricPromptActive = false
            applyScreenshotPolicy()
        }
        SecureClipboardManager.checkAndClearExpiredClipboard(
            context = this,
            isFromBackgroundReceiver = false,
            hasWindowFocus = true
        )
        maybeTriggerAuthPrompt()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations && isBiometricPromptActive) {
            BiometricAuthHelper.resetPromptState()
        }
        super.onDestroy()
    }

    protected fun applyScreenshotPolicy() {
        val shouldBlock = showPinSheet || isBiometricPromptActive ||
            (!settings.allowScreenshot && hasSensitiveUiContentVisible())
        if (shouldBlock) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    protected suspend fun loadAuthStateAndPrompt() {
        val loadedSettings = app.prefsRepo.getSettingsSnapshot()
        val lockStatus = LockoutStateMachine.checkIsLocked(
            state = app.prefsRepo.getLockoutState(),
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            bootCount = readBootCount()
        )
        val hasEntries = withContext(Dispatchers.IO) {
            app.database.vaultDao().hasActiveEntries() || app.database.passkeyCredentialDao().hasAny()
        }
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

    protected fun maybeTriggerAuthPrompt() {
        if (!readyForAuth || hasPromptedBiometric || isAuthPassed || showPinSheet) return
        hasPromptedBiometric = true
        if (settings.bioEnabled && !isLockedOut && BiometricAuthHelper.canAuthenticate(this)) {
            lostFocusWhileBiometricActive = false
            isBiometricPromptActive = true
            applyScreenshotPolicy()
            BiometricAuthHelper.authenticate(
                activity = this,
                onSuccess = {
                    lostFocusWhileBiometricActive = false
                    isBiometricPromptActive = false
                    applyScreenshotPolicy()
                    onBiometricVerified()
                },
                onFallbackToPin = {
                    lostFocusWhileBiometricActive = false
                    isBiometricPromptActive = false
                    openPinFallback()
                },
                subtitleOverride = biometricSubtitle(),
                fallbackOnBusy = true
            )
        } else {
            openPinFallback()
        }
    }

    protected fun openPinFallback() {
        showPinSheet = true
        applyScreenshotPolicy()
        pinDialogState = PinDialogState(isOpen = true, mode = PinModalMode.VERIFY_LAUNCH)
    }

    private fun onBiometricVerified() {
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
            if (isAuthPassed || isAuthenticatingVault || isClosingSheet || isFinishing) return@launch
            isAuthenticatingVault = true
            try {
                onVaultAuthenticated()
            } finally {
                isAuthenticatingVault = false
            }
        }
    }

    protected fun submitPinInput(rawPin: String) {
        lifecycleScope.launch {
            val shouldProceed = app.pinVerifyMutex.withLock {
                if (isAuthPassed || isAuthenticatingVault || isClosingSheet || isFinishing) return@withLock false
                val snapshot = app.prefsRepo.getPinVerifySnapshot()
                val elapsedNow = SystemClock.elapsedRealtime()
                val bootCount = readBootCount()
                val status = LockoutStateMachine.checkIsLocked(
                    snapshot.lockout,
                    elapsedRealtimeMs = elapsedNow,
                    bootCount = bootCount
                )
                if (status.isLocked) {
                    isLockedOut = true
                    lockoutRemainingSeconds = status.remainingSeconds
                    startLockoutTicker()
                    showAlert(AppStringsRegistry.current.toastTooManyFailuresLocked(status.remainingSeconds), AlertSeverity.ERROR)
                    return@withLock false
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
                    isAuthenticatingVault = true
                    true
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
                    false
                }
            }
            if (shouldProceed) {
                try {
                    onVaultAuthenticated()
                } finally {
                    isAuthenticatingVault = false
                }
            }
        }
    }

    /**
     * 单次受控解包局部临时 DEK，执行完毕在 finally 立即物理擦除
     */
    protected suspend fun <T> withEphemeralDek(block: suspend (ByteArray) -> T): T {
        val wrap = app.prefsRepo.getKeyWrap()
            ?: throw IllegalStateException("Vault key wrap missing")
        var ephemeralDek: ByteArray? = null
        return try {
            withContext(Dispatchers.IO) {
                ephemeralDek = KeystoreEnvelopeManager.unwrapDek(wrap.wrappedDek, wrap.wrapIv)
                block(checkNotNull(ephemeralDek))
            }
        } finally {
            AesGcmCipher.wipe(ephemeralDek)
        }
    }

    protected fun startLockoutTicker() {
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

    protected fun readBootCount(): Int = runCatching {
        Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)
    }.getOrDefault(0)

    protected fun resolveAppLabel(pkg: String): String? = runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    protected fun showAlert(message: String, severity: AlertSeverity, durationMs: Long = 2000L) {
        alertBanner = AlertBannerState(message, isBottom = false, severity = severity)
        alertJob?.cancel()
        alertJob = lifecycleScope.launch {
            delay(durationMs)
            alertBanner = null
        }
    }

    protected fun finishWithoutTransition(resultCode: Int = Activity.RESULT_CANCELED, data: Intent? = null) {
        if (!hasFinished.compareAndSet(false, true)) return
        if (data != null) {
            setResult(resultCode, data)
        } else {
            setResult(resultCode)
        }
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    protected fun cancelWithSheetAnimation(onFinalize: () -> Unit) {
        if (isClosingSheet) return
        val hasVisibleSheet = (showPinSheet && !isAuthPassed) || isAuthPassed
        if (!hasVisibleSheet) {
            onFinalize()
            return
        }
        isClosingSheet = true
        lifecycleScope.launch {
            delay(AUTOFILL_SHEET_EXIT_DURATION_MS + 5L)
            onFinalize()
        }
    }
}
