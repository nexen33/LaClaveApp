package com.jc.laclave.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.totp.ImportedTotpDto
import com.jc.laclave.core.totp.ManualTotpParseResult
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpConfig
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.core.totp.TotpGenerator
import com.jc.laclave.ui.components.DrawerBottomActionBar
import com.jc.laclave.ui.components.HotpBadgeIcon
import com.jc.laclave.ui.components.LaClaveHaptics
import com.jc.laclave.ui.components.TotpBadgeIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.components.rememberSteppedTotpProgress
import com.jc.laclave.ui.components.rememberTotpSnapshot
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalFontSizeMode
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class TotpWorkspaceMode { MANUAL, CAMERA, ADDED }

data class BoundTotpProjection(
    val noteId: Long,
    val uri: String,
    val fallbackIssuer: String,
    val fallbackAccount: String
)

private data class UnifiedTotpItem(
    val fingerprint: String,
    val poolId: Long?,
    val canonicalUri: String,
    val config: TotpConfig
)

private data class RankedTotpPickerItem(
    val item: UnifiedTotpItem,
    val affinityScore: Int,
    val isRecommended: Boolean
)

/**
 * 顶部滑入式 TOTP 配置抽屉：
 * - 复用 AutofillConfigTopDrawer 的滑入动力学、U 型高斯柔光呼吸阴影与单源底边磁吸坐标汇报
 * - 支持手动密钥实时延迟校验、纯离线 CameraX + zxing-cpp 二维码取景框、极简风格铭牌卡片及全态 TOTP 列表绑定
 */
