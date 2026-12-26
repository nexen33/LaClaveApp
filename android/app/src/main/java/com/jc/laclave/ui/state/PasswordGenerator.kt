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
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigInteger
import java.security.SecureRandom
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.abs

data class PasswordGenConfig(
    val length: Int = DEFAULT_LENGTH,
    val includeUpper: Boolean = true,
    val includeLower: Boolean = true,
    val includeDigits: Boolean = true,
    val includeSymbols: Boolean = true,
    val isPassphraseMode: Boolean = false,
    val passphraseWords: Int = DEFAULT_PASSPHRASE_WORDS
) {
    val safeLength: Int
        get() = length.coerceIn(MIN_LENGTH, MAX_LENGTH)

    val safePassphraseWords: Int
        get() = passphraseWords.coerceIn(MIN_PASSPHRASE_WORDS, MAX_PASSPHRASE_WORDS)

    val hasAnyClass: Boolean
        get() = includeUpper || includeLower || includeDigits || includeSymbols

    fun encodeCompact(): String {
        val bits = buildString(4) {
            append(if (includeUpper) '1' else '0')
            append(if (includeLower) '1' else '0')
            append(if (includeDigits) '1' else '0')
            append(if (includeSymbols) '1' else '0')
        }
        val modeToken = if (isPassphraseMode) "p$safePassphraseWords" else "c$safePassphraseWords"
        return "$safeLength:$bits:$modeToken"
    }

    companion object {
        const val MIN_LENGTH = 6
        const val MAX_LENGTH = 32
        const val DEFAULT_LENGTH = 16
        const val MIN_PASSPHRASE_WORDS = 3
        const val MAX_PASSPHRASE_WORDS = 6
        const val DEFAULT_PASSPHRASE_WORDS = 4

        fun decodeCompact(raw: String?): PasswordGenConfig {
            val trimmed = raw?.trim().orEmpty()
            val parts = trimmed.split(':')
            if ((parts.size != 2 && parts.size != 3) || parts[1].length != 4) return PasswordGenConfig()
            val len = parts[0].toIntOrNull()?.coerceIn(MIN_LENGTH, MAX_LENGTH) ?: DEFAULT_LENGTH
            val bits = parts[1]
            val modeRaw = parts.getOrNull(2).orEmpty()
            val isPassphrase = modeRaw.startsWith("p", ignoreCase = true)
            val parsedWords = if (modeRaw.length >= 2) {
                modeRaw.substring(1).toIntOrNull()
                    ?.coerceIn(MIN_PASSPHRASE_WORDS, MAX_PASSPHRASE_WORDS)
                    ?: DEFAULT_PASSPHRASE_WORDS
            } else {
                DEFAULT_PASSPHRASE_WORDS
            }
            val cfg = PasswordGenConfig(
                length = len,
                includeUpper = bits[0] == '1',
                includeLower = bits[1] == '1',
                includeDigits = bits[2] == '1',
                includeSymbols = bits[3] == '1',
                isPassphraseMode = isPassphrase,
                passphraseWords = parsedWords
            )
            return if (cfg.hasAnyClass) cfg else PasswordGenConfig(
                length = len,
                isPassphraseMode = isPassphrase,
                passphraseWords = parsedWords
            )
        }
    }
}

/**
 * 高强度可配置随机密码与离线记忆短语生成器：
 * - 随机字符模式：严格使用 SecureRandom 与 Fisher-Yates 洗牌，前置排除易混淆字符 iI|lLoO01
 * - 记忆短语模式：惰性加载内置 7,776 词离线词典，基于 BigInteger 精确计数 DP 表在 3-6 词与总长 <= 36、两行 <= 18 约束下 O(1) 无偏均匀采样
 */
object PasswordGenerator {

    internal const val UPPER_CLEAN = "ABCDEFGHJKMNPQRSTUVWXYZ"
    internal const val LOWER_CLEAN = "abcdefghjkmnpqrstuvwxyz"
    internal const val DIGITS_CLEAN = "23456789"
    internal const val DIGITS_FULL = "0123456789"

