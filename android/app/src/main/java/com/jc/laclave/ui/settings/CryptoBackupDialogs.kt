package com.jc.laclave.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AssignmentReturned
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.state.CryptoDialogMode
import com.jc.laclave.ui.state.CryptoDialogState
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor

@Composable
fun CryptoBackupDialogs(
    state: CryptoDialogState,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onExportConfirm: (String) -> Unit,
    onImportConfirm: (String) -> Unit,
    onSmartImportUseDiscovered: () -> Unit,
    onSmartImportManualPick: () -> Unit,
    onSmartConvertParse: (String) -> Unit,
    onSmartConvertBack: () -> Unit,
    onSmartConvertCommit: () -> Unit,
    onShowAlert: (String) -> Unit
) {
    var latchedState by remember { mutableStateOf(state) }
    if (state.isOpen) {
        latchedState = state
    }
    val displayState = if (state.isOpen) state else latchedState
    var openSessionId by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.isOpen) {
        if (state.isOpen) openSessionId++
    }

    var pwdInput by remember(openSessionId, displayState.mode) { mutableStateOf("") }
    var pwdConfirm by remember(openSessionId, displayState.mode) { mutableStateOf("") }
    var showPwd by remember(openSessionId, displayState.mode) { mutableStateOf(false) }
    var showPwdConfirm by remember(openSessionId, displayState.mode) { mutableStateOf(false) }
    var smartText by remember(openSessionId) { mutableStateOf("") }

    val topOffset = when (displayState.mode) {
        CryptoDialogMode.SMART_CONVERT -> 0.10f
        CryptoDialogMode.SMART_CONVERT_CONFIRM -> 0.20f
        CryptoDialogMode.SMART_IMPORT -> 0.25f
        CryptoDialogMode.EXPORT, CryptoDialogMode.IMPORT -> 0.22f
    }

    LaClaveModalContainer(
        isDark = isDark,
        visible = state.isOpen,
        onDismiss = { if (state.isOpen && !displayState.isProcessing) onDismiss() },
        dismissOnBackdrop = false,
        dismissOnBackPress = !displayState.isProcessing,
        widthFraction = 0.85f,
        maxWidth = 340.dp,
        cornerRadius = 24.dp,
        topOffsetFraction = topOffset,
        contentPadding = 25.dp,
        verticalPadding = 30.dp
    ) {
        val dimens = LocalLaClaveDimens.current
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val mutedText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
        val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA)
        val onAccent = onAccentColor(isDark)
        val smartConvertTint = adaptAccentColor(Color(0xFFFF8A65), isDark)
        val successTint = adaptAccentColor(Color(0xFF34C759), isDark)
        val warnTint = adaptAccentColor(Color(0xFFFF9500), isDark)
        val importTint = adaptAccentColor(Color(0xFFAF52DE), isDark)

        AnimatedContent(
            targetState = displayState.mode,
            transitionSpec = {
                (fadeIn(tween(durationMillis = 200, delayMillis = 50)) togetherWith
                    fadeOut(tween(durationMillis = 120))).using(
                    SizeTransform(clip = true) { _, _ ->
                        tween(durationMillis = 320, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
                    }
                )
            },
            label = "crypto_dialog_mode"
        ) { mode ->
        when (mode) {
            CryptoDialogMode.SMART_CONVERT -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AssignmentReturned,
                        contentDescription = null,
                        tint = smartConvertTint,
                        modifier = Modifier.size(dimens.iconXl)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("智能转换导入", fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
                    Spacer(Modifier.height(5.dp))
                    Text("支持段落式导入 (标题/账号/密码/备注)", fontSize = dimens.textSm, color = mutedText)
                }
                LaClaveInputBox(
                    value = smartText,
                    onValueChange = { smartText = it },
                    placeholder = "标题1\n(账号:)xxx\n(密码:)xxx\n(附加信息们)\n\n标题2\n...\n(段落间需空行，仅支持追加导入)",
                    isDark = isDark,
                    singleLine = false,
                    autoFocus = state.isOpen,
                    minHeight = 160.dp,
                    maxHeight = 230.dp,
                    internalScroll = true,
                    cornerRadius = 16.dp,
                    fontSize = dimens.textSm,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    ModalActionButton("取消", cancelBg, primaryText, Modifier.weight(1f), enabled = state.isOpen, onClick = onDismiss)
                    ModalActionButton("识别解析", smartConvertTint, onAccent, Modifier.weight(1f), enabled = state.isOpen) {
                        if (smartText.isBlank()) onShowAlert("输入不能为空")
                        else onSmartConvertParse(smartText)
                    }
                }
                }
            }

            CryptoDialogMode.SMART_CONVERT_CONFIRM -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 25.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = successTint,
                        modifier = Modifier.size(dimens.iconXl)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("识别完成", fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = buildAnnotatedString {
                            append("成功解析出 ")
                            withStyle(SpanStyle(color = successTint, fontWeight = LaClaveBoldWeight, fontSize = dimens.textLg)) {
                                append(displayState.parsedSmartNotes.size.toString())
                            }
                            append(" 条账号记录\n")
                            if (displayState.smartMergedDuplicateCount > 0) {
                                withStyle(SpanStyle(color = warnTint, fontWeight = LaClaveBoldWeight)) {
                                    append("已自动合并 ${displayState.smartMergedDuplicateCount} 条完全相同的重复记录\n")
                                }
                            }
                            append("即将存入「未分类」组 (随机分配颜色)")
                        },
                        fontSize = dimens.textSm,
                        lineHeight = dimens.textSm * 1.5f,
                        color = mutedText,
                        textAlign = TextAlign.Center
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    ModalActionButton("返回修改", cancelBg, primaryText, Modifier.weight(1f), enabled = state.isOpen, onClick = onSmartConvertBack)
                    ModalActionButton("确认导入", successTint, onAccent, Modifier.weight(1f), enabled = state.isOpen, onClick = onSmartConvertCommit)
                }
                }
            }

            CryptoDialogMode.SMART_IMPORT -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 25.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ManageSearch,
                        contentDescription = null,
                        tint = importTint,
                        modifier = Modifier.size(dimens.iconXl)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("发现最新备份", fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = displayState.discoveredFileName,
                        fontSize = dimens.textSm,
                        color = mutedText,
                        textAlign = TextAlign.Center
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ModalActionButton("使用此备份恢复", importTint, onAccent, Modifier.fillMaxWidth(), enabled = state.isOpen, onClick = onSmartImportUseDiscovered)
                    ModalActionButton("手动选择文件", cancelBg, primaryText, Modifier.fillMaxWidth(), enabled = state.isOpen, onClick = onSmartImportManualPick)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 5.dp)
                            .jellyClickable(enabled = state.isOpen, onClick = onDismiss)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedText)
                    }
                }
                }
            }

            CryptoDialogMode.EXPORT, CryptoDialogMode.IMPORT -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                val isExport = mode == CryptoDialogMode.EXPORT
                val accentColor = adaptAccentColor(if (isExport) Color(0xFF007AFF) else Color(0xFFAF52DE), isDark)
                val mismatch = isExport && pwdConfirm.isNotEmpty() && pwdInput != pwdConfirm

                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (isExport) Icons.Rounded.EnhancedEncryption else Icons.Rounded.Key,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(dimens.iconXl)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(if (isExport) "安全加密导出" else "解密恢复", fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
                    Spacer(Modifier.height(5.dp))
                    Text(if (isExport) "设置导出密钥" else "请输入此文件的解密密钥", fontSize = dimens.textSm, color = mutedText)
                }

                LaClaveInputBox(
                    value = pwdInput,
                    onValueChange = { pwdInput = it },
                    placeholder = if (isExport) "设置导出密钥..." else "输入密钥...",
                    isDark = isDark,
                    enabled = state.isOpen && !displayState.isProcessing,
                    autoFocus = state.isOpen,
                    minHeight = 54.dp,
                    cornerRadius = 16.dp,
                    fontSize = dimens.textLg,
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingReservedPadding = 36.dp,
                    trailingContent = {
                        Icon(
                            imageVector = if (showPwd) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = mutedText,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 15.dp)
                                .size(dimens.iconBase)
                                .jellyClickable { showPwd = !showPwd }
                        )
                    }
                )

                if (isExport) {
                    Spacer(Modifier.height(15.dp))
                    LaClaveInputBox(
                        value = pwdConfirm,
                        onValueChange = { pwdConfirm = it },
                        placeholder = "再次确认密钥...",
                        isDark = isDark,
                        enabled = state.isOpen && !displayState.isProcessing,
                        isError = mismatch,
                        minHeight = 54.dp,
                        cornerRadius = 16.dp,
                        fontSize = dimens.textLg,
                        visualTransformation = if (showPwdConfirm) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingReservedPadding = 36.dp,
                        trailingContent = {
                            Icon(
                                imageVector = if (showPwdConfirm) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null,
                                tint = mutedText,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 15.dp)
                                    .size(dimens.iconBase)
                                    .jellyClickable { showPwdConfirm = !showPwdConfirm }
                            )
                        }
                    )
                    if (mismatch) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "两次输入的密钥不一致",
                            fontSize = dimens.textXs,
                            color = if (isDark) MaterialTheme.colorScheme.error else Color(0xFFFF3B30),
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }

                if (displayState.isProcessing) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在执行密码学派生...", fontSize = dimens.textSm, color = mutedText)
                    }
                }

                Spacer(Modifier.height(if (isExport) 20.dp else 25.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    ModalActionButton("取消", cancelBg, primaryText, Modifier.weight(1f), enabled = state.isOpen && !displayState.isProcessing, onClick = onDismiss)
                    ModalActionButton(
                        label = if (displayState.isProcessing) "处理中..." else if (isExport) "打包" else "解密",
                        bgColor = if (mismatch || displayState.isProcessing) cancelBg else accentColor,
                        textColor = if (mismatch || displayState.isProcessing) mutedText else onAccent,
                        modifier = Modifier.weight(1f),
                        enabled = state.isOpen && !displayState.isProcessing && !mismatch
                    ) {
                        if (pwdInput.isBlank()) {
                            onShowAlert("密钥不能为空")
                            return@ModalActionButton
                        }
                        if (isExport) {
                            if (pwdInput != pwdConfirm) onShowAlert("两次输入的导出密钥不一致")
                            else onExportConfirm(pwdInput)
                        } else {
                            onImportConfirm(pwdInput)
                        }
                    }
                }
                }
            }
        }
        }
    }
}

@Composable
private fun ModalActionButton(
    label: String,
    bgColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.6f)
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .jellyClickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = dimens.textBase,
            fontWeight = LaClaveBoldWeight,
            color = textColor
        )
    }
}
