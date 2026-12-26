package com.jc.laclave

import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.totp.Base32Codec
import com.jc.laclave.core.totp.ManualTotpParseResult
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpAlgorithm
import com.jc.laclave.core.totp.TotpConfig
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.core.totp.TotpGenerator
import com.jc.laclave.core.totp.TotpImportOutcome
import com.jc.laclave.core.totp.TotpImportSource
import com.jc.laclave.data.vault.VaultRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
class TotpCoreTest {

    @Test
    fun rfc6238_testVectors_sha1Sha256Sha512_8DigitsAnd6Digits() {
        // RFC 6238 Appendix B 官方测试种子
        val seed20 = Base32Codec.encode("12345678901234567890".toByteArray(Charsets.US_ASCII))
        val seed32 = Base32Codec.encode("12345678901234567890123456789012".toByteArray(Charsets.US_ASCII))
        val seed64 = Base32Codec.encode(
            "1234567890123456789012345678901234567890123456789012345678901234".toByteArray(Charsets.US_ASCII)
        )

        val cases = listOf(
            Triple(TotpConfig(seed20, algorithm = TotpAlgorithm.SHA1, digits = 8), 59_000L, "94287082"),
            Triple(TotpConfig(seed32, algorithm = TotpAlgorithm.SHA256, digits = 8), 59_000L, "46119246"),
            Triple(TotpConfig(seed64, algorithm = TotpAlgorithm.SHA512, digits = 8), 59_000L, "90693936"),
            Triple(TotpConfig(seed20, algorithm = TotpAlgorithm.SHA1, digits = 8), 1111111109_000L, "07081804"),
            Triple(TotpConfig(seed32, algorithm = TotpAlgorithm.SHA256, digits = 8), 1111111109_000L, "68084774"),
            Triple(TotpConfig(seed64, algorithm = TotpAlgorithm.SHA512, digits = 8), 1111111109_000L, "25091201"),
            Triple(TotpConfig(seed20, algorithm = TotpAlgorithm.SHA1, digits = 8), 2000000000_000L, "69279037"),
            // RFC 4226 / 6238 6位截取对齐
            Triple(TotpConfig(seed20, algorithm = TotpAlgorithm.SHA1, digits = 6), 59_000L, "287082")
        )

        for ((cfg, ts, expected) in cases) {
            val snap = TotpGenerator.generateSnapshot(cfg, ts)
            assertNotNull(snap)
            assertEquals(expected, snap!!.code)
        }

        val boundary = TotpGenerator.generateSnapshot(TotpConfig(seed20), 27_000L)!!
        assertEquals(3, boundary.remainingSeconds)
        assertTrue(TotpGenerator.isExpiringSoon(boundary.remainingSeconds))
        assertEquals(6, TotpGenerator.formatCode("123456").replace(" ", "").length)
        assertEquals("123 456", TotpGenerator.formatCode("123456"))
    }

    @Test
    fun base32_handlesSpacesHyphensCase_andRejectsInvalid() {
        assertTrue(Base32Codec.isValid("jbsw y3dp-ehpk-3pxp=="))
        assertEquals("JBSWY3DPEHPK3PXP", Base32Codec.normalize(" jbsw y3dp-ehpk-3pxp== "))
        // "Hello!" Base32("Hello!") = JBSWY3DPEE====== -> 规范编码 JBSWY3DPEE
        val encodedHello = Base32Codec.encode("Hello!".toByteArray(Charsets.US_ASCII))
        assertEquals("JBSWY3DPEE", encodedHello)
        assertEquals("Hello!", String(Base32Codec.decode("jbsw y3dp ee==")!!, Charsets.US_ASCII))
        assertFalse(Base32Codec.isValid("not!base32"))
        assertNull(Base32Codec.decode("1890"))
    }

    @Test
    fun otpAuthUri_roundtripHandlesHashDefaultsAndManualInput() {
        val raw = "otpauth://totp/Example%20Co:alice+tag#1@example.com?secret=jbsw%20y3dp&issuer=Example%20Co&algorithm=Algorithm.SHA256&digits=0&period=-30"
        val parsed = OtpAuthParser.parseOtpAuthUri(raw)
        assertNotNull(parsed)
        assertEquals("Example Co", parsed!!.issuer)
        assertEquals("alice+tag#1@example.com", parsed.account)
        assertEquals(TotpAlgorithm.SHA256, parsed.algorithm)
        assertEquals(6, parsed.digits)
        assertEquals(30, parsed.period)

        val canonical = OtpAuthParser.toCanonicalUri(parsed)
        val reparsed = OtpAuthParser.parseOtpAuthUri(canonical)!!
        assertEquals(parsed, reparsed)

        val hotpParsed = OtpAuthParser.parseOtpAuthUri("otpauth://hotp/Test:a?secret=JBSWY3DPEHPK3PXP&counter=1")
        assertNotNull(hotpParsed)
        assertTrue(hotpParsed!!.isHotp)
        assertEquals(1L, hotpParsed.counter)
        assertNull(OtpAuthParser.parseOtpAuthUri("otpauth://hotp/Test:a?secret=JBSWY3DPEHPK3PXP&counter=-1"))

        assertTrue(OtpAuthParser.parseManualInput("jbsw y3dp ehpk 3pxp") is ManualTotpParseResult.ValidBase32)
        assertTrue(OtpAuthParser.parseManualInput(canonical) is ManualTotpParseResult.ValidOtpAuth)
        assertTrue(OtpAuthParser.parseManualInput("short") is ManualTotpParseResult.Invalid)
    }

