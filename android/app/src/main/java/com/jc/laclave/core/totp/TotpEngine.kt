package com.jc.laclave.core.totp

import com.jc.laclave.core.crypto.AesGcmCipher
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

enum class TotpAlgorithm(val uriName: String, val jcaName: String) {
    SHA1("SHA1", "HmacSHA1"),
    SHA256("SHA256", "HmacSHA256"),
    SHA512("SHA512", "HmacSHA512");

    companion object {
        fun fromStringOrNull(raw: String?): TotpAlgorithm? {
            val cleaned = raw?.trim()
                ?.removePrefix("Algorithm.")
                ?.removePrefix("algorithm.")
                ?.replace("-", "")
                ?.uppercase()
                ?: return null
            return when (cleaned) {
                "SHA1", "HMACSHA1" -> SHA1
                "SHA256", "HMACSHA256" -> SHA256
                "SHA512", "HMACSHA512" -> SHA512
                else -> null
            }
        }
    }
}

data class TotpConfig(
    val secret: String,
    val issuer: String = "",
    val account: String = "",
    val algorithm: TotpAlgorithm = TotpAlgorithm.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
    val isSteam: Boolean = false,
    val isHotp: Boolean = false,
    val counter: Long = 0L
)

data class TotpCodeSnapshot(
    val code: String,
    val remainingSeconds: Int,
    val totalPeriodSeconds: Int,
    val progress: Float,
    val isHotp: Boolean = false
)

data class ImportedTotpDto(
    val id: Long,
    val uri: String,
    val config: TotpConfig,
    val importedAt: Long
)

/**
 * 纯 Kotlin RFC 4648 Base32 编解码器（零第三方依赖）
 */
object Base32Codec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun normalize(raw: String): String {
        return raw.trim()
            .replace(" ", "")
            .replace("-", "")
            .replace("=", "")
            .uppercase()
    }

    fun decode(raw: String): ByteArray? {
        val sanitized = normalize(raw)
        if (sanitized.isEmpty()) return null

        var bits = 0
        var value = 0
        val out = ByteArray((sanitized.length * 5) / 8 + 1)
        var outIndex = 0

        for (ch in sanitized) {
            val idx = ALPHABET.indexOf(ch)
            if (idx < 0) return null
            value = (value shl 5) or idx
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out[outIndex++] = ((value ushr bits) and 0xFF).toByte()
            }
        }

        if (outIndex == 0) return null
        return out.copyOf(outIndex)
    }

    fun encode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                sb.append(ALPHABET[(buffer ushr bits) and 0x1F])
            }
        }
        if (bits > 0) {
            sb.append(ALPHABET[(buffer shl (5 - bits)) and 0x1F])
        }
        return sb.toString()
    }

    fun isValid(raw: String): Boolean {
        val bytes = decode(raw) ?: return false
        return try {
            bytes.isNotEmpty()
        } finally {
            AesGcmCipher.wipe(bytes)
        }
    }
}

/**
 * 纯离线 RFC 6238 / RFC 4226 TOTP 算码器，算码完成立即擦除密钥字节
 */
object TotpGenerator {

    val SUPPORTED_DIGITS = setOf(6, 8)
    const val STEAM_DIGITS = 5
    private const val STEAM_ALPHABET = "23456789BCDFGHJKMNPQRTVWXY"
    const val EXPIRING_SOON_THRESHOLD_SECONDS = 5

    fun generateSnapshot(
        config: TotpConfig,
        nowMs: Long = System.currentTimeMillis()
    ): TotpCodeSnapshot? {
        if (config.isHotp) return generateHotpSnapshot(config)
        val validDigits = if (config.isSteam) config.digits == STEAM_DIGITS else config.digits in SUPPORTED_DIGITS
        if (!validDigits || config.period <= 0) return null
        val secretBytes = Base32Codec.decode(config.secret) ?: return null
        return try {
            val periodMs = config.period.toLong() * 1000L
            val safeNowMs = nowMs.coerceAtLeast(0L)
            val counter = safeNowMs / periodMs
            val elapsedMsInPeriod = safeNowMs % periodMs
            val remainingMs = periodMs - elapsedMsInPeriod
            val remainingSeconds = ((remainingMs + 999L) / 1000L).toInt().coerceIn(1, config.period)
            val progress = (remainingMs.toFloat() / periodMs.toFloat()).coerceIn(0f, 1f)
            val code = computeHmacOtp(
                secretBytes = secretBytes,
                counter = counter,
                algorithm = config.algorithm,
                digits = config.digits,
                isSteam = config.isSteam
            ) ?: return null
            TotpCodeSnapshot(
                code = code,
                remainingSeconds = remainingSeconds,
                totalPeriodSeconds = config.period,
                progress = progress,
                isHotp = false
            )
        } catch (_: Exception) {
            null
        } finally {
            AesGcmCipher.wipe(secretBytes)
        }
    }

    fun generateHotpSnapshot(config: TotpConfig): TotpCodeSnapshot? {
        if (!config.isHotp || config.isSteam) return null
        if (config.digits !in SUPPORTED_DIGITS || config.counter < 0L) return null
        val secretBytes = Base32Codec.decode(config.secret) ?: return null
        return try {
            val code = computeHmacOtp(
                secretBytes = secretBytes,
                counter = config.counter,
                algorithm = config.algorithm,
                digits = config.digits,
                isSteam = false
            ) ?: return null
            TotpCodeSnapshot(
                code = code,
                remainingSeconds = 0,
                totalPeriodSeconds = 0,
                progress = 0f,
                isHotp = true
            )
        } catch (_: Exception) {
            null
        } finally {
            AesGcmCipher.wipe(secretBytes)
        }
    }

    private fun computeHmacOtp(
        secretBytes: ByteArray,
        counter: Long,
        algorithm: TotpAlgorithm,
        digits: Int,
        isSteam: Boolean
    ): String? {
        val counterBytes = ByteBuffer.allocate(8).putLong(counter).array()
        val jcaAlgo = if (isSteam) TotpAlgorithm.SHA1.jcaName else algorithm.jcaName
        val mac = Mac.getInstance(jcaAlgo)
        mac.init(SecretKeySpec(secretBytes, jcaAlgo))
        val hash = mac.doFinal(counterBytes)
        val offset = hash[hash.lastIndex].toInt() and 0x0F
        if (offset + 3 >= hash.size) return null

        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)

        return if (isSteam) {
            var remaining = binary
            val chars = CharArray(STEAM_DIGITS)
            for (i in 0 until STEAM_DIGITS) {
                chars[i] = STEAM_ALPHABET[remaining % STEAM_ALPHABET.length]
                remaining /= STEAM_ALPHABET.length
            }
            String(chars)
        } else {
            val modulus = 10.0.pow(digits.toDouble()).toInt()
            val otpInt = binary % modulus
            otpInt.toString().padStart(digits, '0')
        }
    }

    fun formatCode(code: String): String {
        return when (code.length) {
            6 -> "${code.substring(0, 3)} ${code.substring(3)}"
            8 -> "${code.substring(0, 4)} ${code.substring(4)}"
            else -> code
        }
    }

    fun isExpiringSoon(remainingSeconds: Int): Boolean =
        remainingSeconds in 1..EXPIRING_SOON_THRESHOLD_SECONDS
}

