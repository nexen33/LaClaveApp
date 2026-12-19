package com.jc.laclave.core.autofill

import android.app.assist.AssistStructure
import android.content.Context
import android.os.Build
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi
import java.util.Locale

/**
 * 平台无关节点快照，确保 4 层启发式解析与防钓鱼裁决可在纯 JVM 单元测试验证
 */
data class AutofillNodeSnapshot(
    val nodeIndex: Int,
    val autofillId: AutofillId? = null,
    val autofillType: Int = 1,
    val autofillHints: List<String> = emptyList(),
    val hint: String? = null,
    val idEntry: String? = null,
    val contentDescription: String? = null,
    val inputType: Int = 0,
    val imeOptions: Int = 0,
    val maxLength: Int = -1,
    val isFocused: Boolean = false,
    val htmlTag: String? = null,
    val htmlAttributes: Map<String, String> = emptyMap(),
    val webDomain: String? = null,
    val webScheme: String? = null,
    val textValue: String? = null,
    val className: String? = null,
    val precedingLabel: String? = null
)

sealed class ParsedAutofillTarget {
    abstract val canonicalUri: String

    data class App(
        val packageName: String,
        override val canonicalUri: String
    ) : ParsedAutofillTarget()

    data class Web(
        val normalized: NormalizedWebUri
    ) : ParsedAutofillTarget() {
        override val canonicalUri: String get() = normalized.normalizedOrigin
    }
}

data class ParsedAutofillForm(
    val target: ParsedAutofillTarget?,
    val isTrustedBrowser: Boolean,
    val usernameNodeIndex: Int? = null,
    val passwordNodeIndex: Int? = null,
    val newPasswordNodeIndex: Int? = null,
    val usernameAutofillId: AutofillId? = null,
    val passwordAutofillId: AutofillId? = null,
    val newPasswordAutofillId: AutofillId? = null,
    val usernameText: String = "",
    val passwordText: String = "",
    val isTwoStepUsernameOnly: Boolean = false,
    val hasStrongPasswordSignal: Boolean = false,
    val hasStrongUsernameSignal: Boolean = false,
    val canDelaySaveTwoStep: Boolean = false,
    val isStandaloneShortNumericPin: Boolean = false,
    val otpNodeIndices: List<Int> = emptyList(),
    val otpAutofillIds: List<AutofillId> = emptyList()
) {
    val isOtpOnlyForm: Boolean
        get() = otpNodeIndices.isNotEmpty() &&
            usernameNodeIndex == null &&
            passwordNodeIndex == null &&
            newPasswordNodeIndex == null

    val hasFillableFields: Boolean
        get() = usernameNodeIndex != null ||
            passwordNodeIndex != null ||
            newPasswordNodeIndex != null ||
            otpNodeIndices.isNotEmpty()
}

/**
 * 4 层启发式表单解析引擎（标准 Hints / HTML 属性 / 原生 InputType / 中英文文本线索）
 */
object AutofillStructureAnalyzer {

