package com.jc.laclave

import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.passkey.CanonicalCbor
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.core.passkey.PasskeyCryptoEngine.toUnsigned32Bytes
import com.jc.laclave.core.passkey.PasskeyNotSupportedAlgorithmException
import com.jc.laclave.core.passkey.PasskeyOriginVerifier
import com.jc.laclave.core.passkey.WebAuthnCodec
import com.jc.laclave.data.db.VaultCryptoMapper
import com.jc.laclave.data.prefs.AppPreferencesRepo
import com.jc.laclave.ui.editor.hasRetainedOrRecommendedUnboundPasskey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

class PasskeyCoreTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `canonical cbor sorts map keys by length then unsigned lex order and encodes utf8 and 64bit ints`() {
        // 1. CTAP2 AttestationObject 键序："fmt"(4B) < "attStmt"(8B) < "authData"(9B)
        val encoded = CanonicalCbor.encode(
            linkedMapOf<String, Any>(
                "authData" to byteArrayOf(1, 2),
                "attStmt" to emptyMap<Any, Any>(),
                "fmt" to "none"
            )
        )
        val fmtPos = indexOfSubArray(encoded, "fmt".toByteArray())
        val attStmtPos = indexOfSubArray(encoded, "attStmt".toByteArray())
        val authDataPos = indexOfSubArray(encoded, "authData".toByteArray())
        assertTrue("fmt 必须排在 attStmt 之前", fmtPos in 0 until attStmtPos)
        assertTrue("attStmt 必须排在 authData 之前", attStmtPos in 0 until authDataPos)

        // 2. COSE EC2 Key 键序：1(0x01) < 3(0x03) < -1(0x20) < -2(0x21) < -3(0x22)
        val coseMap = CanonicalCbor.encode(
            linkedMapOf<Int, Any>(
                -3 to byteArrayOf(0x33),
                -1 to 1,
                3 to -7,
                -2 to byteArrayOf(0x22),
                1 to 2
            )
        )
        // Map(5) = 0xA5, 后紧跟键 1(0x01) 值 2(0x02), 键 3(0x03) 值 -7(0x26), 键 -1(0x20) 值 1(0x01)
        assertEquals(0xA5.toByte(), coseMap[0])
        assertEquals(0x01.toByte(), coseMap[1])
        assertEquals(0x02.toByte(), coseMap[2])
        assertEquals(0x03.toByte(), coseMap[3])
        assertEquals(0x26.toByte(), coseMap[4])
        assertEquals(0x20.toByte(), coseMap[5])
        assertEquals(0x01.toByte(), coseMap[6])

        // 3. UTF-8 多字节文本必须按字节数（非 UTF-16 Char 数）编码长度
        val zh = CanonicalCbor.encode("秘钥") // 6 UTF-8 bytes => head = (3<<5)|6 = 0x66
        assertEquals(0x66.toByte(), zh[0])
        assertEquals(7, zh.size)

        // 4. 64-bit 大整数与负整数（8 字节 0x1B / 0x3B）
        val bigPos = CanonicalCbor.encode(0x1_0000_0000L)
        assertEquals(0x1B.toByte(), bigPos[0])
        assertEquals(9, bigPos.size)

