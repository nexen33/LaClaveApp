package com.jc.laclave.data.backup

import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.BackupCryptoDto
import com.jc.laclave.core.crypto.BackupExportOptions
import com.jc.laclave.core.crypto.BackupImportResult
import com.jc.laclave.core.crypto.BackupKdfDto
import com.jc.laclave.core.crypto.BackupPasskeyVaultDto
import com.jc.laclave.core.crypto.BackupTotpExportScope
import com.jc.laclave.core.crypto.BackupTotpPoolVaultDto
import com.jc.laclave.core.crypto.BackupV2PackageDto
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.LegacyOpenSslDecryptor
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.PasskeyBackupItemDto
import com.jc.laclave.core.crypto.PasskeyBackupPayloadDto
import com.jc.laclave.core.crypto.TotpPoolBackupPayloadDto
import com.jc.laclave.core.passkey.PasskeyImportRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 离线加密备份服务：与单机硬件芯片解耦，100% 兼容 V2 (PBKDF2+AES-GCM) 与历史 V1 格式
 */
@OptIn(ExperimentalEncodingApi::class)
object BackupCryptoService {

    const val BACKUP_PBKDF2_ITERATIONS = 600_000
    const val MIN_IMPORT_PBKDF2_ITERATIONS = 10_000
    const val MAX_IMPORT_PBKDF2_ITERATIONS = 2_000_000
    const val MAX_BACKUP_IMPORT_BYTES = 10 * 1024 * 1024
    private const val SALT_BYTES = 16
    private const val TOTP_POOL_HKDF_INFO = "laclave-v2-totp-pool"
    private const val PASSKEY_VAULT_HKDF_INFO = "laclave-v2-passkey-vault"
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

