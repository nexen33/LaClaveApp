package com.jc.laclave.data.parser

import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.totp.Base32Codec
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpConfig
import com.jc.laclave.data.vault.VibrantColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

enum class ThirdPartyVaultSource(val displayName: String, val fileExtensionsHint: String) {
    AUTO("通用自动识别", ".csv / .json / .xml / .1pux / .zip"),
    CHROMIUM("Chrome / Edge / Brave", ".csv"),
    APPLE("Apple 密码 / Safari", ".csv"),
    FIREFOX("Firefox", ".csv"),
    BITWARDEN("Bitwarden / Vaultwarden", ".json / .csv"),
    ONEPASSWORD("1Password", ".1pux / .csv"),
    KEEPASS("KeePass / KeePassXC / DX", ".csv / .xml"),
    PROTON_PASS("Proton Pass", ".zip / .json / .csv"),
    ENPASS("Enpass", ".json"),
    LASTPASS("LastPass", ".csv"),
    DASHLANE("Dashlane", ".zip / .csv"),
    NORDPASS("NordPass", ".csv"),
    KEEPER("Keeper", ".json"),
    GENERIC_CSV("通用 CSV 表格", ".csv")
}

data class ThirdPartyVaultPreviewItem(
    val title: String,
    val account: String,
    val category: String,
    val uriCount: Int,
    val hasTotp: Boolean
)

sealed class ThirdPartyVaultImportOutcome {
    data class Success(
        val detectedSource: ThirdPartyVaultSource,
        val newNotes: List<PassNoteDto>,
        val enrichedNotes: List<PassNoteDto>,
        val duplicateCount: Int,
        val skippedNonLoginCount: Int,
        val totpCount: Int,
        val autofillUriCount: Int,
        val previewItems: List<ThirdPartyVaultPreviewItem>
    ) : ThirdPartyVaultImportOutcome() {
        val totalActionableCount: Int get() = newNotes.size + enrichedNotes.size
    }

    data class UnsupportedEncrypted(
        val detectedSource: ThirdPartyVaultSource,
        val guideMessage: String
    ) : ThirdPartyVaultImportOutcome()
}

private data class RawVaultLoginRecord(
    val title: String,
    val account: String,
    val password: String,
    val rawUris: List<String> = emptyList(),
    val extra: String = "",
    val category: String = "",
    val rawTotp: String? = null
)

private data class RawParseBatch(
    val detectedSource: ThirdPartyVaultSource,
    val records: List<RawVaultLoginRecord>,
    val skippedCount: Int = 0
)

/**
 * 纯离线第三方密码库全格式解析与干跑预演服务：
 * - 支持 RFC 4180 流式 CSV、结构化 JSON、有界 ZIP 归档及安全加固 XML
 * - 全程仅在内存计算干跑结果，不触发任何数据库写入副作用
 */
object ThirdPartyVaultImportService {

    const val MAX_IMPORT_BYTES = 10 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 500
    private const val MAX_CSV_FIELD_LENGTH = 65_536

    private val MULTI_URI_SPLIT_REGEX = Regex(",(?=[a-zA-Z][a-zA-Z0-9+.-]*://)")

    private val TITLE_ALIASES = listOf(
        "title", "name", "item title", "item_name", "service", "website name",
        "标题", "名称", "网站名称", "titel", "nom", "título", "nombre", "название", "имя"
    )
    private val ACCOUNT_ALIASES = listOf(
        "login_username", "username", "user name", "user", "login", "account", "email",
        "用户名", "账号", "帐号", "邮箱", "benutzername", "nom d'utilisateur", "usuario", "логин", "имя пользователя"
    )
    private val PASSWORD_ALIASES = listOf(
        "login_password", "password", "pass", "pwd",
        "密码", "口令", "passwort", "mot de passe", "contraseña", "пароль"
    )
    private val URL_ALIASES = listOf(
        "login_uri", "url", "uri", "website", "origin", "formactionorigin", "link",
        "网址", "域名", "链接", "webseite", "site web", "sitio web", "сайт", "адрес"
    )
    private val EXTRA_ALIASES = listOf(
        "notes", "note", "extra", "comment", "comments", "memo",
        "备注", "附加信息", "说明", "notizen", "remarques", "notas", "заметки", "примечания"
    )
    private val CATEGORY_ALIASES = listOf(
        "folder", "group", "grouping", "category", "vault", "tags",
        "分类", "分组", "文件夹", "标签", "ordner", "kategorie", "dossier", "catégorie", "carpeta", "categoría", "папка", "группа", "категория"
    )
    private val TOTP_ALIASES = listOf(
        "login_totp", "totp", "otpauth", "otpsecret", "one-time password", "totp_secret", "2fa", "otp"
    )

    fun parseAndPrepare(
        rawBytes: ByteArray,
        existingNotes: List<PassNoteDto>,
        source: ThirdPartyVaultSource = ThirdPartyVaultSource.AUTO,
        baseTimestampMs: Long = System.currentTimeMillis()
    ): ThirdPartyVaultImportOutcome {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        require(rawBytes.isNotEmpty()) { s.errImportEmpty }
        require(rawBytes.size <= MAX_IMPORT_BYTES) { s.errImportTooLarge }

        if (isZipBytes(rawBytes)) {
            val batch = parseZipArchive(rawBytes, source)
            return buildDryRunOutcome(batch, existingNotes, baseTimestampMs)
        }

        val text = decodeTextStrictBom(rawBytes)
        return parseTextAndPrepare(text, existingNotes, source, baseTimestampMs)
    }

