package com.jc.laclave.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jc.laclave.data.parser.ThirdPartyVaultSource
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.ThirdPartyImportIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.ThirdPartyImportDialogState
import com.jc.laclave.ui.state.ThirdPartyImportDialogStep
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import kotlinx.coroutines.delay

private val ORDERED_VAULT_IMPORT_SOURCES = listOf(
    ThirdPartyVaultSource.AUTO,
    ThirdPartyVaultSource.CHROMIUM,
    ThirdPartyVaultSource.APPLE,
    ThirdPartyVaultSource.FIREFOX,
    ThirdPartyVaultSource.BITWARDEN,
    ThirdPartyVaultSource.ONEPASSWORD,
    ThirdPartyVaultSource.KEEPASS,
    ThirdPartyVaultSource.PROTON_PASS,
    ThirdPartyVaultSource.ENPASS,
    ThirdPartyVaultSource.LASTPASS,
    ThirdPartyVaultSource.DASHLANE,
    ThirdPartyVaultSource.NORDPASS,
    ThirdPartyVaultSource.KEEPER,
    ThirdPartyVaultSource.FIDO_CXF,
    ThirdPartyVaultSource.GENERIC_CSV
)

/**
 * 第三方密码本离线导入弹窗：
 * - 共享静止骨架（顶图标、标题、底栏）避免整窗频闪
 * - 支持来源选择 -> 干跑预演确认两步平滑过渡，预演态自动触发防截屏门控
 */
