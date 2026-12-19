package com.jc.laclave.core.autofill

import com.jc.laclave.core.crypto.PassNoteDto
import java.util.Locale

enum class AutofillMatchTier {
    EXACT,
    BASE_DOMAIN
}

data class AutofillMatchResult(
    val note: PassNoteDto,
    val tier: AutofillMatchTier,
    val matchedUri: String,
    val requiresHttpWarning: Boolean
)

/**
 * 共享搜索与 Autofill 严格 2 级安全匹配引擎：
 * - 主页搜索保持 8 桶分词与粘连词顺序 100% 不变
 * - Autofill 直推仅信任 Tier 1（精确包名/精确主机）与 Tier 2（安全 eTLD+1 主域）
 * - 模糊标题/账号排序仅用于解锁后底部选择器内的“未验证参考排序”
 */
object VaultMatcher {

    private val SEARCH_TOKEN_SPLIT_REGEX = Regex("[\\s\\-_./:@]+")
    private val PACKAGE_STOP_SEGMENTS = setOf("com", "cn", "org", "net", "io", "app", "android", "mobile", "client")
    private val AFFINITY_STOP_TOKENS = PACKAGE_STOP_SEGMENTS + setOf(
        "de", "uk", "jp", "fr", "eu", "co", "gov", "edu", "www", "http", "https",
        "login", "signin", "auth", "account", "accounts", "my", "web", "online",
        "official", "id", "sso", "mail", "portal", "service", "vip", "pro", "plus"
    )
    private val BRAND_ALIAS_GROUPS: List<Set<String>> = listOf(
        setOf("google", "gmail", "googlemail", "gemini", "谷歌", "谷歌邮箱"),
        setOf("microsoft", "outlook", "hotmail", "onedrive", "office", "azure", "xbox", "微软"),
        setOf("apple", "icloud", "itunes", "苹果"),
        setOf("alibaba", "alibabacloud", "aliyun", "阿里云", "阿里巴巴", "万网"),
        setOf("alipay", "alipaygphone", "支付宝"),
        setOf("taobao", "淘宝"),
        setOf("tmall", "天猫"),
        setOf("xianyu", "idlefish", "闲鱼"),
        setOf("dingtalk", "钉钉"),
        setOf("amap", "autonavi", "高德", "高德地图"),
        setOf("quark", "夸克"),
        setOf("youku", "优酷"),
        setOf("wechat", "weixin", "微信"),
        setOf("tencent", "qq", "qcloud", "tencentcloud", "腾讯", "腾讯云", "企鹅"),
        setOf("baidu", "baiducloud", "netdisk", "百度", "百度云", "百度网盘", "度盘"),
        setOf("bytedance", "douyin", "tiktok", "feishu", "lark", "volcengine", "字节", "抖音", "飞书", "火山引擎"),
        setOf("jd", "jingdong", "京东", "京东金融"),
        setOf("meituan", "美团"),
        setOf("pinduoduo", "pdd", "temu", "拼多多"),
        setOf("xiaohongshu", "rednote", "xhs", "小红书"),
        setOf("bilibili", "bili", "b站", "哔哩哔哩"),
        setOf("zhihu", "知乎"),
        setOf("weibo", "sina", "微博", "新浪", "新浪微博"),
        setOf("netease", "163", "126", "yeah", "网易", "网易邮箱", "网易云"),
        setOf("ctrip", "trip", "携程"),
        setOf("didi", "滴滴"),
        setOf("sfexpress", "顺丰", "顺丰速运"),
        setOf("chinamobile", "cmcc", "中国移动"),
        setOf("chinaunicom", "unicom", "中国联通"),
        setOf("chinatelecom", "telecom", "中国电信"),
        setOf("xiaomi", "米家", "小米"),
        setOf("huawei", "honor", "华为", "荣耀"),
        setOf("samsung", "三星"),
        setOf("tuta", "tutanota", "tutamail"),
        setOf("proton", "protonmail", "质子邮箱"),
        setOf("yahoo", "雅虎"),
        setOf("amazon", "aws", "kindle", "亚马逊"),
        setOf("paypal", "贝宝"),
        setOf("oracle", "甲骨文"),
        setOf("steam", "蒸汽", "蒸汽平台"),
        setOf("ubisoft", "uplay", "育碧"),
        setOf("blizzard", "battlenet", "暴雪", "战网"),
        setOf("nintendo", "eshop", "任天堂"),
        setOf("sony", "playstation", "psn", "索尼"),
        setOf("riot", "riotgames", "拳头"),
        setOf("telegram", "电报", "纸飞机"),
        setOf("facebook", "meta", "脸书"),
        setOf("twitter", "推特"),
        setOf("youtube", "油管"),
        setOf("netflix", "奈飞", "网飞"),
        setOf("spotify", "声破天"),
        setOf("reddit", "红迪"),
        setOf("linkedin", "领英"),
        setOf("airbnb", "爱彼迎"),
        setOf("booking", "缤客"),
        setOf("uber", "优步"),
        setOf("adobe", "奥多比"),
        setOf("tesla", "特斯拉"),
        setOf("openai", "chatgpt"),
        setOf("anthropic", "claude"),
        setOf("binance", "币安"),
        setOf("okx", "okex", "欧易"),
        setOf("bybit", "拜比特"),
        setOf("icbc", "工行", "工商银行", "中国工商银行"),
        setOf("ccb", "建行", "建设银行", "中国建设银行"),
        setOf("abc", "农行", "农业银行", "中国农业银行"),
        setOf("boc", "中行", "中国银行"),
        setOf("cmb", "招行", "招商银行", "掌上生活"),
        setOf("bankcomm", "comm", "交行", "交通银行"),
        setOf("psbc", "邮储", "中国邮政储蓄银行"),
        setOf("pingan", "平安", "平安银行"),
        setOf("citic", "中信", "中信银行"),
        setOf("cib", "兴业", "兴业银行"),
        setOf("spdb", "浦发", "浦发银行"),
        setOf("cmbc", "民生", "民生银行"),
        setOf("cebbank", "光大", "光大银行"),
        setOf("hsbc", "汇丰", "汇丰银行"),
        setOf("standardchartered", "渣打", "渣打银行"),
        setOf("dbs", "星展", "星展银行"),
        setOf("citi", "citibank", "花旗", "花旗银行"),
        setOf("chase", "jpmorgan", "大通", "摩根大通"),
        setOf("amex", "americanexpress", "美国运通"),
        setOf("bankofamerica", "boa", "美国银行"),
        setOf("deutschebank", "德意志银行"),
        setOf("commerzbank", "德国商业银行"),
        setOf("deutschebahn", "bahn", "db", "dbnavigator", "德铁", "德国铁路")
    )
    private val BRAND_ALIAS_INDEX: Map<String, List<Int>> by lazy {
        val index = HashMap<String, MutableList<Int>>()
        BRAND_ALIAS_GROUPS.forEachIndexed { groupId, aliases ->
            aliases.forEach { alias ->
                index.getOrPut(alias) { mutableListOf() }.add(groupId)
            }
        }
        index
    }

