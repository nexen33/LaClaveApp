package com.jc.laclave

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.jc.laclave.core.autofill.AutofillMatchTier
import com.jc.laclave.core.autofill.AutofillNodeSnapshot
import com.jc.laclave.core.autofill.AutofillStructureAnalyzer
import com.jc.laclave.core.autofill.InstalledAppCatalog
import com.jc.laclave.core.autofill.InstalledLauncherApp
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.autofill.TrustedBrowserWhitelist
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.AesGcmCipher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.db.VaultCryptoMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class AutofillCoreTest {

    @Test
    fun uriNormalizer_normalizesHostsBlocksDangerousSchemesAndPublicHostingSuffixes() {
        assertEquals(
            "androidapp://com.eg.android.AlipayGphone",
            UriNormalizer.normalizeAppPackage("  com.eg.android.AlipayGphone  ")
        )
        assertNull(UriNormalizer.normalizeAppPackage("not a pkg"))

        val gh = UriNormalizer.normalizeWebUri("https://WWW.GitHub.COM:443/login?next=1")
        assertNotNull(gh)
        assertEquals("https://github.com", gh!!.normalizedOrigin)
        assertEquals("github.com", gh.host)
        assertEquals("github.com", gh.baseDomain)
        assertFalse(gh.isInsecureHttp)

        val ukBank = UriNormalizer.normalizeWebUri("http://login.bank.co.uk:80/signin")
        assertNotNull(ukBank)
        assertTrue(ukBank!!.isInsecureHttp)
        assertEquals("bank.co.uk", ukBank.baseDomain)

        // 公共托管后缀禁止折叠为同一主域
        val ghPages = UriNormalizer.normalizeWebUri("https://evil.github.io/login")
        assertNotNull(ghPages)
        assertEquals("evil.github.io", ghPages!!.host)
        assertNull(ghPages.baseDomain)
        assertNull(UriNormalizer.normalizeWebUri("https://a.pages.dev")?.baseDomain)
        assertNull(UriNormalizer.normalizeWebUri("https://a.vercel.app")?.baseDomain)

        // 危险 Scheme 坚决拒绝
        assertNull(UriNormalizer.normalizeWebUri("file:///etc/passwd"))
        assertNull(UriNormalizer.normalizeWebUri("javascript:alert(1)"))
        assertNull(UriNormalizer.normalizeWebUri("data:text/html,<script>"))
        assertNull(UriNormalizer.normalizeWebUri("about:blank"))
        assertNull(UriNormalizer.normalizeWebUri("intent://scan/#Intent"))
    }

    @Test
    fun hkdfKeyDerivation_isolatesUriIndexKeyFromAesDek() {
        val dek = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val uriKey = AesGcmCipher.deriveHkdfSha256(
            ikm = dek,
            info = AesGcmCipher.URI_INDEX_HKDF_INFO.toByteArray(Charsets.UTF_8)
        )
        assertEquals(32, uriKey.size)
        assertFalse(dek.contentEquals(uriKey))

        val hash1 = VaultCryptoMapper.computeUriHash(dek, "https://github.com")
        val hash2 = VaultCryptoMapper.computeUriHash(dek, "https://github.com")
        val hash3 = VaultCryptoMapper.computeUriHash(dek, "https://gitlab.com")
        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hash3)

        val entity = VaultCryptoMapper.toUriEntity(
            entryId = 42L,
            normalizedUri = "https://github.com",
            uriType = UriNormalizer.URI_TYPE_WEB,
            dekBytes = dek,
            isAutoLearned = true
        )
        assertFalse(entity.uriValue.contains("github.com"))
        assertEquals("https://github.com", VaultCryptoMapper.decryptUriValue(entity, dek))
    }

    @Test
    fun trustedBrowserWhitelist_enforcesThreeTierRules() {
        val chromeDigest = "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83"
        assertTrue(TrustedBrowserWhitelist.evaluateTrust("com.android.chrome", false, setOf(chromeDigest)))
        assertFalse(TrustedBrowserWhitelist.evaluateTrust("com.android.chrome", false, setOf("deadbeef")))
        assertFalse(
            TrustedBrowserWhitelist.evaluateTrust(
                "com.android.chrome",
                false,
                setOf(chromeDigest, "deadbeef")
            )
        )

        // OEM 系统浏览器必须具备系统分区标志
        assertTrue(TrustedBrowserWhitelist.evaluateTrust("com.huawei.browser", true, setOf("oem-cert")))
        assertFalse(TrustedBrowserWhitelist.evaluateTrust("com.huawei.browser", false, setOf("spoof-cert")))

        // 国产主流浏览器（如百度、夸克）、Opera 全通道及未列入未知应用区分
        assertTrue(TrustedBrowserWhitelist.evaluateTrust("com.baidu.searchbox", false, setOf("baidu-cert")))
        assertTrue(TrustedBrowserWhitelist.evaluateTrust("com.quark.browser", false, setOf("quark-cert")))
        assertTrue(TrustedBrowserWhitelist.evaluateTrust("com.opera.browser", false, setOf("opera-cert")))
        assertTrue(TrustedBrowserWhitelist.evaluateTrust("com.opera.browser.beta", false, setOf("opera-cert")))
        assertTrue(TrustedBrowserWhitelist.evaluateTrust("com.opera.touch", false, setOf("opera-cert")))
        assertFalse(TrustedBrowserWhitelist.evaluateTrust("com.evil.fakebrowser", false, setOf("evil-cert")))
    }

    @Test
    fun assistStructureAnalyzer_blocksSpoofedWebDomainAndExcludesSearchOrOtp() {
        // 1. 恶意非浏览器 App 伪造 webDomain 必须被彻底丢弃，回退到 App 包名匹配
        val spoofedForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    autofillHints = listOf("username"),
                    webDomain = "bank.com",
                    webScheme = "https"
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    autofillHints = listOf("password"),
                    webDomain = "bank.com",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.evil.phishing",
            isTrustedBrowser = false
        )
        assertTrue(spoofedForm.target is ParsedAutofillTarget.App)
        assertEquals("androidapp://com.evil.phishing", spoofedForm.target?.canonicalUri)
        assertEquals(0, spoofedForm.usernameNodeIndex)
        assertEquals(1, spoofedForm.passwordNodeIndex)

        // 2. 可信浏览器 HTTPS 正常解析与 HTML/中文线索识别
        val browserForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    htmlTag = "input",
                    htmlAttributes = mapOf("type" to "text", "autocomplete" to "username"),
                    webDomain = "accounts.google.com",
                    webScheme = "https",
                    isFocused = true
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    hint = "请输入登录密码",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    webDomain = "accounts.google.com",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.android.chrome",
            isTrustedBrowser = true
        )
        val webTarget = browserForm.target as ParsedAutofillTarget.Web
        assertEquals("accounts.google.com", webTarget.normalized.host)
        assertEquals("google.com", webTarget.normalized.baseDomain)
        assertFalse(browserForm.isTwoStepUsernameOnly)

        // 3. 搜索框与验证码框必须排除
        val nonLoginForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    hint = "搜索商品",
                    imeOptions = EditorInfo.IME_ACTION_SEARCH
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    hint = "短信验证码",
                    inputType = InputType.TYPE_CLASS_NUMBER,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.shop.app",
            isTrustedBrowser = false
        )
        assertFalse(nonLoginForm.hasFillableFields)

        // 4. 两步登录：仅用户名页可识别
        val twoStepForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    autofillHints = listOf("emailAddress"),
                    webDomain = "login.microsoftonline.com",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.microsoft.emmx",
            isTrustedBrowser = true
        )
        assertTrue(twoStepForm.hasFillableFields)
        assertTrue(twoStepForm.isTwoStepUsernameOnly)

        // 5. Opera 兼容模式下现代 SPA 网页（缺少 htmlInfo，仅凭前置标签或前置可编辑节点 + 密码框识别）
        val spaOperaForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    autofillType = 1,
                    className = "android.widget.EditText",
                    precedingLabel = "AtomicMail",
                    webDomain = "atomicmail.io",
                    webScheme = "https"
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    autofillType = 1,
                    hint = "Password",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    webDomain = "atomicmail.io",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.opera.browser",
            isTrustedBrowser = true
        )
        assertTrue(spaOperaForm.hasFillableFields)
        assertEquals(0, spaOperaForm.usernameNodeIndex)
        assertEquals(1, spaOperaForm.passwordNodeIndex)
        assertEquals("https://atomicmail.io", spaOperaForm.target?.canonicalUri)
    }

    @Test
    fun vaultMatcher_enforcesTwoTierMatchingHttpDowngradeAndSearchRegression() {
        val notes = listOf(
            PassNoteDto(1L, "GitHub 主号", "开发", null, "dev@gh.io", "p1", uris = listOf("https://github.com")),
            PassNoteDto(2L, "Google 账号", "邮箱", null, "alice@gmail.com", "p2", uris = listOf("https://google.com")),
            PassNoteDto(3L, "Victim Blog", "其他", null, "v@blog", "p3", uris = listOf("https://victim.github.io")),
            PassNoteDto(4L, "Gmail DE", "邮箱", null, "de@gmail.com", "p4"),
            PassNoteDto(5L, "Gmail 2", "邮箱", null, "two@gmail.com", "p5")
        )

        // Tier 2 安全 eTLD+1 命中 + HTTP 降级标红警示
        val httpGoogle = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("http://accounts.google.com")!!)
        val googleMatches = VaultMatcher.matchForAutofill(notes, httpGoogle)
        assertEquals(1, googleMatches.size)
        assertEquals(2L, googleMatches[0].note.id)
        assertEquals(AutofillMatchTier.BASE_DOMAIN, googleMatches[0].tier)
        assertTrue(googleMatches[0].requiresHttpWarning)

        // 公共托管后缀 evil.github.io 绝不撞库 victim.github.io
        val evilPages = ParsedAutofillTarget.Web(UriNormalizer.normalizeWebUri("https://evil.github.io")!!)
        assertTrue(VaultMatcher.matchForAutofill(notes, evilPages).isEmpty())

        // 首页 8 桶搜索与粘连词回归验证（完整首词元 + 尾词元前缀，如 "degm" / "gmaild" 匹配 "Gmail DE"）
        val gluedRes = VaultMatcher.searchNotes(notes, "degm")
        assertTrue(gluedRes.any { it.id == 4L })
        assertTrue(VaultMatcher.searchNotes(notes, "gmaild").any { it.id == 4L })
        val gmailRes = VaultMatcher.searchNotes(notes, "Gmail")
        assertEquals(4L, gmailRes.first().id) // 字母剩余 "DE" 排在数字剩余 "2" 之前
    }

    @Test
    fun installedAppCatalog_sortsEnglishFirstAndChineseByPinyinAZ() {
        val sample = listOf(
            InstalledLauncherApp("com.zh.zfb", "支付宝", "androidapp://com.zh.zfb"),
            InstalledLauncherApp("com.en.z", "Zoom", "androidapp://com.en.z"),
            InstalledLauncherApp("com.zh.bd", "百度", "androidapp://com.zh.bd"),
            InstalledLauncherApp("com.en.g", "github", "androidapp://com.en.g"),
            InstalledLauncherApp("com.zh.wx", "微信", "androidapp://com.zh.wx"),
            InstalledLauncherApp("com.zh.aqy", "爱奇艺", "androidapp://com.zh.aqy"),
            InstalledLauncherApp("com.num.1", "1Password", "androidapp://com.num.1")
        )
        val sortedLabels = InstalledAppCatalog.sortLauncherApps(sample).map { it.label }
        assertEquals(
            listOf("1Password", "github", "Zoom", "爱奇艺", "百度", "微信", "支付宝"),
            sortedLabels
        )
    }

    @Test
    fun vaultMatcher_titleOnlyAffinityRecommendationsIgnoreSharedAccount() {
        val notes = listOf(
            PassNoteDto(1L, "支付宝主号", "财务", null, "shared@gmail.com", "p1"),
            PassNoteDto(2L, "Gmail 工作", "邮箱", null, "shared@gmail.com", "p2"),
            PassNoteDto(3L, "Google 开发者", "开发", null, "dev@qq.com", "p3"),
            PassNoteDto(4L, "某银行网银", "银行", null, "shared@gmail.com", "p4"),
            PassNoteDto(5L, "tutamail", "邮箱", null, "t@tuta.com", "p5"),
            PassNoteDto(6L, "reifen.com", "购物", null, "buy@shop.de", "p6"),
            PassNoteDto(7L, "阿里云", "云服务", null, "ops@ali.cn", "p7")
        )
        // 手动选择器推荐仅匹配账号标题，不因同用 shared@gmail.com 邮箱或公共后缀 .com 而误推
        val gmailRecs = VaultMatcher.rankUnverifiedSuggestions(
            notes = notes,
            appLabel = "Gmail",
            packageName = "com.google.android.gm"
        )
        assertEquals(listOf(2L, 3L), gmailRecs.map { it.id })

        val googleWebRecs = VaultMatcher.rankUnverifiedSuggestions(
            notes = notes,
            webHost = "accounts.google.com"
        )
        assertEquals(listOf(3L, 2L), googleWebRecs.map { it.id })
        assertFalse(googleWebRecs.any { it.id == 6L })

        val tutaWebRecs = VaultMatcher.rankUnverifiedSuggestions(
            notes = notes,
            webHost = "app.tuta.com"
        )
        assertEquals(listOf(5L), tutaWebRecs.map { it.id })

        val aliyunWebRecs = VaultMatcher.rankUnverifiedSuggestions(
            notes = notes,
            webHost = "account.alibabacloud.com"
        )
        assertEquals(listOf(7L), aliyunWebRecs.map { it.id })

        // 配置抽屉依据账号标题推荐安装应用：中英跨语种、拼写容错、词元前缀、中文前缀，且杜绝 NS 误命中
        val apps = listOf(
            InstalledLauncherApp("com.eg.android.AlipayGphone", "支付宝", "androidapp://com.eg.android.AlipayGphone"),
            InstalledLauncherApp("com.tencent.mm", "微信", "androidapp://com.tencent.mm"),
            InstalledLauncherApp("com.github.android", "GitHub", "androidapp://com.github.android"),
            InstalledLauncherApp("com.xyz.bank", "XYZ", "androidapp://com.xyz.bank"),
            InstalledLauncherApp("de.consorsbank", "Consorsbank", "androidapp://de.consorsbank"),
            InstalledLauncherApp("nl.ns.app", "NS", "androidapp://nl.ns.app"),
            InstalledLauncherApp("com.baidu.netdisk", "百度网盘", "androidapp://com.baidu.netdisk"),
            InstalledLauncherApp("com.zhihu.android", "知乎", "androidapp://com.zhihu.android"),
            InstalledLauncherApp("com.zhihu.vip", "知乎盐选", "androidapp://com.zhihu.vip"),
            InstalledLauncherApp("com.zhihu.lite", "知乎极速版", "androidapp://com.zhihu.lite"),
            InstalledLauncherApp("com.zhihu.daily", "知乎日报", "androidapp://com.zhihu.daily"),
            InstalledLauncherApp("com.zhihu.hd", "知乎HD", "androidapp://com.zhihu.hd")
        )
        assertEquals(listOf("com.eg.android.AlipayGphone"), VaultMatcher.recommendAppsForTitle(apps, "Alipay 主号").map { it.packageName })
        assertEquals(listOf("com.xyz.bank"), VaultMatcher.recommendAppsForTitle(apps, "xyzonline").map { it.packageName })
        assertEquals(listOf("de.consorsbank"), VaultMatcher.recommendAppsForTitle(apps, "Consorbank").map { it.packageName })
        assertEquals(listOf("com.baidu.netdisk"), VaultMatcher.recommendAppsForTitle(apps, "百度云").map { it.packageName })

        val zhihuRecs = VaultMatcher.recommendAppsForTitle(apps, "知乎", maxCount = 4)
        assertEquals(4, zhihuRecs.size)
        assertEquals("com.zhihu.android", zhihuRecs.first().packageName)
    }

    @Test
    fun assistStructureAnalyzer_tightensSaveTriggersAgainstFalsePositivesWithoutRegression() {
        // 1. La Clave 自身页面完全屏蔽自动填充与自动保存
        val selfForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    autofillHints = listOf("password"),
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                )
            ),
            callingPackageName = "com.jc.laclave",
            isTrustedBrowser = false
        )
        assertNull(selfForm.target)
        assertFalse(selfForm.hasFillableFields)

        // 2. 多行笔记 / 备忘录 / HTML <textarea> 含"账号/密码"字样严禁误触发
        val noteEditorForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    hint = "输入账号",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    hint = "记录我的密码",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 2,
                    htmlTag = "textarea",
                    htmlAttributes = mapOf("placeholder" to "password notes"),
                    webDomain = "notes.example.com",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.notes.app",
            isTrustedBrowser = false
        )
        assertFalse(noteEditorForm.hasFillableFields)
        assertFalse(noteEditorForm.hasStrongPasswordSignal)

        // 3. 原生 App 普通明文输入框受 precedingLabel="密码" 或弱提示污染时，绝不产生强密码信号（禁止弹 SaveUi）
        val pollutedNativeForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    className = "android.widget.EditText",
                    precedingLabel = "密码提示词",
                    hint = "随便记点什么",
                    inputType = InputType.TYPE_CLASS_TEXT
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    className = "android.widget.EditText",
                    hint = "自定义口令",
                    inputType = InputType.TYPE_CLASS_TEXT
                )
            ),
            callingPackageName = "com.chat.app",
            isTrustedBrowser = false
        )
        assertFalse(pollutedNativeForm.hasStrongPasswordSignal)

        // 4. 无用户名框的独立 6 位纯数字 PIN 框：允许填充，但标记 isStandaloneShortNumericPin 禁止误弹保存
        val standalonePinForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.wallet.app",
            isTrustedBrowser = false
        )
        assertTrue(standalonePinForm.hasFillableFields)
        assertTrue(standalonePinForm.hasStrongPasswordSignal)
        assertTrue(standalonePinForm.isStandaloneShortNumericPin)

        // 5. 银行 App 带账号框的 6 位数字登录密码：严禁误杀，必须允许保存
        val bankPinLoginForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    hint = "手机号 / 银行卡号",
                    inputType = InputType.TYPE_CLASS_TEXT
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    hint = "登录密码",
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.bank.mobile",
            isTrustedBrowser = false
        )
        assertTrue(bankPinLoginForm.hasStrongPasswordSignal)
        assertFalse(bankPinLoginForm.isStandaloneShortNumericPin)

        // 6. 可信浏览器中自定义显明文切换密码框 <input type="text" name="password">：恢复网页保存信号，不误伤网页登录
        val customWebPasswordForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    htmlTag = "input",
                    htmlAttributes = mapOf("type" to "text", "name" to "username"),
                    webDomain = "spa.example.com",
                    webScheme = "https"
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    htmlTag = "input",
                    htmlAttributes = mapOf("type" to "text", "name" to "password"),
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                    webDomain = "spa.example.com",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.android.chrome",
            isTrustedBrowser = true
        )
        assertTrue(customWebPasswordForm.hasFillableFields)
        assertTrue(customWebPasswordForm.hasStrongPasswordSignal)

        // 7. 可信浏览器手机号两步登录第一步：支持延迟保存
        val twoStepPhoneWebForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    htmlTag = "input",
                    htmlAttributes = mapOf("type" to "tel", "placeholder" to "请输入手机号"),
                    webDomain = "m.shop.example.com",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.microsoft.emmx",
            isTrustedBrowser = true
        )
        assertTrue(twoStepPhoneWebForm.isTwoStepUsernameOnly)
        assertTrue(twoStepPhoneWebForm.canDelaySaveTwoStep)
    }

    @Test
    fun assistStructureAnalyzer_recognizesTotpFieldsWhileExcludingSmsCaptchaAndPaymentPin() {
        // 1. 单框标准 TOTP 识别（Android 2faAppOTPCode / HTML one-time-code / 中文动态口令）
        val singleHintTotp = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    autofillHints = listOf("2faAppOTPCode"),
                    inputType = InputType.TYPE_CLASS_NUMBER,
                    maxLength = 6,
                    webDomain = "github.com",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.android.chrome",
            isTrustedBrowser = true
        )
        assertTrue(singleHintTotp.hasFillableFields)
        assertTrue(singleHintTotp.isOtpOnlyForm)
        assertEquals(listOf(0), singleHintTotp.otpNodeIndices)

        val singleWebTotp = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    htmlTag = "input",
                    htmlAttributes = mapOf("type" to "text", "autocomplete" to "one-time-code"),
                    webDomain = "auth.example.com",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.android.chrome",
            isTrustedBrowser = true
        )
        assertTrue(singleWebTotp.isOtpOnlyForm)
        assertEquals(listOf(0), singleWebTotp.otpNodeIndices)

        val singleChineseTotp = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    hint = "请输入动态口令",
                    inputType = InputType.TYPE_CLASS_NUMBER,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.example.vaultclient",
            isTrustedBrowser = false
        )
        assertTrue(singleChineseTotp.isOtpOnlyForm)
        assertEquals(listOf(0), singleChineseTotp.otpNodeIndices)

        // 2. 连续 6 格拆分 OTP 识别（单格 maxLength == 1 + 窗口强 TOTP 文案）
        val splitNodes = (0 until 6).map { idx ->
            AutofillNodeSnapshot(
                nodeIndex = idx,
                inputType = InputType.TYPE_CLASS_NUMBER,
                maxLength = 1,
                webDomain = "discord.com",
                webScheme = "https"
            )
        }
        val splitTotp = AutofillStructureAnalyzer.analyze(
            nodes = splitNodes,
            callingPackageName = "com.android.chrome",
            isTrustedBrowser = true,
            windowStaticTexts = listOf("Enter the 6-digit code from your authenticator app")
        )
        assertTrue(splitTotp.isOtpOnlyForm)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), splitTotp.otpNodeIndices)

        // 3. 严格负向排除：smsOTPCode、短信验证码、图形验证码、支付密码与含"获取验证码"按钮页
        val smsHintForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    autofillHints = listOf("smsOTPCode"),
                    inputType = InputType.TYPE_CLASS_NUMBER,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.bank.app",
            isTrustedBrowser = false
        )
        assertFalse(smsHintForm.hasFillableFields)
        assertTrue(smsHintForm.otpNodeIndices.isEmpty())

        val captchaAndPayForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(nodeIndex = 0, hint = "图形验证码", maxLength = 4),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    hint = "支付密码",
                    inputType = InputType.TYPE_CLASS_NUMBER,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.pay.app",
            isTrustedBrowser = false
        )
        assertFalse(captchaAndPayForm.hasFillableFields)
        assertTrue(captchaAndPayForm.otpNodeIndices.isEmpty())

        val smsWindowForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    hint = "验证码",
                    inputType = InputType.TYPE_CLASS_NUMBER,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.social.app",
            isTrustedBrowser = false,
            windowStaticTexts = listOf("获取验证码")
        )
        assertFalse(smsWindowForm.hasFillableFields)
        assertTrue(smsWindowForm.otpNodeIndices.isEmpty())

        // 4. 三栏同屏表单（账号 + 密码 + TOTP）联合直填识别
        val threeFieldForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    htmlTag = "input",
                    htmlAttributes = mapOf("type" to "text", "autocomplete" to "username"),
                    webDomain = "sso.example.org",
                    webScheme = "https"
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 1,
                    htmlTag = "input",
                    htmlAttributes = mapOf("type" to "password"),
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    webDomain = "sso.example.org",
                    webScheme = "https"
                ),
                AutofillNodeSnapshot(
                    nodeIndex = 2,
                    htmlTag = "input",
                    htmlAttributes = mapOf("type" to "text", "autocomplete" to "one-time-code"),
                    maxLength = 6,
                    webDomain = "sso.example.org",
                    webScheme = "https"
                )
            ),
            callingPackageName = "com.android.chrome",
            isTrustedBrowser = true
        )
        assertTrue(threeFieldForm.hasFillableFields)
        assertFalse(threeFieldForm.isOtpOnlyForm)
        assertEquals(0, threeFieldForm.usernameNodeIndex)
        assertEquals(1, threeFieldForm.passwordNodeIndex)
        assertEquals(listOf(2), threeFieldForm.otpNodeIndices)
    }

    @Test
    fun assistStructureAnalyzer_handlesPayPalMultilingual2faAndBlocksCvvOrActiveSms() {
        // 1. PayPal 原生无 hints 裸 6 位数字框 + 窗口 2-step / authenticator app 语境
        val paypalBareNumericTotp = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    inputType = InputType.TYPE_CLASS_NUMBER,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.paypal.android.p2pmobile",
            isTrustedBrowser = false,
            windowStaticTexts = listOf(
                "2-step verification",
                "Enter the 6-digit code from your authenticator app"
            )
        )
        assertTrue(paypalBareNumericTotp.hasFillableFields)
        assertTrue(paypalBareNumericTotp.isOtpOnlyForm)
        assertEquals(listOf(0), paypalBareNumericTotp.otpNodeIndices)

        // 2. 强 2FA 页含底部次级 Resend / Send code 链接：仍应识别为 TOTP
        val totpWithSecondaryResend = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(
                    nodeIndex = 0,
                    hint = "Security code",
                    inputType = InputType.TYPE_CLASS_NUMBER,
                    maxLength = 6
                )
            ),
            callingPackageName = "com.paypal.android.p2pmobile",
            isTrustedBrowser = false,
            windowStaticTexts = listOf(
                "Enter code from Authenticator app",
                "Send code"
            )
        )
        assertTrue(totpWithSecondaryResend.isOtpOnlyForm)
        assertEquals(listOf(0), totpWithSecondaryResend.otpNodeIndices)

        // 3. 德语 / 法语 / 西班牙语验证器场景识别
        val deTotp = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(nodeIndex = 0, hint = "Sicherheitscode", inputType = InputType.TYPE_CLASS_NUMBER, maxLength = 6)
            ),
            callingPackageName = "com.bank.de",
            isTrustedBrowser = false,
            windowStaticTexts = listOf("Bitte Code aus Authentifikator eingeben")
        )
        assertTrue(deTotp.isOtpOnlyForm)

        val frTotp = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(nodeIndex = 0, inputType = InputType.TYPE_CLASS_NUMBER, maxLength = 6)
            ),
            callingPackageName = "com.bank.fr",
            isTrustedBrowser = false,
            windowStaticTexts = listOf("Double authentification")
        )
        assertTrue(frTotp.isOtpOnlyForm)

        val esTotp = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(nodeIndex = 0, hint = "Código de seguridad", inputType = InputType.TYPE_CLASS_NUMBER, maxLength = 6)
            ),
            callingPackageName = "com.bank.es",
            isTrustedBrowser = false,
            windowStaticTexts = listOf("Verificación en dos pasos")
        )
        assertTrue(esTotp.isOtpOnlyForm)

        // 4. 负例：信用卡结账页面含 Card number / Expiration 时，Security code (CVV) 严禁误触发 TOTP
        val cardCvvForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(nodeIndex = 0, hint = "Card number", inputType = InputType.TYPE_CLASS_NUMBER),
                AutofillNodeSnapshot(nodeIndex = 1, hint = "Expiration", inputType = InputType.TYPE_CLASS_NUMBER),
                AutofillNodeSnapshot(nodeIndex = 2, hint = "Security code", inputType = InputType.TYPE_CLASS_NUMBER, maxLength = 4)
            ),
            callingPackageName = "com.paypal.android.p2pmobile",
            isTrustedBrowser = false
        )
        assertTrue(cardCvvForm.otpNodeIndices.isEmpty())

        // 5. 负例：活跃短信发送页（即便带 2-step 标题）绝不能被当成 TOTP 误触
        val activeSmsForm = AutofillStructureAnalyzer.analyze(
            nodes = listOf(
                AutofillNodeSnapshot(nodeIndex = 0, hint = "Security code", inputType = InputType.TYPE_CLASS_NUMBER, maxLength = 6)
            ),
            callingPackageName = "com.paypal.android.p2pmobile",
            isTrustedBrowser = false,
            windowStaticTexts = listOf("2-step verification", "We sent a code to +49 •••• 8910")
        )
        assertFalse(activeSmsForm.hasFillableFields)
        assertTrue(activeSmsForm.otpNodeIndices.isEmpty())
    }
}

