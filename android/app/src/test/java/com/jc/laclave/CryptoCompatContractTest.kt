package com.jc.laclave

import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.BackupExportOptions
import com.jc.laclave.core.crypto.BackupTotpExportScope
import com.jc.laclave.core.crypto.BackupV2PackageDto
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.PasskeyBackupItemDto
import com.jc.laclave.core.crypto.PinAuthEngine
import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.core.passkey.PasskeyImportRecord
import com.jc.laclave.core.passkey.WebAuthnCodec
import com.jc.laclave.data.backup.BackupCryptoService
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.db.dao.PasskeyCredentialDao
import com.jc.laclave.data.db.dao.VaultDao
import com.jc.laclave.data.db.dao.VaultEntryUriDao
import com.jc.laclave.data.db.entities.CategoryEntity
import com.jc.laclave.data.db.entities.PasskeyCredentialEntity
import com.jc.laclave.data.db.entities.VaultEntryEntity
import com.jc.laclave.data.db.entities.VaultEntryUriEntity
import com.jc.laclave.data.parser.SmartParagraphParser
import com.jc.laclave.data.vault.VaultRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import javax.crypto.AEADBadTagException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
class CryptoCompatContractTest {

    @Test
    fun pbkdf2_600k_matchesWebCryptoVector_andConstantTimeVerify() {
        val saltHex = "0102030405060708090a0b0c0d0e0f10"
        val expectedHash = "d94bd105dc7a4528949356de1eec1e8185e809cef3422b1d0fb24a4b21b57341"

        val record = PinAuthEngine.derivePinAuth(
            pin = "1234".toCharArray(),
            existingSaltHex = saltHex,
            iterations = 600_000
        )

        assertEquals(expectedHash, record.hash)
        assertTrue(PinAuthEngine.verifyPinAuth("1234".toCharArray(), record))
        assertFalse(PinAuthEngine.verifyPinAuth("1235".toCharArray(), record))
    }

    @Test
    fun backupV2_decryptsAuthenticWebCryptoPackage() {
        val v2Json = """
            {"format":"laclave_vault_backup","version":2,"createdAt":1733151720000,"kdf":{"algorithm":"PBKDF2","hash":"SHA-256","iterations":600000,"salt":"qrvM3e7/ABEiM0RVZneImQ=="},"crypto":{"algorithm":"AES-256-GCM","iv":"ESIzRFVmd4iZAKq7","tagLength":128},"ciphertext":"xJ2e9ESrAV0Cdv4CAxnwiLERIoP6+ZAXIyEVIjUIRvjSCTEvDySxsL2EVf3DO3VQtqzPiZmKZhQdSNgBMeTVpaExFDbcU39tKjyNVeWUb+YyR65mAzdkhIOJEM9LqSdfMxCUBy2yCombJJT79goPQISbQemBM8JqKzH9zL0rQMItLTmPNYJ+dywuwivprki7z2vUoQ8SrsInouNblf8oK1c=","checksum":"23f5a64ffbf3da8a4023216abb0920ec96fa29f94a03541f42ebcbb0e63ae471"}
        """.trimIndent()

        val result = BackupCryptoService.importBackupSmart(v2Json, "v2-backup-pwd".toCharArray())

        assertEquals(2, result.version)
        assertEquals(1, result.notes.size)
        val note = result.notes[0]
        assertEquals(1710000002L, note.id)
        assertEquals("招商银行", note.title)
        assertEquals("银行", note.category)
        assertEquals("#FF3B30", note.color)
        assertEquals("6225****8888", note.account)
        assertEquals("Bank!9988", note.password)
        assertEquals("主卡", note.extra)
    }

    @Test
    fun backupV1_decryptsAuthenticCryptoJsOpenSslVector() {
        val legacyV1Cipher =
            "U2FsdGVkX1/mCCQPKzbJ5ytTe+EXPLXATS9DU+z8KNzKGgxcW/Gfb8b9k+v6pSMx8mV/0La9kTn7hSVE+3Xm4+KkILoaafs5P72giItCwryaYITjQMTEZ/3ggWx2fU6IvY4MoJHrdLeY2EaB1g9vrcxW43Bal1gkt3A0w59V5bwehO0DpPtCZDUF4m3V3FzLKJ8D22wPZ59MrHdm/cwLExW3EOiLkig56ldBpNdcHGI="

        val result = BackupCryptoService.importBackupSmart(
            legacyV1Cipher,
            "my-legacy-pass-2026".toCharArray()
        )

        assertEquals(1, result.version)
        assertEquals(1, result.notes.size)
        val note = result.notes[0]
        assertEquals(1710000001L, note.id)
        assertEquals("GitHub", note.title)
        assertEquals("开发", note.category)
        assertEquals("#007AFF", note.color)
        assertEquals("dev@example.com", note.account)
        assertEquals("S3cr3t!Pass", note.password)
        assertEquals("2FA backup", note.extra)
    }

