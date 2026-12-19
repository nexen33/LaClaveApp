package com.jc.laclave.ui.editor

import android.graphics.BlurMaskFilter
import android.graphics.RectF
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.jc.laclave.ui.components.DrawerBottomActionBar
import com.jc.laclave.ui.components.LaClaveHaptics
import com.jc.laclave.ui.components.LaClaveSmoothCheckboxRow
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.PasswordGenConfig
import com.jc.laclave.ui.state.PasswordGenerator
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath

/**
 * 顶部滑入式自定义随机密码生成抽屉：
 * - 与配置自动填充/TOTP 顶部抽屉全项对齐（点击下方区域收回、25dp 边距、U 型呼吸灯与单源磁吸下压）
 * - 内置单/双行 iOS 平滑切换密码展示区、3D 跷跷板加减胶囊、凹槽 27 圆点标尺与外侧拟真防滑把手、2x2 中文字符集选择
 */
@Composable
fun PasswordGeneratorTopDrawer(
    isOpen: Boolean,
    isDark: Boolean,
    accentHex: String?,
    savedConfig: PasswordGenConfig,
    baseSunkTopInRootPx: Float?,
    onSaveConfig: suspend (PasswordGenConfig) -> Unit,
    onCopyPassword: (String) -> Unit,
    onDismiss: () -> Unit,
    onUsePassword: (String) -> Unit,
    onLiveBottomChanged: (Float?) -> Unit,
    onSensitivePasswordVisibleChanged: (Boolean) -> Unit = {},
    onShowAlert: (String) -> Unit
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val dimens = LocalLaClaveDimens.current
    val s = LocalAppStrings.current

    var latchedAccentHex by remember { mutableStateOf(accentHex ?: "#007AFF") }
    LaunchedEffect(accentHex) {
        if (!accentHex.isNullOrBlank()) latchedAccentHex = accentHex
    }
    val accent = parseHexColor(latchedAccentHex, fallback = Color(0xFF007AFF), isDark = isDark)
    val onAccent = onAccentColor(isDark)
    val muted = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
    val drawerBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val dividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF0F0F0)

    var workingConfig by remember { mutableStateOf(savedConfig) }
    var generatedPassword by remember { mutableStateOf(PasswordGenerator.generate(savedConfig)) }
    var showSavedBadge by remember { mutableStateOf(false) }
    var isSavingConfig by remember { mutableStateOf(false) }
    var savedBadgeJob by remember { mutableStateOf<Job?>(null) }
    val checkDrawProgress = remember { Animatable(0f) }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            savedBadgeJob?.cancel()
            showSavedBadge = false
            isSavingConfig = false
            checkDrawProgress.snapTo(0f)
            workingConfig = savedConfig
            generatedPassword = PasswordGenerator.generate(savedConfig)
        } else {
            savedBadgeJob?.cancel()
            showSavedBadge = false
            checkDrawProgress.snapTo(0f)
        }
    }

    LaunchedEffect(isOpen) {
        onSensitivePasswordVisibleChanged(isOpen)
    }
    DisposableEffect(Unit) {
        onDispose {
            onSensitivePasswordVisibleChanged(false)
            onLiveBottomChanged(null)
        }
    }

    fun updateWorkingConfig(next: PasswordGenConfig) {
        if (!next.hasAnyClass) {
            onShowAlert(s.pwdGenMinOneCharsetToast)
            return
        }
        savedBadgeJob?.cancel()
        showSavedBadge = false
        scope.launch { checkDrawProgress.snapTo(0f) }
        workingConfig = next
        generatedPassword = PasswordGenerator.generate(next)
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
                animationSpec = tween(durationMillis = 400, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
            )
        } else if (shouldRender) {
            slideProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 440, easing = CubicBezierEasing(0.32f, 0f, 0.18f, 1f))
            )
            shouldRender = false
            onLiveBottomChanged(null)
        }
    }

    if (!shouldRender) return

    val infiniteTransition = rememberInfiniteTransition(label = "pwd_gen_drawer_glow")
    val glowBreath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pwd_gen_glow_breath"
    )
    val glowAlpha = (0.30f + glowBreath * 0.32f) * slideProgress.value

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val headerTopPad = maxOf(statusBarTop + 4.dp, 45.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(40f)
    ) {
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val gapPx = with(density) { 14.dp.toPx() }
        val minComfortableDp = (472f + (dimens.textBase.value - 18f) * 12f).coerceIn(448f, 496f).dp
        val minComfortablePx = minOf(with(density) { minComfortableDp.toPx() }, screenHeightPx * 0.76f)
        val targetDrawerHeightPx = if (baseSunkTopInRootPx != null && baseSunkTopInRootPx > 0f) {
            (baseSunkTopInRootPx - gapPx).coerceIn(
                minComfortablePx,
                screenHeightPx * 0.76f
            )
        } else {
            maxOf(screenHeightPx * 0.56f, minComfortablePx)
        }
        val targetDrawerHeightDp = with(density) { targetDrawerHeightPx.toDp() }
        val effectiveHeightPx = if (measuredDrawerHeightPx > 0) measuredDrawerHeightPx.toFloat() else targetDrawerHeightPx
        val travelPx = effectiveHeightPx + with(density) { 36.dp.toPx() }
        val drawerOffsetYPx = -travelPx * (1f - slideProgress.value)

        // 点击抽屉下方主编辑区域立即向上收回（对齐配置自动填充与 TOTP 抽屉交互）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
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
                .height(targetDrawerHeightDp)
                .offset { IntOffset(0, drawerOffsetYPx.roundToInt()) }
                .onGloballyPositioned { coords ->
                    if (coords.size.height > 0) {
                        measuredDrawerHeightPx = coords.size.height
                        onLiveBottomChanged(coords.positionInRoot().y + coords.size.height)
                    }
                }
                .drawBehind {
                    if (glowAlpha > 0.01f && size.width > 0f && size.height > 0f) {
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
                    .fillMaxSize()
                    .shadow(elevation = 8.dp, shape = drawerShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = drawerShape,
                color = drawerBg
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 顶栏：25dp 左右边距对齐底栏，主标题 Black 字重对齐 TOTP 抽屉
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 25.dp, end = 25.dp, top = headerTopPad, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ExemptLargeOnlyFontScale {
                            val titleDimens = LocalLaClaveDimens.current
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(titleDimens.iconBase)
                                )
                                Text(
                                    text = s.pwdGenTitle,
                                    fontSize = titleDimens.text2xl,
                                    fontWeight = FontWeight.Black,
                                    color = primaryText,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        val saveFontSize = remember(dimens.textXs, dimens.textSm) {
                            ((dimens.textXs.value + dimens.textSm.value) * 0.5f).sp
                        }
                        AnimatedContent(
                            targetState = showSavedBadge,
                            transitionSpec = {
                                fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                                    fadeOut(tween(140, easing = FastOutSlowInEasing))
                            },
                            label = "pwd_gen_save_badge"
                        ) { saved ->
                            if (saved) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    // 手写轨迹 Ease-Out 对勾
                                    AnimatedCheckmarkPath(
                                        progress = checkDrawProgress.value,
                                        color = accent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = s.pwdGenSaved,
                                        fontSize = saveFontSize,
                                        fontWeight = LaClaveBoldWeight,
                                        color = accent
                                    )
                                }
                            } else {
                                Text(
                                    text = s.pwdGenSaveSettings,
                                    fontSize = saveFontSize,
                                    fontWeight = LaClaveBoldWeight,
                                    color = muted,
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            enabled = isOpen && !isSavingConfig
                                        ) {
                                            val snapshot = workingConfig
                                            isSavingConfig = true
                                            savedBadgeJob?.cancel()
                                            savedBadgeJob = scope.launch {
                                                try {
                                                    onSaveConfig(snapshot)
                                                    LaClaveHaptics.tick(view)
                                                    checkDrawProgress.snapTo(0f)
                                                    showSavedBadge = true
                                                    isSavingConfig = false
                                                    // 先让「已保存」淡入到位，再沿对勾折线手写描边，随后共同维持 700ms
                                                    delay(150L)
                                                    checkDrawProgress.animateTo(
                                                        targetValue = 1f,
                                                        animationSpec = tween(
                                                            durationMillis = 200,
                                                            easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                                                        )
                                                    )
                                                    delay(700L)
                                                    showSavedBadge = false
                                                } finally {
                                                    isSavingConfig = false
                                                }
                                            }
                                        }
                                        .padding(vertical = 4.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    // 主内容工作区：25dp 边距与底栏对齐，内部三板块保持完全一致的均衡垂直间距
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 25.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // 板块 1：无外框透明主题色密码展示区（≤16 单行 / >16 双行 iOS 丝滑切换 + 右侧横向双大按钮）
                        PasswordPreviewBox(
                            password = generatedPassword,
                            accent = accent,
                            primaryText = primaryText,
                            isDark = isDark,
                            enabled = isOpen,
                            onRegenerate = {
                                LaClaveHaptics.tick(view)
                                generatedPassword = PasswordGenerator.generate(workingConfig)
                            },
                            onCopy = { onCopyPassword(generatedPassword) }
                        )

                        // 板块 2：长度调节区（白底 3D 跷跷板纯胶囊加减器 + 平面圆点与锚点短竖刻度条 + 一体式微尖嘴游标）
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = s.pwdGenLength,
                                    fontSize = dimens.textSm,
                                    fontWeight = LaClaveBoldWeight,
                                    color = muted
                                )
                                SeesawLengthStepperCapsule(
                                    length = workingConfig.safeLength,
                                    accent = accent,
                                    muted = muted,
                                    isDark = isDark,
                                    enabled = isOpen,
                                    onStep = { delta ->
                                        val next = (workingConfig.safeLength + delta)
                                            .coerceIn(PasswordGenConfig.MIN_LENGTH, PasswordGenConfig.MAX_LENGTH)
                                        if (next != workingConfig.safeLength) {
                                            LaClaveHaptics.tick(view)
                                            updateWorkingConfig(workingConfig.copy(length = next))
                                        }
                                    }
                                )
                            }
                            FlatDotsLengthSlider(
                                length = workingConfig.safeLength,
                                accent = accent,
                                muted = muted,
                                isDark = isDark,
                                enabled = isOpen,
                                onLengthChange = { nextLen ->
                                    if (nextLen != workingConfig.safeLength) {
                                        LaClaveHaptics.tick(view)
                                        updateWorkingConfig(workingConfig.copy(length = nextLen))
                                    }
                                }
                            )
                        }

                        // 板块 3：包含字符选择区（2x2 中文双列整齐排布）
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = s.pwdGenIncludeChars,
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = muted
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    LaClaveSmoothCheckboxRow(
                                        label = s.pwdGenUpper,
                                        checked = workingConfig.includeUpper,
                                        accentColor = accent,
                                        onAccent = onAccent,
                                        primaryText = primaryText,
                                        mutedText = muted,
                                        enabled = isOpen,
                                        spacing = 8.dp,
                                        onToggle = {
                                            updateWorkingConfig(workingConfig.copy(includeUpper = !workingConfig.includeUpper))
                                        }
                                    )
                                    LaClaveSmoothCheckboxRow(
                                        label = s.pwdGenLower,
                                        checked = workingConfig.includeLower,
                                        accentColor = accent,
                                        onAccent = onAccent,
                                        primaryText = primaryText,
                                        mutedText = muted,
                                        enabled = isOpen,
                                        spacing = 8.dp,
                                        onToggle = {
                                            updateWorkingConfig(workingConfig.copy(includeLower = !workingConfig.includeLower))
                                        }
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    LaClaveSmoothCheckboxRow(
                                        label = s.pwdGenDigits,
                                        checked = workingConfig.includeDigits,
                                        accentColor = accent,
                                        onAccent = onAccent,
                                        primaryText = primaryText,
                                        mutedText = muted,
                                        enabled = isOpen,
                                        spacing = 8.dp,
                                        onToggle = {
                                            updateWorkingConfig(workingConfig.copy(includeDigits = !workingConfig.includeDigits))
                                        }
                                    )
                                    LaClaveSmoothCheckboxRow(
                                        label = s.pwdGenSymbols,
                                        checked = workingConfig.includeSymbols,
                                        accentColor = accent,
                                        onAccent = onAccent,
                                        primaryText = primaryText,
                                        mutedText = muted,
                                        enabled = isOpen,
                                        spacing = 8.dp,
                                        onToggle = {
                                            updateWorkingConfig(workingConfig.copy(includeSymbols = !workingConfig.includeSymbols))
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = dividerColor)
                    DrawerBottomActionBar(
                        isDark = isDark,
                        accentColor = accent,
                        cancelText = s.cancel,
                        confirmText = s.pwdGenUsePassword,
                        confirmEnabled = isOpen,
                        onCancel = onDismiss,
                        onConfirm = { onUsePassword(generatedPassword) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedCheckmarkPath(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    val fullPath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(modifier = modifier) {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0.005f) return@Canvas
        fullPath.reset()
        fullPath.moveTo(size.width * 0.16f, size.height * 0.52f)
        fullPath.lineTo(size.width * 0.42f, size.height * 0.78f)
        fullPath.lineTo(size.width * 0.86f, size.height * 0.26f)

        pathMeasure.setPath(fullPath, false)
        segmentPath.reset()
        pathMeasure.getSegment(0f, pathMeasure.length * p, segmentPath, true)
        drawPath(
            path = segmentPath,
            color = color,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
private fun PasswordPreviewBox(
    password: String,
    accent: Color,
    primaryText: Color,
    isDark: Boolean,
    enabled: Boolean,
    onRegenerate: () -> Unit,
    onCopy: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val previewBg = accent.copy(alpha = if (isDark) 0.14f else 0.09f)
    val actionTileBg = accent.copy(alpha = if (isDark) 0.24f else 0.16f)
    val isTwoLines = password.length > 16
    val line1 = if (isTwoLines) password.substring(0, 16) else password
    val line2 = if (isTwoLines) password.substring(16) else ""
    var latchedLine2 by remember { mutableStateOf(line2) }
    if (line2.isNotEmpty()) latchedLine2 = line2

    val smoothEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val line1OffsetY by animateDpAsState(
        targetValue = if (isTwoLines) (-11).dp else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = smoothEase),
        label = "pwd_line1_offset"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(70.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(previewBg)
            .padding(start = 15.dp, end = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(end = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = line1,
                    fontSize = dimens.textXl,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = LaClaveBoldWeight,
                    color = primaryText,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.offset(y = line1OffsetY)
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = isTwoLines,
                    enter = fadeIn(tween(200, delayMillis = 30, easing = smoothEase)) +
                        slideInVertically(tween(240, easing = smoothEase)) { it / 3 },
                    exit = fadeOut(tween(140, easing = smoothEase)) +
                        slideOutVertically(tween(180, easing = smoothEase)) { it / 3 },
                    modifier = Modifier.offset(y = 11.dp)
                ) {
                    Text(
                        text = if (isTwoLines) line2 else latchedLine2,
                        fontSize = dimens.textXl,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = LaClaveBoldWeight,
                        color = primaryText,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // 右侧横向排布、垂直居中：两按钮间距 10dp 严格等于右按钮到展示区右边沿内边距 10dp
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileActionTileButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = LocalAppStrings.current.cdRegeneratePassword,
                    iconTint = accent,
                    tileBg = actionTileBg,
                    enabled = enabled,
                    onClick = onRegenerate
                )
                TactileActionTileButton(
                    icon = Icons.Rounded.ContentCopy,
                    contentDescription = LocalAppStrings.current.cdCopyPassword,
                    iconTint = accent,
                    tileBg = actionTileBg,
                    enabled = enabled,
                    onClick = onCopy
                )
            }
        }
    }
}

@Composable
private fun TactileActionTileButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    iconTint: Color,
    tileBg: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "pwd_action_tile_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (pressed) 0.72f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "pwd_action_tile_alpha"
    )
    Box(
        modifier = Modifier
            .size(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(RoundedCornerShape(11.dp))
            .background(tileBg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(21.dp)
        )
    }
}

/**
 * 白底纯胶囊 3D 跷跷板长度加减器：
 * - 两端半圆纯胶囊，浅色纯白底 + 极细浅灰边框，位数与加减号使用主题色
 * - 近透视 (cameraDistance = 5f * density) + 绕中心轴 rotationY ±14° 呈现真实单侧下沉跷跷板手感
 * - 到达 6 / 32 极限时对应加减号置灰并禁用该侧按压倾角
 */
@Composable
private fun SeesawLengthStepperCapsule(
    length: Int,
    accent: Color,
    muted: Color,
    isDark: Boolean,
    enabled: Boolean,
    onStep: (Int) -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val density = LocalDensity.current
    val canDecrease = enabled && length > PasswordGenConfig.MIN_LENGTH
    val canIncrease = enabled && length < PasswordGenConfig.MAX_LENGTH

    val minusInteraction = remember { MutableInteractionSource() }
    val plusInteraction = remember { MutableInteractionSource() }
    val minusPressed by minusInteraction.collectIsPressedAsState()
    val plusPressed by plusInteraction.collectIsPressedAsState()
    val latestOnStep = rememberUpdatedState(onStep)
    val latestCanDecrease = rememberUpdatedState(canDecrease)
    val latestCanIncrease = rememberUpdatedState(canIncrease)
    var minusDidRepeat by remember { mutableStateOf(false) }
    var plusDidRepeat by remember { mutableStateOf(false) }

    LaunchedEffect(minusPressed, enabled) {
        if (minusPressed && enabled) {
            minusDidRepeat = false
            delay(360L)
            var intervalMs = 115L
            while (latestCanDecrease.value) {
                minusDidRepeat = true
                latestOnStep.value(-1)
                delay(intervalMs)
                intervalMs = (intervalMs - 5L).coerceAtLeast(90L)
            }
        }
    }
    LaunchedEffect(plusPressed, enabled) {
        if (plusPressed && enabled) {
            plusDidRepeat = false
            delay(360L)
            var intervalMs = 115L
            while (latestCanIncrease.value) {
                plusDidRepeat = true
                latestOnStep.value(1)
                delay(intervalMs)
                intervalMs = (intervalMs - 5L).coerceAtLeast(90L)
            }
        }
    }

    val activeTilt = when {
        minusPressed && canDecrease -> -14f
        plusPressed && canIncrease -> 14f
        else -> 0f
    }
    val isTilting = activeTilt != 0f
    val seesawEase = remember { CubicBezierEasing(0.2f, 0.8f, 0.25f, 1f) }
    val rotY by animateFloatAsState(
        targetValue = activeTilt,
        animationSpec = tween(
            durationMillis = if (isTilting) 85 else 140,
            easing = seesawEase
        ),
        label = "stepper_seesaw_roty"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isTilting) 0.99f else 1f,
        animationSpec = tween(
            durationMillis = if (isTilting) 85 else 140,
            easing = seesawEase
        ),
        label = "stepper_seesaw_scale"
    )

    val capsuleBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White
    val capsuleBorder = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)

    Row(
        modifier = Modifier
            .height(32.dp)
            .graphicsLayer {
                rotationY = rotY
                scaleX = pressScale
                scaleY = pressScale
                transformOrigin = TransformOrigin.Center
                cameraDistance = 5.0f * density.density
            }
            .shadow(
                elevation = if (isDark) 0.dp else 1.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.08f),
                spotColor = Color.Black.copy(alpha = 0.08f)
            )
            .clip(CircleShape)
            .background(capsuleBg)
            .border(1.dp, capsuleBorder, CircleShape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(34.dp)
                .clickable(
                    interactionSource = minusInteraction,
                    indication = null,
                    enabled = canDecrease
                ) {
                    if (minusDidRepeat) {
                        minusDidRepeat = false
                    } else {
                        onStep(-1)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = LocalAppStrings.current.cdDecreaseLength,
                tint = if (canDecrease) accent else muted.copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp)
            )
        }
        Box(
            modifier = Modifier.width(46.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = LocalAppStrings.current.pwdGenLengthUnit(length),
                fontSize = dimens.textSm,
                fontWeight = LaClaveBoldWeight,
                color = accent,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(34.dp)
                .clickable(
                    interactionSource = plusInteraction,
                    indication = null,
                    enabled = canIncrease
                ) {
                    if (plusDidRepeat) {
                        plusDidRepeat = false
                    } else {
                        onStep(1)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = LocalAppStrings.current.cdIncreaseLength,
                tint = if (canIncrease) accent else muted.copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * 平面圆点标尺 + 一体式微尖嘴胶囊游标 + 6 / 32 端点标识（6 .. 32）：
 * - 上半区平面胶囊轨道无内凹阴影，8 / 16 / 24 锚点绘制与圆点同宽度的圆角短竖线
 * - 下半区单条闭环路径绘制微尖嘴胶囊游标与 3 道竖向防滑纹
 * - 6 与 32 分别对齐轨道左右端点并与游标胶囊主体（不含尖嘴）垂直居中
 */
@Composable
private fun FlatDotsLengthSlider(
    length: Int,
    accent: Color,
    muted: Color,
    isDark: Boolean,
    enabled: Boolean,
    onLengthChange: (Int) -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val sliderDesc = LocalAppStrings.current.cdLengthSlider(length)
    val minLen = PasswordGenConfig.MIN_LENGTH
    val maxLen = PasswordGenConfig.MAX_LENGTH
    val totalSteps = maxLen - minLen // 26 intervals (27 positions)
    val anchorValues = remember { setOf(8, 16, 24) }

    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf((length - minLen).toFloat() / totalSteps) }
    val targetFraction = (length - minLen).toFloat() / totalSteps
    val animatedFraction by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else targetFraction,
        animationSpec = tween(durationMillis = if (isDragging) 0 else 140, easing = FastOutSlowInEasing),
        label = "flat_dots_fraction"
    )
    val currentFraction = if (isDragging) dragFraction else animatedFraction

    val trackBg = if (isDark) Color(0xFF1E2128) else Color(0xFFF8F9FB)
    val trackBorder = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE2E4EC)
    val handleBg = if (isDark) Color(0xFF2B2F3A) else Color.White
    val handleBorder = if (isDark) MaterialTheme.colorScheme.outline else Color(0xFFD6D8E2)
    val gripColor = muted.copy(alpha = if (isDark) 0.72f else 0.50f)
    val normalDotUnpassed = muted.copy(alpha = if (isDark) 0.34f else 0.28f)
    val thumbPath = remember { Path() }
    val shadowPath = remember { Path() }

    // 游标接近最左 / 最右端点时平滑淡出对应 6 / 32 数字防遮挡重叠
    val leftEndpointAlpha = ((currentFraction - 0.10f) / 0.08f).coerceIn(0f, 1f)
    val rightEndpointAlpha = ((0.90f - currentFraction) / 0.08f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .semantics {
                contentDescription = sliderDesc
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = length.toFloat(),
                    range = minLen.toFloat()..maxLen.toFloat(),
                    steps = totalSteps - 1
                )
                setProgress { value ->
                    val next = value.roundToInt().coerceIn(minLen, maxLen)
                    onLengthChange(next)
                    true
                }
            }
            .onSizeChanged { size ->
                if (size.width > 0) trackWidthPx = size.width.toFloat()
            }
            .pointerInput(enabled, minLen, maxLen) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val pad = 12.dp.toPx()
                    val usable = (trackWidthPx - pad * 2f).coerceAtLeast(1f)
                    val frac = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                    val next = (minLen + (frac * totalSteps).roundToInt()).coerceIn(minLen, maxLen)
                    onLengthChange(next)
                }
            }
            .pointerInput(enabled, minLen, maxLen) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        isDragging = true
                        val pad = 12.dp.toPx()
                        val usable = (trackWidthPx - pad * 2f).coerceAtLeast(1f)
                        dragFraction = ((startOffset.x - pad) / usable).coerceIn(0f, 1f)
                        val next = (minLen + (dragFraction * totalSteps).roundToInt()).coerceIn(minLen, maxLen)
                        onLengthChange(next)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val pad = 12.dp.toPx()
                        val usable = (trackWidthPx - pad * 2f).coerceAtLeast(1f)
                        dragFraction = (dragFraction + dragAmount / usable).coerceIn(0f, 1f)
                        val next = (minLen + (dragFraction * totalSteps).roundToInt()).coerceIn(minLen, maxLen)
                        onLengthChange(next)
                    }
                )
            }
    ) {
        // 6 与 32 标识：以 24.dp 固定宽盒子居中（几何中心恒定为 12.dp / width-12.dp），严格对齐首尾圆点并与游标胶囊主体垂直居中
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 24.dp)
                .width(24.dp)
                .height(19.5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = minLen.toString(),
                fontSize = dimens.textXs,
                fontWeight = FontWeight.Medium,
                color = muted.copy(alpha = 0.72f * leftEndpointAlpha),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 24.dp)
                .width(24.dp)
                .height(19.5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = maxLen.toString(),
                fontSize = dimens.textXs,
                fontWeight = FontWeight.Medium,
                color = muted.copy(alpha = 0.72f * rightEndpointAlpha),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                maxLines = 1
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = 12.dp.toPx()
            val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
            val trackTopY = 0.5.dp.toPx()
            val trackH = 17.5.dp.toPx()
            val trackCenterY = trackTopY + trackH / 2f
            val trackRadius = CornerRadius(trackH / 2f, trackH / 2f)
            val needleX = padX + usableW * currentFraction

            // 1. 干净平面胶囊刻度条（无内凹阴影）
            drawRoundRect(
                color = trackBg,
                topLeft = Offset(0.5.dp.toPx(), trackTopY),
                size = Size(size.width - 1.dp.toPx(), trackH),
                cornerRadius = trackRadius
            )
            drawRoundRect(
                color = trackBorder,
                topLeft = Offset(0.5.dp.toPx(), trackTopY),
                size = Size(size.width - 1.dp.toPx(), trackH),
                cornerRadius = trackRadius,
                style = Stroke(width = 1.dp.toPx())
            )

            // 2. 27 个刻度：普通为圆点，8 / 16 / 24 为与圆点同宽度的两端圆角短竖刻度线
            val dotRadius = 1.8.dp.toPx()
            val tickStrokeW = dotRadius * 2f
            val tickHalfBody = 2.0.dp.toPx() // 加上两端半圆帽后总高度约 7.6dp
            val anchorUnpassed = accent.copy(alpha = if (isDark) 0.52f else 0.45f)
            for (step in 0..totalSteps) {
                val value = minLen + step
                val x = padX + usableW * (step.toFloat() / totalSteps)
                val isAnchor = value in anchorValues
                val isSelected = value == length
                val passed = x <= needleX + 0.5f
                val itemColor = when {
                    isSelected -> accent
                    isAnchor && passed -> accent
                    isAnchor -> anchorUnpassed
                    passed -> accent.copy(alpha = 0.60f)
                    else -> normalDotUnpassed
                }
                if (isAnchor) {
                    drawLine(
                        color = itemColor,
                        start = Offset(x, trackCenterY - tickHalfBody),
                        end = Offset(x, trackCenterY + tickHalfBody),
                        strokeWidth = tickStrokeW,
                        cap = StrokeCap.Round
                    )
                } else {
                    drawCircle(
                        color = itemColor,
                        radius = dotRadius,
                        center = Offset(x, trackCenterY)
                    )
                }
            }

            // 3. 一体式微尖嘴胶囊游标（单条闭环平滑路径）
            val bodyTop = 24.dp.toPx()
            val bodyH = 19.5.dp.toPx()
            val bodyBottom = bodyTop + bodyH
            val bodyW = 36.dp.toPx()
            val r = bodyH / 2f
            val handleLeft = (needleX - bodyW / 2f).coerceIn(0.5.dp.toPx(), size.width - bodyW - 0.5.dp.toPx())
            val handleRight = handleLeft + bodyW
            val tipHalfW = 5.2.dp.toPx()
            val tipY = 19.2.dp.toPx()
            val tipX = needleX.coerceIn(handleLeft + r + 2.dp.toPx(), handleRight - r - 2.dp.toPx())

            fun buildThumbPath(target: Path, offsetY: Float) {
                target.reset()
                val top = bodyTop + offsetY
                val bottom = bodyBottom + offsetY
                val apexY = tipY + offsetY
                target.moveTo(handleLeft + r, top)
                target.lineTo((tipX - tipHalfW).coerceAtLeast(handleLeft + r), top)
                target.cubicTo(
                    tipX - 2.1.dp.toPx(), top,
                    tipX - 1.3.dp.toPx(), apexY,
                    tipX, apexY
                )
                target.cubicTo(
                    tipX + 1.3.dp.toPx(), apexY,
                    tipX + 2.1.dp.toPx(), top,
                    (tipX + tipHalfW).coerceAtMost(handleRight - r), top
                )
                target.lineTo(handleRight - r, top)
                target.arcTo(
                    rect = Rect(handleRight - 2f * r, top, handleRight, bottom),
                    startAngleDegrees = -90f,
                    sweepAngleDegrees = 180f,
                    forceMoveTo = false
                )
                target.lineTo(handleLeft + r, bottom)
                target.arcTo(
                    rect = Rect(handleLeft, top, handleLeft + 2f * r, bottom),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = 180f,
                    forceMoveTo = false
                )
                target.close()
            }

            buildThumbPath(shadowPath, 1.2.dp.toPx())
            drawPath(
                path = shadowPath,
                color = Color.Black.copy(alpha = if (isDark) 0.28f else 0.08f)
            )
            buildThumbPath(thumbPath, 0f)
            drawPath(path = thumbPath, color = handleBg)
            drawPath(
                path = thumbPath,
                color = if (isDragging) accent else handleBorder,
                style = Stroke(
                    width = if (isDragging) 1.3.dp.toPx() else 1.dp.toPx(),
                    join = StrokeJoin.Round
                )
            )

            // 胶囊主体正中 3 道精细竖向拖拽防滑纹
            val gripCenterX = handleLeft + bodyW / 2f
            val gripGap = 4.5.dp.toPx()
            val gripTop = bodyTop + 5.2.dp.toPx()
            val gripBottom = bodyBottom - 5.2.dp.toPx()
            for (i in -1..1) {
                val gx = gripCenterX + i * gripGap
                drawLine(
                    color = if (isDragging) accent.copy(alpha = 0.85f) else gripColor,
                    start = Offset(gx, gripTop),
                    end = Offset(gx, gripBottom),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
