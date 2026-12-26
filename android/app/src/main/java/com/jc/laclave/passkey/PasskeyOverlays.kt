package com.jc.laclave.passkey

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jc.laclave.autofill.AutofillAnimatedBottomSheet
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.passkey.ResolvedPasskeyOrigin
import com.jc.laclave.ui.components.PasskeyBadgeIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor

/**
 * Passkey 创建确认底部浮层：
 * - 复用 AutofillAnimatedBottomSheet 动效与 352dp 净宽布局，支持关联已有同域账号或独立保存
 * - 底部按钮栏外包 ExemptLargeOnlyFontScale，账号绑定采用垂直卡片列表免疫多语横向挤压
 */
@Composable
internal fun PasskeyCreateConfirmOverlay(
    isDark: Boolean,
    resolvedOrigin: ResolvedPasskeyOrigin,
    callingAppLabel: String?,
    userName: String,
    userDisplayName: String,
    candidateNotes: List<PassNoteDto>,
    selectedNoteId: Long?,
    isSubmitting: Boolean,
    visible: Boolean,
    onSelectNoteId: (Long?) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val s = LocalAppStrings.current
    val sheetBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA)
    val passkeyAccent = adaptAccentColor(Color(0xFF5856D6), isDark)
    val warnAccent = adaptAccentColor(Color(0xFFFF9500), isDark)
    val isNativeApp = resolvedOrigin is ResolvedPasskeyOrigin.NativeApp

    AutofillAnimatedBottomSheet(
        visible = visible,
        scrimAlpha = 0.55f,
        onDismiss = { if (!isSubmitting) onDismiss() }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .statusBarsPadding()
                .displayCutoutPadding()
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = PasskeyBadgeIcon,
                            contentDescription = null,
                            tint = passkeyAccent,
                            modifier = Modifier.size(dimens.iconBase)
                        )
                        Text(
                            text = s.passkeyCreateTitle,
                            fontSize = dimens.textLg,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = s.cancel,
                        tint = mutedColor,
                        modifier = Modifier
                            .size(dimens.iconBase)
                            .jellyClickable(enabled = !isSubmitting, onClick = onDismiss)
                    )
                }

                // 来源与账号信息卡（各动态字段独立单行 + Ellipsis，防止超长域名/包名溢出）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(slotBg)
                        .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isNativeApp) Icons.Rounded.Smartphone else Icons.Rounded.Public,
                            contentDescription = null,
                            tint = passkeyAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = resolvedOrigin.rpId,
                            fontSize = dimens.textBase,
                            fontWeight = LaClaveBoldWeight,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isNativeApp) {
                        val appDisplay = callingAppLabel?.takeIf { it.isNotBlank() }
                            ?.let { "$it · ${resolvedOrigin.packageName}" }
                            ?: resolvedOrigin.packageName
                        Text(
                            text = appDisplay,
                            fontSize = dimens.textXs,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val accountDisplay = userName.ifBlank { userDisplayName }
                    if (accountDisplay.isNotBlank()) {
                        Text(
                            text = "${s.passkeyUserLabel}: $accountDisplay",
                            fontSize = dimens.textSm,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isNativeApp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(warnAccent.copy(alpha = if (isDark) 0.14f else 0.10f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = warnAccent,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(16.dp)
                        )
                        Text(
                            text = s.passkeyNativeAppNotice,
                            fontSize = dimens.textXs,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = TextStyle(lineBreak = LineBreak.Paragraph),
                            lineHeight = dimens.textXs * 1.45f
                        )
                    }
                }

                if (candidateNotes.isNotEmpty()) {
                    Text(
                        text = s.passkeyBindSectionLabel,
                        fontSize = dimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = mutedColor
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 186.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(candidateNotes, key = { it.id }) { note ->
                            val isSelected = selectedNoteId == note.id
                            val noteAccent = parseHexColor(note.color, isDark = isDark)
                            PasskeySelectableRow(
                                title = note.title,
                                subtitle = note.account.ifBlank { note.category },
                                selected = isSelected,
                                accent = noteAccent,
                                isDark = isDark,
                                slotBg = slotBg,
                                borderColor = borderColor,
                                mutedColor = mutedColor,
                                enabled = !isSubmitting,
                                onClick = { onSelectNoteId(note.id) }
                            )
                        }
                        item(key = "standalone_option") {
                            PasskeySelectableRow(
                                title = s.passkeySaveStandalone,
                                subtitle = s.passkeySaveStandaloneDesc,
                                selected = selectedNoteId == null,
                                accent = passkeyAccent,
                                isDark = isDark,
                                slotBg = slotBg,
                                borderColor = borderColor,
                                mutedColor = mutedColor,
                                enabled = !isSubmitting,
                                onClick = { onSelectNoteId(null) }
                            )
                        }
                    }
                }
                }

                ExemptLargeOnlyFontScale {
                    val btnDimens = LocalLaClaveDimens.current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(cancelBg)
                                .jellyClickable(enabled = !isSubmitting, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = s.cancel,
                                fontSize = btnDimens.textBase,
                                fontWeight = LaClaveBoldWeight,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(passkeyAccent)
                                .jellyClickable(enabled = !isSubmitting, onClick = onConfirm),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = s.passkeyCreateAction,
                                fontSize = btnDimens.textBase,
                                fontWeight = LaClaveBoldWeight,
                                color = onAccentColor(isDark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Passkey 登录选择与跨来源二次确认底部浮层：
 * - 多凭证命中时展示清晰列表选择
 * - 原生 App 来源指纹与已存 originEnc 不一致（或三方导入首次原生 App 绑定）时展示显式风险警示
 */
@Composable
internal fun PasskeyPickerOverlay(
    isDark: Boolean,
    resolvedOrigin: ResolvedPasskeyOrigin,
    callingAppLabel: String?,
    candidates: List<PasskeyCredentialDto>,
    noteTitleById: Map<Long, String>,
    originMismatchWarning: Boolean,
    isSubmitting: Boolean,
    visible: Boolean,
    onSelectCredential: (PasskeyCredentialDto) -> Unit,
    onDismiss: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val s = LocalAppStrings.current
    val sheetBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA)
    val passkeyAccent = adaptAccentColor(Color(0xFF5856D6), isDark)
    val warnAccent = adaptAccentColor(Color(0xFFFF3B30), isDark)
    val isSingleConfirm = candidates.size == 1 && originMismatchWarning

    AutofillAnimatedBottomSheet(
        visible = visible,
        scrimAlpha = 0.55f,
        onDismiss = { if (!isSubmitting) onDismiss() }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .statusBarsPadding()
                .displayCutoutPadding()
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (originMismatchWarning) s.passkeyConfirmOriginTitle else s.passkeySignInTitle,
                            fontSize = dimens.textLg,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = if (resolvedOrigin is ResolvedPasskeyOrigin.NativeApp) {
                            callingAppLabel?.takeIf { it.isNotBlank() }
                                ?.let { "$it · ${resolvedOrigin.rpId}" }
                                ?: "${resolvedOrigin.packageName} · ${resolvedOrigin.rpId}"
                        } else {
                            resolvedOrigin.rpId
                        }
                        Text(
                            text = subtitle,
                            fontSize = dimens.textXs,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = s.cancel,
                        tint = mutedColor,
                        modifier = Modifier
                            .size(dimens.iconBase)
                            .jellyClickable(enabled = !isSubmitting, onClick = onDismiss)
                    )
                }

                if (originMismatchWarning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(warnAccent.copy(alpha = if (isDark) 0.16f else 0.10f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = warnAccent,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(16.dp)
                        )
                        Text(
                            text = s.passkeyOriginMismatchWarning,
                            fontSize = dimens.textXs,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = TextStyle(lineBreak = LineBreak.Paragraph),
                            lineHeight = dimens.textXs * 1.45f
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(candidates, key = { it.credentialId }) { pk ->
                        val linkedTitle = pk.entryId?.let { noteTitleById[it] }
                        val primaryLabel = pk.userName.ifBlank { pk.userDisplayName }.ifBlank { pk.rpName }
                        val secondaryLabel = linkedTitle?.let { "$it · ${pk.rpId}" } ?: pk.rpId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(slotBg)
                                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                                .jellyClickable(enabled = !isSubmitting) {
                                    onSelectCredential(pk)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(passkeyAccent.copy(alpha = if (isDark) 0.22f else 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = PasskeyBadgeIcon,
                                    contentDescription = null,
                                    tint = passkeyAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = primaryLabel,
                                    fontSize = dimens.textBase,
                                    fontWeight = LaClaveBoldWeight,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = secondaryLabel,
                                    fontSize = dimens.textXs,
                                    color = mutedColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                }

                if (isSingleConfirm) {
                    val onlyCred = candidates.first()
                    ExemptLargeOnlyFontScale {
                        val btnDimens = LocalLaClaveDimens.current
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(cancelBg)
                                    .jellyClickable(enabled = !isSubmitting, onClick = onDismiss),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = s.cancel,
                                    fontSize = btnDimens.textBase,
                                    fontWeight = LaClaveBoldWeight,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(warnAccent)
                                    .jellyClickable(enabled = !isSubmitting) {
                                        onSelectCredential(onlyCred)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = s.passkeyTrustAndSignInAction,
                                    fontSize = btnDimens.textBase,
                                    fontWeight = LaClaveBoldWeight,
                                    color = onAccentColor(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasskeySelectableRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    isDark: Boolean,
    slotBg: Color,
    borderColor: Color,
    mutedColor: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val bg = if (selected) accent.copy(alpha = if (isDark) 0.16f else 0.10f) else slotBg
    val border = if (selected) accent else borderColor
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .jellyClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = dimens.textSm,
                fontWeight = LaClaveBoldWeight,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontSize = dimens.textXs,
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) accent else Color.Transparent)
                .border(1.5.dp, if (selected) accent else mutedColor.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = onAccentColor(isDark),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}
