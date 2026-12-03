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

    fun checkIsLocked(state: LockoutStateDto, nowMs: Long = System.currentTimeMillis()): LockStatus {
        if (state.lockedUntil > nowMs) {
            val remaining = ceil((state.lockedUntil - nowMs) / 1000.0).toInt().coerceAtLeast(1)
            return LockStatus(isLocked = true, remainingSeconds = remaining)
        }
        return LockStatus(isLocked = false, remainingSeconds = 0)
    }

    fun recordFailedAttempt(
        currentState: LockoutStateDto,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<LockoutStateDto, LockStatus> {
        val newAttempts = currentState.failedAttempts + 1
        val newLockedUntil = when {
            newAttempts >= 10 -> nowMs + LOCKOUT_10_FAILURES_MS
            newAttempts == 5 -> nowMs + LOCKOUT_5_FAILURES_MS
            else -> 0L
        }
        val newState = LockoutStateDto(
            failedAttempts = newAttempts,
            lockedUntil = newLockedUntil
        )
        return newState to checkIsLocked(newState, nowMs)
    }

    fun recordSuccess(): LockoutStateDto = LockoutStateDto(failedAttempts = 0, lockedUntil = 0L)
}