    private val SEARCH_KEYWORDS = listOf(
        "search", "query", "keyword", "搜索", "查找", "检索", "搜一搜"
    )
    private val NON_TOTP_EXCLUSION_KEYWORDS = listOf(
        "smsotpcode", "emailotpcode", "captcha", "smscode", "sms_code", "sms-code",
        "短信验证码", "短信码", "图形验证码", "图片验证码", "图形码", "手机验证码", "邮箱验证码",
        "emailcode", "mailcode", "支付密码", "交易密码", "邮编", "postal", "zip",
        "短信", "图形", "图片"
    )
    private val SMS_WORD_REGEX = Regex("""\bsms\b""")
    private val PIN_WORD_REGEX = Regex("""\bpin\b""")
    private val STRONG_TOTP_HINTS = listOf(
        "2faappotpcode", "one-time-code", "totp", "2fa", "mfa", "authenticator",
        "two-factor", "twofactor", "authcode", "google auth", "googleauth",
        "动态口令", "动态码", "身份验证器", "验证器代码", "两步验证", "双重验证", "二次验证"
    )
    private val AMBIGUOUS_OTP_KEYWORDS = listOf(
        "otp", "verifycode", "vcode", "onetimecode", "验证码", "校验码",
        "security code", "verification code", "6-digit", "enter code",
        "安全代码", "一次性代码", "sicherheitscode", "code de sécurité", "código de seguridad"
    )
    private val ACTIVE_SMS_WINDOW_KEYWORDS = listOf(
        "sent a code to", "text message sent", "code sent via sms", "enter the sms", "sms code",
        "短信验证码", "手机验证码", "短信已发送", "已发送至手机",
        "sms-code", "per sms", "nachricht gesendet",
        "code par sms", "par texto", "código por sms", "mensaje de texto"
    )
    private val SECONDARY_SMS_LINK_KEYWORDS = listOf(
        "获取验证码", "发送验证码", "重新发送", "重发验证码",
        "send code", "resend", "get code", "sms verification"
    )
    private val NODE_CVV_EXCLUSION_KEYWORDS = listOf(
        "cvv", "cvc", "código cvv", "prüfnummer", "prüfziffer", "cryptogramme",
        "expiration", "expiry", "有效期", "ablaufdatum", "fecha de caducidad"
    )
    private val CARD_CONTEXT_EXCLUSION_KEYWORDS = NODE_CVV_EXCLUSION_KEYWORDS + listOf(
        "card number", "credit card", "debit card", "billing",
        "卡号", "银行卡", "信用卡",
        "kartennummer", "numéro de carte", "número de tarjeta"
    )
    private val STRONG_TOTP_WINDOW_KEYWORDS = listOf(
        "authenticator", "2fa", "totp", "mfa", "two-factor", "two factor",
        "2-step", "two-step", "2 step", "two step", "authenticator app", "6-digit code from",
        "steam guard", "steam 令牌",
        "动态口令", "身份验证器", "身份验证应用", "验证器代码", "两步验证", "双重验证", "二次验证",
        "verification app",
        "authentifikator", "authenticator-app", "zweistufige", "2-faktor",
        "einmalcode", "einmalpasswort", "bestätigungscode",
        "authentificateur", "application d'authentification", "double authentification",
        "validation en deux étapes", "code à usage unique",
        "autenticador", "aplicación de autenticación", "verificación en dos pasos",
        "autenticación en dos pasos", "código de un solo uso"
    )
    private val PASSWORD_KEYWORDS = listOf(
        "password", "passwd", "pwd", "passcode", "密码", "登录密码", "口令"
    )
    private val NEW_PASSWORD_KEYWORDS = listOf(
        "newpassword", "new_password", "new-password", "confirmpassword", "confirm_password",
        "新密码", "确认密码", "设置密码"
    )
    private val STRONG_USERNAME_KEYWORDS = listOf(
        "username", "user_name", "userid", "account", "login", "email", "e-mail",
        "mail", "signin", "sign-in", "sign_in", "identifier",
        "账号", "用户名", "登录名", "邮箱", "电子邮箱", "用户账号"
    )
    private val WEAK_USERNAME_KEYWORDS = listOf(
        "phone", "mobile", "tel", "手机号", "手机号码", "电话"
    )