    @Test
    fun aesGcm_roundtripAndTamperRejection() {
        val dek = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val payload = AesGcmCipher.encrypt(dek, """[{"id":1,"title":"Test"}]""")

        assertEquals("""[{"id":1,"title":"Test"}]""", AesGcmCipher.decrypt(dek, payload.ciphertext, payload.iv))

        val rawCt = Base64.decode(payload.ciphertext)
        rawCt[0] = (rawCt[0].toInt() xor 0x01).toByte()
        val tamperedB64 = Base64.encode(rawCt)

        assertThrows(AEADBadTagException::class.java) {
            AesGcmCipher.decrypt(dek, tamperedB64, payload.iv)
        }
    }

    @Test
    fun backupV2_exportImportRoundtrip_tamperAndPlaintextRejected() {
        val sampleNotes = listOf(
            PassNoteDto(
                id = 9001L,
                title = "Proton",
                category = "邮箱",
                color = "#5856D6",
                account = "alice@pm.me",
                password = "Complex#Password9",
                extra = "Recovery code"
            )
        )

        val exportedJson = BackupCryptoService.exportModernBackup(sampleNotes, "export-secret-2026".toCharArray())
        val imported = BackupCryptoService.importBackupSmart(exportedJson, "export-secret-2026".toCharArray())

        assertEquals(2, imported.version)
        assertEquals(sampleNotes, imported.notes)

        // 篡改密文触发 checksum 不匹配拒绝
        val tamperedJson = exportedJson.replace("\"checksum\": \"", "\"checksum\": \"00")
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoService.importBackupSmart(tamperedJson, "export-secret-2026".toCharArray())
        }

