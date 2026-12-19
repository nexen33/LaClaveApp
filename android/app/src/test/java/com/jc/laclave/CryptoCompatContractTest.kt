package com.jc.laclave

import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.PinAuthEngine
import com.jc.laclave.data.backup.BackupCryptoService
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.parser.SmartParagraphParser
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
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
}