    fun analyze(
        nodes: List<AutofillNodeSnapshot>,
        callingPackageName: String,
        isTrustedBrowser: Boolean,
        windowStaticTexts: List<String> = emptyList()
    ): ParsedAutofillForm {
        // 严禁对 La Clave 自身页面弹出自动填充或自动保存提示
        if (callingPackageName.trim().equals("com.jc.laclave", ignoreCase = true)) {
            return ParsedAutofillForm(target = null, isTrustedBrowser = isTrustedBrowser)
        }

        val target = resolveTarget(nodes, callingPackageName, isTrustedBrowser)
        if (target == null) {
            return ParsedAutofillForm(target = null, isTrustedBrowser = isTrustedBrowser)
        }

        val allStaticLower = buildList {
            windowStaticTexts.forEach { text ->
                val clean = text.trim()
                if (clean.isNotEmpty()) add(clean.lowercase(Locale.US))
            }
            nodes.forEach { node ->
                if (!isEditableCandidateNode(node)) {
                    listOfNotNull(node.textValue, node.hint, node.contentDescription).forEach { t ->
                        val clean = t.trim()
                        if (clean.isNotEmpty()) add(clean.lowercase(Locale.US))
                    }
                }
            }
        }
        val allFieldCluesLower = nodes
            .filter { isEditableCandidateNode(it) }
            .map { collectTextClues(it, includePrecedingLabel = false) }
        val hasActiveSmsInWindow = allStaticLower.any { s ->
            ACTIVE_SMS_WINDOW_KEYWORDS.any { s.contains(it) } || SMS_WORD_REGEX.containsMatchIn(s)
        }
        val hasSecondarySmsLinkInWindow = allStaticLower.any { s ->
            SECONDARY_SMS_LINK_KEYWORDS.any { s.contains(it) }
        }
        val hasCardContextInWindow = (allStaticLower + allFieldCluesLower).any { s ->
            CARD_CONTEXT_EXCLUSION_KEYWORDS.any { s.contains(it) }
        }
        val hasStrongTotpWindowSignal = allStaticLower.any { s ->
            STRONG_TOTP_WINDOW_KEYWORDS.any { s.contains(it) }
        }

        var passwordIdx: Int? = null
        var passwordStrong = false
        var newPasswordIdx: Int? = null
        var newPasswordStrong = false
        var strongUsernameIdx: Int? = null
        var weakUsernameIdx: Int? = null
        val editableNonPasswordIndices = mutableListOf<Int>()
        var singleOtpIdx: Int? = null
        var singleOtpIsStrong = false
        val splitBoxCandidates = mutableListOf<AutofillNodeSnapshot>()

        for (node in nodes) {
            if (!isEditableCandidateNode(node)) continue
            if (isExcludedSearch(node)) continue

            val effectiveMaxLen = resolveEffectiveMaxLength(node)
            val otpAssessment = assessOtpNode(
                node = node,
                effectiveMaxLen = effectiveMaxLen,
                hasActiveSmsInWindow = hasActiveSmsInWindow,
                hasSecondarySmsLinkInWindow = hasSecondarySmsLinkInWindow,
                hasCardContextInWindow = hasCardContextInWindow,
                hasStrongTotpWindowSignal = hasStrongTotpWindowSignal
            )
            if (otpAssessment != OtpAssessment.NONE) {
                if (effectiveMaxLen == 1) {
                    if (otpAssessment != OtpAssessment.EXCLUDED) {
                        splitBoxCandidates.add(node)
                    }
                } else if (otpAssessment == OtpAssessment.STRONG_TOTP) {
                    if (singleOtpIdx == null || !singleOtpIsStrong || node.isFocused) {
                        singleOtpIdx = node.nodeIndex
                        singleOtpIsStrong = true
                    }
                } else if (otpAssessment == OtpAssessment.AMBIGUOUS_TOTP) {
                    if (singleOtpIdx == null || (!singleOtpIsStrong && node.isFocused)) {
                        singleOtpIdx = node.nodeIndex
                        singleOtpIsStrong = false
                    }
                }
                // 所有 OTP / 验证码 / 短数字隔离字段均不参与用户名与密码角色竞争
                continue
            }

            val isSteamTextSingleBox = effectiveMaxLen == 1 &&
                hasStrongTotpWindowSignal &&
                !hasActiveSmsInWindow &&
                !hasCardContextInWindow &&
                classifyPasswordRole(node, isTrustedBrowser).first == PasswordRole.NONE
            if (effectiveMaxLen == 1 && (isNumericSingleBoxCandidate(node) || isSteamTextSingleBox)) {
                splitBoxCandidates.add(node)
            }

            val (pwdRole, isStrongPwd) = classifyPasswordRole(node, isTrustedBrowser)
            when (pwdRole) {
                PasswordRole.NEW_PASSWORD -> if (newPasswordIdx == null || node.isFocused) {
                    newPasswordIdx = node.nodeIndex
                    newPasswordStrong = isStrongPwd
                }
                PasswordRole.PASSWORD -> if (passwordIdx == null || node.isFocused) {
                    passwordIdx = node.nodeIndex
                    passwordStrong = isStrongPwd
                }
                PasswordRole.NONE -> Unit
            }

            if (pwdRole == PasswordRole.NONE) {
                editableNonPasswordIndices.add(node.nodeIndex)
                when (classifyUsernameRole(node, isTrustedBrowser)) {
                    UsernameRole.STRONG -> if (strongUsernameIdx == null || node.isFocused) {
                        strongUsernameIdx = node.nodeIndex
                    }
                    UsernameRole.WEAK -> if (weakUsernameIdx == null || node.isFocused) {
                        weakUsernameIdx = node.nodeIndex
                    }
                    UsernameRole.NONE -> Unit
                }
            }
        }

        val effectivePasswordIdx = passwordIdx ?: newPasswordIdx
        val hasPassword = effectivePasswordIdx != null
        val effectiveUsernameIdx = when {
            strongUsernameIdx != null -> strongUsernameIdx
            weakUsernameIdx != null && (hasPassword || isTrustedBrowser) -> weakUsernameIdx
            // 兼容模式下无障碍虚拟节点可能丢失 HTML 属性与提示语，将紧邻密码框之前的有效可编辑输入框作为用户名兜底
            hasPassword -> editableNonPasswordIndices.lastOrNull { it < effectivePasswordIdx }
            else -> null
        }

        val resolvedOtpIndices: List<Int> = when {
            singleOtpIdx != null -> listOf(singleOtpIdx)
            else -> resolveSplitOtpGroup(
                candidates = splitBoxCandidates.filter {
                    it.nodeIndex != effectiveUsernameIdx &&
                        it.nodeIndex != passwordIdx &&
                        it.nodeIndex != newPasswordIdx
                },
                hasStrongTotpWindowSignal = hasStrongTotpWindowSignal,
                hasActiveSmsInWindow = hasActiveSmsInWindow,
                hasSecondarySmsLinkInWindow = hasSecondarySmsLinkInWindow,
                hasCardContextInWindow = hasCardContextInWindow
            )
        }
        val otpNodes = resolvedOtpIndices.mapNotNull { idx -> nodes.firstOrNull { it.nodeIndex == idx } }

        val usernameNode = effectiveUsernameIdx?.let { idx -> nodes.firstOrNull { it.nodeIndex == idx } }
        val passwordNode = passwordIdx?.let { idx -> nodes.firstOrNull { it.nodeIndex == idx } }
        val newPasswordNode = newPasswordIdx?.let { idx -> nodes.firstOrNull { it.nodeIndex == idx } }
        val activePwdNode = newPasswordNode ?: passwordNode
        val activePwdStrong = if (newPasswordNode != null) newPasswordStrong else passwordStrong
        val isTwoStepOnly = !hasPassword && effectiveUsernameIdx != null
        val canDelaySaveTwoStep = isTwoStepOnly && (strongUsernameIdx != null || (isTrustedBrowser && weakUsernameIdx != null))
        val isStandalonePin = activePwdNode != null &&
            effectiveUsernameIdx == null &&
            isShortNumericPasswordNode(activePwdNode)

        return ParsedAutofillForm(
            target = target,
            isTrustedBrowser = isTrustedBrowser,
            usernameNodeIndex = effectiveUsernameIdx,
            passwordNodeIndex = passwordIdx,
            newPasswordNodeIndex = newPasswordIdx,
            usernameAutofillId = usernameNode?.autofillId,
            passwordAutofillId = passwordNode?.autofillId,
            newPasswordAutofillId = newPasswordNode?.autofillId,
            usernameText = usernameNode?.textValue.orEmpty(),
            passwordText = activePwdNode?.textValue.orEmpty(),
            isTwoStepUsernameOnly = isTwoStepOnly,
            hasStrongPasswordSignal = activePwdStrong,
            hasStrongUsernameSignal = strongUsernameIdx != null,
            canDelaySaveTwoStep = canDelaySaveTwoStep,
            isStandaloneShortNumericPin = isStandalonePin,
            otpNodeIndices = resolvedOtpIndices,
            otpAutofillIds = otpNodes.mapNotNull { it.autofillId }
        )
    }

