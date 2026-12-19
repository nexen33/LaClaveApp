package com.jc.laclave.data.backup

import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.parser.ThirdPartyVaultImportOutcome
import com.jc.laclave.data.parser.ThirdPartyVaultImportService
import com.jc.laclave.data.parser.ThirdPartyVaultSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class OpenFormatVaultExportServiceTest {

    private val sampleNotes = listOf(
        PassNoteDto(
            id = 101L,
            title = "主站账号",
            category = "工作",
            color = "#007AFF",
            account = "alice@example.com",
            password = "  pass, \"with\" spaces  ",
            extra = "第一行备注\n第二行备注",
            updatedAt = 1_700_000_000_000L,
            uris = listOf("https://example.com/login", "androidapp://com.example.app"),
            totpUri = "otpauth://totp/Example:alice%40example.com?secret=JBSWY3DPEHPK3PXP&issuer=Example"
        ),
        PassNoteDto(
            id = 102L,
            title = "=公式标题",
            category = "工作",
            color = "#007AFF",
            account = "bob@example.org",
            password = "=SUM(A1:A2)+secret",
            extra = null,
            updatedAt = 1_700_000_001_000L,
            uris = listOf("https://portal.example.org"),
            totpUri = null
        ),
        PassNoteDto(
            id = 103L,
            title = "无分类纯凭据",
            category = "",
            color = null,
            account = "carol",
            password = "plain-password",
            extra = "",
            updatedAt = 1_700_000_002_000L,
            uris = emptyList(),
            totpUri = null
        )
    )

    @Test
    fun `json export emits compliant folders uris null semantics and preserves exact passwords`() {
        val out = ByteArrayOutputStream()
        OpenFormatVaultExportService.writeToStream(out, OpenVaultExportFormat.JSON, sampleNotes)
        val raw = out.toString(Charsets.UTF_8.name())

        val root = Json.parseToJsonElement(raw).jsonObject
        assertFalse(root["encrypted"]!!.jsonPrimitive.boolean)

        val folders = root["folders"]!!.jsonArray
        assertEquals(1, folders.size)
        val workFolder = folders[0].jsonObject
        val workFolderId = workFolder["id"]!!.jsonPrimitive.content
        assertEquals("工作", workFolder["name"]!!.jsonPrimitive.content)

        val items = root["items"]!!.jsonArray
        assertEquals(3, items.size)

        val item0 = items[0].jsonObject
        assertEquals(1, item0["type"]!!.jsonPrimitive.int)
        assertEquals(workFolderId, item0["folderId"]!!.jsonPrimitive.content)
        assertTrue(item0["organizationId"] is JsonNull)
        val login0 = item0["login"]!!.jsonObject
        assertEquals("  pass, \"with\" spaces  ", login0["password"]!!.jsonPrimitive.content)
        val uris0 = login0["uris"]!!.jsonArray
        assertEquals(2, uris0.size)
        assertEquals("https://example.com/login", uris0[0].jsonObject["uri"]!!.jsonPrimitive.content)
        assertTrue(uris0[0].jsonObject["match"] is JsonNull)
        assertEquals("androidapp://com.example.app", uris0[1].jsonObject["uri"]!!.jsonPrimitive.content)
        assertTrue(login0["totp"]!!.jsonPrimitive.content.startsWith("otpauth://totp/"))

        val item2 = items[2].jsonObject
        assertTrue(item2["folderId"] is JsonNull)
        assertTrue(item2["notes"] is JsonNull)
        assertTrue(item2["login"]!!.jsonObject["totp"] is JsonNull)
        assertEquals(0, (item2["login"]!!.jsonObject["uris"] as JsonArray).size)
    }

    @Test
    fun `csv export follows rfc4180 without mutating password or totp values`() {
        val out = ByteArrayOutputStream()
        OpenFormatVaultExportService.writeToStream(out, OpenVaultExportFormat.CSV, sampleNotes)
        val raw = out.toString(Charsets.UTF_8.name())

        assertTrue(raw.startsWith("name,url,username,password,note,totp,folder\r\n"))
        assertTrue(raw.contains("\"  pass, \"\"with\"\" spaces  \""))
        assertTrue(raw.contains("=SUM(A1:A2)+secret"))
        assertFalse(raw.contains("'=SUM(A1:A2)+secret"))
        assertTrue(raw.contains("\"https://example.com/login,androidapp://com.example.app\""))
    }

    @Test
    fun `json export round trips cleanly through offline vault importer`() {
        val out = ByteArrayOutputStream()
        OpenFormatVaultExportService.writeToStream(out, OpenVaultExportFormat.JSON, sampleNotes)

        val outcome = ThirdPartyVaultImportService.parseAndPrepare(
            rawBytes = out.toByteArray(),
            existingNotes = emptyList(),
            source = ThirdPartyVaultSource.AUTO,
            baseTimestampMs = 1_750_000_000_000L
        )
        assertTrue(outcome is ThirdPartyVaultImportOutcome.Success)
        val ok = outcome as ThirdPartyVaultImportOutcome.Success
        assertEquals(3, ok.newNotes.size)
        assertEquals(3, ok.previewItems.size)

        val first = ok.newNotes[0]
        assertEquals("主站账号", first.title)
        assertEquals("工作", first.category)
        assertEquals("alice@example.com", first.account)
        assertEquals("  pass, \"with\" spaces  ", first.password)
        assertEquals("第一行备注\n第二行备注", first.extra)
        assertEquals(2, first.uris.size)
        assertTrue(!first.totpUri.isNullOrBlank())

        val second = ok.newNotes[1]
        assertEquals("=SUM(A1:A2)+secret", second.password)
    }

    @Test
    fun `csv export round trips cleanly through offline vault importer`() {
        val out = ByteArrayOutputStream()
        OpenFormatVaultExportService.writeToStream(out, OpenVaultExportFormat.CSV, sampleNotes)

        val outcome = ThirdPartyVaultImportService.parseAndPrepare(
            rawBytes = out.toByteArray(),
            existingNotes = emptyList(),
            source = ThirdPartyVaultSource.AUTO,
            baseTimestampMs = 1_750_000_000_000L
        )
        assertTrue(outcome is ThirdPartyVaultImportOutcome.Success)
        val ok = outcome as ThirdPartyVaultImportOutcome.Success
        assertEquals(3, ok.newNotes.size)

        val first = ok.newNotes[0]
        assertEquals("主站账号", first.title)
        assertEquals("工作", first.category)
        assertEquals("  pass, \"with\" spaces  ", first.password)
        assertEquals("第一行备注\n第二行备注", first.extra)
        assertEquals(2, first.uris.size)
        assertTrue(!first.totpUri.isNullOrBlank())

        val second = ok.newNotes[1]
        assertEquals("=SUM(A1:A2)+secret", second.password)
    }

    @Test
    fun `suggested file name carries expected prefix and extension`() {
        val jsonName = OpenFormatVaultExportService.buildSuggestedFileName(OpenVaultExportFormat.JSON, 1_700_000_000_000L)
        val csvName = OpenFormatVaultExportService.buildSuggestedFileName(OpenVaultExportFormat.CSV, 1_700_000_000_000L)
        assertTrue(Regex("""^LaClave_OpenExport_\d{8}\.json$""").matches(jsonName))
        assertTrue(Regex("""^LaClave_OpenExport_\d{8}\.csv$""").matches(csvName))
    }
}
