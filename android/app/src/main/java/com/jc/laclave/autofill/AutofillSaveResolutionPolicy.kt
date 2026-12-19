package com.jc.laclave.autofill

import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.vault.VibrantColors
import java.util.Locale

sealed class AutofillSaveDecision {
    data class AlreadyUpToDate(
        val existingNote: PassNoteDto,
        val isMaskedLengthFallback: Boolean = false
    ) : AutofillSaveDecision()
    data class UpdateExisting(val existingNote: PassNoteDto, val mergedUris: List<String>) : AutofillSaveDecision()
    data class CreateNew(
        val suggestedTitle: String,
        val suggestedCategory: String,
        val suggestedColorHex: String,
        val initialUris: List<String>
    ) : AutofillSaveDecision()
}

/**
 * 自动保存与密码更新裁决引擎（严格防止同源同账号重复建档，并阻止 HTTP 站点自动写入绑定）
 */
object AutofillSaveResolutionPolicy {

    private val MASK_BULLET_CHARS = setOf('\u2022', '\u25CF', '\u25E6', '\u2981', '\u2219')

    /**
     * 识别浏览器无障碍/前端脱敏返回的纯圆点或尾部闪现残字密码串（例如 •••••••• / ••••••••Q），
     * 严格排除 ASCII '*' 以避免误杀含星号的高强度密码。
     */
    fun isSuspectedMaskedPassword(password: String): Boolean {
        if (password.isEmpty()) return false
        var bulletCount = 0
        for (ch in password) {
            if (ch in MASK_BULLET_CHARS) {
                bulletCount++
                if (bulletCount >= 2) return true
            }
        }
        return false
    }

    fun resolve(
        existingNotes: List<PassNoteDto>,
        target: ParsedAutofillTarget,
        account: String,
        password: String,
        callingAppLabel: String?
    ): AutofillSaveDecision {
        val cleanAccount = account.trim()
        val sameOriginMatches = VaultMatcher.matchForAutofill(existingNotes, target).map { it.note }

        val matchedNote = when {
            cleanAccount.isNotEmpty() -> sameOriginMatches.firstOrNull {
                it.account.trim().equals(cleanAccount, ignoreCase = true)
            }
            sameOriginMatches.size == 1 -> sameOriginMatches[0]
            else -> null
        }

        val safeTargetUri = when (target) {
            is ParsedAutofillTarget.App -> target.canonicalUri
            is ParsedAutofillTarget.Web -> if (target.normalized.isInsecureHttp) null else target.canonicalUri
        }

        if (matchedNote != null) {
            val existingPwd = matchedNote.password.orEmpty()
            if (existingPwd == password) {
                return AutofillSaveDecision.AlreadyUpToDate(matchedNote, isMaskedLengthFallback = false)
            }
            if (isSuspectedMaskedPassword(password) && existingPwd.length == password.length) {
                return AutofillSaveDecision.AlreadyUpToDate(matchedNote, isMaskedLengthFallback = true)
            }
            val mergedUris = if (safeTargetUri != null) {
                (matchedNote.uris + safeTargetUri).distinct()
            } else {
                matchedNote.uris
            }
            return AutofillSaveDecision.UpdateExisting(
                existingNote = matchedNote,
                mergedUris = mergedUris
            )
        }

        val uncat = com.jc.laclave.ui.i18n.AppStringsRegistry.current.uncategorized
        val existingUncategorizedColor = existingNotes.firstOrNull {
            it.category == uncat || it.category == "未分类"
        }?.color
            ?: VibrantColors.PALETTE[0]
        return AutofillSaveDecision.CreateNew(
            suggestedTitle = deriveSuggestedTitle(target, callingAppLabel),
            suggestedCategory = uncat,
            suggestedColorHex = existingUncategorizedColor,
            initialUris = listOfNotNull(safeTargetUri)
        )
    }

    fun deriveSuggestedTitle(target: ParsedAutofillTarget, callingAppLabel: String?): String {
        return when (target) {
            is ParsedAutofillTarget.App -> {
                callingAppLabel?.trim()?.takeIf { it.isNotEmpty() }
                    ?: target.packageName.substringAfterLast('.').replaceFirstChar {
                        if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                    }
            }
            is ParsedAutofillTarget.Web -> {
                val base = target.normalized.baseDomain ?: target.normalized.host
                val head = base.substringBefore('.').ifBlank { base }
                head.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                }
            }
        }
    }
}

