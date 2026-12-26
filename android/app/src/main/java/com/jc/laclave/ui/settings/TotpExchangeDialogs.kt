package com.jc.laclave.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.jc.laclave.core.totp.TotpImportSource
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.LaClaveSegmentedControl
import com.jc.laclave.ui.components.LaClaveSmoothCheckboxRow
import com.jc.laclave.ui.components.TotpBadgeIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.editor.TotpRawQrCameraView
import com.jc.laclave.ui.editor.buildG2CornerBracketsPath
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.TotpExchangeDialogMode
import com.jc.laclave.ui.state.TotpExchangeDialogState
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor

private val ORDERED_IMPORT_SOURCES = listOf(
    TotpImportSource.AUTO,
    TotpImportSource.LACLAVE,
    TotpImportSource.TWOFAS,
    TotpImportSource.GOOGLE_AUTH,
    TotpImportSource.STRATUM,
    TotpImportSource.AEGIS,
    TotpImportSource.BITWARDEN,
    TotpImportSource.LASTPASS,
    TotpImportSource.ONEPASSWORD,
    TotpImportSource.PROTON,
    TotpImportSource.ENTE_AUTH,
    TotpImportSource.ANDOTP,
    TotpImportSource.RAIVO,
    TotpImportSource.GENERIC_OTPAUTH
)

