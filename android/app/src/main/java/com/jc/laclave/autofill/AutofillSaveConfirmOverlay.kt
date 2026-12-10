package com.jc.laclave.autofill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.core.autofill.ParsedAutofillTarget
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor

@Composable
internal fun AutofillSaveConfirmOverlay(
    isDark: Boolean,
    target: ParsedAutofillTarget,
    callingAppLabel: String?,
    decision: AutofillSaveDecision,
    titleInput: String,
    accountInput: String,
    passwordLength: Int,
    showPassword: Boolean,
    passwordPreview: String,
    requiresManualPassword: Boolean = false,
    manualPasswordInput: String = "",
    isSubmitting: Boolean,
    visible: Boolean = true,
    onTitleChange: (String) -> Unit,
    onAccountChange: (String) -> Unit,
    onManualPasswordChange: (String) -> Unit = {},
    onToggleShowPassword: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val sheetBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val isUpdate = decision is AutofillSaveDecision.UpdateExisting
    val accentColor = parseHexColor(
        hex = when (decision) {
            is AutofillSaveDecision.UpdateExisting -> decision.existingNote.color
            is AutofillSaveDecision.CreateNew -> decision.suggestedColorHex
            is AutofillSaveDecision.AlreadyUpToDate -> decision.existingNote.color
        },
        isDark = isDark
    )
    val targetDisplay = when (target) {
        is ParsedAutofillTarget.App -> callingAppLabel ?: target.packageName
        is ParsedAutofillTarget.Web -> target.normalized.host
    }
    val isHttpInsecure = target is ParsedAutofillTarget.Web && target.normalized.isInsecureHttp

    AutofillAnimatedBottomSheet(
        visible = visible,
        scrimAlpha = 0.55f,
        onDismiss = onDismiss
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = sheetBg,
            shadowElevation = 20.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isUpdate) "更新已有账号密码" else "保存新账号至 La Clave",
                            fontSize = dimens.textLg,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isHttpInsecure) "$targetDisplay（HTTP 未自动绑定）" else "关联：$targetDisplay",
                            fontSize = dimens.textXs,
                            color = if (isHttpInsecure) adaptAccentColor(Color(0xFFFF9500), isDark) else mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7))
                            .jellyClickable(enabled = !isSubmitting, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = mutedColor,
                            modifier = Modifier.size(dimens.iconSm)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("账号标题", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                    LaClaveInputBox(
                        value = titleInput,
                        onValueChange = onTitleChange,
                        placeholder = "输入标题",
                        isDark = isDark,
                        minHeight = 44.dp,
                        cornerRadius = 14.dp
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("账号", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                    LaClaveInputBox(
                        value = accountInput,
                        onValueChange = onAccountChange,
                        placeholder = "账号 / 邮箱 / 手机号",
                        isDark = isDark,
                        minHeight = 44.dp,
                        cornerRadius = 14.dp
                    )
                }

                if (requiresManualPassword) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("密码", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                        LaClaveInputBox(
                            value = manualPasswordInput,
                            onValueChange = onManualPasswordChange,
                            placeholder = "仅识别到密文，请在此手动输入密码",
                            placeholderColor = adaptAccentColor(Color(0xFFFF9500), isDark),
                            placeholderFontSize = dimens.textSm,
                            isDark = isDark,
                            minHeight = 44.dp,
                            cornerRadius = 14.dp,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingReservedPadding = 44.dp,
                            trailingContent = {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(end = 10.dp)
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA))
                                        .jellyClickable(onClick = onToggleShowPassword),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showPassword) "隐藏密码" else "显示密码",
                                        tint = mutedColor,
                                        modifier = Modifier.size(dimens.iconSm)
                                    )
                                }
                            }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("密码", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (showPassword) passwordPreview else "•".repeat(passwordLength.coerceIn(6, 16)),
                                fontSize = dimens.textBase,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA))
                                .jellyClickable(onClick = onToggleShowPassword),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "隐藏密码" else "显示密码",
                                tint = mutedColor,
                                modifier = Modifier.size(dimens.iconSm)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7))
                            .jellyClickable(enabled = !isSubmitting, onClick = onDismiss)
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "暂不保存",
                            fontSize = dimens.textBase,
                            fontWeight = LaClaveBoldWeight,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.4f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accentColor)
                            .jellyClickable(enabled = !isSubmitting, onClick = onConfirm)
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isUpdate) "确认更新" else "确认保存",
                            fontSize = dimens.textBase,
                            fontWeight = LaClaveBoldWeight,
                            color = onAccentColor(isDark)
                        )
                    }
                }
            }
        }
    }
}

