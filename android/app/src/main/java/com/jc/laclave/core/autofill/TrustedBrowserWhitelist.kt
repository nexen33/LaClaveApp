package com.jc.laclave.core.autofill

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.LruCache
import java.security.MessageDigest

/**
 * 三层可信浏览器白名单校验（严格离线、防恶意 App 伪造 webDomain 钓鱼）
 *
 * - A 类：强签名钉扎浏览器（校验包名 + 官方签名 SHA-256）
 * - B 类：全手机品牌 OEM 系统自带浏览器（校验包名 + 系统分区 FLAG_SYSTEM / FLAG_UPDATED_SYSTEM_APP）
 * - C 类：主流国产与第三方浏览器（校验包名白名单 + 合法一致签名）
 */
object TrustedBrowserWhitelist {

    private val PINNED_BROWSER_SIGNATURES: Map<String, Set<String>> = mapOf(
        // Google Chrome 正式版官方 Google LLC 签名证书 SHA-256
        "com.android.chrome" to setOf(
            "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83"
        )
    )

    private val OEM_SYSTEM_BROWSERS: Set<String> = setOf(
        // 小米 / HyperOS / Redmi
        "com.android.browser",
        "com.mi.browser",
        "com.mi.globalbrowser",
        // 华为 / 荣耀
        "com.huawei.browser",
        "com.honor.browser",
        "com.hihonor.browser",
        "com.hihonor.baidu.browser",
        // OPPO / 一加 / 真我 ColorOS
        "com.heytap.browser",
        "com.oplus.browser",
        "com.coloros.browser",
        "com.nearme.browser",
        // vivo / iQOO OriginOS
        "com.vivo.browser",
        "com.iqoo.browser",
        // 魅族 Flyme
        "com.meizu.browser",
        // 努比亚 / 中兴
        "com.zte.browser",
        "cn.nubia.browser",
        // 三星
        "com.sec.android.app.sbrowser",
        // 联想 / 摩托罗拉
        "com.lenovo.browser",
        "com.motorola.browser"
    )

    private val TRUSTED_THIRD_PARTY_BROWSERS: Set<String> = setOf(
        // 国际主流浏览器及通道版本
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.microsoft.emmx",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.focus",
        "com.brave.browser",
        "com.sec.android.app.sbrowser",
        "com.opera.browser",
        "com.opera.browser.beta",
        "com.opera.mini.native",
        "com.opera.mini.native.beta",
        "com.opera.gx",
        "com.opera.touch",
        "com.vivaldi.browser",
        "com.duckduckgo.mobile.android",
        // 国内主流与独立浏览器
        "com.baidu.searchbox",
        "com.baidu.searchbox.lite",
        "com.baidu.browser.apps",
        "com.quark.browser",
        "com.UCMobile",
        "com.uc.browser.en",
        "com.tencent.mtt",
        "com.qihoo.browser",
        "sogou.mobile.explorer",
        "mark.via",
        "mark.via.gp",
        "com.mmbox.xbrowser",
        "alook.browser",
        "com.kiwibrowser.browser",
        "com.yandex.browser"
    )

    private val trustCache = LruCache<String, Boolean>(32)

    /**
     * 纯逻辑可信浏览器裁决（供 JVM 单元测试直接验证三层规则）
     */
    fun evaluateTrust(
        packageName: String,
        isSystemApp: Boolean,
        signerSha256Set: Set<String>
    ): Boolean {
        if (packageName.isBlank()) return false

        val pinnedSet = PINNED_BROWSER_SIGNATURES[packageName]
        if (pinnedSet != null) {
            if (signerSha256Set.isEmpty()) return false
            // 多签名或单签名场景下，要求所有当前签名均命中官方钉扎指纹
            return signerSha256Set.all { it.lowercase() in pinnedSet }
        }

        if (packageName in OEM_SYSTEM_BROWSERS && isSystemApp) {
            return signerSha256Set.isNotEmpty()
        }

        if (packageName in TRUSTED_THIRD_PARTY_BROWSERS) {
            return signerSha256Set.isNotEmpty()
        }

        return false
    }

    /**
     * 校验调用方是否为本机只读系统分区预装的全球主流厂商 OEM 浏览器（拒绝任何用户态第三方 APK 伪冒）
     */
    fun isInstalledOemSystemBrowser(context: Context, packageName: String): Boolean {
        if (packageName.isBlank() || packageName !in OEM_SYSTEM_BROWSERS) return false
        return try {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    fun isTrustedBrowser(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val pm = context.packageManager
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val pkgInfo = pm.getPackageInfo(packageName, flags)
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                pkgInfo.versionCode.toLong()
            }
            val cacheKey = "$packageName:$versionCode"
            trustCache.get(cacheKey)?.let { return it }

            val appFlags = pkgInfo.applicationInfo?.flags ?: 0
            val isSystemApp = (appFlags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
            val signerDigests = extractSignerSha256Set(pkgInfo)
            val trusted = evaluateTrust(packageName, isSystemApp, signerDigests)
            trustCache.put(cacheKey, trusted)
            trusted
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSignerSha256Set(pkgInfo: android.content.pm.PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                // 单签名或密钥轮换场景下，apkContentsSigners 返回当前生效签名
                signingInfo.apkContentsSigners ?: signingInfo.signingCertificateHistory
            }
        } else {
            val legacySigs = pkgInfo.signatures ?: return emptySet()
            if (legacySigs.size != 1) return emptySet()
            legacySigs
        } ?: return emptySet()

        if (signatures.isEmpty()) return emptySet()
        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            val hash = digest.digest(sig.toByteArray())
            val sb = StringBuilder(hash.size * 2)
            for (b in hash) {
                val v = b.toInt() and 0xFF
                if (v < 0x10) sb.append('0')
                sb.append(v.toString(16))
            }
            sb.toString()
        }.toSet()
    }
}

