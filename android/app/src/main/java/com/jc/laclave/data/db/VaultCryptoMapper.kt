package com.jc.laclave.data.db

import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.core.passkey.WebAuthnCodec
import com.jc.laclave.core.totp.ImportedTotpDto
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.db.entities.ImportedTotpEntity
import com.jc.laclave.data.db.entities.PasskeyCredentialEntity
import com.jc.laclave.data.db.entities.VaultEntryEntity
import com.jc.laclave.data.db.entities.VaultEntryUriEntity
import com.jc.laclave.data.vault.VibrantColors
import kotlinx.serialization.encodeToString
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Room 实体与 PassNoteDto 之间的字段级 AES-256-GCM 加解密映射器
 * 每列独立生成 12 字节随机 IV，密文格式为 "$ivBase64:$ciphertextBase64"
 */
object VaultCryptoMapper {

    fun encryptField(dekBytes: ByteArray, value: String): String {
        val payload = AesGcmCipher.encrypt(dekBytes, value)
        return "${payload.iv}:${payload.ciphertext}"
    }

    fun decryptField(dekBytes: ByteArray, packed: String): String {
        val sep = packed.indexOf(':')
        require(sep > 0 && sep < packed.lastIndex) { "密文字段格式损坏" }
        val iv = packed.substring(0, sep)
        val ciphertext = packed.substring(sep + 1)
        return AesGcmCipher.decrypt(dekBytes, ciphertext, iv)
    }

    private fun encryptBytesField(dekBytes: ByteArray, plaintextBytes: ByteArray): String {
        val payload = AesGcmCipher.encryptBytes(dekBytes, plaintextBytes)
        return "${payload.iv}:${payload.ciphertext}"
    }

    private fun decryptBytesField(dekBytes: ByteArray, packed: String): ByteArray {
        val sep = packed.indexOf(':')
        require(sep > 0 && sep < packed.lastIndex) { "密文字段格式损坏" }
        val iv = packed.substring(0, sep)
        val ciphertext = packed.substring(sep + 1)
        return AesGcmCipher.decryptToBytes(dekBytes, ciphertext, iv)
    }

    fun toEntity(
        note: PassNoteDto,
        dekBytes: ByteArray,
        createdAtFallback: Long = System.currentTimeMillis()
    ): VaultEntryEntity {
        return VaultEntryEntity(
            id = note.id,
            categoryName = note.category.ifBlank { "未分类" },
            colorHex = note.color,
            titleEnc = encryptField(dekBytes, note.title),
            accountEnc = encryptField(dekBytes, note.account),
            passwordEnc = note.password?.let { encryptField(dekBytes, it) },
            extraEnc = note.extra?.let { encryptField(dekBytes, it) },
            totpEnc = note.totpUri?.takeIf { it.isNotBlank() }?.let { encryptField(dekBytes, it) },
            createdAt = createdAtFallback,
            updatedAt = note.updatedAt,
            isDeleted = false
        )
    }

    fun toDto(entity: VaultEntryEntity, dekBytes: ByteArray): PassNoteDto {
        return PassNoteDto(
            id = entity.id,
            title = decryptField(dekBytes, entity.titleEnc),
            category = entity.categoryName,
            color = entity.colorHex,
            account = decryptField(dekBytes, entity.accountEnc),
            password = entity.passwordEnc?.let { decryptField(dekBytes, it) },
            extra = entity.extraEnc?.let { decryptField(dekBytes, it) },
            updatedAt = entity.updatedAt,
            totpUri = entity.totpEnc?.let { decryptField(dekBytes, it) }
        )
    }

    fun toImportedTotpEntity(
        uri: String,
        dekBytes: ByteArray,
        importedAt: Long = System.currentTimeMillis()
    ): ImportedTotpEntity {
        return ImportedTotpEntity(
            totpUriEnc = encryptField(dekBytes, uri),
            importedAt = importedAt
        )
    }

    fun toImportedTotpDto(entity: ImportedTotpEntity, dekBytes: ByteArray): ImportedTotpDto? {
        val rawUri = runCatching { decryptField(dekBytes, entity.totpUriEnc) }.getOrNull() ?: return null
        val config = OtpAuthParser.parseOtpAuthUri(rawUri) ?: return null
        return ImportedTotpDto(
            id = entity.id,
            uri = OtpAuthParser.toCanonicalUri(config),
            config = config,
            importedAt = entity.importedAt
        )
    }

    fun extractCategories(notes: List<PassNoteDto>, nowMs: Long = System.currentTimeMillis()): List<CategoryEntity> {
        val map = linkedMapOf<String, String>()
        for (note in notes) {
            val cat = note.category.ifBlank { "未分类" }
            if (!map.containsKey(cat)) {
                map[cat] = note.color ?: VibrantColors.PALETTE[0]
            }
        }
        return map.entries.mapIndexed { idx, (name, color) ->
            CategoryEntity(name = name, colorHex = color, sortOrder = idx, updatedAt = nowMs)
        }
    }

    /**
     * 派生 URI 索引专用 HMAC 密钥并计算加盐盲索引（调用方无需手动管理中间密钥生命周期）
     */
    fun computeUriHash(dekBytes: ByteArray, normalizedUri: String): String {
        val uriIndexKey = AesGcmCipher.deriveHkdfSha256(
            ikm = dekBytes,
            info = AesGcmCipher.URI_INDEX_HKDF_INFO.toByteArray(Charsets.UTF_8)
        )
        return try {
            AesGcmCipher.computeHmacSha256Hex(uriIndexKey, normalizedUri)
        } finally {
            AesGcmCipher.wipe(uriIndexKey)
        }
    }

