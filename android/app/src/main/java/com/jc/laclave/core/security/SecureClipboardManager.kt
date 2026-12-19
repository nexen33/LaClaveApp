package com.jc.laclave.core.security

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/**
 * 原生隐私剪贴板管理器：
 * 1. Android 13+ 标记 EXTRA_IS_SENSITIVE 隐藏系统明文预览与兼容输入法历史记录
 * 2. 持久化过期元数据 + 前台 Handler + 非导出 AlarmReceiver + 窗口焦点补偿清理，防止进程冻结或回收导致失效
 * 3. 清理前核对 ClipDescription.label，双重擦除确保不误删用户其他剪贴内容
 */
object SecureClipboardManager {

    const val SENSITIVE_CLIP_LABEL = "LaClave:Secret"
    const val CLIPBOARD_CLEAR_DELAY_MS = 60_000L
    const val ACTION_CLEAR_EXPIRED_CLIPBOARD = "com.jc.laclave.action.CLEAR_EXPIRED_CLIPBOARD"

    private const val PREFS_NAME = "laclave_clipboard_guard"
    private const val KEY_EXPIRE_AT_MS = "expire_at_ms"
    private const val KEY_EXPECTED_LABEL = "expected_label"
    private const val ALARM_REQUEST_CODE = 10653

    private val handler: Handler by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Handler(Looper.getMainLooper())
    }

    @Volatile
    private var lastExpireAtMs: Long = 0L

    @Volatile
    private var clearRunnable: Runnable? = null

    fun computeTotpRemainingTtlMs(
        periodSeconds: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val periodMs = periodSeconds.coerceAtLeast(1).toLong() * 1000L
        val safeNowMs = nowMs.coerceAtLeast(0L)
        val remainingMs = periodMs - (safeNowMs % periodMs)
        return remainingMs.coerceAtLeast(1_000L)
    }

    fun computeExpireAtMs(nowMs: Long, ttlMs: Long): Long {
        val safeNow = nowMs.coerceAtLeast(0L)
        val safeTtl = ttlMs.coerceAtLeast(1_000L)
        return safeNow + safeTtl
    }

    fun isExpired(expireAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        expireAtMs > 0L && nowMs >= expireAtMs

    fun copySensitive(
        context: Context,
        text: String,
        markSensitive: Boolean = true,
        ttlMs: Long = CLIPBOARD_CLEAR_DELAY_MS
    ): Boolean {
        val appCtx = context.applicationContext
        val clipboard = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val effectiveDelayMs = ttlMs.coerceAtLeast(1_000L)
        val nowMs = System.currentTimeMillis()
        val expireAtMs = computeExpireAtMs(nowMs, effectiveDelayMs)
        return try {
            val clipData = buildClipData(SENSITIVE_CLIP_LABEL, text, markSensitive)
            clipboard.setPrimaryClip(clipData)
            lastExpireAtMs = expireAtMs
            persistGuard(appCtx, expireAtMs, SENSITIVE_CLIP_LABEL)

            clearRunnable?.let { handler.removeCallbacks(it) }
            val task = Runnable {
                checkAndClearExpiredClipboard(
                    context = appCtx,
                    isFromBackgroundReceiver = false,
                    hasWindowFocus = false
                )
            }
            clearRunnable = task
            handler.postDelayed(task, effectiveDelayMs)
            scheduleBackgroundAlarm(appCtx, expireAtMs)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearClipboard(context: Context) {
        val appCtx = context.applicationContext
        clearRunnable?.let { handler.removeCallbacks(it) }
        clearRunnable = null
        lastExpireAtMs = 0L
        clearGuard(appCtx)
        cancelBackgroundAlarm(appCtx)
        val clipboard = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        executeDoubleErase(clipboard, expectedLabel = null)
    }

    fun checkAndClearExpiredClipboard(
        context: Context,
        isFromBackgroundReceiver: Boolean = false,
        hasWindowFocus: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val guard = readGuard(appCtx)
        val expireAt = maxOf(lastExpireAtMs, guard.first)
        val expectedLabel = guard.second ?: SENSITIVE_CLIP_LABEL
        if (!isExpired(expireAt)) return

        val clipboard = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val desc = runCatching { clipboard.primaryClipDescription }.getOrNull()
        val observedLabel = desc?.label?.toString()

        // 若当前系统允许读取且已确定为用户自行复制的其他内容，立即释放占位并取消闹钟
        if (observedLabel != null && observedLabel != expectedLabel) {
            lastExpireAtMs = 0L
            clearGuard(appCtx)
            cancelBackgroundAlarm(appCtx)
            return
        }

        if (!isFromBackgroundReceiver && hasWindowFocus) {
            val hasClip = runCatching { clipboard.hasPrimaryClip() }.getOrDefault(false)
            if (!hasClip || observedLabel != expectedLabel) {
                lastExpireAtMs = 0L
                clearGuard(appCtx)
                cancelBackgroundAlarm(appCtx)
                return
            }
        }

        val shouldAttemptErase = observedLabel == expectedLabel || isFromBackgroundReceiver || hasWindowFocus
        if (shouldAttemptErase) {
            executeDoubleErase(clipboard, expectedLabel)
        }

        if (hasWindowFocus) {
            val postHasClip = runCatching { clipboard.hasPrimaryClip() }.getOrDefault(false)
            val postLabel = runCatching { clipboard.primaryClipDescription?.label?.toString() }.getOrNull()
            if (!postHasClip || postLabel != expectedLabel) {
                lastExpireAtMs = 0L
                clearGuard(appCtx)
                cancelBackgroundAlarm(appCtx)
            }
        }
    }

    private fun buildClipData(label: String, text: String, markSensitive: Boolean): ClipData {
        return ClipData.newPlainText(label, text).apply {
            if (markSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
    }

    private fun executeDoubleErase(clipboard: ClipboardManager, expectedLabel: String?) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                clipboard.clearPrimaryClip()
            } else {
                clipboard.setPrimaryClip(buildClipData("", "", markSensitive = true))
            }
            if (expectedLabel == null) {
                return
            }
            val stillSame = runCatching {
                clipboard.hasPrimaryClip() &&
                    clipboard.primaryClipDescription?.label?.toString() == expectedLabel
            }.getOrDefault(false)
            if (stillSame) {
                clipboard.setPrimaryClip(buildClipData("", "", markSensitive = true))
            }
        } catch (_: Exception) {
            // 后台受限时保留持久化到期时间，等待焦点回归即时补清
        }
    }

    private fun persistGuard(context: Context, expireAtMs: Long, expectedLabel: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_EXPIRE_AT_MS, expireAtMs)
            .putString(KEY_EXPECTED_LABEL, expectedLabel)
            .apply()
    }

    private fun readGuard(context: Context): Pair<Long, String?> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val expireAtMs = prefs.getLong(KEY_EXPIRE_AT_MS, 0L)
        val label = prefs.getString(KEY_EXPECTED_LABEL, null)
        return expireAtMs to label
    }

    private fun clearGuard(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_EXPIRE_AT_MS)
            .remove(KEY_EXPECTED_LABEL)
            .apply()
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ClipboardClearReceiver::class.java).apply {
            action = ACTION_CLEAR_EXPIRED_CLIPBOARD
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleBackgroundAlarm(context: Context, triggerAtMs: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMs, buildAlarmPendingIntent(context))
        }
    }

    private fun cancelBackgroundAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            alarmManager.cancel(buildAlarmPendingIntent(context))
        }
    }
}
