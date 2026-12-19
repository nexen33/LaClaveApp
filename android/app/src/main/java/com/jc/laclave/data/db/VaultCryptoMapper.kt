package com.jc.laclave.data.db

import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.totp.ImportedTotpDto
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.db.entities.ImportedTotpEntity
import com.jc.laclave.data.db.entities.VaultEntryEntity
import com.jc.laclave.data.db.entities.VaultEntryUriEntity
import com.jc.laclave.data.vault.VibrantColors
import kotlinx.serialization.encodeToString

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
