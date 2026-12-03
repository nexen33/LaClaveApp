package com.jc.laclave.data.db

import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.db.entities.VaultEntryEntity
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
            updatedAt = entity.updatedAt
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

    fun computeCanonicalNotesSha256(notes: List<PassNoteDto>): String {
        val sorted = notes
            .map { it.copy(category = it.category.ifBlank { "未分类" }) }
            .sortedBy { it.id }
        return AesGcmCipher.computeSha256Hex(CryptoJson.compact.encodeToString(sorted))
    }
}