    fun parseTextAndPrepare(
        rawText: String,
        existingNotes: List<PassNoteDto>,
        source: ThirdPartyVaultSource = ThirdPartyVaultSource.AUTO,
        baseTimestampMs: Long = System.currentTimeMillis()
    ): ThirdPartyVaultImportOutcome {
        val trimmed = rawText.trimStart('\uFEFF').trim()
        require(trimmed.isNotEmpty()) { com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportEmpty }

        if (trimmed.startsWith("<") && trimmed.contains("<KeePassFile", ignoreCase = true)) {
            val batch = parseKeePassXml(trimmed)
            return buildDryRunOutcome(batch, existingNotes, baseTimestampMs)
        }

        if (trimmed.startsWith("{")) {
            val jsonElem = runCatching { CryptoJson.compact.decodeFromString<JsonElement>(trimmed) }.getOrNull()
            if (jsonElem is JsonObject) {
                return when (val jsonOutcome = parseJsonVaultObject(jsonElem, source)) {
                    is JsonParseResult.Batch -> buildDryRunOutcome(jsonOutcome.batch, existingNotes, baseTimestampMs)
                    is JsonParseResult.Encrypted -> ThirdPartyVaultImportOutcome.UnsupportedEncrypted(
                        detectedSource = jsonOutcome.source,
                        guideMessage = jsonOutcome.guideMessage
                    )
                }
            }
        }

        val batch = parseCsvVault(trimmed, source)
        return buildDryRunOutcome(batch, existingNotes, baseTimestampMs)
    }

    // ── 有界文本编码探测（支持 UTF-8 / UTF-16 BOM） ──

