package com.jc.laclave.core.security

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 自动锁定与自动退出调度引擎 (100% 复刻 v1.1.5 规则):
 * - 切后台超过 8 秒回前台自动锁定 (系统文件选择器 Intent 期间豁免)
 * - 前台无操作锁定：新建密码抽屉展开时 60 秒，其余场景 40 秒
 * - 前台超时锁定后若 10 秒内无重新解锁操作，触发自动退出
 */
class AutoLockCoordinator(
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onLock: (isAutoLocked: Boolean) -> Unit,
    private val onAutoExit: () -> Unit
) {
    companion object {
        const val BACKGROUND_LOCK_TIMEOUT_MS = 8_000L
        const val INACTIVITY_DEFAULT_MS = 40_000L
        const val INACTIVITY_NEW_ENTRY_MS = 60_000L
        const val POST_LOCK_AUTO_EXIT_MS = 10_000L
        private const val ACTIVITY_DEBOUNCE_MS = 500L
    }

    private var inactivityJob: Job? = null
    private var autoExitJob: Job? = null
    private var backgroundLockJob: Job? = null
    private var backgroundTimestampMs: Long = 0L
    private var lastUserActivityMs: Long = 0L

    @Volatile
    var isSystemIntentActive: Boolean = false

    fun onUnlocked(isNewEntryDrawerOpen: Boolean) {
        autoExitJob?.cancel()
        autoExitJob = null
        lastUserActivityMs = clock()
        scheduleInactivityLock(isNewEntryDrawerOpen)
    }

    fun onUserActivity(isAuthenticated: Boolean, isNewEntryDrawerOpen: Boolean) {
        // 自动锁屏后 10s 自动退出倒计时期间，用户一旦触屏唤醒即刻取消退出
        autoExitJob?.cancel()
        autoExitJob = null
        if (!isAuthenticated) return
        val now = clock()
        if (now - lastUserActivityMs < ACTIVITY_DEBOUNCE_MS && inactivityJob?.isActive == true) {
            return
        }
        lastUserActivityMs = now
        scheduleInactivityLock(isNewEntryDrawerOpen)
    }

    fun onSceneChanged(isAuthenticated: Boolean, isNewEntryDrawerOpen: Boolean) {
        if (!isAuthenticated) return
        autoExitJob?.cancel()
        autoExitJob = null
        scheduleInactivityLock(isNewEntryDrawerOpen)
    }

    fun onAppBackground() {
        backgroundTimestampMs = clock()
        inactivityJob?.cancel()
        autoExitJob?.cancel()
        backgroundLockJob?.cancel()
        backgroundLockJob = if (!isSystemIntentActive) {
            scope.launch {
                delay(BACKGROUND_LOCK_TIMEOUT_MS)
                if (!isSystemIntentActive && backgroundTimestampMs > 0L) {
                    backgroundTimestampMs = 0L
                    onLockedCleanup()
                    onLock(false)
                }
            }
        } else {
            null
        }
    }

    fun onAppForeground() {
        backgroundLockJob?.cancel()
        backgroundLockJob = null
        val elapsed = if (backgroundTimestampMs > 0L) clock() - backgroundTimestampMs else 0L
        val shouldLock = backgroundTimestampMs > 0L &&
            elapsed > BACKGROUND_LOCK_TIMEOUT_MS &&
            !isSystemIntentActive

        backgroundTimestampMs = 0L
        isSystemIntentActive = false

        if (shouldLock) {
            onLockedCleanup()
            onLock(false)
        }
    }

    fun onLockedCleanup() {
        inactivityJob?.cancel()
        inactivityJob = null
        autoExitJob?.cancel()
        autoExitJob = null
        backgroundLockJob?.cancel()
        backgroundLockJob = null
    }

    private fun scheduleInactivityLock(isNewEntryDrawerOpen: Boolean) {
        inactivityJob?.cancel()
        val timeoutMs = if (isNewEntryDrawerOpen) INACTIVITY_NEW_ENTRY_MS else INACTIVITY_DEFAULT_MS
        inactivityJob = scope.launch {
            delay(timeoutMs)
            onLock(true)
            autoExitJob?.cancel()
            autoExitJob = scope.launch {
                delay(POST_LOCK_AUTO_EXIT_MS)
                onAutoExit()
            }
        }
    }
}