@Composable
fun ThirdPartyImportDialog(
    state: ThirdPartyImportDialogState,
    isDark: Boolean,
    groupAccent: Color? = null,
    onDismiss: () -> Unit,
    onPickFileForSource: (ThirdPartyVaultSource) -> Unit,
    onBackToPicker: () -> Unit,
    onConfirmImport: () -> Unit,
    onPreviewVisibleChanged: (Boolean) -> Unit = {}
) {
    var latchedState by remember { mutableStateOf(state) }
    if (state.isOpen) {
        latchedState = state
    }
    LaunchedEffect(state.isOpen) {
        if (!state.isOpen) {
            delay(240L)
            latchedState = ThirdPartyImportDialogState()
        }
    }
    val displayState = if (state.isOpen) state else latchedState
    val isPreview = displayState.step == ThirdPartyImportDialogStep.PREVIEW && displayState.previewResult != null

    val previewSensitiveVisible = state.isOpen && isPreview
    LaunchedEffect(previewSensitiveVisible) {
        onPreviewVisibleChanged(previewSensitiveVisible)
    }
    DisposableEffect(Unit) {
        onDispose { onPreviewVisibleChanged(false) }
    }

    LaClaveModalContainer(
        isDark = isDark,
        visible = state.isOpen,
        onDismiss = { if (state.isOpen && !displayState.isProcessing) onDismiss() },
        dismissOnBackdrop = false,
        dismissOnBackPress = !displayState.isProcessing,
        widthFraction = 0.86f,
        maxWidth = 344.dp,
        cornerRadius = 24.dp,
        topOffsetFraction = 0.10f,
        contentPadding = 24.dp,
        verticalPadding = 26.dp
    ) {
        val dimens = LocalLaClaveDimens.current
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val mutedText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
        val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA)
        val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
        val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val onAccent = onAccentColor(isDark)
        val accentTint = groupAccent ?: adaptAccentColor(Color(0xFF34C759), isDark)
        val warnTint = adaptAccentColor(Color(0xFFFF9500), isDark)
        val smoothEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }

        Column(modifier = Modifier.fillMaxWidth()) {
            // 静态顶部骨架：图标与主标题全程不动
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = ThirdPartyImportIcon,
                    contentDescription = null,
                    tint = accentTint,
                    modifier = Modifier.size(dimens.iconXl)
                )
                Spacer(Modifier.height(8.dp))
                val s = LocalAppStrings.current
                Text(
                    text = s.thirdPartyImportTitle,
                    fontSize = dimens.textXl,
                    fontWeight = LaClaveBoldWeight,
                    color = primaryText
                )
                Spacer(Modifier.height(4.dp))
                AnimatedContent(
                    targetState = isPreview,
                    transitionSpec = {
                        fadeIn(tween(220, easing = smoothEase)) togetherWith
                            fadeOut(tween(150, easing = smoothEase))
                    },
                    label = "tp_import_subtitle"
                ) { previewMode ->
                    val sub = if (previewMode) {
                        val detected = displayState.previewResult?.detectedSource
                        val label = when (detected) {
                            null -> ""
                            ThirdPartyVaultSource.AUTO -> s.importAutoDetectLabel
                            ThirdPartyVaultSource.APPLE -> s.importSourceApple
                            ThirdPartyVaultSource.GENERIC_CSV -> s.importSourceGenericCsv
                            else -> detected.displayName
                        }
                        s.thirdPartyDetectedSource(label)
                    } else {
                        s.thirdPartySelectSourceHint
                    }
                    Text(
                        text = sub,
                        fontSize = dimens.textSm,
                        color = mutedText,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // 中部主内容区：仅切换内部列表与预演摘要
            AnimatedContent(
                targetState = isPreview,
                transitionSpec = {
                    ((slideInHorizontally(tween(280, easing = smoothEase)) {
                        if (targetState) it / 8 else -it / 8
                    } + fadeIn(tween(240, easing = smoothEase))) togetherWith
                        (slideOutHorizontally(tween(220, easing = smoothEase)) {
                            if (targetState) -it / 8 else it / 8
                        } + fadeOut(tween(180, easing = smoothEase)))).using(
                        SizeTransform(clip = true) { _, _ -> tween(280, easing = smoothEase) }
                    )
                },
                label = "tp_import_stage_body"
            ) { previewMode ->
                if (!previewMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(388.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(slotBg)
                            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(ORDERED_VAULT_IMPORT_SOURCES, key = { it.name }) { source ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(11.dp))
                                        .jellyClickable(enabled = state.isOpen && !displayState.isProcessing) {
                                            onPickFileForSource(source)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp)
                                    ) {
                                        Text(
                                            text = when (source) {
                                                ThirdPartyVaultSource.AUTO -> LocalAppStrings.current.importAutoDetectLabel
                                                ThirdPartyVaultSource.APPLE -> LocalAppStrings.current.importSourceApple
                                                ThirdPartyVaultSource.GENERIC_CSV -> LocalAppStrings.current.importSourceGenericCsv
                                                else -> source.displayName
                                            },
                                            fontSize = dimens.textSm,
                                            fontWeight = LaClaveBoldWeight,
                                            color = primaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = source.fileExtensionsHint,
                                            fontSize = dimens.textXs,
                                            color = mutedText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = mutedText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (source == ThirdPartyVaultSource.AUTO) {
                                    HorizontalDivider(
                                        color = borderColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (displayState.isProcessing) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(LocalAppStrings.current.thirdPartyParsingStatus, fontSize = dimens.textXs, color = Color.White)
                                }
                            }
                        }
                    }
                } else {
                    val preview = displayState.previewResult
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (preview != null) {
                            // 干跑统计卡片：与来源列表等高，统计区与分割线固定置顶，下方账号预览支持独立滚动
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(342.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(slotBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 14.dp, vertical = 14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val s = LocalAppStrings.current
                                    PreviewMetric(s.thirdPartyMetricNew, s.thirdPartyCountUnit(preview.newCount), accentTint, mutedText)
                                    PreviewMetric(s.thirdPartyMetricTotp, s.thirdPartyCountUnit(preview.totpCount), primaryText, mutedText)
                                    PreviewMetric(s.thirdPartyMetricAutofill, s.thirdPartyCountUnit(preview.autofillUriCount), primaryText, mutedText)
                                }

                                val s = LocalAppStrings.current
                                val extras = buildList {
                                    if (preview.enrichedCount > 0) add(s.thirdPartyEnrichedSummary(preview.enrichedCount))
                                    if (preview.passkeyCount > 0) add(s.thirdPartyPasskeySummary(preview.passkeyCount))
                                    if (preview.duplicateCount > 0) add(s.thirdPartyDuplicateSummary(preview.duplicateCount))
                                    if (preview.skippedNonLoginCount > 0) add(s.thirdPartySkippedSummary(preview.skippedNonLoginCount))
                                }
                                if (extras.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = extras.joinToString(" · "),
                                        fontSize = dimens.textXs,
                                        color = mutedText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (preview.previewItems.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    HorizontalDivider(color = borderColor)
                                    LazyColumn(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        contentPadding = PaddingValues(top = 8.dp, bottom = 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        itemsIndexed(
                                            items = preview.previewItems,
                                            key = { idx, item -> "$idx|${item.title}|${item.account}" }
                                        ) { _, item ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                    Text(
                                                        text = item.title,
                                                        fontSize = dimens.textXs,
                                                        fontWeight = LaClaveBoldWeight,
                                                        color = primaryText,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (item.account.isNotEmpty()) {
                                                        Text(
                                                            text = item.account,
                                                            fontSize = dimens.textXs,
                                                            color = mutedText,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = buildString {
                                                        append(item.category)
                                                        if (item.hasTotp) append(" · 2FA")
                                                        if (item.hasPasskey && item.category != "Passkey") append(" · Passkey")
                                                    },
                                                    fontSize = dimens.textXs,
                                                    color = mutedText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.widthIn(max = 120.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 明文文件删除安全提醒
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(warnTint.copy(alpha = if (isDark) 0.16f else 0.10f))
                                .border(1.dp, warnTint.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = warnTint,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = LocalAppStrings.current.thirdPartyPlaintextReminder,
                                fontSize = dimens.textXs,
                                lineHeight = dimens.textXs * 1.45f,
                                color = primaryText
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 底部按钮区
            AnimatedContent(
                targetState = isPreview,
                transitionSpec = {
                    fadeIn(tween(200, easing = smoothEase)) togetherWith
                        fadeOut(tween(140, easing = smoothEase))
                },
                label = "tp_import_actions"
            ) { previewMode ->
                val s = LocalAppStrings.current
                if (!previewMode) {
                    ThirdPartyActionBtn(
                        label = s.cancel,
                        bgColor = cancelBg,
                        textColor = primaryText,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.isOpen && !displayState.isProcessing,
                        onClick = onDismiss
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ThirdPartyActionBtn(
                            label = s.back,
                            bgColor = cancelBg,
                            textColor = primaryText,
                            modifier = Modifier.weight(1f),
                            enabled = state.isOpen && !displayState.isProcessing,
                            onClick = onBackToPicker
                        )
                        ThirdPartyActionBtn(
                            label = if (displayState.isProcessing) s.thirdPartyImporting else s.thirdPartyConfirmMerge,
                            bgColor = accentTint,
                            textColor = onAccent,
                            modifier = Modifier.weight(1.35f),
                            enabled = state.isOpen && !displayState.isProcessing,
                            onClick = onConfirmImport
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewMetric(
    label: String,
    value: String,
    valueColor: Color,
    labelColor: Color
) {
    val dimens = LocalLaClaveDimens.current
    Column(horizontalAlignment = Alignment.Start) {
        Text(text = label, fontSize = dimens.textXs, color = labelColor)
        Spacer(Modifier.height(2.dp))
        Text(text = value, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight, color = valueColor)
    }
}

@Composable
private fun ThirdPartyActionBtn(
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
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = dimens.textBase,
            fontWeight = LaClaveBoldWeight,
            color = textColor,
            maxLines = 1
        )
    }
}