    // 主流网站普遍允许的高兼容符号（加权 3x）+ 次级常用符号（1x），天然不含竖线/引号/反斜杠
    internal const val SYMBOLS_PRIMARY = "!@#\$%&*._-"
    internal const val SYMBOLS_SECONDARY = "^()+="
    internal const val SYMBOLS_ALL = SYMBOLS_PRIMARY + SYMBOLS_SECONDARY
    private val WEIGHTED_SYMBOL_POOL = SYMBOLS_PRIMARY + SYMBOLS_PRIMARY + SYMBOLS_PRIMARY + SYMBOLS_SECONDARY

    private const val MAX_SILENT_RETRIES = 16
    private const val MAX_PASSPHRASE_RETRIES = 64
    private const val MIN_WORD_LEN = 3
    private const val MAX_WORD_LEN = 9
    private const val MAX_LETTER_SUM = 33
    internal const val MAX_PASSPHRASE_LINE_CHARS = 18

    private val random = SecureRandom()
    private val loadMutex = Mutex()

    internal class WordlistIndex(
        val buckets: Array<Array<String>>,
        val dp: Array<Array<BigInteger>>,
        val totalWordCount: Int
    )

    @Volatile
    private var wordlistIndex: WordlistIndex? = null

    @Volatile
    private var loadAttempts: Int = 0

    private val _isWordlistLoaded = MutableStateFlow(false)
    val isWordlistLoaded: StateFlow<Boolean> = _isWordlistLoaded.asStateFlow()

    internal val loadedWordCount: Int
        get() = wordlistIndex?.totalWordCount ?: 0

    /**
     * 后台单飞加载内置离线词表资源，完成后广播就绪状态供 UI 自动刷新
     */
    suspend fun ensureWordlistLoaded(context: Context) {
        if (_isWordlistLoaded.value || loadAttempts >= 2) return
        val appCtx = context.applicationContext
        loadWordlistFromStream { appCtx.resources.openRawResource(R.raw.eff_large_wordlist) }
    }

    /**
     * 可测试通用流式加载入口：解压 GZIP 词表并一次性构建 7x34 BigInteger 精确计数 DP 表
     */
    suspend fun loadWordlistFromStream(streamProvider: () -> InputStream): Boolean {
        if (_isWordlistLoaded.value) return true
        return loadMutex.withLock {
            if (_isWordlistLoaded.value) return@withLock true
            loadAttempts++
            val built = withContext(Dispatchers.IO) {
                runCatching {
                    streamProvider().use { raw ->
                        GZIPInputStream(BufferedInputStream(raw, 16 * 1024)).use { gz ->
                            BufferedReader(InputStreamReader(gz, Charsets.UTF_8)).use { reader ->
                                val words = ArrayList<String>(7776)
                                while (true) {
                                    val line = reader.readLine() ?: break
                                    val word = line.trim().lowercase(Locale.ROOT)
                                    if (word.length in MIN_WORD_LEN..MAX_WORD_LEN && word.all { it in 'a'..'z' }) {
                                        words.add(word)
                                    }
                                }
                                buildWordlistIndex(words)
                            }
                        }
                    }
                }.getOrNull()
            }
            if (built != null) {
                wordlistIndex = built
                _isWordlistLoaded.value = true
                true
            } else {
                false
            }
        }
    }

    internal fun buildWordlistIndex(words: List<String>): WordlistIndex? {
        if (words.isEmpty()) return null
        val bucketSets = Array(MAX_WORD_LEN + 1) { LinkedHashSet<String>() }
        for (raw in words) {
            val w = raw.trim().lowercase(Locale.ROOT)
            if (w.length in MIN_WORD_LEN..MAX_WORD_LEN && w.all { it in 'a'..'z' }) {
                bucketSets[w.length].add(w)
            }
        }
        val buckets = Array(MAX_WORD_LEN + 1) { len -> bucketSets[len].toTypedArray() }
        val totalCount = buckets.sumOf { it.size }
        if (totalCount == 0) return null

        val dp = Array(PasswordGenConfig.MAX_PASSPHRASE_WORDS + 1) {
            Array(MAX_LETTER_SUM + 1) { BigInteger.ZERO }
        }
        dp[0][0] = BigInteger.ONE
        for (rem in 1..PasswordGenConfig.MAX_PASSPHRASE_WORDS) {
            for (sum in 0..MAX_LETTER_SUM) {
                var acc = BigInteger.ZERO
                for (len in MIN_WORD_LEN..MAX_WORD_LEN) {
                    val bucketSize = buckets[len].size
                    if (bucketSize > 0 && sum >= len) {
                        val prev = dp[rem - 1][sum - len]
                        if (prev > BigInteger.ZERO) {
                            acc = acc.add(BigInteger.valueOf(bucketSize.toLong()).multiply(prev))
                        }
                    }
                }
                dp[rem][sum] = acc
            }
        }
        return WordlistIndex(buckets = buckets, dp = dp, totalWordCount = totalCount)
    }

