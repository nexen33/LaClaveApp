package com.jc.laclave.core.security

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 自动锁定与自动退出调度引擎：
 * - 切后台超过自定义阈值（默认 8 秒，范围 5–60 秒）自动锁定（系统文件选择器等外部 Intent 期间豁免）
 * - 前台无操作锁定：自定义阈值（默认 40 秒，范围 10–180 秒）；新建密码抽屉在设定 < 60 秒时维持 60 秒宽容基线
 * - 前台超时锁定后若 10 秒内无重新解锁操作，触发自动退出
 */
class AutoLockCoordinator(
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onLock: (isAutoLocked: Boolean) -> Unit,
    private val onAutoExit: () -> Unit
) {
    companion object {
        const val MIN_FOREGROUND_SECONDS = 10
        const val MAX_FOREGROUND_SECONDS = 180
        const val DEFAULT_FOREGROUND_SECONDS = 40
        const val MIN_BACKGROUND_SECONDS = 5
        const val MAX_BACKGROUND_SECONDS = 60
        const val DEFAULT_BACKGROUND_SECONDS = 8

        const val BACKGROUND_LOCK_TIMEOUT_MS = DEFAULT_BACKGROUND_SECONDS * 1_000L
        const val INACTIVITY_DEFAULT_MS = DEFAULT_FOREGROUND_SECONDS * 1_000L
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
    var foregroundTimeoutMs: Long = INACTIVITY_DEFAULT_MS
        private set

    @Volatile
    var backgroundTimeoutMs: Long = BACKGROUND_LOCK_TIMEOUT_MS
        private set

    @Volatile
    var isSystemIntentActive: Boolean = false

    fun updateTimeouts(
        foregroundSeconds: Int,
        backgroundSeconds: Int,
        isAuthenticated: Boolean,
        isNewEntryDrawerOpen: Boolean
    ) {
        val nextFgMs = foregroundSeconds.coerceIn(MIN_FOREGROUND_SECONDS, MAX_FOREGROUND_SECONDS) * 1_000L
        val nextBgMs = backgroundSeconds.coerceIn(MIN_BACKGROUND_SECONDS, MAX_BACKGROUND_SECONDS) * 1_000L
        val fgChanged = foregroundTimeoutMs != nextFgMs
        foregroundTimeoutMs = nextFgMs
        backgroundTimeoutMs = nextBgMs
        if (fgChanged && isAuthenticated && backgroundTimestampMs == 0L) {
            lastUserActivityMs = clock()
            scheduleInactivityLock(isNewEntryDrawerOpen)
        }
    }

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
        val bgTimeoutMs = backgroundTimeoutMs
        backgroundLockJob = if (!isSystemIntentActive) {
            scope.launch {
                delay(bgTimeoutMs)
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

    fun onAppForeground(
        isAuthenticated: Boolean = false,
        isNewEntryDrawerOpen: Boolean = false
    ) {
        backgroundLockJob?.cancel()
        backgroundLockJob = null
        val elapsed = if (backgroundTimestampMs > 0L) clock() - backgroundTimestampMs else 0L
        val shouldLock = backgroundTimestampMs > 0L &&
            elapsed > backgroundTimeoutMs &&
            !isSystemIntentActive

        backgroundTimestampMs = 0L
        isSystemIntentActive = false

        if (shouldLock) {
            onLockedCleanup()
            onLock(false)
        } else if (isAuthenticated) {
            lastUserActivityMs = clock()
            scheduleInactivityLock(isNewEntryDrawerOpen)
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
        val timeoutMs = if (isNewEntryDrawerOpen) {
            maxOf(foregroundTimeoutMs, INACTIVITY_NEW_ENTRY_MS)
        } else {
            foregroundTimeoutMs
        }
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