    private fun resolveTarget(
        nodes: List<AutofillNodeSnapshot>,
        callingPackageName: String,
        isTrustedBrowser: Boolean
    ): ParsedAutofillTarget? {
        if (isTrustedBrowser) {
            val focusedWebNode = nodes.firstOrNull { it.isFocused && !it.webDomain.isNullOrBlank() }
            val anyWebNode = focusedWebNode ?: nodes.firstOrNull { !it.webDomain.isNullOrBlank() }
            val rawDomain = anyWebNode?.webDomain?.trim()
            if (!rawDomain.isNullOrEmpty()) {
                val scheme = anyWebNode.webScheme?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: "https"
                val candidate = if (rawDomain.contains("://")) rawDomain else "$scheme://$rawDomain"
                // 浏览器节点若携带 file:// / javascript:// 等危险协议，直接拒绝本次填充以防泄漏浏览器自身凭据
                val normalizedWeb = UriNormalizer.normalizeWebUri(candidate) ?: return null
                return ParsedAutofillTarget.Web(normalizedWeb)
            }
        }

        // 非可信浏览器强制丢弃所有 webDomain，仅以系统核验的 callingPackageName 匹配
        val normalizedApp = UriNormalizer.normalizeAppPackage(callingPackageName) ?: return null
        return ParsedAutofillTarget.App(
            packageName = callingPackageName.trim(),
            canonicalUri = normalizedApp
        )
    }

    private enum class OtpAssessment { NONE, EXCLUDED, AMBIGUOUS_TOTP, STRONG_TOTP }

