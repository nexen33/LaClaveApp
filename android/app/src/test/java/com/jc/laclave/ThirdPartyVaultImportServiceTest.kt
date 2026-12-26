package com.jc.laclave

import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.parser.ThirdPartyVaultImportOutcome
import com.jc.laclave.data.parser.ThirdPartyVaultImportService
import com.jc.laclave.data.parser.ThirdPartyVaultSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThirdPartyVaultImportServiceTest {

    @Test
    fun csv_rfc4180_preservesPasswordSpaces_bom_multilineNotes_andEscapedQuotes() {
        val csv = "\uFEFFname,url,username,password,note\r\n" +
            "\"GitHub, Inc.\",https://github.com/login,dev@gh.io,\"  pass\"\"word  \",\"line 1, comma\nline 2\"\r\n"
        val res = ThirdPartyVaultImportService.parseTextAndPrepare(csv, emptyList()) as ThirdPartyVaultImportOutcome.Success

        assertEquals(ThirdPartyVaultSource.CHROMIUM, res.detectedSource)
        assertEquals(1, res.newNotes.size)
        val note = res.newNotes[0]
        assertEquals("GitHub, Inc.", note.title)
        assertEquals("dev@gh.io", note.account)
        assertEquals("  pass\"word  ", note.password)
        assertEquals("line 1, comma\nline 2", note.extra)
        assertEquals(listOf("https://github.com"), note.uris)
    }

    @Test
    fun csv_appleAndFirefox_extractsTotp_filtersInternalSyncRow_andHostFallbackTitle() {
        val appleCsv = "Title,URL,Username,Password,Notes,OTPAuth\n" +
            "iCloud,https://icloud.com,me@icloud.com,AppPwd!1,Main,otpauth://totp/Apple:me@icloud.com?secret=JBSWY3DPEHPK3PXP&issuer=Apple\n"
        val appleRes = ThirdPartyVaultImportService.parseTextAndPrepare(appleCsv, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.APPLE, appleRes.detectedSource)
        assertEquals(1, appleRes.totpCount)
        assertNotNull(appleRes.newNotes[0].totpUri)

        val ffCsv = "\"url\",\"username\",\"password\",\"httpRealm\",\"formActionOrigin\",\"guid\",\"timeCreated\",\"timeLastUsed\",\"timePasswordChanged\"\n" +
            "\"chrome://FirefoxAccounts\",\"sync\",\"token\",\"\",\"\",\"g1\",\"1\",\"2\",\"3\"\n" +
            "\"https://sub.example.com/signin\",\"alice\",\"FfPwd!9\",\"\",\"https://sub.example.com\",\"g2\",\"1\",\"2\",\"3\"\n"
        val ffRes = ThirdPartyVaultImportService.parseTextAndPrepare(ffCsv, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.FIREFOX, ffRes.detectedSource)
        assertEquals(1, ffRes.newNotes.size)
        assertEquals(1, ffRes.skippedNonLoginCount)
        assertEquals("sub.example.com", ffRes.newNotes[0].title)
    }

    @Test
    fun json_bitwarden_folders_multiUri_bareBase32Totp_skipsNonLogin_andBlocksEncrypted() {
        val bwJson = """
            {
              "encrypted": false,
              "folders": [{"id": "f1", "name": "工作"}],
              "items": [
                {
                  "type": 1,
                  "name": "Stripe",
                  "folderId": "f1",
                  "notes": "Billing",
                  "fields": [{"name": "Org", "value": "Acme", "type": 0}],
                  "login": {
                    "username": "ops@acme.io",
                    "password": "Stripe#1",
                    "totp": "JBSWY3DPEHPK3PXP",
                    "uris": [{"uri": "https://dashboard.stripe.com"}, {"uri": "androidapp://com.stripe.app"}]
                  }
                },
                {"type": 3, "name": "Visa Card", "card": {"number": "4111"}}
              ]
            }
        """.trimIndent()
        val res = ThirdPartyVaultImportService.parseTextAndPrepare(bwJson, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.BITWARDEN, res.detectedSource)
        assertEquals(1, res.newNotes.size)
        assertEquals(1, res.skippedNonLoginCount)
        assertEquals("工作", res.newNotes[0].category)
        assertEquals(listOf("https://dashboard.stripe.com", "androidapp://com.stripe.app"), res.newNotes[0].uris)
        assertTrue(res.newNotes[0].totpUri?.contains("JBSWY3DPEHPK3PXP") == true)
        assertTrue(res.newNotes[0].extra?.contains("Org: Acme") == true)

        val encJson = """{"encrypted": true, "items": []}"""
        val encRes = ThirdPartyVaultImportService.parseTextAndPrepare(encJson, emptyList())
        assertTrue(encRes is ThirdPartyVaultImportOutcome.UnsupportedEncrypted)
    }

    @Test
    fun zip_1puxAndProtonPass_skipsTrashedAndBinaryAttachments() {
        val onePuxData = """
            {
              "accounts": [{
                "vaults": [{
                  "attrs": {"name": "Personal"},
                  "items": [
                    {
                      "categoryUuid": "001",
                      "trashed": false,
                      "overview": {"title": "Vercel", "urls": [{"url": "https://vercel.com"}], "tags": ["云服务"]},
                      "details": {
                        "loginFields": [
                          {"designation": "username", "value": "dev@v.co"},
                          {"designation": "password", "value": "Vp#123"}
                        ],
                        "sections": [{"fields": [{"title": "OTP", "value": {"totp": "otpauth://totp/Vercel:dev@v.co?secret=JBSWY3DPEHPK3PXP&issuer=Vercel"}}]}]
                      }
                    },
                    {"categoryUuid": "001", "trashed": true, "overview": {"title": "Deleted"}}
                  ]
                }]
              }]
            }
        """.trimIndent()
        val onePuxZip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("files/large_attachment.bin"))
                zos.write(ByteArray(1024) { 1 })
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("export.data"))
                zos.write(onePuxData.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()

        val res1p = ThirdPartyVaultImportService.parseAndPrepare(onePuxZip, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.ONEPASSWORD, res1p.detectedSource)
        assertEquals(1, res1p.newNotes.size)
        assertEquals(1, res1p.skippedNonLoginCount)
        assertEquals("云服务", res1p.newNotes[0].category)
        assertNotNull(res1p.newNotes[0].totpUri)

        val protonData = """
            {
              "vaults": {
                "v1": {
                  "name": "主库",
                  "items": [
                    {
                      "state": 1,
                      "data": {
                        "type": "login",
                        "metadata": {"name": "Linear", "note": "Work"},
                        "content": {"itemEmail": "me@lin.app", "password": "Lin!9", "urls": ["https://linear.app"], "totpUri": "otpauth://totp/Linear:me@lin.app?secret=GEZDGNBVGY3TQOJQ&issuer=Linear"}
                      }
                    },
                    {"state": 2, "data": {"type": "login", "metadata": {"name": "Trashed"}, "content": {"itemEmail": "x", "password": "y"}}}
                  ]
                }
              }
            }
        """.trimIndent()
        val protonZip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("Proton Pass/data.json"))
                zos.write(protonData.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()

        val resProton = ThirdPartyVaultImportService.parseAndPrepare(protonZip, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.PROTON_PASS, resProton.detectedSource)
        assertEquals(1, resProton.newNotes.size)
        assertEquals(1, resProton.skippedNonLoginCount)
        assertEquals("主库", resProton.newNotes[0].category)
        assertNotNull(resProton.newNotes[0].totpUri)
    }

    @Test
    fun xml_skipsHistoryAndRecycleBin_andRejectsDoctypeXxe() {
        val xml = """
            <KeePassFile>
              <Meta><RecycleBinUUID>RECYCLE-UUID-1</RecycleBinUUID></Meta>
              <Root>
                <Group>
                  <UUID>ROOT-UUID</UUID>
                  <Name>Root</Name>
                  <Group>
                    <UUID>WORK-UUID</UUID>
                    <Name>办公</Name>
                    <Entry>
                      <String><Key>Title</Key><Value>GitLab</Value></String>
                      <String><Key>UserName</Key><Value>ops</Value></String>
                      <String><Key>Password</Key><Value>NewPass!2</Value></String>
                      <String><Key>URL</Key><Value>https://gitlab.com</Value></String>
                      <String><Key>otp</Key><Value>otpauth://totp/GitLab:ops?secret=JBSWY3DPEHPK3PXP&amp;issuer=GitLab</Value></String>
                      <History>
                        <Entry>
                          <String><Key>Title</Key><Value>GitLab</Value></String>
                          <String><Key>Password</Key><Value>OldPass!1</Value></String>
                        </Entry>
                      </History>
                    </Entry>
                  </Group>
                  <Group>
                    <UUID>RECYCLE-UUID-1</UUID>
                    <Name>Recycle Bin</Name>
                    <Entry>
                      <String><Key>Title</Key><Value>DeletedItem</Value></String>
                      <String><Key>Password</Key><Value>Dead</Value></String>
                    </Entry>
                  </Group>
                </Group>
              </Root>
            </KeePassFile>
        """.trimIndent()
        val res = ThirdPartyVaultImportService.parseTextAndPrepare(xml, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.KEEPASS, res.detectedSource)
        assertEquals(1, res.newNotes.size)
        assertEquals(1, res.skippedNonLoginCount)
        assertEquals("GitLab", res.newNotes[0].title)
        assertEquals("NewPass!2", res.newNotes[0].password)
        assertEquals("办公", res.newNotes[0].category)
        assertNotNull(res.newNotes[0].totpUri)

        val xxeXml = """<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><KeePassFile></KeePassFile>"""
        assertThrows(IllegalArgumentException::class.java) {
            ThirdPartyVaultImportService.parseTextAndPrepare(xxeXml, emptyList())
        }
    }

    @Test
    fun dedup_enrichesMissingFieldsNonDestructively_andKeepsBothOnDifferentPassword() {
        val existing = listOf(
            PassNoteDto(
                id = 100L,
                title = "Notion",
                category = "效率",
                color = "#007AFF",
                account = "me@notion.so",
                password = "SamePassword!",
                uris = emptyList(),
                totpUri = null
            )
        )
        val csv = "Title,URL,Username,Password,Notes,OTPAuth\n" +
            "Notion,https://notion.so,me@notion.so,SamePassword!,补全备注,JBSWY3DPEHPK3PXP\n" +
            "Notion,https://notion.so,me@notion.so,DifferentPassword!,新密码不覆盖,\n"
        val res = ThirdPartyVaultImportService.parseTextAndPrepare(csv, existing) as ThirdPartyVaultImportOutcome.Success

        // 第一条同账密触发非破坏性补全，第二条不同密码保留双份不静默覆盖
        assertEquals(1, res.enrichedNotes.size)
        assertEquals(100L, res.enrichedNotes[0].id)
        assertEquals(listOf("https://notion.so"), res.enrichedNotes[0].uris)
        assertNotNull(res.enrichedNotes[0].totpUri)
        assertEquals("补全备注", res.enrichedNotes[0].extra)

        assertEquals(1, res.newNotes.size)
        assertEquals("DifferentPassword!", res.newNotes[0].password)
        assertTrue(res.newNotes[0].id > 100L)
    }

    @Test
    fun utf16Bom_localizedChineseCsv_andSizeLimitRejected() {
        val zhCsv = "标题;网址;账号;密码;分类\n示例站点;https://demo.cn;u1;Pwd@1;个人\n"
        val utf16Bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + zhCsv.toByteArray(Charset.forName("UTF-16LE"))
        val res = ThirdPartyVaultImportService.parseAndPrepare(utf16Bytes, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(1, res.newNotes.size)
        assertEquals("示例站点", res.newNotes[0].title)
        assertEquals("个人", res.newNotes[0].category)

        val oversized = ByteArray(ThirdPartyVaultImportService.MAX_IMPORT_BYTES + 1) { 'a'.code.toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            ThirdPartyVaultImportService.parseAndPrepare(oversized, emptyList())
        }
    }

    @Test
    fun bitwardenJson_importsFido2Passkeys_linkedAndStandalone_andSanitizesForUi() {
        val ecKey = java.security.KeyPairGenerator.getInstance("EC").apply {
            initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        }.generateKeyPair().private.encoded
        val ecB64Url = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(ecKey)

        val rsaKey = java.security.KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048)
        }.generateKeyPair().private.encoded
        val rsaB64Url = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(rsaKey)

        val bwJson = """
            {
              "encrypted": false,
              "folders": [{"id": "f1", "name": "开发"}],
              "items": [
                {
                  "type": 1,
                  "folderId": "f1",
                  "name": "GitHub",
                  "login": {
                    "username": "octocat",
                    "password": "SecretPassword!",
                    "uris": [{"uri": "https://github.com"}],
                    "fido2Credentials": [
                      {
                        "credentialId": "a1b2c3d4-e5f6-4a7b-8c9d-0123456789ab",
                        "keyType": "public-key",
                        "keyAlgorithm": "ECDSA",
                        "keyCurve": "P-256",
                        "keyValue": "$ecB64Url",
                        "rpId": "github.com",
                        "rpName": "GitHub",
                        "userHandle": "dXNlci1naA",
                        "userName": "octocat",
                        "userDisplayName": "Octocat",
                        "counter": "4",
                        "creationDate": "2026-01-15T08:30:00.000Z"
                      }
                    ]
                  }
                },
                {
                  "type": 1,
                  "name": "",
                  "login": {
                    "username": "",
                    "password": "",
                    "fido2Credentials": [
                      {
                        "credentialId": "cnNhLWNyZWQtMQ",
                        "keyValue": "$rsaB64Url",
                        "rpId": "corp.example",
                        "rpName": "Corp",
                        "userHandle": "Y29ycC11c2Vy",
                        "userName": "rsa@corp.example",
                        "counter": "0"
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val res = ThirdPartyVaultImportService.parseTextAndPrepare(bwJson, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.BITWARDEN, res.detectedSource)
        assertEquals(1, res.newNotes.size)
        assertEquals(2, res.passkeyCount)
        assertEquals(2, res.passkeys.size)
        assertEquals(3, res.totalActionableCount)

        val ghPk = res.passkeys.first { it.record.rpId == "github.com" }
        assertEquals(res.newNotes[0].id, ghPk.ownerNoteId)
        assertEquals(com.jc.laclave.core.passkey.PasskeyCryptoEngine.COSE_ALG_ES256, ghPk.record.algorithm)
        assertEquals(4L, ghPk.record.signCount)
        assertTrue(ghPk.record.createdAt > 0L)

        val corpPk = res.passkeys.first { it.record.rpId == "corp.example" }
        assertEquals(null, corpPk.ownerNoteId)
        assertEquals(com.jc.laclave.core.passkey.PasskeyCryptoEngine.COSE_ALG_RS256, corpPk.record.algorithm)

        // 脱敏副本必须完全剥离明文账密与私钥，但保留 newCount/enrichedCount/passkeyCount
        val uiCopy = res.sanitizedForUi()
        assertTrue(uiCopy.newNotes.isEmpty())
        assertTrue(uiCopy.enrichedNotes.isEmpty())
        assertTrue(uiCopy.passkeys.isEmpty())
        assertEquals(1, uiCopy.newCount)
        assertEquals(2, uiCopy.passkeyCount)
        assertEquals(3, uiCopy.totalActionableCount)
        assertTrue(uiCopy.previewItems.any { it.title == "GitHub" && it.hasPasskey })
        assertTrue(uiCopy.previewItems.any { it.title == "corp.example" && it.hasPasskey })
    }

    @Test
    fun keepassXml_importsKpexPasskeyPem_andBindsOwner() {
        val ecKey = java.security.KeyPairGenerator.getInstance("EC").apply {
            initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        }.generateKeyPair().private.encoded
        val pem = "-----BEGIN PRIVATE KEY-----\n" +
            java.util.Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(ecKey) +
            "\n-----END PRIVATE KEY-----"
        val xml = """
            <KeePassFile>
              <Root>
                <Group>
                  <Name>Root</Name>
                  <Group>
                    <Name>安全</Name>
                    <Entry>
                      <String><Key>Title</Key><Value>PasskeySite</Value></String>
                      <String><Key>UserName</Key><Value>alice@site.dev</Value></String>
                      <String><Key>Password</Key><Value>Pwd#123</Value></String>
                      <String><Key>URL</Key><Value>https://site.dev</Value></String>
                      <String><Key>KPEX_PASSKEY_CREDENTIAL_ID</Key><Value>a3BleC1jcmVkLTE</Value></String>
                      <String><Key>KPEX_PASSKEY_PRIVATE_KEY_PEM</Key><Value>$pem</Value></String>
                      <String><Key>KPEX_PASSKEY_RELYING_PARTY</Key><Value>site.dev</Value></String>
                      <String><Key>KPEX_PASSKEY_USER_HANDLE</Key><Value>dXNlci1hbGljZQ</Value></String>
                      <String><Key>KPEX_PASSKEY_USERNAME</Key><Value>alice@site.dev</Value></String>
                    </Entry>
                  </Group>
                </Group>
              </Root>
            </KeePassFile>
        """.trimIndent()

        val res = ThirdPartyVaultImportService.parseTextAndPrepare(xml, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.KEEPASS, res.detectedSource)
        assertEquals(1, res.newNotes.size)
        assertEquals(1, res.passkeyCount)
        assertEquals(res.newNotes[0].id, res.passkeys[0].ownerNoteId)
        assertEquals("site.dev", res.passkeys[0].record.rpId)
        assertEquals("a3BleC1jcmVkLTE", res.passkeys[0].record.credentialId)
    }

    @Test
    fun fidoCxfJson_importsHybridAndPasskeyOnlyItems_withPkcs8AndJwkAndDedup() {
        val ecKeyPair = java.security.KeyPairGenerator.getInstance("EC").apply {
            initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val ecPriv = ecKeyPair.private as java.security.interfaces.ECPrivateKey
        val dBytes = ecPriv.s.toByteArray().let { raw ->
            if (raw.size == 33 && raw[0] == 0.toByte()) raw.copyOfRange(1, 33) else raw
        }
        val dB64Url = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(dBytes)

        val pkcs8B64 = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(ecPriv.encoded)
        val cxfJson = """
            {
              "header": {"version": {"major": 0, "minor": 1}, "exporter": "TestExporter"},
              "accounts": [
                {
                  "collections": [{"id": "col1", "title": "工作"}],
                  "items": [
                    {
                      "title": "HybridApp",
                      "collections": ["col1"],
                      "scope": {"urls": ["https://hybrid.example"]},
                      "credentials": [
                        {"type": "basic-auth", "username": {"value": "bob"}, "password": {"value": "Pass123!"}},
                        {"type": "totp", "secret": "JBSWY3DPEHPK3PXP", "digits": 6, "period": 30},
                        {
                          "type": "passkey",
                          "credentialId": "Y3hmLWNyZWQtMQ",
                          "rpId": "hybrid.example",
                          "userName": "bob",
                          "userHandle": "Ym9iLWlk",
                          "key": "$pkcs8B64"
                        }
                      ]
                    },
                    {
                      "title": "PasskeyOnlySite",
                      "credentials": [
                        {
                          "type": "passkey",
                          "credentialId": "Y3hmLWp3ay0y",
                          "rpId": "jwk.example",
                          "userName": "jwk@example.com",
                          "userHandle": "andrLWlk",
                          "key": {"kty": "EC", "crv": "P-256", "d": "$dB64Url"}
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val res = ThirdPartyVaultImportService.parseTextAndPrepare(
            rawText = cxfJson,
            existingNotes = emptyList(),
            existingPasskeyIds = setOf("Y3hmLWNyZWQtMQ")
        ) as ThirdPartyVaultImportOutcome.Success
        assertEquals(ThirdPartyVaultSource.FIDO_CXF, res.detectedSource)
        assertEquals(1, res.newNotes.size)
        assertEquals("工作", res.newNotes[0].category)
        assertNotNull(res.newNotes[0].totpUri)
        // 第一条 Passkey 因已在 existingPasskeyIds 中被去重，第二条 JWK 纯 Passkey 独立导入成功
        assertEquals(1, res.duplicateCount)
        assertEquals(1, res.passkeyCount)
        assertEquals("Y3hmLWp3ay0y", res.passkeys[0].record.credentialId)
        assertEquals(null, res.passkeys[0].ownerNoteId)
        assertEquals(com.jc.laclave.core.passkey.PasskeyCryptoEngine.COSE_ALG_ES256, res.passkeys[0].record.algorithm)
    }

    @Test
    fun bitwardenB64Prefix_malformedUuid_utf8UserHandle_7DigitTimestamp_andAlgGuards() {
        val ecKey = java.security.KeyPairGenerator.getInstance("EC").apply {
            initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        }.generateKeyPair().private.encoded
        val ecB64Url = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(ecKey)
        val rsaKey = java.security.KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048)
        }.generateKeyPair().private.encoded
        val rsaB64Url = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(rsaKey)

        val cred32 = ByteArray(32) { (it + 1).toByte() }
        val cred32B64Url = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(cred32)
        val longChineseHandle = "测试用户标识".repeat(12) // > 64 UTF-8 bytes

        val bwJson = """
            {
              "items": [
                {
                  "type": 1,
                  "name": "PasskeyOnlyWithTitle",
                  "login": {
                    "username": "",
                    "password": "",
                    "uris": [{"uri": "https://b64.example"}],
                    "fido2Credentials": [
                      {
                        "credentialId": "b64.$cred32B64Url",
                        "keyAlgorithm": "ECDSA",
                        "keyCurve": "P-256",
                        "keyValue": "$ecB64Url",
                        "rpId": "b64.example",
                        "rpName": "B64Site",
                        "userHandle": "$longChineseHandle",
                        "userName": "alice@b64.example",
                        "counter": "10",
                        "creationDate": "2026-01-15T08:30:00.1234567Z"
                      },
                      {
                        "credentialId": "zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz",
                        "keyValue": "$ecB64Url",
                        "rpId": "baduuid.example",
                        "userHandle": "dXNlcg",
                        "userName": "baduuid"
                      },
                      {
                        "credentialId": "cHNzLWNyZWQtMQ",
                        "keyAlgorithm": "RSA-PSS",
                        "keyValue": "$rsaB64Url",
                        "rpId": "pss.example",
                        "userHandle": "dXNlcg",
                        "userName": "pss"
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val res = ThirdPartyVaultImportService.parseTextAndPrepare(bwJson, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals("纯 Passkey 有标题无账密时不应新建幽灵账号", 0, res.newNotes.size)
        assertEquals("仅合法 b64. 前缀条目应通过，畸形 UUID 与 RSA-PSS 均被拒绝", 1, res.passkeyCount)
        val pk = res.passkeys[0].record
        assertEquals(cred32B64Url, pk.credentialId)
        assertEquals(null, res.passkeys[0].ownerNoteId)
        val decodedHandle = com.jc.laclave.core.passkey.WebAuthnCodec.decodeBase64Flexible(pk.userHandle)
        assertTrue("多字节 UTF-8 userHandle 必须截断在 64 字节以内", decodedHandle.size in 1..64)
        // 验证 7 位小数秒未漂移（2026-01-15T08:30:00.123Z = 1768465800123L）
        assertEquals(1768465800123L, pk.createdAt)
    }

    @Test
    fun fidoCxf10Cddl_collectionsBundleIdNoteUnordered_andSec1KeepassGuards() {
        val ecKeyPair = java.security.KeyPairGenerator.getInstance("EC").apply {
            initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val ecPriv = ecKeyPair.private as java.security.interfaces.ECPrivateKey
        val ecPkcs8B64 = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(ecPriv.encoded)
        val dRaw = ecPriv.s.toByteArray().let { raw ->
            when {
                raw.size == 32 -> raw
                raw.size == 33 && raw[0] == 0.toByte() -> raw.copyOfRange(1, 33)
                else -> ByteArray(32).also { out -> System.arraycopy(raw, 0, out, 32 - raw.size, raw.size) }
            }
        }
        val dB64Url = com.jc.laclave.core.passkey.WebAuthnCodec.encodeBase64UrlNoPad(dRaw)

        val cxfJson = """
            {
              "version": {"major": 1, "minor": 0},
              "accounts": [
                {
                  "collections": [
                    {
                      "id": "root-col",
                      "title": "根组",
                      "subCollections": [
                        {
                          "id": "sub-col",
                          "title": "研发",
                          "items": [{"item": "item-1"}]
                        }
                      ]
                    }
                  ],
                  "items": [
                    {
                      "id": "item-1",
                      "title": "CXF10App",
                      "creationAt": 1768465800,
                      "scope": {
                        "urls": ["https://cxf10.example"],
                        "androidApps": [{"bundleId": "com.example.cxf10"}]
                      },
                      "credentials": [
                        {
                          "type": "passkey",
                          "credentialId": "Y3hmMTAtcGstaWQ",
                          "rpId": "cxf10.example",
                          "userHandle": "Y3hmLXVzZXI",
                          "key": "$ecPkcs8B64"
                        },
                        {
                          "type": "passkey",
                          "credentialId": "ZW5jLWp3ay1yZWplY3Q",
                          "rpId": "enc.example",
                          "userHandle": "Y3hmLXVzZXI",
                          "key": {"kty": "EC", "crv": "P-256", "use": "enc", "d": "$dB64Url"}
                        },
                        {"type": "note", "content": {"value": "CXF 备注内容"}},
                        {"type": "basic-auth", "username": {"value": "dev@cxf10.example"}, "password": {"value": "S3cret!"}}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val cxfRes = ThirdPartyVaultImportService.parseTextAndPrepare(cxfJson, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals(1, cxfRes.newNotes.size)
        assertEquals("研发", cxfRes.newNotes[0].category)
        assertTrue(cxfRes.newNotes[0].uris.contains("androidapp://com.example.cxf10"))
        assertEquals("CXF 备注内容", cxfRes.newNotes[0].extra)
        assertEquals("use:enc JWK 必须被拒收，仅保留合法 passkey", 1, cxfRes.passkeyCount)
        assertEquals("dev@cxf10.example", cxfRes.passkeys[0].record.userName)
        assertEquals(1768465800000L, cxfRes.passkeys[0].record.createdAt)
        assertEquals(cxfRes.newNotes[0].id, cxfRes.passkeys[0].ownerNoteId)

        // 构造 RFC 5915 SEC1 EC P-256 PEM + KPEX_PASSKEY_RP_ID + KPEX_PASSKEY_ORIGIN（应被忽略置 null）+ 纯 Passkey 不建幽灵账号
        val sec1Body = byteArrayOf(
            0x02, 0x01, 0x01,
            0x04, 0x20
        ) + dRaw + byteArrayOf(0xa0.toByte(), 0x0a, 0x06, 0x08, 0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x03, 0x01, 0x07)
        val sec1Der = byteArrayOf(0x30, sec1Body.size.toByte()) + sec1Body
        val sec1Pem = "-----BEGIN EC PRIVATE KEY-----\n" +
            java.util.Base64.getEncoder().encodeToString(sec1Der) +
            "\n-----END EC PRIVATE KEY-----"
        val kpXml = """
            <KeePassFile>
              <Root>
                <Group>
                  <Name>Root</Name>
                  <Entry>
                    <String><Key>Title</Key><Value>OnlyPasskey</Value></String>
                    <String><Key>KPEX_PASSKEY_CREDENTIAL_ID</Key><Value>c2VjMS1jcmVkLTE</Value></String>
                    <String><Key>KPEX_PASSKEY_PRIVATE_KEY_PEM</Key><Value>$sec1Pem</Value></String>
                    <String><Key>KPEX_PASSKEY_RP_ID</Key><Value>sec1.example</Value></String>
                    <String><Key>KPEX_PASSKEY_USER_HANDLE</Key><Value>c2VjMS11c2Vy</Value></String>
                    <String><Key>KPEX_PASSKEY_USERNAME</Key><Value>sec1@example</Value></String>
                    <String><Key>KPEX_PASSKEY_ORIGIN</Key><Value>android:apk-key-hash:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA</Value></String>
                  </Entry>
                </Group>
              </Root>
            </KeePassFile>
        """.trimIndent()
        val kpRes = ThirdPartyVaultImportService.parseTextAndPrepare(kpXml, emptyList()) as ThirdPartyVaultImportOutcome.Success
        assertEquals("KeePass 纯 Passkey 无账密时不应新建幽灵账号", 0, kpRes.newNotes.size)
        assertEquals(1, kpRes.passkeyCount)
        assertEquals("sec1.example", kpRes.passkeys[0].record.rpId)
        assertEquals("绝不盲信外部 KPEX_PASSKEY_ORIGIN", null, kpRes.passkeys[0].record.origin)
        assertEquals(null, kpRes.passkeys[0].ownerNoteId)

        // 损坏的 JSON 必须直接报错而非跌落 CSV
        assertThrows(IllegalArgumentException::class.java) {
            ThirdPartyVaultImportService.parseTextAndPrepare("{broken_json: true", emptyList())
        }
    }
}