    fun toUriEntity(
        entryId: Long,
        normalizedUri: String,
        uriType: Int,
        dekBytes: ByteArray,
        isAutoLearned: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): VaultEntryUriEntity {
        return VaultEntryUriEntity(
            entryId = entryId,
            uriValue = encryptField(dekBytes, normalizedUri),
            uriType = uriType,
            uriHash = computeUriHash(dekBytes, normalizedUri),
            isAutoLearned = isAutoLearned,
            lastMatchedAt = nowMs
        )
    }

    fun decryptUriValue(entity: VaultEntryUriEntity, dekBytes: ByteArray): String =
        decryptField(dekBytes, entity.uriValue)

    /**
     * 派生 Passkey RP ID 盲索引专用 HMAC 密钥并计算加盐哈希（规范化小写去尾点后再索引）
     */
    fun computePasskeyRpIdHash(dekBytes: ByteArray, rpId: String): String {
        val normalized = PasskeyCryptoEngine.normalizeRpId(rpId)
        val indexKey = AesGcmCipher.deriveHkdfSha256(
            ikm = dekBytes,
            info = AesGcmCipher.PASSKEY_RPID_INDEX_HKDF_INFO.toByteArray(Charsets.UTF_8)
        )
        return try {
            AesGcmCipher.computeHmacSha256Hex(indexKey, normalized)
        } finally {
            AesGcmCipher.wipe(indexKey)
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun toPasskeyEntity(
        credentialIdBase64Url: String,
        entryId: Long?,
        rpId: String,
        rpName: String,
        userHandleBase64Url: String,
        userName: String,
        userDisplayName: String,
        privateKeyPkcs8: ByteArray,
        origin: String?,
        dekBytes: ByteArray,
        algorithm: Int = PasskeyCryptoEngine.COSE_ALG_ES256,
        signCount: Long = 0L,
        createdAt: Long = System.currentTimeMillis(),
        lastUsedAt: Long = 0L
    ): PasskeyCredentialEntity {
        val normalizedRpId = PasskeyCryptoEngine.normalizeRpId(rpId)
        val normalizedCredId = WebAuthnCodec.normalizeBase64UrlNoPad(credentialIdBase64Url)
        val normalizedUserHandle = WebAuthnCodec.normalizeBase64UrlNoPad(userHandleBase64Url)
        val pkcs8Base64Bytes = Base64.encodeToByteArray(privateKeyPkcs8)
        val privateKeyEnc = try {
            encryptBytesField(dekBytes, pkcs8Base64Bytes)
        } finally {
            AesGcmCipher.wipe(pkcs8Base64Bytes)
        }
        return PasskeyCredentialEntity(
            credentialId = normalizedCredId,
            entryId = entryId,
            rpId = encryptField(dekBytes, normalizedRpId),
            rpName = encryptField(dekBytes, rpName.ifBlank { normalizedRpId }),
            userHandle = encryptField(dekBytes, normalizedUserHandle),
            userName = encryptField(dekBytes, userName),
            userDisplayName = encryptField(dekBytes, userDisplayName.ifBlank { userName }),
            privateKeyEnc = privateKeyEnc,
            signCount = signCount.coerceAtLeast(0L),
            createdAt = createdAt,
            rpIdHash = computePasskeyRpIdHash(dekBytes, normalizedRpId),
            originEnc = origin?.trim()?.takeIf { it.isNotEmpty() }?.let { encryptField(dekBytes, it) },
            lastUsedAt = lastUsedAt.coerceAtLeast(0L),
            algorithm = algorithm
        )
    }

    fun toPasskeyDto(entity: PasskeyCredentialEntity, dekBytes: ByteArray): PasskeyCredentialDto? {
        return runCatching {
            val rpId = PasskeyCryptoEngine.normalizeRpId(decryptField(dekBytes, entity.rpId))
            PasskeyCredentialDto(
                credentialId = entity.credentialId,
                entryId = entity.entryId,
                rpId = rpId,
                rpName = decryptField(dekBytes, entity.rpName),
                userHandle = WebAuthnCodec.normalizeBase64UrlNoPad(decryptField(dekBytes, entity.userHandle)),
                userName = decryptField(dekBytes, entity.userName),
                userDisplayName = decryptField(dekBytes, entity.userDisplayName),
                origin = entity.originEnc?.let { decryptField(dekBytes, it) },
                algorithm = entity.algorithm,
                signCount = entity.signCount,
                createdAt = entity.createdAt,
                lastUsedAt = entity.lastUsedAt
            )
        }.getOrNull()
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun decryptPasskeyPrivateKeyPkcs8(entity: PasskeyCredentialEntity, dekBytes: ByteArray): ByteArray {
        val plainBytes = decryptBytesField(dekBytes, entity.privateKeyEnc)
        return try {
            var start = 0
            var end = plainBytes.size
            while (start < end && plainBytes[start].toInt() in 0..32) start++
            while (end > start && plainBytes[end - 1].toInt() in 0..32) end--
            Base64.decode(plainBytes, startIndex = start, endIndex = end)
        } finally {
            AesGcmCipher.wipe(plainBytes)
        }
    }

    fun computeCanonicalNotesSha256(notes: List<PassNoteDto>): String {
        val sorted = notes
            .map {
                it.copy(
                    category = it.category.ifBlank { "未分类" },
                    uris = it.uris.distinct().sorted(),
                    totpUri = it.totpUri?.takeIf { uri -> uri.isNotBlank() }
                )
            }
            .sortedBy { it.id }
        return AesGcmCipher.computeSha256Hex(CryptoJson.compact.encodeToString(sorted))
    }
}
