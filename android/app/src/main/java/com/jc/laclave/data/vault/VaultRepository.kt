package com.jc.laclave.data.vault

import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.db.dao.VaultDao
import com.jc.laclave.data.db.dao.VaultEntryUriDao
import com.jc.laclave.data.db.entities.CategoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 加密密码库仓库：Mutex 串行化 Room 加密读写，锁屏即时清零内存 DEK 与明文缓存
 */
class VaultRepository(
    private val vaultDao: VaultDao,
    private val uriDao: VaultEntryUriDao
) {

    private val mutex = Mutex()
    private var activeDek: ByteArray? = null

    private val _notes = MutableStateFlow<List<PassNoteDto>>(emptyList())
    val notes: StateFlow<List<PassNoteDto>> = _notes.asStateFlow()

    suspend fun unlockWithDek(dekBytes: ByteArray): List<PassNoteDto> = mutex.withLock {
        withContext(Dispatchers.IO) {
            AesGcmCipher.wipe(activeDek)
            val copy = dekBytes.copyOf()
            activeDek = copy

            val entities = vaultDao.getActiveEntries()
            val urisByEntryId = uriDao.getAllUris().groupBy { it.entryId }
            val decrypted = entities.map { entity ->
                val noteUris = urisByEntryId[entity.id]
                    .orEmpty()
                    .mapNotNull { row ->
                        runCatching { VaultCryptoMapper.decryptUriValue(row, copy) }.getOrNull()
                    }
                    .distinct()
                VaultCryptoMapper.toDto(entity, copy).copy(uris = noteUris)
            }
            _notes.value = decrypted
            decrypted
        }
    }

    suspend fun lockAndWipeMemory() = mutex.withLock {
        AesGcmCipher.wipe(activeDek)
        activeDek = null
        _notes.value = emptyList()
    }

    /**
     * 当 AutofillAuthActivity 写入自动记忆或自动保存条目后，仅在主库已解锁时刷新内存全量列表
     */
    suspend fun refreshAllFromDiskIfUnlocked() = mutex.withLock {
        val dek = activeDek ?: return@withLock
        withContext(Dispatchers.IO) {
            val entities = vaultDao.getActiveEntries()
            val urisByEntryId = uriDao.getAllUris().groupBy { it.entryId }
            _notes.value = entities.map { entity ->
                val noteUris = urisByEntryId[entity.id]
                    .orEmpty()
                    .mapNotNull { row ->
                        runCatching { VaultCryptoMapper.decryptUriValue(row, dek) }.getOrNull()
                    }
                    .distinct()
                VaultCryptoMapper.toDto(entity, dek).copy(uris = noteUris)
            }
        }
    }

    suspend fun upsertNote(note: PassNoteDto) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dek = checkNotNull(activeDek) { "密码库处于锁定状态" }
            val now = System.currentTimeMillis()
            val catName = note.category.ifBlank { "未分类" }
            val existingCat = vaultDao.getAllCategories().find { it.name == catName }
            val catColor = note.color ?: existingCat?.colorHex ?: VibrantColors.PALETTE[0]
            val cleanUris = note.uris
                .mapNotNull { UriNormalizer.normalizeAnyUri(it)?.first }
                .distinct()
            val normalizedNote = note.copy(category = catName, color = catColor, updatedAt = now, uris = cleanUris)

            vaultDao.saveCategoriesAndEntries(
                categories = listOf(CategoryEntity(name = catName, colorHex = catColor, updatedAt = now)),
                entries = listOf(VaultCryptoMapper.toEntity(normalizedNote, dek, now))
            )
            syncUrisForNote(normalizedNote, dek, now)

            val updated = _notes.value.toMutableList()
            val idx = updated.indexOfFirst { it.id == normalizedNote.id }
            if (idx >= 0) updated[idx] = normalizedNote else updated.add(normalizedNote)
            _notes.value = updated
        }
    }

    suspend fun deleteNote(id: Long) = mutex.withLock {
        withContext(Dispatchers.IO) {
            checkNotNull(activeDek) { "密码库处于锁定状态" }
            vaultDao.deleteEntryById(id)
            vaultDao.pruneEmptyCategories()
            _notes.value = _notes.value.filterNot { it.id == id }
        }
    }

    suspend fun mergeImportedNotes(imported: List<PassNoteDto>) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dek = checkNotNull(activeDek) { "密码库处于锁定状态" }
            val merged = mergeNotesPreservingUris(_notes.value, imported)
            val now = System.currentTimeMillis()
            val categories = VaultCryptoMapper.extractCategories(merged, now)
            val entities = merged.map { VaultCryptoMapper.toEntity(it, dek, now) }
            vaultDao.saveCategoriesAndEntries(categories, entities)
            for (note in merged) {
                syncUrisForNote(note, dek, now)
            }
            _notes.value = merged
        }
    }

    suspend fun renameCategory(oldName: String, newName: String, newColorHex: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            checkNotNull(activeDek) { "密码库处于锁定状态" }
            val cleanNew = newName.trim()
            require(cleanNew.isNotEmpty()) { "分类名称不能为空" }
            vaultDao.renameCategoryAndEntries(oldName, cleanNew, newColorHex, System.currentTimeMillis())
            _notes.value = _notes.value.map { note ->
                if (note.category == oldName) note.copy(category = cleanNew, color = newColorHex) else note
            }
        }
    }

    suspend fun reassignCategoryColors() = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dek = checkNotNull(activeDek) { "密码库处于锁定状态" }
            val currentCats = _notes.value.map { it.category }.distinct()
            val shuffled = VibrantColors.PALETTE.shuffled()
            val colorMap = currentCats.mapIndexed { i, cat -> cat to shuffled[i % shuffled.size] }.toMap()

            val updatedNotes = _notes.value.map { note ->
                note.copy(color = colorMap[note.category] ?: note.color)
            }
            val now = System.currentTimeMillis()
            val categories = colorMap.entries.mapIndexed { idx, (name, color) ->
                CategoryEntity(name = name, colorHex = color, sortOrder = idx, updatedAt = now)
            }
            val entities = updatedNotes.map { VaultCryptoMapper.toEntity(it, dek, now) }
            vaultDao.saveCategoriesAndEntries(categories, entities)
            _notes.value = updatedNotes
        }
    }

    private suspend fun syncUrisForNote(note: PassNoteDto, dekBytes: ByteArray, nowMs: Long) {
        val uriEntities = note.uris.mapNotNull { raw ->
            val (normalized, uriType) = UriNormalizer.normalizeAnyUri(raw) ?: return@mapNotNull null
            VaultCryptoMapper.toUriEntity(
                entryId = note.id,
                normalizedUri = normalized,
                uriType = uriType,
                dekBytes = dekBytes,
                isAutoLearned = false,
                nowMs = nowMs
            )
        }
        uriDao.replaceUrisForEntry(note.id, uriEntities)
    }

    companion object {
        /**
         * 合并外部/老版本备份时保留同 id 条目的本地既有 URI 绑定（绝不被老备份空列表清空）
         */
        fun mergeNotesPreservingUris(
            existingNotes: List<PassNoteDto>,
            importedNotes: List<PassNoteDto>
        ): List<PassNoteDto> {
            val merged = existingNotes.toMutableList()
            for (item in importedNotes) {
                val idx = merged.indexOfFirst { it.id == item.id }
                if (idx >= 0) {
                    val existing = merged[idx]
                    val combinedUris = (existing.uris + item.uris)
                        .mapNotNull { UriNormalizer.normalizeAnyUri(it)?.first }
                        .distinct()
                    merged[idx] = item.copy(uris = combinedUris)
                } else {
                    val cleanUris = item.uris
                        .mapNotNull { UriNormalizer.normalizeAnyUri(it)?.first }
                        .distinct()
                    merged.add(item.copy(uris = cleanUris))
                }
            }
            return merged
        }
    }
}