    fun matchForAutofill(
        notes: List<PassNoteDto>,
        target: ParsedAutofillTarget
    ): List<AutofillMatchResult> {
        val exactMatches = mutableListOf<AutofillMatchResult>()
        val baseDomainMatches = mutableListOf<AutofillMatchResult>()

        when (target) {
            is ParsedAutofillTarget.App -> {
                for (note in notes) {
                    val hit = note.uris.firstOrNull { raw ->
                        UriNormalizer.normalizeAppPackage(raw) == target.canonicalUri
                    }
                    if (hit != null) {
                        exactMatches.add(
                            AutofillMatchResult(
                                note = note,
                                tier = AutofillMatchTier.EXACT,
                                matchedUri = hit,
                                requiresHttpWarning = false
                            )
                        )
                    }
                }
            }
            is ParsedAutofillTarget.Web -> {
                val targetWeb = target.normalized
                for (note in notes) {
                    var bestExact: AutofillMatchResult? = null
                    var bestBase: AutofillMatchResult? = null

                    for (raw in note.uris) {
                        if (raw.startsWith(UriNormalizer.APP_SCHEME_PREFIX, ignoreCase = true)) continue
                        val boundWeb = UriNormalizer.normalizeWebUri(raw) ?: continue
                        val httpDowngrade = targetWeb.isInsecureHttp && !boundWeb.isInsecureHttp

                        if (boundWeb.host == targetWeb.host) {
                            bestExact = AutofillMatchResult(
                                note = note,
                                tier = AutofillMatchTier.EXACT,
                                matchedUri = raw,
                                requiresHttpWarning = httpDowngrade
                            )
                            break
                        } else if (
                            targetWeb.baseDomain != null &&
                            boundWeb.baseDomain != null &&
                            boundWeb.baseDomain == targetWeb.baseDomain &&
                            bestBase == null
                        ) {
                            bestBase = AutofillMatchResult(
                                note = note,
                                tier = AutofillMatchTier.BASE_DOMAIN,
                                matchedUri = raw,
                                requiresHttpWarning = httpDowngrade
                            )
                        }
                    }

                    when {
                        bestExact != null -> exactMatches.add(bestExact)
                        bestBase != null -> baseDomainMatches.add(bestBase)
                    }
                }
            }
        }

        return exactMatches + baseDomainMatches
    }

