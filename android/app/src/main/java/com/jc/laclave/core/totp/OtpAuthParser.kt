package com.jc.laclave.core.totp

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

sealed class ManualTotpParseResult {
    data class ValidOtpAuth(val config: TotpConfig) : ManualTotpParseResult()
    data class ValidBase32(val normalizedSecret: String, val config: TotpConfig) : ManualTotpParseResult()
    data class Invalid(val reason: String) : ManualTotpParseResult()
}

data class GoogleMigrationBatch(
    val configs: List<TotpConfig>,
    val skippedCount: Int,
    val batchSize: Int = 1,
    val batchIndex: Int = 0,
    val batchId: Int = 0
)

/**
 * 纯 JVM otpauth:// 与 Google Authenticator otpauth-migration:// 解析/编码器
 */
@OptIn(ExperimentalEncodingApi::class)
object OtpAuthParser {

    /**
     * 解析 otpauth://totp/...、otpauth://hotp/...、otpauth://steam/... 及 steam://... URI；
     * [requireValidSecret]=false 仅用于占位链接身份反解
     */
    fun parseOtpAuthUri(raw: String, requireValidSecret: Boolean = true): TotpConfig? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // 手切解析 steam://<base32_secret>（绕过 java.net.URI.host 对 '=' padding 与空格的拒绝）
        if (trimmed.startsWith("steam://", ignoreCase = true)) {
            val body = trimmed.substring(8)
            val mainPart = body.substringBefore('?').substringBefore('#').trim().trimEnd('/')
            val normalizedSecret = Base32Codec.normalize(mainPart)
            if (requireValidSecret && !Base32Codec.isValid(normalizedSecret)) return null
            val queryPart = body.substringAfter('?', "").substringBefore('#')
            val params = if (queryPart.isNotEmpty()) parseQueryParams(queryPart) else emptyMap()
            val issuer = params["issuer"]?.trim()?.takeIf { it.isNotEmpty() } ?: "Steam"
            val account = params["account"]?.trim().orEmpty()
            return TotpConfig(
                secret = normalizedSecret,
                issuer = issuer,
                account = account,
                algorithm = TotpAlgorithm.SHA1,
                digits = TotpGenerator.STEAM_DIGITS,
                period = 30,
                isSteam = true
            )
        }

        val sanitizedUri = trimmed.replace("#", "%23")
        val uri = runCatching { URI(sanitizedUri) }.getOrNull() ?: return null
        if (!uri.scheme.equals("otpauth", ignoreCase = true)) return null
        val isSteamHost = uri.host.equals("steam", ignoreCase = true)
        val isHotpHost = uri.host.equals("hotp", ignoreCase = true)
        if (!uri.host.equals("totp", ignoreCase = true) && !isHotpHost && !isSteamHost) return null

        val params = parseQueryParams(uri.rawQuery)
        val isSteam = isSteamHost || (!isHotpHost && params["encoder"].equals("steam", ignoreCase = true))
        val isHotp = isHotpHost
        val rawSecret = params["secret"]
        val normalizedSecret = if (rawSecret != null) Base32Codec.normalize(rawSecret) else ""
        if (requireValidSecret && !Base32Codec.isValid(normalizedSecret)) return null

        val algorithm = if (isSteam) {
            TotpAlgorithm.SHA1
        } else if (params.containsKey("algorithm")) {
            TotpAlgorithm.fromStringOrNull(params["algorithm"]) ?: return null
        } else {
            TotpAlgorithm.SHA1
        }

        val digits = if (isSteam) {
            when (val rawDigits = params["digits"]) {
                null -> TotpGenerator.STEAM_DIGITS
                else -> {
                    val parsed = rawDigits.toIntOrNull() ?: return null
                    if (parsed == 0 || parsed == TotpGenerator.STEAM_DIGITS) TotpGenerator.STEAM_DIGITS else return null
                }
            }
        } else {
            when (val rawDigits = params["digits"]) {
                null -> 6
                else -> {
                    val parsed = rawDigits.toIntOrNull() ?: return null
                    when (parsed) {
                        0 -> 6
                        6, 8 -> parsed
                        else -> return null
                    }
                }
            }
        }

