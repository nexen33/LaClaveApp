package com.jc.laclave.core.passkey

import com.jc.laclave.core.crypto.AesGcmCipher
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Locale

class PasskeyNotSupportedAlgorithmException(message: String) : IllegalArgumentException(message)

data class CreatedPasskeyMaterial(
    val credentialIdBase64Url: String,
    val privateKeyPkcs8: ByteArray,
    val registrationResponseJson: String,
    val algorithm: Int = PasskeyCryptoEngine.COSE_ALG_ES256
)

/**
 * 纯 JCA FIDO2 / WebAuthn L3 密码学引擎（支持 ES256 -7 / Ed25519 -8 / RS256 -257 自动协商）：
 * - Registration 输出标准 SPKI publicKey、专属固定 RFC 4122 v4 AAGUID 与 Canonical CBOR COSE 公钥
 * - BE=1, BS=1 可备份凭证的 authenticatorData.signCount 恒写 0x00000000，防止恢复备份触发 RP 克隆锁号
 * - 私钥采用标准 PKCS#8 DER 格式，签名用毕立即物理清零敏感字节
 */
object PasskeyCryptoEngine {

    const val COSE_ALG_ES256 = -7
    const val COSE_ALG_EDDSA = -8
    const val COSE_ALG_RS256 = -257

    private const val COSE_KTY_OKP = 1
    private const val COSE_KTY_EC2 = 2
    private const val COSE_KTY_RSA = 3
    private const val COSE_CRV_P256 = 1
    private const val COSE_CRV_ED25519 = 6
    private const val RSA_KEY_BITS = 2048

    const val MAX_CREDENTIAL_ID_BYTES = 1023
    const val MAX_USER_HANDLE_BYTES = 64
    const val MAX_PKCS8_BYTES = 8192
    const val MAX_METADATA_LENGTH = 256
    const val MIN_RSA_KEY_BITS = 2048
    const val MAX_RSA_KEY_BITS = 4096

    private const val FLAG_UP = 0x01
    private const val FLAG_UV = 0x04
    private const val FLAG_BE = 0x08
    private const val FLAG_BS = 0x10
    private const val FLAG_AT = 0x40

    private const val CREDENTIAL_ID_BYTES = 32
    private val ZERO_SIGN_COUNT = byteArrayOf(0, 0, 0, 0)

    /** La Clave 确定性 16 字节 RFC 4122 v4 AAGUID（6c61636c-6176-4570-a551-6b6579313335） */
    const val LACLAVE_AAGUID_UUID = "6c61636c-6176-4570-a551-6b6579313335"
    internal val LACLAVE_AAGUID: ByteArray = byteArrayOf(
        0x6c, 0x61, 0x63, 0x6c,
        0x61, 0x76,
        0x45, 0x70,
        0xa5.toByte(), 0x51,
        0x6b, 0x65, 0x79, 0x31, 0x33, 0x35
    )

    // RFC 8410 Ed25519 X.509 SubjectPublicKeyInfo 固定 12 字节 ASN.1 头部（后接 32 字节原始公钥）
    private val ED25519_SPKI_PREFIX = byteArrayOf(
        0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00
    )

    // RFC 8410 Ed25519 PKCS#8 PrivateKeyInfo 固定 16 字节 ASN.1 头部（后接 32 字节原始私钥种子）
    private val ED25519_PKCS8_PREFIX = byteArrayOf(
        0x30, 0x2e, 0x02, 0x01, 0x00, 0x30, 0x05, 0x06,
        0x03, 0x2b, 0x65, 0x70, 0x04, 0x22, 0x04, 0x20
    )

    // RFC 8410 Ed25519 算法 OID (1.3.101.112) 与私钥种子 OCTET STRING 封装头
    private val ED25519_OID_TLV = byteArrayOf(0x06, 0x03, 0x2b, 0x65, 0x70)
    private val ED25519_SEED_TLV = byteArrayOf(0x04, 0x22, 0x04, 0x20)

    private val secureRandom = SecureRandom()

