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
}
