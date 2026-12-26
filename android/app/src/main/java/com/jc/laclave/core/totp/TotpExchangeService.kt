package com.jc.laclave.core.totp

import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.BackupCryptoDto
import com.jc.laclave.core.crypto.BackupKdfDto
import com.jc.laclave.core.crypto.CryptoJson
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.crypto.TotpBackupV1PackageDto
import com.jc.laclave.data.backup.BackupCryptoService
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

enum class TotpImportSource(val displayName: String, val fileExtensionsHint: String) {
    AUTO("通用自动识别", ".laclave-otp / .authpro / .2fas / .json / .txt / .1pux / .zip"),
    LACLAVE("La Clave", ".laclave-otp / .txt"),
    TWOFAS("2FAS", ".2fas / .json"),
    GOOGLE_AUTH("Google Authenticator", "QR Code / otpauth-migration:// / .txt"),
    STRATUM("Stratum (Authenticator Pro)", ".authpro / .json"),
    AEGIS("Aegis Authenticator", ".json / .txt"),
    BITWARDEN("Bitwarden / Keyguard", ".json"),
    LASTPASS("LastPass Authenticator", ".json"),
    ONEPASSWORD("1Password", ".1pux / .csv"),
    PROTON("Proton Authenticator / Pass", ".json"),
    ENTE_AUTH("Ente Auth", ".txt / .json"),
    ANDOTP("andOTP", ".json / .aes"),
    RAIVO("Raivo OTP", ".zip / .json"),
    GENERIC_OTPAUTH("通用 OTPAuth 文本", ".txt")
}

sealed class TotpImportOutcome {
    data class Success(
        val configs: List<TotpConfig>,
        val skippedCount: Int,
        val detectedSource: TotpImportSource
    ) : TotpImportOutcome()

    data class PasswordRequired(
        val detectedSource: TotpImportSource,
        val hint: String
    ) : TotpImportOutcome()

    data class UnsupportedEncrypted(
        val detectedSource: TotpImportSource,
        val guideMessage: String
    ) : TotpImportOutcome()
}

data class BoundNoteRef(
    val noteId: Long,
    val title: String,
    val account: String,
    val colorHex: String?
)

data class UnifiedTotpEntry(
    val fingerprint: String,
    val orderKey: String,
    val canonicalUri: String,
    val config: TotpConfig,
    val poolIds: List<Long>,
    val boundNotes: List<BoundNoteRef>
) {
    val isBound: Boolean get() = boundNotes.isNotEmpty()
}

/**
 * TOTP 独立加密/明文导出与 12 类主流来源多格式导入适配器
 */
@OptIn(ExperimentalEncodingApi::class)
object TotpExchangeService {

    const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
    const val MAX_KDF_ITERATIONS = 2_000_000
    const val MAX_ANDOTP_ITERATIONS = 500_000
    private const val TWOFAS_PBKDF2_ITERATIONS = 10_000
    private const val STRATUM_LEGACY_PBKDF2_ITERATIONS = 64_000
    private val STRATUM_STRONG_HEADER = "AUTHENTICATORPRO".toByteArray(Charsets.US_ASCII)
    private val STRATUM_LEGACY_HEADER = "AuthenticatorPro".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private val secureRandom = SecureRandom()

    fun dedupKey(config: TotpConfig): String {
        val secret = Base32Codec.normalize(config.secret)
        val issuer = config.issuer.trim().lowercase()
        val account = config.account.trim().lowercase()
        return "$secret|$issuer|$account"
    }

    /**
     * 严格密码学指纹（剥离可变的 issuer / account / HOTP counter），用于聚合去重、导出防重与绑定态同步
     */
    fun secretFingerprint(config: TotpConfig): String {
        val secret = Base32Codec.normalize(config.secret)
        if (config.isHotp) {
            return "$secret|${config.algorithm.uriName}|${config.digits}|hotp"
        }
        val base = "$secret|${config.algorithm.uriName}|${config.digits}|${config.period}"
        return if (config.isSteam) "$base|steam" else base
    }

    /**
     * 单向不可逆排序键（SHA-256），仅用于偏好持久化顺序索引，绝不落盘任何密钥明文
     */
    fun secretOrderKey(config: TotpConfig): String {
        return AesGcmCipher.computeSha256Hex("laclave_totp_order_v1|${secretFingerprint(config)}")
    }

    /**
     * 聚合已绑定账号 TOTP 与独立导入暂存池 TOTP（按密码学指纹去重，已绑定账号元数据优先）
     */
    fun buildUnifiedTotpEntries(
        notes: List<PassNoteDto>,
        importedTotps: List<ImportedTotpDto>
    ): List<UnifiedTotpEntry> {
        data class MutableAgg(
            val fingerprint: String,
            var config: TotpConfig,
            val poolIds: MutableList<Long> = mutableListOf(),
            val boundNotes: MutableList<BoundNoteRef> = mutableListOf()
        )
        val map = linkedMapOf<String, MutableAgg>()
        for (note in notes) {
            val rawUri = note.totpUri?.takeIf { it.isNotBlank() } ?: continue
            val parsed = OtpAuthParser.parseOtpAuthUri(rawUri) ?: continue
            val fp = secretFingerprint(parsed)
            val resolvedIssuer = parsed.issuer.ifBlank { note.title.trim() }
            val resolvedAccount = parsed.account.ifBlank { note.account.trim() }
            val filled = parsed.copy(issuer = resolvedIssuer, account = resolvedAccount)
            val ref = BoundNoteRef(
                noteId = note.id,
                title = note.title,
                account = note.account,
                colorHex = note.color
            )
            val existing = map[fp]
            if (existing == null) {
                map[fp] = MutableAgg(
                    fingerprint = fp,
                    config = filled,
                    boundNotes = mutableListOf(ref)
                )
            } else {
                existing.boundNotes.add(ref)
                existing.config = existing.config.copy(
                    issuer = existing.config.issuer.ifBlank { filled.issuer },
                    account = existing.config.account.ifBlank { filled.account },
                    counter = if (existing.config.isHotp) maxOf(existing.config.counter, filled.counter) else existing.config.counter
                )
            }
        }
        for (pooled in importedTotps) {
            val fp = secretFingerprint(pooled.config)
            val existing = map[fp]
            if (existing == null) {
                map[fp] = MutableAgg(
                    fingerprint = fp,
                    config = pooled.config,
                    poolIds = mutableListOf(pooled.id)
                )
            } else {
                existing.poolIds.add(pooled.id)
                existing.config = existing.config.copy(
                    issuer = existing.config.issuer.ifBlank { pooled.config.issuer },
                    account = existing.config.account.ifBlank { pooled.config.account },
                    counter = if (existing.config.isHotp) maxOf(existing.config.counter, pooled.config.counter) else existing.config.counter
                )
            }
        }
        return map.values.map { agg ->
            UnifiedTotpEntry(
                fingerprint = agg.fingerprint,
                orderKey = secretOrderKey(agg.config),
                canonicalUri = OtpAuthParser.toCanonicalUri(agg.config),
                config = agg.config,
                poolIds = agg.poolIds.toList(),
                boundNotes = agg.boundNotes.toList()
            )
        }
    }

