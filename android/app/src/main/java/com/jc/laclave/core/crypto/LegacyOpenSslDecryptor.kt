package com.jc.laclave.core.crypto

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 历史 V1 CryptoJS AES (OpenSSL "Salted__" 格式) 只读兼容解密器
 * 实现 OpenSSL EVP_BytesToKey(MD5) + AES-256-CBC/PKCS5Padding，零外部 JS/加密库依赖
 */
@OptIn(ExperimentalEncodingApi::class)
object LegacyOpenSslDecryptor {

    private val OPENSSL_SALTED_HEADER = "Salted__".toByteArray(Charsets.US_ASCII)

    fun isLegacyBackupFormat(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.startsWith("U2FsdGVk")) return true
        return !trimmed.startsWith("{") && !trimmed.startsWith("[")
    }

    fun decryptLegacyBackup(ciphertextBase64: String, password: CharArray): List<PassNoteDto> {
        val rawBytes = try {
            Base64.decode(ciphertextBase64.trim())
        } catch (_: Exception) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errLegacyInvalidEncoding)
        }

        if (rawBytes.size <= 16 || !rawBytes.copyOfRange(0, 8).contentEquals(OPENSSL_SALTED_HEADER)) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errLegacyMissingHeader)
        }

        val salt = rawBytes.copyOfRange(8, 16)
        val encryptedBody = rawBytes.copyOfRange(16, rawBytes.size)
        val pwdBytes = AesGcmCipher.charsToUtf8Bytes(password)

        var d1: ByteArray? = null
        var d2: ByteArray? = null
        var d3: ByteArray? = null
        var keyBytes: ByteArray? = null
        var ivBytes: ByteArray? = null
        var plainBytes: ByteArray? = null

        return try {
            val md5 = MessageDigest.getInstance("MD5")
            d1 = md5.digest(pwdBytes + salt)
            d2 = md5.digest(d1 + pwdBytes + salt)
            d3 = md5.digest(d2 + pwdBytes + salt)

            keyBytes = d1 + d2 // 32 bytes AES-256 Key
            ivBytes = d3      // 16 bytes CBC IV

            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
            plainBytes = cipher.doFinal(encryptedBody)

            val jsonText = String(plainBytes, Charsets.UTF_8)
            if (jsonText.isBlank()) {
                throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errLegacyEmptyResult)
            }
            CryptoJson.compact.decodeFromString<List<PassNoteDto>>(jsonText)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errLegacyDecryptFailed)
        } finally {
            AesGcmCipher.wipe(pwdBytes)
            AesGcmCipher.wipe(d1)
            AesGcmCipher.wipe(d2)
            AesGcmCipher.wipe(d3)
            AesGcmCipher.wipe(keyBytes)
            AesGcmCipher.wipe(ivBytes)
            AesGcmCipher.wipe(plainBytes)
        }
    }
}

