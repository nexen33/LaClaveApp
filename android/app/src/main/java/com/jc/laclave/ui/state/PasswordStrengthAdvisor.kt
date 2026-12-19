package com.jc.laclave.ui.state

import android.content.Context
import com.jc.laclave.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Arrays
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.ln

/**
 * 纯离线密码安全度与弱模式评估引擎：
 * - 零外部依赖，惰性加载预排序 64-bit FNV-1a 哈希高频弱密词典（零 String 分配、零运行期排序）
 * - 叠加 Leet 变形归一化、去前后缀数字/年份/符号词根检测、键盘滑行、连续/重复模式及有效熵评估
 */
object PasswordStrengthAdvisor {

    private const val FNV_OFFSET_BASIS: Long = -3750763034362895579L // 0xcbf29ce484222325UL
    private const val FNV_PRIME: Long = 1099511628211L               // 0x100000001b3UL

    private val loadMutex = Mutex()
    @Volatile
    private var sortedHashes: LongArray = LongArray(0)
    @Volatile
    private var loadAttempts: Int = 0

    private val _isDictionaryLoaded = MutableStateFlow(false)
    val isDictionaryLoaded: StateFlow<Boolean> = _isDictionaryLoaded.asStateFlow()

    // 冷启动字典尚未完成加载前的极轻量兜底高频词集合
    private val inlineFallbackWeakSet: Set<String> = hashSetOf(
        "123456", "12345678", "123456789", "1234567890", "password", "qwerty", "abc123",
        "111111", "000000", "666666", "888888", "5201314", "1314520", "admin", "admin123",
        "root", "letmein", "welcome", "iloveyou", "monkey", "dragon", "qwertyuiop",
        "asdfghjkl", "zxcvbnm", "1q2w3e4r", "1qaz2wsx", "passw0rd", "woaini", "mima123"
    )

    private val KEYBOARD_ROWS = listOf(
        "1234567890",
        "0987654321",
        "qwertyuiop",
        "poiuytrewq",
        "asdfghjkl",
        "lkjhgfdsa",
        "zxcvbnm",
        "mnbvcxz",
        "1qaz2wsx3edc4rfv",
        "qazwsxedcrfvtgb"
    )

    private val YEAR_REGEX = Regex("""(19\d{2}|20[0-3]\d)""")
    private val EDGE_DECORATION_REGEX = Regex("""^[\d\W_]+|[\d\W_]+$""")

    /**
     * 后台单飞加载应用内置弱密词典资源，完成后自动广播状态驱动 UI 静默重算
     */
    suspend fun ensureLoaded(context: Context) {
        if (_isDictionaryLoaded.value || loadAttempts >= 2) return
        val appCtx = context.applicationContext
        loadFromStream { appCtx.resources.openRawResource(R.raw.weak_passwords_fnv64) }
    }