    private val pinyinIcuCollator: android.icu.text.Collator? by lazy {
        runCatching {
            android.icu.text.Collator.getInstance(Locale.forLanguageTag("zh-Hans-u-co-pinyin")).freeze()
        }.getOrNull()
    }

    /**
     * TOTP 绑定推荐评分：主分直接复用全局 scoreTitleAffinity（含 80+ 品牌别名与容错），
     * 账号匹配仅在标题已命中的前提下提供 0..15 辅助破局分，绝不让共用邮箱淹没推荐区
     */
    fun scoreTotpAffinity(
        accountTitle: String,
        accountName: String,
        issuer: String,
        totpAccount: String
    ): Int {
        val titleScore = if (accountTitle.isNotBlank() && issuer.isNotBlank()) {
            scoreTitleAffinity(title = accountTitle, candidateName = issuer)
        } else {
            0
        }
        if (titleScore < 40) return titleScore
        val normAcc = accountName.trim().lowercase(Locale.ROOT)
        val normTotpAcc = totpAccount.trim().lowercase(Locale.ROOT)
        val accountBonus = when {
            normAcc.isEmpty() || normTotpAcc.isEmpty() -> 0
            normAcc == normTotpAcc -> 15
            minOf(normAcc.length, normTotpAcc.length) >= 4 &&
                (normAcc.contains(normTotpAcc) || normTotpAcc.contains(normAcc)) -> 8
            else -> 0
        }
        return titleScore + accountBonus
    }

    /**
     * TOTP 提供方四桶排序：英文 A–Z (0) → 数字 0–9 (1) → 中文拼音 A–Z (2) → 其他/空串 (3)
     */
    fun compareIssuerAtoZPinyin(issuerA: String, issuerB: String): Int {
        val a = issuerA.trim()
        val b = issuerB.trim()
        val bucketA = issuerSortBucket(a)
        val bucketB = issuerSortBucket(b)
        if (bucketA != bucketB) return bucketA.compareTo(bucketB)
        return when (bucketA) {
            0 -> {
                val lowerCmp = a.lowercase(Locale.ROOT).compareTo(b.lowercase(Locale.ROOT))
                if (lowerCmp != 0) lowerCmp else a.compareTo(b)
            }
            1 -> a.compareTo(b)
            2 -> {
                val icu = pinyinIcuCollator
                val cmp = if (icu != null) {
                    icu.compare(a, b)
                } else {
                    java.text.Collator.getInstance(Locale.CHINA).compare(a, b)
                }
                if (cmp != 0) cmp else a.compareTo(b)
            }
            else -> a.lowercase(Locale.ROOT).compareTo(b.lowercase(Locale.ROOT))
        }
    }

