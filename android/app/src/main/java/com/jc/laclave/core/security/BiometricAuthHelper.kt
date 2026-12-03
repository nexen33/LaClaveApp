package com.jc.laclave.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 原生生物识别认证封装：带并发重入锁防止连点崩溃
 */
object BiometricAuthHelper {

    private const val ALLOWED_AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK

    private val isPromptActive = AtomicBoolean(false)

    fun canAuthenticate(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticate(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onFallbackToPin: () -> Unit
    ) {
        if (!canAuthenticate(activity)) {
            onFallbackToPin()
            return
        }
        if (!isPromptActive.compareAndSet(false, true)) return

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                isPromptActive.set(false)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                isPromptActive.set(false)
                onFallbackToPin()
            }

            override fun onAuthenticationFailed() {
                // 系统弹窗会提示重试，直至用户取消或达到系统上限触发 onAuthenticationError
            }
        }

        val subtitle = resolveBiometricSubtitle(activity)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("安全验证")
            .setSubtitle(subtitle)
            .setNegativeButtonText("使用密码")
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .build()

        try {
            BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
        } catch (_: Exception) {
            isPromptActive.set(false)
            onFallbackToPin()
        }
    }

    private fun resolveBiometricSubtitle(context: Context): String {
        val pm = context.packageManager
        val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            pm.hasSystemFeature(PackageManager.FEATURE_FACE)
        return when {
            hasFingerprint -> "验证指纹以进入 La Clave"
            hasFace -> "验证面容以进入 La Clave"
            else -> "请进行生物识别以进入 La Clave"
        }
    }
}

