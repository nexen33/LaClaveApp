package com.jc.laclave.ui.i18n

/**
 * 仓库页智能双布局纯派生判定与分类名长度校验：
 * - 无持久化开关，完全由当前语言与未过滤的完整分类列表实时计算
 */
object VaultLayoutPolicy {

    const val ZH_MAX_CATEGORY_CODE_POINTS = 5
    const val LATIN_MAX_CATEGORY_WEIGHTED_LEN = 16
    const val NON_CJK_OVERFLOW_SMALL = 10
    const val NON_CJK_OVERFLOW_STANDARD = 9
    const val NON_CJK_OVERFLOW_LARGE = 8

    fun nonCjkOverflowThreshold(fontSizeMode: String): Int = when (fontSizeMode) {
        "small" -> NON_CJK_OVERFLOW_SMALL
        "large" -> NON_CJK_OVERFLOW_LARGE
        else -> NON_CJK_OVERFLOW_STANDARD
    }

    fun isCjkCategory(raw: String): Boolean = raw.any { ch ->
        ch in '\u4E00'..'\u9FFF' ||
            ch in '\u3400'..'\u4DBF' ||
            ch in '\uF900'..'\uFAFF'
    }

    /**
     * 判定仓库页是否自动采用「单列胶囊」布局：
     * - 简体中文无条件返回 false（严格锁定原双列网格）
     * - 英文/德文下：空库新用户返回 true；已有分类时，严格依据当前字号阈值
     *   （缩小 >= 10 / 标准 >= 9 / 放大 >= 8 码点）检测是否存在会触发双列截断的超长非 CJK 分类名
     */
    fun useSingleColumnVaultLayout(
        languageCode: String,
        allCategories: List<String>,
        fontSizeMode: String = "standard"
    ): Boolean {
        if (AppLanguage.fromCode(languageCode) == AppLanguage.ZH) return false
        if (allCategories.isEmpty()) return true
        val threshold = nonCjkOverflowThreshold(fontSizeMode)
        return allCategories.any { raw ->
            val cat = raw.trim()
            !isCjkCategory(cat) && cat.codePointCount(0, cat.length) >= threshold
        }
    }

    /**
     * 等效拉丁字符宽度：每个 CJK 汉字计 2，其余拉丁/数字/符号计 1。
     */
    fun weightedLatinLength(raw: String): Int {
        var total = 0
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            val isWideCjk = (cp in 0x4E00..0x9FFF) || (cp in 0x3400..0x4DBF) || (cp in 0xF900..0xFAFF)
            total += if (isWideCjk) 2 else 1
            i += Character.charCount(cp)
        }
        return total
    }

    /**
     * 分类名输入长度校验：
     * - 中文模式下新录入维持 <= 5 码点；编辑已有长分类时不阻断
     * - 英文/德文模式下限制等效拉丁字符 <= 16（汉字按 2 计，拉丁按 1 计）
     */
    fun isValidCategoryNameLength(
        candidate: String,
        originalName: String?,
        languageCode: String
    ): Boolean {
        if (AppLanguage.fromCode(languageCode) == AppLanguage.ZH) {
            val candidateLen = candidate.codePointCount(0, candidate.length)
            if (candidateLen <= ZH_MAX_CATEGORY_CODE_POINTS) return true
            if (originalName != null) {
                val originalLen = originalName.codePointCount(0, originalName.length)
                if (candidateLen <= originalLen) return true
            }
            return false
        }
        val weighted = weightedLatinLength(candidate)
        if (weighted <= LATIN_MAX_CATEGORY_WEIGHTED_LEN) return true
        if (originalName != null) {
            val origWeighted = weightedLatinLength(originalName)
            if (weighted <= origWeighted) return true
        }
        return false
    }
}
