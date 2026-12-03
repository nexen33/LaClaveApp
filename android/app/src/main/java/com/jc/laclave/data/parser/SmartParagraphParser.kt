package com.jc.laclave.data.parser

import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.vault.VibrantColors

/**
 * 剪贴板段落式智能正则转换引擎 (100% 复刻 v1.1.5 CryptoModal.tsx handleSmartConvert)
 */
object SmartParagraphParser {

    private val BLOCK_SPLIT_REGEX = Regex("\\r?\\n\\s*\\r?\\n")
    private val ACCOUNT_PREFIX_REGEX = Regex("^(?:账号|帐号|Account)[:：]?\\s*", RegexOption.IGNORE_CASE)
    private val PASSWORD_PREFIX_REGEX = Regex("^(?:密码|Password)[:：]?\\s*", RegexOption.IGNORE_CASE)

    fun parse(
        rawText: String,
        existingUncategorizedColor: String? = null,
        baseTimestampMs: Long = System.currentTimeMillis()
    ): List<PassNoteDto> {
        val blocks = rawText.split(BLOCK_SPLIT_REGEX).filter { it.trim().isNotEmpty() }
        val finalColor = existingUncategorizedColor ?: VibrantColors.PALETTE.random()
        val parsed = mutableListOf<PassNoteDto>()

        blocks.forEachIndexed { idx, block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size >= 3) {
                val title = lines[0]
                val account = lines[1].replace(ACCOUNT_PREFIX_REGEX, "")
                val password = lines[2].replace(PASSWORD_PREFIX_REGEX, "")
                val extra = lines.drop(3).joinToString("\n")
                parsed.add(
                    PassNoteDto(
                        id = baseTimestampMs + idx,
                        title = title,
                        category = "未分类",
                        color = finalColor,
                        account = account,
                        password = password,
                        extra = extra
                    )
                )
            }
        }
        return parsed
    }
}

