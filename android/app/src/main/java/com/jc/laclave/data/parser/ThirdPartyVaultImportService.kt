package com.jc.laclave.data.parser

import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.core.passkey.PasskeyImportRecord
import com.jc.laclave.core.passkey.PasskeyOriginVerifier
import com.jc.laclave.core.passkey.WebAuthnCodec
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
import kotlinx.serialization.json.longOrNull
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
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
    FIDO_CXF("FIDO CXF (Passkey)", ".json"),
    GENERIC_CSV("通用 CSV 表格", ".csv")
}

data class ThirdPartyVaultPreviewItem(
    val title: String,
    val account: String,
    val category: String,
    val uriCount: Int,
    val hasTotp: Boolean,
    val hasPasskey: Boolean = false
)

/**
 * 第三方导入待落盘的通行密钥（仅暂存于 ViewModel 私有字段，绝不放入 Compose UI State）
 */
data class StagedThirdPartyPasskey(
    val record: PasskeyImportRecord,
    val ownerNoteId: Long? = null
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
        val previewItems: List<ThirdPartyVaultPreviewItem>,
        val passkeys: List<StagedThirdPartyPasskey> = emptyList(),
        val passkeyCount: Int = passkeys.size,
        val newCount: Int = newNotes.size,
        val enrichedCount: Int = enrichedNotes.size
    ) : ThirdPartyVaultImportOutcome() {
        val totalActionableCount: Int get() = newCount + enrichedCount + passkeyCount

        /** 返回剥离明文账密与私钥的脱敏展示副本，专供 UI State 持有 */
        fun sanitizedForUi(): Success = copy(
            newNotes = emptyList(),
            enrichedNotes = emptyList(),
            passkeys = emptyList()
        )
    }

    data class UnsupportedEncrypted(
        val detectedSource: ThirdPartyVaultSource,
        val guideMessage: String
    ) : ThirdPartyVaultImportOutcome()
}

