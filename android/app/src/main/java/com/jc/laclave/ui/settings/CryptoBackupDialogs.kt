package com.jc.laclave.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Check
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
import com.jc.laclave.core.crypto.BackupExportOptions
import com.jc.laclave.core.crypto.BackupTotpExportScope
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.LaClaveSmoothCheckboxRow
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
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
    showPasskeyOption: Boolean = true,
    groupAccent: Color? = null,
    onDismiss: () -> Unit,
    onExportConfirm: (String, BackupExportOptions) -> Unit,
    onImportConfirm: (String) -> Unit,
    onSmartImportUseDiscovered: () -> Unit,
    onSmartImportManualPick: () -> Unit,
    onSmartConvertParse: (String) -> Unit,
    onSmartConvertBack: () -> Unit,
    onSmartConvertCommit: () -> Unit,
    onSensitivePasswordVisibleChanged: (Boolean) -> Unit = {},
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
    var includeAutofill by remember(openSessionId, displayState.mode) { mutableStateOf(true) }
    var includePasskeys by remember(openSessionId, displayState.mode, showPasskeyOption) { mutableStateOf(showPasskeyOption) }
    var totpScope by remember(openSessionId, displayState.mode) { mutableStateOf(BackupTotpExportScope.ALL) }
    var smartText by remember(openSessionId) { mutableStateOf("") }

    val hasVisibleBackupPwd = state.isOpen &&
        ((showPwd && pwdInput.isNotEmpty()) || (showPwdConfirm && pwdConfirm.isNotEmpty()))
    LaunchedEffect(hasVisibleBackupPwd) {
        onSensitivePasswordVisibleChanged(hasVisibleBackupPwd)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSensitivePasswordVisibleChanged(false) }
    }

    val topOffset = when (displayState.mode) {
        CryptoDialogMode.SMART_CONVERT -> 0.10f
        CryptoDialogMode.SMART_CONVERT_CONFIRM -> 0.20f
        CryptoDialogMode.SMART_IMPORT -> 0.25f
        CryptoDialogMode.EXPORT -> 0.15f
        CryptoDialogMode.IMPORT -> 0.22f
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
        val smartConvertTint = groupAccent ?: adaptAccentColor(Color(0xFFFF8A65), isDark)
        val successTint = adaptAccentColor(Color(0xFF34C759), isDark)
        val warnTint = adaptAccentColor(Color(0xFFFF9500), isDark)
        val importTint = groupAccent ?: adaptAccentColor(Color(0xFFAF52DE), isDark)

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
                    val s = LocalAppStrings.current
                    Text(s.smartConvertTitle, fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = s.smartConvertSubtitle,
                        fontSize = dimens.textSm,
                        color = mutedText,
                        textAlign = TextAlign.Center
                    )
                }
                val s = LocalAppStrings.current
                LaClaveInputBox(
                    value = smartText,
                    onValueChange = { smartText = it },
                    placeholder = s.smartConvertPlaceholder,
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
                    ModalActionButton(s.cancel, cancelBg, primaryText, Modifier.weight(1f), enabled = state.isOpen, onClick = onDismiss)
                    ModalActionButton(s.smartConvertParseBtn, smartConvertTint, onAccent, Modifier.weight(1f), enabled = state.isOpen) {
                        if (smartText.isBlank()) onShowAlert(s.smartConvertEmptyToast)
                        else onSmartConvertParse(smartText)
                    }
                }
                }
            }

            CryptoDialogMode.SMART_CONVERT_CONFIRM -> {
                val s = LocalAppStrings.current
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
                    Text(s.smartConvertDoneTitle, fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = buildAnnotatedString {
                            append(s.smartConvertFoundPrefix())
                            withStyle(SpanStyle(color = successTint, fontWeight = LaClaveBoldWeight, fontSize = dimens.textLg)) {
                                append(displayState.parsedSmartNotes.size.toString())
                            }
                            append(s.smartConvertFoundSuffix(displayState.parsedSmartNotes.size))
                            if (displayState.smartMergedDuplicateCount > 0) {
                                withStyle(SpanStyle(color = warnTint, fontWeight = LaClaveBoldWeight)) {
                                    append(s.smartConvertMergedDuplicates(displayState.smartMergedDuplicateCount))
                                }
                            }
                            append(s.smartConvertTargetHint)
                        },
                        fontSize = dimens.textSm,
                        lineHeight = dimens.textSm * 1.5f,
                        color = mutedText,
                        textAlign = TextAlign.Center
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    ModalActionButton(s.smartConvertBackEdit, cancelBg, primaryText, Modifier.weight(1f), enabled = state.isOpen && !displayState.isProcessing, onClick = onSmartConvertBack)
                    ModalActionButton(s.smartConvertConfirmImport, successTint, onAccent, Modifier.weight(1f), enabled = state.isOpen && !displayState.isProcessing, onClick = onSmartConvertCommit)
                }
                }
            }

            CryptoDialogMode.SMART_IMPORT -> {
                val s = LocalAppStrings.current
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
                    Text(s.backupDiscoveredTitle, fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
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
                    ModalActionButton(s.backupUseDiscovered, importTint, onAccent, Modifier.fillMaxWidth(), enabled = state.isOpen, onClick = onSmartImportUseDiscovered)
                    ModalActionButton(s.backupManualPick, cancelBg, primaryText, Modifier.fillMaxWidth(), enabled = state.isOpen, onClick = onSmartImportManualPick)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 5.dp)
                            .jellyClickable(enabled = state.isOpen, onClick = onDismiss)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(s.cancel, fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedText)
                    }
                }
                }
            }

            CryptoDialogMode.EXPORT, CryptoDialogMode.IMPORT -> {
                val s = LocalAppStrings.current
                Column(modifier = Modifier.fillMaxWidth()) {
                val isExport = mode == CryptoDialogMode.EXPORT
                val accentColor = groupAccent ?: adaptAccentColor(if (isExport) Color(0xFF007AFF) else Color(0xFFAF52DE), isDark)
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
                    Text(if (isExport) s.backupExportTitle else s.backupImportTitle, fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
                    Spacer(Modifier.height(5.dp))
                    Text(if (isExport) s.backupExportSubtitle else s.backupImportSubtitle, fontSize = dimens.textSm, color = mutedText)
                }

                LaClaveInputBox(
                    value = pwdInput,
                    onValueChange = { pwdInput = it },
                    placeholder = if (isExport) s.backupExportKeyPlaceholder else s.backupImportKeyPlaceholder,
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
                        placeholder = s.backupConfirmKeyPlaceholder,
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
                            text = s.backupKeyMismatch,
                            fontSize = dimens.textXs,
                            color = if (isDark) MaterialTheme.colorScheme.error else Color(0xFFFF3B30),
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = s.backupCarryLabel,
                            fontSize = dimens.textSm,
                            fontWeight = LaClaveBoldWeight,
                            color = mutedText
                        )
                        if (showPasskeyOption) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    LaClaveSmoothCheckboxRow(
                                        label = s.backupCarryAutofill,
                                        checked = includeAutofill,
                                        accentColor = accentColor,
                                        onAccent = onAccent,
                                        primaryText = primaryText,
                                        mutedText = mutedText,
                                        enabled = state.isOpen && !displayState.isProcessing,
                                        onToggle = { includeAutofill = !includeAutofill },
                                        spacing = 7.dp
                                    )
                                    LaClaveSmoothCheckboxRow(
                                        label = s.backupCarryAllTotp,
                                        checked = totpScope == BackupTotpExportScope.ALL,
                                        accentColor = accentColor,
                                        onAccent = onAccent,
                                        primaryText = primaryText,
                                        mutedText = mutedText,
                                        enabled = state.isOpen && !displayState.isProcessing,
                                        onToggle = {
                                            totpScope = if (totpScope == BackupTotpExportScope.ALL) {
                                                BackupTotpExportScope.NONE
                                            } else {
                                                BackupTotpExportScope.ALL
                                            }
                                        },
                                        spacing = 7.dp
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    LaClaveSmoothCheckboxRow(
                                        label = s.backupCarryPasskeys,
                                        checked = includePasskeys,
                                        accentColor = accentColor,
                                        onAccent = onAccent,
                                        primaryText = primaryText,
                                        mutedText = mutedText,
                                        enabled = state.isOpen && !displayState.isProcessing,
                                        onToggle = { includePasskeys = !includePasskeys },
                                        spacing = 7.dp
                                    )
                                    LaClaveSmoothCheckboxRow(
                                        label = s.backupCarryBoundTotp,
                                        checked = totpScope == BackupTotpExportScope.BOUND_ONLY,
                                        accentColor = accentColor,
                                        onAccent = onAccent,
                                        primaryText = primaryText,
                                        mutedText = mutedText,
                                        enabled = state.isOpen && !displayState.isProcessing,
                                        onToggle = {
                                            totpScope = if (totpScope == BackupTotpExportScope.BOUND_ONLY) {
                                                BackupTotpExportScope.NONE
                                            } else {
                                                BackupTotpExportScope.BOUND_ONLY
                                            }
                                        },
                                        spacing = 7.dp
                                    )
                                }
                            }
                        } else {
                            LaClaveSmoothCheckboxRow(
                                label = s.backupCarryAutofill,
                                checked = includeAutofill,
                                accentColor = accentColor,
                                onAccent = onAccent,
                                primaryText = primaryText,
                                mutedText = mutedText,
                                enabled = state.isOpen && !displayState.isProcessing,
                                onToggle = { includeAutofill = !includeAutofill },
                                spacing = 7.dp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LaClaveSmoothCheckboxRow(
                                    label = s.backupCarryAllTotp,
                                    checked = totpScope == BackupTotpExportScope.ALL,
                                    accentColor = accentColor,
                                    onAccent = onAccent,
                                    primaryText = primaryText,
                                    mutedText = mutedText,
                                    enabled = state.isOpen && !displayState.isProcessing,
                                    onToggle = {
                                        totpScope = if (totpScope == BackupTotpExportScope.ALL) {
                                            BackupTotpExportScope.NONE
                                        } else {
                                            BackupTotpExportScope.ALL
                                        }
                                    },
                                    spacing = 7.dp
                                )
                                LaClaveSmoothCheckboxRow(
                                    label = s.backupCarryBoundTotp,
                                    checked = totpScope == BackupTotpExportScope.BOUND_ONLY,
                                    accentColor = accentColor,
                                    onAccent = onAccent,
                                    primaryText = primaryText,
                                    mutedText = mutedText,
                                    enabled = state.isOpen && !displayState.isProcessing,
                                    onToggle = {
                                        totpScope = if (totpScope == BackupTotpExportScope.BOUND_ONLY) {
                                            BackupTotpExportScope.NONE
                                        } else {
                                            BackupTotpExportScope.BOUND_ONLY
                                        }
                                    },
                                    spacing = 7.dp
                                )
                            }
                        }
                    }
                }

                if (displayState.isProcessing) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(s.backupDerivingStatus, fontSize = dimens.textSm, color = mutedText)
                    }
                }

                Spacer(Modifier.height(if (isExport) 20.dp else 25.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    ModalActionButton(s.cancel, cancelBg, primaryText, Modifier.weight(1f), enabled = state.isOpen && !displayState.isProcessing, onClick = onDismiss)
                    ModalActionButton(
                        label = if (displayState.isProcessing) s.backupProcessing else if (isExport) s.backupPackAction else s.backupDecryptAction,
                        bgColor = if (mismatch || displayState.isProcessing) cancelBg else accentColor,
                        textColor = if (mismatch || displayState.isProcessing) mutedText else onAccent,
                        modifier = Modifier.weight(1f),
                        enabled = state.isOpen && !displayState.isProcessing && !mismatch
                    ) {
                        if (pwdInput.isBlank()) {
                            onShowAlert(s.backupKeyEmptyToast)
                            return@ModalActionButton
                        }
                        if (isExport) {
                            if (pwdInput != pwdConfirm) onShowAlert(s.backupExportKeyMismatchToast)
                            else onExportConfirm(
                                pwdInput,
                                BackupExportOptions(
                                    includeAutofill = includeAutofill,
                                    totpScope = totpScope,
                                    includePasskeys = showPasskeyOption && includePasskeys
                                )
                            )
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