    private val ed25519AlgorithmName: String? by lazy {
        for (alg in arrayOf("Ed25519", "EdDSA")) {
            val passed = runCatching {
                val kp = KeyPairGenerator.getInstance(alg).generateKeyPair()
                val spki = kp.public.encoded
                val pkcs8 = kp.private.encoded
                try {
                    if (spki.size != ED25519_SPKI_PREFIX.size + 32) return@runCatching false
                    for (i in ED25519_SPKI_PREFIX.indices) {
                        if (spki[i] != ED25519_SPKI_PREFIX[i]) return@runCatching false
                    }
                    if (!isValidEd25519Pkcs8Structure(pkcs8)) return@runCatching false
                    val priv = KeyFactory.getInstance(alg).generatePrivate(PKCS8EncodedKeySpec(pkcs8))
                    val sig = Signature.getInstance(alg).apply {
                        initSign(priv)
                        update(byteArrayOf(0x01))
                    }.sign()
                    sig.size == 64
                } finally {
                    AesGcmCipher.wipe(pkcs8)
                }
            }.getOrDefault(false)
            if (passed) return@lazy alg
        }
        null
    }

    val isEd25519Available: Boolean
        get() = ed25519AlgorithmName != null

    /**
     * 纯字节校验 RFC 8410 Ed25519 PKCS#8 DER 结构（兼容 v1 48B 与含可选公钥的 v2），不依赖运行时 JCA 提供者
     */
    internal fun isValidEd25519Pkcs8Structure(pkcs8Bytes: ByteArray): Boolean {
        if (pkcs8Bytes.size < 48 || pkcs8Bytes.size > 128) return false
        if (pkcs8Bytes[0] != 0x30.toByte()) return false
        // 验证顶层 DER SEQUENCE 长度与输入完全一致
        val lenByte = pkcs8Bytes[1].toInt() and 0xFF
        val contentLen: Int
        val headerLen: Int
        if (lenByte < 0x80) {
            contentLen = lenByte
            headerLen = 2
        } else if (lenByte == 0x81 && pkcs8Bytes.size >= 3) {
            contentLen = pkcs8Bytes[2].toInt() and 0xFF
            headerLen = 3
        } else {
            return false
        }
        if (headerLen + contentLen != pkcs8Bytes.size) return false

        if (pkcs8Bytes.size == 48) {
            for (i in ED25519_PKCS8_PREFIX.indices) {
                if (pkcs8Bytes[i] != ED25519_PKCS8_PREFIX[i]) return false
            }
            return true
        }
        val oidIdx = indexOfSubArray(pkcs8Bytes, ED25519_OID_TLV, startIndex = headerLen)
        if (oidIdx < 0) return false
        val seedIdx = indexOfSubArray(pkcs8Bytes, ED25519_SEED_TLV, startIndex = oidIdx + ED25519_OID_TLV.size)
        return seedIdx >= 0 && seedIdx + ED25519_SEED_TLV.size + 32 <= pkcs8Bytes.size
    }

    private fun indexOfSubArray(haystack: ByteArray, needle: ByteArray, startIndex: Int = 0): Int {
        val limit = haystack.size - needle.size
        if (startIndex > limit) return -1
        outer@ for (i in startIndex..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    fun normalizeRpId(rawRpId: String): String =
        rawRpId.trim().lowercase(Locale.ROOT).trimEnd('.')

    fun isAlgorithmSupported(algorithm: Int): Boolean = when (algorithm) {
        COSE_ALG_ES256, COSE_ALG_RS256 -> true
        COSE_ALG_EDDSA -> isEd25519Available
        else -> false
    }

    /**
     * 严格遵循 W3C WebAuthn L3 §5.3：
     * - 空列表兜底 ES256 (-7)
     * - 非空按 RP 声明优先级顺序选择首个受支持算法
     */
    fun selectPreferredAlgorithm(pubKeyCredAlgParams: List<Int>): Int? {
        if (pubKeyCredAlgParams.isEmpty()) return COSE_ALG_ES256
        return pubKeyCredAlgParams.firstOrNull { isAlgorithmSupported(it) }
    }

    fun supportsAnyAlgorithm(pubKeyCredAlgParams: List<Int>): Boolean =
        selectPreferredAlgorithm(pubKeyCredAlgParams) != null

    fun supportsEs256(pubKeyCredAlgParams: List<Int>): Boolean =
        pubKeyCredAlgParams.isEmpty() || COSE_ALG_ES256 in pubKeyCredAlgParams

    fun algorithmDisplayName(algorithm: Int): String = when (algorithm) {
        COSE_ALG_ES256 -> "ES256"
        COSE_ALG_EDDSA -> "Ed25519"
        COSE_ALG_RS256 -> "RS256"
        else -> "ALG($algorithm)"
    }

    private val p256Params: ECParameterSpec by lazy {
        AlgorithmParameters.getInstance("EC").apply {
            init(ECGenParameterSpec("secp256r1"))
        }.getParameterSpec(ECParameterSpec::class.java)
    }

    /**
     * 校验外部导入或恢复的 PKCS#8 私钥字节是否为合法 NIST P-256 EC 私钥
     */
    fun validatePkcs8EcPrivateKey(pkcs8Bytes: ByteArray): Boolean {
        if (pkcs8Bytes.isEmpty() || pkcs8Bytes.size > MAX_PKCS8_BYTES) return false
        return runCatching {
            val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes))
            val ecKey = key as? ECPrivateKey ?: return@runCatching false
            val params = ecKey.params
            if (params.curve != p256Params.curve ||
                params.generator != p256Params.generator ||
                params.order != p256Params.order ||
                params.cofactor != p256Params.cofactor
            ) {
                return@runCatching false
            }
            if (ecKey.s <= BigInteger.ZERO || ecKey.s >= params.order) return@runCatching false
            Signature.getInstance("SHA256withECDSA").initSign(ecKey)
            true
        }.getOrDefault(false)
    }

