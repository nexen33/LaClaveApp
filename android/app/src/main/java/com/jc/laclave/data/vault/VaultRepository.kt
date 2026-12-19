package com.jc.laclave.data.vault

import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.totp.ImportedTotpDto
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpConfig
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.db.dao.ImportedTotpDao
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
    private val uriDao: VaultEntryUriDao,
    private val importedTotpDao: ImportedTotpDao? = null,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() }
) {

    private val mutex = Mutex()
    @Volatile
    private var activeDek: ByteArray? = null

    private val _notes = MutableStateFlow<List<PassNoteDto>>(emptyList())
    val notes: StateFlow<List<PassNoteDto>> = _notes.asStateFlow()

    private val _importedTotps = MutableStateFlow<List<ImportedTotpDto>>(emptyList())
    val importedTotps: StateFlow<List<ImportedTotpDto>> = _importedTotps.asStateFlow()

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
            _importedTotps.value = loadImportedTotpsLocked(copy)
            decrypted
        }
    }

    suspend fun lockAndWipeMemory() = mutex.withLock {
        lockAndWipeMemorySync()
    }

    /**
     * 非挂起同步清零内存态密钥与明文列表（供 ViewModel.onCleared 等不可挂起生命周期使用）
     */
    fun lockAndWipeMemorySync() {
        val dek = activeDek
        activeDek = null
        AesGcmCipher.wipe(dek)
        _notes.value = emptyList()
        _importedTotps.value = emptyList()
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
            _importedTotps.value = loadImportedTotpsLocked(dek)
        }
    }

    suspend fun upsertNote(note: PassNoteDto, consumePoolTotpId: Long? = null) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dek = checkNotNull(activeDek) { "密码库处于锁定状态" }
            val now = System.currentTimeMillis()
            val catName = note.category.ifBlank { "未分类" }
            val existingCat = vaultDao.getAllCategories().find { it.name == catName }
            val catColor = note.color ?: existingCat?.colorHex ?: VibrantColors.PALETTE[0]
            val cleanUris = note.uris
                .mapNotNull { UriNormalizer.normalizeAnyUri(it)?.first }
                .distinct()
            val cleanTotpUri = note.totpUri?.takeIf { it.isNotBlank() }?.let { raw ->
                OtpAuthParser.parseOtpAuthUri(raw)?.let { OtpAuthParser.toCanonicalUri(it) }
            }
            val normalizedNote = note.copy(
                category = catName,
                color = catColor,
                updatedAt = now,
                uris = cleanUris,
                totpUri = cleanTotpUri
            )

            runInTransaction {
                vaultDao.saveCategoriesAndEntries(
                    categories = listOf(CategoryEntity(name = catName, colorHex = catColor, updatedAt = now)),
                    entries = listOf(VaultCryptoMapper.toEntity(normalizedNote, dek, now))
                )
                syncUrisForNote(normalizedNote, dek, now)
            }

            val updated = _notes.value.toMutableList()
            val idx = updated.indexOfFirst { it.id == normalizedNote.id }
            if (idx >= 0) updated[idx] = normalizedNote else updated.add(normalizedNote)
            _notes.value = updated
        }
    }

    suspend fun importTotpsToPool(configs: List<TotpConfig>): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dek = checkNotNull(activeDek) { "密码库处于锁定状态" }
            val dao = importedTotpDao ?: return@withContext 0
            if (configs.isEmpty()) return@withContext 0

            val existingKeys = HashSet<String>()
            for (note in _notes.value) {
                val uri = note.totpUri ?: continue
                OtpAuthParser.parseOtpAuthUri(uri)?.let {
                    existingKeys.add(TotpExchangeService.secretFingerprint(it))
                }
            }
            for (pooled in _importedTotps.value) {
                existingKeys.add(TotpExchangeService.secretFingerprint(pooled.config))
            }

            val now = System.currentTimeMillis()
            val toInsert = mutableListOf<com.jc.laclave.data.db.entities.ImportedTotpEntity>()
            for (cfg in configs) {
                val key = TotpExchangeService.secretFingerprint(cfg)
                if (existingKeys.add(key)) {
                    val canonical = OtpAuthParser.toCanonicalUri(cfg)
                    toInsert.add(VaultCryptoMapper.toImportedTotpEntity(canonical, dek, now))
                }
            }
            if (toInsert.isNotEmpty()) {
                dao.insertAll(toInsert)
                _importedTotps.value = loadImportedTotpsLocked(dek)
            }
            toInsert.size
        }
    }

    private suspend fun loadImportedTotpsLocked(dekBytes: ByteArray): List<ImportedTotpDto> {
        val dao = importedTotpDao ?: return emptyList()
        return dao.getAll().mapNotNull { VaultCryptoMapper.toImportedTotpDto(it, dekBytes) }
    }

    /**
     * 按密码学指纹删除已绑定条目 TOTP 与导入暂存池记录（仅解除 TOTP 绑定，绝不删除账号密码本身）
     */
    suspend fun deleteTotpByFingerprint(fingerprint: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            checkNotNull(activeDek) { "密码库处于锁定状态" }
            val matchedNoteIds = _notes.value.mapNotNull { note ->
                val uri = note.totpUri?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val cfg = OtpAuthParser.parseOtpAuthUri(uri) ?: return@mapNotNull null
                if (TotpExchangeService.secretFingerprint(cfg) == fingerprint) note.id else null
            }
            val matchedPoolIds = _importedTotps.value
                .filter { TotpExchangeService.secretFingerprint(it.config) == fingerprint }
                .map { it.id }
            if (matchedNoteIds.isEmpty() && matchedPoolIds.isEmpty()) {
                return@withContext false
            }

            val now = System.currentTimeMillis()
            val dao = importedTotpDao
            runInTransaction {
                if (matchedNoteIds.isNotEmpty()) {
                    vaultDao.clearTotpForEntries(matchedNoteIds, now)
                }
                if (dao != null) {
                    for (poolId in matchedPoolIds) {
                        dao.deleteById(poolId)
                    }
                }
            }

            if (matchedNoteIds.isNotEmpty()) {
                val idSet = matchedNoteIds.toSet()
                _notes.value = _notes.value.map { note ->
                    if (note.id in idSet) note.copy(totpUri = null, updatedAt = now) else note
                }
            }
            if (matchedPoolIds.isNotEmpty()) {
                val poolIdSet = matchedPoolIds.toSet()
                _importedTotps.value = _importedTotps.value.filterNot { it.id in poolIdSet }
            }
            true
        }
    }

    /**
     * 清空全部已绑定及暂存池 TOTP（仅清空 TOTP 字段与导入表，账号密码条目完整保留）
     */
    suspend fun clearAllTotps(): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            checkNotNull(activeDek) { "密码库处于锁定状态" }
            val totalCount = TotpExchangeService.buildUnifiedTotpEntries(_notes.value, _importedTotps.value).size
            if (totalCount == 0) return@withContext 0

            val now = System.currentTimeMillis()
            val dao = importedTotpDao
            runInTransaction {
                vaultDao.clearAllActiveTotps(now)
                dao?.deleteAll()
            }
            _notes.value = _notes.value.map { note ->
                if (!note.totpUri.isNullOrBlank()) note.copy(totpUri = null, updatedAt = now) else note
            }
            _importedTotps.value = emptyList()
            totalCount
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
            runInTransaction {
                vaultDao.saveCategoriesAndEntries(categories, entities)
                for (note in merged) {
                    syncUrisForNote(note, dek, now)
                }
            }
            _notes.value = merged
        }
    }

    /**
     * 备份恢复原子事务提交：在单次 SQLite 事务内同步写入分类、账号、自动填充索引与未绑定 TOTP 暂存池
     */
    suspend fun restoreBackupAtomically(
        importedNotes: List<PassNoteDto>,
        poolTotpConfigs: List<TotpConfig>
    ): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dek = checkNotNull(activeDek) { "密码库处于锁定状态" }
            val mergedNotes = mergeNotesPreservingUris(_notes.value, importedNotes)
            val now = System.currentTimeMillis()
            val categories = VaultCryptoMapper.extractCategories(mergedNotes, now)
            val entities = mergedNotes.map { VaultCryptoMapper.toEntity(it, dek, now) }

            val dao = importedTotpDao
            val toInsertPool = mutableListOf<com.jc.laclave.data.db.entities.ImportedTotpEntity>()
            if (dao != null && poolTotpConfigs.isNotEmpty()) {
                val existingKeys = HashSet<String>()
                for (note in mergedNotes) {
                    val uri = note.totpUri ?: continue
                    OtpAuthParser.parseOtpAuthUri(uri)?.let {
                        existingKeys.add(TotpExchangeService.secretFingerprint(it))
                    }
                }
                for (pooled in _importedTotps.value) {
                    existingKeys.add(TotpExchangeService.secretFingerprint(pooled.config))
                }
                for (cfg in poolTotpConfigs) {
                    val key = TotpExchangeService.secretFingerprint(cfg)
                    if (existingKeys.add(key)) {
                        val canonical = OtpAuthParser.toCanonicalUri(cfg)
                        toInsertPool.add(VaultCryptoMapper.toImportedTotpEntity(canonical, dek, now))
                    }
                }
            }

            runInTransaction {
                vaultDao.saveCategoriesAndEntries(categories, entities)
                for (note in mergedNotes) {
                    syncUrisForNote(note, dek, now)
                }
                if (dao != null && toInsertPool.isNotEmpty()) {
                    dao.insertAll(toInsertPool)
                }
            }

            _notes.value = mergedNotes
            if (dao != null && toInsertPool.isNotEmpty()) {
                _importedTotps.value = loadImportedTotpsLocked(dek)
            }
            toInsertPool.size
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
                    val preservedTotp = item.totpUri?.takeIf { it.isNotBlank() } ?: existing.totpUri
                    merged[idx] = item.copy(uris = combinedUris, totpUri = preservedTotp)
                } else {
                    val cleanUris = item.uris
                        .mapNotNull { UriNormalizer.normalizeAnyUri(it)?.first }
                        .distinct()
                    merged.add(item.copy(uris = cleanUris, totpUri = item.totpUri?.takeIf { it.isNotBlank() }))
                }
            }
            return merged
        }
    }
}

