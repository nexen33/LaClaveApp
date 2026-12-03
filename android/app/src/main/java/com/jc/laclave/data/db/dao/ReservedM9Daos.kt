package com.jc.laclave.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.jc.laclave.data.db.entities.PasskeyCredentialEntity
import com.jc.laclave.data.db.entities.VaultEntryUriEntity

/**
 * M9+ AutofillService 预留 DAO 接口（M8 不调用）
 */
@Dao
interface VaultEntryUriDao {
    @Query("SELECT * FROM vault_entry_uris WHERE entryId = :entryId")
    suspend fun getUrisForEntry(entryId: Long): List<VaultEntryUriEntity>

    @Query("SELECT * FROM vault_entry_uris WHERE uriHash = :uriHash")
    suspend fun findByUriHash(uriHash: String): List<VaultEntryUriEntity>

    @Upsert
    suspend fun upsertUri(uri: VaultEntryUriEntity)
}

/**
 * M9+ CredentialProviderService 预留 DAO 接口（M8 不调用）
 */
@Dao
interface PasskeyCredentialDao {
    @Query("SELECT * FROM passkey_credentials WHERE rpId = :rpId")
    suspend fun findByRpId(rpId: String): List<PasskeyCredentialEntity>

    @Upsert
    suspend fun upsertCredential(credential: PasskeyCredentialEntity)
}

