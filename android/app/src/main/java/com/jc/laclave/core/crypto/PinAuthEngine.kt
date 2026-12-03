package com.jc.laclave.core.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PBKDF2-HMAC-SHA256 访问凭据认证引擎 (默认 600,000 轮抗爆破 + 恒定时间字节比对)
 */
object PinAuthEngine {

    const val DEFAULT_ITERATIONS = 600_000
    private const val SALT_LENGTH_BYTES = 16
    private const val KEY_LENGTH_BITS = 256
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"

    private val secureRandom = SecureRandom()

    fun derivePinAuth(
        pin: CharArray,
        existingSaltHex: String? = null,
        iterations: Int = DEFAULT_ITERATIONS
    ): PinAuthRecordDto {
        val saltBytes = if (!existingSaltHex.isNullOrBlank()) {
            AesGcmCipher.hexToBytes(existingSaltHex)
        } else {
            ByteArray(SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        }

        val spec = PBEKeySpec(pin, saltBytes, iterations, KEY_LENGTH_BITS)
        var derivedBytes: ByteArray? = null
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            derivedBytes = factory.generateSecret(spec).encoded
            PinAuthRecordDto(
                algorithm = "PBKDF2-HMAC-SHA256",
                iterations = iterations,
                salt = AesGcmCipher.bytesToHex(saltBytes),
                hash = AesGcmCipher.bytesToHex(derivedBytes),
                updatedAt = System.currentTimeMillis()
            )
        } finally {
            spec.clearPassword()
            AesGcmCipher.wipe(derivedBytes)
        }
    }

    fun verifyPinAuth(inputPin: CharArray, record: PinAuthRecordDto): Boolean {
        return try {
            val computed = derivePinAuth(
                pin = inputPin,
                existingSaltHex = record.salt,
                iterations = record.iterations
            )
            val expectedBytes = AesGcmCipher.hexToBytes(record.hash)
            val actualBytes = AesGcmCipher.hexToBytes(computed.hash)
            try {
                MessageDigest.isEqual(actualBytes, expectedBytes)
            } finally {
                AesGcmCipher.wipe(expectedBytes)
                AesGcmCipher.wipe(actualBytes)
            }
        } catch (_: Exception) {
            false
        }
    }
}

