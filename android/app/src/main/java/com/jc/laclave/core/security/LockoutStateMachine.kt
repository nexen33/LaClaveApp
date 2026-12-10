package com.jc.laclave.core.security

import com.jc.laclave.core.crypto.LockoutStateDto
import kotlin.math.ceil

data class LockStatus(
    val isLocked: Boolean,
    val remainingSeconds: Int
)

/**
 * 防暴力破解梯度锁定状态机 (100% 复刻 v1.1.5 策略):
 * - 1~4 次失败: 不锁定
 * - 第 5 次失败: 锁定 60 秒
 * - 6~9 次失败: 容错窗口，不锁定
 * - 第 10 次及以上失败: 锁定 180 秒
 * - 验证成功: 立即清零
 */
object LockoutStateMachine {

    const val LOCKOUT_5_FAILURES_MS = 60_000L
    const val LOCKOUT_10_FAILURES_MS = 180_000L

    fun checkIsLocked(
        state: LockoutStateDto,
        nowMs: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long? = null,
        bootCount: Int? = null
    ): LockStatus {
        val sameBoot = bootCount == null || state.bootCount == 0 || state.bootCount == bootCount
        val monotonicRemainingMs = if (
            elapsedRealtimeMs != null &&
            state.lockedElapsedDeadlineMs > 0L &&
            sameBoot
        ) {
            state.lockedElapsedDeadlineMs - elapsedRealtimeMs
        } else null

        val remainingMs = monotonicRemainingMs ?: (state.lockedUntil - nowMs)
        if (remainingMs > 0L) {
            val remaining = ceil(remainingMs / 1000.0).toInt().coerceAtLeast(1)
            return LockStatus(isLocked = true, remainingSeconds = remaining)
        }
        return LockStatus(isLocked = false, remainingSeconds = 0)
    }

    fun recordFailedAttempt(
        currentState: LockoutStateDto,
        nowMs: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long? = null,
        bootCount: Int? = null
    ): Pair<LockoutStateDto, LockStatus> {
        val newAttempts = currentState.failedAttempts + 1
        val lockDurationMs = when {
            newAttempts >= 10 -> LOCKOUT_10_FAILURES_MS
            newAttempts == 5 -> LOCKOUT_5_FAILURES_MS
            else -> 0L
        }
        val newLockedUntil = if (lockDurationMs > 0L) nowMs + lockDurationMs else 0L
        val newElapsedDeadline = if (lockDurationMs > 0L && elapsedRealtimeMs != null) {
            elapsedRealtimeMs + lockDurationMs
        } else 0L
        val newBootCount = if (lockDurationMs > 0L && bootCount != null) bootCount else 0
        val newState = LockoutStateDto(
            failedAttempts = newAttempts,
            lockedUntil = newLockedUntil,
            lockedElapsedDeadlineMs = newElapsedDeadline,
            bootCount = newBootCount
        )
        return newState to checkIsLocked(newState, nowMs, elapsedRealtimeMs, bootCount)
    }

    fun recordSuccess(): LockoutStateDto = LockoutStateDto(failedAttempts = 0, lockedUntil = 0L)
}