@Composable
fun TotpExchangeDialogs(
    state: TotpExchangeDialogState,
    isDark: Boolean,
    isAuthPassed: Boolean = true,
    groupAccent: Color? = null,
    onDismiss: () -> Unit,
    onExportConfirm: (isEncrypted: Boolean, password: String) -> Unit,
    onPickFileForSource: (TotpImportSource) -> Unit,
    onPickGoogleQrImage: () -> Unit = {},
    onGoogleQrScanned: (String) -> Unit = {},
    onBeforeCameraPermission: () -> Unit = {},
    onAfterCameraPermission: () -> Unit = {},
    onOpenPasteImport: () -> Unit,
    onBackToPicker: () -> Unit,
    onPasteImportConfirm: (String) -> Unit,
    onSubmitImportPassword: (String) -> Unit,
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

    var exportModeIndex by remember(openSessionId) { mutableIntStateOf(0) }
    var pwdInput by remember(openSessionId, displayState.mode, exportModeIndex) { mutableStateOf("") }
    var pwdConfirm by remember(openSessionId, displayState.mode, exportModeIndex) { mutableStateOf("") }
    var showPwd by remember(openSessionId, displayState.mode) { mutableStateOf(false) }
    var showPwdConfirm by remember(openSessionId, displayState.mode) { mutableStateOf(false) }
    var plainRiskAck by remember(openSessionId, exportModeIndex) { mutableStateOf(false) }
    var pasteText by remember(openSessionId) { mutableStateOf("") }

    val hasVisibleTotpDialogSecret = state.isOpen &&
        ((showPwd && pwdInput.isNotEmpty()) ||
            (showPwdConfirm && pwdConfirm.isNotEmpty()) ||
            (displayState.mode == TotpExchangeDialogMode.IMPORT_PASTE && pasteText.isNotBlank()))
    LaunchedEffect(hasVisibleTotpDialogSecret) {
        onSensitivePasswordVisibleChanged(hasVisibleTotpDialogSecret)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSensitivePasswordVisibleChanged(false) }
    }

    val topOffset = when (displayState.mode) {
        TotpExchangeDialogMode.IMPORT_PICKER -> 0.14f
        TotpExchangeDialogMode.IMPORT_GOOGLE_QR -> 0.14f
        TotpExchangeDialogMode.IMPORT_PASTE -> 0.14f
        TotpExchangeDialogMode.EXPORT -> if (exportModeIndex == 0) 0.16f else 0.18f
        TotpExchangeDialogMode.IMPORT_PASSWORD -> 0.24f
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
        val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
        val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val onAccent = onAccentColor(isDark)
        val exportTint = groupAccent ?: adaptAccentColor(Color(0xFF4DD0E1), isDark)
        val importTint = groupAccent ?: adaptAccentColor(Color(0xFF4DB6AC), isDark)
        val warnTint = adaptAccentColor(Color(0xFFFF9500), isDark)
        val dangerTint = adaptAccentColor(Color(0xFFFF3B30), isDark)

        val smoothEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
        val outerMode = if (displayState.mode == TotpExchangeDialogMode.IMPORT_GOOGLE_QR) {
            TotpExchangeDialogMode.IMPORT_PICKER
        } else {
            displayState.mode
        }

        AnimatedContent(
            targetState = outerMode,
            transitionSpec = {
                (fadeIn(tween(durationMillis = 200, delayMillis = 50)) togetherWith
                    fadeOut(tween(durationMillis = 120))).using(
                    SizeTransform(clip = true) { _, _ ->
                        tween(durationMillis = 320, easing = smoothEase)
                    }
                )
            },
            label = "totp_exchange_dialog_mode"
        ) { mode ->
            when (mode) {
                TotpExchangeDialogMode.EXPORT -> {
                    val isEncrypted = exportModeIndex == 0
                    val activeTint = if (isEncrypted) exportTint else warnTint
                    val mismatch = isEncrypted && pwdConfirm.isNotEmpty() && pwdInput != pwdConfirm

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = TotpBadgeIcon,
                                contentDescription = null,
                                tint = activeTint,
                                modifier = Modifier.size(dimens.iconXl)
                            )
                            Spacer(Modifier.height(10.dp))
                            val s = LocalAppStrings.current
                            Text(
                                text = s.totpExportTitle,
                                fontSize = dimens.textXl,
                                fontWeight = LaClaveBoldWeight,
                                color = primaryText
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = s.totpExportCount(displayState.exportableCount),
                                fontSize = dimens.textSm,
                                color = mutedText
                            )
                        }

                        val s = LocalAppStrings.current
                        ExemptLargeOnlyFontScale {
                            val exemptDimens = LocalLaClaveDimens.current
                            LaClaveSegmentedControl(
                                options = listOf(s.totpExportEncryptedTab, s.totpExportPlainTab),
                                selectedIndex = exportModeIndex,
                                activeTextColor = if (isEncrypted) exportTint else warnTint,
                                isDark = isDark,
                                onSelect = { idx ->
                                    if (!displayState.isProcessing) {
                                        exportModeIndex = idx
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                height = 33.dp,
                                cornerRadius = 10.dp,
                                innerPadding = 3.dp,
                                fontSize = exemptDimens.textSm
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        if (isEncrypted) {
                            LaClaveInputBox(
                                value = pwdInput,
                                onValueChange = { pwdInput = it },
                                placeholder = s.totpExportKeyPlaceholder,
                                isDark = isDark,
                                enabled = state.isOpen && !displayState.isProcessing,
                                autoFocus = state.isOpen,
                                minHeight = 52.dp,
                                cornerRadius = 16.dp,
                                fontSize = dimens.textBase,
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
                            Spacer(Modifier.height(12.dp))
                            LaClaveInputBox(
                                value = pwdConfirm,
                                onValueChange = { pwdConfirm = it },
                                placeholder = s.totpExportConfirmPlaceholder,
                                isDark = isDark,
                                enabled = state.isOpen && !displayState.isProcessing,
                                isError = mismatch,
                                minHeight = 52.dp,
                                cornerRadius = 16.dp,
                                fontSize = dimens.textBase,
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
                                    color = dangerTint,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(warnTint.copy(alpha = if (isDark) 0.16f else 0.10f))
                                    .border(1.dp, warnTint.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = warnTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = s.totpExportPlainWarnTitle,
                                        fontSize = dimens.textSm,
                                        fontWeight = LaClaveBoldWeight,
                                        color = warnTint
                                    )
                                }
                                Text(
                                    text = s.totpExportPlainWarnBody,
                                    fontSize = dimens.textXs,
                                    lineHeight = dimens.textXs * 1.45f,
                                    color = primaryText.copy(alpha = 0.85f)
                                )
                            }

                            Spacer(Modifier.height(12.dp))

                            val ackBorderColor by animateColorAsState(
                                targetValue = if (plainRiskAck) warnTint.copy(alpha = 0.55f) else borderColor,
                                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                label = "totp_export_ack_border"
                            )
                            LaClaveSmoothCheckboxRow(
                                label = s.plaintextRiskAck,
                                checked = plainRiskAck,
                                accentColor = warnTint,
                                onAccent = onAccent,
                                primaryText = primaryText,
                                mutedText = mutedText,
                                enabled = state.isOpen && !displayState.isProcessing,
                                onToggle = { plainRiskAck = !plainRiskAck },
                                spacing = 10.dp,
                                trailingRequiredMark = "✱",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(slotBg)
                                    .border(1.dp, ackBorderColor, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }

                        if (displayState.isProcessing) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(s.totpExportGeneratingStatus, fontSize = dimens.textSm, color = mutedText)
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        val canConfirm = if (isEncrypted) {
                            !displayState.isProcessing && !mismatch
                        } else {
                            !displayState.isProcessing && plainRiskAck
                        }
                        val confirmBtnBg by animateColorAsState(
                            targetValue = if (canConfirm) activeTint else cancelBg,
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                            label = "totp_export_confirm_bg"
                        )
                        val confirmBtnText by animateColorAsState(
                            targetValue = if (canConfirm) onAccent else mutedText,
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                            label = "totp_export_confirm_text"
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                            TotpModalActionButton(
                                label = s.cancel,
                                bgColor = cancelBg,
                                textColor = primaryText,
                                modifier = Modifier.weight(1f),
                                enabled = state.isOpen && !displayState.isProcessing,
                                onClick = onDismiss
                            )
                            TotpModalActionButton(
                                label = when {
                                    displayState.isProcessing -> s.openExportProcessing
                                    isEncrypted -> s.totpExportEncryptedTab
                                    else -> s.totpExportPlainAction
                                },
                                bgColor = confirmBtnBg,
                                textColor = confirmBtnText,
                                modifier = Modifier.weight(1f),
                                enabled = state.isOpen && canConfirm
                            ) {
                                if (isEncrypted) {
                                    when {
                                        pwdInput.isBlank() -> onShowAlert(s.totpExportKeyEmptyToast)
                                        pwdInput != pwdConfirm -> onShowAlert(s.backupExportKeyMismatchToast)
                                        else -> onExportConfirm(true, pwdInput)
                                    }
                                } else {
                                    onExportConfirm(false, "")
                                }
                            }
                        }
                    }
                }

                TotpExchangeDialogMode.IMPORT_PICKER,
                TotpExchangeDialogMode.IMPORT_GOOGLE_QR -> {
                    val isGoogleQr = displayState.mode == TotpExchangeDialogMode.IMPORT_GOOGLE_QR
                    val context = LocalContext.current
                    var hasCameraPermission by remember(openSessionId) {
                        mutableStateOf(
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                        )
                    }
                    var autoRequestedPermission by remember(openSessionId) { mutableStateOf(false) }
                    val permissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        onAfterCameraPermission()
                        hasCameraPermission = granted
                    }
                    val requestCameraPermission = {
                        onBeforeCameraPermission()
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }

                    LaunchedEffect(state.isOpen, isGoogleQr) {
                        if (state.isOpen && isGoogleQr) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            hasCameraPermission = granted
                            if (!granted && !autoRequestedPermission) {
                                autoRequestedPermission = true
                                requestCameraPermission()
                            }
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = TotpBadgeIcon,
                                contentDescription = null,
                                tint = importTint,
                                modifier = Modifier.size(dimens.iconXl)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = LocalAppStrings.current.totpImportTitle,
                                fontSize = dimens.textXl,
                                fontWeight = LaClaveBoldWeight,
                                color = primaryText
                            )
                            Spacer(Modifier.height(4.dp))
                            AnimatedContent(
                                targetState = isGoogleQr,
                                transitionSpec = {
                                    fadeIn(tween(durationMillis = 220, easing = smoothEase)) togetherWith
                                        fadeOut(tween(durationMillis = 150, easing = smoothEase))
                                },
                                label = "totp_import_subtitle"
                            ) { googleMode ->
                                Text(
                                    text = if (googleMode) LocalAppStrings.current.totpImportGoogleSubtitle else LocalAppStrings.current.totpImportSelectSubtitle,
                                    fontSize = dimens.textSm,
                                    color = mutedText,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(slotBg)
                                .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = isGoogleQr,
                                transitionSpec = {
                                    (slideInHorizontally(tween(durationMillis = 280, easing = smoothEase)) {
                                        if (targetState) it / 8 else -it / 8
                                    } + fadeIn(tween(durationMillis = 240, easing = smoothEase))) togetherWith
                                        (slideOutHorizontally(tween(durationMillis = 220, easing = smoothEase)) {
                                            if (targetState) -it / 8 else it / 8
                                        } + fadeOut(tween(durationMillis = 180, easing = smoothEase)))
                                },
                                modifier = Modifier.fillMaxSize(),
                                label = "totp_import_stage_body"
                            ) { googleMode ->
                                if (!googleMode) {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        items(ORDERED_IMPORT_SOURCES, key = { it.name }) { source ->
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
                                                            TotpImportSource.AUTO -> LocalAppStrings.current.importAutoDetectLabel
                                                            TotpImportSource.GENERIC_OTPAUTH -> LocalAppStrings.current.totpSourceGenericOtpAuth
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
                                            if (source == TotpImportSource.AUTO) {
                                                HorizontalDivider(
                                                    color = borderColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    val cornerBreath by rememberInfiniteTransition(label = "google_qr_corner_breath").animateFloat(
                                        initialValue = 0f,
                                        targetValue = 1f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(durationMillis = 1500, easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "google_qr_corner_breath_val"
                                    )
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        if (hasCameraPermission) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(6.dp)
                                            ) {
                                                TotpRawQrCameraView(
                                                    isActive = state.isOpen && isGoogleQr && !displayState.isProcessing,
                                                    isAuthPassed = isAuthPassed,
                                                    cornerRadius = 10.dp,
                                                    maskColor = slotBg,
                                                    modifier = Modifier.fillMaxSize(),
                                                    onQrTextDetected = { rawText ->
                                                        onGoogleQrScanned(rawText)
                                                        false
                                                    },
                                                    onCameraError = { onShowAlert(it) }
                                                )
                                            }

                                            val googleCornerPath = remember { Path() }
                                            Canvas(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(18.dp)
                                            ) {
                                                val inset = (2.5.dp.toPx()) * cornerBreath
                                                val arm = 18.dp.toPx()
                                                val r = 7.dp.toPx()
                                                val stroke = Stroke(
                                                    width = 3.2.dp.toPx(),
                                                    cap = StrokeCap.Round,
                                                    join = StrokeJoin.Round
                                                )
                                                buildG2CornerBracketsPath(
                                                    path = googleCornerPath,
                                                    left = inset,
                                                    top = inset,
                                                    right = size.width - inset,
                                                    bottom = size.height - inset,
                                                    radius = r,
                                                    armLen = arm
                                                )
                                                drawPath(
                                                    path = googleCornerPath,
                                                    color = importTint.copy(alpha = 0.88f + 0.12f * cornerBreath),
                                                    style = stroke
                                                )
                                            }

                                            if (displayState.googleBatchSize > 1) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .padding(bottom = 12.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(Color.Black.copy(alpha = 0.65f))
                                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                                ) {
                                                    Text(
                                                        text = LocalAppStrings.current.totpImportGoogleBatchProgress(displayState.googleScannedBatchIndices.size, displayState.googleBatchSize),
                                                        fontSize = dimens.textXs,
                                                        fontWeight = LaClaveBoldWeight,
                                                        color = Color.White,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .jellyClickable(enabled = state.isOpen && !displayState.isProcessing) {
                                                        requestCameraPermission()
                                                    }
                                                    .padding(horizontal = 16.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CameraAlt,
                                                    contentDescription = null,
                                                    tint = importTint,
                                                    modifier = Modifier.size(30.dp)
                                                )
                                                Spacer(Modifier.height(10.dp))
                                                Text(
                                                    text = LocalAppStrings.current.totpImportTapCamera,
                                                    fontSize = dimens.textSm,
                                                    fontWeight = LaClaveBoldWeight,
                                                    color = primaryText
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = LocalAppStrings.current.totpImportPickQrHint,
                                                    fontSize = dimens.textXs,
                                                    color = mutedText,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }

                                        if (displayState.isProcessing) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.45f)),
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
                                                    Text(
                                                        text = LocalAppStrings.current.totpImportParsingQr,
                                                        fontSize = dimens.textXs,
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(importTint.copy(alpha = if (isDark) 0.18f else 0.10f))
                                .border(1.dp, importTint.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .jellyClickable(enabled = state.isOpen && !displayState.isProcessing) {
                                    if (isGoogleQr) onPickGoogleQrImage() else onOpenPasteImport()
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = isGoogleQr,
                                transitionSpec = {
                                    fadeIn(tween(durationMillis = 220, easing = smoothEase)) togetherWith
                                        fadeOut(tween(durationMillis = 150, easing = smoothEase))
                                },
                                label = "totp_import_secondary_btn"
                            ) { googleMode ->
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (googleMode) Icons.Rounded.PhotoLibrary else Icons.Rounded.ContentPaste,
                                        contentDescription = null,
                                        tint = importTint,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (googleMode) LocalAppStrings.current.totpImportPickQrFile else LocalAppStrings.current.totpImportPasteAction,
                                        fontSize = dimens.textSm,
                                        fontWeight = LaClaveBoldWeight,
                                        color = importTint
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        val bottomEnabled = state.isOpen && !displayState.isProcessing
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (bottomEnabled) 1f else 0.6f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(cancelBg)
                                .jellyClickable(enabled = bottomEnabled) {
                                    if (isGoogleQr) onBackToPicker() else onDismiss()
                                }
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = isGoogleQr,
                                transitionSpec = {
                                    fadeIn(tween(durationMillis = 220, easing = smoothEase)) togetherWith
                                        fadeOut(tween(durationMillis = 150, easing = smoothEase))
                                },
                                label = "totp_import_bottom_btn"
                            ) { googleMode ->
                                Text(
                                    text = if (googleMode) LocalAppStrings.current.back else LocalAppStrings.current.cancel,
                                    fontSize = dimens.textBase,
                                    fontWeight = LaClaveBoldWeight,
                                    color = primaryText,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                TotpExchangeDialogMode.IMPORT_PASTE -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                tint = importTint,
                                modifier = Modifier.size(dimens.iconXl)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = LocalAppStrings.current.totpImportPasteTitle,
                                fontSize = dimens.textXl,
                                fontWeight = LaClaveBoldWeight,
                                color = primaryText
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = LocalAppStrings.current.totpImportPasteSubtitle,
                                fontSize = dimens.textXs,
                                color = mutedText,
                                textAlign = TextAlign.Center
                            )
                        }

                        LaClaveInputBox(
                            value = pasteText,
                            onValueChange = { pasteText = it },
                            placeholder = LocalAppStrings.current.totpImportPastePlaceholder,
                            isDark = isDark,
                            singleLine = false,
                            autoFocus = state.isOpen,
                            enabled = state.isOpen && !displayState.isProcessing,
                            minHeight = 140.dp,
                            maxHeight = 200.dp,
                            internalScroll = true,
                            cornerRadius = 16.dp,
                            fontSize = dimens.textSm,
                            fontFamily = FontFamily.Monospace
                        )

                        if (displayState.isProcessing) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(LocalAppStrings.current.totpImportParsing, fontSize = dimens.textSm, color = mutedText)
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        val s = LocalAppStrings.current
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                            TotpModalActionButton(
                                label = s.back,
                                bgColor = cancelBg,
                                textColor = primaryText,
                                modifier = Modifier.weight(1f),
                                enabled = state.isOpen && !displayState.isProcessing,
                                onClick = onBackToPicker
                            )
                            TotpModalActionButton(
                                label = if (displayState.isProcessing) s.totpImportParsing else s.totpImportParseBtn,
                                bgColor = importTint,
                                textColor = onAccent,
                                modifier = Modifier.weight(1f),
                                enabled = state.isOpen && !displayState.isProcessing
                            ) {
                                if (pasteText.isBlank()) onShowAlert(s.totpImportPasteEmptyToast)
                                else onPasteImportConfirm(pasteText)
                            }
                        }
                    }
                }

                TotpExchangeDialogMode.IMPORT_PASSWORD -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = importTint,
                                modifier = Modifier.size(dimens.iconXl)
                            )
                            Spacer(Modifier.height(10.dp))
                            val s = LocalAppStrings.current
                            Text(
                                text = s.totpImportDecryptTitle,
                                fontSize = dimens.textXl,
                                fontWeight = LaClaveBoldWeight,
                                color = primaryText
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = displayState.passwordHint.ifBlank { s.totpImportDecryptDefaultHint },
                                fontSize = dimens.textSm,
                                color = mutedText,
                                textAlign = TextAlign.Center
                            )
                        }

                        val s = LocalAppStrings.current
                        LaClaveInputBox(
                            value = pwdInput,
                            onValueChange = { pwdInput = it },
                            placeholder = s.totpImportDecryptPlaceholder,
                            isDark = isDark,
                            enabled = state.isOpen && !displayState.isProcessing,
                            autoFocus = state.isOpen,
                            minHeight = 52.dp,
                            cornerRadius = 16.dp,
                            fontSize = dimens.textBase,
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

                        if (displayState.isProcessing) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(s.totpImportDecryptingStatus, fontSize = dimens.textSm, color = mutedText)
                            }
                        }

                        Spacer(Modifier.height(20.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                            TotpModalActionButton(
                                label = s.cancel,
                                bgColor = cancelBg,
                                textColor = primaryText,
                                modifier = Modifier.weight(1f),
                                enabled = state.isOpen && !displayState.isProcessing,
                                onClick = onDismiss
                            )
                            TotpModalActionButton(
                                label = if (displayState.isProcessing) s.backupProcessing else s.totpImportDecryptBtn,
                                bgColor = importTint,
                                textColor = onAccent,
                                modifier = Modifier.weight(1f),
                                enabled = state.isOpen && !displayState.isProcessing
                            ) {
                                if (pwdInput.isBlank()) onShowAlert(s.totpImportDecryptEmptyToast)
                                else onSubmitImportPassword(pwdInput)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TotpModalActionButton(
    label: String,
    bgColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val btnAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.65f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "totp_modal_btn_alpha"
    )
    Box(
        modifier = modifier
            .alpha(btnAlpha)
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