    /**
     * 按持久化哈希顺序合并排序：失效/已删除项自动忽略（后续自动递进补位），新增项按四桶拼音追加于末尾
     */
    fun sortEntriesByQuickOrder(
        entries: List<UnifiedTotpEntry>,
        savedOrderKeys: List<String>
    ): List<UnifiedTotpEntry> {
        if (entries.size <= 1) return entries
        val rankMap = HashMap<String, Int>(savedOrderKeys.size)
        savedOrderKeys.forEachIndexed { idx, key ->
            if (key.isNotEmpty() && !rankMap.containsKey(key)) {
                rankMap[key] = idx
            }
        }
        return entries.sortedWith { a, b ->
            val ra = rankMap[a.orderKey]
            val rb = rankMap[b.orderKey]
            when {
                ra != null && rb != null -> ra.compareTo(rb)
                ra != null -> -1
                rb != null -> 1
                else -> {
                    val issuerCmp = VaultMatcher.compareIssuerAtoZPinyin(a.config.issuer, b.config.issuer)
                    if (issuerCmp != 0) return@sortedWith issuerCmp
                    val accCmp = a.config.account.lowercase().compareTo(b.config.account.lowercase())
                    if (accCmp != 0) return@sortedWith accCmp
                    a.fingerprint.compareTo(b.fingerprint)
                }
            }
        }
    }

    fun exportEncryptedTotp(configs: List<TotpConfig>, password: CharArray): String {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        require(configs.isNotEmpty()) { s.errTotpNoExportable }
        require(password.isNotEmpty() && password.any { !it.isWhitespace() }) { s.errTotpExportKeyEmpty }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val key = BackupCryptoService.deriveBackupKey(
            password = password,
            salt = salt,
            iterations = BackupCryptoService.BACKUP_PBKDF2_ITERATIONS
        )
        return try {
            val uris = configs.map { OtpAuthParser.toCanonicalUri(it) }
            val plaintext = CryptoJson.compact.encodeToString(uris)
            val encrypted = AesGcmCipher.encrypt(key, plaintext)
            val checksum = AesGcmCipher.computeSha256Hex(encrypted.ciphertext)

            // 写出前强制内存自解密闭环核验 (Pre-flight Self-Test)，杜绝生成死档
            val verifiedPlain = AesGcmCipher.decrypt(key, encrypted.ciphertext, encrypted.iv)
            if (AesGcmCipher.computeSha256Hex(plaintext) != AesGcmCipher.computeSha256Hex(verifiedPlain)) {
                throw IllegalStateException("TOTP 导出前一致性自检失败")
            }

            val pkg = TotpBackupV1PackageDto(
                format = "laclave_totp_backup",
                version = 1,
                createdAt = System.currentTimeMillis(),
                kdf = BackupKdfDto(
                    algorithm = "PBKDF2",
                    hash = "SHA-256",
                    iterations = BackupCryptoService.BACKUP_PBKDF2_ITERATIONS,
                    salt = Base64.encode(salt)
                ),
                crypto = BackupCryptoDto(
                    algorithm = "AES-256-GCM",
                    iv = encrypted.iv,
                    tagLength = encrypted.tagLength
                ),
                ciphertext = encrypted.ciphertext,
                checksum = checksum
            )
            CryptoJson.pretty.encodeToString(pkg)
        } finally {
            AesGcmCipher.wipe(key)
        }
    }

    fun exportPlainOtpAuth(configs: List<TotpConfig>): String {
        require(configs.isNotEmpty()) { com.jc.laclave.ui.i18n.AppStringsRegistry.current.errTotpNoExportable }
        return configs.joinToString("\n") { OtpAuthParser.toCanonicalUri(it) }
    }

    fun importFromText(
        rawText: String,
        source: TotpImportSource = TotpImportSource.AUTO,
        password: CharArray? = null
    ): TotpImportOutcome {
        val bytes = rawText.toByteArray(Charsets.UTF_8)
        return importFromBytes(bytes, source, password)
    }