        // 5. 无符号键比较：0x7F 必须小于 0x80
        assertTrue(CanonicalCbor.compareCanonicalKeys(byteArrayOf(0x7F), byteArrayOf(0x80.toByte())) < 0)
    }

    @Test
    fun `bigInteger toUnsigned32Bytes strips leading zero and left pads short coordinates`() {
        val thirtyThreeBytes = BigInteger(1, ByteArray(32) { 0xFF.toByte() })
        assertEquals(33, thirtyThreeBytes.toByteArray().size)
        val u32High = thirtyThreeBytes.toUnsigned32Bytes()
        assertEquals(32, u32High.size)
        assertTrue(u32High.all { it == 0xFF.toByte() })

        val shortVal = BigInteger.valueOf(0x1234L)
        val u32Low = shortVal.toUnsigned32Bytes()
        assertEquals(32, u32Low.size)
        assertEquals(0x12.toByte(), u32Low[30])
        assertEquals(0x34.toByte(), u32Low[31])
        for (i in 0 until 30) assertEquals(0.toByte(), u32Low[i])
    }

    @Test
    fun `webauthn create and assert verify cleanly with spki public key and constant zero signCount`() {
        val rawChallenge = ByteArray(32) { (it + 7).toByte() }
        val rawUserHandle = byteArrayOf(0x00, 0xFF.toByte(), 0x10, 0xAB.toByte(), 0x42, 0x99.toByte())
        val creationJson = """
            {
              "rp": {"id": "Example.COM.", "name": "Example"},
              "user": {
                "id": "${WebAuthnCodec.encodeBase64UrlNoPad(rawUserHandle)}",
                "name": "alice@example.com",
                "displayName": "Alice"
              },
              "challenge": "${WebAuthnCodec.encodeBase64UrlNoPad(rawChallenge)}",
              "pubKeyCredParams": [{"type": "public-key", "alg": -7}, {"type": "public-key", "alg": -257}]
            }
        """.trimIndent()
        val creationOpts = WebAuthnCodec.parseCreationOptions(creationJson)
        val origin = "https://www.example.com"
        val browserClientDataHash = PasskeyCryptoEngine.sha256(
            """{"type":"webauthn.create","challenge":"${creationOpts.challengeBase64Url}","origin":"$origin"}""".toByteArray()
        )

        val created = PasskeyCryptoEngine.createPasskey(
            options = creationOpts,
            resolvedRpId = "Example.COM.",
            origin = origin,
            androidPackageName = null,
            clientDataHash = browserClientDataHash
        )
        assertTrue("生成的私钥应通过 PKCS#8 P-256 合法性校验", PasskeyCryptoEngine.validatePkcs8EcPrivateKey(created.privateKeyPkcs8))

        val regObj = json.parseToJsonElement(created.registrationResponseJson).jsonObject
        assertEquals(created.credentialIdBase64Url, regObj["id"]?.jsonPrimitive?.content)
        assertEquals("public-key", regObj["type"]?.jsonPrimitive?.content)
        assertEquals("platform", regObj["authenticatorAttachment"]?.jsonPrimitive?.content)
        assertTrue(regObj["clientExtensionResults"]!!.jsonObject["credProps"]!!.jsonObject["rk"]!!.jsonPrimitive.boolean)

        val regResp = regObj["response"]!!.jsonObject
        assertNull("特权浏览器提供 clientDataHash 时严禁伪造 clientDataJSON", regResp["clientDataJSON"])
        assertEquals(-7, regResp["publicKeyAlgorithm"]!!.jsonPrimitive.int)
        val transports = regResp["transports"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("internal", "hybrid"), transports)

        val spkiBytes = WebAuthnCodec.decodeBase64Flexible(regResp["publicKey"]!!.jsonPrimitive.content)
        val pubKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spkiBytes))

        val regAuthData = WebAuthnCodec.decodeBase64Flexible(regResp["authenticatorData"]!!.jsonPrimitive.content)
        assertArrayEquals(
            PasskeyCryptoEngine.sha256("example.com".toByteArray()),
            regAuthData.copyOfRange(0, 32)
        )
        assertEquals(0x5D.toByte(), regAuthData[32]) // UP|UV|BE|BS|AT
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), regAuthData.copyOfRange(33, 37))

        // 原生 App 模式（clientDataHash == null）签名并用 SPKI 公钥实体验签
        val nativeOrigin = PasskeyOriginVerifier.computeAndroidApkOrigin(byteArrayOf(1, 2, 3, 4, 5))
        val assertChallenge = WebAuthnCodec.encodeBase64UrlNoPad(ByteArray(32) { (it + 33).toByte() })
        val assertionJson = PasskeyCryptoEngine.signAssertion(
            credentialIdBase64Url = created.credentialIdBase64Url,
            userHandleBase64Url = creationOpts.user.idBase64Url,
            privateKeyPkcs8 = created.privateKeyPkcs8,
            challengeBase64Url = assertChallenge,
            resolvedRpId = "EXAMPLE.COM",
            origin = nativeOrigin,
            androidPackageName = "com.example.app",
            clientDataHash = null
        )
        val assertObj = json.parseToJsonElement(assertionJson).jsonObject
        val assertResp = assertObj["response"]!!.jsonObject
        val clientDataBytes = WebAuthnCodec.decodeBase64Flexible(assertResp["clientDataJSON"]!!.jsonPrimitive.content)
        val assertAuthData = WebAuthnCodec.decodeBase64Flexible(assertResp["authenticatorData"]!!.jsonPrimitive.content)
        val sigDer = WebAuthnCodec.decodeBase64Flexible(assertResp["signature"]!!.jsonPrimitive.content)
        val returnedUserHandle = WebAuthnCodec.decodeBase64Flexible(assertResp["userHandle"]!!.jsonPrimitive.content)

        // 原始二进制 userHandle 必须 100% 无损透传
        assertArrayEquals(rawUserHandle, returnedUserHandle)
        // BE=1, BS=1 断言的 flags 必须为 0x1D 且 signCount 恒写 0x00000000
        assertEquals(37, assertAuthData.size)
        assertEquals(0x1D.toByte(), assertAuthData[32])
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), assertAuthData.copyOfRange(33, 37))

        val verified = Signature.getInstance("SHA256withECDSA").apply {
            initVerify(pubKey)
            update(assertAuthData)
            update(PasskeyCryptoEngine.sha256(clientDataBytes))
        }.verify(sigDer)
        assertTrue("SPKI 公钥必须能直接验证 Assertion ASN.1 DER 签名", verified)

        // 不受支持算法列表（如仅 PS256 -37）必须抛出 NotSupported 异常
        val unsupportedOnlyOpts = WebAuthnCodec.parseCreationOptions(
            """{"rp":{"id":"example.com","name":"Ex"},"user":{"id":"AQID","name":"u"},"challenge":"AQID","pubKeyCredParams":[{"type":"public-key","alg":-37}]}"""
        )
        var rejectedUnsupported = false
        try {
            PasskeyCryptoEngine.createPasskey(unsupportedOnlyOpts, "example.com", origin, null, null)
        } catch (_: PasskeyNotSupportedAlgorithmException) {
            rejectedUnsupported = true
        }
        assertTrue("无受支持算法时应拒绝创建", rejectedUnsupported)
    }

    @Test
    fun `passkey registration embeds deterministic rfc4122 v4 aaguid and negotiates es256 ed25519 rs256`() {
        // 1. 专属固定 AAGUID 字节与 RFC 4122 v4 / variant 1 位校验
        assertEquals(16, PasskeyCryptoEngine.LACLAVE_AAGUID.size)
        assertEquals(0x40, PasskeyCryptoEngine.LACLAVE_AAGUID[6].toInt() and 0xF0)
        assertEquals(0x80, PasskeyCryptoEngine.LACLAVE_AAGUID[8].toInt() and 0xC0)
        val aaguidUuid = java.nio.ByteBuffer.wrap(PasskeyCryptoEngine.LACLAVE_AAGUID).let {
            java.util.UUID(it.long, it.long).toString()
        }
        assertEquals(PasskeyCryptoEngine.LACLAVE_AAGUID_UUID, aaguidUuid)

        // 2. W3C WebAuthn L3 §5.3 算法顺序自动协商
        assertEquals(PasskeyCryptoEngine.COSE_ALG_ES256, PasskeyCryptoEngine.selectPreferredAlgorithm(emptyList()))
        assertEquals(
            PasskeyCryptoEngine.COSE_ALG_ES256,
            PasskeyCryptoEngine.selectPreferredAlgorithm(listOf(-7, -257))
        )
        assertEquals(
            PasskeyCryptoEngine.COSE_ALG_RS256,
            PasskeyCryptoEngine.selectPreferredAlgorithm(listOf(-257, -7))
        )
        assertNull(PasskeyCryptoEngine.selectPreferredAlgorithm(listOf(-37, -65535)))
        if (PasskeyCryptoEngine.isEd25519Available) {
            assertEquals(
                PasskeyCryptoEngine.COSE_ALG_EDDSA,
                PasskeyCryptoEngine.selectPreferredAlgorithm(listOf(-8, -7, -257))
            )
        }
        assertEquals("ES256", PasskeyCryptoEngine.algorithmDisplayName(PasskeyCryptoEngine.COSE_ALG_ES256))
        assertEquals("Ed25519", PasskeyCryptoEngine.algorithmDisplayName(PasskeyCryptoEngine.COSE_ALG_EDDSA))
        assertEquals("RS256", PasskeyCryptoEngine.algorithmDisplayName(PasskeyCryptoEngine.COSE_ALG_RS256))

        // 3. 验证 ES256 / RS256 / Ed25519 全链路注册、AAGUID 落点、SPKI 公钥实体验签与跨算法拒绝
        val algsToTest = buildList {
            add(PasskeyCryptoEngine.COSE_ALG_ES256)
            add(PasskeyCryptoEngine.COSE_ALG_RS256)
            if (PasskeyCryptoEngine.isEd25519Available) add(PasskeyCryptoEngine.COSE_ALG_EDDSA)
        }
        val createdByAlg = linkedMapOf<Int, ByteArray>()
        for (alg in algsToTest) {
            val createJson = """
                {
                  "rp": {"id": "multi.example", "name": "MultiAlg"},
                  "user": {"id": "dXNlci0x", "name": "user@multi.example", "displayName": "User"},
                  "challenge": "AQIDBAUGBwgJCgsMDQ4PEA",
                  "pubKeyCredParams": [{"type": "public-key", "alg": $alg}]
                }
            """.trimIndent()
            val opts = WebAuthnCodec.parseCreationOptions(createJson)
            val created = PasskeyCryptoEngine.createPasskey(
                options = opts,
                resolvedRpId = "multi.example",
                origin = "https://multi.example",
                androidPackageName = null,
                clientDataHash = null
            )
            assertEquals(alg, created.algorithm)
            assertEquals(alg, PasskeyCryptoEngine.detectAlgorithmFromPkcs8(created.privateKeyPkcs8))
            assertTrue(PasskeyCryptoEngine.validatePkcs8PrivateKey(created.privateKeyPkcs8, alg))
            createdByAlg[alg] = created.privateKeyPkcs8

            val regObj = json.parseToJsonElement(created.registrationResponseJson).jsonObject
            val regResp = regObj["response"]!!.jsonObject
            assertEquals(alg, regResp["publicKeyAlgorithm"]!!.jsonPrimitive.int)
            val regAuthData = WebAuthnCodec.decodeBase64Flexible(regResp["authenticatorData"]!!.jsonPrimitive.content)
            assertArrayEquals(
                "authenticatorData[37..52] 必须写入 La Clave 专属固定 AAGUID",
                PasskeyCryptoEngine.LACLAVE_AAGUID,
                regAuthData.copyOfRange(37, 53)
            )

            val spkiBytes = WebAuthnCodec.decodeBase64Flexible(regResp["publicKey"]!!.jsonPrimitive.content)
            val assertionJson = PasskeyCryptoEngine.signAssertion(
                credentialIdBase64Url = created.credentialIdBase64Url,
                userHandleBase64Url = opts.user.idBase64Url,
                privateKeyPkcs8 = created.privateKeyPkcs8,
                challengeBase64Url = "AQIDBAUGBwgJCgsMDQ4PEA",
                resolvedRpId = "multi.example",
                origin = "https://multi.example",
                androidPackageName = null,
                clientDataHash = null,
                algorithm = alg
            )
            val assertResp = json.parseToJsonElement(assertionJson).jsonObject["response"]!!.jsonObject
            val clientDataBytes = WebAuthnCodec.decodeBase64Flexible(assertResp["clientDataJSON"]!!.jsonPrimitive.content)
            val assertAuthData = WebAuthnCodec.decodeBase64Flexible(assertResp["authenticatorData"]!!.jsonPrimitive.content)
            val sigBytes = WebAuthnCodec.decodeBase64Flexible(assertResp["signature"]!!.jsonPrimitive.content)

            val (kfAlg, sigAlg) = when (alg) {
                PasskeyCryptoEngine.COSE_ALG_ES256 -> "EC" to "SHA256withECDSA"
                PasskeyCryptoEngine.COSE_ALG_EDDSA -> "Ed25519" to "Ed25519"
                PasskeyCryptoEngine.COSE_ALG_RS256 -> "RSA" to "SHA256withRSA"
                else -> error("unexpected")
            }
            val pubKey = KeyFactory.getInstance(kfAlg).generatePublic(X509EncodedKeySpec(spkiBytes))
            val verified = Signature.getInstance(sigAlg).apply {
                initVerify(pubKey)
                update(assertAuthData)
                update(PasskeyCryptoEngine.sha256(clientDataBytes))
            }.verify(sigBytes)
            assertTrue("算法 $alg 的 SPKI 公钥必须能直接验证 Assertion 签名", verified)
        }

        // 4. 跨算法私钥校验必须严格拒绝
        assertFalse(
            PasskeyCryptoEngine.validatePkcs8PrivateKey(
                createdByAlg[PasskeyCryptoEngine.COSE_ALG_RS256]!!,
                PasskeyCryptoEngine.COSE_ALG_ES256
            )
        )
        assertFalse(
            PasskeyCryptoEngine.validatePkcs8PrivateKey(
                createdByAlg[PasskeyCryptoEngine.COSE_ALG_ES256]!!,
                PasskeyCryptoEngine.COSE_ALG_RS256
            )
        )
    }

    @Test
    fun `origin verifier enforces https preserves www rejects ip and public suffixes`() {
        assertTrue(PasskeyOriginVerifier.isValidWebOriginForRpId("https://www.github.com", "github.com"))
        assertTrue(PasskeyOriginVerifier.isValidWebOriginForRpId("https://www.github.com", "www.github.com"))
        assertFalse("保留 www.，不允许反向越权匹配", PasskeyOriginVerifier.isValidWebOriginForRpId("https://github.com", "www.github.com"))
        assertFalse("必须强制 https://", PasskeyOriginVerifier.isValidWebOriginForRpId("http://github.com", "github.com"))
        assertFalse("严禁 IPv4 字面量", PasskeyOriginVerifier.isValidWebOriginForRpId("https://192.168.1.1", "192.168.1.1"))
        assertFalse("严禁 IPv6 字面量", PasskeyOriginVerifier.isValidWebOriginForRpId("https://[::1]", "::1"))
        assertFalse("严禁跨租户公共后缀 co.uk", PasskeyOriginVerifier.isValidWebOriginForRpId("https://bank.co.uk", "co.uk"))
        assertFalse("严禁跨租户公共后缀 github.io", PasskeyOriginVerifier.isValidWebOriginForRpId("https://user.github.io", "github.io"))
        assertFalse("严禁跨租户公共后缀 com.cn", PasskeyOriginVerifier.isValidWebOriginForRpId("https://site.com.cn", "com.cn"))
        assertFalse("非同域严禁通过", PasskeyOriginVerifier.isValidWebOriginForRpId("https://evil-github.com", "github.com"))

        val apkOrigin = PasskeyOriginVerifier.computeAndroidApkOrigin(byteArrayOf(0x01, 0x02, 0x03))
        assertTrue(apkOrigin.startsWith("android:apk-key-hash:"))
        assertFalse("Android APK origin 哈希不应包含 base64 padding =", apkOrigin.contains('='))
    }

    @Test
    fun `privileged allowlist raw json is valid and contains release browsers without userdebug`() {
        val candidates = listOf(
            File("src/main/res/raw/passkey_privileged_apps.json"),
            File("app/src/main/res/raw/passkey_privileged_apps.json")
        )
        val file = candidates.firstOrNull { it.exists() } ?: error("未找到 passkey_privileged_apps.json")
        assertTrue("白名单体积应精简 (< 32KB)", file.length() < 32 * 1024)
        val root = json.parseToJsonElement(file.readText()).jsonObject
        val apps = root["apps"]!!.jsonArray
        assertTrue("应覆盖至少 80 款已验签 release 应用", apps.size >= 80)
        val pkgs = apps.map { it.jsonObject["info"]!!.jsonObject["package_name"]!!.jsonPrimitive.content }.toSet()
        assertTrue("com.android.chrome" in pkgs)
        assertTrue("org.mozilla.firefox" in pkgs)
        assertTrue("com.microsoft.emmx" in pkgs)
        assertTrue("com.google.android.gms" in pkgs)
        assertTrue("com.fido.fido2client" in pkgs)
        assertTrue("com.oplus.credential" in pkgs)
        assertTrue("com.android.browser" in pkgs)
        assertTrue("com.sec.android.app.sbrowser" in pkgs)
        assertTrue("com.heytap.browser" in pkgs)
        for (app in apps) {
            val sigs = app.jsonObject["info"]!!.jsonObject["signatures"]!!.jsonArray
            for (sig in sigs) {
                assertEquals("release", sig.jsonObject["build"]!!.jsonPrimitive.content)
            }
        }
    }

    @Test
    fun `single oem allowlist builder and unlinked passkey history codec roundtrip cleanly`() {
        val oemJson = PasskeyOriginVerifier.buildSingleAppAllowlistJson("com.vivo.browser", byteArrayOf(1, 2, 3, 4))
        val parsed = json.parseToJsonElement(oemJson).jsonObject
        val app = parsed["apps"]!!.jsonArray.single().jsonObject["info"]!!.jsonObject
        assertEquals("com.vivo.browser", app["package_name"]!!.jsonPrimitive.content)
        val sig = app["signatures"]!!.jsonArray.single().jsonObject
        assertEquals("release", sig["build"]!!.jsonPrimitive.content)
        val fp = sig["cert_fingerprint_sha256"]!!.jsonPrimitive.content
        assertEquals(95, fp.length) // 32 bytes * 2 hex + 31 colons
        assertTrue(fp.matches(Regex("^([0-9A-F]{2}:){31}[0-9A-F]{2}$")))

        val history = linkedMapOf("cred_alpha-1" to 101L, "cred_beta_2" to 202L)
        val encoded = AppPreferencesRepo.encodeUnlinkedPasskeyHistory(history)
        assertEquals(history, AppPreferencesRepo.parseUnlinkedPasskeyHistory(encoded))
        assertTrue(AppPreferencesRepo.parseUnlinkedPasskeyHistory("").isEmpty())
        assertEquals(
            mapOf("validCred" to 42L),
            AppPreferencesRepo.parseUnlinkedPasskeyHistory("badtoken,validCred:42,:99,noNum:abc")
        )

        val standaloneChatGpt = PasskeyCredentialDto(
            credentialId = "cred_chatgpt",
            entryId = null,
            rpId = "chatgpt.com",
            rpName = "ChatGPT",
            userHandle = "dXNlcg",
            userName = "alice@example.com",
            userDisplayName = "Alice"
        )
        assertTrue(
            "独立保存的未绑定 Passkey 命中品牌/标题推荐时应反向触发账号抽屉入口",
            hasRetainedOrRecommendedUnboundPasskey(
                allPasskeys = listOf(standaloneChatGpt),
                currentEditingNoteId = 7L,
                accountTitle = "OpenAI",
                accountName = "alice@example.com",
                editorUris = emptyList(),
                unlinkedPasskeyHistory = emptyMap()
            )
        )
        assertFalse(
            "无关账号不应误显示未绑定 Passkey 入口条",
            hasRetainedOrRecommendedUnboundPasskey(
                allPasskeys = listOf(standaloneChatGpt),
                currentEditingNoteId = 8L,
                accountTitle = "招商银行",
                accountName = "62258888",
                editorUris = listOf("https://cmbchina.com"),
                unlinkedPasskeyHistory = emptyMap()
            )
        )
        assertTrue(
            "曾绑定当前账号但解绑未删的 Passkey 即使标题不匹配也应保留入口条",
            hasRetainedOrRecommendedUnboundPasskey(
                allPasskeys = listOf(standaloneChatGpt),
                currentEditingNoteId = 8L,
                accountTitle = "自定义工作项",
                accountName = "",
                editorUris = emptyList(),
                unlinkedPasskeyHistory = mapOf("cred_chatgpt" to 8L)
            )
        )
    }

    @Test
    fun `vault crypto mapper encrypts passkey fields and validates pkcs8 import integrity`() {
        val dek = ByteArray(32) { (it * 3 + 1).toByte() }
        val creationOpts = WebAuthnCodec.parseCreationOptions(
            """{"rp":{"id":"example.com","name":"Example"},"user":{"id":"AQIDBA==","name":"bob"},"challenge":"AQIDBA"}"""
        )
        val created = PasskeyCryptoEngine.createPasskey(creationOpts, "example.com", "https://example.com", null, null)
        val entity = VaultCryptoMapper.toPasskeyEntity(
            credentialIdBase64Url = created.credentialIdBase64Url,
            entryId = 100L,
            rpId = "Example.COM",
            rpName = "Example",
            userHandleBase64Url = creationOpts.user.idBase64Url,
            userName = "bob",
            userDisplayName = "Bob",
            privateKeyPkcs8 = created.privateKeyPkcs8,
            origin = null,
            dekBytes = dek
        )
        assertFalse("rpId 列必须为密文", entity.rpId.contains("example.com", ignoreCase = true))
        assertEquals(VaultCryptoMapper.computePasskeyRpIdHash(dek, "example.com"), entity.rpIdHash)

        val dto = VaultCryptoMapper.toPasskeyDto(entity, dek)!!
        assertEquals("example.com", dto.rpId)
        assertEquals("bob", dto.userName)
        assertEquals(100L, dto.entryId)
        assertEquals(-7, dto.algorithm)
        assertNull(dto.origin)

        val decryptedKey = VaultCryptoMapper.decryptPasskeyPrivateKeyPkcs8(entity, dek)
        assertArrayEquals(created.privateKeyPkcs8, decryptedKey)
        AesGcmCipher.wipe(decryptedKey)

        assertFalse("损坏字节不应通过 PKCS#8 合法性校验", PasskeyCryptoEngine.validatePkcs8EcPrivateKey(byteArrayOf(1, 2, 3, 4)))
        assertFalse("空字节不应通过 PKCS#8 合法性校验", PasskeyCryptoEngine.validatePkcs8EcPrivateKey(ByteArray(0)))
    }

    @Test
    fun `room schema v3 migration contract drops old rpId index and adds rpIdHash originEnc lastUsedAt algorithm`() {
        val candidates = listOf(
            File("schemas/com.jc.laclave.data.db.LaClaveDatabase/3.json"),
            File("app/schemas/com.jc.laclave.data.db.LaClaveDatabase/3.json")
        )
        val schema3 = candidates.firstOrNull { it.exists() }
            ?: error("未找到 Room 导出的 3.json Schema 契约文件")
        val root = json.parseToJsonElement(schema3.readText()).jsonObject
        val db = root["database"]!!.jsonObject
        assertEquals(3, db["version"]!!.jsonPrimitive.int)

        val passkeyTable = db["entities"]!!.jsonArray
            .map { it.jsonObject }
            .first { it["tableName"]!!.jsonPrimitive.content == "passkey_credentials" }
        val columnNames = passkeyTable["fields"]!!.jsonArray
            .map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
            .toSet()
        assertTrue("rpIdHash" in columnNames)
        assertTrue("originEnc" in columnNames)
        assertTrue("lastUsedAt" in columnNames)
        assertTrue("algorithm" in columnNames)

        val indexNames = passkeyTable["indices"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
            .toSet()
        assertFalse("旧 index_passkey_credentials_rpId 必须已移除", "index_passkey_credentials_rpId" in indexNames)
        assertTrue("新 index_passkey_credentials_rpIdHash 必须存在", "index_passkey_credentials_rpIdHash" in indexNames)
        assertTrue("index_passkey_credentials_entryId 必须保留", "index_passkey_credentials_entryId" in indexNames)
    }

    @Test
    fun `webauthn codec rejects padding-only base64 oversized json and prevents allowCredentials fail-open`() {
        assertThrows(IllegalArgumentException::class.java) {
            WebAuthnCodec.decodeBase64Flexible("====")
        }
        assertThrows(IllegalArgumentException::class.java) {
            WebAuthnCodec.parseRequestOptions("""{"rpId":"github.com","challenge":"===="}""")
        }
        val hugeJson = """{"rpId":"github.com","challenge":"AQID","pad":"${"a".repeat(70_000)}"}"""
        assertThrows(IllegalArgumentException::class.java) {
            WebAuthnCodec.parseRequestOptions(hugeJson)
        }

        val malformedAllow = WebAuthnCodec.parseRequestOptions(
            """{"rpId":"github.com","challenge":"AQIDBA","allowCredentials":[{"type":"public-key","id":"!!!"}]}"""
        )
        assertTrue("非空畸形 allowCredentials 必须标记 hasAllowCredentials=true 防止 Fail-Open", malformedAllow.hasAllowCredentials)
        assertTrue(malformedAllow.allowCredentialIds.isEmpty())

        val emptyAllow = WebAuthnCodec.parseRequestOptions(
            """{"rpId":"github.com","challenge":"AQIDBA","allowCredentials":[]}"""
        )
        assertFalse(emptyAllow.hasAllowCredentials)

        val crossPlatformCreate = WebAuthnCodec.parseCreationOptions(
            """
            {
              "rp":{"id":"example.com","name":"Example"},
              "user":{"id":"dXNlcg","name":"u","displayName":"U"},
              "challenge":"AQIDBA",
              "pubKeyCredParams":[{"type":"public-key","alg":-7}],
              "authenticatorSelection":{"authenticatorAttachment":"cross-platform"}
            }
            """.trimIndent()
        )
        assertEquals("cross-platform", crossPlatformCreate.authenticatorAttachment)
    }

    @Test
    fun `origin verifier rejects malformed origins numeric tld and validates p256 curve and byte encryption compat`() {
        assertNull(PasskeyOriginVerifier.extractHttpsHost("https://@github.com"))
        assertNull(PasskeyOriginVerifier.extractHttpsHost("https://github.com/login"))
        assertNull(PasskeyOriginVerifier.extractHttpsHost("https://github.com?next=1"))
        assertFalse(PasskeyOriginVerifier.isValidRpIdSyntax("127.1"))
        assertFalse(PasskeyOriginVerifier.isValidRpIdSyntax("192.168.1"))

        val p384Key = java.security.KeyPairGenerator.getInstance("EC").apply {
            initialize(java.security.spec.ECGenParameterSpec("secp384r1"))
        }.generateKeyPair().private.encoded
        assertFalse("非 P-256 曲线私钥必须被拒绝", PasskeyCryptoEngine.validatePkcs8EcPrivateKey(p384Key))

        // 验证 AesGcmCipher.encryptBytes 与既有 String 解密 100% 互通兼容
        val dek = ByteArray(32) { (it + 7).toByte() }
        val payload = AesGcmCipher.encryptBytes(dek, "YWJjMTIz".toByteArray(Charsets.UTF_8))
        assertEquals("YWJjMTIz", AesGcmCipher.decrypt(dek, payload.ciphertext, payload.iv))

        // 验证荣耀预装系统浏览器白名单生效
        assertTrue(
            com.jc.laclave.core.autofill.TrustedBrowserWhitelist.evaluateTrust(
                packageName = "com.hihonor.baidu.browser",
                isSystemApp = true,
                signerSha256Set = setOf("a".repeat(64))
            )
        )
        assertFalse(
            com.jc.laclave.core.autofill.TrustedBrowserWhitelist.evaluateTrust(
                packageName = "com.hihonor.baidu.browser",
                isSystemApp = false,
                signerSha256Set = setOf("a".repeat(64))
            )
        )
    }

    @Test
    fun `ed25519 pure byte validation webauthn non-primitive resilience and oem browser variants`() {
        // 1. 纯字节 RFC 8410 Ed25519 封装与校验（含损坏 OID 拒收）
        val seed = ByteArray(32) { (it + 1).toByte() }
        val edDer = PasskeyCryptoEngine.ed25519SeedToPkcs8(seed)
        assertNotNull(edDer)
        assertEquals(48, edDer!!.size)
        assertTrue(PasskeyCryptoEngine.isValidEd25519Pkcs8Structure(edDer))
        assertTrue(PasskeyCryptoEngine.validatePkcs8Ed25519PrivateKey(edDer))

        val tamperedOid = edDer.copyOf().apply { this[11] = 0x71 }
        assertFalse(PasskeyCryptoEngine.isValidEd25519Pkcs8Structure(tamperedOid))
        assertFalse(PasskeyCryptoEngine.validatePkcs8Ed25519PrivateKey(tamperedOid))
        assertFalse(PasskeyCryptoEngine.validatePkcs8Ed25519PrivateKey(ByteArray(47)))
        AesGcmCipher.wipe(edDer)
        AesGcmCipher.wipe(tamperedOid)

        // 2. WebAuthnCodec 遇到非字符串/非原始 JSON 字段时必须安全拒绝或跳过，不泄底层异常
        assertThrows(IllegalArgumentException::class.java) {
            WebAuthnCodec.parseCreationOptions("""{"rp":{"id":["not-string"]},"user":{"id":{"nested":1}},"challenge":"AQIDBA"}""")
        }
        val toleratedReq = WebAuthnCodec.parseRequestOptions(
            """{"rpId":{"bad":true},"challenge":"AQIDBA","allowCredentials":[{"id":["bad-array"]}]}"""
        )
        assertNull(toleratedReq.rpId)
        assertTrue(toleratedReq.hasAllowCredentials)
        assertTrue(toleratedReq.allowCredentialIds.isEmpty())

        // 3. 新增国产 OEM 系统浏览器包名仅允许系统分区放行
        for (pkg in listOf("com.oplus.browser", "com.honor.browser", "com.mi.browser", "com.iqoo.browser")) {
            assertTrue(
                com.jc.laclave.core.autofill.TrustedBrowserWhitelist.evaluateTrust(
                    packageName = pkg,
                    isSystemApp = true,
                    signerSha256Set = setOf("b".repeat(64))
                )
            )
            assertFalse(
                com.jc.laclave.core.autofill.TrustedBrowserWhitelist.evaluateTrust(
                    packageName = pkg,
                    isSystemApp = false,
                    signerSha256Set = setOf("b".repeat(64))
                )
            )
        }
    }

    private fun indexOfSubArray(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