    internal fun decodeTextStrictBom(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16LE"))
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16BE"))
        }
        val decoded = String(bytes, Charsets.UTF_8)
        if (decoded.indexOf('\uFFFD') >= 0) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportEncodingUnsupported)
        }
        return decoded
    }

    // ── 有界 ZIP 解包（防压缩炸弹，跳过二进制附件目录） ──

    private fun isZipBytes(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

    private fun parseZipArchive(zipBytes: ByteArray, source: ThirdPartyVaultSource): RawParseBatch {
        var exportDataJson: String? = null
        var vaultDataJson: String? = null
        val csvTexts = mutableListOf<String>()
        var entryCount = 0
        var totalReadBytes = 0

        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    entryCount++
                    require(entryCount <= MAX_ZIP_ENTRIES) { s.errImportZipTooManyEntries }
                    if (!entry.isDirectory) {
                        val lowerName = entry.name.lowercase(Locale.US)
                        val isTargetData = lowerName.endsWith("export.data") ||
                            lowerName.endsWith("data.json") ||
                            lowerName.endsWith(".csv")
                        // 仅读取已知数据清单文件，直接跳过二进制附件目录避免合法大附件触发误拒
                        if (isTargetData && !lowerName.startsWith("files/") && !lowerName.contains("/files/")) {
                            val remainingQuota = MAX_IMPORT_BYTES - totalReadBytes
                            val entryBytes = readZipEntryBounded(zis, remainingQuota)
                            totalReadBytes += entryBytes.size
                            val entryText = decodeTextStrictBom(entryBytes).trim()
                            when {
                                lowerName.endsWith("export.data") -> exportDataJson = entryText
                                lowerName.endsWith("data.json") -> vaultDataJson = entryText
                                lowerName.endsWith(".csv") -> if (entryText.isNotEmpty()) csvTexts.add(entryText)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            throw IllegalArgumentException(s.errImportZipEncrypted)
        }

        exportDataJson?.let { jsonStr ->
            val obj = CryptoJson.compact.decodeFromString<JsonElement>(jsonStr) as? JsonObject
                ?: throw IllegalArgumentException(s.errImportZipInvalidExportData)
            return parse1PuxVaultObject(obj)
        }

        vaultDataJson?.let { jsonStr ->
            val obj = CryptoJson.compact.decodeFromString<JsonElement>(jsonStr) as? JsonObject
                ?: throw IllegalArgumentException(s.errImportZipInvalidDataJson)
            return parseProtonPassJsonObject(obj)
        }

        if (csvTexts.isNotEmpty()) {
            val allRecords = mutableListOf<RawVaultLoginRecord>()
            var totalSkipped = 0
            var resolvedSource = if (source == ThirdPartyVaultSource.AUTO) ThirdPartyVaultSource.DASHLANE else source
            for (csv in csvTexts) {
                val sub = runCatching { parseCsvVault(csv, resolvedSource) }.getOrNull() ?: continue
                allRecords.addAll(sub.records)
                totalSkipped += sub.skippedCount
                if (resolvedSource == ThirdPartyVaultSource.AUTO) {
                    resolvedSource = sub.detectedSource
                }
            }
            if (allRecords.isNotEmpty() || totalSkipped > 0) {
                return RawParseBatch(resolvedSource, allRecords, totalSkipped)
            }
        }

        throw IllegalArgumentException(s.errImportZipNoData)
    }

    private fun readZipEntryBounded(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportZipTooLarge)
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    // ── 结构化 JSON 分发器 ──

    private sealed class JsonParseResult {
        data class Batch(val batch: RawParseBatch) : JsonParseResult()
        data class Encrypted(val source: ThirdPartyVaultSource, val guideMessage: String) : JsonParseResult()
    }

    private fun parseJsonVaultObject(obj: JsonObject, source: ThirdPartyVaultSource): JsonParseResult {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        if (obj.str("format") == "laclave_vault_backup") {
            throw IllegalArgumentException(s.errImportOwnBackupUseRestore)
        }

        // 1. 标准 Login+Folders 结构（含加密探测）
        if (obj.containsKey("items") && obj["items"] is JsonArray) {
            if (obj["encrypted"]?.jsonPrimitive?.booleanOrNull == true) {
                return JsonParseResult.Encrypted(
                    source = ThirdPartyVaultSource.BITWARDEN,
                    guideMessage = s.errImportEncryptedJsonUnsupported
                )
            }
            val items = obj["items"] as JsonArray
            val first = items.firstOrNull() as? JsonObject
            if (first != null && first.containsKey("fields") && !first.containsKey("login") && first.containsKey("category")) {
                return JsonParseResult.Batch(parseEnpassJsonObject(obj))
            }
            return JsonParseResult.Batch(parseBitwardenJsonObject(obj))
        }

        // 2. 多 Vault 映射结构
        if (obj.containsKey("vaults") && obj["vaults"] is JsonObject) {
            return JsonParseResult.Batch(parseProtonPassJsonObject(obj))
        }

        // 3. 手动解压的 export.data 账户数组结构
        if (obj.containsKey("accounts") && obj["accounts"] is JsonArray) {
            val first = (obj["accounts"] as JsonArray).firstOrNull() as? JsonObject
            if (source == ThirdPartyVaultSource.ONEPASSWORD ||
                (first != null && (first.containsKey("vaults") || first.containsKey("attrs")))
            ) {
                return JsonParseResult.Batch(parse1PuxVaultObject(obj))
            }
        }

        // 4. Records 数组结构
        if (obj.containsKey("records") && obj["records"] is JsonArray) {
            return JsonParseResult.Batch(parseKeeperJsonObject(obj))
        }

        throw IllegalArgumentException(s.errImportJsonUnrecognized)
    }

    private fun parseBitwardenJsonObject(obj: JsonObject): RawParseBatch {
        val folderNames = mutableMapOf<String, String>()
        (obj["folders"] as? JsonArray)?.forEach { elem ->
            val f = elem as? JsonObject ?: return@forEach
            val id = f.str("id")
            val name = f.str("name")?.trim()
            if (!id.isNullOrBlank() && !name.isNullOrBlank()) {
                folderNames[id] = name
            }
        }

        val records = mutableListOf<RawVaultLoginRecord>()
        var skipped = 0
        val items = obj["items"] as? JsonArray ?: JsonArray(emptyList())
        for (elem in items) {
            val item = elem as? JsonObject ?: continue
            val type = item.int("type") ?: 1
            if (type != 1) {
                skipped++
                continue
            }
            val login = item["login"] as? JsonObject
            if (login == null) {
                skipped++
                continue
            }
            val title = item.str("name").orEmpty().trim()
            val username = login.str("username").orEmpty().trim()
            val password = login.str("password").orEmpty() // 密码原样保留首尾空格
            val uris = (login["uris"] as? JsonArray)?.mapNotNull { u ->
                (u as? JsonObject)?.str("uri")?.trim()?.takeIf { it.isNotEmpty() }
            }.orEmpty()
            val totp = login.str("totp")?.trim()?.takeIf { it.isNotEmpty() }
            val folderName = item.str("folderId")?.let { folderNames[it] }.orEmpty()

            val extraParts = mutableListOf<String>()
            item.str("notes")?.trim()?.takeIf { it.isNotEmpty() }?.let { extraParts.add(it) }
            (item["fields"] as? JsonArray)?.forEach { fElem ->
                val f = fElem as? JsonObject ?: return@forEach
                if (f.int("type") == 3) return@forEach
                val k = f.str("name")?.trim().orEmpty()
                val v = f.str("value").orEmpty()
                if (k.isNotEmpty() && v.isNotEmpty()) extraParts.add("$k: $v")
            }

            if (title.isEmpty() && username.isEmpty() && password.isEmpty()) {
                skipped++
                continue
            }
            records.add(
                RawVaultLoginRecord(
                    title = title,
                    account = username,
                    password = password,
                    rawUris = uris,
                    extra = extraParts.joinToString("\n"),
                    category = folderName,
                    rawTotp = totp
                )
            )
        }
        return RawParseBatch(ThirdPartyVaultSource.BITWARDEN, records, skipped)
    }

    private fun parse1PuxVaultObject(obj: JsonObject): RawParseBatch {
        val records = mutableListOf<RawVaultLoginRecord>()
        var skipped = 0
        val accounts = obj["accounts"] as? JsonArray ?: JsonArray(emptyList())
        for (accElem in accounts) {
            val acc = accElem as? JsonObject ?: continue
            val vaults = acc["vaults"] as? JsonArray ?: continue
            for (vElem in vaults) {
                val vault = vElem as? JsonObject ?: continue
                val vaultName = (vault["attrs"] as? JsonObject)?.str("name")?.trim().orEmpty()
                val items = vault["items"] as? JsonArray ?: continue
                for (iElem in items) {
                    val item = iElem as? JsonObject ?: continue
                    val trashed = item["trashed"]?.jsonPrimitive?.booleanOrNull == true
                    val state = item.str("state").orEmpty()
                    if (trashed || state.equals("archived", ignoreCase = true)) {
                        skipped++
                        continue
                    }
                    val catUuid = item.str("categoryUuid").orEmpty()
                    val details = item["details"] as? JsonObject
                    val loginFields = details?.get("loginFields") as? JsonArray
                    val isLogin = catUuid == "001" || catUuid == "005" || (catUuid.isEmpty() && !loginFields.isNullOrEmpty())
                    if (!isLogin) {
                        skipped++
                        continue
                    }

                    val overview = item["overview"] as? JsonObject
                    val title = overview?.str("title")?.trim().orEmpty()
                    var username = ""
                    var password = ""
                    var totp: String? = null
                    loginFields?.forEach { lfElem ->
                        val lf = lfElem as? JsonObject ?: return@forEach
                        val desig = lf.str("designation").orEmpty()
                        val rawVal = lf.str("value").orEmpty()
                        when (desig) {
                            "username" -> if (username.isEmpty()) username = rawVal.trim()
                            "password" -> if (password.isEmpty()) password = rawVal
                        }
                    }

                    val uris = mutableListOf<String>()
                    (overview?.get("urls") as? JsonArray)?.forEach { uElem ->
                        (uElem as? JsonObject)?.str("url")?.trim()?.takeIf { it.isNotEmpty() }?.let { uris.add(it) }
                    }
                    if (uris.isEmpty()) {
                        overview?.str("url")?.trim()?.takeIf { it.isNotEmpty() }?.let { uris.add(it) }
                    }

                    val extraParts = mutableListOf<String>()
                    details?.str("notesPlain")?.trim()?.takeIf { it.isNotEmpty() }?.let { extraParts.add(it) }
                    (details?.get("sections") as? JsonArray)?.forEach { sElem ->
                        val sec = sElem as? JsonObject ?: return@forEach
                        (sec["fields"] as? JsonArray)?.forEach { fElem ->
                            val field = fElem as? JsonObject ?: return@forEach
                            val valObj = field["value"] as? JsonObject ?: return@forEach
                            val secTotp = valObj.str("totp")?.trim()?.takeIf { it.isNotEmpty() }
                            if (secTotp != null) {
                                if (totp == null) totp = secTotp
                                return@forEach
                            }
                            val fTitle = field.str("title")?.trim().orEmpty()
                            val fVal = valObj.str("string") ?: valObj.str("concealed") ?: valObj.str("url")
                            if (fTitle.isNotEmpty() && !fVal.isNullOrBlank()) {
                                extraParts.add("$fTitle: ${fVal.trim()}")
                            }
                        }
                    }

                    val firstTag = (overview?.get("tags") as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val category = firstTag.ifEmpty { vaultName }

                    if (title.isEmpty() && username.isEmpty() && password.isEmpty()) {
                        skipped++
                        continue
                    }
                    records.add(
                        RawVaultLoginRecord(
                            title = title,
                            account = username,
                            password = password,
                            rawUris = uris,
                            extra = extraParts.joinToString("\n"),
                            category = category,
                            rawTotp = totp
                        )
                    )
                }
            }
        }
        return RawParseBatch(ThirdPartyVaultSource.ONEPASSWORD, records, skipped)
    }

    private fun parseProtonPassJsonObject(obj: JsonObject): RawParseBatch {
        val records = mutableListOf<RawVaultLoginRecord>()
        var skipped = 0
        val vaults = obj["vaults"] as? JsonObject ?: JsonObject(emptyMap())
        for ((_, vElem) in vaults) {
            val vault = vElem as? JsonObject ?: continue
            val vaultName = vault.str("name")?.trim().orEmpty()
            val items = vault["items"] as? JsonArray ?: continue
            for (iElem in items) {
                val item = iElem as? JsonObject ?: continue
                // state != 1 表示回收站项，必须过滤
                val state = item.int("state") ?: 1
                if (state != 1) {
                    skipped++
                    continue
                }
                val data = item["data"] as? JsonObject ?: continue
                val type = data.str("type").orEmpty().lowercase(Locale.US)
                if (type != "login") {
                    skipped++
                    continue
                }
                val metadata = data["metadata"] as? JsonObject
                val content = data["content"] as? JsonObject ?: continue
                val title = metadata?.str("name")?.trim().orEmpty()
                val itemUsername = content.str("itemUsername")?.trim().orEmpty()
                val itemEmail = content.str("itemEmail")?.trim().orEmpty()
                val username = itemUsername.ifEmpty { itemEmail }
                val password = content.str("password").orEmpty()
                val uris = (content["urls"] as? JsonArray)?.mapNotNull {
                    it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
                }.orEmpty()
                val totp = content.str("totpUri")?.trim()?.takeIf { it.isNotEmpty() }
                val extraParts = mutableListOf<String>()
                metadata?.str("note")?.trim()?.takeIf { it.isNotEmpty() }?.let { extraParts.add(it) }
                if (itemUsername.isNotEmpty() && itemEmail.isNotEmpty() && itemUsername != itemEmail) {
                    extraParts.add("Email: $itemEmail")
                }

                records.add(
                    RawVaultLoginRecord(
                        title = title,
                        account = username,
                        password = password,
                        rawUris = uris,
                        extra = extraParts.joinToString("\n"),
                        category = vaultName,
                        rawTotp = totp
                    )
                )
            }
        }
        return RawParseBatch(ThirdPartyVaultSource.PROTON_PASS, records, skipped)
    }

    private fun parseEnpassJsonObject(obj: JsonObject): RawParseBatch {
        val folderNames = mutableMapOf<String, String>()
        (obj["folders"] as? JsonArray)?.forEach { elem ->
            val f = elem as? JsonObject ?: return@forEach
            val uuid = f.str("uuid")
            val title = f.str("title")?.trim()
            if (!uuid.isNullOrBlank() && !title.isNullOrBlank()) {
                folderNames[uuid] = title
            }
        }

        val records = mutableListOf<RawVaultLoginRecord>()
        var skipped = 0
        val items = obj["items"] as? JsonArray ?: JsonArray(emptyList())
        for (elem in items) {
            val item = elem as? JsonObject ?: continue
            if (item.int("trashed") == 1 || item.int("archived") == 1) {
                skipped++
                continue
            }
            val cat = item.str("category").orEmpty().lowercase(Locale.US)
            if (cat != "login" && cat != "password") {
                skipped++
                continue
            }
            val title = item.str("title")?.trim().orEmpty()
            var username = ""
            var email = ""
            var password = ""
            val uris = mutableListOf<String>()
            var totp: String? = null
            val extraParts = mutableListOf<String>()
            item.str("note")?.trim()?.takeIf { it.isNotEmpty() }?.let { extraParts.add(it) }

            (item["fields"] as? JsonArray)?.forEach { fElem ->
                val f = fElem as? JsonObject ?: return@forEach
                if (f.int("deleted") == 1) return@forEach
                val fType = f.str("type").orEmpty().lowercase(Locale.US)
                val rawVal = f.str("value").orEmpty()
                if (rawVal.isEmpty()) return@forEach
                when (fType) {
                    "username" -> if (username.isEmpty()) username = rawVal.trim()
                    "email" -> if (email.isEmpty()) email = rawVal.trim()
                    "password" -> if (password.isEmpty()) password = rawVal
                    "url" -> uris.add(rawVal.trim())
                    "totp" -> if (totp == null) totp = rawVal.trim()
                }
            }
            val resolvedUser = username.ifEmpty { email }
            if (username.isNotEmpty() && email.isNotEmpty() && username != email) {
                extraParts.add("Email: $email")
            }
            val folder = (item["folders"] as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull?.let { folderNames[it] }.orEmpty()

            records.add(
                RawVaultLoginRecord(
                    title = title,
                    account = resolvedUser,
                    password = password,
                    rawUris = uris,
                    extra = extraParts.joinToString("\n"),
                    category = folder,
                    rawTotp = totp
                )
            )
        }
        return RawParseBatch(ThirdPartyVaultSource.ENPASS, records, skipped)
    }

    private fun parseKeeperJsonObject(obj: JsonObject): RawParseBatch {
        val records = mutableListOf<RawVaultLoginRecord>()
        var skipped = 0
        val list = obj["records"] as? JsonArray ?: JsonArray(emptyList())
        for (elem in list) {
            val rec = elem as? JsonObject ?: continue
            val type = rec.str("\$type")?.lowercase(Locale.US) ?: "login"
            if (type != "login") {
                skipped++
                continue
            }
            val title = rec.str("title")?.trim().orEmpty()
            val username = rec.str("login")?.trim().orEmpty()
            val password = rec.str("password").orEmpty()
            val url = rec.str("login_url")?.trim().orEmpty()
            val folder = (rec["folders"] as? JsonArray)?.firstOrNull()?.let { (it as? JsonObject)?.str("folder")?.trim() }.orEmpty()
            var totp: String? = null
            (rec["custom_fields"] as? JsonObject)?.entries?.forEach { (k, v) ->
                if (k.startsWith("\$oneTimeCode") && totp == null) {
                    totp = (v as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                }
            }
            records.add(
                RawVaultLoginRecord(
                    title = title,
                    account = username,
                    password = password,
                    rawUris = if (url.isNotEmpty()) listOf(url) else emptyList(),
                    extra = rec.str("notes")?.trim().orEmpty(),
                    category = folder,
                    rawTotp = totp
                )
            )
        }
        return RawParseBatch(ThirdPartyVaultSource.KEEPER, records, skipped)
    }

    // ── 安全加固 XML 解析器（禁用 DOCTYPE/ENTITY，跳过历史密码与回收站子树） ──

    private fun parseKeePassXml(xmlText: String): RawParseBatch {
        if (xmlText.contains("<!DOCTYPE", ignoreCase = true) || xmlText.contains("<!ENTITY", ignoreCase = true)) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportXmlUnsafe)
        }

        val records = mutableListOf<RawVaultLoginRecord>()
        var skipped = 0
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }

        val handler = object : DefaultHandler() {
            private val textBuf = StringBuilder()
            private val groupNameStack = ArrayDeque<String>()
            private val groupUuidStack = ArrayDeque<String>()
            private var inMeta = false
            private var recycleBinUuid: String? = null
            private var historyDepth = 0
            private var inEntry = false
            private var inStringNode = false
            private var currentKey = ""
            private var currentFields = mutableMapOf<String, String>()
            private var expectingGroupName = false
            private var expectingGroupUuid = false

            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                textBuf.setLength(0)
                when (qName) {
                    "Meta" -> inMeta = true
                    "History" -> historyDepth++
                    "Group" -> {
                        if (historyDepth == 0) {
                            groupNameStack.addLast("")
                            groupUuidStack.addLast("")
                            expectingGroupName = true
                            expectingGroupUuid = true
                        }
                    }
                    "Entry" -> {
                        if (historyDepth == 0) {
                            inEntry = true
                            currentFields = mutableMapOf()
                        }
                    }
                    "String" -> if (inEntry && historyDepth == 0) {
                        inStringNode = true
                        currentKey = ""
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (textBuf.length < MAX_CSV_FIELD_LENGTH) {
                    textBuf.append(ch, start, minOf(length, MAX_CSV_FIELD_LENGTH - textBuf.length))
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                val text = textBuf.toString()
                when (qName) {
                    "Meta" -> inMeta = false
                    "RecycleBinUUID" -> if (inMeta) recycleBinUuid = text.trim().takeIf { it.isNotEmpty() }
                    "UUID" -> if (expectingGroupUuid && !inEntry && historyDepth == 0 && groupUuidStack.isNotEmpty()) {
                        groupUuidStack.removeLast()
                        groupUuidStack.addLast(text.trim())
                        expectingGroupUuid = false
                    }
                    "Name" -> if (expectingGroupName && !inEntry && historyDepth == 0 && groupNameStack.isNotEmpty()) {
                        groupNameStack.removeLast()
                        groupNameStack.addLast(text.trim())
                        expectingGroupName = false
                    }
                    "Key" -> if (inStringNode) currentKey = text.trim()
                    "Value" -> if (inStringNode && currentKey.isNotEmpty()) {
                        currentFields[currentKey] = text
                    }
                    "String" -> inStringNode = false
                    "Entry" -> {
                        if (inEntry && historyDepth == 0) {
                            inEntry = false
                            val inRecycleBin = recycleBinUuid != null && groupUuidStack.any { it == recycleBinUuid }
                            if (inRecycleBin) {
                                skipped++
                            } else {
                                val title = currentFields["Title"].orEmpty().trim()
                                val user = currentFields["UserName"].orEmpty().trim()
                                val pwd = currentFields["Password"].orEmpty()
                                val url = currentFields["URL"].orEmpty().trim()
                                val notes = currentFields["Notes"].orEmpty().trim()
                                val totp = currentFields["otp"]
                                    ?: currentFields["TOTP Seed"]
                                    ?: currentFields["TimeOtp-Secret-Base32"]
                                // 忽略顶层 Root 容器名，取最末级有效分组名
                                val groupName = groupNameStack.lastOrNull {
                                    it.isNotEmpty() && !it.equals("Root", ignoreCase = true)
                                }.orEmpty()
                                if (title.isNotEmpty() || user.isNotEmpty() || pwd.isNotEmpty()) {
                                    records.add(
                                        RawVaultLoginRecord(
                                            title = title,
                                            account = user,
                                            password = pwd,
                                            rawUris = if (url.isNotEmpty()) listOf(url) else emptyList(),
                                            extra = notes,
                                            category = groupName,
                                            rawTotp = totp?.trim()?.takeIf { it.isNotEmpty() }
                                        )
                                    )
                                } else {
                                    skipped++
                                }
                            }
                        }
                    }
                    "Group" -> {
                        if (historyDepth == 0 && groupNameStack.isNotEmpty()) {
                            groupNameStack.removeLast()
                            groupUuidStack.removeLast()
                            expectingGroupName = false
                            expectingGroupUuid = false
                        }
                    }
                    "History" -> if (historyDepth > 0) historyDepth--
                }
                textBuf.setLength(0)
            }
        }

        try {
            factory.newSAXParser().parse(InputSource(StringReader(xmlText)), handler)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportXmlCorrupt)
        }

        return RawParseBatch(ThirdPartyVaultSource.KEEPASS, records, skipped)
    }

    // ── RFC 4180 流式 CSV 状态机 + 声明式多语种表头别名引擎 ──

    private fun parseCsvVault(csvText: String, requestedSource: ThirdPartyVaultSource): RawParseBatch {
        val delimiter = detectCsvDelimiter(csvText)
        val rows = parseRfc4180Csv(csvText, delimiter)
        if (rows.size < 2) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportCsvIncomplete)
        }

        val headers = rows[0].map { it.replace("\uFEFF", "").trim().lowercase(Locale.US) }
        val headerSet = headers.toSet()

        val detected = if (requestedSource != ThirdPartyVaultSource.AUTO) {
            requestedSource
        } else {
            detectCsvSourceFromHeaders(headerSet)
        }

        fun findCol(aliases: List<String>): Int {
            for (alias in aliases) {
                val idx = headers.indexOf(alias)
                if (idx >= 0) return idx
            }
            return -1
        }

        val titleCol = findCol(TITLE_ALIASES)
        val accountCol = findCol(ACCOUNT_ALIASES)
        val passwordCol = findCol(PASSWORD_ALIASES)
        val urlCol = findCol(URL_ALIASES)
        val extraCol = findCol(EXTRA_ALIASES)
        val categoryCol = findCol(CATEGORY_ALIASES)
        val totpCol = findCol(TOTP_ALIASES)
        val typeCol = headers.indexOf("type")
        val emailCol = headers.indexOf("email")
        val username2Col = headers.indexOf("username2")
        val username3Col = headers.indexOf("username3")
        val additionalUrlsCol = headers.indexOf("additional_urls")
        val fieldsCol = headers.indexOf("fields")

        if (passwordCol < 0 && accountCol < 0 && urlCol < 0) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportCsvUnknownHeader)
        }

        val records = mutableListOf<RawVaultLoginRecord>()
        var skipped = 0

        for (r in 1 until rows.size) {
            val row = rows[r]
            if (row.all { it.isBlank() }) continue

            fun cell(idx: Int, trim: Boolean = true): String {
                if (idx < 0 || idx >= row.size) return ""
                return if (trim) row[idx].trim() else row[idx]
            }

            // 过滤明确的非登录条目类型
            if (typeCol >= 0) {
                val rowType = cell(typeCol).lowercase(Locale.US)
                if (rowType.isNotEmpty() && rowType !in setOf("login", "password")) {
                    skipped++
                    continue
                }
            }

            val rawUrl = cell(urlCol)
            // 过滤浏览器内部同步伪条目与非登录安全笔记标识
            if (rawUrl.equals("chrome://FirefoxAccounts", ignoreCase = true) ||
                rawUrl.startsWith("http://sn", ignoreCase = true)
            ) {
                skipped++
                continue
            }

            val title = cell(titleCol)
            val primaryAccount = cell(accountCol)
            val altEmail = if (emailCol >= 0 && emailCol != accountCol) cell(emailCol) else ""
            val altUser2 = cell(username2Col)
            val altUser3 = cell(username3Col)
            val account = primaryAccount.ifEmpty { altEmail }.ifEmpty { altUser2 }.ifEmpty { altUser3 }

            // 密码列严禁 trim，原样保留用户密码中的首尾空格
            val password = cell(passwordCol, trim = false)

            val rawUris = mutableListOf<String>()
            if (rawUrl.isNotEmpty()) {
                rawUris.addAll(splitMultiUris(rawUrl))
            }
            if (additionalUrlsCol >= 0) {
                val addRaw = cell(additionalUrlsCol)
                if (addRaw.startsWith("[")) {
                    runCatching {
                        val arr = CryptoJson.compact.decodeFromString<JsonArray>(addRaw)
                        arr.forEach { el -> el.jsonPrimitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { rawUris.add(it) } }
                    }
                } else if (addRaw.isNotEmpty()) {
                    rawUris.addAll(splitMultiUris(addRaw))
                }
            }

            val extraParts = mutableListOf<String>()
            val baseExtra = cell(extraCol)
            if (baseExtra.isNotEmpty()) extraParts.add(baseExtra)
            if (altEmail.isNotEmpty() && account != altEmail) extraParts.add("Email: $altEmail")
            val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
            if (altUser2.isNotEmpty() && account != altUser2) extraParts.add("${s.altAccountLabel}: $altUser2")
            if (altUser3.isNotEmpty() && account != altUser3) extraParts.add("${s.altAccount2Label}: $altUser3")
            if (fieldsCol >= 0) {
                val customFields = cell(fieldsCol)
                if (customFields.isNotEmpty()) extraParts.add(customFields)
            }

            val rawCat = cell(categoryCol)
            val category = extractLeafCategory(rawCat)
            val rawTotp = cell(totpCol).takeIf { it.isNotEmpty() }

            if (title.isEmpty() && account.isEmpty() && password.isEmpty()) {
                skipped++
                continue
            }

            records.add(
                RawVaultLoginRecord(
                    title = title,
                    account = account,
                    password = password,
                    rawUris = rawUris,
                    extra = extraParts.joinToString("\n"),
                    category = category,
                    rawTotp = rawTotp
                )
            )
        }

        return RawParseBatch(detected, records, skipped)
    }

    private fun detectCsvSourceFromHeaders(headers: Set<String>): ThirdPartyVaultSource = when {
        "login_username" in headers && "login_password" in headers -> ThirdPartyVaultSource.BITWARDEN
        "httprealm" in headers && "formactionorigin" in headers -> ThirdPartyVaultSource.FIREFOX
        "otpauth" in headers && "title" in headers && "url" in headers -> ThirdPartyVaultSource.APPLE
        "grouping" in headers && "fav" in headers -> ThirdPartyVaultSource.LASTPASS
        "additional_urls" in headers || ("folder" in headers && "type" in headers && "cardnumber" in headers) -> ThirdPartyVaultSource.NORDPASS
        "username2" in headers || "otpsecret" in headers -> ThirdPartyVaultSource.DASHLANE
        "group" in headers && "last modified" in headers -> ThirdPartyVaultSource.KEEPASS
        "vault" in headers && "createtime" in headers -> ThirdPartyVaultSource.PROTON_PASS
        "tags" in headers && "archived" in headers -> ThirdPartyVaultSource.ONEPASSWORD
        "name" in headers && "url" in headers && "username" in headers && "password" in headers -> ThirdPartyVaultSource.CHROMIUM
        else -> ThirdPartyVaultSource.GENERIC_CSV
    }

    internal fun detectCsvDelimiter(csvText: String): Char {
        val firstLineEnd = csvText.indexOf('\n').let { if (it < 0) csvText.length else it }
        val firstLine = csvText.substring(0, firstLineEnd)
        var inQuotes = false
        var commas = 0
        var semicolons = 0
        var tabs = 0
        for (ch in firstLine) {
            if (ch == '"') inQuotes = !inQuotes
            else if (!inQuotes) {
                when (ch) {
                    ',' -> commas++
                    ';' -> semicolons++
                    '\t' -> tabs++
                }
            }
        }
        return when {
            tabs > commas && tabs >= semicolons -> '\t'
            semicolons > commas && semicolons > tabs -> ';'
            else -> ','
        }
    }

    internal fun parseRfc4180Csv(text: String, delimiter: Char = ','): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length

        while (i < len) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        if (field.length < MAX_CSV_FIELD_LENGTH) field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    if (field.length < MAX_CSV_FIELD_LENGTH) field.append(c)
                }
            } else {
                when (c) {
                    '"' -> {
                        if (field.isEmpty()) {
                            inQuotes = true
                        } else if (field.length < MAX_CSV_FIELD_LENGTH) {
                            field.append(c)
                        }
                    }
                    delimiter -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < len && text[i + 1] == '\n') i++
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> {
                        if (field.length < MAX_CSV_FIELD_LENGTH) field.append(c)
                    }
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }

    // ── 字段清洗、TOTP 规范化与零覆盖干跑合并引擎 ──

    private fun buildDryRunOutcome(
        batch: RawParseBatch,
        existingNotes: List<PassNoteDto>,
        baseTimestampMs: Long
    ): ThirdPartyVaultImportOutcome.Success {
        val categoryColorMap = mutableMapOf<String, String>()
        for (note in existingNotes) {
            val cat = note.category.trim()
            val col = note.color?.trim()
            if (cat.isNotEmpty() && !col.isNullOrEmpty() && !categoryColorMap.containsKey(cat)) {
                categoryColorMap[cat] = col
            }
        }

        var nextId = maxOf(baseTimestampMs, (existingNotes.maxOfOrNull { it.id } ?: 0L) + 1L)

        // 现有库按 (title_lower, account_lower) 建立索引，支持同账号同密码非破坏性补全、不同密码保留双份
        val existingByIdentity = existingNotes.groupBy {
            identityKey(it.title, it.account)
        }
        val enrichedById = linkedMapOf<Long, PassNoteDto>()
        val newNotes = mutableListOf<PassNoteDto>()
        val seenNewExactKeys = HashSet<String>()

        var duplicateCount = 0
        var totpCount = 0
        var autofillUriCount = 0
        val previewItems = mutableListOf<ThirdPartyVaultPreviewItem>()

        for (raw in batch.records) {
            val normalizedUris = raw.rawUris
                .mapNotNull { UriNormalizer.normalizeAnyUri(it)?.first }
                .distinct()

            val fallbackHost = raw.rawUris.firstNotNullOfOrNull { UriNormalizer.normalizeWebUri(it)?.host }
            val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
            val title = raw.title.trim()
                .ifEmpty { fallbackHost.orEmpty() }
                .ifEmpty { raw.account.trim() }
                .ifEmpty { s.untitledAccount }
            val account = raw.account.trim()
            val password = raw.password
            val extra = raw.extra.trim()
            val category = raw.category.trim().ifEmpty { s.uncategorized }
            val color = categoryColorMap.getOrPut(category) {
                val idx = (category.hashCode() and Int.MAX_VALUE) % VibrantColors.PALETTE.size
                VibrantColors.PALETTE[idx]
            }
            val canonicalTotpUri = normalizeTotpField(raw.rawTotp, title, account)

            val idKey = identityKey(title, account)
            val candidates = existingByIdentity[idKey].orEmpty()
            val exactExisting = candidates.firstOrNull { (it.password ?: "") == password }

            if (exactExisting != null) {
                // 已有完全相同账号密码：仅做非破坏性缺失字段补全，绝不新建重复条目
                val currentBase = enrichedById[exactExisting.id] ?: exactExisting
                val mergedUris = (currentBase.uris + normalizedUris).distinct()
                val nextTotp = if (currentBase.totpUri.isNullOrBlank() && canonicalTotpUri != null) {
                    canonicalTotpUri
                } else {
                    currentBase.totpUri
                }
                val nextExtra = if (currentBase.extra.isNullOrBlank() && extra.isNotEmpty()) {
                    extra
                } else {
                    currentBase.extra
                }
                val didEnrich = mergedUris.size > currentBase.uris.size ||
                    nextTotp != currentBase.totpUri ||
                    nextExtra != currentBase.extra
                if (didEnrich) {
                    enrichedById[exactExisting.id] = currentBase.copy(
                        uris = mergedUris,
                        totpUri = nextTotp,
                        extra = nextExtra,
                        updatedAt = baseTimestampMs
                    )
                    if (currentBase.totpUri.isNullOrBlank() && nextTotp != null) totpCount++
                    autofillUriCount += (mergedUris.size - currentBase.uris.size).coerceAtLeast(0)
                } else {
                    duplicateCount++
                }
                continue
            }

            // 文件内自去重（标题+账号+密码+备注全同）
            val exactNewKey = "$idKey\u0000$password\u0000$extra"
            if (!seenNewExactKeys.add(exactNewKey)) {
                duplicateCount++
                continue
            }

            val dto = PassNoteDto(
                id = nextId++,
                title = title,
                category = category,
                color = color,
                account = account,
                password = password.ifEmpty { null },
                extra = extra.ifEmpty { null },
                updatedAt = baseTimestampMs,
                uris = normalizedUris,
                totpUri = canonicalTotpUri
            )
            newNotes.add(dto)
            if (canonicalTotpUri != null) totpCount++
            autofillUriCount += normalizedUris.size
            previewItems.add(
                ThirdPartyVaultPreviewItem(
                    title = dto.title,
                    account = dto.account,
                    category = dto.category,
                    uriCount = dto.uris.size,
                    hasTotp = dto.totpUri != null
                )
            )
        }

        return ThirdPartyVaultImportOutcome.Success(
            detectedSource = batch.detectedSource,
            newNotes = newNotes,
            enrichedNotes = enrichedById.values.toList(),
            duplicateCount = duplicateCount,
            skippedNonLoginCount = batch.skippedCount,
            totpCount = totpCount,
            autofillUriCount = autofillUriCount,
            previewItems = previewItems
        )
    }

    private fun normalizeTotpField(rawTotp: String?, fallbackIssuer: String, fallbackAccount: String): String? {
        val trimmed = rawTotp?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.startsWith("otpauth://", ignoreCase = true) || trimmed.startsWith("steam://", ignoreCase = true)) {
            val cfg = OtpAuthParser.parseOtpAuthUri(trimmed) ?: return null
            val enriched = cfg.copy(
                issuer = cfg.issuer.ifBlank { fallbackIssuer.ifBlank { if (cfg.isSteam) "Steam" else "" } },
                account = cfg.account.ifBlank { fallbackAccount }
            )
            return OtpAuthParser.toCanonicalUri(enriched)
        }
        val secret = Base32Codec.normalize(trimmed)
        if (secret.length < 8 || !Base32Codec.isValid(secret)) return null
        return OtpAuthParser.toCanonicalUri(
            TotpConfig(
                secret = secret,
                issuer = fallbackIssuer,
                account = fallbackAccount
            )
        )
    }

    private fun splitMultiUris(raw: String): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed
            .split('\n', ';')
            .flatMap { part ->
                val p = part.trim()
                if (p.contains(", ")) p.split(", ")
                else p.split(MULTI_URI_SPLIT_REGEX)
            }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun extractLeafCategory(raw: String): String {
        val uncat = com.jc.laclave.ui.i18n.AppStringsRegistry.current.uncategorized
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return uncat
        // 兼容以斜杠、反斜杠或分号分隔的嵌套分组/标签，提取首段或末级有效分类名
        val firstTag = trimmed.substringBefore(';').substringBefore(',').trim()
        val parts = firstTag.split('/', '\\').map { it.trim() }.filter {
            it.isNotEmpty() && !it.equals("Root", ignoreCase = true)
        }
        return parts.lastOrNull().orEmpty().ifEmpty { uncat }
    }

    private fun identityKey(title: String, account: String): String =
        "${title.trim().lowercase(Locale.US)}\u0000${account.trim().lowercase(Locale.US)}"

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull
}