    private fun isEditableCandidateNode(node: AutofillNodeSnapshot): Boolean {
        val isHtmlInput = node.htmlTag.equals("input", ignoreCase = true)
        val isTextArea = node.htmlTag.equals("textarea", ignoreCase = true)
        val isMultiLine = (node.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (isTextArea || (!isHtmlInput && isMultiLine)) return false

        val isEditClass = node.className?.contains("EditText", ignoreCase = true) == true ||
            node.className?.contains("AutoCompleteTextView", ignoreCase = true) == true
        return node.autofillType == 1 || isHtmlInput || (isEditClass && node.autofillType != 0)
    }

    private fun resolveEffectiveMaxLength(node: AutofillNodeSnapshot): Int {
        if (node.maxLength > 0) return node.maxLength
        return node.htmlAttributes["maxlength"]?.toIntOrNull() ?: -1
    }

    private fun isNumericSingleBoxCandidate(node: AutofillNodeSnapshot): Boolean {
        val inputClass = node.inputType and InputType.TYPE_MASK_CLASS
        val inputMode = node.htmlAttributes["inputmode"]?.lowercase(Locale.US).orEmpty()
        val htmlType = node.htmlAttributes["type"]?.lowercase(Locale.US).orEmpty()
        if (inputClass == InputType.TYPE_CLASS_PHONE) {
            val hintsLower = node.autofillHints.map { it.lowercase(Locale.US) }
            val clues = collectTextClues(node, includePrecedingLabel = false)
            val isPhoneAccount = hintsLower.any { it.contains("phone") } ||
                listOf("phone", "mobile", "tel", "手机", "电话").any { clues.contains(it) }
            return resolveEffectiveMaxLength(node) == 1 && !isPhoneAccount
        }
        return inputClass == InputType.TYPE_CLASS_NUMBER ||
            inputMode == "numeric" ||
            htmlType == "tel" ||
            htmlType == "number"
    }

    private fun isExcludedSearch(node: AutofillNodeSnapshot): Boolean {
        val imeAction = node.imeOptions and EditorInfo.IME_MASK_ACTION
        if (imeAction == EditorInfo.IME_ACTION_SEARCH) return true

        val htmlType = node.htmlAttributes["type"]?.lowercase(Locale.US).orEmpty()
        val htmlRole = node.htmlAttributes["role"]?.lowercase(Locale.US).orEmpty()
        if (htmlType == "search" || htmlRole == "searchbox") return true

        val clues = collectTextClues(node, includePrecedingLabel = false)
        return SEARCH_KEYWORDS.any { clues.contains(it) } && htmlType != "password"
    }

    private fun assessOtpNode(
        node: AutofillNodeSnapshot,
        effectiveMaxLen: Int,
        hasActiveSmsInWindow: Boolean,
        hasSecondarySmsLinkInWindow: Boolean,
        hasCardContextInWindow: Boolean,
        hasStrongTotpWindowSignal: Boolean
    ): OtpAssessment {
        val hintsLower = node.autofillHints.map { it.lowercase(Locale.US) }
        val htmlAuto = node.htmlAttributes["autocomplete"]?.lowercase(Locale.US).orEmpty()
        val cluesWithoutLabel = collectTextClues(node, includePrecedingLabel = false)
        val cluesWithLabel = collectTextClues(node, includePrecedingLabel = true)

        val isNonTotpByHint = hintsLower.any { h ->
            h == "smsotpcode" || h == "emailotpcode" || h.contains("sms") || h.contains("emailotp")
        }
        val isNonTotpByClue = NON_TOTP_EXCLUSION_KEYWORDS.any { cluesWithoutLabel.contains(it) } ||
            NODE_CVV_EXCLUSION_KEYWORDS.any { cluesWithoutLabel.contains(it) } ||
            SMS_WORD_REGEX.containsMatchIn(cluesWithoutLabel)
        val hasStrongHint = hintsLower.any { h ->
            h == "2faappotpcode" || h.contains("totp") || h.contains("2fa") || h.contains("mfa")
        } || htmlAuto.contains("one-time-code")
        val hasPasswordIndicator = hintsLower.contains("password") ||
            hintsLower.contains("newpassword") ||
            node.htmlAttributes["type"]?.lowercase(Locale.US) == "password"
        val hasStrongClue = STRONG_TOTP_HINTS.any { cluesWithoutLabel.contains(it) } ||
            (!hasPasswordIndicator && STRONG_TOTP_HINTS.any { cluesWithLabel.contains(it) })
        val hasPinOnly = !hasPasswordIndicator &&
            PIN_WORD_REGEX.containsMatchIn(cluesWithoutLabel) &&
            !hasStrongHint &&
            !hasStrongClue

        if (isNonTotpByHint || isNonTotpByClue || hasPinOnly) {
            return OtpAssessment.EXCLUDED
        }

        if (hasStrongHint || hasStrongClue) {
            // 若页面仅含普通密码且含明确 "password" hint，不强制抢占
            if (hasPasswordIndicator) {
                return OtpAssessment.NONE
            }
            if (hasActiveSmsInWindow) return OtpAssessment.EXCLUDED
            return if (effectiveMaxLen == 1 || effectiveMaxLen == -1 || effectiveMaxLen in 4..10) {
                OtpAssessment.STRONG_TOTP
            } else {
                OtpAssessment.EXCLUDED
            }
        }

        val hasAmbiguousHint = hintsLower.any { h ->
            h.contains("otp") || h.contains("onetimecode")
        }
        val hasAmbiguousClue = AMBIGUOUS_OTP_KEYWORDS.any { cluesWithoutLabel.contains(it) }
        if (hasAmbiguousHint || hasAmbiguousClue) {
            if (hasActiveSmsInWindow) return OtpAssessment.EXCLUDED
            if (hasCardContextInWindow && !hasStrongTotpWindowSignal) return OtpAssessment.EXCLUDED
            if (hasSecondarySmsLinkInWindow && !hasStrongTotpWindowSignal) return OtpAssessment.EXCLUDED
            return if (effectiveMaxLen == -1 || effectiveMaxLen == 1 || effectiveMaxLen in 4..10) {
                if (hasStrongTotpWindowSignal) OtpAssessment.STRONG_TOTP else OtpAssessment.AMBIGUOUS_TOTP
            } else {
                OtpAssessment.EXCLUDED
            }
        }

        // 未声明任何 OTP 提示词的 4..8 位纯数字输入框：仅在页面具备明确 2FA/TOTP 语境且无短信/卡片干扰时提权为 TOTP 候选
        val inputClass = node.inputType and InputType.TYPE_MASK_CLASS
        val inputVariation = node.inputType and InputType.TYPE_MASK_VARIATION
        val isNumericNonPassword = inputClass == InputType.TYPE_CLASS_NUMBER &&
            inputVariation != InputType.TYPE_NUMBER_VARIATION_PASSWORD
        if (isNumericNonPassword && effectiveMaxLen in 4..8) {
            val hasAccountHint = hintsLower.any {
                it == "username" || it == "phonenumber" || it == "emailaddress"
            }
            if (!hasAccountHint) {
                if (
                    hasStrongTotpWindowSignal &&
                    !hasActiveSmsInWindow &&
                    !hasCardContextInWindow &&
                    effectiveMaxLen in 6..8
                ) {
                    return OtpAssessment.AMBIGUOUS_TOTP
                }
                return OtpAssessment.EXCLUDED
            }
        }

        return OtpAssessment.NONE
    }

    private fun resolveSplitOtpGroup(
        candidates: List<AutofillNodeSnapshot>,
        hasStrongTotpWindowSignal: Boolean,
        hasActiveSmsInWindow: Boolean,
        hasSecondarySmsLinkInWindow: Boolean,
        hasCardContextInWindow: Boolean
    ): List<Int> {
        if (candidates.size < 5) return emptyList()
        if (hasActiveSmsInWindow || hasCardContextInWindow) return emptyList()
        val hasCandidateStrongSignal = candidates.any { node ->
            val hintsLower = node.autofillHints.map { it.lowercase(Locale.US) }
            val clues = collectTextClues(node, includePrecedingLabel = true)
            hintsLower.any { it == "2faappotpcode" || it.contains("totp") || it.contains("2fa") } ||
                node.htmlAttributes["autocomplete"]?.lowercase(Locale.US)?.contains("one-time-code") == true ||
                STRONG_TOTP_HINTS.any { clues.contains(it) }
        }
        val hasCandidateAmbiguousSignal = candidates.any { node ->
            val hintsLower = node.autofillHints.map { it.lowercase(Locale.US) }
            val clues = collectTextClues(node, includePrecedingLabel = true)
            hintsLower.any { it.contains("otp") || it.contains("onetimecode") } ||
                AMBIGUOUS_OTP_KEYWORDS.any { clues.contains(it) }
        }

        val trustedTotpContext = hasStrongTotpWindowSignal ||
            hasCandidateStrongSignal ||
            (hasCandidateAmbiguousSignal && !hasSecondarySmsLinkInWindow)
        if (!trustedTotpContext) return emptyList()

        // 优先匹配 6 格与 8 格标准 TOTP，其次在强 TOTP/Steam 窗口信号下匹配 5 格 Steam Guard 拆分框
        val targetCounts = if (hasStrongTotpWindowSignal) listOf(6, 8, 5) else listOf(6, 8)
        for (targetCount in targetCounts) {
            if (candidates.size < targetCount) continue
            for (start in 0..(candidates.size - targetCount)) {
                val slice = candidates.subList(start, start + targetCount)
                val contiguous = slice.zipWithNext().all { (a, b) -> b.nodeIndex == a.nodeIndex + 1 }
                if (contiguous) {
                    return slice.map { it.nodeIndex }
                }
            }
            if (candidates.size == targetCount) {
                return candidates.map { it.nodeIndex }
            }
        }
        return emptyList()
    }

    private enum class PasswordRole { NONE, PASSWORD, NEW_PASSWORD }
    private enum class UsernameRole { NONE, WEAK, STRONG }

    private fun isShortNumericPasswordNode(node: AutofillNodeSnapshot): Boolean {
        val inputClass = node.inputType and InputType.TYPE_MASK_CLASS
        val inputVariation = node.inputType and InputType.TYPE_MASK_VARIATION
        return inputClass == InputType.TYPE_CLASS_NUMBER &&
            inputVariation == InputType.TYPE_NUMBER_VARIATION_PASSWORD &&
            node.maxLength in 4..6
    }

    private fun classifyPasswordRole(
        node: AutofillNodeSnapshot,
        isTrustedBrowser: Boolean
    ): Pair<PasswordRole, Boolean> {
        val hintsLower = node.autofillHints.map { it.lowercase(Locale.US) }
        if ("newpassword" in hintsLower) return PasswordRole.NEW_PASSWORD to true
        if ("password" in hintsLower) return PasswordRole.PASSWORD to true

        val isHtmlInput = node.htmlTag.equals("input", ignoreCase = true)
        if (isHtmlInput) {
            val type = node.htmlAttributes["type"]?.lowercase(Locale.US)
            val auto = node.htmlAttributes["autocomplete"]?.lowercase(Locale.US)
            if (auto == "new-password") return PasswordRole.NEW_PASSWORD to true
            if (auto == "current-password" || type == "password") return PasswordRole.PASSWORD to true
        }

        val inputClass = node.inputType and InputType.TYPE_MASK_CLASS
        val inputVariation = node.inputType and InputType.TYPE_MASK_VARIATION
        val isPasswordInputType = (inputClass == InputType.TYPE_CLASS_TEXT && (
            inputVariation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                inputVariation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                inputVariation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )) || (inputClass == InputType.TYPE_CLASS_NUMBER &&
            inputVariation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        if (isPasswordInputType) {
            val clues = collectTextClues(node, includePrecedingLabel = false)
            return if (NEW_PASSWORD_KEYWORDS.any { clues.contains(it) }) {
                PasswordRole.NEW_PASSWORD to true
            } else {
                PasswordRole.PASSWORD to true
            }
        }

        // 可信浏览器 <input> 节点自身属性含密码词视为强密码信号（兼容自定义样式或显明文切换密码框）；原生 App 保持弱信号禁弹 SaveInfo
        val clues = collectTextClues(node, includePrecedingLabel = false)
        val allowKeywordSave = isTrustedBrowser && isHtmlInput
        if (NEW_PASSWORD_KEYWORDS.any { clues.contains(it) }) return PasswordRole.NEW_PASSWORD to allowKeywordSave
        if (PASSWORD_KEYWORDS.any { clues.contains(it) }) return PasswordRole.PASSWORD to allowKeywordSave

        return PasswordRole.NONE to false
    }

    private fun classifyUsernameRole(node: AutofillNodeSnapshot, isTrustedBrowser: Boolean): UsernameRole {
        val hintsLower = node.autofillHints.map { it.lowercase(Locale.US) }
        if (hintsLower.any { it == "username" || it == "emailaddress" }) return UsernameRole.STRONG
        if (hintsLower.any { it == "phonenumber" || it == "phonenational" || it == "phone" }) return UsernameRole.WEAK

        if (node.htmlTag.equals("input", ignoreCase = true)) {
            val type = node.htmlAttributes["type"]?.lowercase(Locale.US).orEmpty()
            val auto = node.htmlAttributes["autocomplete"]?.lowercase(Locale.US).orEmpty()
            if (auto == "username" || auto == "email" || type == "email") return UsernameRole.STRONG
            if (auto == "tel" || type == "tel") return UsernameRole.WEAK
        }

        val inputClass = node.inputType and InputType.TYPE_MASK_CLASS
        val inputVariation = node.inputType and InputType.TYPE_MASK_VARIATION
        if (inputClass == InputType.TYPE_CLASS_TEXT && (
                inputVariation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                    inputVariation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
                )
        ) {
            return UsernameRole.STRONG
        }

        // 原生 App 禁用 precedingLabel 跨控件文本传播，仅可信浏览器无障碍虚拟节点允许回退读取前置标签
        val clues = collectTextClues(node, includePrecedingLabel = isTrustedBrowser)
        if (STRONG_USERNAME_KEYWORDS.any { clues.contains(it) }) return UsernameRole.STRONG
        if (WEAK_USERNAME_KEYWORDS.any { clues.contains(it) }) return UsernameRole.WEAK

        if (node.htmlTag.equals("input", ignoreCase = true)) {
            val type = node.htmlAttributes["type"]?.lowercase(Locale.US).orEmpty()
            if (type == "text" || type.isEmpty()) {
                val htmlNameId = "${node.htmlAttributes["name"].orEmpty()} ${node.htmlAttributes["id"].orEmpty()}"
                    .lowercase(Locale.US)
                if (STRONG_USERNAME_KEYWORDS.any { htmlNameId.contains(it) }) return UsernameRole.STRONG
                if (WEAK_USERNAME_KEYWORDS.any { htmlNameId.contains(it) }) return UsernameRole.WEAK
            }
        }

        return UsernameRole.NONE
    }

    private fun collectTextClues(node: AutofillNodeSnapshot, includePrecedingLabel: Boolean): String {
        return buildString {
            node.hint?.let { append(it).append(' ') }
            if (includePrecedingLabel) {
                node.precedingLabel?.let { append(it).append(' ') }
            }
            node.idEntry?.let { append(it).append(' ') }
            node.contentDescription?.let { append(it).append(' ') }
            node.htmlAttributes["name"]?.let { append(it).append(' ') }
            node.htmlAttributes["id"]?.let { append(it).append(' ') }
            node.htmlAttributes["placeholder"]?.let { append(it).append(' ') }
        }.lowercase(Locale.US)
    }
}

@RequiresApi(Build.VERSION_CODES.O)
object AssistStructureParser {

    fun parse(structure: AssistStructure, context: Context): ParsedAutofillForm {
        val nodes = mutableListOf<AutofillNodeSnapshot>()
        val staticTexts = mutableListOf<String>()
        val precedingLabelHolder = arrayOfNulls<String>(1)
        for (i in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode ?: continue
            collectNodes(root, nodes, staticTexts, precedingLabelHolder)
        }
        val callingPackage = structure.activityComponent?.packageName.orEmpty()
        val isTrustedBrowser = TrustedBrowserWhitelist.isTrustedBrowser(context, callingPackage)
        return AutofillStructureAnalyzer.analyze(
            nodes = nodes,
            callingPackageName = callingPackage,
            isTrustedBrowser = isTrustedBrowser,
            windowStaticTexts = staticTexts
        )
    }

    private fun collectNodes(
        node: AssistStructure.ViewNode,
        out: MutableList<AutofillNodeSnapshot>,
        staticTexts: MutableList<String>,
        precedingLabelHolder: Array<String?>
    ) {
        val htmlInfo = node.htmlInfo
        val attrs = linkedMapOf<String, String>()
        htmlInfo?.attributes?.forEach { pair ->
            val key = pair.first?.lowercase(Locale.US)
            val value = pair.second
            if (key != null && value != null) {
                attrs[key] = value
            }
        }
        val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            node.webScheme
        } else null

        val classNameStr = node.className?.toString()
        val isHtmlInput = htmlInfo?.tag.equals("input", ignoreCase = true)
        val isEditText = classNameStr?.contains("EditText", ignoreCase = true) == true ||
            classNameStr?.contains("AutoCompleteTextView", ignoreCase = true) == true
        val isEditableNode = node.autofillType == View.AUTOFILL_TYPE_TEXT || isHtmlInput || isEditText

        if (!isEditableNode && node.visibility == View.VISIBLE) {
            val staticText = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (!staticText.isNullOrEmpty() && staticText.length in 1..64 && node.childCount == 0) {
                staticTexts.add(staticText)
                if (staticText.length <= 32) {
                    precedingLabelHolder[0] = staticText
                }
            }
        }

        if (node.autofillId != null && (isEditableNode || !node.webDomain.isNullOrBlank())) {
            out.add(
                AutofillNodeSnapshot(
                    nodeIndex = out.size,
                    autofillId = node.autofillId,
                    autofillType = node.autofillType,
                    autofillHints = node.autofillHints?.toList().orEmpty(),
                    hint = node.hint,
                    idEntry = node.idEntry,
                    contentDescription = node.contentDescription?.toString(),
                    inputType = node.inputType,
                    imeOptions = 0,
                    maxLength = node.maxTextLength,
                    isFocused = node.isFocused,
                    htmlTag = htmlInfo?.tag,
                    htmlAttributes = attrs,
                    webDomain = node.webDomain,
                    webScheme = scheme,
                    textValue = node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
                        ?: node.text?.toString(),
                    className = classNameStr,
                    precedingLabel = if (isEditableNode) precedingLabelHolder[0] else null
                )
            )
            if (isEditableNode) {
                precedingLabelHolder[0] = null
            }
        }

        for (i in 0 until node.childCount) {
            node.getChildAt(i)?.let { collectNodes(it, out, staticTexts, precedingLabelHolder) }
        }
    }
}

