package com.jc.laclave.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.jc.laclave.ui.i18n.AppStrings
import com.jc.laclave.ui.i18n.AppStringsRegistry
import java.util.concurrent.atomic.AtomicBoolean

enum class BiometricHardwareType {
    FINGERPRINT,
    FACE,
    NONE
}

/**
 * 原生生物识别认证封装：带并发重入锁防止连点崩溃，收紧为 Class 3 强生物识别（屏蔽 2D 弱面容）
 */
object BiometricAuthHelper {

    private const val ALLOWED_AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_STRONG

    private val isPromptActive = AtomicBoolean(false)

    fun resolveHardwareType(context: Context): BiometricHardwareType {
        val pm = context.packageManager
        val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            pm.hasSystemFeature(PackageManager.FEATURE_FACE)
        return when {
            hasFingerprint -> BiometricHardwareType.FINGERPRINT
            hasFace -> BiometricHardwareType.FACE
            else -> BiometricHardwareType.NONE
        }
    }

    fun canAuthenticate(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P &&
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        ) {
            return false
        }
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun resetPromptState() {
        isPromptActive.set(false)
    }

    fun authenticate(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onFallbackToPin: () -> Unit,
        subtitleOverride: String? = null,
        onCancel: (() -> Unit)? = null,
        fallbackOnBusy: Boolean = false
    ) {
        if (!canAuthenticate(activity)) {
            onFallbackToPin()
            return
        }
        if (!isPromptActive.compareAndSet(false, true)) {
            if (fallbackOnBusy) onFallbackToPin()
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                isPromptActive.set(false)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                isPromptActive.set(false)
                val isUserCancel = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                if (isUserCancel && onCancel != null) {
                    onCancel()
                } else {
                    onFallbackToPin()
                }
            }

            override fun onAuthenticationFailed() {
                // 系统弹窗会提示重试，直至用户取消或达到系统上限触发 onAuthenticationError
            }
        }

        val s = AppStringsRegistry.current
        val subtitle = subtitleOverride ?: resolveBiometricSubtitle(activity, s)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(s.bioTitle)
            .setSubtitle(subtitle)
            .setNegativeButtonText(s.bioUsePin)
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .build()

        try {
            BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
        } catch (_: Exception) {
            isPromptActive.set(false)
            onFallbackToPin()
        }
    }

    private fun resolveBiometricSubtitle(context: Context, s: AppStrings): String {
        return when (resolveHardwareType(context)) {
            BiometricHardwareType.FINGERPRINT -> s.bioSubtitleFingerprint
            BiometricHardwareType.FACE -> s.bioSubtitleFace
            BiometricHardwareType.NONE -> s.bioSubtitleGeneric
        }
    }
}