@Composable
fun TotpConfigTopDrawer(
    isOpen: Boolean,
    isAuthPassed: Boolean,
    isDark: Boolean,
    accentHex: String?,
    accountTitle: String = "",
    accountName: String = "",
    initialUri: String?,
    initialPoolTotpId: Long?,
    importedTotps: List<ImportedTotpDto>,
    boundNotes: List<BoundTotpProjection> = emptyList(),
    currentEditingNoteId: Long? = null,
    baseSunkTopInRootPx: Float?,
    addedSunkTopInRootPx: Float? = null,
    onBeforeCameraPermission: () -> Unit,
    onAfterCameraPermission: () -> Unit = {},
    onWorkingTotpChange: (uri: String?, poolTotpId: Long?) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (uri: String?, poolTotpId: Long?) -> Unit,
    onLiveBottomChanged: (Float?) -> Unit,
    onSensitiveSecretVisibleChanged: (Boolean) -> Unit = {},
    onShowAlert: (String) -> Unit
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val dimens = LocalLaClaveDimens.current
    val fontMode = LocalFontSizeMode.current

    var latchedAccentHex by remember { mutableStateOf(accentHex ?: "#007AFF") }
    LaunchedEffect(accentHex) {
        if (!accentHex.isNullOrBlank()) {
            latchedAccentHex = accentHex
        }
    }
    val accent = parseHexColor(latchedAccentHex, fallback = Color(0xFF007AFF), isDark = isDark)
    val muted = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
    val drawerBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
    val dividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF0F0F0)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val dangerColor = adaptAccentColor(Color(0xFFFF3B30), isDark)

    var workingUri by remember(isOpen) { mutableStateOf(initialUri?.takeIf { it.isNotBlank() }) }
    var workingPoolTotpId by remember(isOpen) { mutableStateOf(initialPoolTotpId) }
    var showImportedPicker by remember(isOpen) { mutableStateOf(false) }

    // 聚合库内已绑定账号 TOTP/HOTP 与导入暂存池（按密码学指纹去重、保留最大 HOTP counter 并统计绑定数）
    val unifiedTotps = remember(importedTotps, boundNotes) {
        val map = linkedMapOf<String, UnifiedTotpItem>()
        for (bound in boundNotes) {
            val parsed = OtpAuthParser.parseOtpAuthUri(bound.uri) ?: continue
            val filled = parsed.copy(
                issuer = parsed.issuer.ifBlank { bound.fallbackIssuer.trim() },
                account = parsed.account.ifBlank { bound.fallbackAccount.trim() }
            )
            val fp = TotpExchangeService.secretFingerprint(filled)
            val existing = map[fp]
            if (existing == null) {
                map[fp] = UnifiedTotpItem(
                    fingerprint = fp,
                    poolId = null,
                    canonicalUri = OtpAuthParser.toCanonicalUri(filled),
                    config = filled
                )
            } else {
                val mergedConfig = existing.config.copy(
                    issuer = existing.config.issuer.ifBlank { filled.issuer },
                    account = existing.config.account.ifBlank { filled.account },
                    counter = if (existing.config.isHotp) maxOf(existing.config.counter, filled.counter) else existing.config.counter
                )
                map[fp] = existing.copy(
                    config = mergedConfig,
                    canonicalUri = OtpAuthParser.toCanonicalUri(mergedConfig)
                )
            }
        }
        for (pooled in importedTotps) {
            val fp = TotpExchangeService.secretFingerprint(pooled.config)
            val existing = map[fp]
            if (existing == null) {
                map[fp] = UnifiedTotpItem(
                    fingerprint = fp,
                    poolId = pooled.id,
                    canonicalUri = pooled.uri,
                    config = pooled.config
                )
            } else {
                val mergedConfig = existing.config.copy(
                    issuer = existing.config.issuer.ifBlank { pooled.config.issuer },
                    account = existing.config.account.ifBlank { pooled.config.account },
                    counter = if (existing.config.isHotp) maxOf(existing.config.counter, pooled.config.counter) else existing.config.counter
                )
                map[fp] = existing.copy(
                    poolId = existing.poolId ?: pooled.id,
                    config = mergedConfig,
                    canonicalUri = OtpAuthParser.toCanonicalUri(mergedConfig)
                )
            }
        }
        map.values.toList()
    }
    val boundCountByFingerprint = remember(boundNotes) {
        val counts = HashMap<String, Int>()
        for (bound in boundNotes) {
            val parsed = OtpAuthParser.parseOtpAuthUri(bound.uri) ?: continue
            val fp = TotpExchangeService.secretFingerprint(parsed)
            counts[fp] = (counts[fp] ?: 0) + 1
        }
        counts
    }
    val workingFingerprint = remember(workingUri) {
        workingUri?.takeIf { it.isNotBlank() }
            ?.let { OtpAuthParser.parseOtpAuthUri(it) }
            ?.let { TotpExchangeService.secretFingerprint(it) }
    }

    var originModeBeforeAdded by remember(isOpen) { mutableStateOf(TotpWorkspaceMode.MANUAL) }
    var workspaceMode by remember(isOpen) {
        mutableStateOf(if (!initialUri.isNullOrBlank()) TotpWorkspaceMode.ADDED else TotpWorkspaceMode.MANUAL)
    }

    var manualInput by remember(isOpen) { mutableStateOf("") }
    var settledInput by remember(isOpen) { mutableStateOf("") }
    var validationResult by remember(isOpen) { mutableStateOf<ManualTotpParseResult?>(null) }

    val hasVisibleSecretInput = isOpen && !showImportedPicker &&
        workspaceMode == TotpWorkspaceMode.MANUAL && manualInput.isNotBlank()
    LaunchedEffect(hasVisibleSecretInput) {
        onSensitiveSecretVisibleChanged(hasVisibleSecretInput)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSensitiveSecretVisibleChanged(false) }
    }

    var hasCameraPermission by remember(isOpen) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onAfterCameraPermission()
        hasCameraPermission = granted
        if (!granted) {
            onShowAlert(com.jc.laclave.ui.i18n.AppStringsRegistry.current.totpCameraDeniedToast)
        }
    }

    // 扫码成功先淡出微悬浮呼吸，再顺时针单向补齐整圈边框后切换至已添加铭牌
    val breathAnim = remember(isOpen) { Animatable(0f) }
    val borderCompletion = remember(isOpen) { Animatable(0f) }
    var isCompletingScan by remember(isOpen) { mutableStateOf(false) }
    var cameFromCameraScan by remember(isOpen) { mutableStateOf(false) }
    val cameraBorderMorph = remember(isOpen) { Animatable(1f) }

    LaunchedEffect(isOpen, workspaceMode, cameFromCameraScan) {
        if (!isOpen) return@LaunchedEffect
        if (workspaceMode == TotpWorkspaceMode.ADDED && cameFromCameraScan) {
            cameraBorderMorph.snapTo(0f)
            cameraBorderMorph.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 380,
                    easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                )
            )
        } else {
            cameraBorderMorph.snapTo(1f)
        }
    }

    LaunchedEffect(isOpen, showImportedPicker, workspaceMode, isCompletingScan) {
        if (isOpen && !showImportedPicker && workspaceMode == TotpWorkspaceMode.CAMERA && !isCompletingScan) {
            while (true) {
                breathAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 1400, easing = FastOutSlowInEasing)
                )
                breathAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 1400, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    // 300ms 输入停顿防抖校验，呈现平滑滑入滑出质感
    LaunchedEffect(isOpen, manualInput, workspaceMode) {
        if (!isOpen || workspaceMode != TotpWorkspaceMode.MANUAL) return@LaunchedEffect
        val trimmed = manualInput.trim()
        if (trimmed.isEmpty()) {
            settledInput = ""
            validationResult = null
            return@LaunchedEffect
        }
        delay(300L)
        settledInput = trimmed
        validationResult = OtpAuthParser.parseManualInput(trimmed)
    }

    LaunchedEffect(isOpen, workspaceMode, hasCameraPermission) {
        if (isOpen && workspaceMode == TotpWorkspaceMode.CAMERA && !hasCameraPermission && !showImportedPicker) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            hasCameraPermission = granted
            if (!granted) {
                onBeforeCameraPermission()
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    LaunchedEffect(isOpen) {
        if (!isOpen) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    val slideProgress = remember { Animatable(0f) }
    var shouldRender by remember { mutableStateOf(isOpen) }
    var measuredDrawerHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            LaClaveHaptics.lightImpact(view)
            shouldRender = true
            slideProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 400,
                    easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                )
            )
        } else if (shouldRender) {
            slideProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = 440,
                    easing = CubicBezierEasing(0.32f, 0f, 0.18f, 1f)
                )
            )
            shouldRender = false
            onLiveBottomChanged(null)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onLiveBottomChanged(null)
        }
    }

    if (!shouldRender) return

    val infiniteTransition = rememberInfiniteTransition(label = "totp_drawer_glow")
    val glowBreath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "totp_glow_breath"
    )
    val glowAlpha = (0.30f + glowBreath * 0.32f) * slideProgress.value

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val headerTopPad = maxOf(statusBarTop + 4.dp, 45.dp)
    val imeBottomPx = WindowInsets.ime.getBottom(density).toFloat()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(40f)
    ) {
        val drawerMaxWidthDp = maxWidth
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val gapPx = with(density) { 14.dp.toPx() }
        var headerHeightPx by remember { mutableIntStateOf(0) }
        var subtitleHeightPx by remember { mutableIntStateOf(0) }
        var footerHeightPx by remember { mutableIntStateOf(0) }
        val minComfortablePx = minOf(with(density) { 420.dp.toPx() }, screenHeightPx * 0.72f)
        val baseMaxHeightPx = if (baseSunkTopInRootPx != null && baseSunkTopInRootPx > 0f) {
            (baseSunkTopInRootPx - gapPx).coerceIn(
                minComfortablePx,
                screenHeightPx * 0.72f
            )
        } else {
            maxOf(screenHeightPx * 0.56f, minComfortablePx)
        }
        val imeSafeBottomPx = if (imeBottomPx > 0f) {
            (screenHeightPx - imeBottomPx - with(density) { 10.dp.toPx() })
                .coerceAtLeast(with(density) { 260.dp.toPx() })
        } else {
            Float.MAX_VALUE
        }
        val effectiveMaxHeightPx = minOf(baseMaxHeightPx, imeSafeBottomPx)
        val effectiveMaxHeightDp = with(density) { effectiveMaxHeightPx.toDp() }

        val travelPx = if (measuredDrawerHeightPx > 0) {
            measuredDrawerHeightPx.toFloat() + with(density) { 36.dp.toPx() }
        } else {
            effectiveMaxHeightPx + with(density) { 36.dp.toPx() }
        }
        val offsetYPx = -travelPx * (1f - slideProgress.value)

        // 点击抽屉下方空白区域关闭配置抽屉（保留主编辑草稿不受损）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        onDismiss()
                    }
                )
        )

        val drawerShape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
        val supportsBlurMask = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val corePaint = remember(density, supportsBlurMask) {
            val blurPx = with(density) { 6.dp.toPx() }.coerceAtLeast(1f)
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                style = AndroidPaint.Style.STROKE
                strokeCap = AndroidPaint.Cap.ROUND
                strokeJoin = AndroidPaint.Join.ROUND
                strokeWidth = with(density) { 3.dp.toPx() }
                isDither = true
                if (supportsBlurMask) {
                    maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                }
            }
        }
        val auraPaint = remember(density, supportsBlurMask) {
            val blurPx = with(density) { 18.dp.toPx() }.coerceAtLeast(1f)
            AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                style = AndroidPaint.Style.STROKE
                strokeCap = AndroidPaint.Cap.ROUND
                strokeJoin = AndroidPaint.Join.ROUND
                strokeWidth = with(density) { 6.dp.toPx() }
                isDither = true
                if (supportsBlurMask) {
                    maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                }
            }
        }
        val nativeBottomPath = remember { AndroidPath() }
        val arcRect = remember { RectF() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = effectiveMaxHeightDp)
                .offset { IntOffset(0, offsetYPx.roundToInt()) }
                .onGloballyPositioned { coords ->
                    if (coords.size.height > 0) {
                        measuredDrawerHeightPx = coords.size.height
                        onLiveBottomChanged(coords.positionInRoot().y + coords.size.height)
                    }
                }
                .drawBehind {
                    if (glowAlpha > 0.01f) {
                        val r = 24.dp.toPx().coerceAtMost(minOf(size.width / 2f, size.height))
                        nativeBottomPath.reset()
                        nativeBottomPath.moveTo(0f, size.height - r)
                        arcRect.set(0f, size.height - 2f * r, 2f * r, size.height)
                        nativeBottomPath.arcTo(arcRect, 180f, -90f, false)
                        nativeBottomPath.lineTo(size.width - r, size.height)
                        arcRect.set(size.width - 2f * r, size.height - 2f * r, size.width, size.height)
                        nativeBottomPath.arcTo(arcRect, 90f, -90f, false)

                        val auraMul = if (supportsBlurMask) 0.55f else 0.14f
                        val coreMul = if (supportsBlurMask) 0.85f else 0.35f
                        auraPaint.color = accent.copy(alpha = (glowAlpha * auraMul).coerceIn(0f, 1f)).toArgb()
                        corePaint.color = accent.copy(alpha = (glowAlpha * coreMul).coerceIn(0f, 1f)).toArgb()
                        drawIntoCanvas { canvas ->
                            val nc = canvas.nativeCanvas
                            nc.drawPath(nativeBottomPath, auraPaint)
                            nc.drawPath(nativeBottomPath, corePaint)
                        }
                    }
                }
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(elevation = 8.dp, shape = drawerShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = drawerShape,
                color = drawerBg
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { if (it.height > 0) headerHeightPx = it.height }
                            .padding(start = 25.dp, end = 25.dp, top = headerTopPad, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ExemptLargeOnlyFontScale {
                            val titleDimens = LocalLaClaveDimens.current
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = TotpBadgeIcon,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(titleDimens.iconBase)
                                )
                                Text(
                                    text = LocalAppStrings.current.totpDrawerTitle,
                                    fontSize = titleDimens.text2xl,
                                    fontWeight = FontWeight.Black,
                                    color = primaryText,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (unifiedTotps.isNotEmpty()) {
                            // 取消外框，字号取「已添加(textSm)」与现有(textXs)折中值并随全局字号调整同步缩放
                            val toggleFontSize = ((dimens.textXs.value + dimens.textSm.value) / 2f).sp
                            val toggleIconSize = with(density) { toggleFontSize.toDp() + 3.dp }
                            val toggleFg = if (showImportedPicker) accent else muted
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .jellyClickable {
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                        showImportedPicker = !showImportedPicker
                                    }
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (showImportedPicker) {
                                        Icons.Rounded.ChevronLeft
                                    } else {
                                        Icons.Rounded.Add
                                    },
                                    contentDescription = null,
                                    tint = toggleFg,
                                    modifier = Modifier.size(toggleIconSize)
                                )
                                Text(
                                    text = if (showImportedPicker) LocalAppStrings.current.totpBackToConfig else LocalAppStrings.current.totpAddFromExisting,
                                    fontSize = toggleFontSize,
                                    fontWeight = LaClaveBoldWeight,
                                    color = toggleFg,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .padding(horizontal = 25.dp, vertical = 12.dp)
                    ) {
                        AnimatedContent(
                            targetState = showImportedPicker,
                            transitionSpec = {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(140))
                            },
                            label = "totp_drawer_body_switch"
                        ) { pickingExisting ->
                            if (pickingExisting) {
                                ImportedTotpPickerPanel(
                                    unifiedTotps = unifiedTotps,
                                    accountTitle = accountTitle,
                                    accountName = accountName,
                                    workingFingerprint = workingFingerprint,
                                    boundCountByFingerprint = boundCountByFingerprint,
                                    accent = accent,
                                    isDark = isDark,
                                    slotBg = slotBg,
                                    muted = muted,
                                    borderColor = borderColor,
                                    onPickItem = { item ->
                                        cameFromCameraScan = false
                                        scope.launch { borderCompletion.snapTo(0f) }
                                        workingUri = item.canonicalUri
                                        workingPoolTotpId = item.poolId
                                        onWorkingTotpChange(item.canonicalUri, item.poolId)
                                        workspaceMode = TotpWorkspaceMode.ADDED
                                        showImportedPicker = false
                                    }
                                )
                            } else {
                                val subTitle = when (workspaceMode) {
                                    TotpWorkspaceMode.MANUAL -> LocalAppStrings.current.totpModeManual
                                    TotpWorkspaceMode.CAMERA -> LocalAppStrings.current.totpModeCamera
                                    TotpWorkspaceMode.ADDED -> LocalAppStrings.current.totpModeAdded
                                }
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    AnimatedContent(
                                        targetState = subTitle,
                                        modifier = Modifier.onSizeChanged { if (it.height > 0) subtitleHeightPx = it.height },
                                        transitionSpec = {
                                            fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                        },
                                        label = "totp_workspace_subtitle"
                                    ) { titleText ->
                                        Text(
                                            text = titleText,
                                            fontSize = dimens.textSm,
                                            fontWeight = LaClaveBoldWeight,
                                            color = if (workspaceMode == TotpWorkspaceMode.ADDED) accent else muted,
                                            modifier = Modifier.padding(bottom = 8.dp)
                                        )
                                    }

                                    val minSafeAddedWorkspaceDp = if (fontMode == "large") 120.dp else 114.dp
                                    val chromeHeightPx = if (headerHeightPx > 0 && footerHeightPx > 0) {
                                        val resolvedSubPx = if (subtitleHeightPx > 0) subtitleHeightPx else with(density) { 26.dp.toPx().roundToInt() }
                                        headerHeightPx + resolvedSubPx + footerHeightPx + with(density) { 26.dp.toPx().roundToInt() }
                                    } else {
                                        with(density) { (headerTopPad + 166.dp).toPx().roundToInt() }
                                    }
                                    val targetSquareHeightDp = (drawerMaxWidthDp - 118.dp).coerceIn(210.dp, 274.dp)
                                    val availableForWorkspaceDp = with(density) {
                                        (effectiveMaxHeightPx - chromeHeightPx).toDp()
                                    }.coerceAtLeast(minSafeAddedWorkspaceDp)
                                    val expandedWorkspaceHeightDp = minOf(targetSquareHeightDp, availableForWorkspaceDp)
                                        .coerceIn(minSafeAddedWorkspaceDp, 274.dp)
                                    val exactAddedWorkspaceDp = if (addedSunkTopInRootPx != null && addedSunkTopInRootPx > 0f) {
                                        with(density) { (addedSunkTopInRootPx - gapPx - chromeHeightPx).toDp() }
                                            .coerceIn(minSafeAddedWorkspaceDp, expandedWorkspaceHeightDp)
                                    } else {
                                        if (fontMode == "large") 128.dp else 124.dp
                                    }
                                    val targetWorkspaceHeightDp = if (workspaceMode == TotpWorkspaceMode.ADDED) {
                                        exactAddedWorkspaceDp
                                    } else {
                                        expandedWorkspaceHeightDp
                                    }
                                    val animatedWorkspaceHeight by animateDpAsState(
                                        targetValue = targetWorkspaceHeightDp,
                                        animationSpec = tween(
                                            durationMillis = 380,
                                            easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                                        ),
                                        label = "totp_workspace_height"
                                    )
                                    val reusableCornerPath = remember { Path() }
                                    val reusableGapPath = remember { Path() }
                                    val trimmedManual = manualInput.trim()
                                    val showManualFeedback = trimmedManual.isNotEmpty() &&
                                        trimmedManual == settledInput &&
                                        validationResult != null
                                    val isManualResultValid = validationResult is ManualTotpParseResult.ValidBase32 ||
                                        validationResult is ManualTotpParseResult.ValidOtpAuth
                                    val manualBoxBorderColor by animateColorAsState(
                                        targetValue = when {
                                            showManualFeedback && isManualResultValid -> accent.copy(alpha = 0.55f)
                                            showManualFeedback && !isManualResultValid -> dangerColor.copy(alpha = 0.55f)
                                            else -> borderColor
                                        },
                                        animationSpec = tween(220),
                                        label = "totp_manual_border"
                                    )
                                    val workspaceContainerBg by animateColorAsState(
                                        targetValue = when (workspaceMode) {
                                            TotpWorkspaceMode.MANUAL -> if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else slotBg
                                            TotpWorkspaceMode.CAMERA -> Color.Transparent
                                            TotpWorkspaceMode.ADDED -> accent.copy(alpha = if (isDark) 0.16f else 0.08f)
                                        },
                                        animationSpec = tween(260),
                                        label = "totp_workspace_container_bg"
                                    )
                                    val addedSteadyBorderColor = accent.copy(alpha = if (isDark) 0.55f else 0.45f)
                                    val steadyBorderColor by animateColorAsState(
                                        targetValue = if (workspaceMode == TotpWorkspaceMode.ADDED) {
                                            addedSteadyBorderColor
                                        } else {
                                            manualBoxBorderColor
                                        },
                                        animationSpec = tween(260),
                                        label = "totp_steady_border_color"
                                    )
                                    val steadyBorderWidthDp by animateDpAsState(
                                        targetValue = if (workspaceMode == TotpWorkspaceMode.ADDED) 1.5.dp else 1.dp,
                                        animationSpec = tween(260),
                                        label = "totp_steady_border_width"
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(animatedWorkspaceHeight),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        // 单一持久外框：上边沿锚定不动，仅通过左右边随高度平滑升降下边沿；扫码补齐后全线框直接变细缩高
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(workspaceContainerBg)
                                        ) {
                                            AnimatedContent(
                                                targetState = workspaceMode,
                                                transitionSpec = {
                                                    (fadeIn(tween(240, easing = FastOutSlowInEasing)) togetherWith
                                                        fadeOut(tween(150))).using(
                                                        SizeTransform(clip = true) { _, _ -> snap() }
                                                    )
                                                },
                                                label = "totp_left_workspace"
                                            ) { mode ->
                                                when (mode) {
                                                    TotpWorkspaceMode.MANUAL -> ManualTotpInputPane(
                                                        value = manualInput,
                                                        onValueChange = { manualInput = it },
                                                        settledInput = settledInput,
                                                        validationResult = validationResult,
                                                        accent = accent,
                                                        isDark = isDark,
                                                        primaryText = primaryText,
                                                        muted = muted,
                                                        dangerColor = dangerColor
                                                    )

                                                    TotpWorkspaceMode.CAMERA -> CameraViewfinderPane(
                                                        isActive = isOpen &&
                                                            !showImportedPicker &&
                                                            workspaceMode == TotpWorkspaceMode.CAMERA &&
                                                            !isCompletingScan,
                                                        isAuthPassed = isAuthPassed,
                                                        hasPermission = hasCameraPermission,
                                                        accent = accent,
                                                        isDark = isDark,
                                                        drawerBg = drawerBg,
                                                        slotBg = slotBg,
                                                        muted = muted,
                                                        onRequestPermission = {
                                                            onBeforeCameraPermission()
                                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                                        },
                                                        onScannedConfig = { scanned ->
                                                            if (isCompletingScan) return@CameraViewfinderPane
                                                            isCompletingScan = true
                                                            LaClaveHaptics.confirm(view)
                                                            val canonical = OtpAuthParser.toCanonicalUri(
                                                                fillFallbackLabels(scanned, accountTitle, accountName)
                                                            )
                                                            scope.launch {
                                                                breathAnim.animateTo(
                                                                    targetValue = 0f,
                                                                    animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing)
                                                                )
                                                                borderCompletion.snapTo(0f)
                                                                borderCompletion.animateTo(
                                                                    targetValue = 1f,
                                                                    animationSpec = tween(
                                                                        durationMillis = 380,
                                                                        easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                                                    )
                                                                )
                                                                workingUri = canonical
                                                                workingPoolTotpId = null
                                                                originModeBeforeAdded = TotpWorkspaceMode.CAMERA
                                                                cameFromCameraScan = true
                                                                onWorkingTotpChange(canonical, null)
                                                                workspaceMode = TotpWorkspaceMode.ADDED
                                                                isCompletingScan = false
                                                            }
                                                        },
                                                        onNotice = onShowAlert
                                                    )

                                                    TotpWorkspaceMode.ADDED -> AddedTotpBadgeCard(
                                                        totpUri = workingUri.orEmpty(),
                                                        fallbackIssuer = accountTitle,
                                                        fallbackAccount = accountName,
                                                        accent = accent,
                                                        isDark = isDark,
                                                        primaryText = primaryText,
                                                        muted = muted,
                                                        dangerColor = dangerColor
                                                    )
                                                }
                                            }

                                            // 统一外框线绘制层：相机态绘四角微悬浮呼吸与顺时针补齐；扫码进入已添加态直接从全线框同步变细缩高
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                when {
                                                    workspaceMode == TotpWorkspaceMode.CAMERA -> {
                                                        val p = borderCompletion.value.coerceIn(0f, 1f)
                                                        val b = if (p > 0.01f) 0f else breathAnim.value.coerceIn(0f, 1f)
                                                        val cornerColor = if (p > 0f) accent else accent.copy(alpha = 0.86f + 0.14f * b)
                                                        val inset = 2.dp.toPx() + 2.2.dp.toPx() * b
                                                        val radius = 18.dp.toPx()
                                                        val strokePx = 3.2.dp.toPx()
                                                        val auraStrokePx = 6.2.dp.toPx()
                                                        val armLen = 18.dp.toPx()
                                                        val left = inset
                                                        val top = inset
                                                        val right = size.width - inset
                                                        val bottom = size.height - inset

                                                        buildG2CornerBracketsPath(
                                                            path = reusableCornerPath,
                                                            left = left,
                                                            top = top,
                                                            right = right,
                                                            bottom = bottom,
                                                            radius = radius,
                                                            armLen = armLen
                                                        )

                                                        if (p < 0.99f) {
                                                            drawPath(
                                                                path = reusableCornerPath,
                                                                color = accent.copy(alpha = (0.14f + 0.16f * b) * (1f - p)),
                                                                style = Stroke(width = auraStrokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                                            )
                                                        }
                                                        drawPath(
                                                            path = reusableCornerPath,
                                                            color = cornerColor,
                                                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                                        )

                                                        if (p > 0.001f) {
                                                            val topGap = ((right - radius - armLen) - (left + radius + armLen)).coerceAtLeast(0f)
                                                            val rightGap = ((bottom - radius - armLen) - (top + radius + armLen)).coerceAtLeast(0f)
                                                            val bottomGap = topGap
                                                            val leftGap = rightGap

                                                            reusableGapPath.reset()
                                                            if (topGap > 0f) {
                                                                reusableGapPath.moveTo(left + radius + armLen, top)
                                                                reusableGapPath.lineTo(left + radius + armLen + topGap * p, top)
                                                            }
                                                            if (rightGap > 0f) {
                                                                reusableGapPath.moveTo(right, top + radius + armLen)
                                                                reusableGapPath.lineTo(right, top + radius + armLen + rightGap * p)
                                                            }
                                                            if (bottomGap > 0f) {
                                                                reusableGapPath.moveTo(right - radius - armLen, bottom)
                                                                reusableGapPath.lineTo(right - radius - armLen - bottomGap * p, bottom)
                                                            }
                                                            if (leftGap > 0f) {
                                                                reusableGapPath.moveTo(left, bottom - radius - armLen)
                                                                reusableGapPath.lineTo(left, bottom - radius - armLen - leftGap * p)
                                                            }
                                                            drawPath(
                                                                path = reusableGapPath,
                                                                color = accent,
                                                                style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                                                            )
                                                        }
                                                    }

                                                    workspaceMode == TotpWorkspaceMode.ADDED && cameFromCameraScan -> {
                                                        val m = cameraBorderMorph.value.coerceIn(0f, 1f)
                                                        val strokeDp = lerpDp(3.2.dp, 1.5.dp, m)
                                                        val strokePx = strokeDp.toPx()
                                                        // 相机态中心在 2.dp 内缩；落地与 Modifier.border(1.5.dp, 16.dp) 的内贴中心 (0.75.dp) 无缝对齐
                                                        val centerInsetPx = lerpDp(2.dp, 0.75.dp, m).toPx()
                                                        val cornerPx = lerpDp(15.dp, 15.25.dp, m).toPx()
                                                        val morphedColor = lerpColor(accent, addedSteadyBorderColor, m)
                                                        drawRoundRect(
                                                            color = morphedColor,
                                                            topLeft = Offset(centerInsetPx, centerInsetPx),
                                                            size = Size(
                                                                (size.width - centerInsetPx * 2f).coerceAtLeast(0f),
                                                                (size.height - centerInsetPx * 2f).coerceAtLeast(0f)
                                                            ),
                                                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                                                            style = Stroke(width = strokePx)
                                                        )
                                                    }

                                                    else -> {
                                                        val strokePx = steadyBorderWidthDp.toPx()
                                                        val halfStroke = strokePx / 2f
                                                        val cornerPx = (16.dp.toPx() - halfStroke).coerceAtLeast(0f)
                                                        drawRoundRect(
                                                            color = steadyBorderColor,
                                                            topLeft = Offset(halfStroke, halfStroke),
                                                            size = Size(
                                                                (size.width - strokePx).coerceAtLeast(0f),
                                                                (size.height - strokePx).coerceAtLeast(0f)
                                                            ),
                                                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                                                            style = Stroke(width = strokePx)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // 右侧无框上下 50% / 50% 联动控制按钮
                                        val isAddedMode = workspaceMode == TotpWorkspaceMode.ADDED
                                        val isManualValid = workspaceMode == TotpWorkspaceMode.MANUAL &&
                                            manualInput.trim().isNotEmpty() &&
                                            manualInput.trim() == settledInput &&
                                            (validationResult is ManualTotpParseResult.ValidBase32 ||
                                                validationResult is ManualTotpParseResult.ValidOtpAuth)

                                        Column(
                                            modifier = Modifier
                                                .width(56.dp)
                                                .fillMaxHeight(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            // 上方 50%：扫码 / 输入切换按钮（去框线、放大内部图标；已添加态置灰不可用）
                                            val topEnabled = !isAddedMode && !isCompletingScan
                                            val topBg = if (topEnabled) slotBg else slotBg.copy(alpha = 0.50f)
                                            val topTint = if (topEnabled) primaryText else muted.copy(alpha = 0.42f)
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(topBg)
                                                    .jellyClickable(enabled = topEnabled) {
                                                        focusManager.clearFocus(force = true)
                                                        keyboardController?.hide()
                                                        cameFromCameraScan = false
                                                        scope.launch { borderCompletion.snapTo(0f) }
                                                        workspaceMode = if (workspaceMode == TotpWorkspaceMode.MANUAL) {
                                                            TotpWorkspaceMode.CAMERA
                                                        } else {
                                                            TotpWorkspaceMode.MANUAL
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AnimatedContent(
                                                    targetState = workspaceMode == TotpWorkspaceMode.CAMERA,
                                                    transitionSpec = {
                                                        fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                                                    },
                                                    label = "totp_top_mode_icon"
                                                ) { inCamera ->
                                                    Icon(
                                                        imageVector = if (inCamera) Icons.Rounded.Keyboard else Icons.Rounded.QrCodeScanner,
                                                        contentDescription = if (inCamera) LocalAppStrings.current.cdSwitchManual else LocalAppStrings.current.cdSwitchCamera,
                                                        tint = topTint,
                                                        modifier = Modifier.size(26.dp)
                                                    )
                                                }
                                            }

                                            // 下方 50%：态 A/B 为确认验证；态 C 变为叉号删除并平滑恢复近方形高度
                                            val bottomEnabled = isAddedMode || isManualValid
                                            val bottomBg by animateColorAsState(
                                                targetValue = when {
                                                    isAddedMode -> dangerColor.copy(alpha = if (isDark) 0.22f else 0.12f)
                                                    isManualValid -> accent
                                                    else -> slotBg.copy(alpha = 0.65f)
                                                },
                                                animationSpec = tween(220),
                                                label = "totp_bottom_action_bg"
                                            )
                                            val bottomTint by animateColorAsState(
                                                targetValue = when {
                                                    isAddedMode -> dangerColor
                                                    isManualValid -> onAccentColor(isDark)
                                                    else -> muted.copy(alpha = 0.45f)
                                                },
                                                animationSpec = tween(220),
                                                label = "totp_bottom_action_tint"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(bottomBg)
                                                    .jellyClickable(enabled = bottomEnabled) {
                                                        if (isAddedMode) {
                                                            cameFromCameraScan = false
                                                            scope.launch { borderCompletion.snapTo(0f) }
                                                            workingUri = null
                                                            workingPoolTotpId = null
                                                            manualInput = ""
                                                            settledInput = ""
                                                            validationResult = null
                                                            onWorkingTotpChange(null, null)
                                                            workspaceMode = originModeBeforeAdded
                                                        } else {
                                                            val res = validationResult
                                                            val baseConfig = when (res) {
                                                                is ManualTotpParseResult.ValidOtpAuth -> res.config
                                                                is ManualTotpParseResult.ValidBase32 -> res.config
                                                                else -> null
                                                            }
                                                            if (baseConfig != null) {
                                                                focusManager.clearFocus(force = true)
                                                                keyboardController?.hide()
                                                                cameFromCameraScan = false
                                                                scope.launch { borderCompletion.snapTo(0f) }
                                                                val canonical = OtpAuthParser.toCanonicalUri(
                                                                    fillFallbackLabels(baseConfig, accountTitle, accountName)
                                                                )
                                                                workingUri = canonical
                                                                workingPoolTotpId = null
                                                                originModeBeforeAdded = TotpWorkspaceMode.MANUAL
                                                                onWorkingTotpChange(canonical, null)
                                                                workspaceMode = TotpWorkspaceMode.ADDED
                                                            }
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AnimatedContent(
                                                    targetState = isAddedMode,
                                                    transitionSpec = {
                                                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                                    },
                                                    label = "totp_bottom_action_icon"
                                                ) { deleteState ->
                                                    Icon(
                                                        imageVector = if (deleteState) Icons.Rounded.Close else Icons.Rounded.Check,
                                                        contentDescription = if (deleteState) LocalAppStrings.current.cdDeleteTotp else LocalAppStrings.current.cdVerifyGenerate,
                                                        tint = bottomTint,
                                                        modifier = Modifier.size(26.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    DrawerBottomActionBar(
                        isDark = isDark,
                        accentColor = accent,
                        confirmText = LocalAppStrings.current.drawerSaveConfig,
                        cancelBgColor = slotBg,
                        modifier = Modifier.onSizeChanged { if (it.height > 0) footerHeightPx = it.height },
                        onCancel = {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            onDismiss()
                        },
                        onConfirm = {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            onConfirm(workingUri, workingPoolTotpId)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ManualTotpInputPane(
    value: String,
    onValueChange: (String) -> Unit,
    settledInput: String,
    validationResult: ManualTotpParseResult?,
    accent: Color,
    isDark: Boolean,
    primaryText: Color,
    muted: Color,
    dangerColor: Color
) {
    val dimens = LocalLaClaveDimens.current
    val trimmed = value.trim()
    val showFeedback = trimmed.isNotEmpty() && trimmed == settledInput && validationResult != null
    val isValid = validationResult is ManualTotpParseResult.ValidBase32 ||
        validationResult is ManualTotpParseResult.ValidOtpAuth
    val scrollState = rememberScrollState()

    // 内容区底部预留专属空间给验证提示；外框与背景已统一上提至持久工作区容器
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(
                color = primaryText,
                fontSize = dimens.textSm,
                fontFamily = FontFamily.Monospace,
                lineHeight = dimens.textSm * 1.45f
            ),
            cursorBrush = SolidColor(accent),
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, top = 12.dp, end = if (value.isNotEmpty()) 36.dp else 14.dp, bottom = 32.dp)
                .verticalScroll(scrollState),
            decorationBox = { innerTextField ->
                Box(modifier = Modifier.fillMaxSize()) {
                    if (value.isEmpty()) {
                        Text(
                            text = LocalAppStrings.current.totpManualInputPlaceholder,
                            fontSize = dimens.textSm,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = dimens.textSm * 1.45f,
                            color = muted.copy(alpha = 0.72f)
                        )
                    }
                    innerTextField()
                }
            }
        )

        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 10.dp, end = 10.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA))
                    .jellyClickable { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = LocalAppStrings.current.cdClear,
                    tint = muted,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 8.dp)
                .height(20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = showFeedback,
                enter = fadeIn(tween(220)) + slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(160)) { it / 2 }
            ) {
                val msgText = when (val res = validationResult) {
                    is ManualTotpParseResult.ValidOtpAuth -> LocalAppStrings.current.totpValidOtpAuth
                    is ManualTotpParseResult.ValidBase32 -> LocalAppStrings.current.totpValidBase32
                    is ManualTotpParseResult.Invalid -> res.reason
                    null -> ""
                }
                val fg = if (isValid) accent else dangerColor
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (isValid) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = msgText,
                        fontSize = dimens.textXs,
                        fontWeight = LaClaveBoldWeight,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraViewfinderPane(
    isActive: Boolean,
    isAuthPassed: Boolean,
    hasPermission: Boolean,
    accent: Color,
    isDark: Boolean,
    drawerBg: Color,
    slotBg: Color,
    muted: Color,
    onRequestPermission: () -> Unit,
    onScannedConfig: (TotpConfig) -> Unit,
    onNotice: (String) -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val cameraFade by animateFloatAsState(
        targetValue = if (isActive && hasPermission) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "totp_camera_fade"
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // 相机取景框相对外层 G2 四角定位框内缩 8.dp 留出呼吸空间，同心半径 18 - 6 = 12.dp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
                .background(slotBg),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (!hasPermission) Modifier.jellyClickable(onClick = onRequestPermission) else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color(0xFFE9E9EE)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = muted,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (!hasPermission) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = LocalAppStrings.current.totpTapGrantCamera,
                        fontSize = dimens.textXs,
                        fontWeight = LaClaveBoldWeight,
                        color = accent
                    )
                }
            }

            if (hasPermission) {
                TotpQrCameraView(
                    isActive = isActive,
                    isAuthPassed = isAuthPassed,
                    cornerRadius = 12.dp,
                    maskColor = drawerBg,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(cameraFade),
                    onTotpScanned = onScannedConfig,
                    onScanNotice = onNotice
                )
            } else {
                val placeholderMask = remember { Path() }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    placeholderMask.reset()
                    placeholderMask.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                    placeholderMask.addRect(androidx.compose.ui.geometry.Rect(-1f, -1f, size.width + 1f, size.height + 1f))
                    appendG2SquircleRectPath(placeholderMask, 0f, 0f, size.width, size.height, 12.dp.toPx())
                    drawPath(placeholderMask, color = drawerBg)
                }
            }
        }
    }
}

@Composable
private fun AddedTotpBadgeCard(
    totpUri: String,
    fallbackIssuer: String,
    fallbackAccount: String,
    accent: Color,
    isDark: Boolean,
    primaryText: Color,
    muted: Color,
    dangerColor: Color
) {
    val dimens = LocalLaClaveDimens.current
    val config = remember(totpUri) { OtpAuthParser.parseOtpAuthUri(totpUri) }
    val snapshot = rememberTotpSnapshot(totpUri)

    val s = LocalAppStrings.current
    val isHotp = config?.isHotp == true
    val issuerTitle = config?.issuer?.takeIf { it.isNotBlank() }
        ?: fallbackIssuer.takeIf { it.isNotBlank() }
        ?: s.totpDefaultIssuer
    val accountSubtitle = config?.account?.takeIf { it.isNotBlank() }
        ?: fallbackAccount.takeIf { it.isNotBlank() }
        ?: if (isHotp) {
            s.hotpDigitsCounter(config?.digits ?: 6, config?.counter ?: 0L)
        } else {
            s.totpDigitsPeriod(config?.digits ?: 6, config?.period ?: 30)
        }

    val isExpiring = !isHotp && snapshot != null && TotpGenerator.isExpiringSoon(snapshot.remainingSeconds)
    val ringColor by animateColorAsState(
        targetValue = if (isExpiring) dangerColor else accent,
        animationSpec = tween(220),
        label = "added_card_ring_color"
    )
    val codeColor by animateColorAsState(
        targetValue = if (isExpiring) dangerColor else primaryText,
        animationSpec = tween(220),
        label = "added_card_code_color"
    )
    val steppedProgress = rememberSteppedTotpProgress(snapshot, totpUri)
    val ringTrackColor = accent.copy(alpha = if (isDark) 0.22f else 0.14f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = issuerTitle,
                fontSize = dimens.textBase,
                fontWeight = FontWeight.Black,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = accountSubtitle,
                fontSize = dimens.textXs,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = snapshot?.let { TotpGenerator.formatCode(it.code) } ?: "--- ---",
                fontSize = dimens.text2xl,
                fontWeight = FontWeight.Black,
                color = codeColor,
                style = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                softWrap = false
            )

            if (isHotp) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ringTrackColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = HotpBadgeIcon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 3.5.dp.toPx()
                        drawArc(
                            color = ringTrackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokePx)
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * steppedProgress.value.coerceIn(0f, 1f),
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = snapshot?.remainingSeconds?.toString() ?: "--",
                        fontSize = dimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = ringColor,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportedTotpPickerPanel(
    unifiedTotps: List<UnifiedTotpItem>,
    accountTitle: String,
    accountName: String,
    workingFingerprint: String?,
    boundCountByFingerprint: Map<String, Int>,
    accent: Color,
    isDark: Boolean,
    slotBg: Color,
    muted: Color,
    borderColor: Color,
    onPickItem: (UnifiedTotpItem) -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val rankedItems = remember(unifiedTotps, accountTitle, accountName) {
        unifiedTotps
            .map { item ->
                val score = VaultMatcher.scoreTotpAffinity(
                    accountTitle = accountTitle,
                    accountName = accountName,
                    issuer = item.config.issuer,
                    totpAccount = item.config.account
                )
                RankedTotpPickerItem(
                    item = item,
                    affinityScore = score,
                    isRecommended = score >= 40
                )
            }
            .sortedWith { a, b ->
                if (a.isRecommended != b.isRecommended) {
                    return@sortedWith if (a.isRecommended) -1 else 1
                }
                if (a.isRecommended && a.affinityScore != b.affinityScore) {
                    return@sortedWith b.affinityScore.compareTo(a.affinityScore)
                }
                val issuerCmp = VaultMatcher.compareIssuerAtoZPinyin(
                    a.item.config.issuer,
                    b.item.config.issuer
                )
                if (issuerCmp != 0) return@sortedWith issuerCmp
                val accCmp = a.item.config.account.lowercase().compareTo(b.item.config.account.lowercase())
                if (accCmp != 0) return@sortedWith accCmp
                a.item.fingerprint.compareTo(b.item.fingerprint)
            }
    }

    val subPromptFontSize = ((dimens.textXs.value + dimens.textSm.value) / 2f).sp

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = LocalAppStrings.current.totpSelectExistingHeader,
            fontSize = subPromptFontSize,
            fontWeight = LaClaveBoldWeight,
            color = muted,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 260.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
            contentPadding = PaddingValues(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(rankedItems, key = { it.item.fingerprint }) { entry ->
                val item = entry.item
                val isSelected = workingFingerprint != null && workingFingerprint == item.fingerprint
                val boundCount = boundCountByFingerprint[item.fingerprint] ?: 0
                val isRecommended = entry.isRecommended
                val s = LocalAppStrings.current
                val displayIssuer = item.config.issuer.ifBlank { s.totpUnnamedIssuer }
                val displayAccount = item.config.account.ifBlank {
                    if (item.config.isHotp) {
                        s.hotpDigitsCounter(item.config.digits, item.config.counter)
                    } else {
                        s.totpDigitsPeriod(item.config.digits, item.config.period)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) accent.copy(alpha = if (isDark) 0.18f else 0.10f) else Color.Transparent)
                        .jellyClickable { onPickItem(item) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (isSelected) accent.copy(alpha = 0.18f) else slotBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (item.config.isHotp) HotpBadgeIcon else TotpBadgeIcon,
                                contentDescription = null,
                                tint = if (isSelected) accent else muted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = displayIssuer,
                                    fontSize = dimens.textSm,
                                    fontWeight = LaClaveBoldWeight,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isRecommended) {
                                    Text(
                                        text = s.totpRecommendedBadge,
                                        fontSize = dimens.textXs,
                                        fontWeight = LaClaveBoldWeight,
                                        color = accent,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(accent.copy(alpha = if (isDark) 0.22f else 0.12f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = displayAccount,
                                fontSize = dimens.textXs,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (boundCount > 0) {
                            Text(
                                text = s.totpBoundCountBadge(boundCount),
                                fontSize = dimens.textXs,
                                fontWeight = LaClaveBoldWeight,
                                color = if (isSelected) accent else muted.copy(alpha = 0.85f),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (isSelected) accent.copy(alpha = if (isDark) 0.20f else 0.12f) else slotBg)
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = s.cdSelected,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun fillFallbackLabels(
    config: TotpConfig,
    accountTitle: String,
    accountName: String
): TotpConfig {
    return config.copy(
        issuer = config.issuer.ifBlank { accountTitle.trim() },
        account = config.account.ifBlank { accountName.trim() }
    )
}