    private fun issuerSortBucket(trimmed: String): Int {
        if (trimmed.isEmpty()) return 3
        val cp = trimmed.codePointAt(0)
        return when {
            cp in 'A'.code..'Z'.code || cp in 'a'.code..'z'.code -> 0
            cp in '0'.code..'9'.code -> 1
            Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN -> 2
            else -> 3
        }
    }

    /**
     * 解锁后底部选择器内的标题亲和度推荐排序（仅匹配 note.title，绝不匹配 account；绝不作为自动填充直推建议）
     */
    fun rankUnverifiedSuggestions(
        notes: List<PassNoteDto>,
        appLabel: String? = null,
        packageName: String? = null,
        webHost: String? = null,
        maxCount: Int = 5
    ): List<PassNoteDto> {
        val candidateNames = linkedSetOf<String>()
        appLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { candidateNames.add(it) }
        webHost?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { host ->
            val base = UriNormalizer.extractSafeBaseDomain(host) ?: host
            val mainBrand = base.split('.').firstOrNull()?.trim()
            if (!mainBrand.isNullOrEmpty() && mainBrand !in AFFINITY_STOP_TOKENS &&
                (mainBrand.length >= 3 || containsHan(mainBrand))
            ) {
                candidateNames.add(mainBrand)
            }
            host.split('.').forEach { part ->
                val clean = part.trim()
                if (clean.isNotEmpty() && clean !in AFFINITY_STOP_TOKENS &&
                    (clean.length >= 3 || containsHan(clean))
                ) {
                    candidateNames.add(clean)
                }
            }
        }
        val cleanPackage = packageName?.trim()?.takeIf { it.isNotEmpty() }
        if (candidateNames.isEmpty() && cleanPackage == null) return emptyList()

        return notes
            .mapNotNull { note ->
                val title = note.title.trim()
                if (title.isEmpty()) return@mapNotNull null
                var bestScore = if (candidateNames.isEmpty()) {
                    scoreTitleAffinity(title, candidateName = "", candidatePackage = cleanPackage)
                } else {
                    0
                }
                for (name in candidateNames) {
                    val s = scoreTitleAffinity(title, candidateName = name, candidatePackage = cleanPackage)
                    if (s > bestScore) bestScore = s
                }
                if (bestScore >= 40) note to bestScore else null
            }
            .sortedWith(compareByDescending<Pair<PassNoteDto, Int>> { it.second }.thenBy { it.first.title.length })
            .take(maxCount)
            .map { it.first }
    }

    /**
     * 依据账号标题为手动配置抽屉推荐最匹配的已安装应用（仅按 title 匹配，最多返回 maxCount 条）
     */
    fun recommendAppsForTitle(
        apps: List<InstalledLauncherApp>,
        accountTitle: String,
        maxCount: Int = 4
    ): List<InstalledLauncherApp> {
        val cleanTitle = accountTitle.trim()
        if (cleanTitle.isEmpty()) return emptyList()
        return apps
            .mapNotNull { app ->
                val score = scoreTitleAffinity(
                    title = cleanTitle,
                    candidateName = app.label,
                    candidatePackage = app.packageName
                )
                if (score >= 40) app to score else null
            }
            .sortedWith(compareByDescending<Pair<InstalledLauncherApp, Int>> { it.second }.thenBy { it.first.label.length })
            .take(maxCount)
            .map { it.first }
    }

