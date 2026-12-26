package com.jc.laclave.core.crypto

import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.core.passkey.PasskeyImportRecord
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 全局共享 JSON 序列化器：容错历史未知字段，并始终输出默认值以保持 V2 契约完整
 */
object CryptoJson {
    val compact: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val pretty: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
}

@Serializable
data class PassNoteDto(
    val id: Long,
    val title: String,
    val category: String,
    val color: String? = null,
    val account: String,
    val password: String? = null,
    val extra: String? = null,
    val updatedAt: Long? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val uris: List<String> = emptyList(),
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val totpUri: String? = null
)

@Serializable
data class KeyWrapInfoDto(
    val type: String,
    val wrappedDek: String,
    val wrapIv: String
)

@Serializable
data class VaultCipherInfoDto(
    val algorithm: String = "AES-256-GCM",
    val iv: String,
    val tagLength: Int = 128,
    val ciphertext: String
)

@Serializable
data class VaultMetaInfoDto(
    val updatedAt: Long,
    val itemCount: Int,
    val schemaVersion: Int = 2
)

@Serializable
data class VaultV2DataDto(
    val magic: String,
    val version: Int,
    val keyWrap: KeyWrapInfoDto,
    val cipher: VaultCipherInfoDto,
    val meta: VaultMetaInfoDto
)

@Serializable
data class PinAuthRecordDto(
    val algorithm: String = "PBKDF2-HMAC-SHA256",
    val iterations: Int = 600_000,
    val salt: String,
    val hash: String,
    val updatedAt: Long
)

@Serializable
data class LockoutStateDto(
    val failedAttempts: Int = 0,
    val lockedUntil: Long = 0L,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val lockedElapsedDeadlineMs: Long = 0L,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val bootCount: Int = 0
)

@Serializable
data class BackupKdfDto(
    val algorithm: String = "PBKDF2",
    val hash: String = "SHA-256",
    val iterations: Int = 600_000,
    val salt: String
)

@Serializable
data class BackupCryptoDto(
    val algorithm: String = "AES-256-GCM",
    val iv: String,
    val tagLength: Int = 128
)

enum class BackupTotpExportScope {
    ALL,
    BOUND_ONLY,
    NONE
}

data class BackupExportOptions(
    val includeAutofill: Boolean = true,
    val totpScope: BackupTotpExportScope = BackupTotpExportScope.ALL,
    val includePasskeys: Boolean = true
)

@Serializable
data class BackupTotpPoolVaultDto(
    val crypto: BackupCryptoDto,
    val ciphertext: String,
    val checksum: String
)

@Serializable
data class TotpPoolBackupPayloadDto(
    val uris: List<String> = emptyList(),
    val quickOrder: List<String> = emptyList()
)

@Serializable
data class BackupPasskeyVaultDto(
    val crypto: BackupCryptoDto,
    val ciphertext: String,
    val checksum: String
)

@Serializable
data class PasskeyBackupItemDto(
    val credentialId: String,
    val entryId: Long? = null,
    val rpId: String,
    val rpName: String = "",
    val userHandle: String,
    val userName: String = "",
    val userDisplayName: String = "",
    val privateKeyPkcs8: String,
    val origin: String? = null,
    val algorithm: Int = PasskeyCryptoEngine.COSE_ALG_ES256,
    val signCount: Long = 0L,
    val createdAt: Long = 0L,
    val lastUsedAt: Long = 0L
)

@Serializable
data class PasskeyBackupPayloadDto(
    val version: Int = 1,
    val passkeys: List<PasskeyBackupItemDto> = emptyList()
)

@Serializable
data class BackupV2PackageDto(
    val format: String = "laclave_vault_backup",
    val version: Int = 2,
    val createdAt: Long,
    val kdf: BackupKdfDto,
    val crypto: BackupCryptoDto,
    val ciphertext: String,
    val checksum: String,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val totpPoolVault: BackupTotpPoolVaultDto? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val passkeyVault: BackupPasskeyVaultDto? = null
)

@Serializable
data class TotpBackupV1PackageDto(
    val format: String = "laclave_totp_backup",
    val version: Int = 1,
    val createdAt: Long,
    val kdf: BackupKdfDto,
    val crypto: BackupCryptoDto,
    val ciphertext: String,
    val checksum: String
)

data class BackupImportResult(
    val notes: List<PassNoteDto>,
    val version: Int,
    val poolTotpUris: List<String> = emptyList(),
    val quickTotpOrderKeys: List<String> = emptyList(),
    val passkeys: List<PasskeyImportRecord> = emptyList()
)

data class LegacyPrefsSnapshot(
    val themeMode: String = "light",
    val fontSizeMode: String = "standard",
    val bioEnabled: Boolean = true,
    val pinLength: Int = 4,
    val fastCatEditEnabled: Boolean = true,
    val allowPasswordCopy: Boolean = false,
    val shuffleKeypadEnabled: Boolean = true,
    val allowScreenshot: Boolean = false
)