        val period = when {
            isHotp -> 0
            isSteam -> 30
            else -> when (val rawPeriod = params["period"]) {
                null -> 30
                else -> {
                    val parsed = rawPeriod.toIntOrNull() ?: return null
                    if (parsed <= 0) 30 else parsed
                }
            }
        }

        val counter = if (isHotp) {
            when (val rawCounter = params["counter"]) {
                null -> 0L
                else -> {
                    val parsed = rawCounter.toLongOrNull() ?: return null
                    if (parsed < 0L) return null
                    parsed
                }
            }
        } else {
            0L
        }

        val rawPath = uri.rawPath.orEmpty().removePrefix("/")
        val decodedLabel = decodeComponent(rawPath)
        val queryIssuer = params["issuer"]?.trim().orEmpty()

        var issuer = ""
        var account = ""
        val colonIdx = decodedLabel.indexOf(':')
        if (colonIdx >= 0) {
            issuer = decodedLabel.substring(0, colonIdx).trim()
            account = decodedLabel.substring(colonIdx + 1).trim()
        } else {
            account = decodedLabel.trim()
        }
        if (issuer.isEmpty() && queryIssuer.isNotEmpty()) {
            issuer = queryIssuer
        } else if (queryIssuer.isNotEmpty() && issuer.isNotEmpty()) {
            issuer = queryIssuer
        }
        if (isSteam && issuer.isEmpty()) {
            issuer = "Steam"
        }