private data class RawPasskeyImportItem(
    val record: PasskeyImportRecord,
    val ownerRecordIndex: Int? = null
)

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
    val skippedCount: Int = 0,
    val passkeys: List<RawPasskeyImportItem> = emptyList()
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
    private const val MAX_KEEPASS_GROUP_DEPTH = 128
    private const val MAX_CXF_COLLECTION_DEPTH = 32
    private const val MAX_VALID_TIMESTAMP_MS = 4_102_444_800_000L // 2100-01-01T00:00:00Z
    private val ISO_FRACTION_REGEX = Regex("(\\.\\d+)(?=(?:[Zz]|[+-]\\d{2}:?\\d{2})?$)")
    private val P256_OID_BYTES = byteArrayOf(0x06, 0x08, 0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x03, 0x01, 0x07)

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
        baseTimestampMs: Long = System.currentTimeMillis(),
        existingPasskeyIds: Set<String> = emptySet()
    ): ThirdPartyVaultImportOutcome {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        require(rawBytes.isNotEmpty()) { s.errImportEmpty }
        require(rawBytes.size <= MAX_IMPORT_BYTES) { s.errImportTooLarge }

        if (isZipBytes(rawBytes)) {
            val batch = parseZipArchive(rawBytes, source)
            return buildDryRunOutcome(batch, existingNotes, baseTimestampMs, existingPasskeyIds)
        }

        val text = decodeTextStrictBom(rawBytes)
        return parseTextAndPrepare(text, existingNotes, source, baseTimestampMs, existingPasskeyIds)
    }

    fun parseTextAndPrepare(
        rawText: String,
        existingNotes: List<PassNoteDto>,
        source: ThirdPartyVaultSource = ThirdPartyVaultSource.AUTO,
        baseTimestampMs: Long = System.currentTimeMillis(),
        existingPasskeyIds: Set<String> = emptySet()
    ): ThirdPartyVaultImportOutcome {
        val trimmed = rawText.trimStart('\uFEFF').trim()
        require(trimmed.isNotEmpty()) { com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportEmpty }

        if (trimmed.startsWith("<") && trimmed.contains("<KeePassFile", ignoreCase = true)) {
            val batch = parseKeePassXml(trimmed)
            return buildDryRunOutcome(batch, existingNotes, baseTimestampMs, existingPasskeyIds)
        }

        if (trimmed.startsWith("{")) {
            val jsonObj = runCatching { CryptoJson.compact.decodeFromString<JsonElement>(trimmed) }.getOrNull() as? JsonObject
                ?: throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportJsonUnrecognized)
            return when (val jsonOutcome = parseJsonVaultObject(jsonObj, source)) {
                is JsonParseResult.Batch -> buildDryRunOutcome(jsonOutcome.batch, existingNotes, baseTimestampMs, existingPasskeyIds)
                is JsonParseResult.Encrypted -> ThirdPartyVaultImportOutcome.UnsupportedEncrypted(
                    detectedSource = jsonOutcome.source,
                    guideMessage = jsonOutcome.guideMessage
                )
            }
        }

        val batch = parseCsvVault(trimmed, source)
        return buildDryRunOutcome(batch, existingNotes, baseTimestampMs, existingPasskeyIds)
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
                            val entryText = try {
                                totalReadBytes += entryBytes.size
                                decodeTextStrictBom(entryBytes).trim()
                            } finally {
                                AesGcmCipher.wipe(entryBytes)
                            }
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
        return try {
            while (true) {
                val read = zis.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportZipTooLarge)
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } finally {
            AesGcmCipher.wipe(buf)
        }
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
            if ((obj["encrypted"] as? JsonPrimitive)?.booleanOrNull == true) {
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

        // 3. 账户数组结构：区分 1Password export.data 与 FIDO CXF（Credential Exchange Format）
        if (obj.containsKey("accounts") && obj["accounts"] is JsonArray) {
            val first = (obj["accounts"] as JsonArray).firstOrNull() as? JsonObject
            val is1Pux = first != null && (first.containsKey("vaults") || first.containsKey("attrs"))
            val isFidoCxf = source == ThirdPartyVaultSource.FIDO_CXF ||
                obj.containsKey("header") ||
                (first != null && (first.containsKey("items") || first.containsKey("collections")))
            if (is1Pux && source != ThirdPartyVaultSource.FIDO_CXF) {
                return JsonParseResult.Batch(parse1PuxVaultObject(obj))
            }
            if (isFidoCxf) {
                return JsonParseResult.Batch(parseFidoCxfJsonObject(obj))
            }
            if (source == ThirdPartyVaultSource.ONEPASSWORD) {
                return JsonParseResult.Batch(parse1PuxVaultObject(obj))
            }
        }

        // 4. Records 数组结构
        if (obj.containsKey("records") && obj["records"] is JsonArray) {
            return JsonParseResult.Batch(parseKeeperJsonObject(obj))
        }

        // 5. 加密 FIDO CXF（HPKE 封装）友好拦截：置于标准结构之后防止误伤常规 JSON
        if ((obj.containsKey("hpke") || obj.containsKey("payload")) &&
            (obj.containsKey("version") || obj.containsKey("exporter") || source == ThirdPartyVaultSource.FIDO_CXF)
        ) {
            return JsonParseResult.Encrypted(
                source = ThirdPartyVaultSource.FIDO_CXF,
                guideMessage = s.errImportEncryptedJsonUnsupported
            )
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
        val passkeys = mutableListOf<RawPasskeyImportItem>()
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

            val itemPasskeys = parseBitwardenFido2Credentials(
                array = login["fido2Credentials"] as? JsonArray,
                fallbackUserName = username,
                fallbackRpName = title
            )

            val hasAccountData = username.isNotEmpty() || password.isNotEmpty() || totp != null || extraParts.isNotEmpty()
            val hasLoginData = title.isNotEmpty() || hasAccountData || uris.isNotEmpty()
            if (!hasLoginData && itemPasskeys.isEmpty()) {
                skipped++
                continue
            }
            if (itemPasskeys.isNotEmpty() && !hasAccountData) {
                // 纯 Passkey 条目无真实账密/TOTP/备注时不创建无法保存的空壳账号，直接独立导入
                for (pk in itemPasskeys) {
                    passkeys.add(RawPasskeyImportItem(record = pk, ownerRecordIndex = null))
                }
            } else if (hasLoginData) {
                val recordIdx = records.size
                records.add(
                    RawVaultLoginRecord(
                        title = title.ifEmpty { itemPasskeys.firstOrNull()?.rpId.orEmpty() },
                        account = username.ifEmpty { itemPasskeys.firstOrNull()?.userName.orEmpty() },
                        password = password,
                        rawUris = uris,
                        extra = extraParts.joinToString("\n"),
                        category = folderName,
                        rawTotp = totp
                    )
                )
                for (pk in itemPasskeys) {
                    passkeys.add(RawPasskeyImportItem(record = pk, ownerRecordIndex = recordIdx))
                }
            } else {
                for (pk in itemPasskeys) {
                    passkeys.add(RawPasskeyImportItem(record = pk, ownerRecordIndex = null))
                }
            }
        }
        return RawParseBatch(ThirdPartyVaultSource.BITWARDEN, records, skipped, passkeys)
    }

    private fun parseBitwardenFido2Credentials(
        array: JsonArray?,
        fallbackUserName: String,
        fallbackRpName: String
    ): List<PasskeyImportRecord> {
        if (array == null || array.isEmpty()) return emptyList()
        val result = mutableListOf<PasskeyImportRecord>()
        for (elem in array) {
            val fido = elem as? JsonObject ?: continue
            val rawCredId = fido.str("credentialId") ?: continue
            val credId = normalizeExternalCredentialId(rawCredId) ?: continue
            val rawRpId = fido.str("rpId") ?: continue
            val rpId = PasskeyCryptoEngine.normalizeRpId(rawRpId)
            if (!PasskeyOriginVerifier.isValidRpIdSyntax(rpId)) continue
            val declaredKeyAlg = fido.str("keyAlgorithm")?.trim()?.takeIf { it.isNotEmpty() }
            val declaredCurve = fido.str("keyCurve")?.trim()?.takeIf { it.isNotEmpty() }
            val rawKey = fido.str("keyValue") ?: continue
            val (canonicalPkcs8, alg) = decodeAndValidateExternalPrivateKey(rawKey) ?: continue
            if (!matchesBitwardenKeyMetadata(alg, declaredKeyAlg, declaredCurve)) continue
            val userName = fido.str("userName")?.trim().orEmpty().ifEmpty { fallbackUserName }
                .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
            val userDisplayName = fido.str("userDisplayName")?.trim().orEmpty().ifEmpty { userName }
                .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
            val rawUserHandle = fido.str("userHandle")
            val userHandle = normalizeExternalUserHandle(rawUserHandle, userName.ifEmpty { credId })
            val rpName = fido.str("rpName")?.trim().orEmpty().ifEmpty { fallbackRpName.ifEmpty { rpId } }
                .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
            val counter = (fido.flexibleLong("counter") ?: 0L).coerceIn(0L, 0xFFFF_FFFFL)
            val createdAt = parseTimestampFlexible(fido["creationDate"]) ?: 0L
            result.add(
                PasskeyImportRecord(
                    credentialId = credId,
                    rpId = rpId,
                    rpName = rpName,
                    userHandle = userHandle,
                    userName = userName,
                    userDisplayName = userDisplayName,
                    privateKeyPkcs8Base64 = canonicalPkcs8,
                    origin = null,
                    entryId = null,
                    algorithm = alg,
                    signCount = counter,
                    createdAt = createdAt,
                    lastUsedAt = 0L
                )
            )
        }
        return result
    }

    private fun matchesBitwardenKeyMetadata(
        detectedAlg: Int,
        declaredKeyAlg: String?,
        declaredCurve: String?
    ): Boolean {
        if (declaredKeyAlg != null) {
            val upper = declaredKeyAlg.uppercase(Locale.US)
            val expectedAlg = when (upper) {
                "ECDSA", "ES256" -> PasskeyCryptoEngine.COSE_ALG_ES256
                "EDDSA", "ED25519" -> PasskeyCryptoEngine.COSE_ALG_EDDSA
                "RSASSA-PKCS1-V1_5", "RS256" -> PasskeyCryptoEngine.COSE_ALG_RS256
                else -> return false
            }
            if (expectedAlg != detectedAlg) return false
        }
        if (declaredCurve != null) {
            val upper = declaredCurve.uppercase(Locale.US)
            val curveMatches = when (detectedAlg) {
                PasskeyCryptoEngine.COSE_ALG_ES256 -> upper == "P-256" || upper == "SECP256R1"
                PasskeyCryptoEngine.COSE_ALG_EDDSA -> upper == "ED25519"
                else -> false
            }
            if (!curveMatches) return false
        }
        return true
    }

    /**
     * 解析标准 FIDO CXF (Credential Exchange Format) 未加密 JSON：
     * - 兼容 basic-auth + totp + note + passkey 混合条目及纯 Passkey 零账密条目
     * - 双向兼容 CXF 1.0 Collection.items / subCollections 与 Item.collections 分类关联
     * - 支持 PKCS#8 (Base64URL/PEM) 与 JWK (EC P-256 / Ed25519) 私钥离线转标准 PKCS#8 DER
     */
    private fun parseFidoCxfJsonObject(obj: JsonObject): RawParseBatch {
        val records = mutableListOf<RawVaultLoginRecord>()
        val passkeys = mutableListOf<RawPasskeyImportItem>()
        var skipped = 0
        val accounts = obj["accounts"] as? JsonArray ?: JsonArray(emptyList())
        for (accElem in accounts) {
            val acc = accElem as? JsonObject ?: continue
            val collectionNames = mutableMapOf<String, String>()
            val itemToCollectionName = mutableMapOf<String, String>()
            collectCxfCollections(
                collections = acc["collections"] as? JsonArray,
                collectionNames = collectionNames,
                itemToCollectionName = itemToCollectionName,
                depth = 0
            )
            val items = acc["items"] as? JsonArray ?: continue
            for (iElem in items) {
                val item = iElem as? JsonObject ?: continue
                val itemId = item.str("id")?.trim()
                val title = item.str("title")?.trim().orEmpty()
                val extraParts = mutableListOf<String>()
                item.str("note")?.trim()?.takeIf { it.isNotEmpty() }?.let { extraParts.add(it) }
                val category = itemId?.let { itemToCollectionName[it] }
                    ?: (item["collections"] as? JsonArray)
                        ?.firstOrNull()
                        ?.let { (it as? JsonPrimitive)?.contentOrNull }
                        ?.let { collectionNames[it] }
                        .orEmpty()

                val uris = mutableListOf<String>()
                val scopeObj = item["scope"] as? JsonObject
                (scopeObj?.get("urls") as? JsonArray)?.forEach { u ->
                    (u as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { uris.add(it) }
                }
                (scopeObj?.get("androidApps") as? JsonArray)?.forEach { a ->
                    val pkg = (a as? JsonObject)?.let { appObj ->
                        appObj.str("bundleId")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: appObj.str("packageName")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: appObj.str("id")?.trim()?.takeIf { it.isNotEmpty() }
                    } ?: (a as? JsonPrimitive)?.contentOrNull?.trim()
                    if (!pkg.isNullOrEmpty()) {
                        uris.add(if (pkg.startsWith("androidapp://")) pkg else "androidapp://$pkg")
                    }
                }

                var hasBasicAuth = false
                var username = ""
                var password = ""
                var totpUri: String? = null
                val itemPasskeys = mutableListOf<PasskeyImportRecord>()

                val creds = item["credentials"] as? JsonArray ?: JsonArray(emptyList())
                // 第一趟先解析 basic-auth 与 note，确保后续 totp/passkey 无论数组顺序如何均可继承真实用户名
                for (cElem in creds) {
                    val cred = cElem as? JsonObject ?: continue
                    when (cred.str("type")?.lowercase(Locale.US)) {
                        "basic-auth" -> {
                            val u = extractCxfFieldValue(cred["username"]).trim()
                            val p = extractCxfFieldValue(cred["password"])
                            if (u.isNotEmpty() || p.isNotEmpty()) {
                                hasBasicAuth = true
                            }
                            if (username.isEmpty() && u.isNotEmpty()) username = u
                            if (password.isEmpty() && p.isNotEmpty()) password = p
                            (cred["urls"] as? JsonArray)?.forEach { uEl ->
                                (uEl as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { uris.add(it) }
                            }
                        }
                        "note" -> {
                            val content = extractCxfFieldValue(cred["content"] ?: cred["value"]).trim()
                            if (content.isNotEmpty()) extraParts.add(content)
                        }
                    }
                }
                val itemCreationAt = item["creationAt"]
                for (cElem in creds) {
                    val cred = cElem as? JsonObject ?: continue
                    when (cred.str("type")?.lowercase(Locale.US)) {
                        "totp" -> {
                            if (totpUri == null) {
                                totpUri = parseCxfTotpCredential(cred, title, username)
                            }
                        }
                        "passkey" -> {
                            parseCxfPasskeyCredential(
                                cred = cred,
                                fallbackRpName = title,
                                fallbackUserName = username,
                                fallbackCreationElem = itemCreationAt
                            )?.let { itemPasskeys.add(it) }
                        }
                    }
                }

                val hasLoginEntry = hasBasicAuth || totpUri != null
                if (!hasLoginEntry && itemPasskeys.isEmpty()) {
                    skipped++
                    continue
                }
                if (hasLoginEntry) {
                    val recordIdx = records.size
                    records.add(
                        RawVaultLoginRecord(
                            title = title.ifEmpty { itemPasskeys.firstOrNull()?.rpId.orEmpty() },
                            account = username.ifEmpty { itemPasskeys.firstOrNull()?.userName.orEmpty() },
                            password = password,
                            rawUris = uris.distinct(),
                            extra = extraParts.joinToString("\n"),
                            category = category,
                            rawTotp = totpUri
                        )
                    )
                    for (pk in itemPasskeys) {
                        passkeys.add(RawPasskeyImportItem(record = pk, ownerRecordIndex = recordIdx))
                    }
                } else {
                    for (pk in itemPasskeys) {
                        passkeys.add(RawPasskeyImportItem(record = pk, ownerRecordIndex = null))
                    }
                }
            }
        }
        return RawParseBatch(ThirdPartyVaultSource.FIDO_CXF, records, skipped, passkeys)
    }

    private fun collectCxfCollections(
        collections: JsonArray?,
        collectionNames: MutableMap<String, String>,
        itemToCollectionName: MutableMap<String, String>,
        depth: Int
    ) {
        if (collections == null || depth > MAX_CXF_COLLECTION_DEPTH) return
        for (cElem in collections) {
            val c = cElem as? JsonObject ?: continue
            val id = c.str("id")?.trim()
            val name = c.str("title")?.trim()?.takeIf { it.isNotEmpty() }
                ?: c.str("name")?.trim()?.takeIf { it.isNotEmpty() }
            if (!id.isNullOrEmpty() && !name.isNullOrEmpty()) {
                collectionNames[id] = name
            }
            if (!name.isNullOrEmpty()) {
                (c["items"] as? JsonArray)?.forEach { linked ->
                    val linkedItemId = when (linked) {
                        is JsonObject -> linked.str("item")?.trim()?.takeIf { it.isNotEmpty() }
                            ?: linked.str("id")?.trim()?.takeIf { it.isNotEmpty() }
                        is JsonPrimitive -> linked.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                        else -> null
                    }
                    if (!linkedItemId.isNullOrEmpty() && linkedItemId !in itemToCollectionName) {
                        itemToCollectionName[linkedItemId] = name
                    }
                }
            }
            collectCxfCollections(
                collections = c["subCollections"] as? JsonArray,
                collectionNames = collectionNames,
                itemToCollectionName = itemToCollectionName,
                depth = depth + 1
            )
        }
    }

    private fun extractCxfFieldValue(elem: JsonElement?): String = when (elem) {
        is JsonPrimitive -> elem.contentOrNull.orEmpty()
        is JsonObject -> elem.str("value").orEmpty()
        else -> ""
    }

    private fun parseCxfTotpCredential(cred: JsonObject, fallbackTitle: String, fallbackUser: String): String? {
        val rawUri = cred.str("uri")?.trim()
        if (!rawUri.isNullOrEmpty()) return rawUri
        val rawSecret = cred.str("secret")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val secret = Base32Codec.normalize(rawSecret)
        if (secret.length < 8 || !Base32Codec.isValid(secret)) return null
        val digits = (cred.int("digits") ?: 6).coerceIn(6, 8)
        val period = (cred.int("period") ?: 30).coerceIn(15, 120)
        val issuer = cred.str("issuer")?.trim().orEmpty().ifEmpty { fallbackTitle }
        val account = cred.str("username")?.trim().orEmpty().ifEmpty { fallbackUser }
        val algo = com.jc.laclave.core.totp.TotpAlgorithm.fromStringOrNull(cred.str("algorithm"))
            ?: com.jc.laclave.core.totp.TotpAlgorithm.SHA1
        return OtpAuthParser.toCanonicalUri(
            TotpConfig(
                secret = secret,
                issuer = issuer,
                account = account,
                algorithm = algo,
                digits = digits,
                period = period
            )
        )
    }

    private fun parseCxfPasskeyCredential(
        cred: JsonObject,
        fallbackRpName: String,
        fallbackUserName: String,
        fallbackCreationElem: JsonElement? = null
    ): PasskeyImportRecord? {
        val rawCredId = cred.str("credentialId") ?: return null
        val credId = normalizeExternalCredentialId(rawCredId) ?: return null
        val rawRpId = cred.str("rpId") ?: return null
        val rpId = PasskeyCryptoEngine.normalizeRpId(rawRpId)
        if (!PasskeyOriginVerifier.isValidRpIdSyntax(rpId)) return null
        val keyElem = cred["key"] ?: return null
        val (canonicalPkcs8, alg) = when (keyElem) {
            is JsonPrimitive -> decodeAndValidateExternalPrivateKey(keyElem.contentOrNull.orEmpty())
            is JsonObject -> decodeJwkPrivateKeyToPkcs8(keyElem)
            else -> null
        } ?: return null

        val userName = (cred.str("userName") ?: cred.str("username"))?.trim().orEmpty()
            .ifEmpty { fallbackUserName }
            .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
        val userDisplayName = cred.str("userDisplayName")?.trim().orEmpty()
            .ifEmpty { userName }
            .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
        val userHandle = normalizeExternalUserHandle(cred.str("userHandle"), userName.ifEmpty { credId })
        val rpName = cred.str("rpName")?.trim().orEmpty()
            .ifEmpty { fallbackRpName.ifEmpty { rpId } }
            .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
        val createdAt = parseTimestampFlexible(
            cred["creationAt"] ?: cred["creationTimestamp"] ?: cred["creationDate"] ?: fallbackCreationElem
        ) ?: 0L
        return PasskeyImportRecord(
            credentialId = credId,
            rpId = rpId,
            rpName = rpName,
            userHandle = userHandle,
            userName = userName,
            userDisplayName = userDisplayName,
            privateKeyPkcs8Base64 = canonicalPkcs8,
            origin = null,
            entryId = null,
            algorithm = alg,
            signCount = 0L,
            createdAt = createdAt,
            lastUsedAt = 0L
        )
    }

    private fun decodeJwkPrivateKeyToPkcs8(jwk: JsonObject): Pair<String, Int>? {
        val use = jwk.str("use")?.trim()?.takeIf { it.isNotEmpty() }
        if (use != null && !use.equals("sig", ignoreCase = true)) return null
        val declaredAlg = jwk.str("alg")?.trim()?.takeIf { it.isNotEmpty() }
        val kty = jwk.str("kty")?.uppercase(Locale.US) ?: return null
        val crv = jwk.str("crv") ?: return null
        val dRaw = jwk.str("d") ?: return null
        val dBytes = runCatching { WebAuthnCodec.decodeBase64Flexible(dRaw) }.getOrNull() ?: return null
        var der: ByteArray? = null
        return try {
            val pair = when {
                kty == "EC" && (crv.equals("P-256", ignoreCase = true) || crv.equals("secp256r1", ignoreCase = true)) -> {
                    if (declaredAlg != null && !declaredAlg.equals("ES256", ignoreCase = true)) return null
                    der = PasskeyCryptoEngine.ecP256PrivateDToPkcs8(dBytes)
                    der?.let { WebAuthnCodec.encodeBase64UrlNoPad(it) to PasskeyCryptoEngine.COSE_ALG_ES256 }
                }
                kty == "OKP" && crv.equals("Ed25519", ignoreCase = true) -> {
                    if (declaredAlg != null &&
                        !declaredAlg.equals("EdDSA", ignoreCase = true) &&
                        !declaredAlg.equals("Ed25519", ignoreCase = true)
                    ) return null
                    der = PasskeyCryptoEngine.ed25519SeedToPkcs8(dBytes)
                    der?.let { WebAuthnCodec.encodeBase64UrlNoPad(it) to PasskeyCryptoEngine.COSE_ALG_EDDSA }
                }
                else -> null
            }
            pair
        } finally {
            AesGcmCipher.wipe(dBytes)
            AesGcmCipher.wipe(der)
        }
    }

    private fun decodeAndValidateExternalPrivateKey(rawKey: String): Pair<String, Int>? {
        val isSec1EcPem = rawKey.contains("BEGIN EC PRIVATE KEY", ignoreCase = true)
        val stripped = rawKey
            .replace(Regex("-----BEGIN [^-]+-----"), "")
            .replace(Regex("-----END [^-]+-----"), "")
            .trim()
        if (stripped.isEmpty()) return null
        val keyBytes = runCatching { WebAuthnCodec.decodeBase64Flexible(stripped) }.getOrNull() ?: return null
        if (keyBytes.size > PasskeyCryptoEngine.MAX_PKCS8_BYTES) {
            AesGcmCipher.wipe(keyBytes)
            return null
        }
        return try {
            val alg = PasskeyCryptoEngine.detectAlgorithmFromPkcs8(keyBytes)
            if (alg != null) {
                WebAuthnCodec.encodeBase64UrlNoPad(keyBytes) to alg
            } else if (isSec1EcPem) {
                convertSec1P256ToPkcs8(keyBytes)
            } else {
                null
            }
        } finally {
            AesGcmCipher.wipe(keyBytes)
        }
    }

    /**
     * 兼容 RFC 5915 SEC1 EC P-256 私钥 DER（-----BEGIN EC PRIVATE KEY-----），提取 32B 标量转为标准 PKCS#8
     */
    private fun convertSec1P256ToPkcs8(sec1Der: ByteArray): Pair<String, Int>? {
        if (sec1Der.size < 39 || sec1Der.size > 256 || sec1Der[0] != 0x30.toByte()) return null
        var idx = 1
        val lenByte = sec1Der[idx].toInt() and 0xFF
        idx += if (lenByte < 0x80) 1 else if (lenByte == 0x81) 2 else return null
        // version INTEGER 1: 02 01 01
        if (idx + 5 > sec1Der.size ||
            sec1Der[idx] != 0x02.toByte() ||
            sec1Der[idx + 1] != 0x01.toByte() ||
            sec1Der[idx + 2] != 0x01.toByte()
        ) return null
        idx += 3
        // privateKey OCTET STRING (32B): 04 20 <32 bytes>
        if (idx + 2 + 32 > sec1Der.size ||
            sec1Der[idx] != 0x04.toByte() ||
            sec1Der[idx + 1] != 0x20.toByte()
        ) return null
        val scalar = sec1Der.copyOfRange(idx + 2, idx + 34)
        // 若存在显式 [0] 曲线参数标签则强制核验为 P-256 OID
        val afterScalar = idx + 34
        if (afterScalar < sec1Der.size && sec1Der[afterScalar] == 0xA0.toByte()) {
            var hasP256Oid = false
            val limit = sec1Der.size - P256_OID_BYTES.size
            for (p in afterScalar..limit) {
                var matched = true
                for (j in P256_OID_BYTES.indices) {
                    if (sec1Der[p + j] != P256_OID_BYTES[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) {
                    hasP256Oid = true
                    break
                }
            }
            if (!hasP256Oid) {
                AesGcmCipher.wipe(scalar)
                return null
            }
        }
        var pkcs8: ByteArray? = null
        return try {
            pkcs8 = PasskeyCryptoEngine.ecP256PrivateDToPkcs8(scalar) ?: return null
            WebAuthnCodec.encodeBase64UrlNoPad(pkcs8) to PasskeyCryptoEngine.COSE_ALG_ES256
        } finally {
            AesGcmCipher.wipe(scalar)
            AesGcmCipher.wipe(pkcs8)
        }
    }

    private fun normalizeExternalCredentialId(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val strippedPrefix = when {
            trimmed.startsWith("b64url.", ignoreCase = true) -> trimmed.substring(7)
            trimmed.startsWith("b64.", ignoreCase = true) -> trimmed.substring(4)
            else -> null
        }
        if (strippedPrefix != null) {
            val decoded = runCatching { WebAuthnCodec.decodeBase64Flexible(strippedPrefix) }.getOrNull() ?: return null
            if (decoded.size !in 1..PasskeyCryptoEngine.MAX_CREDENTIAL_ID_BYTES) return null
            return WebAuthnCodec.encodeBase64UrlNoPad(decoded)
        }
        if (trimmed.length == 36 && trimmed[8] == '-' && trimmed[13] == '-' && trimmed[18] == '-' && trimmed[23] == '-') {
            val uuidBytes = runCatching {
                val u = UUID.fromString(trimmed)
                ByteBuffer.allocate(16).putLong(u.mostSignificantBits).putLong(u.leastSignificantBits).array()
            }.getOrNull() ?: return null
            return WebAuthnCodec.encodeBase64UrlNoPad(uuidBytes)
        }
        val decoded = runCatching { WebAuthnCodec.decodeBase64Flexible(trimmed) }.getOrNull() ?: return null
        if (decoded.size !in 1..PasskeyCryptoEngine.MAX_CREDENTIAL_ID_BYTES) return null
        return WebAuthnCodec.encodeBase64UrlNoPad(decoded)
    }

    private fun normalizeExternalUserHandle(raw: String?, fallbackSeed: String): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isNotEmpty()) {
            val decoded = runCatching { WebAuthnCodec.decodeBase64Flexible(trimmed) }.getOrNull()
            if (decoded != null && decoded.size in 1..PasskeyCryptoEngine.MAX_USER_HANDLE_BYTES) {
                return WebAuthnCodec.encodeBase64UrlNoPad(decoded)
            }
            val utf8Bytes = trimmed.toByteArray(Charsets.UTF_8)
            return WebAuthnCodec.encodeBase64UrlNoPad(
                utf8Bytes.copyOfRange(0, minOf(utf8Bytes.size, PasskeyCryptoEngine.MAX_USER_HANDLE_BYTES))
            )
        }
        val seedBytes = fallbackSeed.ifBlank { "user" }.toByteArray(Charsets.UTF_8)
        return WebAuthnCodec.encodeBase64UrlNoPad(
            seedBytes.copyOfRange(0, minOf(seedBytes.size, PasskeyCryptoEngine.MAX_USER_HANDLE_BYTES))
        )
    }

    private fun parseTimestampFlexible(elem: JsonElement?): Long? {
        val prim = elem as? JsonPrimitive ?: return null
        prim.longOrNull?.let { num ->
            val ms = if (num in 1L..9_999_999_999L) num * 1000L else num
            return ms.takeIf { it in 1L..MAX_VALID_TIMESTAMP_MS }
        }
        val text = prim.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        text.toLongOrNull()?.let { num ->
            val ms = if (num in 1L..9_999_999_999L) num * 1000L else num
            return ms.takeIf { it in 1L..MAX_VALID_TIMESTAMP_MS }
        }
        // 将 ISO-8601 任意位数小数秒（含 .NET/Bitwarden 7 位 100ns 刻度）统一规范为 3 位毫秒，避免 SimpleDateFormat .SSS 解析漂移
        val normalizedText = ISO_FRACTION_REGEX.replace(text) { m ->
            val digits = m.groupValues[1].substring(1)
            "." + digits.padEnd(3, '0').take(3)
        }
        val patterns = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX"
        )
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(normalizedText)?.time
            }.getOrNull()
            if (parsed != null && parsed in 1L..MAX_VALID_TIMESTAMP_MS) return parsed
        }
        return null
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
                    val trashed = (item["trashed"] as? JsonPrimitive)?.booleanOrNull == true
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

                    val firstTag = ((overview?.get("tags") as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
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
                    (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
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
            val folder = ((item["folders"] as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.contentOrNull?.let { folderNames[it] }.orEmpty()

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
        val passkeys = mutableListOf<RawPasskeyImportItem>()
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
                            if (groupNameStack.size >= MAX_KEEPASS_GROUP_DEPTH) {
                                throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errImportXmlCorrupt)
                            }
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
                                val entryPasskey = parseKeePassEntryPasskey(
                                    fields = currentFields,
                                    fallbackTitle = title,
                                    fallbackUser = user
                                )
                                val cleanTotp = totp?.trim()?.takeIf { it.isNotEmpty() }
                                val hasRealAccountFields = user.isNotEmpty() || pwd.isNotEmpty() || cleanTotp != null || notes.isNotEmpty()
                                val hasLoginFields = title.isNotEmpty() || hasRealAccountFields || url.isNotEmpty()
                                if (entryPasskey != null && !hasRealAccountFields) {
                                    passkeys.add(RawPasskeyImportItem(record = entryPasskey, ownerRecordIndex = null))
                                } else if (hasLoginFields) {
                                    val recIdx = records.size
                                    records.add(
                                        RawVaultLoginRecord(
                                            title = title,
                                            account = user,
                                            password = pwd,
                                            rawUris = if (url.isNotEmpty()) listOf(url) else emptyList(),
                                            extra = notes,
                                            category = groupName,
                                            rawTotp = cleanTotp
                                        )
                                    )
                                    if (entryPasskey != null) {
                                        passkeys.add(RawPasskeyImportItem(record = entryPasskey, ownerRecordIndex = recIdx))
                                    }
                                } else if (entryPasskey != null) {
                                    passkeys.add(RawPasskeyImportItem(record = entryPasskey, ownerRecordIndex = null))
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

        return RawParseBatch(ThirdPartyVaultSource.KEEPASS, records, skipped, passkeys)
    }

    private fun parseKeePassEntryPasskey(
        fields: Map<String, String>,
        fallbackTitle: String,
        fallbackUser: String
    ): PasskeyImportRecord? {
        val rawCredId = fields["KPEX_PASSKEY_CREDENTIAL_ID"]?.trim().orEmpty()
        val rawPem = (fields["KPEX_PASSKEY_PRIVATE_KEY_PEM"] ?: fields["KPEX_PASSKEY_PRIVATE_KEY"])?.trim().orEmpty()
        val rawRpId = (fields["KPEX_PASSKEY_RELYING_PARTY"] ?: fields["KPEX_PASSKEY_RP_ID"])?.trim().orEmpty()
        if (rawCredId.isEmpty() || rawPem.isEmpty() || rawRpId.isEmpty()) return null
        val credId = normalizeExternalCredentialId(rawCredId) ?: return null
        val rpId = PasskeyCryptoEngine.normalizeRpId(rawRpId)
        if (!PasskeyOriginVerifier.isValidRpIdSyntax(rpId)) return null
        val (canonicalPkcs8, alg) = decodeAndValidateExternalPrivateKey(rawPem) ?: return null
        val userName = fields["KPEX_PASSKEY_USERNAME"]?.trim().orEmpty().ifEmpty { fallbackUser }
            .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
        val userDisplayName = fields["KPEX_PASSKEY_USER_DISPLAY_NAME"]?.trim().orEmpty().ifEmpty { userName }
            .take(PasskeyCryptoEngine.MAX_METADATA_LENGTH)
        val userHandle = normalizeExternalUserHandle(fields["KPEX_PASSKEY_USER_HANDLE"], userName.ifEmpty { credId })
        return PasskeyImportRecord(
            credentialId = credId,
            rpId = rpId,
            rpName = fallbackTitle.ifEmpty { rpId }.take(PasskeyCryptoEngine.MAX_METADATA_LENGTH),
            userHandle = userHandle,
            userName = userName,
            userDisplayName = userDisplayName,
            privateKeyPkcs8Base64 = canonicalPkcs8,
            origin = null,
            entryId = null,
            algorithm = alg,
            signCount = 0L,
            createdAt = 0L,
            lastUsedAt = 0L
        )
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
                        arr.forEach { el -> (el as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { rawUris.add(it) } }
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
        baseTimestampMs: Long,
        existingPasskeyIds: Set<String> = emptySet()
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
        val seenNewIdByExactKey = HashMap<String, Long>()
        val recordIndexToNoteId = HashMap<Int, Long>()
        val noteIdToPreviewIdx = HashMap<Long, Int>()

        var duplicateCount = 0
        var totpCount = 0
        var autofillUriCount = 0
        val previewItems = mutableListOf<ThirdPartyVaultPreviewItem>()

        for ((recordIdx, raw) in batch.records.withIndex()) {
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
                recordIndexToNoteId[recordIdx] = exactExisting.id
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
            val prevNewId = seenNewIdByExactKey[exactNewKey]
            if (prevNewId != null) {
                recordIndexToNoteId[recordIdx] = prevNewId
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
            seenNewIdByExactKey[exactNewKey] = dto.id
            recordIndexToNoteId[recordIdx] = dto.id
            newNotes.add(dto)
            if (canonicalTotpUri != null) totpCount++
            autofillUriCount += normalizedUris.size
            noteIdToPreviewIdx[dto.id] = previewItems.size
            previewItems.add(
                ThirdPartyVaultPreviewItem(
                    title = dto.title,
                    account = dto.account,
                    category = dto.category,
                    uriCount = dto.uris.size,
                    hasTotp = dto.totpUri != null,
                    hasPasskey = false
                )
            )
        }

        // 过滤、去重并解析 Passkey 与归属账号 ID 映射
        val stagedPasskeys = mutableListOf<StagedThirdPartyPasskey>()
        val seenPasskeyIds = HashSet<String>(existingPasskeyIds)
        for (rawPk in batch.passkeys) {
            val rec = rawPk.record
            val normalizedId = runCatching { WebAuthnCodec.normalizeBase64UrlNoPad(rec.credentialId) }.getOrNull()
                ?: continue
            if (!seenPasskeyIds.add(normalizedId)) {
                duplicateCount++
                continue
            }
            val pkcs8Bytes = runCatching { WebAuthnCodec.decodeBase64Flexible(rec.privateKeyPkcs8Base64) }.getOrNull()
                ?: continue
            val valid = try {
                PasskeyCryptoEngine.validatePkcs8PrivateKey(pkcs8Bytes, rec.algorithm)
            } finally {
                AesGcmCipher.wipe(pkcs8Bytes)
            }
            if (!valid) continue
            val ownerNoteId = rawPk.ownerRecordIndex?.let { recordIndexToNoteId[it] }
            stagedPasskeys.add(
                StagedThirdPartyPasskey(
                    record = rec.copy(credentialId = normalizedId, entryId = ownerNoteId),
                    ownerNoteId = ownerNoteId
                )
            )
            val existingPreviewIdx = ownerNoteId?.let { noteIdToPreviewIdx[it] }
            if (existingPreviewIdx != null) {
                previewItems[existingPreviewIdx] = previewItems[existingPreviewIdx].copy(hasPasskey = true)
            } else {
                previewItems.add(
                    ThirdPartyVaultPreviewItem(
                        title = rec.rpId,
                        account = rec.userName.ifBlank { rec.userDisplayName },
                        category = "Passkey",
                        uriCount = 0,
                        hasTotp = false,
                        hasPasskey = true
                    )
                )
            }
        }

        return ThirdPartyVaultImportOutcome.Success(
            detectedSource = batch.detectedSource,
            newNotes = newNotes,
            enrichedNotes = enrichedById.values.toList(),
            duplicateCount = duplicateCount,
            skippedNonLoginCount = batch.skippedCount,
            totpCount = totpCount,
            autofillUriCount = autofillUriCount,
            previewItems = previewItems,
            passkeys = stagedPasskeys,
            passkeyCount = stagedPasskeys.size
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

    private fun JsonObject.flexibleLong(key: String): Long? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.longOrNull ?: prim.contentOrNull?.trim()?.toLongOrNull()
    }
}