    /**
     * 可测试通用流式加载入口：直接将预排序大端 8-byte 二进制序列读入原始 LongArray
     */
    suspend fun loadFromStream(streamProvider: () -> InputStream): Boolean {
        if (_isDictionaryLoaded.value) return true
        return loadMutex.withLock {
            if (_isDictionaryLoaded.value) return@withLock true
            loadAttempts++
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    streamProvider().use { raw ->
                        GZIPInputStream(BufferedInputStream(raw, 16 * 1024)).use { gz ->
                            val out = ByteArrayOutputStream(300 * 1024)
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val read = gz.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                            }
                            val allBytes = out.toByteArray()
                            val count = allBytes.size / 8
                            val arr = LongArray(count)
                            val bb = ByteBuffer.wrap(allBytes, 0, count * 8).order(ByteOrder.BIG_ENDIAN)
                            bb.asLongBuffer().get(arr)
                            arr
                        }
                    }
                }.getOrNull()
            }
            if (loaded != null && loaded.isNotEmpty()) {
                // 先完成完整构造后再发布至 @Volatile 引用，保证跨线程可见性
                sortedHashes = loaded
                _isDictionaryLoaded.value = true
                true
            } else {
                false
            }
        }
    }

    internal fun fnv1a64Signed(text: String): Long {
        val bytes = text.toByteArray(Charsets.UTF_8)
        var hash = FNV_OFFSET_BASIS
        for (b in bytes) {
            // 必须使用无符号字节掩码，防止非 ASCII / 中文 UTF-8 字节发生符号位扩展
            hash = hash xor (b.toInt() and 0xFF).toLong()
            hash *= FNV_PRIME
        }
        return hash
    }

    internal fun isInWeakDictionary(normalizedLower: String): Boolean {
        if (normalizedLower.length < 2) return false
        val hashes = sortedHashes
        if (hashes.isNotEmpty()) {
            val h = fnv1a64Signed(normalizedLower)
            if (Arrays.binarySearch(hashes, h) >= 0) return true
        }
        return normalizedLower in inlineFallbackWeakSet
    }

    /**
     * 供随机密码生成器使用的结构性弱模式检测：
     * 仅拦截字典命中、键盘滑行、连续 3+ 同字符/顺子与常见年份，绝不卡绝对理论熵，避免短密码重试死锁
     */
    fun hasStructuralWeakPattern(password: String): Boolean {
        if (password.isEmpty()) return false
        val lower = password.trim().lowercase(Locale.ROOT)
        if (matchesDictionaryOrVariant(lower)) return true
        if (hasSequentialRun(lower, minRun = 4)) return true
        if (hasRepeatedCharRun(lower, minRun = 3)) return true
        if (hasKeyboardWalk(lower, minRun = 4)) return true
        if (lower.all { it.isDigit() } && lower.length in 4..8 && isRepeatedBlock(lower)) return true
        return false
    }

    /**
     * 编辑页安全系数判定：仅在密码确实安全系数很低时返回 true（空串不提醒）
     */
    fun isLowSecurity(password: String): Boolean {
        if (password.isEmpty()) return false
        val trimmed = password.trim()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase(Locale.ROOT)

        // 1. 过短或极低字符多样性直接判定低安全度
        if (trimmed.length < 6) return true
        if (matchesDictionaryOrVariant(lower)) return true
        if (hasRepeatedCharRun(lower, minRun = 4)) return true
        if (isRepeatedBlock(lower)) return true

        val distinctChars = trimmed.toSet().size
        if (distinctChars <= 2) return true

        val classes = countCharacterClasses(trimmed)
        if (classes == 1 && trimmed.length < 10) return true

        // 2. 有效熵估算：扣除键盘滑行、连续顺子、年份与词典词根贡献
        val effectiveEntropyBits = estimateEffectiveEntropyBits(trimmed, lower)
        return effectiveEntropyBits < 36.0
    }

    internal fun estimateEffectiveEntropyBits(password: String, lower: String): Double {
        var poolSize = 0
        if (password.any { it in 'a'..'z' }) poolSize += 26
        if (password.any { it in 'A'..'Z' }) poolSize += 26
        if (password.any { it in '0'..'9' }) poolSize += 10
        if (password.any { it.code in 32..126 && !it.isLetterOrDigit() }) poolSize += 33
        if (password.any { it.code > 126 }) poolSize += 64
        if (poolSize <= 1) return 0.0

        var effectiveLen = password.length.toDouble()
        // 连续重复字符折减
        var adjacentRepeats = 0
        for (i in 1 until password.length) {
            if (password[i] == password[i - 1]) adjacentRepeats++
        }
        effectiveLen -= adjacentRepeats * 0.7

        // 键盘滑行与顺子惩罚
        if (hasKeyboardWalk(lower, minRun = 4)) effectiveLen -= 3.5
        if (hasSequentialRun(lower, minRun = 4)) effectiveLen -= 3.0
        if (YEAR_REGEX.containsMatchIn(lower)) effectiveLen -= 2.5

        // 若剥离数字/符号后核心词根命中弱密字典，大幅扣减有效长度（防止 Passw0rd!2026 虚高）
        val strippedCore = extractStrippedCore(lower)
        if (strippedCore.length >= 4 && isInWeakDictionary(strippedCore)) {
            effectiveLen -= (strippedCore.length - 1.5).coerceAtLeast(2.0)
        }

        val clampedLen = effectiveLen.coerceAtLeast(0.0)
        return clampedLen * (ln(poolSize.toDouble()) / ln(2.0))
    }

    private fun matchesDictionaryOrVariant(lower: String): Boolean {
        if (isInWeakDictionary(lower)) return true
        val unleet = normalizeLeet(lower)
        if (unleet != lower && isInWeakDictionary(unleet)) return true
        // 去前后缀数字/符号/年份后若剩余词根占原长度 >= 55% 且命中字典，视为常见变体弱密码
        val core = extractStrippedCore(lower)
        if (core.length >= 4 && core.length * 100 >= lower.length * 55 && isInWeakDictionary(core)) {
            return true
        }
        val unleetCore = extractStrippedCore(unleet)
        if (unleetCore.length >= 4 && unleetCore.length * 100 >= lower.length * 55 && isInWeakDictionary(unleetCore)) {
            return true
        }
        return false
    }

    private fun extractStrippedCore(lower: String): String =
        EDGE_DECORATION_REGEX.replace(lower, "")

    internal fun normalizeLeet(lower: String): String {
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            sb.append(
                when (ch) {
                    '@' -> 'a'
                    '4' -> 'a'
                    '0' -> 'o'
                    '1' -> 'i'
                    '!' -> 'i'
                    '3' -> 'e'
                    '5' -> 's'
                    '$' -> 's'
                    '7' -> 't'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private fun hasKeyboardWalk(lower: String, minRun: Int): Boolean {
        if (lower.length < minRun) return false
        for (row in KEYBOARD_ROWS) {
            for (i in 0..row.length - minRun) {
                val sub = row.substring(i, i + minRun)
                if (lower.contains(sub)) return true
            }
        }
        return false
    }

    private fun hasSequentialRun(lower: String, minRun: Int): Boolean {
        if (lower.length < minRun) return false
        var asc = 1
        var desc = 1
        for (i in 1 until lower.length) {
            val prev = lower[i - 1]
            val curr = lower[i]
            if (prev.isLetterOrDigit() && curr.isLetterOrDigit()) {
                if (curr.code == prev.code + 1) {
                    asc++
                    desc = 1
                } else if (curr.code == prev.code - 1) {
                    desc++
                    asc = 1
                } else {
                    asc = 1
                    desc = 1
                }
                if (asc >= minRun || desc >= minRun) return true
            } else {
                asc = 1
                desc = 1
            }
        }
        return false
    }

    private fun hasRepeatedCharRun(lower: String, minRun: Int): Boolean {
        if (lower.length < minRun) return false
        var run = 1
        for (i in 1 until lower.length) {
            if (lower[i] == lower[i - 1]) {
                run++
                if (run >= minRun) return true
            } else {
                run = 1
            }
        }
        return false
    }

    private fun isRepeatedBlock(lower: String): Boolean {
        val n = lower.length
        if (n < 4) return false
        for (period in 1..(n / 2)) {
            if (n % period == 0) {
                val block = lower.substring(0, period)
                var allMatch = true
                var idx = period
                while (idx < n) {
                    if (!lower.regionMatches(idx, block, 0, period)) {
                        allMatch = false
                        break
                    }
                    idx += period
                }
                if (allMatch) return true
            }
        }
        return false
    }

    private fun countCharacterClasses(password: String): Int {
        var count = 0
        if (password.any { it in 'a'..'z' }) count++
        if (password.any { it in 'A'..'Z' }) count++
        if (password.any { it in '0'..'9' }) count++
        if (password.any { !it.isLetterOrDigit() }) count++
        return count
    }
}
