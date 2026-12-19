package com.jc.laclave.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.concurrent.atomic.AtomicLong

/**
 * 纯 View 原生轻触觉反馈封装（零 VIBRATE 权限，遵循系统触感开关）：
 * 优先调用 Android 11/14 LRA 瞬态原语，规避传统 ERM 连续嗡鸣感
 */
object LaClaveHaptics {
    @Volatile
    var enabled: Boolean = true

    private val lastTickMs = AtomicLong(0L)
    private const val TICK_THROTTLE_MS = 40L

    fun tick(view: View) {
        if (!enabled) return
        val now = android.os.SystemClock.uptimeMillis()
        val prev = lastTickMs.get()
        if (now - prev < TICK_THROTTLE_MS || !lastTickMs.compareAndSet(prev, now)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(constant)
    }

    fun lightImpact(view: View) {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }

    fun confirm(view: View) {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }

    fun reject(view: View) {
        if (!enabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
        }
    }
}

