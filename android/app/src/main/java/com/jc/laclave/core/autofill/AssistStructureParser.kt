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
    val isStandaloneShortNumericPin: Boolean = false
) {
    val hasFillableFields: Boolean
        get() = usernameNodeIndex != null || passwordNodeIndex != null || newPasswordNodeIndex != null
}

/**
 * 4 层启发式表单解析引擎（标准 Hints / HTML 属性 / 原生 InputType / 中英文文本线索）
 */
object AutofillStructureAnalyzer {

    private val SEARCH_KEYWORDS = listOf(
        "search", "query", "keyword", "搜索", "查找", "检索", "搜一搜"
    )
    private val OTP_KEYWORDS = listOf(
        "otp", "totp", "2fa", "mfa", "captcha", "smscode", "verifycode", "vcode", "authcode",
        "验证码", "动态码", "校验码", "短信码", "图形码"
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
        isTrustedBrowser: Boolean
    ): ParsedAutofillForm {
        // 严禁对 La Clave 自身页面弹出自动填充或自动保存提示
        if (callingPackageName.trim().equals("com.jc.laclave", ignoreCase = true)) {
            return ParsedAutofillForm(target = null, isTrustedBrowser = isTrustedBrowser)
        }

        val target = resolveTarget(nodes, callingPackageName, isTrustedBrowser)
        if (target == null) {
            return ParsedAutofillForm(target = null, isTrustedBrowser = isTrustedBrowser)
        }

        var passwordIdx: Int? = null
        var passwordStrong = false
        var newPasswordIdx: Int? = null
        var newPasswordStrong = false
        var strongUsernameIdx: Int? = null
        var weakUsernameIdx: Int? = null
        val editableNonPasswordIndices = mutableListOf<Int>()

        for (node in nodes) {
            val isHtmlInput = node.htmlTag.equals("input", ignoreCase = true)
            val isTextArea = node.htmlTag.equals("textarea", ignoreCase = true)
            val isMultiLine = (node.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
            if (isTextArea || (!isHtmlInput && isMultiLine)) continue

            val isEditClass = node.className?.contains("EditText", ignoreCase = true) == true ||
                node.className?.contains("AutoCompleteTextView", ignoreCase = true) == true
            val isEditableCandidate = node.autofillType == 1 || isHtmlInput || (isEditClass && node.autofillType != 0)
            if (!isEditableCandidate) continue

            if (isExcludedSearchOrOtp(node)) continue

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
            isStandaloneShortNumericPin = isStandalonePin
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

    private fun isExcludedSearchOrOtp(node: AutofillNodeSnapshot): Boolean {
        val imeAction = node.imeOptions and EditorInfo.IME_MASK_ACTION
        if (imeAction == EditorInfo.IME_ACTION_SEARCH) return true

        val htmlType = node.htmlAttributes["type"]?.lowercase(Locale.US).orEmpty()
        val htmlRole = node.htmlAttributes["role"]?.lowercase(Locale.US).orEmpty()
        val htmlAuto = node.htmlAttributes["autocomplete"]?.lowercase(Locale.US).orEmpty()
        if (htmlType == "search" || htmlRole == "searchbox") return true
        if (htmlAuto.contains("one-time-code")) return true

        if (node.autofillHints.any { h ->
                val hl = h.lowercase(Locale.US)
                hl.contains("otp") || hl.contains("onetimecode")
            }
        ) return true

        val clues = collectTextClues(node, includePrecedingLabel = false)
        if (SEARCH_KEYWORDS.any { clues.contains(it) } && htmlType != "password") return true
        if (OTP_KEYWORDS.any { clues.contains(it) }) return true

        val inputClass = node.inputType and InputType.TYPE_MASK_CLASS
        val inputVariation = node.inputType and InputType.TYPE_MASK_VARIATION
        val isNumericNonPassword = inputClass == InputType.TYPE_CLASS_NUMBER &&
            inputVariation != InputType.TYPE_NUMBER_VARIATION_PASSWORD
        if (isNumericNonPassword && node.maxLength in 4..8) {
            val hasAccountHint = node.autofillHints.any {
                it.equals("username", ignoreCase = true) ||
                    it.equals("phoneNumber", ignoreCase = true) ||
                    it.equals("emailAddress", ignoreCase = true)
            }
            if (!hasAccountHint) return true
        }

        return false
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
        val precedingLabelHolder = arrayOfNulls<String>(1)
        for (i in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode ?: continue
            collectNodes(root, nodes, precedingLabelHolder)
        }
        val callingPackage = structure.activityComponent?.packageName.orEmpty()
        val isTrustedBrowser = TrustedBrowserWhitelist.isTrustedBrowser(context, callingPackage)
        return AutofillStructureAnalyzer.analyze(
            nodes = nodes,
            callingPackageName = callingPackage,
            isTrustedBrowser = isTrustedBrowser
        )
    }

    private fun collectNodes(
        node: AssistStructure.ViewNode,
        out: MutableList<AutofillNodeSnapshot>,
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

        if (!isEditableNode) {
            val staticText = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (!staticText.isNullOrEmpty() && staticText.length in 1..32 && node.childCount == 0) {
                precedingLabelHolder[0] = staticText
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
            node.getChildAt(i)?.let { collectNodes(it, out, precedingLabelHolder) }
        }
    }
}

