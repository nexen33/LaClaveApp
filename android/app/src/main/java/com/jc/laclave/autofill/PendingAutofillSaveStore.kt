package com.jc.laclave.autofill

import android.os.SystemClock
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.crypto.AesGcmCipher
import java.util.Locale
import java.util.UUID

/**
 * 进程内敏感保存暂存载荷（明文密码使用 CharArray 保管，消费或过期后立即物理清零）
 */
class StagedSavePayload(
    val target: ParsedAutofillTarget,
    val account: String,
    val passwordChars: CharArray,
    val callingAppLabel: String?,
    val createdAtMs: Long,
    val isSuspectedMaskedPassword: Boolean = false
)

/**
 * 进程内存 60 秒用后即焚填充指纹仓库（仅存目标 URI、账号 SHA-256 哈希、密码长度与单调时钟，严禁保存明文密码）
 */
object RecentAutofillFillTracker {

    const val TTL_MS = 60_000L
    private const val MAX_RECORDS = 8

    private data class FillFingerprint(
        val targetCanonicalUri: String,
        val accountHash: String,
        val passwordLength: Int,
        val filledAtElapsedMs: Long
    )

    private val lock = Any()
    private val records = ArrayDeque<FillFingerprint>(MAX_RECORDS)

    fun recordFill(
        targetCanonicalUri: String,
        account: String,
        passwordLength: Int,
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime()
    ) {
        if (targetCanonicalUri.isBlank() || passwordLength <= 0) return
        val normalizedAccount = account.trim().lowercase(Locale.US)
        val accountHash = if (normalizedAccount.isNotEmpty()) AesGcmCipher.computeSha256Hex(normalizedAccount) else ""
        synchronized(lock) {
            purgeExpiredLocked(elapsedRealtimeMs)
            records.removeAll { it.targetCanonicalUri == targetCanonicalUri && it.accountHash == accountHash }
            while (records.size >= MAX_RECORDS) {
                records.removeFirstOrNull()
            }
            records.addLast(
                FillFingerprint(
                    targetCanonicalUri = targetCanonicalUri,
                    accountHash = accountHash,
                    passwordLength = passwordLength,
                    filledAtElapsedMs = elapsedRealtimeMs
                )
            )
        }
    }

    fun consumeIfMatchesMaskedUnchanged(
        targetCanonicalUri: String,
        account: String,
        observedPasswordLength: Int,
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        if (targetCanonicalUri.isBlank() || observedPasswordLength <= 0) return false
        val normalizedAccount = account.trim().lowercase(Locale.US)
        val observedHash = if (normalizedAccount.isNotEmpty()) AesGcmCipher.computeSha256Hex(normalizedAccount) else ""
        synchronized(lock) {
            purgeExpiredLocked(elapsedRealtimeMs)
            val idx = records.indexOfFirst { rec ->
                rec.targetCanonicalUri == targetCanonicalUri &&
                    rec.passwordLength == observedPasswordLength &&
                    (observedHash.isEmpty() || rec.accountHash == observedHash)
            }
            if (idx >= 0) {
                records.removeAt(idx)
                return true
            }
            return false
        }
    }

    fun clearAll() {
        synchronized(lock) {
            records.clear()
        }
    }

    private fun purgeExpiredLocked(nowElapsedMs: Long) {
        while (records.isNotEmpty()) {
            val first = records.first()
            if (nowElapsedMs - first.filledAtElapsedMs >= TTL_MS) {
                records.removeFirst()
            } else {
                break
            }
        }
    }
}

/**
 * 进程内一次性 UUID 暂存仓库：严禁将密码/账号写入 Intent Extra 跨 Binder 传递
 */
object PendingAutofillSaveStore {

    const val TTL_MS = 60_000L
    const val MAX_ENTRIES = 8

    private val lock = Any()
    private val entries = LinkedHashMap<String, StagedSavePayload>()

    fun stage(
        target: ParsedAutofillTarget,
        account: String,
        password: String,
        callingAppLabel: String?,
        nowMs: Long = System.currentTimeMillis(),
        isSuspectedMaskedPassword: Boolean = false
    ): String = synchronized(lock) {
        purgeExpiredLocked(nowMs)
        while (entries.size >= MAX_ENTRIES) {
            val oldestKey = entries.entries.firstOrNull()?.key ?: break
            val removed = entries.remove(oldestKey)
            AesGcmCipher.wipe(removed?.passwordChars)
        }
        val token = UUID.randomUUID().toString()
        entries[token] = StagedSavePayload(
            target = target,
            account = account.trim(),
            passwordChars = password.toCharArray(),
            callingAppLabel = callingAppLabel,
            createdAtMs = nowMs,
            isSuspectedMaskedPassword = isSuspectedMaskedPassword
        )
        token
    }

    fun peek(token: String, nowMs: Long = System.currentTimeMillis()): StagedSavePayload? = synchronized(lock) {
        purgeExpiredLocked(nowMs)
        entries[token]
    }

    fun consume(token: String, nowMs: Long = System.currentTimeMillis()): StagedSavePayload? = synchronized(lock) {
        purgeExpiredLocked(nowMs)
        entries.remove(token)
    }

    fun discard(token: String) {
        synchronized(lock) {
            val removed = entries.remove(token)
            AesGcmCipher.wipe(removed?.passwordChars)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            entries.values.forEach { AesGcmCipher.wipe(it.passwordChars) }
            entries.clear()
        }
    }

    private fun purgeExpiredLocked(nowMs: Long) {
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (nowMs - entry.value.createdAtMs >= TTL_MS) {
                AesGcmCipher.wipe(entry.value.passwordChars)
                it.remove()
            }
        }
    }
}

