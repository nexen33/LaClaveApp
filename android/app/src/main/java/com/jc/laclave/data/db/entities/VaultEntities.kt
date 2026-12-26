package com.jc.laclave.data.db.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey
    val name: String,
    val colorHex: String,
    val sortOrder: Int = 0,
    val updatedAt: Long = 0L
)

@Entity(
    tableName = "vault_entries",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["name"],
            childColumns = ["categoryName"],
            onUpdate = ForeignKey.CASCADE,
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index(value = ["categoryName"])]
)
data class VaultEntryEntity(
    @PrimaryKey
    val id: Long,
    val categoryName: String,
    val colorHex: String? = null,
    val titleEnc: String,
    val accountEnc: String,
    val passwordEnc: String? = null,
    val extraEnc: String? = null,
    val totpEnc: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long? = null,
    val isDeleted: Boolean = false
)

/**
 * M9+ AutofillService 预留表：解耦用户标题与机器匹配 URI（M8 仅占位，不实现自动填充逻辑）
 */
@Entity(
    tableName = "vault_entry_uris",
    foreignKeys = [
        ForeignKey(
            entity = VaultEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["entryId"]), Index(value = ["uriHash"])]
)
data class VaultEntryUriEntity(
    @PrimaryKey(autoGenerate = true)
    val uriId: Long = 0L,
    val entryId: Long,
    val uriValue: String,
    val uriType: Int,
    val uriHash: String,
    val isAutoLearned: Boolean = false,
    val lastMatchedAt: Long = 0L
)

/**
 * CredentialProviderService (Passkeys) 凭证表：
 * - 除主键 credentialId 与盲索引 rpIdHash 外，全部元数据及 PKCS#8 私钥均列级 AES-256-GCM 独立 IV 加密
 */
@Entity(
    tableName = "passkey_credentials",
    foreignKeys = [
        ForeignKey(
            entity = VaultEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["entryId"]), Index(value = ["rpIdHash"])]
)
data class PasskeyCredentialEntity(
    @PrimaryKey
    val credentialId: String,
    val entryId: Long? = null,
    val rpId: String,
    val rpName: String,
    val userHandle: String,
    val userName: String,
    val userDisplayName: String,
    val privateKeyEnc: String,
    val signCount: Long = 0L,
    val createdAt: Long = 0L,
    val rpIdHash: String = "",
    val originEnc: String? = null,
    val lastUsedAt: Long = 0L,
    val algorithm: Int = -7
)

/**
 * M10+ 外部导入 TOTP 暂存池表：与主表密文隔离加密，绑定账号后原子消费删除
 */
@Entity(tableName = "imported_totps")
data class ImportedTotpEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val totpUriEnc: String,
    val importedAt: Long = 0L
)

