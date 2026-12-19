package com.jc.laclave.data.backup

import com.jc.laclave.core.crypto.PassNoteDto
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class OpenVaultExportFormat(
    val extension: String,
    val mimeType: String
) {
    JSON("json", "application/json"),
    CSV("csv", "text/csv")
}

/**
 * 开放格式离线密码本导出服务：
 * - JSON：采用通用明文 JSON 结构，完整保留分类映射、多条网址与 TOTP 信息
 * - CSV：采用 RFC 4180 标准逗号分隔表，保留原始凭据不做内容篡改
 */
@OptIn(ExperimentalSerializationApi::class)
object OpenFormatVaultExportService {

    private const val LOGIN_ITEM_TYPE = 1
    private const val CSV_HEADER = "name,url,username,password,note,totp,folder"
    private const val CRLF = "\r\n"

    private val openExportJson = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = true
    }

    @Serializable
    private data class OpenExportRootDto(
        val encrypted: Boolean = false,
        val folders: List<OpenExportFolderDto>,
        val items: List<OpenExportItemDto>
    )

    @Serializable
    private data class OpenExportFolderDto(
        val id: String,
        val name: String
    )

    @Serializable
    private data class OpenExportItemDto(
        val id: String,
        val organizationId: String? = null,
        val folderId: String? = null,
        val type: Int = LOGIN_ITEM_TYPE,
        val reprompt: Int = 0,
        val name: String,
        val notes: String? = null,
        val favorite: Boolean = false,
        val login: OpenExportLoginDto
    )

    @Serializable
    private data class OpenExportLoginDto(
        val uris: List<OpenExportUriDto>,
        val username: String? = null,
        val password: String? = null,
        val totp: String? = null
    )

    @Serializable
    private data class OpenExportUriDto(
        val match: Int? = null,
        val uri: String
    )

    fun buildSuggestedFileName(
        format: OpenVaultExportFormat,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowMs))
        return "LaClave_OpenExport_$stamp.${format.extension}"
    }

    /**
     * 直接向外部输出流写出开放格式明文数据，调用方负责关闭外层流
     */
    fun writeToStream(
        outputStream: OutputStream,
        format: OpenVaultExportFormat,
        notes: List<PassNoteDto>
    ) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8))
        when (format) {
            OpenVaultExportFormat.JSON -> writeJson(writer, notes)
            OpenVaultExportFormat.CSV -> writeCsv(writer, notes)
        }
        writer.flush()
    }

    private fun writeJson(writer: BufferedWriter, notes: List<PassNoteDto>) {
        val folderIdByName = linkedMapOf<String, String>()
        val folders = mutableListOf<OpenExportFolderDto>()

        for (note in notes) {
            val cat = note.category.trim()
            if (cat.isNotEmpty() && !folderIdByName.containsKey(cat)) {
                val folderId = deterministicUuid("laclave-folder:$cat")
                folderIdByName[cat] = folderId
                folders.add(OpenExportFolderDto(id = folderId, name = cat))
            }
        }

        val items = notes.map { note ->
            val cat = note.category.trim()
            val folderId = cat.takeIf { it.isNotEmpty() }?.let { folderIdByName[it] }
            val uris = note.uris
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .map { OpenExportUriDto(match = null, uri = it) }

            OpenExportItemDto(
                id = deterministicUuid("laclave-item:${note.id}"),
                organizationId = null,
                folderId = folderId,
                type = LOGIN_ITEM_TYPE,
                reprompt = 0,
                name = note.title,
                notes = note.extra?.takeIf { it.isNotEmpty() },
                favorite = false,
                login = OpenExportLoginDto(
                    uris = uris,
                    username = note.account.takeIf { it.isNotEmpty() },
                    // 密码字段严禁修剪首尾空白，完整保留原始字符
                    password = note.password?.takeIf { it.isNotEmpty() },
                    totp = note.totpUri?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
        }

        val payload = OpenExportRootDto(
            encrypted = false,
            folders = folders,
            items = items
        )
        writer.write(openExportJson.encodeToString(payload))
    }

    private fun writeCsv(writer: BufferedWriter, notes: List<PassNoteDto>) {
        writer.write(CSV_HEADER)
        writer.write(CRLF)
        for (note in notes) {
            val joinedUris = note.uris
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(",")
            val row = listOf(
                note.title,
                joinedUris,
                note.account,
                // 密码与 TOTP 字段按原始值输出，不做字符前缀篡改
                note.password.orEmpty(),
                note.extra.orEmpty(),
                note.totpUri?.trim().orEmpty(),
                note.category.trim()
            )
            for (i in row.indices) {
                if (i > 0) writer.write(",")
                writer.write(escapeCsvField(row[i]))
            }
            writer.write(CRLF)
        }
    }

    internal fun escapeCsvField(raw: String): String {
        if (raw.isEmpty()) return ""
        val needsQuoting = raw.any { it == ',' || it == '"' || it == '\r' || it == '\n' }
        if (!needsQuoting) return raw
        val sb = StringBuilder(raw.length + 4)
        sb.append('"')
        for (ch in raw) {
            if (ch == '"') sb.append("\"\"") else sb.append(ch)
        }
        sb.append('"')
        return sb.toString()
    }

    private fun deterministicUuid(seed: String): String =
        UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8)).toString()
}
