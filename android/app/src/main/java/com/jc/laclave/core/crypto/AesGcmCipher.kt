package com.jc.laclave.core.crypto

import java.nio.CharBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.Mac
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
    const val URI_INDEX_HKDF_INFO = "laclave-uri-hmac-v1"
    const val PASSKEY_RPID_INDEX_HKDF_INFO = "laclave-passkey-rpid-index"
    private const val HMAC_SHA256_ALGO = "HmacSHA256"

    private val secureRandom = SecureRandom()

    fun encrypt(dekBytes: ByteArray, plaintext: String, aad: ByteArray? = null): EncryptedPayload {
        require(dekBytes.size == 32) { "DEK 必须为 32 字节 (256-bit)" }
        val iv = ByteArray(GCM_IV_LENGTH_BYTES)
        secureRandom.nextBytes(iv)

        val keySpec = SecretKeySpec(dekBytes, "AES")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }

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

    fun decrypt(
        dekBytes: ByteArray,
        ciphertextBase64: String,
        ivBase64: String,
        aad: ByteArray? = null
    ): String {
        require(dekBytes.size == 32) { "DEK 必须为 32 字节 (256-bit)" }
        val ciphertextBytes = Base64.decode(ciphertextBase64.trim())
        val ivBytes = Base64.decode(ivBase64.trim())

        val keySpec = SecretKeySpec(dekBytes, "AES")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_LENGTH_BITS, ivBytes))
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }

        val plainBytes = cipher.doFinal(ciphertextBytes)
        return try {
            String(plainBytes, Charsets.UTF_8)
        } finally {
            wipe(plainBytes)
        }
    }

    /**
     * 原始字节直加直解原语（用于敏感密钥字节，避免经由不可擦除 String 中转；密文布局与 encrypt/decrypt 100% 兼容）
     */
    fun encryptBytes(dekBytes: ByteArray, plaintextBytes: ByteArray, aad: ByteArray? = null): EncryptedPayload {
        require(dekBytes.size == 32) { "DEK 必须为 32 字节 (256-bit)" }
        val iv = ByteArray(GCM_IV_LENGTH_BYTES)
        secureRandom.nextBytes(iv)

        val keySpec = SecretKeySpec(dekBytes, "AES")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }

        val cipherBytes = cipher.doFinal(plaintextBytes)
        return EncryptedPayload(
            ciphertext = Base64.encode(cipherBytes),
            iv = Base64.encode(iv),
            tagLength = GCM_TAG_LENGTH_BITS
        )
    }

    fun decryptToBytes(
        dekBytes: ByteArray,
        ciphertextBase64: String,
        ivBase64: String,
        aad: ByteArray? = null
    ): ByteArray {
        require(dekBytes.size == 32) { "DEK 必须为 32 字节 (256-bit)" }
        val ciphertextBytes = Base64.decode(ciphertextBase64.trim())
        val ivBytes = Base64.decode(ivBase64.trim())

        val keySpec = SecretKeySpec(dekBytes, "AES")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_LENGTH_BITS, ivBytes))
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(ciphertextBytes)
    }

    fun computeSha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytesToHex(digest)
    }

    fun computeHmacSha256(keyBytes: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_SHA256_ALGO)
        mac.init(SecretKeySpec(keyBytes, HMAC_SHA256_ALGO))
        return mac.doFinal(data)
    }

    fun computeHmacSha256Hex(keyBytes: ByteArray, message: String): String {
        val bytes = message.toByteArray(Charsets.UTF_8)
        return try {
            bytesToHex(computeHmacSha256(keyBytes, bytes))
        } finally {
            wipe(bytes)
        }
    }

    /**
     * RFC 5869 HKDF-SHA256 密钥派生：确保 URI 索引 HMAC 密钥与 AES 数据加密密钥严格隔离
     */
    fun deriveHkdfSha256(
        ikm: ByteArray,
        info: ByteArray,
        salt: ByteArray = ByteArray(32),
        length: Int = 32
    ): ByteArray {
        require(length in 1..(255 * 32)) { "HKDF 输出长度超出范围: $length" }
        val effectiveSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = computeHmacSha256(effectiveSalt, ikm)
        val okm = ByteArray(length)
        var t = ByteArray(0)
        try {
            var offset = 0
            var counter = 1
            while (offset < length) {
                val mac = Mac.getInstance(HMAC_SHA256_ALGO)
                mac.init(SecretKeySpec(prk, HMAC_SHA256_ALGO))
                mac.update(t)
                mac.update(info)
                mac.update(counter.toByte())
                val nextT = mac.doFinal()
                wipe(t)
                t = nextT
                val toCopy = minOf(t.size, length - offset)
                System.arraycopy(t, 0, okm, offset, toCopy)
                offset += toCopy
                counter++
            }
            return okm
        } finally {
            wipe(prk)
            wipe(t)
        }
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

