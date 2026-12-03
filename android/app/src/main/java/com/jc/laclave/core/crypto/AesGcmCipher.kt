package com.jc.laclave.core.crypto

import java.nio.CharBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class EncryptedPayload(
    val ciphertext: String,
    val iv: String,
    val tagLength: Int = AesGcmCipher.GCM_TAG_LENGTH_BITS
)

/**
 * 纯 JCA AES-256-GCM 加解密、SHA-256 摘要与内存敏感数据擦除工具
 * 字节布局与 WebCrypto AES-GCM ([密文 || 16B AuthTag]) 100% 一致
 */
@OptIn(ExperimentalEncodingApi::class)
object AesGcmCipher {

    const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    const val GCM_TAG_LENGTH_BITS = 128
    const val GCM_IV_LENGTH_BYTES = 12

    private val secureRandom = SecureRandom()

    fun encrypt(dekBytes: ByteArray, plaintext: String): EncryptedPayload {
        require(dekBytes.size == 32) { "DEK 必须为 32 字节 (256-bit)" }
        val iv = ByteArray(GCM_IV_LENGTH_BYTES)
        secureRandom.nextBytes(iv)

        val keySpec = SecretKeySpec(dekBytes, "AES")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))

        val plaintextBytes = plaintext.toByteArray(Charsets.UTF_8)
        return try {
            val cipherBytes = cipher.doFinal(plaintextBytes)
            EncryptedPayload(
                ciphertext = Base64.encode(cipherBytes),
                iv = Base64.encode(iv),
                tagLength = GCM_TAG_LENGTH_BITS
            )
        } finally {
            wipe(plaintextBytes)
        }
    }

    fun decrypt(dekBytes: ByteArray, ciphertextBase64: String, ivBase64: String): String {
        require(dekBytes.size == 32) { "DEK 必须为 32 字节 (256-bit)" }
        val ciphertextBytes = Base64.decode(ciphertextBase64.trim())
        val ivBytes = Base64.decode(ivBase64.trim())

        val keySpec = SecretKeySpec(dekBytes, "AES")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_LENGTH_BITS, ivBytes))

        val plainBytes = cipher.doFinal(ciphertextBytes)
        return try {
            String(plainBytes, Charsets.UTF_8)
        } finally {
            wipe(plainBytes)
        }
    }

    fun computeSha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytesToHex(digest)
    }

    fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v < 0x10) sb.append('0')
            sb.append(v.toString(16))
        }
        return sb.toString()
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "十六进制字符串长度必须为偶数" }
        val result = ByteArray(clean.length / 2)
        for (i in result.indices) {
            val idx = i * 2
            result[i] = clean.substring(idx, idx + 2).toInt(16).toByte()
        }
        return result
    }

    fun charsToUtf8Bytes(chars: CharArray): ByteArray {
        val bb = Charsets.UTF_8.encode(CharBuffer.wrap(chars))
        val out = ByteArray(bb.remaining())
        bb.get(out)
        if (bb.hasArray()) {
            Arrays.fill(bb.array(), 0.toByte())
        }
        return out
    }

    fun wipe(bytes: ByteArray?) {
        if (bytes != null) Arrays.fill(bytes, 0.toByte())
    }

    fun wipe(chars: CharArray?) {
        if (chars != null) Arrays.fill(chars, '\u0000')
    }
}

