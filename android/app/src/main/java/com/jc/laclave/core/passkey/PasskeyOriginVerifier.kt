package com.jc.laclave.core.passkey

import androidx.credentials.provider.CallingAppInfo
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

sealed class ResolvedPasskeyOrigin {
    abstract val origin: String
    abstract val rpId: String
    abstract val packageName: String

    data class PrivilegedBrowser(
        override val origin: String,
        override val rpId: String,
        override val packageName: String
    ) : ResolvedPasskeyOrigin()

    data class NativeApp(
        override val origin: String,
        override val rpId: String,
        override val packageName: String
    ) : ResolvedPasskeyOrigin()
}

sealed class OriginVerificationResult {
    data class Verified(val resolved: ResolvedPasskeyOrigin) : OriginVerificationResult()
    data class Rejected(val reason: String) : OriginVerificationResult()
}

/**
 * 严格离线 Passkey Origin 与 RP ID 安全校验器：
 * - 独立于自动填充 URI 归一化器，完整保留 "www."、强制 https://、拒绝 IP 字面量与公共后缀
 * - 硬安全门禁：仅特权浏览器白名单验签通过才允许消费 clientDataHash，任何非特权原生 App 携带 clientDataHash 直接拒绝
 * - 原生 App 证书直接取自 CallingAppInfo.signingInfo（拒绝多签名，零 PackageManager 查询）
 */
object PasskeyOriginVerifier {

    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")

