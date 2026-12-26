package com.jc.laclave.data.vault

import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.PasskeyBackupItemDto
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.core.passkey.PasskeyImportRecord
import com.jc.laclave.core.passkey.PasskeyOriginVerifier
import com.jc.laclave.core.passkey.WebAuthnCodec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import com.jc.laclave.core.totp.ImportedTotpDto
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpConfig
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.db.dao.ImportedTotpDao
import com.jc.laclave.data.db.dao.PasskeyCredentialDao
import com.jc.laclave.data.db.dao.VaultDao
import com.jc.laclave.data.db.dao.VaultEntryUriDao
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.db.entities.PasskeyCredentialEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * 加密密码库仓库：Mutex 串行化 Room 加密读写，锁屏即时清零内存 DEK 与明文缓存
 */
class VaultRepository(
    private val vaultDao: VaultDao,
    private val uriDao: VaultEntryUriDao,
    private val importedTotpDao: ImportedTotpDao? = null,
    private val passkeyDao: PasskeyCredentialDao? = null,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() }
) {

    private val mutex = Mutex()
    private val dekLock = Any()
    private val unlockGeneration = AtomicLong(0L)
    @Volatile
    private var activeDek: ByteArray? = null

    private fun snapshotDekLocked(): Pair<Long, ByteArray>? = synchronized(dekLock) {
        val current = activeDek ?: return null
        unlockGeneration.get() to current.copyOf()
    }

    private fun isSameUnlockGeneration(gen: Long): Boolean = synchronized(dekLock) {
        unlockGeneration.get() == gen && activeDek != null
    }

    private val _notes = MutableStateFlow<List<PassNoteDto>>(emptyList())
    val notes: StateFlow<List<PassNoteDto>> = _notes.asStateFlow()

    private val _importedTotps = MutableStateFlow<List<ImportedTotpDto>>(emptyList())
    val importedTotps: StateFlow<List<ImportedTotpDto>> = _importedTotps.asStateFlow()

    private val _passkeys = MutableStateFlow<List<PasskeyCredentialDto>>(emptyList())
    val passkeys: StateFlow<List<PasskeyCredentialDto>> = _passkeys.asStateFlow()

    suspend fun unlockWithDek(dekBytes: ByteArray): List<PassNoteDto> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dekCopy) = synchronized(dekLock) {
                val nextGen = unlockGeneration.incrementAndGet()
                AesGcmCipher.wipe(activeDek)
                val stored = dekBytes.copyOf()
                activeDek = stored
                nextGen to stored.copyOf()
            }
            try {
                val entities = vaultDao.getActiveEntries()
                val urisByEntryId = uriDao.getAllUris().groupBy { it.entryId }
                val decrypted = entities.map { entity ->
                    val noteUris = urisByEntryId[entity.id]
                        .orEmpty()
                        .mapNotNull { row ->
                            runCatching { VaultCryptoMapper.decryptUriValue(row, dekCopy) }.getOrNull()
                        }
                        .distinct()
                    VaultCryptoMapper.toDto(entity, dekCopy).copy(uris = noteUris)
                }
                val loadedTotps = loadImportedTotpsLocked(dekCopy)
                val loadedPasskeys = loadPasskeysLocked(dekCopy)
                if (isSameUnlockGeneration(gen)) {
                    _notes.value = decrypted
                    _importedTotps.value = loadedTotps
                    _passkeys.value = loadedPasskeys
                }
                decrypted
            } finally {
                AesGcmCipher.wipe(dekCopy)
            }
        }
    }

    suspend fun lockAndWipeMemory() = mutex.withLock {
        lockAndWipeMemorySync()
    }

    /**
     * 非挂起同步清零内存态密钥与明文列表（供 ViewModel.onCleared 等不可挂起生命周期使用）
     */
    fun lockAndWipeMemorySync() {
        synchronized(dekLock) {
            unlockGeneration.incrementAndGet()
            val dek = activeDek
            activeDek = null
            AesGcmCipher.wipe(dek)
        }
        _notes.value = emptyList()
        _importedTotps.value = emptyList()
        _passkeys.value = emptyList()
    }

    /**
     * 当外部透明认证 Activity 写入自动填充/Passkey 记录后，仅在主库已解锁时刷新内存全量列表
     */
    suspend fun refreshAllFromDiskIfUnlocked() = mutex.withLock {
        val (gen, dekCopy) = snapshotDekLocked() ?: return@withLock
        withContext(Dispatchers.IO) {
            try {
                val entities = vaultDao.getActiveEntries()
                val urisByEntryId = uriDao.getAllUris().groupBy { it.entryId }
                val decryptedNotes = entities.mapNotNull { entity ->
                    runCatching {
                        val noteUris = urisByEntryId[entity.id]
                            .orEmpty()
                            .mapNotNull { row ->
                                runCatching { VaultCryptoMapper.decryptUriValue(row, dekCopy) }.getOrNull()
                            }
                            .distinct()
                        VaultCryptoMapper.toDto(entity, dekCopy).copy(uris = noteUris)
                    }.getOrNull()
                }
                val loadedTotps = loadImportedTotpsLocked(dekCopy)
                val loadedPasskeys = loadPasskeysLocked(dekCopy)
                if (isSameUnlockGeneration(gen)) {
                    _notes.value = decryptedNotes
                    _importedTotps.value = loadedTotps
                    _passkeys.value = loadedPasskeys
                }
            } finally {
                AesGcmCipher.wipe(dekCopy)
            }
        }
    }

    suspend fun upsertNote(note: PassNoteDto, consumePoolTotpId: Long? = null) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
            val now = System.currentTimeMillis()
            val catName = note.category.ifBlank { "未分类" }
            val existingCat = vaultDao.getAllCategories().find { it.name == catName }
            val catColor = note.color ?: existingCat?.colorHex ?: VibrantColors.PALETTE[0]
            val cleanUris = note.uris
                .mapNotNull { UriNormalizer.normalizeAnyUri(it)?.first }
                .distinct()
            val parsedTotp = note.totpUri?.takeIf { it.isNotBlank() }?.let { raw ->
                OtpAuthParser.parseOtpAuthUri(raw)
            }
            var hotpSyncFp: String? = null
            var hotpSyncCounter = 0L
            val cleanTotpUri = parsedTotp?.let { cfg ->
                if (cfg.isHotp) {
                    val fp = TotpExchangeService.secretFingerprint(cfg)
                    val maxExisting = findMaxHotpCounterLocked(fp)
                    val effectiveCounter = maxOf(cfg.counter, maxExisting)
                    hotpSyncFp = fp
                    hotpSyncCounter = effectiveCounter
                    OtpAuthParser.toCanonicalUri(cfg.copy(counter = effectiveCounter))
                } else {
                    OtpAuthParser.toCanonicalUri(cfg)
                }
            }
            val normalizedNote = note.copy(
                category = catName,
                color = catColor,
                updatedAt = now,
                uris = cleanUris,
                totpUri = cleanTotpUri
            )

            val siblingHotpNoteUpdates = mutableListOf<Pair<Long, String>>()
            val siblingHotpPoolUpdates = mutableListOf<Pair<Long, String>>()
            val fpToSync = hotpSyncFp
            if (fpToSync != null) {
                for (other in _notes.value) {
                    if (other.id == normalizedNote.id) continue
                    val otherCfg = other.totpUri?.let { OtpAuthParser.parseOtpAuthUri(it) } ?: continue
                    if (otherCfg.isHotp &&
                        TotpExchangeService.secretFingerprint(otherCfg) == fpToSync &&
                        otherCfg.counter < hotpSyncCounter
                    ) {
                        siblingHotpNoteUpdates.add(
                            other.id to OtpAuthParser.toCanonicalUri(otherCfg.copy(counter = hotpSyncCounter))
                        )
                    }
                }
                for (pooled in _importedTotps.value) {
                    if (pooled.config.isHotp &&
                        TotpExchangeService.secretFingerprint(pooled.config) == fpToSync &&
                        pooled.config.counter < hotpSyncCounter
                    ) {
                        siblingHotpPoolUpdates.add(
                            pooled.id to OtpAuthParser.toCanonicalUri(pooled.config.copy(counter = hotpSyncCounter))
                        )
                    }
                }
            }

            runInTransaction {
                vaultDao.saveCategoriesAndEntries(
                    categories = listOf(CategoryEntity(name = catName, colorHex = catColor, updatedAt = now)),
                    entries = listOf(VaultCryptoMapper.toEntity(normalizedNote, dek, now))
                )
                syncUrisForNote(normalizedNote, dek, now)
                for ((otherId, updatedUri) in siblingHotpNoteUpdates) {
                    vaultDao.updateTotpForEntry(otherId, VaultCryptoMapper.encryptField(dek, updatedUri), now)
                }
                val dao = importedTotpDao
                if (dao != null) {
                    for ((poolId, updatedUri) in siblingHotpPoolUpdates) {
                        dao.updateTotpUriById(poolId, VaultCryptoMapper.encryptField(dek, updatedUri))
                    }
                }
            }

            if (isSameUnlockGeneration(gen)) {
                val siblingNoteMap = siblingHotpNoteUpdates.toMap()
                val updated = _notes.value.map { existing ->
                    val syncedUri = siblingNoteMap[existing.id]
                    if (syncedUri != null) existing.copy(totpUri = syncedUri, updatedAt = now) else existing
                }.toMutableList()
                val idx = updated.indexOfFirst { it.id == normalizedNote.id }
                if (idx >= 0) updated[idx] = normalizedNote else updated.add(normalizedNote)
                _notes.value = updated
                if (siblingHotpPoolUpdates.isNotEmpty()) {
                    _importedTotps.value = loadImportedTotpsLocked(dek)
                }
            }
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    /**
     * 递增同指纹 HOTP 计数器并在单事务内同步写回所有关联账号与暂存池，防止多账号计数漂移
     */
    suspend fun incrementHotpCounter(fingerprint: String): Long? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
            val matchedNotes = _notes.value.mapNotNull { note ->
                val uri = note.totpUri?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val cfg = OtpAuthParser.parseOtpAuthUri(uri) ?: return@mapNotNull null
                if (cfg.isHotp && TotpExchangeService.secretFingerprint(cfg) == fingerprint) {
                    note.id to cfg
                } else null
            }
            val matchedPool = _importedTotps.value.filter {
                it.config.isHotp && TotpExchangeService.secretFingerprint(it.config) == fingerprint
            }
            if (matchedNotes.isEmpty() && matchedPool.isEmpty()) {
                return@withContext null
            }

            val maxCounter = maxOf(
                matchedNotes.maxOfOrNull { it.second.counter } ?: 0L,
                matchedPool.maxOfOrNull { it.config.counter } ?: 0L
            )
            val nextCounter = if (maxCounter < Long.MAX_VALUE) maxCounter + 1L else maxCounter
            val now = System.currentTimeMillis()
            val noteUpdates = matchedNotes.associate { (id, cfg) ->
                id to OtpAuthParser.toCanonicalUri(cfg.copy(counter = nextCounter))
            }
            val poolUpdates = matchedPool.associate { pooled ->
                pooled.id to OtpAuthParser.toCanonicalUri(pooled.config.copy(counter = nextCounter))
            }
            val dao = importedTotpDao

            runInTransaction {
                for ((id, newUri) in noteUpdates) {
                    vaultDao.updateTotpForEntry(id, VaultCryptoMapper.encryptField(dek, newUri), now)
                }
                if (dao != null) {
                    for ((poolId, newUri) in poolUpdates) {
                        dao.updateTotpUriById(poolId, VaultCryptoMapper.encryptField(dek, newUri))
                    }
                }
            }

            if (isSameUnlockGeneration(gen)) {
                if (noteUpdates.isNotEmpty()) {
                    _notes.value = _notes.value.map { note ->
                        val newUri = noteUpdates[note.id]
                        if (newUri != null) note.copy(totpUri = newUri, updatedAt = now) else note
                    }
                }
                if (poolUpdates.isNotEmpty()) {
                    _importedTotps.value = loadImportedTotpsLocked(dek)
                }
            }
            nextCounter
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    private fun findMaxHotpCounterLocked(fingerprint: String): Long {
        var maxCounter = 0L
        for (note in _notes.value) {
            val cfg = note.totpUri?.let { OtpAuthParser.parseOtpAuthUri(it) } ?: continue
            if (cfg.isHotp && TotpExchangeService.secretFingerprint(cfg) == fingerprint) {
                if (cfg.counter > maxCounter) maxCounter = cfg.counter
            }
        }
        for (pooled in _importedTotps.value) {
            if (pooled.config.isHotp && TotpExchangeService.secretFingerprint(pooled.config) == fingerprint) {
                if (pooled.config.counter > maxCounter) maxCounter = pooled.config.counter
            }
        }
        return maxCounter
    }

    suspend fun importTotpsToPool(configs: List<TotpConfig>): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
            val dao = importedTotpDao ?: return@withContext 0
            if (configs.isEmpty()) return@withContext 0

            val existingKeys = HashSet<String>()
            val existingHotpMax = HashMap<String, Long>()
            for (note in _notes.value) {
                val uri = note.totpUri ?: continue
                OtpAuthParser.parseOtpAuthUri(uri)?.let { cfg ->
                    val fp = TotpExchangeService.secretFingerprint(cfg)
                    existingKeys.add(fp)
                    if (cfg.isHotp) {
                        existingHotpMax[fp] = maxOf(existingHotpMax[fp] ?: 0L, cfg.counter)
                    }
                }
            }
            for (pooled in _importedTotps.value) {
                val fp = TotpExchangeService.secretFingerprint(pooled.config)
                existingKeys.add(fp)
                if (pooled.config.isHotp) {
                    existingHotpMax[fp] = maxOf(existingHotpMax[fp] ?: 0L, pooled.config.counter)
                }
            }

            val now = System.currentTimeMillis()
            val toInsert = mutableListOf<com.jc.laclave.data.db.entities.ImportedTotpEntity>()
            val hotpAdvances = HashMap<String, Long>()
            for (cfg in configs) {
                val key = TotpExchangeService.secretFingerprint(cfg)
                if (existingKeys.add(key)) {
                    val canonical = OtpAuthParser.toCanonicalUri(cfg)
                    toInsert.add(VaultCryptoMapper.toImportedTotpEntity(canonical, dek, now))
                    if (cfg.isHotp) {
                        existingHotpMax[key] = cfg.counter
                    }
                } else if (cfg.isHotp) {
                    val prev = existingHotpMax[key] ?: 0L
                    if (cfg.counter > prev) {
                        existingHotpMax[key] = cfg.counter
                        hotpAdvances[key] = cfg.counter
                    }
                }
            }

            val advanceNoteUpdates = mutableListOf<Pair<Long, String>>()
            val advancePoolUpdates = mutableListOf<Pair<Long, String>>()
            if (hotpAdvances.isNotEmpty()) {
                for (note in _notes.value) {
                    val cfg = note.totpUri?.let { OtpAuthParser.parseOtpAuthUri(it) } ?: continue
                    if (!cfg.isHotp) continue
                    val target = hotpAdvances[TotpExchangeService.secretFingerprint(cfg)] ?: continue
                    if (cfg.counter < target) {
                        advanceNoteUpdates.add(note.id to OtpAuthParser.toCanonicalUri(cfg.copy(counter = target)))
                    }
                }
                for (pooled in _importedTotps.value) {
                    if (!pooled.config.isHotp) continue
                    val target = hotpAdvances[TotpExchangeService.secretFingerprint(pooled.config)] ?: continue
                    if (pooled.config.counter < target) {
                        advancePoolUpdates.add(pooled.id to OtpAuthParser.toCanonicalUri(pooled.config.copy(counter = target)))
                    }
                }
            }

            if (toInsert.isNotEmpty() || advanceNoteUpdates.isNotEmpty() || advancePoolUpdates.isNotEmpty()) {
                runInTransaction {
                    if (toInsert.isNotEmpty()) dao.insertAll(toInsert)
                    for ((id, newUri) in advanceNoteUpdates) {
                        vaultDao.updateTotpForEntry(id, VaultCryptoMapper.encryptField(dek, newUri), now)
                    }
                    for ((poolId, newUri) in advancePoolUpdates) {
                        dao.updateTotpUriById(poolId, VaultCryptoMapper.encryptField(dek, newUri))
                    }
                }
                if (isSameUnlockGeneration(gen)) {
                    if (advanceNoteUpdates.isNotEmpty()) {
                        val map = advanceNoteUpdates.toMap()
                        _notes.value = _notes.value.map { note ->
                            val u = map[note.id]
                            if (u != null) note.copy(totpUri = u, updatedAt = now) else note
                        }
                    }
                    _importedTotps.value = loadImportedTotpsLocked(dek)
                }
            }
            toInsert.size
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    private suspend fun loadImportedTotpsLocked(dekBytes: ByteArray): List<ImportedTotpDto> {
        val dao = importedTotpDao ?: return emptyList()
        return dao.getAll().mapNotNull { VaultCryptoMapper.toImportedTotpDto(it, dekBytes) }
    }

    private suspend fun loadPasskeysLocked(dekBytes: ByteArray): List<PasskeyCredentialDto> {
        val dao = passkeyDao ?: return emptyList()
        return dao.getAll().mapNotNull { VaultCryptoMapper.toPasskeyDto(it, dekBytes) }
    }

    /**
     * 瞬态提取全量 Passkey（含加密导出专用 PKCS#8 私钥 Base64），绝不驻留内存 UI 状态
     */
    @OptIn(ExperimentalEncodingApi::class)
    suspend fun exportPasskeyBackupItems(): List<PasskeyBackupItemDto> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (_, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                val dao = passkeyDao ?: return@withContext emptyList()
                val entities = dao.getAll()
                val items = ArrayList<PasskeyBackupItemDto>(entities.size)
                for (entity in entities) {
                    val dto = VaultCryptoMapper.toPasskeyDto(entity, dek) ?: continue
                    val pkcs8Bytes = runCatching {
                        VaultCryptoMapper.decryptPasskeyPrivateKeyPkcs8(entity, dek)
                    }.getOrNull() ?: continue
                    val pkcs8Base64 = try {
                        if (pkcs8Bytes.size > PasskeyCryptoEngine.MAX_PKCS8_BYTES) continue
                        if (!PasskeyCryptoEngine.validatePkcs8PrivateKey(pkcs8Bytes, dto.algorithm)) continue
                        Base64.encode(pkcs8Bytes)
                    } finally {
                        AesGcmCipher.wipe(pkcs8Bytes)
                    }
                    items.add(
                        PasskeyBackupItemDto(
                            credentialId = dto.credentialId,
                            entryId = dto.entryId,
                            rpId = dto.rpId,
                            rpName = dto.rpName,
                            userHandle = dto.userHandle,
                            userName = dto.userName,
                            userDisplayName = dto.userDisplayName,
                            privateKeyPkcs8 = pkcs8Base64,
                            origin = dto.origin,
                            algorithm = dto.algorithm,
                            signCount = dto.signCount,
                            createdAt = dto.createdAt,
                            lastUsedAt = dto.lastUsedAt
                        )
                    )
                }
                items
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    private fun preparePasskeyEntitiesLocked(
        records: List<PasskeyImportRecord>,
        validNoteIds: Set<Long>,
        existingById: Map<String, PasskeyCredentialDto>,
        dek: ByteArray,
        now: Long
    ): Pair<List<PasskeyCredentialEntity>, Int> {
        val entitiesById = LinkedHashMap<String, PasskeyCredentialEntity>(records.size)
        val mergedMetaById = HashMap<String, PasskeyCredentialDto>(existingById)
        val newlyAddedIds = HashSet<String>()
        for (record in records) {
            val credIdBytes = runCatching { WebAuthnCodec.decodeBase64Flexible(record.credentialId) }.getOrNull()
                ?: continue
            if (credIdBytes.size !in 1..PasskeyCryptoEngine.MAX_CREDENTIAL_ID_BYTES) continue
            val normalizedCredId = WebAuthnCodec.encodeBase64UrlNoPad(credIdBytes)

            val normalizedRpId = PasskeyCryptoEngine.normalizeRpId(record.rpId)
            if (!PasskeyOriginVerifier.isValidRpIdSyntax(normalizedRpId)) continue

            val userHandleBytes = runCatching { WebAuthnCodec.decodeBase64Flexible(record.userHandle) }.getOrNull()
                ?: continue
            if (userHandleBytes.size !in 1..PasskeyCryptoEngine.MAX_USER_HANDLE_BYTES) continue
            val normalizedUserHandle = WebAuthnCodec.encodeBase64UrlNoPad(userHandleBytes)

            val pkcs8Bytes = runCatching {
                WebAuthnCodec.decodeBase64Flexible(record.privateKeyPkcs8Base64)
            }.getOrNull() ?: continue
            try {
                if (pkcs8Bytes.size > PasskeyCryptoEngine.MAX_PKCS8_BYTES) continue
                val effectiveAlg = if (record.algorithm == 0) {
                    PasskeyCryptoEngine.detectAlgorithmFromPkcs8(pkcs8Bytes) ?: continue
                } else {
                    if (!PasskeyCryptoEngine.validatePkcs8PrivateKey(pkcs8Bytes, record.algorithm)) continue
                    record.algorithm
                }
                val existing = mergedMetaById[normalizedCredId]
                val candidateEntryId = existing?.entryId?.takeIf { it in validNoteIds }
                    ?: record.entryId?.takeIf { it in validNoteIds }
                val mergedOrigin = (existing?.origin?.takeIf { it.isNotBlank() }
                    ?: record.origin?.trim()?.takeIf { it.isNotEmpty() })
                    ?.take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
                val mergedSignCount = maxOf(existing?.signCount ?: 0L, record.signCount.coerceAtLeast(0L))
                val mergedLastUsedAt = maxOf(existing?.lastUsedAt ?: 0L, record.lastUsedAt.coerceAtLeast(0L))
                val effectiveCreatedAt = when {
                    existing != null && existing.createdAt > 0L -> existing.createdAt
                    record.createdAt > 0L -> record.createdAt
                    else -> now
                }
                val resolvedRpName = record.rpName.ifBlank { existing?.rpName ?: normalizedRpId }
                    .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
                val resolvedUserName = record.userName.ifBlank { existing?.userName.orEmpty() }
                    .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
                val resolvedUserDisplayName = record.userDisplayName.ifBlank {
                    existing?.userDisplayName ?: resolvedUserName
                }.take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
                entitiesById[normalizedCredId] = VaultCryptoMapper.toPasskeyEntity(
                    credentialIdBase64Url = normalizedCredId,
                    entryId = candidateEntryId,
                    rpId = normalizedRpId,
                    rpName = resolvedRpName,
                    userHandleBase64Url = normalizedUserHandle,
                    userName = resolvedUserName,
                    userDisplayName = resolvedUserDisplayName,
                    privateKeyPkcs8 = pkcs8Bytes,
                    origin = mergedOrigin,
                    dekBytes = dek,
                    algorithm = effectiveAlg,
                    signCount = mergedSignCount,
                    createdAt = effectiveCreatedAt,
                    lastUsedAt = mergedLastUsedAt
                )
                mergedMetaById[normalizedCredId] = PasskeyCredentialDto(
                    credentialId = normalizedCredId,
                    entryId = candidateEntryId,
                    rpId = normalizedRpId,
                    rpName = resolvedRpName,
                    userHandle = normalizedUserHandle,
                    userName = resolvedUserName,
                    userDisplayName = resolvedUserDisplayName,
                    origin = mergedOrigin,
                    algorithm = effectiveAlg,
                    signCount = mergedSignCount,
                    createdAt = effectiveCreatedAt,
                    lastUsedAt = mergedLastUsedAt
                )
                if (normalizedCredId !in existingById) {
                    newlyAddedIds.add(normalizedCredId)
                }
            } finally {
                AesGcmCipher.wipe(pkcs8Bytes)
            }
        }
        return entitiesById.values.toList() to newlyAddedIds.size
    }

    /**
     * 透明认证 Activity 专用原子创建落盘（受 VaultRepository.mutex 与 SQLite 事务保护）：
     * - 校验目标关联 entryId 仍存活，失效自动降级为独立保存避免外键异常
     * - 同 (rpIdHash, userHandle) 旧凭证在同一事务内覆盖删除并返回被删 ID 列表
     */
    suspend fun saveCreatedPasskeyAtomically(
        dekBytes: ByteArray,
        entity: PasskeyCredentialEntity,
        rpIdHash: String,
        userHandleBase64Url: String
    ): List<String> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dao = checkNotNull(passkeyDao) { "Passkey DAO 不可用" }
            val replacedIds = mutableListOf<String>()
            runInTransaction {
                val safeEntryId = entity.entryId?.takeIf { targetId ->
                    vaultDao.getActiveEntries().any { it.id == targetId }
                }
                val existingForRp = dao.findByRpIdHash(rpIdHash)
                for (old in existingForRp) {
                    val oldDto = VaultCryptoMapper.toPasskeyDto(old, dekBytes)
                    if (oldDto != null && oldDto.userHandle == userHandleBase64Url && old.credentialId != entity.credentialId) {
                        dao.deleteByCredentialId(old.credentialId)
                        replacedIds.add(old.credentialId)
                    }
                }
                dao.upsertCredential(
                    if (safeEntryId == entity.entryId) entity else entity.copy(entryId = safeEntryId)
                )
            }
            val snap = snapshotDekLocked()
            if (snap != null) {
                val (gen, currentDek) = snap
                try {
                    val reloaded = loadPasskeysLocked(currentDek)
                    if (isSameUnlockGeneration(gen)) {
                        _passkeys.value = reloaded
                    }
                } finally {
                    AesGcmCipher.wipe(currentDek)
                }
            }
            replacedIds
        }
    }

    /**
     * 透明认证 Activity 专用签名使用记录更新（受 VaultRepository.mutex 串行保护，防止与备份合并竞态回滚）
     */
    suspend fun recordPasskeyUsageAtomically(
        credentialId: String,
        signCount: Long,
        lastUsedAt: Long,
        originEnc: String? = null
    ) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dao = passkeyDao ?: return@withContext
            runInTransaction {
                dao.updateUsage(
                    credentialId = credentialId,
                    signCount = signCount,
                    lastUsedAt = lastUsedAt
                )
                if (originEnc != null) {
                    dao.updateOrigin(credentialId = credentialId, originEnc = originEnc)
                }
            }
            val snap = snapshotDekLocked()
            if (snap != null) {
                val (gen, currentDek) = snap
                try {
                    val reloaded = loadPasskeysLocked(currentDek)
                    if (isSameUnlockGeneration(gen)) {
                        _passkeys.value = reloaded
                    }
                } finally {
                    AesGcmCipher.wipe(currentDek)
                }
            }
        }
    }

    /**
     * 开放式 Passkey 单事务幂等入库（统一服务于加密备份恢复与第三方密码本 Passkey 导入）：
     * - 校验合法 PKCS#8（ES256 / Ed25519 / RS256）私钥，按本机 DEK 重算 rpIdHash 并校验外键 entryId 有效性
     * - 同 credentialId 冲突时合并最大 signCount/lastUsedAt，保留非空本地 entryId 与 origin，finally 擦除私钥字节
     */
    suspend fun importPasskeys(records: List<PasskeyImportRecord>): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                val dao = passkeyDao ?: return@withContext 0
                if (records.isEmpty()) return@withContext 0

                val validNoteIds = _notes.value.map { it.id }.toHashSet()
                val existingById = loadPasskeysLocked(dek).associateBy { it.credentialId }
                val (entities, importedCount) = preparePasskeyEntitiesLocked(
                    records = records,
                    validNoteIds = validNoteIds,
                    existingById = existingById,
                    dek = dek,
                    now = System.currentTimeMillis()
                )

                if (entities.isNotEmpty()) {
                    runInTransaction {
                        dao.upsertAll(entities)
                    }
                    val reloaded = loadPasskeysLocked(dek)
                    if (isSameUnlockGeneration(gen)) {
                        _passkeys.value = reloaded
                    }
                }
                importedCount
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    /**
     * 第三方密码本单事务原子合并入库：在同一次 SQLite 事务内写入账密、自动填充索引与 Passkey，杜绝锁屏半写入撕裂
     */
    suspend fun importThirdPartyVaultAtomically(
        importedNotes: List<PassNoteDto>,
        passkeyRecords: List<PasskeyImportRecord>
    ): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                val now = System.currentTimeMillis()
                val hasNotes = importedNotes.isNotEmpty()
                val mergedNotes = if (hasNotes) mergeNotesPreservingUris(_notes.value, importedNotes) else _notes.value
                val categories = if (hasNotes) VaultCryptoMapper.extractCategories(mergedNotes, now) else emptyList()
                val noteEntities = if (hasNotes) mergedNotes.map { VaultCryptoMapper.toEntity(it, dek, now) } else emptyList()

                val pkDao = passkeyDao
                val (pkEntities, newlyImportedPasskeyCount) = if (pkDao != null && passkeyRecords.isNotEmpty()) {
                    val validNoteIds = mergedNotes.map { it.id }.toHashSet()
                    val existingById = loadPasskeysLocked(dek).associateBy { it.credentialId }
                    preparePasskeyEntitiesLocked(
                        records = passkeyRecords,
                        validNoteIds = validNoteIds,
                        existingById = existingById,
                        dek = dek,
                        now = now
                    )
                } else {
                    emptyList<PasskeyCredentialEntity>() to 0
                }

                if (hasNotes || pkEntities.isNotEmpty()) {
                    runInTransaction {
                        if (hasNotes) {
                            vaultDao.saveCategoriesAndEntries(categories, noteEntities)
                            for (note in mergedNotes) {
                                syncUrisForNote(note, dek, now)
                            }
                        }
                        if (pkDao != null && pkEntities.isNotEmpty()) {
                            pkDao.upsertAll(pkEntities)
                        }
                    }
                    val reloadedPasskeys = if (pkDao != null && pkEntities.isNotEmpty()) {
                        loadPasskeysLocked(dek)
                    } else null
                    if (isSameUnlockGeneration(gen)) {
                        if (hasNotes) _notes.value = mergedNotes
                        if (reloadedPasskeys != null) _passkeys.value = reloadedPasskeys
                    }
                }
                newlyImportedPasskeyCount
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    suspend fun deletePasskey(credentialId: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                val dao = passkeyDao ?: return@withContext false
                if (_passkeys.value.none { it.credentialId == credentialId }) return@withContext false
                dao.deleteByCredentialId(credentialId)
                if (isSameUnlockGeneration(gen)) {
                    _passkeys.value = _passkeys.value.filterNot { it.credentialId == credentialId }
                }
                true
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    /**
     * 清空全部已保存通行密钥（仅移除 passkey_credentials 表，所有关联账号密码条目完整保留）
     */
    suspend fun clearAllPasskeys(): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                val dao = passkeyDao ?: return@withContext 0
                val count = _passkeys.value.size
                if (count == 0) return@withContext 0
                runInTransaction {
                    dao.deleteAll()
                }
                if (isSameUnlockGeneration(gen)) {
                    _passkeys.value = emptyList()
                }
                count
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    suspend fun updatePasskeyBinding(credentialId: String, entryId: Long?): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                val dao = passkeyDao ?: return@withContext false
                if (entryId != null && _notes.value.none { it.id == entryId }) return@withContext false
                val target = _passkeys.value.firstOrNull { it.credentialId == credentialId } ?: return@withContext false
                if (target.entryId == entryId) return@withContext false
                dao.updateEntryBinding(credentialId, entryId)
                if (isSameUnlockGeneration(gen)) {
                    _passkeys.value = _passkeys.value.map { pk ->
                        if (pk.credentialId == credentialId) pk.copy(entryId = entryId) else pk
                    }
                }
                true
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    /**
     * 按密码学指纹删除已绑定条目 TOTP 与导入暂存池记录（仅解除 TOTP 绑定，绝不删除账号密码本身）
     */
    suspend fun deleteTotpByFingerprint(fingerprint: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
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

                if (isSameUnlockGeneration(gen)) {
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
                }
                true
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    /**
     * 清空全部已绑定及暂存池 TOTP（仅清空 TOTP 字段与导入表，账号密码条目完整保留）
     */
    suspend fun clearAllTotps(): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                val totalCount = TotpExchangeService.buildUnifiedTotpEntries(_notes.value, _importedTotps.value).size
                if (totalCount == 0) return@withContext 0

                val now = System.currentTimeMillis()
                val dao = importedTotpDao
                runInTransaction {
                    vaultDao.clearAllActiveTotps(now)
                    dao?.deleteAll()
                }
                if (isSameUnlockGeneration(gen)) {
                    _notes.value = _notes.value.map { note ->
                        if (!note.totpUri.isNullOrBlank()) note.copy(totpUri = null, updatedAt = now) else note
                    }
                    _importedTotps.value = emptyList()
                }
                totalCount
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    suspend fun deleteNote(id: Long) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                vaultDao.deleteEntryById(id)
                vaultDao.pruneEmptyCategories()
                if (isSameUnlockGeneration(gen)) {
                    _notes.value = _notes.value.filterNot { it.id == id }
                    // 对齐 SQLite ON DELETE SET NULL：账号删除后保留关联通行密钥并解绑 entryId
                    if (_passkeys.value.any { it.entryId == id }) {
                        _passkeys.value = _passkeys.value.map { pk ->
                            if (pk.entryId == id) pk.copy(entryId = null) else pk
                        }
                    }
                }
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    suspend fun mergeImportedNotes(imported: List<PassNoteDto>) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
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
                if (isSameUnlockGeneration(gen)) {
                    _notes.value = merged
                }
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    /**
     * 备份恢复原子事务提交：单次 SQLite 事务按外键依赖序写入分类、账号、自动填充索引、TOTP 暂存池与 Passkey
     */
    suspend fun restoreBackupAtomically(
        importedNotes: List<PassNoteDto>,
        poolTotpConfigs: List<TotpConfig>,
        passkeyRecords: List<PasskeyImportRecord> = emptyList()
    ): Int = restoreBackupAtomicallyDetailed(importedNotes, poolTotpConfigs, passkeyRecords).first

    suspend fun restoreBackupAtomicallyDetailed(
        importedNotes: List<PassNoteDto>,
        poolTotpConfigs: List<TotpConfig>,
        passkeyRecords: List<PasskeyImportRecord> = emptyList()
    ): Pair<Int, Int> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
            val rawMergedNotes = mergeNotesPreservingUris(_notes.value, importedNotes)
            val now = System.currentTimeMillis()

            // 按密码学指纹单调收敛所有 HOTP 计数器，避免旧备份或不同源导致计数回退
            val hotpMaxByFp = HashMap<String, Long>()
            for (note in rawMergedNotes) {
                val cfg = note.totpUri?.let { OtpAuthParser.parseOtpAuthUri(it) } ?: continue
                if (cfg.isHotp) {
                    val fp = TotpExchangeService.secretFingerprint(cfg)
                    hotpMaxByFp[fp] = maxOf(hotpMaxByFp[fp] ?: 0L, cfg.counter)
                }
            }
            for (pooled in _importedTotps.value) {
                if (pooled.config.isHotp) {
                    val fp = TotpExchangeService.secretFingerprint(pooled.config)
                    hotpMaxByFp[fp] = maxOf(hotpMaxByFp[fp] ?: 0L, pooled.config.counter)
                }
            }
            for (cfg in poolTotpConfigs) {
                if (cfg.isHotp) {
                    val fp = TotpExchangeService.secretFingerprint(cfg)
                    hotpMaxByFp[fp] = maxOf(hotpMaxByFp[fp] ?: 0L, cfg.counter)
                }
            }

            val mergedNotes = if (hotpMaxByFp.isEmpty()) {
                rawMergedNotes
            } else {
                rawMergedNotes.map { note ->
                    val cfg = note.totpUri?.let { OtpAuthParser.parseOtpAuthUri(it) } ?: return@map note
                    if (!cfg.isHotp) return@map note
                    val maxC = hotpMaxByFp[TotpExchangeService.secretFingerprint(cfg)] ?: cfg.counter
                    if (cfg.counter < maxC) {
                        note.copy(totpUri = OtpAuthParser.toCanonicalUri(cfg.copy(counter = maxC)))
                    } else note
                }
            }

            val categories = VaultCryptoMapper.extractCategories(mergedNotes, now)
            val entities = mergedNotes.map { VaultCryptoMapper.toEntity(it, dek, now) }

            val dao = importedTotpDao
            val toInsertPool = mutableListOf<com.jc.laclave.data.db.entities.ImportedTotpEntity>()
            val existingPoolAdvances = mutableListOf<Pair<Long, String>>()
            if (dao != null) {
                for (pooled in _importedTotps.value) {
                    if (!pooled.config.isHotp) continue
                    val maxC = hotpMaxByFp[TotpExchangeService.secretFingerprint(pooled.config)] ?: continue
                    if (pooled.config.counter < maxC) {
                        existingPoolAdvances.add(
                            pooled.id to OtpAuthParser.toCanonicalUri(pooled.config.copy(counter = maxC))
                        )
                    }
                }
            }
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
                        val effectiveCfg = if (cfg.isHotp) {
                            cfg.copy(counter = hotpMaxByFp[key] ?: cfg.counter)
                        } else cfg
                        val canonical = OtpAuthParser.toCanonicalUri(effectiveCfg)
                        toInsertPool.add(VaultCryptoMapper.toImportedTotpEntity(canonical, dek, now))
                    }
                }
            }

            val pkDao = passkeyDao
            val passkeyEntities = if (pkDao != null && passkeyRecords.isNotEmpty()) {
                val validMergedNoteIds = mergedNotes.map { it.id }.toHashSet()
                val existingPasskeysById = loadPasskeysLocked(dek).associateBy { it.credentialId }
                preparePasskeyEntitiesLocked(
                    records = passkeyRecords,
                    validNoteIds = validMergedNoteIds,
                    existingById = existingPasskeysById,
                    dek = dek,
                    now = now
                ).first
            } else {
                emptyList()
            }

            runInTransaction {
                vaultDao.saveCategoriesAndEntries(categories, entities)
                for (note in mergedNotes) {
                    syncUrisForNote(note, dek, now)
                }
                if (dao != null) {
                    for ((poolId, updatedUri) in existingPoolAdvances) {
                        dao.updateTotpUriById(poolId, VaultCryptoMapper.encryptField(dek, updatedUri))
                    }
                    if (toInsertPool.isNotEmpty()) {
                        dao.insertAll(toInsertPool)
                    }
                }
                if (pkDao != null && passkeyEntities.isNotEmpty()) {
                    pkDao.upsertAll(passkeyEntities)
                }
            }

            val reloadedTotps = if (dao != null && (toInsertPool.isNotEmpty() || existingPoolAdvances.isNotEmpty())) {
                loadImportedTotpsLocked(dek)
            } else null
            val reloadedPasskeys = if (pkDao != null && passkeyEntities.isNotEmpty()) {
                loadPasskeysLocked(dek)
            } else null
            if (isSameUnlockGeneration(gen)) {
                _notes.value = mergedNotes
                if (reloadedTotps != null) _importedTotps.value = reloadedTotps
                if (reloadedPasskeys != null) _passkeys.value = reloadedPasskeys
            }
            toInsertPool.size to passkeyEntities.size
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    suspend fun renameCategory(oldName: String, newName: String, newColorHex: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
                val cleanNew = newName.trim()
                require(cleanNew.isNotEmpty()) { "分类名称不能为空" }
                vaultDao.renameCategoryAndEntries(oldName, cleanNew, newColorHex, System.currentTimeMillis())
                if (isSameUnlockGeneration(gen)) {
                    _notes.value = _notes.value.map { note ->
                        if (note.category == oldName) note.copy(category = cleanNew, color = newColorHex) else note
                    }
                }
            } finally {
                AesGcmCipher.wipe(dek)
            }
        }
    }

    suspend fun reassignCategoryColors() = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (gen, dek) = snapshotDekLocked() ?: throw IllegalStateException("密码库处于锁定状态")
            try {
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
                if (isSameUnlockGeneration(gen)) {
                    _notes.value = updatedNotes
                }
            } finally {
                AesGcmCipher.wipe(dek)
            }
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
                    val incomingTotp = item.totpUri?.takeIf { it.isNotBlank() }
                    val preservedTotp = resolveMergedTotpUri(existing.totpUri, incomingTotp)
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

        private fun resolveMergedTotpUri(existingUri: String?, incomingUri: String?): String? {
            if (incomingUri.isNullOrBlank()) return existingUri
            if (existingUri.isNullOrBlank()) return incomingUri
            val existingCfg = OtpAuthParser.parseOtpAuthUri(existingUri)
            val incomingCfg = OtpAuthParser.parseOtpAuthUri(incomingUri)
            if (existingCfg != null && incomingCfg != null &&
                existingCfg.isHotp && incomingCfg.isHotp &&
                TotpExchangeService.secretFingerprint(existingCfg) == TotpExchangeService.secretFingerprint(incomingCfg)
            ) {
                val maxCounter = maxOf(existingCfg.counter, incomingCfg.counter)
                return OtpAuthParser.toCanonicalUri(incomingCfg.copy(counter = maxCounter))
            }
            return incomingUri
        }
    }
}

