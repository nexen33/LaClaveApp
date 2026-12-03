package com.jc.laclave.data.backup

import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.BackupCryptoDto
import com.jc.laclave.core.crypto.BackupImportResult
import com.jc.laclave.core.crypto.BackupKdfDto
import com.jc.laclave.core.crypto.BackupV2PackageDto
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.LegacyOpenSslDecryptor
import com.jc.laclave.core.crypto.PassNoteDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 离线加密备份服务：与单机硬件芯片解耦，100% 兼容 V2 (PBKDF2+AES-GCM) 与历史 V1 (CryptoJS)
 */
@OptIn(ExperimentalEncodingApi::class)
object BackupCryptoService {

    const val BACKUP_PBKDF2_ITERATIONS = 600_000
    private const val SALT_BYTES = 16
    private val secureRandom = SecureRandom()

    fun deriveBackupKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = BACKUP_PBKDF2_ITERATIONS
    ): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun exportModernBackup(notes: List<PassNoteDto>, password: CharArray): String {
        require(password.isNotEmpty() && password.any { !it.isWhitespace() }) {
            "导出密钥不能为空"
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val key = deriveBackupKey(password, salt, BACKUP_PBKDF2_ITERATIONS)

        return try {
            val plaintext = CryptoJson.compact.encodeToString(notes)
            val encrypted = AesGcmCipher.encrypt(key, plaintext)
            val checksum = AesGcmCipher.computeSha256Hex(encrypted.ciphertext)

            // 写出前强制内存自解密闭环校验 (Pre-flight Self-Test)，杜绝死档
            val verifiedPlaintext = AesGcmCipher.decrypt(key, encrypted.ciphertext, encrypted.iv)
            val originHash = AesGcmCipher.computeSha256Hex(plaintext)
            val verifiedHash = AesGcmCipher.computeSha256Hex(verifiedPlaintext)
            if (originHash != verifiedHash) {
                throw IllegalStateException("导出前完整性自检失败：数据一致性校验不匹配")
            }

            val pkg = BackupV2PackageDto(
                format = "laclave_vault_backup",
                version = 2,
                createdAt = System.currentTimeMillis(),
                kdf = BackupKdfDto(
                    algorithm = "PBKDF2",
                    hash = "SHA-256",
                    iterations = BACKUP_PBKDF2_ITERATIONS,
                    salt = Base64.encode(salt)
                ),
                crypto = BackupCryptoDto(
                    algorithm = "AES-256-GCM",
                    iv = encrypted.iv,
                    tagLength = encrypted.tagLength
                ),
                ciphertext = encrypted.ciphertext,
                checksum = checksum
            )
            CryptoJson.pretty.encodeToString(pkg)
        } finally {
            AesGcmCipher.wipe(key)
        }
    }

    fun importBackupSmart(rawContent: String, password: CharArray): BackupImportResult {
        val trimmed = rawContent.trim()
        require(trimmed.isNotEmpty()) { "备份文件内容为空" }
        require(password.isNotEmpty() && password.any { !it.isWhitespace() }) { "解密密钥不能为空" }

        // 1. 坚决拦截未加密的明文 JSON 数组
        if (trimmed.startsWith("[") || (trimmed.startsWith("{") && !trimmed.contains("\"laclave_vault_backup\""))) {
            val parsed = runCatching { CryptoJson.compact.decodeFromString<JsonElement>(trimmed) }.getOrNull()
            if (parsed is JsonArray) {
                throw IllegalArgumentException("UNENCRYPTED_BACKUP: 拒绝导入：该文件未加密！")
            }
        }

        // 2. 尝试按 V2 现代强加密规范包解析
        val v2Pkg = runCatching {
            CryptoJson.compact.decodeFromString<BackupV2PackageDto>(trimmed)
        }.getOrNull()?.takeIf { it.format == "laclave_vault_backup" && it.version == 2 }

        if (v2Pkg != null) {
            val computedChecksum = AesGcmCipher.computeSha256Hex(v2Pkg.ciphertext)
            if (computedChecksum != v2Pkg.checksum) {
                throw IllegalArgumentException("备份文件已被损坏或篡改：校验和不匹配")
            }

            val salt = Base64.decode(v2Pkg.kdf.salt)
            val iterations = if (v2Pkg.kdf.iterations > 0) v2Pkg.kdf.iterations else BACKUP_PBKDF2_ITERATIONS
            val key = deriveBackupKey(password, salt, iterations)
            return try {
                val decrypted = AesGcmCipher.decrypt(key, v2Pkg.ciphertext, v2Pkg.crypto.iv)
                val notes = CryptoJson.compact.decodeFromString<List<PassNoteDto>>(decrypted)
                BackupImportResult(notes = notes, version = 2)
            } catch (_: Exception) {
                throw IllegalArgumentException("解密失败：密钥错误或备份文件已损坏")
            } finally {
                AesGcmCipher.wipe(key)
            }
        }

        // 3. 回退至历史 V1 CryptoJS OpenSSL 格式解密
        val legacyNotes = LegacyOpenSslDecryptor.decryptLegacyBackup(trimmed, password)
        return BackupImportResult(notes = legacyNotes, version = 1)
    }
}

