package com.jc.laclave.data.db.dao

import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.jc.laclave.data.db.entities.ImportedTotpEntity
import com.jc.laclave.data.db.entities.PasskeyCredentialEntity
import com.jc.laclave.data.db.entities.VaultEntryUriEntity

/**
 * M9+ AutofillService DAO 接口（保持 vault_entry_uris 表结构零迁移）
 */
@Dao
interface VaultEntryUriDao {
    @Query("SELECT * FROM vault_entry_uris")
    suspend fun getAllUris(): List<VaultEntryUriEntity>

    @Query("SELECT * FROM vault_entry_uris WHERE entryId = :entryId")
    suspend fun getUrisForEntry(entryId: Long): List<VaultEntryUriEntity>

    @Query("SELECT * FROM vault_entry_uris WHERE uriHash = :uriHash")
    suspend fun findByUriHash(uriHash: String): List<VaultEntryUriEntity>

    @Query("SELECT * FROM vault_entry_uris WHERE uriHash IN (:uriHashes)")
    suspend fun findByUriHashes(uriHashes: List<String>): List<VaultEntryUriEntity>

    @Query("SELECT * FROM vault_entry_uris WHERE entryId = :entryId AND uriHash = :uriHash LIMIT 1")
    suspend fun findByEntryAndHash(entryId: Long, uriHash: String): VaultEntryUriEntity?

    /** 锁定态存在性探测专用只读查询：过滤已软删条目且绝不触碰主表任何密文列 */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM vault_entry_uris u " +
            "INNER JOIN vault_entries e ON u.entryId = e.id " +
            "WHERE e.isDeleted = 0 AND u.uriHash IN (:uriHashes))"
    )
    suspend fun existsActiveByUriHashes(uriHashes: List<String>): Boolean

    /** 锁定态兄弟子域回退校验：仅读取活跃条目的 Web URI 密文列 */
    @Query(
        "SELECT u.uriValue FROM vault_entry_uris u " +
            "INNER JOIN vault_entries e ON u.entryId = e.id " +
            "WHERE e.isDeleted = 0 AND u.uriType = 2"
    )
    suspend fun getActiveWebUriValues(): List<String>

    /** 锁定态 TOTP 专属探测：仅检查已绑定且配置了 TOTP 的活跃条目 */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM vault_entry_uris u " +
            "INNER JOIN vault_entries e ON u.entryId = e.id " +
            "WHERE e.isDeleted = 0 AND e.totpEnc IS NOT NULL AND e.totpEnc != '' " +
            "AND u.uriHash IN (:uriHashes))"
    )
    suspend fun existsActiveTotpByUriHashes(uriHashes: List<String>): Boolean

    /** 锁定态 TOTP 兄弟子域探测：仅读取配置了 TOTP 的活跃条目 Web URI 密文列 */
    @Query(
        "SELECT DISTINCT u.uriValue FROM vault_entry_uris u " +
            "INNER JOIN vault_entries e ON u.entryId = e.id " +
            "WHERE e.isDeleted = 0 AND e.totpEnc IS NOT NULL AND e.totpEnc != '' " +
            "AND u.uriType = 2"
    )
    suspend fun getActiveWebUriValuesWithTotp(): List<String>

    @Upsert
    suspend fun upsertUri(uri: VaultEntryUriEntity)

    @Query("DELETE FROM vault_entry_uris WHERE entryId = :entryId")
    suspend fun deleteUrisForEntry(entryId: Long)

    @Query("DELETE FROM vault_entry_uris WHERE uriId = :uriId")
    suspend fun deleteByUriId(uriId: Long)

    @Query("UPDATE vault_entry_uris SET lastMatchedAt = :lastMatchedAt WHERE uriId = :uriId")
    suspend fun updateLastMatchedAt(uriId: Long, lastMatchedAt: Long)

    @Transaction
    suspend fun replaceUrisForEntry(entryId: Long, uris: List<VaultEntryUriEntity>) {
        val existingByHash = getUrisForEntry(entryId).associateBy { it.uriHash }
        deleteUrisForEntry(entryId)
        for (item in uris.distinctBy { it.uriHash }) {
            val prev = existingByHash[item.uriHash]
            upsertUri(
                if (prev != null) {
                    item.copy(
                        isAutoLearned = prev.isAutoLearned && item.isAutoLearned,
                        lastMatchedAt = maxOf(prev.lastMatchedAt, item.lastMatchedAt)
                    )
                } else {
                    item
                }
            )
        }
    }

    @Transaction
    suspend fun upsertUriIdempotent(entity: VaultEntryUriEntity) {
        val existing = findByEntryAndHash(entity.entryId, entity.uriHash)
        if (existing != null) {
            upsertUri(
                existing.copy(
                    uriValue = entity.uriValue,
                    uriType = entity.uriType,
                    isAutoLearned = existing.isAutoLearned && entity.isAutoLearned,
                    lastMatchedAt = maxOf(existing.lastMatchedAt, entity.lastMatchedAt)
                )
            )
        } else {
            upsertUri(entity)
        }
    }
}

