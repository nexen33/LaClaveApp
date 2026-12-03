package com.jc.laclave

import com.jc.laclave.core.crypto.LockoutStateDto
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.security.AutoLockCoordinator
import com.jc.laclave.core.security.LockoutStateMachine
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.parser.SmartParagraphParser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityStateMachineTest {

    @Test
    fun lockoutStateMachine_enforcesExactThresholdsAndResetsOnSuccess() {
        var state = LockoutStateDto()
        val t0 = 1_000_000L

        // 1~4 次失败不锁定
        repeat(4) {
            val (next, status) = LockoutStateMachine.recordFailedAttempt(state, t0)
            state = next
            assertFalse(status.isLocked)
        }
        assertEquals(4, state.failedAttempts)

        // 第 5 次失败触发 60 秒锁定
        val (s5, status5) = LockoutStateMachine.recordFailedAttempt(state, t0)
        state = s5
        assertTrue(status5.isLocked)
        assertEquals(60, status5.remainingSeconds)

        // 60 秒后解锁
        assertFalse(LockoutStateMachine.checkIsLocked(state, t0 + 60_000L).isLocked)

        // 6~9 次失败为容错窗口，不触发锁定
        repeat(4) {
            val (next, status) = LockoutStateMachine.recordFailedAttempt(state, t0 + 61_000L)
            state = next
            assertFalse(status.isLocked)
        }
        assertEquals(9, state.failedAttempts)

        // 第 10 次失败触发 180 秒锁定
        val (s10, status10) = LockoutStateMachine.recordFailedAttempt(state, t0 + 62_000L)
        state = s10
        assertTrue(status10.isLocked)
        assertEquals(180, status10.remainingSeconds)

        // 成功验证立即清零
        val reset = LockoutStateMachine.recordSuccess()
        assertEquals(0, reset.failedAttempts)
        assertEquals(0L, reset.lockedUntil)
    }

    @Test
    fun vaultCryptoMapper_encryptsEachFieldWithDistinctIv_andCanonicalSha256Matches() {
        val dek = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val note1 = PassNoteDto(
            id = 2001L,
            title = "GitHub",
            category = "开发",
            color = "#007AFF",
            account = "dev@laclave.org",
            password = "My!Password#2026",
            extra = "backup codes"
        )
        val note2 = PassNoteDto(
            id = 1001L,
            title = "银行卡",
            category = "",
            color = null,
            account = "62258888",
            password = null,
            extra = null,
            updatedAt = null
        )

        val e1 = VaultCryptoMapper.toEntity(note1, dek)
        val e2 = VaultCryptoMapper.toEntity(note2, dek)

        // 同一字段加密前后密文与明文隔离，且不同字段使用不同随机 IV
        assertFalse(e1.titleEnc.contains("GitHub"))
        assertFalse(e1.passwordEnc!!.contains("My!Password#2026"))
        assertNotEquals(e1.titleEnc.substringBefore(':'), e1.accountEnc.substringBefore(':'))

        val restored = listOf(
            VaultCryptoMapper.toDto(e1, dek),
            VaultCryptoMapper.toDto(e2, dek)
        )

        // 顺序无关的规范 SHA-256 必须 100% 吻合
        val sourceHash = VaultCryptoMapper.computeCanonicalNotesSha256(listOf(note1, note2))
        val restoredHash = VaultCryptoMapper.computeCanonicalNotesSha256(restored)
        assertEquals(sourceHash, restoredHash)
    }

    @Test
    fun smartParagraphParser_parsesMultiBlocksAndStripsPrefixes() {
        val raw = """
            微信
            账号：wx_alice
            密码: Pwd#111
            绑定手机号 1380000

            GitHub
            Account: alice@github.com
            Password：Gh!222

            不足三行应被忽略
            second_line
        """.trimIndent()

        val parsed = SmartParagraphParser.parse(
            rawText = raw,
            existingUncategorizedColor = "#5AC8FA",
            baseTimestampMs = 5000L
        )

        assertEquals(2, parsed.size)
        assertEquals(5000L, parsed[0].id)
        assertEquals("微信", parsed[0].title)
        assertEquals("wx_alice", parsed[0].account)
        assertEquals("Pwd#111", parsed[0].password)
        assertEquals("绑定手机号 1380000", parsed[0].extra)
        assertEquals("未分类", parsed[0].category)
        assertEquals("#5AC8FA", parsed[0].color)

        assertEquals(5001L, parsed[1].id)
        assertEquals("GitHub", parsed[1].title)
        assertEquals("alice@github.com", parsed[1].account)
        assertEquals("Gh!222", parsed[1].password)
        assertEquals("", parsed[1].extra)
    }

    @Test
    fun autoLockCoordinator_enforcesInactivityAndBackgroundTimeouts() = runTest {
        var now = 10_000L
        var lockCount = 0
        var lastIsAutoLock: Boolean? = null
        var exitCount = 0

        val coordinator = AutoLockCoordinator(
            scope = this,
            clock = { now },
            onLock = { auto ->
                lockCount++
                lastIsAutoLock = auto
            },
            onAutoExit = { exitCount++ }
        )

        // 1. 常规页面无操作 40s 锁定 + 再 10s 自动退出
        coordinator.onUnlocked(isNewEntryDrawerOpen = false)
        advanceTimeBy(39_999L)
        runCurrent()
        assertEquals(0, lockCount)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, lockCount)
        assertEquals(true, lastIsAutoLock)
        assertEquals(0, exitCount)

        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(1, exitCount)

        // 2. 新建抽屉场景延长至 60s；锁屏后 10s 内触屏唤醒必须取消自动退出
        coordinator.onUnlocked(isNewEntryDrawerOpen = true)
        advanceTimeBy(59_999L)
        runCurrent()
        assertEquals(1, lockCount)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(2, lockCount)

        advanceTimeBy(5_000L)
        coordinator.onUserActivity(isAuthenticated = false, isNewEntryDrawerOpen = false)
        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(1, exitCount)
        coordinator.onLockedCleanup()

        // 3. 切后台 <= 8s 不锁定；> 8s 且非 SAF Intent 锁定；SAF Intent 豁免
        coordinator.onAppBackground()
        now += 7_000L
        coordinator.onAppForeground()
        assertEquals(2, lockCount)

        coordinator.isSystemIntentActive = true
        coordinator.onAppBackground()
        now += 20_000L
        coordinator.onAppForeground()
        assertEquals(2, lockCount)

        coordinator.onAppBackground()
        now += 8_001L
        coordinator.onAppForeground()
        assertEquals(3, lockCount)
        assertEquals(false, lastIsAutoLock)
    }
}