    fun importFromBytes(
        rawBytes: ByteArray,
        source: TotpImportSource = TotpImportSource.AUTO,
        password: CharArray? = null
    ): TotpImportOutcome {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        require(rawBytes.isNotEmpty()) { s.errImportEmpty }
        require(rawBytes.size <= MAX_IMPORT_BYTES) { s.errTotpFileTooLarge }

        if (isZipBytes(rawBytes)) {
            return parseZipPayload(rawBytes, source)
        }

        // 先于 UTF-8 转码拦截 Stratum 二进制魔数头，避免破坏加密密文流
        if (hasPrefixBytes(rawBytes, STRATUM_STRONG_HEADER) && rawBytes.size > 60) {
            return TotpImportOutcome.UnsupportedEncrypted(
                detectedSource = TotpImportSource.STRATUM,
                guideMessage = s.errTotpUnsupportedStratumEncrypted
            )
        }
        if (hasPrefixBytes(rawBytes, STRATUM_LEGACY_HEADER) &&
            rawBytes.size >= 68 &&
            (rawBytes.size - 52) % 16 == 0
        ) {
            return parseLegacyEncryptedStratum(rawBytes, password)
        }

        val asText = rawBytes.toString(Charsets.UTF_8).trim()
        if (asText.isNotEmpty()) {
            if (source == TotpImportSource.ANDOTP && !asText.startsWith("[") && !asText.startsWith("{")) {
                return parseEncryptedAndOtp(rawBytes, password)
            }
            return parseTextPayload(asText, source, password, rawBytes)
        }

        return if (source == TotpImportSource.ANDOTP) {
            parseEncryptedAndOtp(rawBytes, password)
        } else {
            throw IllegalArgumentException(s.errTotpFormatUnrecognized)
        }
    }

