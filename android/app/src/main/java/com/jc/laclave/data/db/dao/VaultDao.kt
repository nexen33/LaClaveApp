package com.jc.laclave.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.db.entities.VaultEntryEntity

@Dao
interface VaultDao {

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Query("SELECT * FROM vault_entries WHERE isDeleted = 0 ORDER BY id ASC")
    suspend fun getActiveEntries(): List<VaultEntryEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM vault_entries WHERE isDeleted = 0)")
    suspend fun hasActiveEntries(): Boolean

    @Upsert
    suspend fun upsertCategories(categories: List<CategoryEntity>)

    @Upsert
    suspend fun upsertEntries(entries: List<VaultEntryEntity>)

    @Upsert
    suspend fun upsertCategory(category: CategoryEntity)

    @Upsert
    suspend fun upsertEntry(entry: VaultEntryEntity)

    @Query("DELETE FROM vault_entries WHERE id = :id")
    suspend fun deleteEntryById(id: Long)

    @Query("DELETE FROM categories WHERE name NOT IN (SELECT DISTINCT categoryName FROM vault_entries WHERE isDeleted = 0)")
    suspend fun pruneEmptyCategories()

    @Query("DELETE FROM vault_entries")
    suspend fun clearAllEntries()

    @Query("DELETE FROM categories")
    suspend fun clearAllCategories()

    @Transaction
    suspend fun replaceAllData(categories: List<CategoryEntity>, entries: List<VaultEntryEntity>) {
        clearAllEntries()
        clearAllCategories()
        if (categories.isNotEmpty()) upsertCategories(categories)
        if (entries.isNotEmpty()) upsertEntries(entries)
    }

    @Transaction
    suspend fun saveCategoriesAndEntries(categories: List<CategoryEntity>, entries: List<VaultEntryEntity>) {
        if (categories.isNotEmpty()) upsertCategories(categories)
        if (entries.isNotEmpty()) upsertEntries(entries)
    }

    @Transaction
    suspend fun renameCategoryAndEntries(
        oldName: String,
        newName: String,
        newColorHex: String,
        nowMs: Long
    ) {
        if (oldName == newName) {
            upsertCategory(CategoryEntity(name = newName, colorHex = newColorHex, updatedAt = nowMs))
            updateEntryColorByCategory(newName, newColorHex)
        } else {
            // 先创建目标分类（若不存在则插入），再更新关联条目并清理旧空分类
            upsertCategory(CategoryEntity(name = newName, colorHex = newColorHex, updatedAt = nowMs))
            reassignCategoryForEntries(oldName, newName, newColorHex)
            pruneEmptyCategories()
        }
    }

    @Query("UPDATE vault_entries SET colorHex = :colorHex WHERE categoryName = :categoryName")
    suspend fun updateEntryColorByCategory(categoryName: String, colorHex: String)

    @Query("UPDATE vault_entries SET categoryName = :newName, colorHex = :colorHex WHERE categoryName = :oldName")
    suspend fun reassignCategoryForEntries(oldName: String, newName: String, colorHex: String)

    @Query("UPDATE vault_entries SET totpEnc = :totpEnc, updatedAt = :nowMs WHERE id = :id")
    suspend fun updateTotpForEntry(id: Long, totpEnc: String, nowMs: Long)

    @Query("UPDATE vault_entries SET totpEnc = NULL, updatedAt = :nowMs WHERE id IN (:ids)")
    suspend fun clearTotpForEntries(ids: List<Long>, nowMs: Long)

    @Query("UPDATE vault_entries SET totpEnc = NULL, updatedAt = :nowMs WHERE isDeleted = 0 AND totpEnc IS NOT NULL")
    suspend fun clearAllActiveTotps(nowMs: Long)
}