    fun exportModernBackup(
        notes: List<PassNoteDto>,
        password: CharArray,
        options: BackupExportOptions = BackupExportOptions(),
        poolTotpUris: List<String> = emptyList(),
        quickTotpOrderKeys: List<String> = emptyList(),
        passkeys: List<PasskeyBackupItemDto> = emptyList()
    ): String {
        require(password.isNotEmpty() && password.any { !it.isWhitespace() }) {
            "导出密钥不能为空"
        }

        val sanitizedNotes = notes.map { note ->
            val nextUris = if (options.includeAutofill) note.uris else emptyList()
            val nextTotp = if (options.totpScope == BackupTotpExportScope.NONE) null else note.totpUri
            if (nextUris === note.uris && nextTotp == note.totpUri) {
                note
            } else {
                note.copy(uris = nextUris, totpUri = nextTotp)
            }
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val key = deriveBackupKey(password, salt, BACKUP_PBKDF2_ITERATIONS)

        return try {
            val plaintext = CryptoJson.compact.encodeToString(sanitizedNotes)
            val encrypted = AesGcmCipher.encrypt(key, plaintext)
            val checksum = AesGcmCipher.computeSha256Hex(encrypted.ciphertext)

            // 写出前强制内存自解密闭环校验 (Pre-flight Self-Test)，杜绝死档
            val verifiedPlaintext = AesGcmCipher.decrypt(key, encrypted.ciphertext, encrypted.iv)
            val originHash = AesGcmCipher.computeSha256Hex(plaintext)
            val verifiedHash = AesGcmCipher.computeSha256Hex(verifiedPlaintext)
            if (originHash != verifiedHash) {
                throw IllegalStateException("导出前完整性自检失败：数据一致性校验不匹配")
            }

            val cleanPoolUris = if (options.totpScope == BackupTotpExportScope.ALL) {
                poolTotpUris.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            } else {
                emptyList()
            }
            val cleanOrderKeys = if (options.totpScope == BackupTotpExportScope.ALL) {
                quickTotpOrderKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            } else {
                emptyList()
            }

            // 仅当携带全部 TOTP 且存在独立池或快捷排序数据时写入可选扩展块，保持旧版客户端 100% 向前兼容
            val poolVaultDto = if (cleanPoolUris.isNotEmpty() || cleanOrderKeys.isNotEmpty()) {
                val subkey = AesGcmCipher.deriveHkdfSha256(
                    ikm = key,
                    info = TOTP_POOL_HKDF_INFO.toByteArray(Charsets.UTF_8),
                    salt = salt
                )
                try {
                    val aad = checksum.toByteArray(Charsets.UTF_8)
                    val poolPayload = TotpPoolBackupPayloadDto(
                        uris = cleanPoolUris,
                        quickOrder = cleanOrderKeys
                    )
                    val poolPlain = CryptoJson.compact.encodeToString(poolPayload)
                    val poolEnc = AesGcmCipher.encrypt(subkey, poolPlain, aad)
                    if (poolEnc.iv == encrypted.iv) {
                        throw IllegalStateException("导出前安全自检失败：扩展块 IV 与主密文冲突")
                    }
                    val poolChecksum = AesGcmCipher.computeSha256Hex(poolEnc.ciphertext)

                    // 扩展块同步执行自解密与反序列化闭环校验
                    val verifiedPoolPlain = AesGcmCipher.decrypt(subkey, poolEnc.ciphertext, poolEnc.iv, aad)
                    if (AesGcmCipher.computeSha256Hex(poolPlain) != AesGcmCipher.computeSha256Hex(verifiedPoolPlain)) {
                        throw IllegalStateException("导出前完整性自检失败：TOTP 扩展块校验不匹配")
                    }
                    CryptoJson.compact.decodeFromString<TotpPoolBackupPayloadDto>(verifiedPoolPlain)

                    BackupTotpPoolVaultDto(
                        crypto = BackupCryptoDto(
                            algorithm = "AES-256-GCM",
                            iv = poolEnc.iv,
                            tagLength = poolEnc.tagLength
                        ),
                        ciphertext = poolEnc.ciphertext,
                        checksum = poolChecksum
                    )
                } finally {
                    AesGcmCipher.wipe(subkey)
                }
            } else {
                null
            }

            // 仅当携带通行密钥且库内存在记录时写入可选扩展块，旧版客户端自动忽略保持向前兼容
            val passkeyVaultDto = if (options.includePasskeys && passkeys.isNotEmpty()) {
                val subkey = AesGcmCipher.deriveHkdfSha256(
                    ikm = key,
                    info = PASSKEY_VAULT_HKDF_INFO.toByteArray(Charsets.UTF_8),
                    salt = salt
                )
                try {
                    val aad = checksum.toByteArray(Charsets.UTF_8)
                    val pkPayload = PasskeyBackupPayloadDto(
                        version = 1,
                        passkeys = passkeys
                    )
                    val pkPlain = CryptoJson.compact.encodeToString(pkPayload)
                    val pkEnc = AesGcmCipher.encrypt(subkey, pkPlain, aad)
                    if (pkEnc.iv == encrypted.iv || pkEnc.iv == poolVaultDto?.crypto?.iv) {
                        throw IllegalStateException("导出前安全自检失败：通行密钥扩展块 IV 冲突")
                    }
                    val pkChecksum = AesGcmCipher.computeSha256Hex(pkEnc.ciphertext)

                    // 通行密钥扩展块同步执行自解密与反序列化闭环校验
                    val verifiedPkPlain = AesGcmCipher.decrypt(subkey, pkEnc.ciphertext, pkEnc.iv, aad)
                    if (AesGcmCipher.computeSha256Hex(pkPlain) != AesGcmCipher.computeSha256Hex(verifiedPkPlain)) {
                        throw IllegalStateException("导出前完整性自检失败：通行密钥扩展块校验不匹配")
                    }
                    CryptoJson.compact.decodeFromString<PasskeyBackupPayloadDto>(verifiedPkPlain)

                    BackupPasskeyVaultDto(
                        crypto = BackupCryptoDto(
                            algorithm = "AES-256-GCM",
                            iv = pkEnc.iv,
                            tagLength = pkEnc.tagLength
                        ),
                        ciphertext = pkEnc.ciphertext,
                        checksum = pkChecksum
                    )
                } finally {
                    AesGcmCipher.wipe(subkey)
                }
            } else {
                null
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
                checksum = checksum,
                totpPoolVault = poolVaultDto,
                passkeyVault = passkeyVaultDto
            )
            CryptoJson.pretty.encodeToString(pkg)
        } finally {
            AesGcmCipher.wipe(key)
        }
    }

    fun importBackupSmart(rawContent: String, password: CharArray): BackupImportResult {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        require(rawContent.length <= MAX_BACKUP_IMPORT_BYTES) { s.errBackupDecryptFailed }
        val trimmed = rawContent.trim()
        require(trimmed.isNotEmpty()) { s.errBackupEmpty }
        require(password.isNotEmpty() && password.any { !it.isWhitespace() }) { s.errBackupKeyEmpty }

        // 1. 坚决拦截未加密的明文 JSON 数组
        if (trimmed.startsWith("[") || (trimmed.startsWith("{") && !trimmed.contains("\"laclave_vault_backup\""))) {
            val parsed = runCatching { CryptoJson.compact.decodeFromString<JsonElement>(trimmed) }.getOrNull()
            if (parsed is JsonArray) {
                throw IllegalArgumentException(s.errBackupUnencrypted)
            }
        }

        // 2. 尝试按 V2 现代强加密规范包解析
        val v2Pkg = runCatching {
            CryptoJson.compact.decodeFromString<BackupV2PackageDto>(trimmed)
        }.getOrNull()?.takeIf { it.format == "laclave_vault_backup" && it.version == 2 }

        if (v2Pkg != null) {
            val computedChecksum = AesGcmCipher.computeSha256Hex(v2Pkg.ciphertext)
            if (computedChecksum != v2Pkg.checksum) {
                throw IllegalArgumentException(s.errBackupChecksumMismatch)
            }

            val poolVault = v2Pkg.totpPoolVault
            if (poolVault != null) {
                val computedPoolChecksum = AesGcmCipher.computeSha256Hex(poolVault.ciphertext)
                if (computedPoolChecksum != poolVault.checksum) {
                    throw IllegalArgumentException(s.errBackupTotpPoolMismatch)
                }
            }

            val passkeyVault = v2Pkg.passkeyVault
            if (passkeyVault != null) {
                val computedPasskeyChecksum = AesGcmCipher.computeSha256Hex(passkeyVault.ciphertext)
                if (computedPasskeyChecksum != passkeyVault.checksum) {
                    throw IllegalArgumentException(s.errBackupPasskeyVaultMismatch)
                }
            }

            val iterations = if (v2Pkg.kdf.iterations > 0) v2Pkg.kdf.iterations else BACKUP_PBKDF2_ITERATIONS
            if (iterations !in MIN_IMPORT_PBKDF2_ITERATIONS..MAX_IMPORT_PBKDF2_ITERATIONS) {
                throw IllegalArgumentException(s.errBackupDecryptFailed)
            }
            var key: ByteArray? = null
            return try {
                val salt = Base64.decode(v2Pkg.kdf.salt.trim())
                if (salt.size !in 8..64) {
                    throw IllegalArgumentException(s.errBackupDecryptFailed)
                }
                val derivedKey = deriveBackupKey(password, salt, iterations)
                key = derivedKey
                val decrypted = AesGcmCipher.decrypt(derivedKey, v2Pkg.ciphertext, v2Pkg.crypto.iv)
                val notes = CryptoJson.compact.decodeFromString<List<PassNoteDto>>(decrypted)

                var restoredPoolUris: List<String> = emptyList()
                var restoredQuickOrder: List<String> = emptyList()
                if (poolVault != null) {
                    val subkey = AesGcmCipher.deriveHkdfSha256(
                        ikm = derivedKey,
                        info = TOTP_POOL_HKDF_INFO.toByteArray(Charsets.UTF_8),
                        salt = salt
                    )
                    try {
                        val aad = v2Pkg.checksum.toByteArray(Charsets.UTF_8)
                        val poolPlain = AesGcmCipher.decrypt(subkey, poolVault.ciphertext, poolVault.crypto.iv, aad)
                        val poolPayload = CryptoJson.compact.decodeFromString<TotpPoolBackupPayloadDto>(poolPlain)
                        restoredPoolUris = poolPayload.uris
                        restoredQuickOrder = poolPayload.quickOrder
                    } finally {
                        AesGcmCipher.wipe(subkey)
                    }
                }

                var restoredPasskeys: List<PasskeyImportRecord> = emptyList()
                if (passkeyVault != null) {
                    val subkey = AesGcmCipher.deriveHkdfSha256(
                        ikm = derivedKey,
                        info = PASSKEY_VAULT_HKDF_INFO.toByteArray(Charsets.UTF_8),
                        salt = salt
                    )
                    try {
                        val aad = v2Pkg.checksum.toByteArray(Charsets.UTF_8)
                        val pkPlain = AesGcmCipher.decrypt(subkey, passkeyVault.ciphertext, passkeyVault.crypto.iv, aad)
                        val pkPayload = CryptoJson.compact.decodeFromString<PasskeyBackupPayloadDto>(pkPlain)
                        restoredPasskeys = pkPayload.passkeys.map { item ->
                            PasskeyImportRecord(
                                credentialId = item.credentialId,
                                rpId = item.rpId,
                                rpName = item.rpName,
                                userHandle = item.userHandle,
                                userName = item.userName,
                                userDisplayName = item.userDisplayName,
                                privateKeyPkcs8Base64 = item.privateKeyPkcs8,
                                origin = item.origin,
                                entryId = item.entryId,
                                algorithm = item.algorithm,
                                signCount = item.signCount,
                                createdAt = item.createdAt,
                                lastUsedAt = item.lastUsedAt
                            )
                        }
                    } finally {
                        AesGcmCipher.wipe(subkey)
                    }
                }

                BackupImportResult(
                    notes = notes,
                    version = 2,
                    poolTotpUris = restoredPoolUris,
                    quickTotpOrderKeys = restoredQuickOrder,
                    passkeys = restoredPasskeys
                )
            } catch (_: Exception) {
                throw IllegalArgumentException(s.errBackupDecryptFailed)
            } finally {
                AesGcmCipher.wipe(key)
            }
        }

        // 3. 回退至历史 V1 OpenSSL 格式解密
        val legacyNotes = LegacyOpenSslDecryptor.decryptLegacyBackup(trimmed, password)
        return BackupImportResult(notes = legacyNotes, version = 1)
    }
}