    /**
     * 标题亲和度分层打分（100 全等 > 85 双向前缀 > 70 双向包含 > 65 拼写容错/长前缀 > 60 中文前缀/品牌别名 > 55 有效词元/包名段 > 40 粘连词）
     */
    internal fun scoreTitleAffinity(
        title: String,
        candidateName: String,
        candidatePackage: String? = null
    ): Int {
        val titleNorm = title.trim().lowercase()
        val nameNorm = candidateName.trim().lowercase()
        if (titleNorm.isEmpty()) return 0

        val compactTitle = titleNorm.replace(Regex("\\s+"), "")
        val compactName = nameNorm.replace(Regex("\\s+"), "")

        if (nameNorm.isNotEmpty()) {
            if (titleNorm == nameNorm || (compactTitle.length >= 2 && compactTitle == compactName)) {
                return 100
            }
            val shorter = if (titleNorm.length <= nameNorm.length) titleNorm else nameNorm
            val longer = if (titleNorm.length <= nameNorm.length) nameNorm else titleNorm
            val shorterHasHan = containsHan(shorter)
            if (longer.startsWith(shorter)) {
                val boundaryOk = if (shorter.length == 2 && !shorterHasHan) {
                    longer.length == 2 || !longer[2].isLetter()
                } else {
                    shorter.length >= 3 || (shorterHasHan && shorter.length >= 2)
                }
                if (boundaryOk && shorter !in AFFINITY_STOP_TOKENS) return 85
            }
            if ((shorter.length >= 3 || (shorterHasHan && shorter.length >= 2)) &&
                shorter !in AFFINITY_STOP_TOKENS &&
                longer.contains(shorter)
            ) {
                return 70
            }
        }

        val titleTokens = tokenizeSearchText(titleNorm).filter { isMeaningfulAffinityToken(it) }
        val nameTokens = if (nameNorm.isNotEmpty()) {
            tokenizeSearchText(nameNorm).filter { isMeaningfulAffinityToken(it) }
        } else {
            emptyList()
        }
        val pkgSegments = candidatePackage
            ?.lowercase()
            ?.split('.')
            ?.filter { it.length >= 3 && it !in AFFINITY_STOP_TOKENS }
            .orEmpty()

        // 1 字符拼写容错（如 Consorbank <-> Consorsbank）与长拉丁根词前缀匹配
        if (isPureAsciiAlnum(compactTitle) && isPureAsciiAlnum(compactName) &&
            minOf(compactTitle.length, compactName.length) >= 6 &&
            (isEditDistanceAtMostOne(compactTitle, compactName) || sharesLongAsciiPrefix(compactTitle, compactName))
        ) {
            return 65
        }
        val tokenTypoHit = titleTokens.any { t ->
            isPureAsciiAlnum(t) && t.length >= 6 && (
                nameTokens.any { n ->
                    isPureAsciiAlnum(n) && n.length >= 6 &&
                        (isEditDistanceAtMostOne(t, n) || sharesLongAsciiPrefix(t, n))
                } || pkgSegments.any { seg ->
                    isPureAsciiAlnum(seg) && seg.length >= 6 &&
                        (isEditDistanceAtMostOne(t, seg) || sharesLongAsciiPrefix(t, seg))
                }
            )
        }
        if (tokenTypoHit) return 65

        // 中文品牌前缀匹配（如 百度云 <-> 百度网盘 共享前缀「百度」）
        if (nameNorm.isNotEmpty() && commonHanPrefixLength(compactTitle, compactName) >= 2) {
            return 60
        }

        // 内置离线品牌别名组映射（跨中英文生态品牌与中文常见业务）
        val titleAliasTokens = tokenizeSearchText(titleNorm).filter { it.length >= 2 && it !in AFFINITY_STOP_TOKENS }
        val titleBrands = extractBrandGroupIds(compactTitle, titleAliasTokens)
        if (titleBrands.isNotEmpty()) {
            val nameAliasTokens = if (nameNorm.isNotEmpty()) {
                tokenizeSearchText(nameNorm).filter { it.length >= 2 && it !in AFFINITY_STOP_TOKENS }
            } else {
                emptyList()
            }
            val rawPkgSegments = candidatePackage
                ?.lowercase()
                ?.split('.')
                ?.filter { it.length >= 2 && it !in AFFINITY_STOP_TOKENS }
                .orEmpty()
            val candidateBrands = extractBrandGroupIds(compactName, nameAliasTokens + rawPkgSegments)
            if (titleBrands.any { it in candidateBrands }) {
                return 60
            }
        }

        // 有效词元互命中或词元前缀命中（如 xyzonline <-> XYZ）
        val tokenHit = titleTokens.any { t ->
            nameTokens.any { n ->
                t == n || (minOf(t.length, n.length) >= 3 && (t.startsWith(n) || n.startsWith(t)))
            }
        }
        if (tokenHit) return 55

        // 包名有效分段匹配
        if (pkgSegments.isNotEmpty()) {
            val hitPkg = titleTokens.any { tok ->
                tok.length >= 3 && pkgSegments.any { seg ->
                    seg == tok || seg.startsWith(tok) || tok.startsWith(seg) ||
                        (tok.length >= 4 && seg.contains(tok))
                }
            }
            if (hitPkg) return 55
        }

        val gluedHit = (isMeaningfulAffinityToken(compactName) && matchesGluedTokens(titleNorm, compactName)) ||
            (isMeaningfulAffinityToken(compactTitle) && nameNorm.isNotEmpty() && matchesGluedTokens(nameNorm, compactTitle))
        return if (gluedHit) 40 else 0
    }