    private fun parseZipPayload(zipBytes: ByteArray, source: TotpImportSource): TotpImportOutcome {
        var found1Pux: String? = null
        var foundRaivo: String? = null
        var foundTextFallback: String? = null
        var sawZipEntry = false

        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    sawZipEntry = true
                    if (!entry.isDirectory) {
                        val name = entry.name.lowercase()
                        val entryBytes = readZipEntryBounded(zis)
                        val entryText = entryBytes.toString(Charsets.UTF_8).trim()
                        when {
                            name.endsWith("export.data") -> found1Pux = entryText
                            name.endsWith("raivo-otp-export.json") ||
                                (source == TotpImportSource.RAIVO && name.endsWith(".json")) -> foundRaivo = entryText
                            name.endsWith(".json") || name.endsWith(".txt") -> {
                                if (foundTextFallback == null) foundTextFallback = entryText
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            if (e is IllegalArgumentException) throw e
            throw IllegalArgumentException(s.errTotpZipEncryptedHint)
        }

        if (!sawZipEntry) throw IllegalArgumentException(s.errTotpZipNoValidData)
        found1Pux?.let { return parse1PuxJson(it) }
        foundRaivo?.let { return parseRaivoJson(it) }
        foundTextFallback?.let { return parseTextPayload(it, source, null, it.toByteArray(Charsets.UTF_8)) }
        throw IllegalArgumentException(s.errTotpZipNoTotp)
    }

    private fun readZipEntryBounded(zis: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            total += read
            if (total > MAX_IMPORT_BYTES) {
                throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errTotpZipTooLarge)
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun parseTextPayload(
        text: String,
        source: TotpImportSource,
        password: CharArray?,
        rawBytes: ByteArray
    ): TotpImportOutcome {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        val trimmed = text.trimStart('\uFEFF').trim()
        require(trimmed.isNotEmpty()) { s.errImportEmpty }

        if (trimmed.startsWith("otpauth-migration://", ignoreCase = true) ||
            (source == TotpImportSource.GOOGLE_AUTH && trimmed.contains("otpauth-migration://", ignoreCase = true))
        ) {
            return parseGoogleMigrationLines(trimmed)
        }

        if (trimmed.startsWith("otpauth://", ignoreCase = true) || trimmed.startsWith("steam://", ignoreCase = true)) {
            return parsePlainOtpAuthLines(trimmed, if (source == TotpImportSource.AUTO) TotpImportSource.GENERIC_OTPAUTH else source)
        }

        val jsonElement = runCatching { CryptoJson.compact.decodeFromString<JsonElement>(trimmed) }.getOrNull()
        if (jsonElement != null) {
            return parseJsonElement(jsonElement, source, password)
        }

        if (source == TotpImportSource.ONEPASSWORD || looksLikeCsvWithOtp(trimmed)) {
            return parseCsvOtpAuthLines(trimmed, if (source == TotpImportSource.AUTO) TotpImportSource.ONEPASSWORD else source)
        }

        if (trimmed.contains("otpauth://", ignoreCase = true) || trimmed.contains("steam://", ignoreCase = true)) {
            return parsePlainOtpAuthLines(trimmed, if (source == TotpImportSource.AUTO) TotpImportSource.GENERIC_OTPAUTH else source)
        }

        if (source == TotpImportSource.ANDOTP) {
            return parseEncryptedAndOtp(rawBytes, password)
        }

        throw IllegalArgumentException(s.errTotpContentUnrecognized)
    }

    private fun parseJsonElement(
        element: JsonElement,
        source: TotpImportSource,
        password: CharArray?
    ): TotpImportOutcome {
        if (element is JsonArray) {
            if (element.isEmpty()) return TotpImportOutcome.Success(emptyList(), 0, source)
            val firstObj = element[0] as? JsonObject ?: throw IllegalArgumentException("JSON 数组条目格式无效")
            val isRaivo = source == TotpImportSource.RAIVO || firstObj.containsKey("timer") || firstObj.containsKey("kind")
            return if (isRaivo) parseRaivoArray(element) else parseAndOtpArray(element)
        }

        val obj = element as? JsonObject ?: throw IllegalArgumentException("无效的 JSON 对象格式")

        // 1. La Clave 加密 TOTP 包
        if (obj.str("format") == "laclave_totp_backup") {
            return decryptLaClaveTotpPackage(obj, password)
        }

        // 2. 2FAS (.2fas)
        if (obj.containsKey("schemaVersion") && (obj.containsKey("services") || obj.containsKey("servicesEncrypted"))) {
            return parseTwoFasObject(obj, password)
        }

        // 2.5 Stratum (Authenticator Pro) 明文 JSON
        if (obj.containsKey("Authenticators") && obj["Authenticators"] is JsonArray) {
            return parseStratumObject(obj)
        }

        // 3. Aegis
        if (obj.containsKey("header") && obj.containsKey("db")) {
            return parseAegisObject(obj)
        }
        if (obj.containsKey("entries") && obj["entries"] is JsonArray) {
            val arr = obj["entries"] as JsonArray
            val firstEntry = arr.firstOrNull() as? JsonObject
            if (firstEntry != null && firstEntry.containsKey("content")) {
                return parseProtonObject(obj)
            }
            if (firstEntry != null && firstEntry.containsKey("info")) {
                return parseAegisDbObject(obj)
            }
        }

        // 4. Proton Authenticator (含加密探测)
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        if (obj.containsKey("salt") && obj.containsKey("content") && obj.containsKey("version")) {
            return TotpImportOutcome.UnsupportedEncrypted(
                detectedSource = TotpImportSource.PROTON,
                guideMessage = s.errTotpUnsupportedProtonEncrypted
            )
        }

        // 5. Ente Auth 加密探测与 rich JSON
        if (obj.containsKey("kdfParams") && obj.containsKey("encryptedData")) {
            return TotpImportOutcome.UnsupportedEncrypted(
                detectedSource = TotpImportSource.ENTE_AUTH,
                guideMessage = s.errTotpUnsupportedEnteEncrypted
            )
        }

        // 6. LastPass Authenticator vs 1Password 手动解压 export.data（顶层均为 accounts 数组）
        if (obj.containsKey("accounts") && obj["accounts"] is JsonArray) {
            val accountsArr = obj["accounts"] as JsonArray
            val firstAccount = accountsArr.firstOrNull() as? JsonObject
            val is1PuxData = source == TotpImportSource.ONEPASSWORD ||
                (firstAccount != null && (firstAccount.containsKey("vaults") || firstAccount.containsKey("attrs")))
            return if (is1PuxData) {
                parse1PuxRootObject(obj)
            } else {
                parseLastPassObject(obj)
            }
        }

        // 7. 标准 items JSON 格式分支
        if (obj.containsKey("items") && obj["items"] is JsonArray) {
            if (obj["encrypted"]?.jsonPrimitive?.booleanOrNull == true) {
                return TotpImportOutcome.UnsupportedEncrypted(
                    detectedSource = TotpImportSource.BITWARDEN,
                    guideMessage = s.errTotpUnsupportedBwEncrypted
                )
            }
            val items = obj["items"] as JsonArray
            val firstItem = items.firstOrNull() as? JsonObject
            if (firstItem != null && firstItem.containsKey("rawData")) {
                return parseEnteRichJson(items)
            }
            return parseBitwardenItems(items)
        }

        throw IllegalArgumentException(s.errTotpJsonUnrecognized)
    }

    private fun decryptLaClaveTotpPackage(obj: JsonObject, password: CharArray?): TotpImportOutcome {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        val pkg = runCatching {
            CryptoJson.compact.decodeFromString<TotpBackupV1PackageDto>(obj.toString())
        }.getOrElse { throw IllegalArgumentException(s.errTotpBackupCorrupt) }

        val computedChecksum = AesGcmCipher.computeSha256Hex(pkg.ciphertext)
        require(computedChecksum == pkg.checksum) { s.errTotpBackupChecksumMismatch }
        require(pkg.kdf.iterations in 1..MAX_KDF_ITERATIONS) { "KDF 迭代参数超出安全上限" }

        if (password == null || password.isEmpty()) {
            return TotpImportOutcome.PasswordRequired(
                detectedSource = TotpImportSource.LACLAVE,
                hint = s.errTotpDecryptHintLaClave
            )
        }

        val salt = Base64.decode(pkg.kdf.salt)
        val key = BackupCryptoService.deriveBackupKey(password, salt, pkg.kdf.iterations)
        return try {
            val decrypted = AesGcmCipher.decrypt(key, pkg.ciphertext, pkg.crypto.iv)
            val uris = CryptoJson.compact.decodeFromString<List<String>>(decrypted)
            val configs = mutableListOf<TotpConfig>()
            var skipped = 0
            for (u in uris) {
                val cfg = OtpAuthParser.parseOtpAuthUri(u)
                if (cfg != null) configs.add(cfg) else skipped++
            }
            TotpImportOutcome.Success(configs, skipped, TotpImportSource.LACLAVE)
        } catch (_: Exception) {
            throw IllegalArgumentException(s.errTotpDecryptFailed)
        } finally {
            AesGcmCipher.wipe(key)
        }
    }

    private fun parseTwoFasObject(obj: JsonObject, password: CharArray?): TotpImportOutcome {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        val schemaVersion = obj.int("schemaVersion") ?: 0
        require(schemaVersion in 1..4) { "不支持的 2FAS 备份版本: $schemaVersion" }

        val encryptedServices = obj.str("servicesEncrypted")
        val servicesArray: JsonArray = if (!encryptedServices.isNullOrBlank()) {
            if (password == null || password.isEmpty()) {
                return TotpImportOutcome.PasswordRequired(
                    detectedSource = TotpImportSource.TWOFAS,
                    hint = s.errTotpDecryptHint2Fas
                )
            }
            val decryptedJson = decryptTwoFasServices(encryptedServices, password)
            CryptoJson.compact.decodeFromString<JsonArray>(decryptedJson)
        } else {
            obj["services"] as? JsonArray ?: throw IllegalArgumentException("2FAS 备份缺少 services 数据")
        }

        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in servicesArray) {
            val service = elem as? JsonObject
            if (service == null) { skipped++; continue }
            val otp = service["otp"] as? JsonObject
            if (otp == null) { skipped++; continue }
            val tokenType = otp.str("tokenType")?.uppercase() ?: "TOTP"
            val isSteam = tokenType == "STEAM"
            val isHotp = tokenType == "HOTP"
            if (tokenType != "TOTP" && !isHotp && !isSteam) {
                skipped++
                continue
            }
            val rawSecret = service.str("secret").orEmpty()
            val normalizedSecret = Base32Codec.normalize(rawSecret)
            if (!Base32Codec.isValid(normalizedSecret)) {
                skipped++
                continue
            }

            var issuer = service.str("name")?.takeIf { it.isNotBlank() }
                ?: otp.str("issuer")?.takeIf { it.isNotBlank() }
                ?: ""
            var account = otp.str("account")?.takeIf { it.isNotBlank() }
                ?: otp.str("label")?.takeIf { it.isNotBlank() }
                ?: ""

            val link = otp.str("link").orEmpty()
            val sourceIsLink = otp.str("source").equals("link", ignoreCase = true)
            if (sourceIsLink && (issuer.isEmpty() || account.isEmpty()) && link.isNotEmpty()) {
                val fromLink = OtpAuthParser.parseOtpAuthUri(link, requireValidSecret = false)
                if (fromLink != null) {
                    if (issuer.isEmpty()) issuer = fromLink.issuer
                    if (account.isEmpty()) account = fromLink.account
                }
            }
            if (isSteam && issuer.isEmpty()) issuer = "Steam"

            val algo = if (isSteam) TotpAlgorithm.SHA1 else (TotpAlgorithm.fromStringOrNull(otp.str("algorithm")) ?: TotpAlgorithm.SHA1)
            val digits = if (isSteam) TotpGenerator.STEAM_DIGITS else (otp.int("digits")?.takeIf { it == 6 || it == 8 } ?: 6)
            val period = when {
                isHotp -> 0
                isSteam -> 30
                else -> otp.int("period")?.takeIf { it > 0 } ?: 30
            }
            val counter = if (isHotp) (otp.long("counter")?.takeIf { it >= 0L } ?: 0L) else 0L
            configs.add(
                TotpConfig(
                    secret = normalizedSecret,
                    issuer = issuer,
                    account = account,
                    algorithm = algo,
                    digits = digits,
                    period = period,
                    isSteam = isSteam,
                    isHotp = isHotp,
                    counter = counter
                )
            )
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.TWOFAS)
    }

    private fun decryptTwoFasServices(encrypted: String, password: CharArray): String {
        val parts = encrypted.split(':')
        require(parts.size == 3) { "2FAS 加密段格式无效" }
        val ciphertext = Base64.decode(parts[0].trim())
        val salt = Base64.decode(parts[1].trim())
        val iv = Base64.decode(parts[2].trim())
        val spec = PBEKeySpec(password, salt, TWOFAS_PBKDF2_ITERATIONS, 256)
        val keyBytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            val cipher = Cipher.getInstance(AesGcmCipher.AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            throw IllegalArgumentException(com.jc.laclave.ui.i18n.AppStringsRegistry.current.errTotp2FasDecryptFailed)
        } finally {
            AesGcmCipher.wipe(keyBytes)
        }
    }

    private fun parseAegisObject(obj: JsonObject): TotpImportOutcome {
        val header = obj["header"] as? JsonObject
        val slots = header?.get("slots")
        if (slots != null && slots is JsonArray && slots.isNotEmpty()) {
            return TotpImportOutcome.UnsupportedEncrypted(
                detectedSource = TotpImportSource.AEGIS,
                guideMessage = com.jc.laclave.ui.i18n.AppStringsRegistry.current.errTotpUnsupportedAegisEncrypted
            )
        }
        val db = obj["db"] as? JsonObject ?: throw IllegalArgumentException("Aegis 文件缺少 db 字段")
        return parseAegisDbObject(db)
    }

    private fun parseAegisDbObject(db: JsonObject): TotpImportOutcome {
        val entries = db["entries"] as? JsonArray ?: throw IllegalArgumentException("Aegis 文件缺少 entries 数组")
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in entries) {
            val entry = elem as? JsonObject
            if (entry == null) { skipped++; continue }
            val entryType = entry.str("type").orEmpty()
            val isSteam = entryType.equals("steam", ignoreCase = true)
            val isHotp = entryType.equals("hotp", ignoreCase = true)
            if (!entryType.equals("totp", ignoreCase = true) && !isHotp && !isSteam) {
                skipped++
                continue
            }
            val info = entry["info"] as? JsonObject
            if (info == null) { skipped++; continue }
            val secret = Base32Codec.normalize(info.str("secret").orEmpty())
            if (!Base32Codec.isValid(secret)) {
                skipped++
                continue
            }
            val algo = if (isSteam) TotpAlgorithm.SHA1 else (TotpAlgorithm.fromStringOrNull(info.str("algo")) ?: TotpAlgorithm.SHA1)
            val digits = if (isSteam) TotpGenerator.STEAM_DIGITS else (info.int("digits")?.takeIf { it == 6 || it == 8 } ?: 6)
            val period = when {
                isHotp -> 0
                isSteam -> 30
                else -> info.int("period")?.takeIf { it > 0 } ?: 30
            }
            val counter = if (isHotp) (info.long("counter")?.takeIf { it >= 0L } ?: 0L) else 0L
            val issuer = entry.str("issuer").orEmpty().ifBlank { if (isSteam) "Steam" else "" }
            configs.add(
                TotpConfig(
                    secret = secret,
                    issuer = issuer,
                    account = entry.str("name").orEmpty(),
                    algorithm = algo,
                    digits = digits,
                    period = period,
                    isSteam = isSteam,
                    isHotp = isHotp,
                    counter = counter
                )
            )
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.AEGIS)
    }

    private fun parseLegacyEncryptedStratum(rawBytes: ByteArray, password: CharArray?): TotpImportOutcome {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        if (password == null || password.isEmpty()) {
            return TotpImportOutcome.PasswordRequired(
                detectedSource = TotpImportSource.STRATUM,
                hint = s.errTotpDecryptHintStratumLegacy
            )
        }
        val salt = rawBytes.copyOfRange(16, 36)
        val iv = rawBytes.copyOfRange(36, 52)
        val cipherBytes = rawBytes.copyOfRange(52, rawBytes.size)
        val spec = PBEKeySpec(password, salt, STRATUM_LEGACY_PBKDF2_ITERATIONS, 256)
        val keyBytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
            val plain = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            val obj = CryptoJson.compact.decodeFromString<JsonObject>(plain)
            parseStratumObject(obj)
        } catch (_: Exception) {
            throw IllegalArgumentException(s.errTotpStratumDecryptFailed)
        } finally {
            AesGcmCipher.wipe(keyBytes)
        }
    }

