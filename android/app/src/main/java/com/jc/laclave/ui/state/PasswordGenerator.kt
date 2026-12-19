package com.jc.laclave.ui.state

import java.security.SecureRandom

data class PasswordGenConfig(
    val length: Int = DEFAULT_LENGTH,
    val includeUpper: Boolean = true,
    val includeLower: Boolean = true,
    val includeDigits: Boolean = true,
    val includeSymbols: Boolean = true
) {
    val safeLength: Int
        get() = length.coerceIn(MIN_LENGTH, MAX_LENGTH)

    val hasAnyClass: Boolean
        get() = includeUpper || includeLower || includeDigits || includeSymbols

    fun encodeCompact(): String {
        val bits = buildString(4) {
            append(if (includeUpper) '1' else '0')
            append(if (includeLower) '1' else '0')
            append(if (includeDigits) '1' else '0')
            append(if (includeSymbols) '1' else '0')
        }
        return "$safeLength:$bits"
    }

    companion object {
        const val MIN_LENGTH = 6
        const val MAX_LENGTH = 32
        const val DEFAULT_LENGTH = 16

        fun decodeCompact(raw: String?): PasswordGenConfig {
            val trimmed = raw?.trim().orEmpty()
            val parts = trimmed.split(':')
            if (parts.size != 2 || parts[1].length != 4) return PasswordGenConfig()
            val len = parts[0].toIntOrNull()?.coerceIn(MIN_LENGTH, MAX_LENGTH) ?: DEFAULT_LENGTH
            val bits = parts[1]
            val cfg = PasswordGenConfig(
                length = len,
                includeUpper = bits[0] == '1',
                includeLower = bits[1] == '1',
                includeDigits = bits[2] == '1',
                includeSymbols = bits[3] == '1'
            )
            return if (cfg.hasAnyClass) cfg else PasswordGenConfig(length = len)
        }
    }
}

/**
 * 高强度可配置随机密码生成器：
 * - 底层严格使用 SecureRandom.nextInt(bound) 与 SecureRandom Fisher-Yates 洗牌
 * - 统一前置排除易混淆字符 iI|lLoO01（仅当单独勾选纯数字时保留完整 0-9）
 * - 符号池纳入小数点 "." 并对主流高兼容符号加权采样，生成后静默规避常见弱模式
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
    private val random = SecureRandom()

    fun generate(config: PasswordGenConfig = PasswordGenConfig()): String {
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