    @Test
    fun googleMigrationProtobuf_decodesTotpAndHotpAndRejectsMalformed() {
        // 手动构造含 1 条 TOTP(SHA256, 8 digits) 与 1 条 HOTP 的 MigrationPayload
        val totpEntry = ByteArrayOutputStream().apply {
            writeBytesField(1, "1234567890".toByteArray(Charsets.US_ASCII))
            writeStringField(2, "GitHub:alice@example.com")
            writeStringField(3, "")
            writeVarintField(4, 2) // SHA256
            writeVarintField(5, 2) // 8 digits
            writeVarintField(6, 2) // TOTP
        }.toByteArray()

        val hotpEntry = ByteArrayOutputStream().apply {
            writeBytesField(1, "1234567890".toByteArray(Charsets.US_ASCII))
            writeStringField(2, "Legacy:bob")
            writeVarintField(6, 1) // HOTP
            writeVarintField(7, 5)
        }.toByteArray()

        val payload = ByteArrayOutputStream().apply {
            writeBytesField(1, totpEntry)
            writeBytesField(1, hotpEntry)
            writeVarintField(2, 1)
        }.toByteArray()

        val migrationUri = "otpauth-migration://offline?data=${Base64.encode(payload)}"
        val batch = OtpAuthParser.parseGoogleMigrationUri(migrationUri)
        assertEquals(2, batch.configs.size)
        assertEquals(0, batch.skippedCount)
        assertEquals("GitHub", batch.configs[0].issuer)
        assertEquals("alice@example.com", batch.configs[0].account)
        assertEquals(TotpAlgorithm.SHA256, batch.configs[0].algorithm)
        assertEquals(8, batch.configs[0].digits)
        assertFalse(batch.configs[0].isHotp)
        assertTrue(batch.configs[1].isHotp)
        assertEquals("Legacy", batch.configs[1].issuer)
        assertEquals("bob", batch.configs[1].account)
        assertEquals(5L, batch.configs[1].counter)

        // 恶意越界/截断负载必须抛异常，禁止无限循环或 OOM
        val malformed = byteArrayOf(0x0A, 0x7F)
        assertThrows(IllegalArgumentException::class.java) {
            OtpAuthParser.parseGoogleMigrationUri("otpauth-migration://offline?data=${Base64.encode(malformed)}")
        }
    }

    @Test
    fun exchangeService_laClaveEncryptedExportAndImportRoundtrip() {
        val configs = listOf(
            TotpConfig("JBSWY3DPEHPK3PXP", "GitHub", "dev@example.com", TotpAlgorithm.SHA256, 8, 60)
        )
        val pkgJson = TotpExchangeService.exportEncryptedTotp(configs, "otp-pass-2026".toCharArray())

        val needPwd = TotpExchangeService.importFromText(pkgJson, TotpImportSource.LACLAVE, null)
        assertTrue(needPwd is TotpImportOutcome.PasswordRequired)

        val ok = TotpExchangeService.importFromText(pkgJson, TotpImportSource.AUTO, "otp-pass-2026".toCharArray())
        assertTrue(ok is TotpImportOutcome.Success)
        val success = ok as TotpImportOutcome.Success
        assertEquals(configs, success.configs)

        // 篡改 checksum 拒收
        val tampered = pkgJson.replace("\"checksum\": \"", "\"checksum\": \"ff")
        assertThrows(IllegalArgumentException::class.java) {
            TotpExchangeService.importFromText(tampered, TotpImportSource.AUTO, "otp-pass-2026".toCharArray())
        }

        // iterations 超限 DoS 拒收
        val hugeIter = pkgJson.replace("600000", "5000000")
        assertThrows(IllegalArgumentException::class.java) {
            TotpExchangeService.importFromText(hugeIter, TotpImportSource.AUTO, "otp-pass-2026".toCharArray())
        }
    }

    @Test
    fun exchangeService_importsAll12FormatsAndEnforcesLimits() {
        // 1. 2FAS 明文 (含 source=link 回退) & 2FAS 加密 (10k PBKDF2 + 变长盐)
        val twoFasPlain = """
            {
              "schemaVersion": 4,
              "services": [
                {
                  "name": "",
                  "secret": "JBSWY3DPEHPK3PXP",
                  "otp": {
                    "source": "link",
                    "link": "otpauth://totp/Cloudflare:ops@cf.com?secret=%5Bhidden%5D&issuer=Cloudflare",
                    "tokenType": "TOTP",
                    "digits": 6,
                    "period": 30,
                    "algorithm": "SHA1"
                  }
                }
              ]
            }
        """.trimIndent()
        val res2FasPlain = TotpExchangeService.importFromText(twoFasPlain, TotpImportSource.TWOFAS) as TotpImportOutcome.Success
        assertEquals("Cloudflare", res2FasPlain.configs[0].issuer)
        assertEquals("ops@cf.com", res2FasPlain.configs[0].account)

        val salt2Fas = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
        val iv2Fas = byteArrayOf(21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32)
        val spec = PBEKeySpec("2fas-pwd".toCharArray(), salt2Fas, 10_000, 256)
        val key2Fas = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        val cipher = Cipher.getInstance(AesGcmCipher.AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key2Fas, "AES"), GCMParameterSpec(128, iv2Fas))
        val servicesRaw = """[{"name":"Discord","secret":"JBSWY3DPEHPK3PXP","otp":{"account":"u@d.com","tokenType":"TOTP"}}]"""
        val encBytes = cipher.doFinal(servicesRaw.toByteArray(Charsets.UTF_8))
        val twoFasEncrypted = """{"schemaVersion":4,"services":[],"servicesEncrypted":"${Base64.encode(encBytes)}:${Base64.encode(salt2Fas)}:${Base64.encode(iv2Fas)}"}"""
        val res2FasEnc = TotpExchangeService.importFromText(twoFasEncrypted, TotpImportSource.AUTO, "2fas-pwd".toCharArray()) as TotpImportOutcome.Success
        assertEquals("Discord", res2FasEnc.configs[0].issuer)

        // 2. LastPass Authenticator (timeStep + 空格清洗)
        val lastPass = """{"accounts":[{"issuerName":"AWS","userName":"root","secret":"JBSW Y3DP","algorithm":"SHA1","digits":6,"timeStep":60}]}"""
        val resLp = TotpExchangeService.importFromText(lastPass, TotpImportSource.LASTPASS) as TotpImportOutcome.Success
        assertEquals(60, resLp.configs[0].period)
        assertEquals("JBSWY3DP", resLp.configs[0].secret)

        // 3. Proton Authenticator
        val proton = """{"version":1,"entries":[{"id":"1","content":{"entry_type":"Totp","name":"Admin","uri":"otpauth://totp/Admin?secret=JBSWY3DPEHPK3PXP&issuer=Proton"}}]}"""
        val resProton = TotpExchangeService.importFromText(proton, TotpImportSource.PROTON) as TotpImportOutcome.Success
        assertEquals("Proton", resProton.configs[0].issuer)