    private fun parseStratumObject(obj: JsonObject): TotpImportOutcome {
        val authenticators = obj["Authenticators"] as? JsonArray
            ?: throw IllegalArgumentException("Stratum 文件缺少 Authenticators 数组")
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in authenticators) {
            val entry = elem as? JsonObject
            if (entry == null) { skipped++; continue }
            val type = entry.int("Type") ?: -1
            val isHotp = type == 1
            val isTotp = type == 2
            val isSteam = type == 4
            if (!isHotp && !isTotp && !isSteam) {
                skipped++
                continue
            }
            val secret = Base32Codec.normalize(entry.str("Secret").orEmpty())
            if (!Base32Codec.isValid(secret)) {
                skipped++
                continue
            }
            val algo = if (isSteam) {
                TotpAlgorithm.SHA1
            } else {
                when (entry.int("Algorithm") ?: 0) {
                    0 -> TotpAlgorithm.SHA1
                    1 -> TotpAlgorithm.SHA256
                    2 -> TotpAlgorithm.SHA512
                    else -> {
                        skipped++
                        continue
                    }
                }
            }
            val digits = if (isSteam) {
                TotpGenerator.STEAM_DIGITS
            } else {
                val rawDigits = entry.int("Digits") ?: 6
                if (rawDigits == 6 || rawDigits == 8) rawDigits else {
                    skipped++
                    continue
                }
            }
            val period = when {
                isHotp -> 0
                isSteam -> 30
                else -> entry.int("Period")?.takeIf { it > 0 } ?: 30
            }
            val counter = if (isHotp) {
                val rawCounter = entry.long("Counter") ?: 0L
                if (rawCounter < 0L) {
                    skipped++
                    continue
                }
                rawCounter
            } else {
                0L
            }
            val issuer = entry.str("Issuer").orEmpty().trim().ifBlank { if (isSteam) "Steam" else "" }
            val username = entry.str("Username").orEmpty().trim()
            configs.add(
                TotpConfig(
                    secret = secret,
                    issuer = issuer,
                    account = username,
                    algorithm = algo,
                    digits = digits,
                    period = period,
                    isSteam = isSteam,
                    isHotp = isHotp,
                    counter = counter
                )
            )
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.STRATUM)
    }

    private fun parseBitwardenItems(items: JsonArray): TotpImportOutcome {
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in items) {
            val item = elem as? JsonObject ?: continue
            val itemName = item.str("name").orEmpty()
            val login = item["login"] as? JsonObject
            val rawTotp = login?.str("totp")?.trim()
                ?: item.str("key")?.trim()
                ?: continue
            if (rawTotp.isEmpty()) continue

            if (rawTotp.startsWith("otpauth://", ignoreCase = true) || rawTotp.startsWith("steam://", ignoreCase = true)) {
                val parsed = OtpAuthParser.parseOtpAuthUri(rawTotp)
                if (parsed != null) {
                    val user = login?.str("username").orEmpty()
                    val fixed = parsed.copy(
                        issuer = parsed.issuer.ifBlank { itemName.ifBlank { if (parsed.isSteam) "Steam" else "" } },
                        account = parsed.account.ifBlank { user }
                    )
                    configs.add(fixed)
                } else {
                    skipped++
                }
            } else {
                val normalized = Base32Codec.normalize(rawTotp)
                if (Base32Codec.isValid(normalized)) {
                    configs.add(
                        TotpConfig(
                            secret = normalized,
                            issuer = itemName,
                            account = login?.str("username").orEmpty()
                        )
                    )
                } else {
                    skipped++
                }
            }
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.BITWARDEN)
    }

    private fun parseLastPassObject(obj: JsonObject): TotpImportOutcome {
        val accounts = obj["accounts"] as? JsonArray ?: throw IllegalArgumentException("LastPass 缺少 accounts 数组")
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in accounts) {
            val acc = elem as? JsonObject
            if (acc == null) { skipped++; continue }
            val secret = Base32Codec.normalize(acc.str("secret").orEmpty())
            if (!Base32Codec.isValid(secret)) {
                skipped++
                continue
            }
            val algo = TotpAlgorithm.fromStringOrNull(acc.str("algorithm")) ?: TotpAlgorithm.SHA1
            val digits = acc.int("digits")?.takeIf { it == 6 || it == 8 } ?: 6
            val period = acc.int("timeStep")?.takeIf { it > 0 } ?: 30
            configs.add(
                TotpConfig(
                    secret = secret,
                    issuer = acc.str("issuerName").orEmpty(),
                    account = acc.str("userName").orEmpty(),
                    algorithm = algo,
                    digits = digits,
                    period = period
                )
            )
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.LASTPASS)
    }

    private fun parseProtonObject(obj: JsonObject): TotpImportOutcome {
        val entries = obj["entries"] as? JsonArray ?: throw IllegalArgumentException("Proton 备份缺少 entries")
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in entries) {
            val entry = elem as? JsonObject
            if (entry == null) { skipped++; continue }
            val content = entry["content"] as? JsonObject
            if (content == null) { skipped++; continue }
            val entryType = content.str("entry_type").orEmpty()
            val uri = content.str("uri").orEmpty()
            val isSupportedType = entryType.equals("Totp", ignoreCase = true) ||
                entryType.equals("Hotp", ignoreCase = true) ||
                entryType.equals("Steam", ignoreCase = true)
            val isSupportedUri = uri.startsWith("otpauth://", ignoreCase = true) || uri.startsWith("steam://", ignoreCase = true)
            if (!isSupportedType || !isSupportedUri) {
                skipped++
                continue
            }
            val parsed = OtpAuthParser.parseOtpAuthUri(uri)
            if (parsed != null) {
                val fallbackName = content.str("name").orEmpty()
                val fixed = if (parsed.account.isEmpty() && fallbackName.isNotEmpty()) {
                    parsed.copy(account = fallbackName)
                } else {
                    parsed
                }
                configs.add(fixed)
            } else {
                skipped++
            }
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.PROTON)
    }

    private fun parseEnteRichJson(items: JsonArray): TotpImportOutcome {
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in items) {
            val item = elem as? JsonObject
            if (item == null) { skipped++; continue }
            val rawData = item.str("rawData").orEmpty()
            val parsed = OtpAuthParser.parseOtpAuthUri(rawData)
            if (parsed != null) configs.add(parsed) else skipped++
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.ENTE_AUTH)
    }

    private fun parseAndOtpArray(array: JsonArray): TotpImportOutcome {
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in array) {
            val entry = elem as? JsonObject
            if (entry == null) { skipped++; continue }
            val type = entry.str("type")?.lowercase() ?: "totp"
            val isSteam = type == "steam"
            val isHotp = type == "hotp"
            if (type != "totp" && !isHotp && !isSteam) {
                skipped++
                continue
            }
            val secret = Base32Codec.normalize(entry.str("secret").orEmpty())
            if (!Base32Codec.isValid(secret)) {
                skipped++
                continue
            }
            val algo = if (isSteam) TotpAlgorithm.SHA1 else (TotpAlgorithm.fromStringOrNull(entry.str("algorithm")) ?: TotpAlgorithm.SHA1)
            val digits = if (isSteam) TotpGenerator.STEAM_DIGITS else (entry.int("digits")?.let { if (it == 0) 6 else it }?.takeIf { it == 6 || it == 8 } ?: 6)
            val period = when {
                isHotp -> 0
                isSteam -> 30
                else -> entry.int("period")?.let { if (it <= 0) 30 else it } ?: 30
            }
            val counter = if (isHotp) (entry.long("counter")?.takeIf { it >= 0L } ?: 0L) else 0L

            var issuer = entry.str("issuer").orEmpty().trim()
            var label = entry.str("label").orEmpty().trim()
            if (issuer.isEmpty() && label.contains(" - ")) {
                val parts = label.split(" - ", limit = 2)
                issuer = parts[0].trim()
                label = parts[1].trim()
            }
            if (isSteam && issuer.isEmpty()) issuer = "Steam"
            configs.add(
                TotpConfig(
                    secret = secret,
                    issuer = issuer,
                    account = label,
                    algorithm = algo,
                    digits = digits,
                    period = period,
                    isSteam = isSteam,
                    isHotp = isHotp,
                    counter = counter
                )
            )
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.ANDOTP)
    }

    private fun parseEncryptedAndOtp(rawBytes: ByteArray, password: CharArray?): TotpImportOutcome {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        require(rawBytes.size > 28) { "andOTP 加密文件长度无效" }
        val iterations = ByteBuffer.wrap(rawBytes, 0, 4).int
        require(iterations in 1..MAX_ANDOTP_ITERATIONS) { "andOTP 迭代参数无效或过高: $iterations" }

        if (password == null || password.isEmpty()) {
            return TotpImportOutcome.PasswordRequired(
                detectedSource = TotpImportSource.ANDOTP,
                hint = s.errTotpDecryptHintAndOtp
            )
        }

        val salt = rawBytes.copyOfRange(4, 16)
        val iv = rawBytes.copyOfRange(16, 28)
        val cipherBytes = rawBytes.copyOfRange(28, rawBytes.size)
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val keyBytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            val cipher = Cipher.getInstance(AesGcmCipher.AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            val plain = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            val arr = CryptoJson.compact.decodeFromString<JsonArray>(plain)
            parseAndOtpArray(arr)
        } catch (_: Exception) {
            throw IllegalArgumentException(s.errTotpAndOtpDecryptFailed)
        } finally {
            AesGcmCipher.wipe(keyBytes)
        }
    }

    private fun parseRaivoJson(rawJson: String): TotpImportOutcome {
        val arr = CryptoJson.compact.decodeFromString<JsonArray>(rawJson.trim())
        return parseRaivoArray(arr)
    }

    private fun parseRaivoArray(array: JsonArray): TotpImportOutcome {
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (elem in array) {
            val entry = elem as? JsonObject
            if (entry == null) { skipped++; continue }
            val kind = entry.str("kind")?.lowercase() ?: "totp"
            val isHotp = kind == "hotp"
            if (kind != "totp" && !isHotp) {
                skipped++
                continue
            }
            val secret = Base32Codec.normalize(entry.str("secret").orEmpty())
            if (!Base32Codec.isValid(secret)) {
                skipped++
                continue
            }
            val algo = TotpAlgorithm.fromStringOrNull(entry.str("algorithm")) ?: TotpAlgorithm.SHA1
            val digits = entry.int("digits")?.takeIf { it == 6 || it == 8 } ?: 6
            val timer = if (isHotp) 0 else (entry.int("timer")?.takeIf { it > 0 } ?: 30)
            val counter = if (isHotp) (entry.long("counter")?.takeIf { it >= 0L } ?: 0L) else 0L
            configs.add(
                TotpConfig(
                    secret = secret,
                    issuer = entry.str("issuer").orEmpty(),
                    account = entry.str("account").orEmpty(),
                    algorithm = algo,
                    digits = digits,
                    period = timer,
                    isHotp = isHotp,
                    counter = counter
                )
            )
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.RAIVO)
    }

    private fun parse1PuxJson(rawJson: String): TotpImportOutcome {
        val element = CryptoJson.compact.decodeFromString<JsonElement>(rawJson.trim())
        return parse1PuxRootObject(element.jsonObject)
    }

    private fun parse1PuxRootObject(root: JsonObject): TotpImportOutcome {
        val configs = mutableListOf<TotpConfig>()
        val skipped = intArrayOf(0)
        collect1PuxTotpRecursive(root, configs, skipped, parentTitle = "", parentUser = "")
        return TotpImportOutcome.Success(configs, skipped[0], TotpImportSource.ONEPASSWORD)
    }

    private fun collect1PuxTotpRecursive(
        element: JsonElement,
        out: MutableList<TotpConfig>,
        skipped: IntArray,
        parentTitle: String,
        parentUser: String
    ) {
        when (element) {
            is JsonArray -> element.forEach { collect1PuxTotpRecursive(it, out, skipped, parentTitle, parentUser) }
            is JsonObject -> {
                val overview = element["overview"] as? JsonObject
                val title = overview?.str("title")?.takeIf { it.isNotBlank() } ?: parentTitle
                val sub = overview?.str("subtitle")?.takeIf { it.isNotBlank() } ?: parentUser

                // 1pux fields[].value.totp 格式
                val fieldType = element.str("id").orEmpty()
                val valueObj = element["value"] as? JsonObject
                val totpField = valueObj?.str("totp") ?: element.str("totp")
                if (!totpField.isNullOrBlank()) {
                    if (totpField.startsWith("otpauth://", ignoreCase = true) || totpField.startsWith("steam://", ignoreCase = true)) {
                        val parsed = OtpAuthParser.parseOtpAuthUri(totpField)
                        if (parsed != null) {
                            out.add(
                                parsed.copy(
                                    issuer = parsed.issuer.ifBlank { title.ifBlank { if (parsed.isSteam) "Steam" else "" } },
                                    account = parsed.account.ifBlank { sub }
                                )
                            )
                        } else {
                            skipped[0]++
                        }
                    } else if (fieldType.contains("totp", ignoreCase = true) || element.containsKey("totp")) {
                        val secret = Base32Codec.normalize(totpField)
                        if (Base32Codec.isValid(secret)) {
                            out.add(TotpConfig(secret = secret, issuer = title, account = sub))
                        } else {
                            skipped[0]++
                        }
                    }
                }
                val consumedValueTotp = !valueObj?.str("totp").isNullOrBlank()
                for ((k, v) in element) {
                    if (k != "totp" && !(k == "value" && consumedValueTotp)) {
                        collect1PuxTotpRecursive(v, out, skipped, title, sub)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun parsePlainOtpAuthLines(text: String, source: TotpImportSource): TotpImportOutcome {
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (line in text.split('\r', '\n')) {
            var remaining = line.trim()
            while (remaining.isNotEmpty()) {
                val nextCommaIdx = findCommaBeforeOtpAuth(remaining)
                val token = if (nextCommaIdx >= 0) {
                    remaining.substring(0, nextCommaIdx).trim()
                } else {
                    remaining
                }
                if (token.startsWith("otpauth://", ignoreCase = true) || token.startsWith("steam://", ignoreCase = true)) {
                    val parsed = OtpAuthParser.parseOtpAuthUri(token)
                    if (parsed != null) configs.add(parsed) else skipped++
                } else if (token.isNotEmpty()) {
                    skipped++
                }
                remaining = if (nextCommaIdx >= 0) {
                    remaining.substring(nextCommaIdx + 1).trimStart()
                } else {
                    ""
                }
            }
        }
        return TotpImportOutcome.Success(configs, skipped, source)
    }

    private fun parseGoogleMigrationLines(text: String): TotpImportOutcome {
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        for (rawLine in text.split('\r', '\n')) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("otpauth-migration://", ignoreCase = true)) {
                val batch = OtpAuthParser.parseGoogleMigrationUri(line)
                configs.addAll(batch.configs)
                skipped += batch.skippedCount
            } else {
                skipped++
            }
        }
        return TotpImportOutcome.Success(configs, skipped, TotpImportSource.GOOGLE_AUTH)
    }

    private fun parseCsvOtpAuthLines(text: String, source: TotpImportSource): TotpImportOutcome {
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        val regex = Regex("(?:otpauth|steam)://[^\\s,\"']+", RegexOption.IGNORE_CASE)
        for (line in text.split('\r', '\n')) {
            if (line.isBlank()) continue
            val matches = regex.findAll(line).toList()
            for (m in matches) {
                val parsed = OtpAuthParser.parseOtpAuthUri(m.value)
                if (parsed != null) configs.add(parsed) else skipped++
            }
        }
        return TotpImportOutcome.Success(configs, skipped, source)
    }

    private fun findCommaBeforeOtpAuth(s: String): Int {
        for (i in s.indices) {
            if (s[i] == ',') {
                val tail = s.substring(i + 1).trimStart()
                if (tail.startsWith("otpauth://", ignoreCase = true) || tail.startsWith("steam://", ignoreCase = true)) return i
            }
        }
        return -1
    }

    private fun looksLikeCsvWithOtp(text: String): Boolean =
        (text.contains("otpauth://", ignoreCase = true) || text.contains("steam://", ignoreCase = true)) && text.contains(',')

    private fun isZipBytes(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte()) &&
            (bytes[3] == 0x04.toByte() || bytes[3] == 0x06.toByte())

    private fun hasPrefixBytes(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (i in prefix.indices) {
            if (bytes[i] != prefix[i]) return false
        }
        return true
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.longOrNull
}

