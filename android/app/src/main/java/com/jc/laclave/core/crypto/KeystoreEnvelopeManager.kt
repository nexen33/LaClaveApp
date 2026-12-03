package com.jc.laclave.core.crypto

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class WrappedDekResult(
    val dekBytes: ByteArray,
    val wrappedDekBase64: String,
    val wrapIvBase64: String,
    val type: String = KeystoreEnvelopeManager.KEY_WRAP_TYPE
)

/**
 * AndroidKeyStore 不可导出根密钥 KEK 管理器 (StrongBox 优先 + 标准 TEE 回退)
 * 与 v1.1.5 别名 "laclave_kek" 及 AES-GCM 信封契约 100% 对齐
 */
@OptIn(ExperimentalEncodingApi::class)
object KeystoreEnvelopeManager {

    const val KEY_ALIAS = "laclave_kek"
    const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    const val KEY_WRAP_TYPE = "ANDROID_KEYSTORE_AES_GCM"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"

    private val secureRandom = SecureRandom()

    @Synchronized
    private fun getOrCreateKek(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            val entry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
            if (entry != null) return entry.secretKey
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val strongBoxSpec = buildKekSpec(useStrongBox = true)
                keyGenerator.init(strongBoxSpec)
                return keyGenerator.generateKey()
            } catch (_: Exception) {
                // 设备无 StrongBox 硬件模块时平滑回退至标准 TEE
            }
        }

        keyGenerator.init(buildKekSpec(useStrongBox = false))
        return keyGenerator.generateKey()
    }

    private fun buildKekSpec(useStrongBox: Boolean): KeyGenParameterSpec {
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)

        if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setIsStrongBoxBacked(true)
        }
        return builder.build()
    }

    fun generateAndWrapDek(): WrappedDekResult {
        val kek = getOrCreateKek()
        val dekBytes = ByteArray(32)
        secureRandom.nextBytes(dekBytes)

        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, kek)
        val wrapIv = cipher.iv
        val wrappedDekBytes = cipher.doFinal(dekBytes)

        return WrappedDekResult(
            dekBytes = dekBytes,
            wrappedDekBase64 = Base64.encode(wrappedDekBytes),
            wrapIvBase64 = Base64.encode(wrapIv)
        )
    }

    fun unwrapDek(wrappedDekBase64: String, wrapIvBase64: String): ByteArray {
        require(wrappedDekBase64.isNotBlank() && wrapIvBase64.isNotBlank()) {
            "缺少 wrappedDek 或 wrapIv 参数"
        }

        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            throw IllegalStateException("KEYSTORE_KEY_NOT_FOUND: Android Keystore 中未找到根密钥")
        }

        val kek = getOrCreateKek()
        val wrappedBytes = Base64.decode(wrappedDekBase64.trim())
        val ivBytes = Base64.decode(wrapIvBase64.trim())

        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_LENGTH_BITS, ivBytes))
        return cipher.doFinal(wrappedBytes)
    }
}

