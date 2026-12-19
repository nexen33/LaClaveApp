package com.jc.laclave.data.parser

import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.vault.VibrantColors

data class SmartParseResult(
    val notes: List<PassNoteDto>,
    val mergedDuplicateCount: Int
)

/**
 * 剪贴板段落式智能正则转换引擎 (100% 复刻 v1.1.5 CryptoModal.tsx handleSmartConvert)
 */
object SmartParagraphParser {

    private data class DuplicateKey(
        val title: String,
        val account: String,
        val password: String,
        val extra: String
    )

    private val BLOCK_SPLIT_REGEX = Regex("\\n\\s*\\n")
    private val ZERO_WIDTH_REGEX = Regex("[\\u200B-\\u200D\\uFEFF]")
    private val ACCOUNT_PREFIX_REGEX = Regex("^(?:账号|帐号|Account)[:：]?\\s*", RegexOption.IGNORE_CASE)
    private val PASSWORD_PREFIX_REGEX = Regex("^(?:密码|Password)[:：]?\\s*", RegexOption.IGNORE_CASE)

    private fun normalizeInput(rawText: String): String =
        rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u2028', '\n')
            .replace('\u2029', '\n')
            .replace('\u0085', '\n')
            .replace('\u00A0', ' ')
            .replace('\u3000', ' ')
            .replace(ZERO_WIDTH_REGEX, "")

    fun parse(
        rawText: String,
        existingUncategorizedColor: String? = null,
        baseTimestampMs: Long = System.currentTimeMillis()
    ): SmartParseResult {
        val normalized = normalizeInput(rawText)
        val blocks = normalized.split(BLOCK_SPLIT_REGEX).filter { it.trim().isNotEmpty() }
        val finalColor = existingUncategorizedColor ?: VibrantColors.PALETTE.random()
        val parsed = mutableListOf<PassNoteDto>()
        val seenKeys = LinkedHashSet<DuplicateKey>()
        var mergedCount = 0

        blocks.forEachIndexed { idx, block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size >= 3) {
                val title = lines[0]
                val account = lines[1].replace(ACCOUNT_PREFIX_REGEX, "")
                val password = lines[2].replace(PASSWORD_PREFIX_REGEX, "")
                val extra = lines.drop(3).joinToString("\n")
                val dupKey = DuplicateKey(title, account, password, extra)
                if (!seenKeys.add(dupKey)) {
                    mergedCount++
                } else {
                    parsed.add(
                        PassNoteDto(
                            id = baseTimestampMs + idx,
                            title = title,
                            category = com.jc.laclave.ui.i18n.AppStringsRegistry.current.uncategorized,
                            color = finalColor,
                            account = account,
                            password = password,
                            extra = extra
                        )
                    )
                }
            }
        }
        return SmartParseResult(notes = parsed, mergedDuplicateCount = mergedCount)
    }
}

