package com.jc.laclave

import com.jc.laclave.autofill.AutofillSaveDecision
import com.jc.laclave.autofill.AutofillSaveResolutionPolicy
import com.jc.laclave.autofill.PendingAutofillSaveStore
import com.jc.laclave.autofill.RecentAutofillFillTracker
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.vault.VaultRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillSaveLogicTest {

    @After
    fun tearDown() {
        PendingAutofillSaveStore.clearAll()
        RecentAutofillFillTracker.clearAll()
    }

    @Test
    fun pendingSaveStore_enforcesConsumeTtlExpiryAndCapacityWipe() {
        val target = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("https://github.com")!!)
        val token = PendingAutofillSaveStore.stage(
            target = target,
            account = "dev@gh.io",
            password = "Secret!Password",
            callingAppLabel = null,
            nowMs = 1_000L
        )
        val peeked = PendingAutofillSaveStore.peek(token, nowMs = 30_000L)
        assertNotNull(peeked)
        assertEquals("dev@gh.io", peeked!!.account)

        // 消费一次后立即移除，二次消费返回 null
        val consumed = PendingAutofillSaveStore.consume(token, nowMs = 31_000L)
        assertNotNull(consumed)
        assertNull(PendingAutofillSaveStore.peek(token, nowMs = 31_000L))

        // 超时 TTL 到期自动擦除密码数组并失效
        val expiringToken = PendingAutofillSaveStore.stage(
            target = target,
            account = "exp@gh.io",
            password = "ExpirePwd",
            callingAppLabel = null,
            nowMs = 10_000L
        )
        val stagedRef = PendingAutofillSaveStore.peek(expiringToken, nowMs = 10_000L)!!
        assertNull(PendingAutofillSaveStore.peek(expiringToken, nowMs = 10_000L + PendingAutofillSaveStore.TTL_MS))
        assertTrue(stagedRef.passwordChars.all { it == '\u0000' })

        // 超过最大容量上限淘汰最旧项并物理擦除
        val tokens = (1..(PendingAutofillSaveStore.MAX_ENTRIES + 2)).map { idx ->
            PendingAutofillSaveStore.stage(
                target = target,
                account = "u$idx@gh.io",
                password = "Pwd$idx",
                callingAppLabel = null,
                nowMs = 20_000L + idx
            )
        }
        assertNull(PendingAutofillSaveStore.peek(tokens.first(), nowMs = 20_100L))
        assertNotNull(PendingAutofillSaveStore.peek(tokens.last(), nowMs = 20_100L))
    }

    @Test
    fun saveResolutionPolicy_distinguishesNoopUpdateAndCreate() {
        val httpsTarget = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("https://accounts.github.com")!!)
        val httpTarget = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("http://insecure.example.com")!!)
        val existingNotes = listOf(
            PassNoteDto(
                id = 100L,
                title = "GitHub",
                category = "开发",
                color = "#007AFF",
                account = "dev@gh.io",
                password = "OldPassword1",
                uris = listOf("https://github.com")
            )
        )

        // 1. 密码未变化 -> AlreadyUpToDate
        val same = AutofillSaveResolutionPolicy.resolve(
            existingNotes = existingNotes,
            target = httpsTarget,
            account = "DEV@GH.IO",
            password = "OldPassword1",
            callingAppLabel = null
        )
        assertTrue(same is AutofillSaveDecision.AlreadyUpToDate)
        assertFalse((same as AutofillSaveDecision.AlreadyUpToDate).isMaskedLengthFallback)

        // 2. 同账号密码已变更 -> UpdateExisting，且保留原有绑定并追加子域（仅 HTTPS）
        val updated = AutofillSaveResolutionPolicy.resolve(
            existingNotes = existingNotes,
            target = httpsTarget,
            account = "dev@gh.io",
            password = "NewPassword2",
            callingAppLabel = null
        )
        assertTrue(updated is AutofillSaveDecision.UpdateExisting)
        assertEquals(
            listOf("https://github.com", "https://accounts.github.com"),
            (updated as AutofillSaveDecision.UpdateExisting).mergedUris
        )

        // 3. 新账号 + HTTP 站点 -> CreateNew 但不自动绑定不安全 HTTP
        val createdHttp = AutofillSaveResolutionPolicy.resolve(
            existingNotes = existingNotes,
            target = httpTarget,
            account = "new@example.com",
            password = "Pass!3",
            callingAppLabel = null
        )
        assertTrue(createdHttp is AutofillSaveDecision.CreateNew)
        val newDecision = createdHttp as AutofillSaveDecision.CreateNew
        assertEquals("Example", newDecision.suggestedTitle)
        assertTrue(newDecision.initialUris.isEmpty())
    }

    @Test
    fun mergeNotesPreservingUris_neverWipesExistingBindingsOnLegacyBackupImport() {
        val localNotes = listOf(
            PassNoteDto(
                id = 500L,
                title = "Bank",
                category = "银行",
                color = "#FF3B30",
                account = "u1",
                password = "p1",
                uris = listOf("https://bank.com", "androidapp://com.bank.app")
            )
        )
        // 老版本备份无 uris（空列表）
        val legacyImported = listOf(
            PassNoteDto(
                id = 500L,
                title = "Bank Updated",
                category = "银行",
                color = "#FF3B30",
                account = "u1",
                password = "p1_new",
                uris = emptyList()
            ),
            PassNoteDto(
                id = 501L,
                title = "New Site",
                category = "其他",
                color = "#5AC8FA",
                account = "u2",
                password = "p2",
                uris = listOf("WWW.GITLAB.COM")
            )
        )

        val merged = VaultRepository.mergeNotesPreservingUris(localNotes, legacyImported)
        assertEquals(2, merged.size)
        assertEquals("p1_new", merged[0].password)
        assertEquals(listOf("https://bank.com", "androidapp://com.bank.app"), merged[0].uris)
        assertEquals(listOf("https://gitlab.com"), merged[1].uris)
    }

    @Test
    fun maskedPasswordScenarios_enforceSilentExistingFillAllowCompletionAndRequireManualOnNewSignup() {
        val atomicTarget = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("https://atomicmail.io")!!)
        val existingNotes = listOf(
            PassNoteDto(
                id = 888L,
                title = "AtomicMail",
                category = "邮箱",
                color = "#007AFF",
                account = "alice@atomicmail.io",
                password = "OldPass9!", // 9 chars
                uris = listOf("https://atomicmail.io")
            )
        )

        // 1. 老账号自动填充显示为等长掩码、一字未改登录：60s 内存指纹用后即焚命中 + 超时后等长兜底 AlreadyUpToDate
        RecentAutofillFillTracker.recordFill(
            targetCanonicalUri = atomicTarget.canonicalUri,
            account = "alice@atomicmail.io",
            passwordLength = 9,
            elapsedRealtimeMs = 1_000L
        )
        assertTrue(
            RecentAutofillFillTracker.consumeIfMatchesMaskedUnchanged(
                targetCanonicalUri = atomicTarget.canonicalUri,
                account = "ALICE@ATOMICMAIL.IO",
                observedPasswordLength = 9,
                elapsedRealtimeMs = 45_000L
            )
        )
        // 用后即焚：同一指纹不得二次复用
        assertFalse(
            RecentAutofillFillTracker.consumeIfMatchesMaskedUnchanged(
                targetCanonicalUri = atomicTarget.canonicalUri,
                account = "alice@atomicmail.io",
                observedPasswordLength = 9,
                elapsedRealtimeMs = 46_000L
            )
        )
        // 超过 60s 过期后解锁兜底仍可判为 AlreadyUpToDate，绝不弹更新窗
        RecentAutofillFillTracker.recordFill(
            targetCanonicalUri = atomicTarget.canonicalUri,
            account = "alice@atomicmail.io",
            passwordLength = 9,
            elapsedRealtimeMs = 1_000L
        )
        assertFalse(
            RecentAutofillFillTracker.consumeIfMatchesMaskedUnchanged(
                targetCanonicalUri = atomicTarget.canonicalUri,
                account = "alice@atomicmail.io",
                observedPasswordLength = 9,
                elapsedRealtimeMs = 61_000L
            )
        )
        val fallbackSame = AutofillSaveResolutionPolicy.resolve(
            existingNotes = existingNotes,
            target = atomicTarget,
            account = "alice@atomicmail.io",
            password = "•••••••••",
            callingAppLabel = null
        )
        assertTrue(fallbackSame is AutofillSaveDecision.AlreadyUpToDate)
        assertTrue((fallbackSame as AutofillSaveDecision.AlreadyUpToDate).isMaskedLengthFallback)

        // 2. 老账号密码少一位、填充后手动补全一位登录（无论明文还是带尾字掩码）：均正常走 UpdateExisting 更新
        val completedPlain = AutofillSaveResolutionPolicy.resolve(
            existingNotes = existingNotes,
            target = atomicTarget,
            account = "alice@atomicmail.io",
            password = "OldPass9!Q",
            callingAppLabel = null
        )
        assertTrue(completedPlain is AutofillSaveDecision.UpdateExisting)
        assertFalse(AutofillSaveResolutionPolicy.isSuspectedMaskedPassword("OldPass9!Q"))

        assertFalse(
            RecentAutofillFillTracker.consumeIfMatchesMaskedUnchanged(
                targetCanonicalUri = atomicTarget.canonicalUri,
                account = "alice@atomicmail.io",
                observedPasswordLength = 10,
                elapsedRealtimeMs = 10_000L
            )
        )
        val completedMasked = AutofillSaveResolutionPolicy.resolve(
            existingNotes = existingNotes,
            target = atomicTarget,
            account = "alice@atomicmail.io",
            password = "•••••••••Q",
            callingAppLabel = null
        )
        assertTrue(completedMasked is AutofillSaveDecision.UpdateExisting)

        // 3. 新网站正常明文注册/登录（含高强度星号 * 密码）：不误判为掩码，正常 CreateNew
        assertFalse(AutofillSaveResolutionPolicy.isSuspectedMaskedPassword("Strong*Pass*123"))
        val newPlainSite = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("https://newsite.org")!!)
        val plainSignup = AutofillSaveResolutionPolicy.resolve(
            existingNotes = existingNotes,
            target = newPlainSite,
            account = "bob@newsite.org",
            password = "Strong*Pass*123",
            callingAppLabel = null
        )
        assertTrue(plainSignup is AutofillSaveDecision.CreateNew)

        // 4. 新账号注册且遇到纯圆点掩码或操作过快尾字残余（•••••••• / ••••••••Q）：识别为掩码并放行至确认页手动输入
        assertTrue(AutofillSaveResolutionPolicy.isSuspectedMaskedPassword("••••••••"))
        assertTrue(AutofillSaveResolutionPolicy.isSuspectedMaskedPassword("••••••••Q"))
        val maskedSignup = AutofillSaveResolutionPolicy.resolve(
            existingNotes = existingNotes,
            target = atomicTarget,
            account = "newreg@atomicmail.io",
            password = "••••••••Q",
            callingAppLabel = null
        )
        assertTrue(maskedSignup is AutofillSaveDecision.CreateNew)
        val stagedMasked = PendingAutofillSaveStore.stage(
            target = atomicTarget,
            account = "newreg@atomicmail.io",
            password = "••••••••Q",
            callingAppLabel = null,
            isSuspectedMaskedPassword = true
        )
        assertTrue(PendingAutofillSaveStore.peek(stagedMasked)!!.isSuspectedMaskedPassword)
    }
}