    private fun containsHan(text: String): Boolean =
        text.any { ch -> Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN }

    private fun isMeaningfulAffinityToken(token: String): Boolean {
        if (token.isEmpty() || token in AFFINITY_STOP_TOKENS) return false
        return if (containsHan(token)) token.length >= 2 else token.length >= 3
    }

    private fun isPureAsciiAlnum(text: String): Boolean =
        text.isNotEmpty() && text.all { (it in 'a'..'z') || (it in '0'..'9') }

    private fun commonHanPrefixLength(a: String, b: String): Int {
        val limit = minOf(a.length, b.length)
        var count = 0
        for (i in 0 until limit) {
            val ch = a[i]
            if (ch == b[i] && Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN) {
                count++
            } else {
                break
            }
        }
        return count
    }

    private fun sharesLongAsciiPrefix(a: String, b: String): Boolean {
        val minLen = minOf(a.length, b.length)
        var i = 0
        while (i < minLen && a[i] == b[i]) i++
        return i >= 5 && i * 5 >= minLen * 3
    }

    private fun isEditDistanceAtMostOne(a: String, b: String): Boolean {
        val lenDiff = kotlin.math.abs(a.length - b.length)
        if (lenDiff > 1) return false
        if (a == b) return true
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                if (++edits > 1) return false
                when {
                    a.length > b.length -> i++
                    b.length > a.length -> j++
                    else -> {
                        i++
                        j++
                    }
                }
            }
        }
        if (i < a.length || j < b.length) edits++
        return edits <= 1
    }

    private fun extractBrandGroupIds(compactText: String, tokens: List<String>): Set<Int> {
        val result = HashSet<Int>()
        BRAND_ALIAS_INDEX[compactText]?.let { result.addAll(it) }
        for (tok in tokens) {
            BRAND_ALIAS_INDEX[tok]?.let { result.addAll(it) }
        }
        if (compactText.length >= 2) {
            BRAND_ALIAS_INDEX.forEach { (alias, groups) ->
                val allowSubstr = if (containsHan(alias)) alias.length >= 2 else alias.length >= 5
                if (allowSubstr && compactText.contains(alias)) {
                    result.addAll(groups)
                }
            }
        }
        return result
    }

    /**
     * 首页 8 桶智能搜索算法（从 HomeSearchScreen 完整抽离，保持行为 100% 一致）
     */
    fun searchNotes(notes: List<PassNoteDto>, rawQuery: String): List<PassNoteDto> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()

        val lower = trimmed.lowercase()
        val titlePrefix = mutableListOf<PassNoteDto>()
        val titleContains = mutableListOf<PassNoteDto>()
        val accountPrefix = mutableListOf<PassNoteDto>()
        val accountContains = mutableListOf<PassNoteDto>()
        val smartTitleMultiToken = mutableListOf<PassNoteDto>()
        val smartAccountMultiToken = mutableListOf<PassNoteDto>()
        val smartTitleGlued = mutableListOf<PassNoteDto>()
        val smartAccountGlued = mutableListOf<PassNoteDto>()
        val queryTokens = tokenizeSearchText(lower)
        val compactQuery = lower.replace(Regex("\\s+"), "")

        notes.forEach { n ->
            val t = n.title.lowercase()
            val a = n.account.lowercase()
            when {
                t.startsWith(lower) -> titlePrefix.add(n)
                t.contains(lower) -> titleContains.add(n)
                a.startsWith(lower) -> accountPrefix.add(n)
                a.contains(lower) -> accountContains.add(n)
                matchesAllTokens(t, queryTokens) -> smartTitleMultiToken.add(n)
                matchesAllTokens(a, queryTokens) -> smartAccountMultiToken.add(n)
                matchesGluedTokens(t, compactQuery) -> smartTitleGlued.add(n)
                matchesGluedTokens(a, compactQuery) -> smartAccountGlued.add(n)
            }
        }

        val titleComparator = Comparator<PassNoteDto> { x, y ->
            compareSearchRemainder(stripKeyword(x.title, lower), stripKeyword(y.title, lower))
        }
        val accountComparator = Comparator<PassNoteDto> { x, y ->
            compareSearchRemainder(stripKeyword(x.account, lower), stripKeyword(y.account, lower))
        }

        titlePrefix.sortWith(titleComparator)
        titleContains.sortWith(titleComparator)
        accountPrefix.sortWith(accountComparator)
        accountContains.sortWith(accountComparator)
        smartTitleMultiToken.sortWith(titleComparator)
        smartAccountMultiToken.sortWith(accountComparator)
        smartTitleGlued.sortWith(titleComparator)
        smartAccountGlued.sortWith(accountComparator)

        return titlePrefix + titleContains + accountPrefix + accountContains +
            smartTitleMultiToken + smartAccountMultiToken + smartTitleGlued + smartAccountGlued
    }

    internal fun tokenizeSearchText(lowerText: String): List<String> =
        lowerText.split(SEARCH_TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }

    internal fun matchesAllTokens(targetLower: String, queryTokens: List<String>): Boolean {
        if (queryTokens.size < 2) return false
        return queryTokens.all { targetLower.contains(it) }
    }

    internal fun matchesGluedTokens(targetLower: String, compactQuery: String): Boolean {
        if (compactQuery.length < 2) return false
        val targetTokens = tokenizeSearchText(targetLower).take(12)
        if (targetTokens.size < 2) return false

        fun canCover(pos: Int, usedMask: Int, usedCount: Int): Boolean {
            if (pos == compactQuery.length) return usedCount >= 2
            val remaining = compactQuery.substring(pos)
            for (i in targetTokens.indices) {
                if ((usedMask and (1 shl i)) != 0) continue
                val tok = targetTokens[i]
                if (remaining.startsWith(tok)) {
                    if (canCover(pos + tok.length, usedMask or (1 shl i), usedCount + 1)) return true
                } else if (usedCount >= 1 && tok.startsWith(remaining)) {
                    return true
                }
            }
            return false
        }
        return canCover(0, 0, 0)
    }

    private fun stripKeyword(source: String, lowerQuery: String): String {
        val idx = source.lowercase().indexOf(lowerQuery)
        if (idx < 0) return source.trim()
        return (source.substring(0, idx) + source.substring(idx + lowerQuery.length)).trim()
    }

    private fun searchCharBucket(ch: Char): Int = when {
        ch in 'a'..'z' || ch in 'A'..'Z' -> 0
        ch in '0'..'9' -> 1
        else -> 2
    }

    private fun compareSearchRemainder(a: String, b: String): Int {
        val minLen = minOf(a.length, b.length)
        for (i in 0 until minLen) {
            val ca = a[i]
            val cb = b[i]
            val pa = searchCharBucket(ca)
            val pb = searchCharBucket(cb)
            if (pa != pb) return pa - pb
            val la = ca.lowercaseChar()
            val lb = cb.lowercaseChar()
            if (la != lb) return la.compareTo(lb)
        }
        return a.length.compareTo(b.length)
    }
}