    internal fun passphraseTotalBounds(wordCount: Int): IntRange = when (wordCount) {
        3 -> 16..28
        4 -> 20..36
        5 -> 22..36
        else -> 24..36
    }

    /**
     * 按连字符词边界将短语拆分为两行（行尾保留 "-"），两行均 <= maxCharsPerLine 且长度尽量均衡
     */
    internal fun splitPassphraseLines(
        passphrase: String,
        maxCharsPerLine: Int = MAX_PASSPHRASE_LINE_CHARS
    ): Pair<String, String> {
        if (passphrase.length <= maxCharsPerLine) return passphrase to ""
        var bestSplitIdx = -1
        var bestBalance = Int.MAX_VALUE
        for (i in passphrase.indices) {
            if (passphrase[i] == '-') {
                val len1 = i + 1
                val len2 = passphrase.length - len1
                if (len1 in 1..maxCharsPerLine && len2 in 1..maxCharsPerLine) {
                    val balance = abs(len1 - len2)
                    if (balance < bestBalance) {
                        bestBalance = balance
                        bestSplitIdx = i
                    }
                }
            }
        }
        return if (bestSplitIdx >= 0) {
            passphrase.substring(0, bestSplitIdx + 1) to passphrase.substring(bestSplitIdx + 1)
        } else {
            val cut = maxCharsPerLine.coerceAtMost(passphrase.length)
            passphrase.substring(0, cut) to passphrase.substring(cut)
        }
    }

    internal fun canWrapPassphrase(
        passphrase: String,
        maxCharsPerLine: Int = MAX_PASSPHRASE_LINE_CHARS
    ): Boolean {
        if (passphrase.length <= maxCharsPerLine) return true
        for (i in passphrase.indices) {
            if (passphrase[i] == '-') {
                val len1 = i + 1
                val len2 = passphrase.length - len1
                if (len1 in 1..maxCharsPerLine && len2 in 1..maxCharsPerLine) {
                    return true
                }
            }
        }
        return false
    }

    fun generate(config: PasswordGenConfig = PasswordGenConfig()): String {
        if (config.isPassphraseMode) {
            val idx = wordlistIndex
            if (idx != null) {
                generatePassphrase(config.safePassphraseWords, idx)?.let { return it }
            }
        }
        return generateCharacterPassword(config)
    }

