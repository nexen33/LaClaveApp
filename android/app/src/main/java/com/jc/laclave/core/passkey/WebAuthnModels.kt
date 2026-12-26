package com.jc.laclave.core.passkey

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 内存态 Passkey 领域模型（严禁持有明文私钥，私钥仅在签名或加密备份瞬态按需解密并擦除）
 */
data class PasskeyCredentialDto(
    val credentialId: String,
    val entryId: Long? = null,
    val rpId: String,
    val rpName: String,
    val userHandle: String,
    val userName: String,
    val userDisplayName: String,
    val origin: String? = null,
    val algorithm: Int = PasskeyCryptoEngine.COSE_ALG_ES256,
    val signCount: Long = 0L,
    val createdAt: Long = 0L,
    val lastUsedAt: Long = 0L
)

/**
 * 开放式 Passkey 导入/备份恢复通用记录契约（采用行业通用 PKCS#8 DER 私钥编码）
 */
data class PasskeyImportRecord(
    val credentialId: String,
    val rpId: String,
    val rpName: String = "",
    val userHandle: String,
    val userName: String = "",
    val userDisplayName: String = "",
    val privateKeyPkcs8Base64: String,
    val origin: String? = null,
    val entryId: Long? = null,
    val algorithm: Int = PasskeyCryptoEngine.COSE_ALG_ES256,
    val signCount: Long = 0L,
    val createdAt: Long = 0L,
    val lastUsedAt: Long = 0L
)

data class WebAuthnRp(
    val id: String?,
    val name: String
)

data class WebAuthnUser(
    val idBase64Url: String,
    val idBytes: ByteArray,
    val name: String,
    val displayName: String
)

data class WebAuthnCreationOptions(
    val rp: WebAuthnRp,
    val user: WebAuthnUser,
    val challengeBytes: ByteArray,
    val challengeBase64Url: String,
    val pubKeyCredAlgParams: List<Int>,
    val excludeCredentialIds: Set<String>,
    val authenticatorAttachment: String? = null
)

data class WebAuthnRequestOptions(
    val rpId: String?,
    val challengeBytes: ByteArray,
    val challengeBase64Url: String,
    val allowCredentialIds: Set<String>,
    val hasAllowCredentials: Boolean = allowCredentialIds.isNotEmpty()
)

/**
 * WebAuthn Base64URL-no-pad 编解码与请求 JSON 解析工具（纯 Kotlin，JVM 单测与运行时行为一致）
 */
@OptIn(ExperimentalEncodingApi::class)
object WebAuthnCodec {

    private const val MAX_REQUEST_JSON_LENGTH = 65_536
    private const val MAX_METADATA_LENGTH = 256
    private const val MAX_CHALLENGE_BYTES = 1024

    private val lenientJson = Json { ignoreUnknownKeys = true }
    private val urlNoPad = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun encodeBase64UrlNoPad(bytes: ByteArray): String = urlNoPad.encode(bytes)

    /**
     * 兼容 Base64URL（有/无 padding）与标准 Base64 输入，返回原始字节
     */
    fun decodeBase64Flexible(raw: String): ByteArray {
        val clean = raw.trim().filterNot { it.isWhitespace() }
        require(clean.isNotEmpty()) { "Empty base64 input" }
        val normalized = clean
            .replace('+', '-')
            .replace('/', '_')
            .trimEnd('=')
        require(normalized.isNotEmpty()) { "Empty base64 payload" }
        val decoded = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(normalized)
        require(decoded.isNotEmpty()) { "Decoded base64 payload is empty" }
        return decoded
    }

    fun normalizeBase64UrlNoPad(raw: String): String {
        val bytes = decodeBase64Flexible(raw)
        return encodeBase64UrlNoPad(bytes)
    }