    // 常见多级公共后缀阻断表，防范跨租户注册公共后缀 RP ID
    private val PUBLIC_SUFFIX_BLOCKLIST = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk",
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
        "co.jp", "ne.jp", "or.jp", "go.jp", "ac.jp",
        "com.au", "net.au", "org.au", "edu.au",
        "com.hk", "com.tw", "com.sg", "com.br", "com.mx", "com.tr", "com.ar",
        "co.kr", "co.in", "co.id", "co.nz", "co.za", "co.il",
        "github.io", "gitlab.io", "pages.dev", "web.app", "firebaseapp.com",
        "appspot.com", "herokuapp.com", "netlify.app", "vercel.app",
        "cloudfront.net", "amazonaws.com", "azurewebsites.net", "workers.dev"
    )

    fun verifyCallingOrigin(
        callingAppInfo: CallingAppInfo,
        requestedRpId: String?,
        clientDataHash: ByteArray?,
        privilegedAllowlistJson: String,
        isVerifiedOemSystemBrowser: Boolean = false
    ): OriginVerificationResult {
        if (callingAppInfo.isOriginPopulated()) {
            val verifiedOrigin = resolvePrivilegedOrigin(
                callingAppInfo = callingAppInfo,
                privilegedAllowlistJson = privilegedAllowlistJson,
                isVerifiedOemSystemBrowser = isVerifiedOemSystemBrowser
            ) ?: return OriginVerificationResult.Rejected("Unprivileged browser origin")

            if (clientDataHash != null && clientDataHash.size != 32) {
                return OriginVerificationResult.Rejected("Invalid clientDataHash length")
            }

            // 特权系统代理转发原生 App 的 android:apk-key-hash: Origin，归类为 NativeApp 并保留二次确认
            if (verifiedOrigin.startsWith("android:apk-key-hash:")) {
                val hashPayload = verifiedOrigin.removePrefix("android:apk-key-hash:")
                val decodedHash = runCatching { WebAuthnCodec.decodeBase64Flexible(hashPayload) }.getOrNull()
                if (decodedHash == null || decodedHash.size != 32) {
                    return OriginVerificationResult.Rejected("Invalid delegated apk origin")
                }
                val effectiveRpId = requestedRpId?.let { PasskeyCryptoEngine.normalizeRpId(it) }
                    ?.takeIf { isValidRpIdSyntax(it) }
                    ?: return OriginVerificationResult.Rejected("Delegated native app requires valid rpId")
                return OriginVerificationResult.Verified(
                    ResolvedPasskeyOrigin.NativeApp(
                        origin = verifiedOrigin,
                        rpId = effectiveRpId,
                        packageName = callingAppInfo.packageName
                    )
                )
            }

            val effectiveRpId = requestedRpId?.let { PasskeyCryptoEngine.normalizeRpId(it) }
                ?.takeIf { it.isNotEmpty() }
                ?: extractHttpsHost(verifiedOrigin)
                ?: return OriginVerificationResult.Rejected("Invalid rpId")

            if (!isValidWebOriginForRpId(verifiedOrigin, effectiveRpId)) {
                return OriginVerificationResult.Rejected("Web origin does not match rpId")
            }
            return OriginVerificationResult.Verified(
                ResolvedPasskeyOrigin.PrivilegedBrowser(
                    origin = verifiedOrigin,
                    rpId = effectiveRpId,
                    packageName = callingAppInfo.packageName
                )
            )
        }

        // 非特权原生 App 严禁自带 clientDataHash，防止伪造浏览器声明绕过 Origin 绑定
        if (clientDataHash != null) {
            return OriginVerificationResult.Rejected("Non-privileged app cannot supply clientDataHash")
        }

        val signingInfo = callingAppInfo.signingInfo
        if (signingInfo.hasMultipleSigners()) {
            return OriginVerificationResult.Rejected("Multiple APK signers are not allowed")
        }
        val signers = signingInfo.apkContentsSigners
        if (signers.isNullOrEmpty()) {
            return OriginVerificationResult.Rejected("Missing APK signing certificate")
        }

        val effectiveRpId = requestedRpId?.let { PasskeyCryptoEngine.normalizeRpId(it) }
            ?.takeIf { isValidRpIdSyntax(it) }
            ?: return OriginVerificationResult.Rejected("Native app requires valid rpId")

        val apkOrigin = computeAndroidApkOrigin(signers[0].toByteArray())
        return OriginVerificationResult.Verified(
            ResolvedPasskeyOrigin.NativeApp(
                origin = apkOrigin,
                rpId = effectiveRpId,
                packageName = callingAppInfo.packageName
            )
        )
    }

    /**
     * 解析特权浏览器委托的 Web Origin：
     * - 优先匹配静态已验签 release 白名单；
     * - 仅当调用方确认为只读系统分区预装的 OEM 浏览器且单签名时，按其当前单证书指纹构造临时单条目白名单核验
     */
    fun resolvePrivilegedOrigin(
        callingAppInfo: CallingAppInfo,
        privilegedAllowlistJson: String,
        isVerifiedOemSystemBrowser: Boolean = false
    ): String? {
        val staticHit = runCatching { callingAppInfo.getOrigin(privilegedAllowlistJson) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (staticHit != null) return staticHit

        if (!isVerifiedOemSystemBrowser) return null
        val signingInfo = callingAppInfo.signingInfo
        if (signingInfo.hasMultipleSigners()) return null
        val signers = signingInfo.apkContentsSigners
        if (signers.isNullOrEmpty() || signers.size != 1) return null

        val oemAllowlist = buildSingleAppAllowlistJson(
            packageName = callingAppInfo.packageName,
            certBytes = signers[0].toByteArray()
        )
        return runCatching { callingAppInfo.getOrigin(oemAllowlist) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    internal fun buildSingleAppAllowlistJson(packageName: String, certBytes: ByteArray): String {
        require(packageName.isNotBlank()) { "Empty package name" }
        require(certBytes.isNotEmpty()) { "Empty certificate bytes" }
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        val fp = buildString(digest.size * 3 - 1) {
            for (i in digest.indices) {
                if (i > 0) append(':')
                val v = digest[i].toInt() and 0xFF
                val hi = (v ushr 4) and 0x0F
                val lo = v and 0x0F
                append(HEX_UPPER[hi])
                append(HEX_UPPER[lo])
            }
        }
        val escapedPkg = packageName.replace("\\", "\\\\").replace("\"", "\\\"")
        return """{"apps":[{"type":"android","info":{"package_name":"$escapedPkg","signatures":[{"build":"release","cert_fingerprint_sha256":"$fp"}]}}]}"""
    }

    private val HEX_UPPER = "0123456789ABCDEF".toCharArray()

    /**
     * 计算 Android 原生应用的标准离线 Origin：android:apk-key-hash:<b64url-nopad(SHA-256(cert))>
     */
    fun computeAndroidApkOrigin(certBytes: ByteArray): String {
        require(certBytes.isNotEmpty()) { "Empty certificate bytes" }
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        return "android:apk-key-hash:${WebAuthnCodec.encodeBase64UrlNoPad(digest)}"
    }

    fun extractHttpsHost(origin: String): String? {
        val uri = runCatching { URI(origin.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.rawUserInfo != null) return null
        if (!uri.rawPath.isNullOrEmpty() || uri.rawQuery != null || uri.rawFragment != null) return null
        if (uri.port != -1 && uri.port !in 1..65535) return null
        val host = uri.host?.trim()?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
        if (host.isEmpty() || isIpLiteral(host)) return null
        return host
    }

    /**
     * 严格校验 Web Origin 与 rpId 归属（保留 www.、强制 https://、禁 IP 与公共后缀）
     */
    fun isValidWebOriginForRpId(origin: String, rpId: String): Boolean {
        val host = extractHttpsHost(origin) ?: return false
        val normalizedRpId = PasskeyCryptoEngine.normalizeRpId(rpId)
        if (!isValidRpIdSyntax(normalizedRpId)) return false
        return host == normalizedRpId || host.endsWith(".$normalizedRpId")
    }

    fun isValidRpIdSyntax(rpId: String): Boolean {
        val clean = PasskeyCryptoEngine.normalizeRpId(rpId)
        if (clean.isEmpty() || clean.length > 253) return false
        if (isIpLiteral(clean)) return false
        if (clean in PUBLIC_SUFFIX_BLOCKLIST) return false
        val labels = clean.split('.')
        if (labels.size < 2) return false
        if (labels.last().all { it.isDigit() }) return false
        return labels.all { DOMAIN_LABEL_REGEX.matches(it) }
    }

    private fun isIpLiteral(host: String): Boolean {
        if (host.contains(':') || host.startsWith('[')) return true
        return IPV4_REGEX.matches(host)
    }
}