    internal fun generatePassphrase(wordCount: Int, index: WordlistIndex): String? {
        val safeWords = wordCount.coerceIn(
            PasswordGenConfig.MIN_PASSPHRASE_WORDS,
            PasswordGenConfig.MAX_PASSPHRASE_WORDS
        )
        val bounds = passphraseTotalBounds(safeWords)
        val hyphens = safeWords - 1
        val minS = (bounds.first - hyphens).coerceAtLeast(0)
        val maxS = (bounds.last - hyphens).coerceAtMost(MAX_LETTER_SUM)
        if (minS > maxS) return null

        var totalWeight = BigInteger.ZERO
        for (s in minS..maxS) {
            totalWeight = totalWeight.add(index.dp[safeWords][s])
        }
        if (totalWeight <= BigInteger.ZERO) return null

        val chosen = ArrayList<String>(safeWords)
        val used = HashSet<String>(safeWords * 2)

        repeat(MAX_PASSPHRASE_RETRIES) {
            chosen.clear()
            used.clear()
            var targetPick = uniformBigInt(totalWeight)
            var remS = minS
            for (s in minS..maxS) {
                val w = index.dp[safeWords][s]
                if (targetPick < w) {
                    remS = s
                    break
                }
                targetPick = targetPick.subtract(w)
            }

            var validSequence = true
            for (rem in safeWords downTo 1) {
                val currentTotal = index.dp[rem][remS]
                if (currentTotal <= BigInteger.ZERO) {
                    validSequence = false
                    break
                }
                var lenPick = uniformBigInt(currentTotal)
                var selectedLen = -1
                for (len in MIN_WORD_LEN..MAX_WORD_LEN) {
                    val bucketSize = index.buckets[len].size
                    if (bucketSize > 0 && remS >= len) {
                        val sub = index.dp[rem - 1][remS - len]
                        if (sub > BigInteger.ZERO) {
                            val weight = BigInteger.valueOf(bucketSize.toLong()).multiply(sub)
                            if (lenPick < weight) {
                                selectedLen = len
                                break
                            }
                            lenPick = lenPick.subtract(weight)
                        }
                    }
                }
                if (selectedLen < 0) {
                    validSequence = false
                    break
                }
                val bucket = index.buckets[selectedLen]
                val pickedWord = bucket[random.nextInt(bucket.size)]
                if (!used.add(pickedWord)) {
                    validSequence = false
                    break
                }
                chosen.add(pickedWord)
                remS -= selectedLen
            }

            if (validSequence && chosen.size == safeWords) {
                val formatted = formatTitleCasePassphrase(chosen)
                if (formatted.length in bounds && canWrapPassphrase(formatted, MAX_PASSPHRASE_LINE_CHARS)) {
                    return formatted
                }
            }
        }
        return null
    }

    private fun formatTitleCasePassphrase(words: List<String>): String {
        val sb = StringBuilder(36)
        words.forEachIndexed { idx, w ->
            if (idx > 0) sb.append('-')
            if (w.isNotEmpty()) {
                sb.append(w[0].uppercaseChar())
                if (w.length > 1) sb.append(w, 1, w.length)
            }
        }
        return sb.toString()
    }

    private fun uniformBigInt(bound: BigInteger): BigInteger {
        val bitLen = bound.bitLength()
        while (true) {
            val candidate = BigInteger(bitLen, random)
            if (candidate < bound) return candidate
        }
    }

    private fun generateCharacterPassword(config: PasswordGenConfig): String {
        val safeConfig = if (config.hasAnyClass) config else PasswordGenConfig(length = config.safeLength)
        val totalLen = safeConfig.safeLength
        val isDigitsOnly = safeConfig.includeDigits &&
            !safeConfig.includeUpper &&
            !safeConfig.includeLower &&
            !safeConfig.includeSymbols

        val activePools = buildList {
            if (safeConfig.includeUpper) add(UPPER_CLEAN)
            if (safeConfig.includeLower) add(LOWER_CLEAN)
            if (safeConfig.includeDigits) add(if (isDigitsOnly) DIGITS_FULL else DIGITS_CLEAN)
            if (safeConfig.includeSymbols) add(WEIGHTED_SYMBOL_POOL)
        }

        var lastCandidate = ""
        repeat(MAX_SILENT_RETRIES) {
            val candidate = generateOnce(totalLen, activePools)
            lastCandidate = candidate
            if (!PasswordStrengthAdvisor.hasStructuralWeakPattern(candidate)) {
                return candidate
            }
        }
        return lastCandidate
    }

    private fun generateOnce(totalLen: Int, activePools: List<String>): String {
        val chars = CharArray(totalLen)
        var cursor = 0

        // 1. 每个已启用字符类至少保底 1 个字符（与随机填充共用前置过滤池，杜绝易混淆字符泄漏）
        for (pool in activePools) {
            if (cursor < totalLen) {
                chars[cursor++] = pool[random.nextInt(pool.length)]
            }
        }

        // 2. 剩余位数按启用字符类均衡随机抽取（避免某类池过长导致占比失衡）
        while (cursor < totalLen) {
            val pool = activePools[random.nextInt(activePools.size)]
            chars[cursor++] = pool[random.nextInt(pool.length)]
        }

        // 3. SecureRandom Fisher-Yates 均匀洗牌
        for (i in chars.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }
}