        // 未加密明文 JSON 必须被拒绝
        val plaintextJson = CryptoJson.compact.encodeToString(sampleNotes)
        val ex = assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoService.importBackupSmart(plaintextJson, "any-pwd".toCharArray())
        }
        assertTrue(ex.message?.contains("UNENCRYPTED_BACKUP") == true)
    }

    @Test
    fun smartParagraphParser_handlesClipboardSeparators_andPreservesMultilineExtra() {
        val clipboardPayload = buildString {
            append("GitHub\r\n账号: dev@example.com\r\n密码: S3cr3t!1\r\n备用码 A\r\n备用码 B")
            append("\r\n\u3000\u200B\r\n")
            append("Gmail\u2028Account：alice@gmail.com\u2029Password：Pass#2026\u0085\u00A0\u2029\u2028")
            append("Proton\nme@pm.me\nPmPass!9")
        }

        val result = SmartParagraphParser.parse(
            rawText = clipboardPayload,
            existingUncategorizedColor = "#007AFF",
            baseTimestampMs = 1000L
        )
        val notes = result.notes

        assertEquals(0, result.mergedDuplicateCount)
        assertEquals(3, notes.size)
        assertEquals("GitHub", notes[0].title)
        assertEquals("dev@example.com", notes[0].account)
        assertEquals("S3cr3t!1", notes[0].password)
        assertEquals("备用码 A\n备用码 B", notes[0].extra)

        assertEquals("Gmail", notes[1].title)
        assertEquals("alice@gmail.com", notes[1].account)
        assertEquals("Pass#2026", notes[1].password)
        assertEquals("", notes[1].extra)

        assertEquals("Proton", notes[2].title)
        assertEquals("me@pm.me", notes[2].account)
        assertEquals("PmPass!9", notes[2].password)
    }

    @Test
    fun smartParagraphParser_deduplicatesIdenticalNotesOnly() {
        val input = """
            GitHub
            账号: dev@example.com
            密码: S3cr3t!1
            2FA

            GitHub
            dev@example.com
            S3cr3t!1
            2FA

            GitHub
            dev@example.com
            S3cr3t!1
            不同备注
        """.trimIndent()

        val result = SmartParagraphParser.parse(input, existingUncategorizedColor = "#007AFF", baseTimestampMs = 2000L)

        assertEquals(1, result.mergedDuplicateCount)
        assertEquals(2, result.notes.size)
        assertEquals("2FA", result.notes[0].extra)
        assertEquals("不同备注", result.notes[1].extra)
    }

    @Test
    fun passNoteDto_omitsEmptyUrisInJson_andPreservesUrisInV2Roundtrip() {
        val legacyLike = PassNoteDto(
            id = 7001L,
            title = "Bank",
            category = "银行",
            color = "#FF3B30",
            account = "user",
            password = "pwd",
            extra = "memo"
        )
        val jsonNoUri = CryptoJson.compact.encodeToString(legacyLike)
        assertFalse(jsonNoUri.contains("\"uris\""))
        assertFalse(jsonNoUri.contains("\"totpUri\""))

        val withUrisAndTotp = listOf(
            legacyLike.copy(
                uris = listOf("https://bank.com", "androidapp://com.bank.app"),
                totpUri = "otpauth://totp/Bank:user?secret=JBSWY3DPEHPK3PXP&issuer=Bank"
            )
        )
        val exported = BackupCryptoService.exportModernBackup(withUrisAndTotp, "backup-pwd-2026".toCharArray())
        val imported = BackupCryptoService.importBackupSmart(exported, "backup-pwd-2026".toCharArray())
        assertEquals(withUrisAndTotp, imported.notes)

        val reordered = listOf(
            legacyLike.copy(
                uris = listOf("androidapp://com.bank.app", "https://bank.com", "https://bank.com"),
                totpUri = "otpauth://totp/Bank:user?secret=JBSWY3DPEHPK3PXP&issuer=Bank"
            )
        )
        assertEquals(
            VaultCryptoMapper.computeCanonicalNotesSha256(withUrisAndTotp),
            VaultCryptoMapper.computeCanonicalNotesSha256(reordered)
        )
    }

    @Test
    fun backupV2_totpPoolVault_roundtrip_ivUnique_aadMixAndMatchRejected_andLegacyForwardCompat() {
        val noteA = PassNoteDto(
            id = 5001L,
            title = "GitHub",
            category = "开发",
            color = "#007AFF",
            account = "dev@gh.io",
            password = "pwdA",
            uris = listOf("https://github.com"),
            totpUri = "otpauth://totp/GitHub:dev@gh.io?secret=JBSWY3DPEHPK3PXP&issuer=GitHub"
        )
        val poolUris = listOf(
            "otpauth://totp/Cloudflare:ops@cf.dev?secret=GEZDGNBVGY3TQOJQ&issuer=Cloudflare&algorithm=SHA1&digits=6&period=30"
        )
        val quickOrder = listOf("order_key_1", "order_key_2")
        val pwd = "pool-backup-secret".toCharArray()

        val exportedA = BackupCryptoService.exportModernBackup(
            notes = listOf(noteA),
            password = pwd,
            options = com.jc.laclave.core.crypto.BackupExportOptions(
                includeAutofill = true,
                totpScope = com.jc.laclave.core.crypto.BackupTotpExportScope.ALL
            ),
            poolTotpUris = poolUris,
            quickTotpOrderKeys = quickOrder
        )
        val pkgA = CryptoJson.compact.decodeFromString<com.jc.laclave.core.crypto.BackupV2PackageDto>(exportedA)
        assertTrue(pkgA.totpPoolVault != null)
        assertFalse(pkgA.totpPoolVault!!.crypto.iv == pkgA.crypto.iv)

        // 1. 正常完整往返恢复（账号 + 未绑定池 + 快捷排序）
        val restored = BackupCryptoService.importBackupSmart(exportedA, pwd)
        assertEquals(2, restored.version)
        assertEquals(listOf(noteA), restored.notes)
        assertEquals(poolUris, restored.poolTotpUris)
        assertEquals(quickOrder, restored.quickTotpOrderKeys)

        // 2. 跨备份移植 Mix-and-Match 攻击必须因 AAD 不匹配而被拒绝
        val exportedB = BackupCryptoService.exportModernBackup(
            notes = listOf(noteA.copy(password = "pwdB")),
            password = pwd
        )
        val pkgB = CryptoJson.compact.decodeFromString<com.jc.laclave.core.crypto.BackupV2PackageDto>(exportedB)
        val graftedJson = CryptoJson.pretty.encodeToString(pkgB.copy(totpPoolVault = pkgA.totpPoolVault))
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoService.importBackupSmart(graftedJson, pwd)
        }

        // 3. 向前兼容证明：即使旧版忽略 totpPoolVault，主 ciphertext 依然是纯 List<PassNoteDto>
        val legacyPkgOnly = CryptoJson.pretty.encodeToString(pkgA.copy(totpPoolVault = null))
        val legacyRestored = BackupCryptoService.importBackupSmart(legacyPkgOnly, pwd)
        assertEquals(listOf(noteA), legacyRestored.notes)
        assertTrue(legacyRestored.poolTotpUris.isEmpty())
    }

    @Test
    fun backupV2_exportOptions_filtersAutofillAndTotpScopesAccurately() {
        val sample = listOf(
            PassNoteDto(
                id = 6001L,
                title = "Portal",
                category = "办公",
                color = "#5856D6",
                account = "u@corp.io",
                password = "secret",
                uris = listOf("https://corp.io"),
                totpUri = "otpauth://totp/Portal:u@corp.io?secret=JBSWY3DPEHPK3PXP&issuer=Portal"
            )
        )
        val poolUris = listOf("otpauth://totp/Solo:me?secret=GEZDGNBVGY3TQOJQ&issuer=Solo")
        val pwd = "opt-pwd".toCharArray()

        // 1. 不携带自动填充 + 不携带 TOTP
        val noneJson = BackupCryptoService.exportModernBackup(
            notes = sample,
            password = pwd,
            options = com.jc.laclave.core.crypto.BackupExportOptions(
                includeAutofill = false,
                totpScope = com.jc.laclave.core.crypto.BackupTotpExportScope.NONE
            ),
            poolTotpUris = poolUris
        )
        assertFalse(noneJson.contains("\"totpPoolVault\""))
        val noneRes = BackupCryptoService.importBackupSmart(noneJson, pwd)
        assertTrue(noneRes.notes[0].uris.isEmpty())
        assertEquals(null, noneRes.notes[0].totpUri)
        assertTrue(noneRes.poolTotpUris.isEmpty())

        // 2. 携带自动填充 + 仅绑定账号的 TOTP
        val boundJson = BackupCryptoService.exportModernBackup(
            notes = sample,
            password = pwd,
            options = com.jc.laclave.core.crypto.BackupExportOptions(
                includeAutofill = true,
                totpScope = com.jc.laclave.core.crypto.BackupTotpExportScope.BOUND_ONLY
            ),
            poolTotpUris = poolUris
        )
        assertFalse(boundJson.contains("\"totpPoolVault\""))
        val boundRes = BackupCryptoService.importBackupSmart(boundJson, pwd)
        assertEquals(listOf("https://corp.io"), boundRes.notes[0].uris)
        assertEquals(sample[0].totpUri, boundRes.notes[0].totpUri)
        assertTrue(boundRes.poolTotpUris.isEmpty())
    }

    private fun generateTestPkcs8EcBase64(): String {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val pkcs8 = kpg.generateKeyPair().private.encoded
        return try {
            Base64.encode(pkcs8)
        } finally {
            AesGcmCipher.wipe(pkcs8)
        }
    }

    @Test
    fun backupV2_passkeyVault_roundtrip_ivDistinct_aadTamperRejected_andForwardCompat() {
        val note = PassNoteDto(
            id = 8001L,
            title = "GitHub",
            category = "开发",
            color = "#007AFF",
            account = "dev@gh.io",
            password = "pwdA",
            uris = listOf("https://github.com"),
            totpUri = "otpauth://totp/GitHub:dev@gh.io?secret=JBSWY3DPEHPK3PXP&issuer=GitHub"
        )
        val poolUris = listOf("otpauth://totp/Solo:ops?secret=GEZDGNBVGY3TQOJQ&issuer=Solo")
        val pkItem = PasskeyBackupItemDto(
            credentialId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { (it + 7).toByte() }),
            entryId = 8001L,
            rpId = "github.com",
            rpName = "GitHub",
            userHandle = WebAuthnCodec.encodeBase64UrlNoPad("gh-user-1".toByteArray()),
            userName = "dev@gh.io",
            userDisplayName = "Dev User",
            privateKeyPkcs8 = generateTestPkcs8EcBase64(),
            origin = "https://github.com",
            algorithm = PasskeyCryptoEngine.COSE_ALG_ES256,
            signCount = 3L,
            createdAt = 1750000000000L,
            lastUsedAt = 1750000500000L
        )
        val pwd = "passkey-backup-secret".toCharArray()

        val exportedA = BackupCryptoService.exportModernBackup(
            notes = listOf(note),
            password = pwd,
            options = BackupExportOptions(
                includeAutofill = true,
                totpScope = BackupTotpExportScope.ALL,
                includePasskeys = true
            ),
            poolTotpUris = poolUris,
            passkeys = listOf(pkItem)
        )
        val pkgA = CryptoJson.compact.decodeFromString<BackupV2PackageDto>(exportedA)
        assertTrue(pkgA.totpPoolVault != null)
        assertTrue(pkgA.passkeyVault != null)
        assertNotEquals(pkgA.crypto.iv, pkgA.passkeyVault!!.crypto.iv)
        assertNotEquals(pkgA.totpPoolVault!!.crypto.iv, pkgA.passkeyVault!!.crypto.iv)

        // 1. 完整往返校验
        val restored = BackupCryptoService.importBackupSmart(exportedA, pwd)
        assertEquals(2, restored.version)
        assertEquals(listOf(note), restored.notes)
        assertEquals(1, restored.passkeys.size)
        val restoredPk = restored.passkeys[0]
        assertEquals(pkItem.credentialId, restoredPk.credentialId)
        assertEquals(pkItem.entryId, restoredPk.entryId)
        assertEquals(pkItem.rpId, restoredPk.rpId)
        assertEquals(pkItem.userName, restoredPk.userName)
        assertEquals(pkItem.privateKeyPkcs8, restoredPk.privateKeyPkcs8Base64)
        assertEquals(pkItem.signCount, restoredPk.signCount)

        // 2. 篡改 passkeyVault checksum 必须被预检拦截
        val badChecksumPkg = pkgA.copy(passkeyVault = pkgA.passkeyVault!!.copy(checksum = "deadbeef"))
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoService.importBackupSmart(CryptoJson.pretty.encodeToString(badChecksumPkg), pwd)
        }

        // 3. 跨备份移植 Mix-and-Match 攻击必须因 AAD 不匹配被拒绝
        val exportedB = BackupCryptoService.exportModernBackup(
            notes = listOf(note.copy(password = "pwdB")),
            password = pwd
        )
        val pkgB = CryptoJson.compact.decodeFromString<BackupV2PackageDto>(exportedB)
        val grafted = CryptoJson.pretty.encodeToString(pkgB.copy(passkeyVault = pkgA.passkeyVault))
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoService.importBackupSmart(grafted, pwd)
        }

        // 4. 关闭 includePasskeys 时不输出 passkeyVault 字段
        val noPkJson = BackupCryptoService.exportModernBackup(
            notes = listOf(note),
            password = pwd,
            options = BackupExportOptions(includePasskeys = false),
            passkeys = listOf(pkItem)
        )
        assertFalse(noPkJson.contains("\"passkeyVault\""))
        assertTrue(BackupCryptoService.importBackupSmart(noPkJson, pwd).passkeys.isEmpty())

        // 5. 向前兼容：旧客户端忽略 passkeyVault 时主库与 TOTP 照常恢复
        val legacyView = CryptoJson.pretty.encodeToString(pkgA.copy(passkeyVault = null))
        val legacyRestored = BackupCryptoService.importBackupSmart(legacyView, pwd)
        assertEquals(listOf(note), legacyRestored.notes)
        assertEquals(poolUris, legacyRestored.poolTotpUris)
        assertTrue(legacyRestored.passkeys.isEmpty())
    }

    @Test
    fun restoreBackupAtomically_recomputesRpIdHash_andEnforcesFkSafeOrder() = runBlocking {
        val opLog = mutableListOf<String>()
        val categories = linkedMapOf<String, CategoryEntity>()
        val entries = linkedMapOf<Long, VaultEntryEntity>()
        val uris = mutableListOf<VaultEntryUriEntity>()
        val passkeys = linkedMapOf<String, PasskeyCredentialEntity>()

        val fakeVaultDao = object : VaultDao {
            override suspend fun getAllCategories(): List<CategoryEntity> = categories.values.toList()
            override suspend fun getActiveEntries(): List<VaultEntryEntity> = entries.values.filter { !it.isDeleted }
            override suspend fun hasActiveEntries(): Boolean = entries.values.any { !it.isDeleted }
            override suspend fun upsertCategories(list: List<CategoryEntity>) {
                list.forEach { categories[it.name] = it }
            }
            override suspend fun upsertEntries(list: List<VaultEntryEntity>) {
                list.forEach { entries[it.id] = it }
            }
            override suspend fun upsertCategory(category: CategoryEntity) { categories[category.name] = category }
            override suspend fun upsertEntry(entry: VaultEntryEntity) { entries[entry.id] = entry }
            override suspend fun deleteEntryById(id: Long) { entries.remove(id) }
            override suspend fun pruneEmptyCategories() {}
            override suspend fun clearAllEntries() { entries.clear() }
            override suspend fun clearAllCategories() { categories.clear() }
            override suspend fun saveCategoriesAndEntries(cats: List<CategoryEntity>, ents: List<VaultEntryEntity>) {
                opLog.add("entries")
                upsertCategories(cats)
                upsertEntries(ents)
            }
            override suspend fun updateEntryColorByCategory(categoryName: String, colorHex: String) {}
            override suspend fun reassignCategoryForEntries(oldName: String, newName: String, colorHex: String) {}
            override suspend fun updateTotpForEntry(id: Long, totpEnc: String, nowMs: Long) {}
            override suspend fun clearTotpForEntries(ids: List<Long>, nowMs: Long) {}
            override suspend fun clearAllActiveTotps(nowMs: Long) {}
        }

        val fakeUriDao = object : VaultEntryUriDao {
            override suspend fun getAllUris(): List<VaultEntryUriEntity> = uris.toList()
            override suspend fun getUrisForEntry(entryId: Long): List<VaultEntryUriEntity> = uris.filter { it.entryId == entryId }
            override suspend fun findByUriHash(uriHash: String): List<VaultEntryUriEntity> = uris.filter { it.uriHash == uriHash }
            override suspend fun findByUriHashes(uriHashes: List<String>): List<VaultEntryUriEntity> = uris.filter { it.uriHash in uriHashes }
            override suspend fun findByEntryAndHash(entryId: Long, uriHash: String): VaultEntryUriEntity? =
                uris.find { it.entryId == entryId && it.uriHash == uriHash }
            override suspend fun existsActiveByUriHashes(uriHashes: List<String>): Boolean = false
            override suspend fun getActiveWebUriValues(): List<String> = emptyList()
            override suspend fun existsActiveTotpByUriHashes(uriHashes: List<String>): Boolean = false
            override suspend fun getActiveWebUriValuesWithTotp(): List<String> = emptyList()
            override suspend fun upsertUri(uri: VaultEntryUriEntity) { uris.add(uri) }
            override suspend fun deleteUrisForEntry(entryId: Long) { uris.removeAll { it.entryId == entryId } }
            override suspend fun deleteByUriId(uriId: Long) {}
            override suspend fun updateLastMatchedAt(uriId: Long, lastMatchedAt: Long) {}
        }

        val fakePasskeyDao = object : PasskeyCredentialDao {
            override suspend fun getAll(): List<PasskeyCredentialEntity> = passkeys.values.toList()
            override suspend fun findByEntryId(entryId: Long): List<PasskeyCredentialEntity> =
                passkeys.values.filter { it.entryId == entryId }
            override suspend fun findByRpIdHash(rpIdHash: String): List<PasskeyCredentialEntity> =
                passkeys.values.filter { it.rpIdHash == rpIdHash }
            override suspend fun hasAny(): Boolean = passkeys.isNotEmpty()
            override suspend fun existsByRpIdHash(rpIdHash: String): Boolean =
                passkeys.values.any { it.rpIdHash == rpIdHash }
            override suspend fun upsertCredential(credential: PasskeyCredentialEntity) {
                passkeys[credential.credentialId] = credential
            }
            override suspend fun upsertAll(credentials: List<PasskeyCredentialEntity>) {
                opLog.add("passkeys")
                credentials.forEach { passkeys[it.credentialId] = it }
            }
            override suspend fun deleteByCredentialId(credentialId: String) { passkeys.remove(credentialId) }
            override suspend fun deleteAll() { passkeys.clear() }
            override suspend fun updateUsage(credentialId: String, signCount: Long, lastUsedAt: Long) {}
            override suspend fun updateOrigin(credentialId: String, originEnc: String) {}
            override suspend fun updateEntryBinding(credentialId: String, entryId: Long?) {
                passkeys[credentialId]?.let { passkeys[credentialId] = it.copy(entryId = entryId) }
            }
        }

        val oldDeviceDek = ByteArray(32) { 0x11 }
        val newDeviceDek = ByteArray(32) { 0x22 }
        val repo = VaultRepository(
            vaultDao = fakeVaultDao,
            uriDao = fakeUriDao,
            importedTotpDao = null,
            passkeyDao = fakePasskeyDao
        )
        repo.unlockWithDek(newDeviceDek)

        val validNote = PassNoteDto(
            id = 42L,
            title = "GitHub",
            category = "开发",
            color = "#007AFF",
            account = "octocat",
            password = "pwd"
        )
        val pkBoundId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 1 })
        val pkOrphanId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 2 })
        val pkKeyA = generateTestPkcs8EcBase64()
        val pkKeyB = generateTestPkcs8EcBase64()

        repo.restoreBackupAtomically(
            importedNotes = listOf(validNote),
            poolTotpConfigs = emptyList(),
            passkeyRecords = listOf(
                PasskeyImportRecord(
                    credentialId = pkBoundId,
                    rpId = "github.com",
                    rpName = "GitHub",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u1".toByteArray()),
                    userName = "octocat",
                    privateKeyPkcs8Base64 = pkKeyA,
                    entryId = 42L
                ),
                PasskeyImportRecord(
                    credentialId = pkOrphanId,
                    rpId = "orphan.example",
                    rpName = "Orphan",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u2".toByteArray()),
                    userName = "ghost",
                    privateKeyPkcs8Base64 = pkKeyB,
                    entryId = 99999L
                )
            )
        )

        // 1. 严格外键写入序：先 entries 后 passkeys
        assertTrue(opLog.indexOf("entries") >= 0)
        assertTrue(opLog.indexOf("passkeys") > opLog.indexOf("entries"))

        // 2. 本机 DEK 重算 rpIdHash（不同于旧设备 DEK 哈希）
        val boundEntity = passkeys[pkBoundId]!!
        assertEquals(VaultCryptoMapper.computePasskeyRpIdHash(newDeviceDek, "github.com"), boundEntity.rpIdHash)
        assertNotEquals(VaultCryptoMapper.computePasskeyRpIdHash(oldDeviceDek, "github.com"), boundEntity.rpIdHash)

        // 3. 有效 entryId 保留、孤儿 entryId 自动降级 null
        assertEquals(42L, boundEntity.entryId)
        assertNull(passkeys[pkOrphanId]!!.entryId)
        assertEquals(2, repo.passkeys.value.size)

        // 4. 瞬态导出私钥完整保留且可再次校验
        val exportedItems = repo.exportPasskeyBackupItems()
        assertEquals(2, exportedItems.size)
        assertEquals(pkKeyA, exportedItems.first { it.credentialId == pkBoundId }.privateKeyPkcs8)

        // 5. 同批次含重复 credentialId（带 padding 与无 padding）归并保留较高 signCount/lastUsedAt 且不重复计新数
        val dupCredRaw = ByteArray(16) { 9 }
        val dupCredNoPad = WebAuthnCodec.encodeBase64UrlNoPad(dupCredRaw)
        val dupCredWithPad = "$dupCredNoPad=="
        val importedDupCount = repo.importPasskeys(
            listOf(
                PasskeyImportRecord(
                    credentialId = dupCredWithPad,
                    rpId = "dup.example",
                    rpName = "Dup",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u9".toByteArray()),
                    userName = "alice",
                    privateKeyPkcs8Base64 = pkKeyA,
                    entryId = 42L,
                    signCount = 5L,
                    lastUsedAt = 2000L
                ),
                PasskeyImportRecord(
                    credentialId = dupCredNoPad,
                    rpId = "dup.example",
                    rpName = "Dup",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u9".toByteArray()),
                    userName = "alice",
                    privateKeyPkcs8Base64 = pkKeyA,
                    entryId = null,
                    signCount = 1L,
                    lastUsedAt = 1000L
                )
            )
        )
        assertEquals(1, importedDupCount)
        val mergedDup = repo.passkeys.value.first { it.credentialId == dupCredNoPad }
        assertEquals(42L, mergedDup.entryId)
        assertEquals(5L, mergedDup.signCount)
        assertEquals(2000L, mergedDup.lastUsedAt)

        // 6. clearAllPasskeys 清空所有通行密钥但完整保留所有账号条目
        val clearedCount = repo.clearAllPasskeys()
        assertEquals(3, clearedCount)
        assertTrue(repo.passkeys.value.isEmpty())
        assertFalse(fakePasskeyDao.hasAny())
        assertEquals(1, repo.notes.value.size)

        // 7. 端到端验证 VaultRepository.importPasskeys -> exportPasskeyBackupItems 三算法（ES256/Ed25519/RS256）无损导出与字段边界拦截
        val rsaKeyB64 = java.security.KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048)
        }.generateKeyPair().private.encoded.let { bytes ->
            try { Base64.encode(bytes) } finally { AesGcmCipher.wipe(bytes) }
        }
        val edSeed = ByteArray(32) { (it + 0x31).toByte() }
        val edPkcs8B64 = PasskeyCryptoEngine.ed25519SeedToPkcs8(edSeed)!!.let { bytes ->
            try { Base64.encode(bytes) } finally { AesGcmCipher.wipe(bytes) }
        }
        val esId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 0x41 })
        val edId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 0x42 })
        val rsaId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 0x43 })
        val oversizedCredId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(1024) { 0x55 })
        val oversizedUserHandle = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(65) { 0x66 })

        val txCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val repoWithTx = VaultRepository(
            vaultDao = fakeVaultDao,
            uriDao = fakeUriDao,
            importedTotpDao = null,
            passkeyDao = fakePasskeyDao,
            runInTransaction = { block ->
                txCounter.incrementAndGet()
                block()
            }
        )
        repoWithTx.unlockWithDek(newDeviceDek)
        val importedThirdPartyPks = repoWithTx.importThirdPartyVaultAtomically(
            importedNotes = listOf(
                PassNoteDto(id = 77L, title = "MultiAlg", category = "安全", account = "alice", password = "pw")
            ),
            passkeyRecords = listOf(
                PasskeyImportRecord(
                    credentialId = esId, rpId = "es.example", rpName = "ES",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u1".toByteArray()),
                    userName = "u1", privateKeyPkcs8Base64 = pkKeyA, entryId = 77L,
                    algorithm = PasskeyCryptoEngine.COSE_ALG_ES256
                ),
                PasskeyImportRecord(
                    credentialId = edId, rpId = "ed.example", rpName = "ED",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u2".toByteArray()),
                    userName = "u2", privateKeyPkcs8Base64 = edPkcs8B64, entryId = 77L,
                    algorithm = PasskeyCryptoEngine.COSE_ALG_EDDSA
                ),
                PasskeyImportRecord(
                    credentialId = rsaId, rpId = "rsa.example", rpName = "RSA",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u3".toByteArray()),
                    userName = "u3", privateKeyPkcs8Base64 = rsaKeyB64, entryId = 77L,
                    algorithm = PasskeyCryptoEngine.COSE_ALG_RS256
                ),
                // 非法边界条目：超长 credentialId、超长 userHandle、非法 IP rpId 必须全部被静默拒收
                PasskeyImportRecord(
                    credentialId = oversizedCredId, rpId = "bad1.example", rpName = "Bad1",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u4".toByteArray()),
                    userName = "u4", privateKeyPkcs8Base64 = pkKeyA, algorithm = PasskeyCryptoEngine.COSE_ALG_ES256
                ),
                PasskeyImportRecord(
                    credentialId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 0x44 }),
                    rpId = "bad2.example", rpName = "Bad2",
                    userHandle = oversizedUserHandle,
                    userName = "u5", privateKeyPkcs8Base64 = pkKeyA, algorithm = PasskeyCryptoEngine.COSE_ALG_ES256
                ),
                PasskeyImportRecord(
                    credentialId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 0x45 }),
                    rpId = "127.0.0.1", rpName = "Bad3",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u6".toByteArray()),
                    userName = "u6", privateKeyPkcs8Base64 = pkKeyA, algorithm = PasskeyCryptoEngine.COSE_ALG_ES256
                )
            )
        )
        assertEquals("单事务原子导入仅允许 1 次事务包裹", 1, txCounter.get())
        assertEquals("3 种合法算法应全部入库且 3 条越界记录被拒", 3, importedThirdPartyPks)
        assertTrue(fakePasskeyDao.hasAny())

        val exportedBackupItems = repoWithTx.exportPasskeyBackupItems()
        assertEquals("exportPasskeyBackupItems 必须无损导出 ES256/Ed25519/RS256 全部 3 条", 3, exportedBackupItems.size)
        assertEquals(
            setOf(
                PasskeyCryptoEngine.COSE_ALG_ES256,
                PasskeyCryptoEngine.COSE_ALG_EDDSA,
                PasskeyCryptoEngine.COSE_ALG_RS256
            ),
            exportedBackupItems.map { it.algorithm }.toSet()
        )

        val backupPwd = "repo-e2e-pwd".toCharArray()
        val encryptedBackup = BackupCryptoService.exportModernBackup(
            notes = repoWithTx.notes.value,
            password = backupPwd,
            options = BackupExportOptions(includePasskeys = true),
            passkeys = exportedBackupItems
        )
        val restoredBackup = BackupCryptoService.importBackupSmart(encryptedBackup, backupPwd)
        assertEquals(3, restoredBackup.passkeys.size)

        // 锁屏同步清零内存态列表
        repoWithTx.lockAndWipeMemorySync()
        assertTrue(repoWithTx.notes.value.isEmpty())
        assertTrue(repoWithTx.passkeys.value.isEmpty())
    }

    @Test
    fun backupV2_passkeyVault_preservesEs256Ed25519Rs256Roundtrip() {
        val esKey = generateTestPkcs8EcBase64()
        val rsaKey = java.security.KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048)
        }.generateKeyPair().private.encoded.let { bytes ->
            try { Base64.encode(bytes) } finally { AesGcmCipher.wipe(bytes) }
        }
        val items = buildList {
            add(
                PasskeyBackupItemDto(
                    credentialId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 11 }),
                    rpId = "es.example",
                    rpName = "ES",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u1".toByteArray()),
                    userName = "u1",
                    userDisplayName = "U1",
                    privateKeyPkcs8 = esKey,
                    algorithm = PasskeyCryptoEngine.COSE_ALG_ES256
                )
            )
            add(
                PasskeyBackupItemDto(
                    credentialId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 12 }),
                    rpId = "rsa.example",
                    rpName = "RSA",
                    userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u2".toByteArray()),
                    userName = "u2",
                    userDisplayName = "U2",
                    privateKeyPkcs8 = rsaKey,
                    algorithm = PasskeyCryptoEngine.COSE_ALG_RS256
                )
            )
            if (PasskeyCryptoEngine.isEd25519Available) {
                val edKey = java.security.KeyPairGenerator.getInstance("Ed25519")
                    .generateKeyPair().private.encoded.let { bytes ->
                        try { Base64.encode(bytes) } finally { AesGcmCipher.wipe(bytes) }
                    }
                add(
                    PasskeyBackupItemDto(
                        credentialId = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(16) { 13 }),
                        rpId = "ed.example",
                        rpName = "ED",
                        userHandle = WebAuthnCodec.encodeBase64UrlNoPad("u3".toByteArray()),
                        userName = "u3",
                        userDisplayName = "U3",
                        privateKeyPkcs8 = edKey,
                        algorithm = PasskeyCryptoEngine.COSE_ALG_EDDSA
                    )
                )
            }
        }
        val pwd = "multi-alg-backup".toCharArray()
        val exported = BackupCryptoService.exportModernBackup(
            notes = listOf(PassNoteDto(id = 1L, title = "N", category = "默认", account = "a", password = "p")),
            password = pwd,
            options = BackupExportOptions(includePasskeys = true),
            passkeys = items
        )
        val restored = BackupCryptoService.importBackupSmart(exported, pwd)
        assertEquals(items.size, restored.passkeys.size)
        for (orig in items) {
            val hit = restored.passkeys.first { it.credentialId == orig.credentialId }
            assertEquals(orig.algorithm, hit.algorithm)
            val raw = WebAuthnCodec.decodeBase64Flexible(hit.privateKeyPkcs8Base64)
            assertTrue(PasskeyCryptoEngine.validatePkcs8PrivateKey(raw, hit.algorithm))
            AesGcmCipher.wipe(raw)
        }
    }

    @Test
    fun backupV2_rejectsExcessiveIterationsAndInvalidSalt() {
        val sampleNotes = listOf(
            PassNoteDto(id = 1L, title = "A", category = "默认", account = "a", password = "p")
        )
        val validJson = BackupCryptoService.exportModernBackup(sampleNotes, "pwd-123".toCharArray())
        val validPkg = CryptoJson.compact.decodeFromString<BackupV2PackageDto>(validJson)

        val dosPkg = validPkg.copy(kdf = validPkg.kdf.copy(iterations = Int.MAX_VALUE))
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoService.importBackupSmart(CryptoJson.compact.encodeToString(dosPkg), "pwd-123".toCharArray())
        }

        val badSaltPkg = validPkg.copy(kdf = validPkg.kdf.copy(salt = "!!!not-base64!!!"))
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoService.importBackupSmart(CryptoJson.compact.encodeToString(badSaltPkg), "pwd-123".toCharArray())
        }
    }
}

