package com.jc.laclave.core.autofill

import java.util.Locale

/**
 * 规范化后的 Web URI 元数据（严格离线、防钓鱼公共后缀屏蔽与 HTTP 降级标记）
 */
data class NormalizedWebUri(
    val normalizedOrigin: String,
    val host: String,
    val baseDomain: String?,
    val isInsecureHttp: Boolean
)

object UriNormalizer {

    const val URI_TYPE_APP = 1
    const val URI_TYPE_WEB = 2
    const val APP_SCHEME_PREFIX = "androidapp://"

    private val PACKAGE_NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    private val IPV4_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")
    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")

    private val FORBIDDEN_SCHEMES = setOf(
        "file", "data", "javascript", "vbscript", "about", "content", "intent", "blob", "tel", "mailto", "sms"
    )

    // 常见复合国家/地区公共后缀，避免把 bank.co.uk 与 evil.co.uk 错误归并
    private val COMPOUND_PUBLIC_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "net.uk",
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn", "ac.cn",
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
        "com.hk", "org.hk", "edu.hk", "gov.hk", "net.hk",
        "com.tw", "org.tw", "net.tw", "edu.tw", "gov.tw",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "co.kr", "or.kr", "go.kr", "ne.kr",
        "com.sg", "com.my", "co.in", "com.br", "com.mx", "co.nz", "co.za", "com.tr", "com.ru"
    )

    // 多租户公共托管后缀：禁止折叠为同一 eTLD+1，防止 evil.github.io 撞库 victim.github.io
    private val PUBLIC_HOSTING_SUFFIXES = setOf(
        "github.io", "gitlab.io", "bitbucket.io",
        "pages.dev", "workers.dev", "vercel.app", "netlify.app",
        "appspot.com", "web.app", "firebaseapp.com", "herokuapp.com",
        "azurewebsites.net", "cloudfront.net", "amazonaws.com",
        "blogspot.com", "wordpress.com", "notion.site", "myshopify.com",
        "glitch.me", "fly.dev", "render.com", "onrender.com",
        "railway.app", "zeabur.app", "surge.sh", "neocities.org", "eu.org"
    )

    fun normalizeAppPackage(rawPackage: String): String? {
        val trimmed = rawPackage.trim()
        val pkg = if (trimmed.startsWith(APP_SCHEME_PREFIX, ignoreCase = true)) {
            trimmed.substring(APP_SCHEME_PREFIX.length).trim()
        } else {
            trimmed
        }
        if (!PACKAGE_NAME_REGEX.matches(pkg)) return null
        return "$APP_SCHEME_PREFIX$pkg"
    }

    fun extractPackageName(uri: String): String? {
        if (!uri.startsWith(APP_SCHEME_PREFIX, ignoreCase = true)) return null
        val pkg = uri.substring(APP_SCHEME_PREFIX.length).trim()
        return pkg.takeIf { PACKAGE_NAME_REGEX.matches(it) }
    }

    fun normalizeWebUri(raw: String): NormalizedWebUri? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val lower = trimmed.lowercase(Locale.US)
        val colonIdx = lower.indexOf(':')
        val schemeSepIdx = lower.indexOf("://")
        if (colonIdx > 0 && (schemeSepIdx < 0 || colonIdx < schemeSepIdx)) {
            val maybeScheme = lower.substring(0, colonIdx)
            if (maybeScheme in FORBIDDEN_SCHEMES) return null
        }

        val isInsecureHttp: Boolean
        val afterScheme: String
        when {
            lower.startsWith("https://") -> {
                isInsecureHttp = false
                afterScheme = trimmed.substring(8)
            }
            lower.startsWith("http://") -> {
                isInsecureHttp = true
                afterScheme = trimmed.substring(7)
            }
            schemeSepIdx >= 0 -> return null
            colonIdx > 0 && lower.substring(0, colonIdx).all { it.isLetter() } -> return null
            else -> {
                isInsecureHttp = false
                afterScheme = trimmed
            }
        }

        val authorityPart = afterScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
            .trim()
        if (authorityPart.isEmpty()) return null

        val hostRaw = if (authorityPart.startsWith("[")) {
            val endBracket = authorityPart.indexOf(']')
            if (endBracket <= 1) return null
            authorityPart.substring(0, endBracket + 1)
        } else {
            val portSep = authorityPart.indexOf(':')
            if (portSep >= 0) {
                val portStr = authorityPart.substring(portSep + 1)
                val port = portStr.toIntOrNull() ?: return null
                if (port !in 1..65535) return null
                authorityPart.substring(0, portSep)
            } else {
                authorityPart
            }
        }

        var host = hostRaw.lowercase(Locale.US).trimEnd('.')
        if (host.isEmpty()) return null

        if (host.startsWith("www.") && host.indexOf('.', startIndex = 4) > 0) {
            host = host.substring(4)
        }

        if (!isValidHost(host)) return null

        val baseDomain = extractSafeBaseDomain(host)
        val origin = if (isInsecureHttp) "http://$host" else "https://$host"
        return NormalizedWebUri(
            normalizedOrigin = origin,
            host = host,
            baseDomain = baseDomain,
            isInsecureHttp = isInsecureHttp
        )
    }

    fun normalizeAnyUri(raw: String): Pair<String, Int>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith(APP_SCHEME_PREFIX, ignoreCase = true)) {
            normalizeAppPackage(trimmed)?.let { it to URI_TYPE_APP }
        } else {
            normalizeWebUri(trimmed)?.let { it.normalizedOrigin to URI_TYPE_WEB }
        }
    }

    fun extractSafeBaseDomain(host: String): String? {
        val clean = host.lowercase(Locale.US).trimEnd('.')
        if (clean.startsWith("[") || IPV4_REGEX.matches(clean)) return null
        val labels = clean.split('.')
        if (labels.size < 2) return null

        val lastTwo = "${labels[labels.size - 2]}.${labels.last()}"
        if (lastTwo in PUBLIC_HOSTING_SUFFIXES || clean in PUBLIC_HOSTING_SUFFIXES) {
            return null
        }

        if (lastTwo in COMPOUND_PUBLIC_SUFFIXES) {
            if (labels.size < 3) return null
            val lastThree = "${labels[labels.size - 3]}.$lastTwo"
            if (lastThree in PUBLIC_HOSTING_SUFFIXES) return null
            return lastThree
        }

        return lastTwo
    }

    private fun isValidHost(host: String): Boolean {
        if (host.startsWith("[") && host.endsWith("]")) {
            val inner = host.substring(1, host.length - 1)
            return inner.isNotEmpty() && inner.all { it in '0'..'9' || it in 'a'..'f' || it == ':' }
        }
        if (IPV4_REGEX.matches(host)) {
            return host.split('.').all { it.toIntOrNull() in 0..255 }
        }
        if (host == "localhost") return true
        val labels = host.split('.')
        return labels.size >= 2 && labels.all { DOMAIN_LABEL_REGEX.matches(it) }
    }
}