/**
 * CredentialProviderService (Passkey) DAO 接口：锁定态仅通过 rpIdHash 盲索引做存在性探测
 */
@Dao
interface PasskeyCredentialDao {
    @Query("SELECT * FROM passkey_credentials ORDER BY lastUsedAt DESC, createdAt DESC")
    suspend fun getAll(): List<PasskeyCredentialEntity>

    @Query("SELECT * FROM passkey_credentials WHERE entryId = :entryId ORDER BY lastUsedAt DESC, createdAt DESC")
    suspend fun findByEntryId(entryId: Long): List<PasskeyCredentialEntity>

    @Query("SELECT * FROM passkey_credentials WHERE rpIdHash = :rpIdHash ORDER BY lastUsedAt DESC, createdAt DESC")
    suspend fun findByRpIdHash(rpIdHash: String): List<PasskeyCredentialEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM passkey_credentials)")
    suspend fun hasAny(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM passkey_credentials WHERE rpIdHash = :rpIdHash)")
    suspend fun existsByRpIdHash(rpIdHash: String): Boolean

    @Upsert
    suspend fun upsertCredential(credential: PasskeyCredentialEntity)

    @Upsert
    suspend fun upsertAll(credentials: List<PasskeyCredentialEntity>)

    @Query("DELETE FROM passkey_credentials WHERE credentialId = :credentialId")
    suspend fun deleteByCredentialId(credentialId: String)

    @Query("DELETE FROM passkey_credentials")
    suspend fun deleteAll()

    @Query("UPDATE passkey_credentials SET signCount = CASE WHEN signCount < 9223372036854775807 THEN MAX(signCount + 1, :signCount) ELSE signCount END, lastUsedAt = MAX(lastUsedAt, :lastUsedAt) WHERE credentialId = :credentialId")
    suspend fun updateUsage(credentialId: String, signCount: Long, lastUsedAt: Long)

    @Query("UPDATE passkey_credentials SET originEnc = :originEnc WHERE credentialId = :credentialId")
    suspend fun updateOrigin(credentialId: String, originEnc: String)

    @Query("UPDATE passkey_credentials SET entryId = :entryId WHERE credentialId = :credentialId")
    suspend fun updateEntryBinding(credentialId: String, entryId: Long?)
}

/**
 * M10+ 已导入 TOTP 暂存池 DAO
 */
@Dao
interface ImportedTotpDao {
    @Query("SELECT * FROM imported_totps ORDER BY importedAt DESC, id DESC")
    suspend fun getAll(): List<ImportedTotpEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ImportedTotpEntity>)

    @Query("UPDATE imported_totps SET totpUriEnc = :totpUriEnc WHERE id = :id")
    suspend fun updateTotpUriById(id: Long, totpUriEnc: String)

    @Query("DELETE FROM imported_totps WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM imported_totps")
    suspend fun deleteAll()
}