    fun parseCreationOptions(requestJson: String): WebAuthnCreationOptions {
        require(requestJson.length <= MAX_REQUEST_JSON_LENGTH) { "Request JSON too large" }
        val root = lenientJson.parseToJsonElement(requestJson) as? JsonObject
            ?: throw IllegalArgumentException("Invalid root JSON")
        val rpObj = root["rp"] as? JsonObject ?: throw IllegalArgumentException("Missing rp")
        val rpId = (rpObj["id"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val rpName = (rpObj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            .ifEmpty { rpId.orEmpty() }
            .take(MAX_METADATA_LENGTH)

        val userObj = root["user"] as? JsonObject ?: throw IllegalArgumentException("Missing user")
        val rawUserId = (userObj["id"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: throw IllegalArgumentException("Missing user.id")
        val userIdBytes = decodeBase64Flexible(rawUserId)
        require(userIdBytes.size in 1..64) { "Invalid user.id length: ${userIdBytes.size}" }
        val userIdB64Url = encodeBase64UrlNoPad(userIdBytes)
        val userName = (userObj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            .take(MAX_METADATA_LENGTH)
        val userDisplayName = (userObj["displayName"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            .ifEmpty { userName }
            .take(MAX_METADATA_LENGTH)

        val rawChallenge = (root["challenge"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: throw IllegalArgumentException("Missing challenge")
        val challengeBytes = decodeBase64Flexible(rawChallenge)
        require(challengeBytes.size in 1..MAX_CHALLENGE_BYTES) { "Invalid challenge length: ${challengeBytes.size}" }
        val challengeB64Url = encodeBase64UrlNoPad(challengeBytes)

        val algs = mutableListOf<Int>()
        val paramsArr = root["pubKeyCredParams"] as? JsonArray
        paramsArr?.forEach { elem ->
            val obj = elem as? JsonObject ?: return@forEach
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull
            val alg = (obj["alg"] as? JsonPrimitive)?.intOrNull
            if ((type == null || type == "public-key") && alg != null) {
                algs.add(alg)
            }
        }

        val authSelectionObj = root["authenticatorSelection"] as? JsonObject
        val authenticatorAttachment = (authSelectionObj?.get("authenticatorAttachment") as? JsonPrimitive)
            ?.contentOrNull
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }

        val excludeIds = parseCredentialIdSet(root["excludeCredentials"] as? JsonArray)
        return WebAuthnCreationOptions(
            rp = WebAuthnRp(id = rpId, name = rpName),
            user = WebAuthnUser(
                idBase64Url = userIdB64Url,
                idBytes = userIdBytes,
                name = userName,
                displayName = userDisplayName
            ),
            challengeBytes = challengeBytes,
            challengeBase64Url = challengeB64Url,
            pubKeyCredAlgParams = algs,
            excludeCredentialIds = excludeIds,
            authenticatorAttachment = authenticatorAttachment
        )
    }

    fun parseRequestOptions(requestJson: String): WebAuthnRequestOptions {
        require(requestJson.length <= MAX_REQUEST_JSON_LENGTH) { "Request JSON too large" }
        val root = lenientJson.parseToJsonElement(requestJson) as? JsonObject
            ?: throw IllegalArgumentException("Invalid root JSON")
        val rpId = (root["rpId"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val rawChallenge = (root["challenge"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?: throw IllegalArgumentException("Missing challenge")
        val challengeBytes = decodeBase64Flexible(rawChallenge)
        require(challengeBytes.size in 1..MAX_CHALLENGE_BYTES) { "Invalid challenge length: ${challengeBytes.size}" }
        val challengeB64Url = encodeBase64UrlNoPad(challengeBytes)
        val allowArray = root["allowCredentials"] as? JsonArray
        val allowIds = parseCredentialIdSet(allowArray)
        return WebAuthnRequestOptions(
            rpId = rpId,
            challengeBytes = challengeBytes,
            challengeBase64Url = challengeB64Url,
            allowCredentialIds = allowIds,
            hasAllowCredentials = allowArray != null && allowArray.isNotEmpty()
        )
    }

    private fun parseCredentialIdSet(array: JsonArray?): Set<String> {
        if (array == null || array.isEmpty()) return emptySet()
        val result = LinkedHashSet<String>(array.size)
        for (item in array) {
            val obj = item as? JsonObject ?: continue
            val rawId = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim() ?: continue
            runCatching { normalizeBase64UrlNoPad(rawId) }.getOrNull()?.let { result.add(it) }
        }
        return result
    }
}
