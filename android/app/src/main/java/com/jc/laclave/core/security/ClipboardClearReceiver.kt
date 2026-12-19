package com.jc.laclave.core.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 非导出剪贴板到期清理广播接收器：
 * 配合 AlarmManager.set(RTC_WAKEUP) 穿透系统后台进程冻结，并在后台受限时保留到期标记等待窗口获焦补清。
 */
class ClipboardClearReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != SecureClipboardManager.ACTION_CLEAR_EXPIRED_CLIPBOARD) {
            return
        }
        SecureClipboardManager.checkAndClearExpiredClipboard(
            context = context.applicationContext,
            isFromBackgroundReceiver = true,
            hasWindowFocus = false
        )
    }
}