    fun validatePkcs8Ed25519PrivateKey(pkcs8Bytes: ByteArray): Boolean {
        if (pkcs8Bytes.isEmpty() || pkcs8Bytes.size > MAX_PKCS8_BYTES) return false
        if (!isValidEd25519Pkcs8Structure(pkcs8Bytes)) return false
        val algName = ed25519AlgorithmName ?: return true
        return runCatching {
            val key = KeyFactory.getInstance(algName).generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes))
            Signature.getInstance(algName).initSign(key)
            true
        }.getOrDefault(false)
    }

    fun validatePkcs8RsaPrivateKey(pkcs8Bytes: ByteArray): Boolean {
        if (pkcs8Bytes.isEmpty() || pkcs8Bytes.size > MAX_PKCS8_BYTES) return false
        return runCatching {
            val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes))
            val rsaKey = key as? RSAPrivateKey ?: return@runCatching false
            if (rsaKey.modulus.bitLength() !in MIN_RSA_KEY_BITS..MAX_RSA_KEY_BITS) return@runCatching false
            Signature.getInstance("SHA256withRSA").initSign(rsaKey)
            true
        }.getOrDefault(false)
    }

    fun validatePkcs8PrivateKey(pkcs8Bytes: ByteArray, algorithm: Int): Boolean = when (algorithm) {
        COSE_ALG_ES256 -> validatePkcs8EcPrivateKey(pkcs8Bytes)
        COSE_ALG_EDDSA -> validatePkcs8Ed25519PrivateKey(pkcs8Bytes)
        COSE_ALG_RS256 -> validatePkcs8RsaPrivateKey(pkcs8Bytes)
        else -> false
    }

    fun detectAlgorithmFromPkcs8(pkcs8Bytes: ByteArray): Int? = when {
        validatePkcs8EcPrivateKey(pkcs8Bytes) -> COSE_ALG_ES256
        validatePkcs8Ed25519PrivateKey(pkcs8Bytes) -> COSE_ALG_EDDSA
        validatePkcs8RsaPrivateKey(pkcs8Bytes) -> COSE_ALG_RS256
        else -> null
    }

    /**
     * 将 JWK EC P-256 原始私钥标量 d（无符号大端 1..32 字节）转换为标准 PKCS#8 DER
     */
    fun ecP256PrivateDToPkcs8(rawDBytes: ByteArray): ByteArray? {
        if (rawDBytes.isEmpty() || rawDBytes.size > 32) return null
        return runCatching {
            val s = BigInteger(1, rawDBytes)
            if (s <= BigInteger.ZERO || s >= p256Params.order) return@runCatching null
            val spec = java.security.spec.ECPrivateKeySpec(s, p256Params)
            val encoded = KeyFactory.getInstance("EC").generatePrivate(spec).encoded ?: return@runCatching null
            if (validatePkcs8EcPrivateKey(encoded)) {
                encoded
            } else {
                AesGcmCipher.wipe(encoded)
                null
            }
        }.getOrNull()
    }

    /**
     * 将 JWK Ed25519 32 字节私钥种子 d 包装为标准 RFC 8410 PKCS#8 DER（支持跨代设备纯字节封装）
     */
    fun ed25519SeedToPkcs8(seedBytes: ByteArray): ByteArray? {
        if (seedBytes.size != 32) return null
        val der = ByteArray(ED25519_PKCS8_PREFIX.size + 32)
        System.arraycopy(ED25519_PKCS8_PREFIX, 0, der, 0, ED25519_PKCS8_PREFIX.size)
        System.arraycopy(seedBytes, 0, der, ED25519_PKCS8_PREFIX.size, 32)
        return if (validatePkcs8Ed25519PrivateKey(der)) {
            der
        } else {
            AesGcmCipher.wipe(der)
            null
        }
    }

    /**
     * 将有符号正 BigInteger 精确编码为 32 字节大端无符号坐标（剥离 33B 前导 0x00 或左侧补零）
     */
    internal fun BigInteger.toUnsigned32Bytes(): ByteArray {
        require(this.signum() >= 0) { "EC coordinate must be non-negative" }
        val raw = this.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size == 33 && raw[0] == 0.toByte() -> raw.copyOfRange(1, 33)
            raw.size < 32 -> ByteArray(32).also { out ->
                System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
            }
            else -> throw IllegalArgumentException("EC coordinate exceeds 32 bytes: ${raw.size}")
        }
    }

    /**
     * 将正大整数编码为最短大端无符号字节数组（剥离 DER 正数符号前导 0x00，供 COSE RSA n/e 使用）
     */
    internal fun BigInteger.toUnsignedMinimalBytes(): ByteArray {
        require(this.signum() > 0) { "RSA parameter must be positive" }
        val raw = this.toByteArray()
        return if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }

    private fun extractEd25519RawPublicKey(spkiDer: ByteArray): ByteArray {
        require(spkiDer.size == ED25519_SPKI_PREFIX.size + 32) {
            "Unexpected Ed25519 SPKI length: ${spkiDer.size}"
        }
        for (i in ED25519_SPKI_PREFIX.indices) {
            require(spkiDer[i] == ED25519_SPKI_PREFIX[i]) {
                "Invalid Ed25519 SPKI header"
            }
        }
        return spkiDer.copyOfRange(ED25519_SPKI_PREFIX.size, spkiDer.size)
    }

    fun createPasskey(
        options: WebAuthnCreationOptions,
        resolvedRpId: String,
        origin: String,
        androidPackageName: String?,
        clientDataHash: ByteArray?
    ): CreatedPasskeyMaterial {
        val selectedAlg = selectPreferredAlgorithm(options.pubKeyCredAlgParams)
            ?: throw PasskeyNotSupportedAlgorithmException(
                "No supported WebAuthn algorithm in ${options.pubKeyCredAlgParams}"
            )
        if (clientDataHash != null) {
            require(clientDataHash.size == 32) { "clientDataHash must be 32 bytes" }
        }

        val normalizedRpId = normalizeRpId(resolvedRpId)
        require(normalizedRpId.isNotEmpty()) { "Empty rpId" }

        val keyPair = when (selectedAlg) {
            COSE_ALG_ES256 -> KeyPairGenerator.getInstance("EC").apply {
                initialize(ECGenParameterSpec("secp256r1"), secureRandom)
            }.generateKeyPair()
            COSE_ALG_EDDSA -> {
                val algName = ed25519AlgorithmName
                    ?: throw PasskeyNotSupportedAlgorithmException("Ed25519 unavailable on this device")
                KeyPairGenerator.getInstance(algName).generateKeyPair()
            }
            COSE_ALG_RS256 -> KeyPairGenerator.getInstance("RSA").apply {
                initialize(RSA_KEY_BITS, secureRandom)
            }.generateKeyPair()
            else -> throw PasskeyNotSupportedAlgorithmException("Unsupported COSE algorithm: $selectedAlg")
        }
        val spkiDer = keyPair.public.encoded
        val pkcs8Der = keyPair.private.encoded

        return try {
            val credentialId = ByteArray(CREDENTIAL_ID_BYTES).also { secureRandom.nextBytes(it) }
            val credentialIdB64Url = WebAuthnCodec.encodeBase64UrlNoPad(credentialId)

            val cosePublicKey = when (selectedAlg) {
                COSE_ALG_ES256 -> {
                    val ecPub = keyPair.public as ECPublicKey
                    CanonicalCbor.encode(
                        linkedMapOf<Int, Any>(
                            1 to COSE_KTY_EC2,
                            3 to COSE_ALG_ES256,
                            -1 to COSE_CRV_P256,
                            -2 to ecPub.w.affineX.toUnsigned32Bytes(),
                            -3 to ecPub.w.affineY.toUnsigned32Bytes()
                        )
                    )
                }
                COSE_ALG_EDDSA -> {
                    val rawPub = extractEd25519RawPublicKey(spkiDer)
                    CanonicalCbor.encode(
                        linkedMapOf<Int, Any>(
                            1 to COSE_KTY_OKP,
                            3 to COSE_ALG_EDDSA,
                            -1 to COSE_CRV_ED25519,
                            -2 to rawPub
                        )
                    )
                }
                COSE_ALG_RS256 -> {
                    val rsaPub = keyPair.public as RSAPublicKey
                    CanonicalCbor.encode(
                        linkedMapOf<Int, Any>(
                            1 to COSE_KTY_RSA,
                            3 to COSE_ALG_RS256,
                            -1 to rsaPub.modulus.toUnsignedMinimalBytes(),
                            -2 to rsaPub.publicExponent.toUnsignedMinimalBytes()
                        )
                    )
                }
                else -> throw PasskeyNotSupportedAlgorithmException("Unsupported COSE algorithm: $selectedAlg")
            }

            val flags = (FLAG_UP or FLAG_UV or FLAG_BE or FLAG_BS or FLAG_AT).toByte()
            val rpIdHash = sha256(normalizedRpId.toByteArray(Charsets.UTF_8))
            val authData = ByteArrayOutputStream(256 + cosePublicKey.size).apply {
                write(rpIdHash)
                write(flags.toInt())
                write(ZERO_SIGN_COUNT)
                write(LACLAVE_AAGUID)
                write((credentialId.size ushr 8) and 0xFF)
                write(credentialId.size and 0xFF)
                write(credentialId)
                write(cosePublicKey)
            }.toByteArray()

            val attestationObject = CanonicalCbor.encode(
                mapOf<String, Any>(
                    "fmt" to "none",
                    "attStmt" to emptyMap<Any, Any>(),
                    "authData" to authData
                )
            )

            val clientDataBytes = if (clientDataHash == null) {
                buildClientDataJson(
                    type = "webauthn.create",
                    challengeBase64Url = options.challengeBase64Url,
                    origin = origin,
                    androidPackageName = androidPackageName
                ).toByteArray(Charsets.UTF_8)
            } else null

            val responseJson = buildJsonObject {
                put("id", credentialIdB64Url)
                put("rawId", credentialIdB64Url)
                put("type", "public-key")
                put("authenticatorAttachment", "platform")
                put("response", buildJsonObject {
                    if (clientDataBytes != null) {
                        put("clientDataJSON", WebAuthnCodec.encodeBase64UrlNoPad(clientDataBytes))
                    }
                    put("attestationObject", WebAuthnCodec.encodeBase64UrlNoPad(attestationObject))
                    put("authenticatorData", WebAuthnCodec.encodeBase64UrlNoPad(authData))
                    put("publicKey", WebAuthnCodec.encodeBase64UrlNoPad(spkiDer))
                    put("publicKeyAlgorithm", selectedAlg)
                    put("transports", JsonArray(listOf(JsonPrimitive("internal"), JsonPrimitive("hybrid"))))
                })
                put("clientExtensionResults", buildJsonObject {
                    put("credProps", buildJsonObject {
                        put("rk", true)
                    })
                })
            }.toString()

            CreatedPasskeyMaterial(
                credentialIdBase64Url = credentialIdB64Url,
                privateKeyPkcs8 = pkcs8Der,
                registrationResponseJson = responseJson,
                algorithm = selectedAlg
            )
        } catch (t: Throwable) {
            AesGcmCipher.wipe(pkcs8Der)
            throw t
        }
    }

    fun signAssertion(
        credentialIdBase64Url: String,
        userHandleBase64Url: String,
        privateKeyPkcs8: ByteArray,
        challengeBase64Url: String,
        resolvedRpId: String,
        origin: String,
        androidPackageName: String?,
        clientDataHash: ByteArray?,
        algorithm: Int = COSE_ALG_ES256
    ): String {
        if (clientDataHash != null) {
            require(clientDataHash.size == 32) { "clientDataHash must be 32 bytes" }
        }
        val normalizedRpId = normalizeRpId(resolvedRpId)
        require(normalizedRpId.isNotEmpty()) { "Empty rpId" }

        val clientDataBytes = if (clientDataHash == null) {
            buildClientDataJson(
                type = "webauthn.get",
                challengeBase64Url = challengeBase64Url,
                origin = origin,
                androidPackageName = androidPackageName
            ).toByteArray(Charsets.UTF_8)
        } else null

        val effectiveClientDataHash = clientDataHash ?: sha256(checkNotNull(clientDataBytes))
        val flags = (FLAG_UP or FLAG_UV or FLAG_BE or FLAG_BS).toByte()
        val rpIdHash = sha256(normalizedRpId.toByteArray(Charsets.UTF_8))
        // WebAuthn L3 §7.2：BE=1, BS=1 可备份凭证的 signCount 恒定写 0x00000000
        val authData = ByteArrayOutputStream(37).apply {
            write(rpIdHash)
            write(flags.toInt())
            write(ZERO_SIGN_COUNT)
        }.toByteArray()

        val keyCopy = privateKeyPkcs8.copyOf()
        val signatureBytes = try {
            when (algorithm) {
                COSE_ALG_ES256 -> {
                    val privateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(keyCopy))
                    Signature.getInstance("SHA256withECDSA").apply {
                        initSign(privateKey, secureRandom)
                        update(authData)
                        update(effectiveClientDataHash)
                    }.sign()
                }
                COSE_ALG_EDDSA -> {
                    val algName = ed25519AlgorithmName
                        ?: throw PasskeyNotSupportedAlgorithmException("Ed25519 unavailable on this device")
                    val privateKey = KeyFactory.getInstance(algName).generatePrivate(PKCS8EncodedKeySpec(keyCopy))
                    Signature.getInstance(algName).apply {
                        initSign(privateKey)
                        update(authData)
                        update(effectiveClientDataHash)
                    }.sign()
                }
                COSE_ALG_RS256 -> {
                    val privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyCopy))
                    Signature.getInstance("SHA256withRSA").apply {
                        initSign(privateKey, secureRandom)
                        update(authData)
                        update(effectiveClientDataHash)
                    }.sign()
                }
                else -> throw PasskeyNotSupportedAlgorithmException("Unsupported COSE algorithm: $algorithm")
            }
        } finally {
            AesGcmCipher.wipe(keyCopy)
        }

        val normalizedCredId = WebAuthnCodec.normalizeBase64UrlNoPad(credentialIdBase64Url)
        val normalizedUserHandle = WebAuthnCodec.normalizeBase64UrlNoPad(userHandleBase64Url)

        return buildJsonObject {
            put("id", normalizedCredId)
            put("rawId", normalizedCredId)
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("response", buildJsonObject {
                if (clientDataBytes != null) {
                    put("clientDataJSON", WebAuthnCodec.encodeBase64UrlNoPad(clientDataBytes))
                }
                put("authenticatorData", WebAuthnCodec.encodeBase64UrlNoPad(authData))
                put("signature", WebAuthnCodec.encodeBase64UrlNoPad(signatureBytes))
                put("userHandle", normalizedUserHandle)
            })
            put("clientExtensionResults", buildJsonObject {})
        }.toString()
    }

    internal fun buildClientDataJson(
        type: String,
        challengeBase64Url: String,
        origin: String,
        androidPackageName: String?
    ): String {
        return buildJsonObject {
            put("type", type)
            put("challenge", challengeBase64Url)
            put("origin", origin)
            if (!androidPackageName.isNullOrBlank()) {
                put("androidPackageName", androidPackageName)
            }
        }.toString()
    }

    internal fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)
}