        return TotpConfig(
            secret = normalizedSecret,
            issuer = issuer,
            account = account,
            algorithm = algorithm,
            digits = digits,
            period = period,
            isSteam = isSteam,
            isHotp = isHotp,
            counter = counter
        )
    }

    fun toCanonicalUri(config: TotpConfig): String {
        val cleanSecret = Base32Codec.normalize(config.secret)
        val cleanIssuer = config.issuer.trim()
        val cleanAccount = config.account.trim()
        val label = when {
            cleanIssuer.isNotEmpty() && cleanAccount.isNotEmpty() ->
                "${encodePathSegment(cleanIssuer)}:${encodePathSegment(cleanAccount)}"
            cleanIssuer.isNotEmpty() -> encodePathSegment(cleanIssuer)
            cleanAccount.isNotEmpty() -> encodePathSegment(cleanAccount)
            config.isSteam -> "Steam"
            config.isHotp -> "HOTP"
            else -> "TOTP"
        }
        val schemeHost = if (config.isHotp) "otpauth://hotp/" else "otpauth://totp/"
        val sb = StringBuilder(schemeHost)
        sb.append(label)
        sb.append("?secret=").append(encodeQueryValue(cleanSecret))
        if (cleanIssuer.isNotEmpty()) {
            sb.append("&issuer=").append(encodeQueryValue(cleanIssuer))
        }
        val effectiveAlgo = if (config.isSteam) TotpAlgorithm.SHA1 else config.algorithm
        val effectiveDigits = if (config.isSteam) TotpGenerator.STEAM_DIGITS else config.digits
        sb.append("&algorithm=").append(effectiveAlgo.uriName)
        sb.append("&digits=").append(effectiveDigits)
        if (config.isHotp) {
            sb.append("&counter=").append(config.counter.coerceAtLeast(0L))
        } else {
            val effectivePeriod = if (config.isSteam) 30 else config.period
            sb.append("&period=").append(effectivePeriod)
            if (config.isSteam) {
                sb.append("&encoder=steam")
            }
        }
        return sb.toString()
    }

    fun parseManualInput(raw: String): ManualTotpParseResult {
        val s = com.jc.laclave.ui.i18n.AppStringsRegistry.current
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ManualTotpParseResult.Invalid(s.totpManualEmpty)
        }
        if (trimmed.startsWith("otpauth://", ignoreCase = true) || trimmed.startsWith("steam://", ignoreCase = true)) {
            val parsed = parseOtpAuthUri(trimmed)
                ?: return ManualTotpParseResult.Invalid(s.totpManualInvalidUri)
            return ManualTotpParseResult.ValidOtpAuth(parsed)
        }
        if (trimmed.startsWith("otpauth-migration://", ignoreCase = true)) {
            return ManualTotpParseResult.Invalid(s.totpManualUseSettingsMigration)
        }
        val normalized = Base32Codec.normalize(trimmed)
        if (normalized.length < 8) {
            return ManualTotpParseResult.Invalid(s.totpManualKeyTooShort)
        }
        if (!Base32Codec.isValid(normalized)) {
            return ManualTotpParseResult.Invalid(s.totpManualInvalidBase32)
        }
        return ManualTotpParseResult.ValidBase32(
            normalizedSecret = normalized,
            config = TotpConfig(secret = normalized)
        )
    }

    /**
     * 解码 Google Authenticator otpauth-migration://offline?data=... (Protobuf Wire 0/2)
     */
    fun parseGoogleMigrationUri(rawUri: String): GoogleMigrationBatch {
        val trimmed = rawUri.trim()
        val uri = runCatching { URI(trimmed.replace("#", "%23")) }.getOrNull()
            ?: throw IllegalArgumentException("无效的 Google 迁移链接")
        require(uri.scheme.equals("otpauth-migration", ignoreCase = true)) {
            "不支持的迁移协议"
        }
        require(uri.host.isNullOrEmpty() || uri.host.equals("offline", ignoreCase = true)) {
            "不支持的迁移主机"
        }
        val params = parseQueryParams(uri.rawQuery)
        val encodedData = params["data"]
            ?: throw IllegalArgumentException("迁移链接缺少 data 参数")

        val sanitizedB64 = encodedData
            .replace("\r", "")
            .replace("\n", "")
            .replace(' ', '+')
            .replace('-', '+')
            .replace('_', '/')
        val paddedB64 = when (sanitizedB64.length % 4) {
            2 -> "$sanitizedB64=="
            3 -> "$sanitizedB64="
            else -> sanitizedB64
        }
        val bytes = runCatching { Base64.decode(paddedB64) }.getOrElse {
            throw IllegalArgumentException("迁移数据 Base64 解码失败")
        }
        return decodeMigrationPayload(bytes)
    }

    internal fun decodeMigrationPayload(payloadBytes: ByteArray): GoogleMigrationBatch {
        val configs = mutableListOf<TotpConfig>()
        var skipped = 0
        var batchSize = 1
        var batchIndex = 0
        var batchId = 0
        var offset = 0

        while (offset < payloadBytes.size) {
            val (tag, nextAfterTag) = readVarint(payloadBytes, offset)
            check(nextAfterTag > offset) { "Protobuf 偏移未前进" }
            offset = nextAfterTag

            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07L).toInt()
            when (wireType) {
                0 -> {
                    val (value, nextOffset) = readVarint(payloadBytes, offset)
                    check(nextOffset > offset) { "Protobuf 偏移未前进" }
                    offset = nextOffset
                    when (fieldNumber) {
                        3 -> batchSize = value.toInt().coerceAtLeast(1)
                        4 -> batchIndex = value.toInt().coerceAtLeast(0)
                        5 -> batchId = value.toInt()
                    }
                }
                1 -> {
                    require(offset + 8 <= payloadBytes.size) { "Protobuf 64位字段越界" }
                    offset += 8
                }
                2 -> {
                    val (lenLong, lenEnd) = readVarint(payloadBytes, offset)
                    val len = lenLong.toInt()
                    require(lenLong >= 0L && len >= 0 && lenEnd + len <= payloadBytes.size) {
                        "Protobuf 长度越界"
                    }
                    if (fieldNumber == 1) {
                        val subSlice = payloadBytes.copyOfRange(lenEnd, lenEnd + len)
                        val parsed = decodeOtpParameters(subSlice)
                        if (parsed != null) configs.add(parsed) else skipped++
                    }
                    offset = lenEnd + len
                }
                5 -> {
                    require(offset + 4 <= payloadBytes.size) { "Protobuf 32位字段越界" }
                    offset += 4
                }
                else -> throw IllegalArgumentException("不支持的 Protobuf wire type: $wireType")
            }
        }
        return GoogleMigrationBatch(
            configs = configs,
            skippedCount = skipped,
            batchSize = batchSize,
            batchIndex = batchIndex,
            batchId = batchId
        )
    }

    private fun decodeOtpParameters(bytes: ByteArray): TotpConfig? {
        var secretBytes: ByteArray? = null
        var name = ""
        var issuer = ""
        var algorithm = TotpAlgorithm.SHA1
        var digits = 6
        var isHotp = false
        var unsupportedType = false
        var unsupportedAlgo = false
        var counter = 0L

        var offset = 0
        while (offset < bytes.size) {
            val (tag, nextAfterTag) = readVarint(bytes, offset)
            check(nextAfterTag > offset) { "Protobuf 偏移未前进" }
            offset = nextAfterTag

            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07L).toInt()
            when (wireType) {
                0 -> {
                    val (value, nextOffset) = readVarint(bytes, offset)
                    check(nextOffset > offset) { "Protobuf 偏移未前进" }
                    offset = nextOffset
                    when (fieldNumber) {
                        4 -> when (value.toInt()) {
                            0, 1 -> algorithm = TotpAlgorithm.SHA1
                            2 -> algorithm = TotpAlgorithm.SHA256
                            3 -> algorithm = TotpAlgorithm.SHA512
                            else -> unsupportedAlgo = true
                        }
                        5 -> when (value.toInt()) {
                            0, 1 -> digits = 6
                            2 -> digits = 8
                            else -> digits = 6
                        }
                        6 -> when (value.toInt()) {
                            1 -> isHotp = true
                            0, 2 -> isHotp = false
                            else -> unsupportedType = true
                        }
                        7 -> counter = value
                    }
                }
                1 -> {
                    require(offset + 8 <= bytes.size) { "Protobuf 子字段64位越界" }
                    offset += 8
                }
                2 -> {
                    val (lenLong, lenEnd) = readVarint(bytes, offset)
                    val len = lenLong.toInt()
                    require(lenLong >= 0L && len >= 0 && lenEnd + len <= bytes.size) {
                        "Protobuf 子字段越界"
                    }
                    when (fieldNumber) {
                        1 -> secretBytes = bytes.copyOfRange(lenEnd, lenEnd + len)
                        2 -> name = String(bytes, lenEnd, len, Charsets.UTF_8)
                        3 -> issuer = String(bytes, lenEnd, len, Charsets.UTF_8)
                    }
                    offset = lenEnd + len
                }
                5 -> {
                    require(offset + 4 <= bytes.size) { "Protobuf 子字段32位越界" }
                    offset += 4
                }
                else -> throw IllegalArgumentException("不支持的 Protobuf wire type: $wireType")
            }
        }

        if (unsupportedType || unsupportedAlgo || (isHotp && counter < 0L)) {
            secretBytes?.fill(0)
            return null
        }
        val rawSecret = secretBytes ?: return null
        if (rawSecret.isEmpty()) return null
        val encodedSecret = Base32Codec.encode(rawSecret)
        rawSecret.fill(0)

        var resolvedIssuer = issuer.trim()
        var resolvedAccount = name.trim()
        val colonIdx = resolvedAccount.indexOf(':')
        if (colonIdx >= 0) {
            if (resolvedIssuer.isEmpty()) {
                resolvedIssuer = resolvedAccount.substring(0, colonIdx).trim()
            }
            resolvedAccount = resolvedAccount.substring(colonIdx + 1).trim()
        }

        return TotpConfig(
            secret = encodedSecret,
            issuer = resolvedIssuer,
            account = resolvedAccount,
            algorithm = algorithm,
            digits = digits,
            period = if (isHotp) 0 else 30,
            isHotp = isHotp,
            counter = if (isHotp) counter else 0L
        )
    }

    private fun readVarint(bytes: ByteArray, startOffset: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var idx = startOffset
        while (idx < bytes.size && shift < 64) {
            val b = bytes[idx].toInt() and 0xFF
            idx++
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) {
                return result to idx
            }
            shift += 7
        }
        throw IllegalArgumentException("Protobuf varint 截断或溢出")
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        val map = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) decodeComponent(pair.substring(0, eq)) else decodeComponent(pair)
            val value = if (eq >= 0) decodeComponent(pair.substring(eq + 1)) else ""
            if (key.isNotEmpty()) map[key] = value
        }
        return map
    }

    private fun decodeComponent(raw: String): String =
        runCatching { URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8.name()) }.getOrDefault(raw)

    private fun encodeQueryValue(raw: String): String =
        URLEncoder.encode(raw, Charsets.UTF_8.name()).replace("+", "%20")

    private fun encodePathSegment(raw: String): String =
        URLEncoder.encode(raw, Charsets.UTF_8.name()).replace("+", "%20")
}

