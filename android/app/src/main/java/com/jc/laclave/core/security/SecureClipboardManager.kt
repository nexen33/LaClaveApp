package com.jc.laclave.core.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/**
 * 原生隐私剪贴板管理器：
 * 1. Android 13+ 标记 EXTRA_IS_SENSITIVE 隐藏系统明文预览气泡
 * 2. 60 秒自动清空，并保留 onResume Doze 休眠兜底补偿清理
 */
object SecureClipboardManager {

    const val SENSITIVE_CLIP_LABEL = "LaClave:Secret"
    const val CLIPBOARD_CLEAR_DELAY_MS = 60_000L

    private val handler = Handler(Looper.getMainLooper())
    private var lastCopiedTimestamp: Long = 0L
    private var clearRunnable: Runnable? = null

    fun copySensitive(context: Context, text: String, markSensitive: Boolean = true): Boolean {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        return try {
            val clipData = ClipData.newPlainText(SENSITIVE_CLIP_LABEL, text)
            if (markSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clipData.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            clipboard.setPrimaryClip(clipData)
            lastCopiedTimestamp = System.currentTimeMillis()

            clearRunnable?.let { handler.removeCallbacks(it) }
            val task = Runnable { clearClipboardInternal(context.applicationContext) }
            clearRunnable = task
            handler.postDelayed(task, CLIPBOARD_CLEAR_DELAY_MS)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearClipboard(context: Context) {
        clearRunnable?.let { handler.removeCallbacks(it) }
        clearRunnable = null
        clearClipboardInternal(context.applicationContext)
    }

    fun checkAndClearExpiredClipboard(context: Context) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val now = System.currentTimeMillis()
        if (lastCopiedTimestamp > 0L && now - lastCopiedTimestamp >= CLIPBOARD_CLEAR_DELAY_MS) {
            val desc = clipboard.primaryClipDescription
            if (clipboard.hasPrimaryClip() && desc?.label == SENSITIVE_CLIP_LABEL) {
                clearClipboardInternal(context.applicationContext)
            }
        }
    }

    private fun clearClipboardInternal(context: Context) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                clipboard.clearPrimaryClip()
            } else {
                clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
            }
            lastCopiedTimestamp = 0L
        } catch (_: Exception) {
            // 忽略后台剪贴板访问限制异常
        }
    }
}