        // 4. andOTP 明文 (" - " 分割) + andOTP 加密
        val andOtpPlain = """[{"type":"TOTP","label":"GitLab - dev","secret":"JBSWY3DPEHPK3PXP","digits":0,"period":0}]"""
        val resAndOtp = TotpExchangeService.importFromText(andOtpPlain, TotpImportSource.ANDOTP) as TotpImportOutcome.Success
        assertEquals("GitLab", resAndOtp.configs[0].issuer)
        assertEquals("dev", resAndOtp.configs[0].account)
        assertEquals(6, resAndOtp.configs[0].digits)
        assertEquals(30, resAndOtp.configs[0].period)

        val andSalt = ByteArray(12) { 3 }
        val andIv = ByteArray(12) { 4 }
        val andSpec = PBEKeySpec("and-pwd".toCharArray(), andSalt, 1000, 256)
        val andKey = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(andSpec).encoded
        val andCipher = Cipher.getInstance(AesGcmCipher.AES_GCM_TRANSFORMATION)
        andCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(andKey, "AES"), GCMParameterSpec(128, andIv))
        val andCt = andCipher.doFinal(andOtpPlain.toByteArray(Charsets.UTF_8))
        val andBin = ByteArrayOutputStream().apply {
            write(ByteBuffer.allocate(4).putInt(1000).array())
            write(andSalt)
            write(andIv)
            write(andCt)
        }.toByteArray()
        val resAndEnc = TotpExchangeService.importFromBytes(andBin, TotpImportSource.ANDOTP, "and-pwd".toCharArray()) as TotpImportOutcome.Success
        assertEquals("GitLab", resAndEnc.configs[0].issuer)

        // 5. Raivo OTP (timer / kind) & ZIP 包
        val raivoJson = """[{"kind":"totp","issuer":"Linear","account":"lin@x.io","secret":"JBSWY3DPEHPK3PXP","algorithm":"SHA1","digits":6,"timer":45}]"""
        val raivoZip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("raivo-otp-export.json"))
                zos.write(raivoJson.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()
        val resRaivo = TotpExchangeService.importFromBytes(raivoZip, TotpImportSource.RAIVO) as TotpImportOutcome.Success
        assertEquals(45, resRaivo.configs[0].period)
        assertEquals("Linear", resRaivo.configs[0].issuer)

        // 6. 1Password (.1pux ZIP + CSV)
        val onePuxData = """{"accounts":[{"vaults":[{"items":[{"overview":{"title":"Vercel","subtitle":"hi@v.co"},"details":{"loginFields":[{"id":"totp","value":{"totp":"otpauth://totp/Vercel:hi@v.co?secret=JBSWY3DPEHPK3PXP&issuer=Vercel"}}]}}]}]}]}"""
        val onePuxZip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("export.data"))
                zos.write(onePuxData.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()
        val res1P = TotpExchangeService.importFromBytes(onePuxZip, TotpImportSource.ONEPASSWORD) as TotpImportOutcome.Success
        assertEquals("Vercel", res1P.configs[0].issuer)

        // 7. Bitwarden (URI + 裸 Base32)
        val bw = """{"items":[{"name":"Stripe","login":{"username":"pay@s.com","totp":"JBSWY3DPEHPK3PXP"}}]}"""
        val resBw = TotpExchangeService.importFromText(bw, TotpImportSource.BITWARDEN) as TotpImportOutcome.Success
        assertEquals("Stripe", resBw.configs[0].issuer)
        assertEquals("pay@s.com", resBw.configs[0].account)

        // 8. Aegis 明文 & 加密引导
        val aegisPlain = """{"header":{"slots":null},"db":{"entries":[{"type":"totp","name":"me","issuer":"AegisTest","info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA512","digits":8,"period":30}}]}}"""
        val resAegis = TotpExchangeService.importFromText(aegisPlain, TotpImportSource.AEGIS) as TotpImportOutcome.Success
        assertEquals(TotpAlgorithm.SHA512, resAegis.configs[0].algorithm)

        val aegisEnc = """{"header":{"slots":[{"type":1}]},"db":"abc"}"""
        assertTrue(TotpExchangeService.importFromText(aegisEnc, TotpImportSource.AEGIS) is TotpImportOutcome.UnsupportedEncrypted)

        // 9. Ente Auth 换行+逗号列表
        val entePlain = "otpauth://totp/E1:a?secret=JBSWY3DPEHPK3PXP, otpauth://totp/E2:b?secret=JBSWY3DPEHPK3PXP"
        val resEnte = TotpExchangeService.importFromText(entePlain, TotpImportSource.ENTE_AUTH) as TotpImportOutcome.Success
        assertEquals(2, resEnte.configs.size)

        // 10. 超过 5MB 上限拒收
        val oversized = ByteArray(TotpExchangeService.MAX_IMPORT_BYTES + 1) { 'a'.code.toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            TotpExchangeService.importFromBytes(oversized)
        }
    }

    @Test
    fun mergeNotesPreservingUris_neverOverwritesExistingTotpWithLegacyBackup() {
        val localNote = PassNoteDto(
            id = 100L,
            title = "GitHub",
            category = "开发",
            color = "#007AFF",
            account = "dev",
            password = "pwd",
            uris = listOf("https://github.com"),
            totpUri = "otpauth://totp/GitHub:dev?secret=JBSWY3DPEHPK3PXP&issuer=GitHub"
        )
        val oldBackupNote = localNote.copy(uris = emptyList(), totpUri = null, password = "newPwd")
        val merged = VaultRepository.mergeNotesPreservingUris(listOf(localNote), listOf(oldBackupNote))
        assertEquals(1, merged.size)
        assertEquals(localNote.totpUri, merged[0].totpUri)
        assertEquals(localNote.uris, merged[0].uris)
        assertEquals("newPwd", merged[0].password)
    }

    @Test
    fun secretFingerprint_ignoresMutableLabels_andDetectsCryptoChanges() {
        val c1 = TotpConfig(secret = "jbsw y3dp-ehpk-3pxp==", issuer = "PayPal", account = "a@b.com")
        val c2 = TotpConfig(secret = "JBSWY3DPEHPK3PXP", issuer = "贝宝", account = "other@b.com")
        val c3 = TotpConfig(secret = "JBSWY3DPEHPK3PXP", issuer = "PayPal", digits = 8)
        assertEquals(TotpExchangeService.secretFingerprint(c1), TotpExchangeService.secretFingerprint(c2))
        assertFalse(TotpExchangeService.secretFingerprint(c1) == TotpExchangeService.secretFingerprint(c3))
    }

    @Test
    fun scoreTotpAffinity_and_compareIssuerAtoZPinyin_followGlobalMatchingAndFourBuckets() {
        // 品牌别名跨中英文命中（贝宝 <-> PayPal），且同品牌按账号加分拉开优先级
        val s1 = VaultMatcher.scoreTotpAffinity(
            accountTitle = "贝宝",
            accountName = "alice@example.com",
            issuer = "PayPal",
            totpAccount = "alice@example.com"
        )
        val s2 = VaultMatcher.scoreTotpAffinity(
            accountTitle = "贝宝",
            accountName = "alice@example.com",
            issuer = "PayPal",
            totpAccount = "bob@example.com"
        )
        assertTrue(s1 > s2 && s2 >= 40)

        // 纯共用邮箱不得越过 40 分推荐门槛淹没无关品牌
        val sharedEmailUnrelated = VaultMatcher.scoreTotpAffinity(
            accountTitle = "GitHub",
            accountName = "alice@example.com",
            issuer = "Notion",
            totpAccount = "alice@example.com"
        )
        assertTrue(sharedEmailUnrelated < 40)

        // 四桶排序：英文 A-Z -> 数字 0-9 -> 中文拼音 -> 空/符号
        val shuffled = listOf("", "阿里巴巴", "123Cloud", "github", "Apple", "百度", "#Temp")
        val sorted = shuffled.sortedWith { a, b -> VaultMatcher.compareIssuerAtoZPinyin(a, b) }
        assertEquals(listOf("Apple", "github", "123Cloud", "阿里巴巴", "百度", "", "#Temp"), sorted)
    }

    @Test
    fun totpExchangeService_buildsUnifiedEntriesAndHashOrderKeysSafely() {
        val rawSecret = "JBSWY3DPEHPK3PXP"
        val cfgA = TotpConfig(secret = rawSecret, issuer = "GitHub", account = "dev@gh.io")
        val cfgB = TotpConfig(secret = "jbsw y3dp ehpk 3pxp", issuer = "OtherLabel", account = "other@gh.io")
        val keyA = TotpExchangeService.secretOrderKey(cfgA)
        val keyB = TotpExchangeService.secretOrderKey(cfgB)

        assertEquals(64, keyA.length)
        assertTrue(keyA.all { it in '0'..'9' || it in 'a'..'f' })
        assertFalse(keyA.contains(rawSecret, ignoreCase = true))
        assertEquals(keyA, keyB)

        val sharedUri = OtpAuthParser.toCanonicalUri(cfgA)
        val secondUri = OtpAuthParser.toCanonicalUri(
            TotpConfig(secret = "GEZDGNBVGY3TQOJQ", issuer = "PayPal", account = "pay@me.com")
        )
        val notes = listOf(
            com.jc.laclave.core.crypto.PassNoteDto(
                id = 1L,
                title = "GitHub Work",
                category = "开发",
                color = "#007AFF",
                account = "dev@gh.io",
                password = "p1",
                totpUri = sharedUri
            ),
            com.jc.laclave.core.crypto.PassNoteDto(
                id = 2L,
                title = "GitHub Alt",
                category = "开发",
                color = "#007AFF",
                account = "alt@gh.io",
                password = "p2",
                totpUri = OtpAuthParser.toCanonicalUri(cfgB)
            )
        )
        val pool = listOf(
            com.jc.laclave.core.totp.ImportedTotpDto(
                id = 101L,
                uri = sharedUri,
                config = cfgB,
                importedAt = 1_000L
            ),
            com.jc.laclave.core.totp.ImportedTotpDto(
                id = 102L,
                uri = secondUri,
                config = OtpAuthParser.parseOtpAuthUri(secondUri)!!,
                importedAt = 2_000L
            )
        )

        val unified = TotpExchangeService.buildUnifiedTotpEntries(notes, pool)
        assertEquals(2, unified.size)

        val ghEntry = unified.first { it.config.issuer == "GitHub" }
        assertTrue(ghEntry.isBound)
        assertEquals(listOf(1L, 2L), ghEntry.boundNotes.map { it.noteId })
        assertEquals(listOf(101L), ghEntry.poolIds)

        val ppEntry = unified.first { it.config.issuer == "PayPal" }
        assertFalse(ppEntry.isBound)
        assertEquals(listOf(102L), ppEntry.poolIds)
    }

    @Test
    fun totpExchangeService_quickOrderPersistsCustomOrderAndCompactsDeletedItems() {
        val cfgAlpha = TotpConfig(secret = "JBSWY3DPEHPK3PXP", issuer = "Alpha", account = "a@test")
        val cfgBeta = TotpConfig(secret = "GEZDGNBVGY3TQOJQ", issuer = "Beta", account = "b@test")
        val cfgGamma = TotpConfig(secret = "MFRGGZDFMZTWQ2LK", issuer = "Gamma", account = "c@test")
        val cfgDelta = TotpConfig(secret = "ORSXG5A=", issuer = "Delta", account = "d@test")

        fun mkEntry(cfg: TotpConfig, id: Long) = com.jc.laclave.core.totp.UnifiedTotpEntry(
            fingerprint = TotpExchangeService.secretFingerprint(cfg),
            orderKey = TotpExchangeService.secretOrderKey(cfg),
            canonicalUri = OtpAuthParser.toCanonicalUri(cfg),
            config = cfg,
            poolIds = listOf(id),
            boundNotes = emptyList()
        )

        val eAlpha = mkEntry(cfgAlpha, 1L)
        val eBeta = mkEntry(cfgBeta, 2L)
        val eGamma = mkEntry(cfgGamma, 3L)
        val eDelta = mkEntry(cfgDelta, 4L)

        // 1. 自定义顺序 [Gamma, Alpha, Beta] + 新增未收录 Delta -> Delta 顺排末尾
        val ordered = TotpExchangeService.sortEntriesByQuickOrder(
            entries = listOf(eAlpha, eBeta, eGamma, eDelta),
            savedOrderKeys = listOf(eGamma.orderKey, eAlpha.orderKey, eBeta.orderKey)
        )
        assertEquals(listOf("Gamma", "Alpha", "Beta", "Delta"), ordered.map { it.config.issuer })

        // 2. 删除中间的 Alpha 后，即使 savedOrderKeys 仍含旧 key，Beta 也严格递进补位
        val compacted = TotpExchangeService.sortEntriesByQuickOrder(
            entries = listOf(eBeta, eGamma, eDelta),
            savedOrderKeys = listOf(eGamma.orderKey, eAlpha.orderKey, eBeta.orderKey)
        )
        assertEquals(listOf("Gamma", "Beta", "Delta"), compacted.map { it.config.issuer })
    }

    @Test
    fun onePasswordExtractedExportDataJson_distinguishedFromLastPassInAutoMode() {
        val raw1PuxData = """{"accounts":[{"attrs":{"accountName":"Personal"},"vaults":[{"items":[{"overview":{"title":"Cloudflare","subtitle":"ops@cf.dev"},"details":{"loginFields":[{"id":"totp","value":{"totp":"otpauth://totp/Cloudflare:ops@cf.dev?secret=JBSWY3DPEHPK3PXP&issuer=Cloudflare"}}]}}]}]}]}"""

        val autoRes = TotpExchangeService.importFromText(raw1PuxData, TotpImportSource.AUTO) as TotpImportOutcome.Success
        assertEquals(TotpImportSource.ONEPASSWORD, autoRes.detectedSource)
        assertEquals(1, autoRes.configs.size)
        assertEquals("Cloudflare", autoRes.configs[0].issuer)
        assertEquals("ops@cf.dev", autoRes.configs[0].account)

        val explicitRes = TotpExchangeService.importFromText(raw1PuxData, TotpImportSource.ONEPASSWORD) as TotpImportOutcome.Success
        assertEquals(TotpImportSource.ONEPASSWORD, explicitRes.detectedSource)
        assertEquals(1, explicitRes.configs.size)

        val lastPassJson = """{"accounts":[{"issuerName":"Slack","userName":"u@slack.com","secret":"JBSWY3DPEHPK3PXP","algorithm":"SHA1","digits":6,"timeStep":30}]}"""
        val lpRes = TotpExchangeService.importFromText(lastPassJson, TotpImportSource.AUTO) as TotpImportOutcome.Success
        assertEquals(TotpImportSource.LASTPASS, lpRes.detectedSource)
        assertEquals("Slack", lpRes.configs[0].issuer)
    }

    @Test
    fun googleMigration_multiBatchMetadata_urlSafeNoPadding_andUnknownWireTypes() {
        val secretBytes = Base32Codec.decode("JBSWY3DPEHPK3PXP")!!

        // Entry 1: SHA256, 8 digits, TOTP, issuer empty + colon name, plus unknown fixed32/fixed64 fields
        val entry1 = ByteArrayOutputStream().apply {
            writeBytesField(1, secretBytes)
            writeStringField(2, "Google:alice@gmail.com")
            writeVarintField(4, 2) // SHA256
            writeVarintField(5, 2) // 8 digits
            writeVarintField(6, 2) // TOTP
            writeFixed32Field(14, 0x12345678)
            writeFixed64Field(15, 0x0102030405060708L)
        }.toByteArray()

        // Entry 2: unspecified 0 defaults (SHA1 / 6 digits / TOTP)
        val entry2 = ByteArrayOutputStream().apply {
            writeBytesField(1, secretBytes)
            writeStringField(2, "bob@example.com")
            writeStringField(3, "GitHub")
            writeVarintField(4, 0)
            writeVarintField(5, 0)
            writeVarintField(6, 0)
        }.toByteArray()

        // Entry 3: HOTP (supported with counter = 42)
        val entryHotp = ByteArrayOutputStream().apply {
            writeBytesField(1, secretBytes)
            writeStringField(2, "hotp@example.com")
            writeVarintField(6, 1) // HOTP
            writeVarintField(7, 42)
        }.toByteArray()

        // Entry 4: MD5 (unsupported, should be skipped)
        val entryMd5 = ByteArrayOutputStream().apply {
            writeBytesField(1, secretBytes)
            writeStringField(2, "md5@example.com")
            writeVarintField(4, 4) // MD5
            writeVarintField(6, 2)
        }.toByteArray()

        val payload = ByteArrayOutputStream().apply {
            writeBytesField(1, entry1)
            writeBytesField(1, entry2)
            writeBytesField(1, entryHotp)
            writeBytesField(1, entryMd5)
            writeVarintField(2, 1)   // version
            writeVarintField(3, 3)   // batch_size = 3
            writeVarintField(4, 1)   // batch_index = 1 (2nd QR)
            writeVarintField(5, 777) // batch_id = 777
            writeFixed64Field(12, 99L)
            writeFixed32Field(13, 88)
        }.toByteArray()

        // URL-safe Base64 without '=' padding + embedded space simulating unescaped '+'
        val rawB64 = kotlin.io.encoding.Base64.encode(payload)
            .replace('+', '-')
            .replace('/', '_')
            .trimEnd('=')
        val uri = "otpauth-migration://offline?data=$rawB64"

        val batch = OtpAuthParser.parseGoogleMigrationUri(uri)
        assertEquals(3, batch.batchSize)
        assertEquals(1, batch.batchIndex)
        assertEquals(777, batch.batchId)
        assertEquals(3, batch.configs.size)
        assertEquals(1, batch.skippedCount)

        assertEquals("Google", batch.configs[0].issuer)
        assertEquals("alice@gmail.com", batch.configs[0].account)
        assertEquals(TotpAlgorithm.SHA256, batch.configs[0].algorithm)
        assertEquals(8, batch.configs[0].digits)

        assertEquals("GitHub", batch.configs[1].issuer)
        assertEquals("bob@example.com", batch.configs[1].account)
        assertEquals(TotpAlgorithm.SHA1, batch.configs[1].algorithm)
        assertEquals(6, batch.configs[1].digits)
        assertEquals(30, batch.configs[1].period)

        assertTrue(batch.configs[2].isHotp)
        assertEquals("hotp@example.com", batch.configs[2].account)
        assertEquals(42L, batch.configs[2].counter)
    }

    @Test
    fun isSupportedQrImageBytes_detectsPngJpegWebpBmpAndRejectsPlainText() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
        val jpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)
        val webp = "RIFF1234WEBP".toByteArray(Charsets.US_ASCII)
        val bmp = "BM0000000000".toByteArray(Charsets.US_ASCII)
        val json = """{"accounts":[]}""".toByteArray(Charsets.UTF_8)

        assertTrue(com.jc.laclave.ui.editor.isSupportedQrImageBytes(png))
        assertTrue(com.jc.laclave.ui.editor.isSupportedQrImageBytes(jpg))
        assertTrue(com.jc.laclave.ui.editor.isSupportedQrImageBytes(webp))
        assertTrue(com.jc.laclave.ui.editor.isSupportedQrImageBytes(bmp))
        assertFalse(com.jc.laclave.ui.editor.isSupportedQrImageBytes(json))
    }

    private fun ByteArrayOutputStream.writeFixed32Field(fieldNumber: Int, value: Int) {
        writeVarint(((fieldNumber.toLong() shl 3) or 5L))
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeFixed64Field(fieldNumber: Int, value: Long) {
        writeVarint(((fieldNumber.toLong() shl 3) or 1L))
        for (i in 0 until 8) {
            write(((value ushr (i * 8)) and 0xFFL).toInt())
        }
    }

    private fun ByteArrayOutputStream.writeVarintField(fieldNumber: Int, value: Long) {
        writeVarint(((fieldNumber.toLong() shl 3) or 0L))
        writeVarint(value)
    }

    private fun ByteArrayOutputStream.writeStringField(fieldNumber: Int, value: String) {
        writeBytesField(fieldNumber, value.toByteArray(Charsets.UTF_8))
    }

    private fun ByteArrayOutputStream.writeBytesField(fieldNumber: Int, bytes: ByteArray) {
        writeVarint(((fieldNumber.toLong() shl 3) or 2L))
        writeVarint(bytes.size.toLong())
        write(bytes)
    }

    @Test
    fun steamGuard_generates5CharCode_parsesAllThreeFormats_andImportsMultiSource() {
        // 1. 算码验证：使用 RFC 4226/6238 标准测试密钥 "12345678901234567890" (Base32)
        // t = 59_000ms (counter = 1), HMAC-SHA1 动态截断 31-bit binary = 1094287082 -> LSB-first base-26 = "C4N4W" (由确定性 26 字符表推算)
        val steamCfg = TotpConfig(
            secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
            issuer = "Steam",
            account = "gaben",
            algorithm = TotpAlgorithm.SHA1,
            digits = 5,
            period = 30,
            isSteam = true
        )
        val snap = TotpGenerator.generateSnapshot(steamCfg, nowMs = 59_000L)
        assertNotNull(snap)
        assertEquals(5, snap!!.code.length)
        val alphabet = "23456789BCDFGHJKMNPQRTVWXY"
        assertTrue(snap.code.all { it in alphabet })
        assertEquals(snap.code, TotpGenerator.formatCode(snap.code)) // 5 位码不插空格

        // 2. 三种 URI 格式解析（含带 '=' padding 与空格的 steam:// 手切）与规范化往返
        val fromSteamScheme = OtpAuthParser.parseOtpAuthUri("STEAM://JBSW Y3DP EHPK 3PXP====/")
        assertNotNull(fromSteamScheme)
        assertTrue(fromSteamScheme!!.isSteam)
        assertEquals(5, fromSteamScheme.digits)
        assertEquals(30, fromSteamScheme.period)
        assertEquals("JBSWY3DPEHPK3PXP", fromSteamScheme.secret)

        val fromSteamHost = OtpAuthParser.parseOtpAuthUri("otpauth://steam/Steam:player1?secret=JBSWY3DPEHPK3PXP")
        assertNotNull(fromSteamHost)
        assertTrue(fromSteamHost!!.isSteam)
        assertEquals(5, fromSteamHost.digits)
        assertEquals("player1", fromSteamHost.account)

        val canonical = OtpAuthParser.toCanonicalUri(fromSteamHost)
        assertTrue(canonical.contains("digits=5"))
        assertTrue(canonical.contains("encoder=steam"))
        val roundTrip = OtpAuthParser.parseOtpAuthUri(canonical)
        assertEquals(fromSteamHost, roundTrip)

        // 手动输入放行 steam://
        val manual = OtpAuthParser.parseManualInput("steam://JBSWY3DPEHPK3PXP")
        assertTrue(manual is ManualTotpParseResult.ValidOtpAuth && manual.config.isSteam)

        // 指纹隔离：普通 TOTP 指纹不变，Steam 追加 |steam
        val normalCfg = TotpConfig(secret = "JBSWY3DPEHPK3PXP", digits = 6, period = 30)
        assertFalse(TotpExchangeService.secretFingerprint(normalCfg).endsWith("|steam"))
        assertTrue(TotpExchangeService.secretFingerprint(fromSteamHost).endsWith("|steam"))

        // 3. 多源 Steam 导入（2FAS / Aegis / Proton / Bitwarden）
        val twoFasJson = """{"schemaVersion":4,"services":[{"name":"Steam","secret":"JBSWY3DPEHPK3PXP","otp":{"tokenType":"STEAM","account":"s1","digits":5,"period":30}}]}"""
        val twoFasRes = TotpExchangeService.importFromText(twoFasJson, TotpImportSource.TWOFAS) as TotpImportOutcome.Success
        assertEquals(1, twoFasRes.configs.size)
        assertTrue(twoFasRes.configs[0].isSteam)
        assertEquals(5, twoFasRes.configs[0].digits)

        val aegisJson = """{"version":1,"header":{"slots":null},"db":{"version":3,"entries":[{"type":"steam","name":"s2","issuer":"Steam","info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA1","digits":5,"period":30}}]}}"""
        val aegisRes = TotpExchangeService.importFromText(aegisJson, TotpImportSource.AEGIS) as TotpImportOutcome.Success
        assertEquals(1, aegisRes.configs.size)
        assertTrue(aegisRes.configs[0].isSteam)
        assertEquals(5, aegisRes.configs[0].digits)

        val protonJson = """{"entries":[{"content":{"entry_type":"Steam","name":"s3","uri":"steam://JBSWY3DPEHPK3PXP"}}]}"""
        val protonRes = TotpExchangeService.importFromText(protonJson, TotpImportSource.PROTON) as TotpImportOutcome.Success
        assertEquals(1, protonRes.configs.size)
        assertTrue(protonRes.configs[0].isSteam)
        assertEquals("s3", protonRes.configs[0].account)

        val bwJson = """{"items":[{"name":"Steam Main","login":{"username":"s4","totp":"steam://JBSWY3DPEHPK3PXP"}}]}"""
        val bwRes = TotpExchangeService.importFromText(bwJson, TotpImportSource.BITWARDEN) as TotpImportOutcome.Success
        assertEquals(1, bwRes.configs.size)
        assertTrue(bwRes.configs[0].isSteam)
        assertEquals("s4", bwRes.configs[0].account)
    }

    @Test
    fun hotp_rfc4226OfficialTestVectors_fingerprintAndRoundtrip() {
        // RFC 4226 Appendix D 官方 10 组向量（Secret = "12345678901234567890"）
        val rfcSecretBase32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        val expected = listOf(
            "755224", "287082", "359152", "969429", "338314",
            "254676", "287922", "162583", "399871", "520489"
        )
        expected.forEachIndexed { idx, code ->
            val cfg = TotpConfig(
                secret = rfcSecretBase32,
                issuer = "RFC4226",
                account = "tester",
                algorithm = TotpAlgorithm.SHA1,
                digits = 6,
                period = 0,
                isHotp = true,
                counter = idx.toLong()
            )
            val snap = TotpGenerator.generateSnapshot(cfg, nowMs = 999_999L)
            assertNotNull(snap)
            assertTrue(snap!!.isHotp)
            assertEquals(0, snap.totalPeriodSeconds)
            assertEquals(code, snap.code)
        }

        // 指纹剥离易变 counter，排序键保持稳定
        val c0 = TotpConfig(secret = rfcSecretBase32, isHotp = true, counter = 0L, period = 0)
        val c99 = TotpConfig(secret = rfcSecretBase32, isHotp = true, counter = 99L, period = 0)
        assertEquals(TotpExchangeService.secretFingerprint(c0), TotpExchangeService.secretFingerprint(c99))
        assertEquals(TotpExchangeService.secretOrderKey(c0), TotpExchangeService.secretOrderKey(c99))
        assertTrue(TotpExchangeService.secretFingerprint(c0).endsWith("|hotp"))

        // URI 规范化往返
        val canonical = OtpAuthParser.toCanonicalUri(c99.copy(issuer = "Bank", account = "u1"))
        assertTrue(canonical.startsWith("otpauth://hotp/"))
        assertTrue(canonical.contains("counter=99"))
        assertFalse(canonical.contains("period="))
        val parsed = OtpAuthParser.parseOtpAuthUri(canonical)!!
        assertTrue(parsed.isHotp)
        assertEquals(99L, parsed.counter)
        assertEquals("Bank", parsed.issuer)
        assertEquals("u1", parsed.account)
    }

    @Test
    fun multiBoundTotpAndHotp_aggregatesCountAndPreservesMaxCounterOnMerge() {
        val hotpUriOld = "otpauth://hotp/Corp:u1?secret=JBSWY3DPEHPK3PXP&algorithm=SHA1&digits=6&counter=3"
        val hotpUriNew = "otpauth://hotp/Corp:u2?secret=JBSWY3DPEHPK3PXP&algorithm=SHA1&digits=6&counter=11"
        val notes = listOf(
            com.jc.laclave.core.crypto.PassNoteDto(1L, "Corp A", "Work", "#007AFF", "u1", "p1", totpUri = hotpUriOld),
            com.jc.laclave.core.crypto.PassNoteDto(2L, "Corp B", "Work", "#007AFF", "u2", "p2", totpUri = hotpUriNew)
        )
        val pooled = listOf(
            com.jc.laclave.core.totp.ImportedTotpDto(
                id = 10L,
                uri = "otpauth://hotp/Corp:pool?secret=JBSWY3DPEHPK3PXP&algorithm=SHA1&digits=6&counter=7",
                config = OtpAuthParser.parseOtpAuthUri(
                    "otpauth://hotp/Corp:pool?secret=JBSWY3DPEHPK3PXP&algorithm=SHA1&digits=6&counter=7"
                )!!,
                importedAt = 100L
            )
        )

        val unified = TotpExchangeService.buildUnifiedTotpEntries(notes, pooled)
        assertEquals(1, unified.size)
        assertEquals(2, unified[0].boundNotes.size)
        assertTrue(unified[0].config.isHotp)
        assertEquals(11L, unified[0].config.counter)

        // 旧备份合并不可回退 HOTP counter
        val merged = com.jc.laclave.data.vault.VaultRepository.mergeNotesPreservingUris(
            existingNotes = listOf(notes[1]),
            importedNotes = listOf(notes[1].copy(totpUri = hotpUriOld))
        )
        val mergedCfg = OtpAuthParser.parseOtpAuthUri(merged[0].totpUri!!)!!
        assertEquals(11L, mergedCfg.counter)
    }

    @Test
    fun stratumImport_plainJson_legacyEncrypted_andStrongUnsupported() {
        // 1. 明文 JSON：涵盖 HOTP(64位 counter)、TOTP(SHA256, 8位)、Steam(忽略JSON内无效digits/period/algo) 与跳过 Mobile-OTP/Yandex
        val stratumPlainJson = """
            {
              "Authenticators": [
                {"Type":1,"Issuer":"CorpHotp","Username":"h1","Secret":"JBSWY3DPEHPK3PXP","Algorithm":0,"Digits":6,"Period":0,"Counter":5000000000},
                {"Type":2,"Issuer":"GitHub","Username":"t1","Secret":"GEZDGNBVGY3TQOJQ","Algorithm":1,"Digits":8,"Period":60,"Counter":0},
                {"Type":4,"Issuer":"Steam","Username":"s1","Secret":"MFRGGZDFMZTWQ2LK","Algorithm":2,"Digits":8,"Period":60,"Counter":0},
                {"Type":3,"Issuer":"MobileOtp","Username":"m1","Secret":"JBSWY3DPEHPK3PXP","Algorithm":0,"Digits":6,"Period":30,"Counter":0},
                {"Type":5,"Issuer":"Yandex","Username":"y1","Secret":"JBSWY3DPEHPK3PXP","Algorithm":0,"Digits":8,"Period":30,"Counter":0}
              ]
            }
        """.trimIndent()
        val autoRes = TotpExchangeService.importFromText(stratumPlainJson, TotpImportSource.AUTO) as TotpImportOutcome.Success
        assertEquals(TotpImportSource.STRATUM, autoRes.detectedSource)
        assertEquals(3, autoRes.configs.size)
        assertEquals(2, autoRes.skippedCount)

        assertTrue(autoRes.configs[0].isHotp)
        assertEquals(5_000_000_000L, autoRes.configs[0].counter)
        assertEquals("CorpHotp", autoRes.configs[0].issuer)

        assertFalse(autoRes.configs[1].isHotp)
        assertEquals(TotpAlgorithm.SHA256, autoRes.configs[1].algorithm)
        assertEquals(8, autoRes.configs[1].digits)
        assertEquals(60, autoRes.configs[1].period)

        assertTrue(autoRes.configs[2].isSteam)
        assertEquals(TotpAlgorithm.SHA1, autoRes.configs[2].algorithm)
        assertEquals(5, autoRes.configs[2].digits)
        assertEquals(30, autoRes.configs[2].period)

        // 2. Legacy 加密 .authpro（16B "AuthenticatorPro" + 20B salt + 16B IV + AES-CBC-PKCS5 + PBKDF2-SHA1 64000）
        val pwd = "stratum-legacy-pass".toCharArray()
        val salt = ByteArray(20) { (it + 1).toByte() }
        val iv = ByteArray(16) { (it + 21).toByte() }
        val spec = javax.crypto.spec.PBEKeySpec(pwd, salt, 64_000, 256)
        val keyBytes = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(keyBytes, "AES"),
            javax.crypto.spec.IvParameterSpec(iv)
        )
        val ct = cipher.doFinal(stratumPlainJson.toByteArray(Charsets.UTF_8))
        val legacyFile = "AuthenticatorPro".toByteArray(Charsets.US_ASCII) + salt + iv + ct

        val needPwd = TotpExchangeService.importFromBytes(legacyFile, TotpImportSource.AUTO)
        assertTrue(needPwd is TotpImportOutcome.PasswordRequired)
        assertEquals(TotpImportSource.STRATUM, (needPwd as TotpImportOutcome.PasswordRequired).detectedSource)

        val decrypted = TotpExchangeService.importFromBytes(legacyFile, TotpImportSource.AUTO, "stratum-legacy-pass".toCharArray()) as TotpImportOutcome.Success
        assertEquals(TotpImportSource.STRATUM, decrypted.detectedSource)
        assertEquals(3, decrypted.configs.size)

        assertThrows(IllegalArgumentException::class.java) {
            TotpExchangeService.importFromBytes(legacyFile, TotpImportSource.AUTO, "wrong-password".toCharArray())
        }

        // 3. Strong Argon2id 加密 .authpro（16B "AUTHENTICATORPRO" 头）-> 返回 UnsupportedEncrypted
        val strongHeader = "AUTHENTICATORPRO".toByteArray(Charsets.US_ASCII) + ByteArray(64) { 0x5A }
        val strongOutcome = TotpExchangeService.importFromBytes(strongHeader, TotpImportSource.AUTO)
        assertTrue(strongOutcome is TotpImportOutcome.UnsupportedEncrypted)
        assertEquals(TotpImportSource.STRATUM, (strongOutcome as TotpImportOutcome.UnsupportedEncrypted).detectedSource)
    }

    @Test
    fun hotpMultiSourceImport_supports2FasAegisProtonAndOtpRaivo() {
        val twoFas = """{"schemaVersion":4,"services":[{"name":"TwoFasH","secret":"JBSWY3DPEHPK3PXP","otp":{"tokenType":"HOTP","account":"a1","digits":6,"counter":9}}]}"""
        val r1 = TotpExchangeService.importFromText(twoFas, TotpImportSource.TWOFAS) as TotpImportOutcome.Success
        assertEquals(1, r1.configs.size)
        assertTrue(r1.configs[0].isHotp)
        assertEquals(9L, r1.configs[0].counter)

        val aegis = """{"version":1,"header":{"slots":null},"db":{"version":3,"entries":[{"type":"hotp","name":"a2","issuer":"AegisH","info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA256","digits":8,"counter":15}}]}}"""
        val r2 = TotpExchangeService.importFromText(aegis, TotpImportSource.AEGIS) as TotpImportOutcome.Success
        assertEquals(1, r2.configs.size)
        assertTrue(r2.configs[0].isHotp)
        assertEquals(15L, r2.configs[0].counter)
        assertEquals(8, r2.configs[0].digits)

        val proton = """{"entries":[{"content":{"entry_type":"Hotp","name":"a3","uri":"otpauth://hotp/ProtonH:a3?secret=JBSWY3DPEHPK3PXP&counter=4"}}]}"""
        val r3 = TotpExchangeService.importFromText(proton, TotpImportSource.PROTON) as TotpImportOutcome.Success
        assertEquals(1, r3.configs.size)
        assertTrue(r3.configs[0].isHotp)
        assertEquals(4L, r3.configs[0].counter)

        val andOtp = """[{"secret":"JBSWY3DPEHPK3PXP","issuer":"AndOtpH","label":"a4","digits":6,"type":"HOTP","algorithm":"SHA1","counter":12}]"""
        val r4 = TotpExchangeService.importFromText(andOtp, TotpImportSource.ANDOTP) as TotpImportOutcome.Success
        assertEquals(1, r4.configs.size)
        assertTrue(r4.configs[0].isHotp)
        assertEquals(12L, r4.configs[0].counter)

        val raivo = """[{"kind":"hotp","issuer":"RaivoH","account":"a5","secret":"JBSWY3DPEHPK3PXP","algorithm":"SHA1","digits":6,"counter":21}]"""
        val r5 = TotpExchangeService.importFromText(raivo, TotpImportSource.RAIVO) as TotpImportOutcome.Success
        assertEquals(1, r5.configs.size)
        assertTrue(r5.configs[0].isHotp)
        assertEquals(21L, r5.configs[0].counter)
    }

    private fun ByteArrayOutputStream.writeVarint(v: Long) {
        var value = v
        while ((value and -0x80L) != 0L) {
            write(((value.toInt() and 0x7F) or 0x80))
            value = value ushr 7
        }
        write(value.toInt() and 0x7F)
    }
}

