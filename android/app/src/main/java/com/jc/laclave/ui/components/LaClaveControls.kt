package com.jc.laclave.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.i18n.langTextFade
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 1:1 复刻原版 .btn-jelly 按压果冻回弹动效，并彻底禁用灰色水波纹
 */
fun Modifier.jellyClickable(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "jelly_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * 1:1 复刻原版无勾纯白滑块开关
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LaClaveSwitch(
    checked: Boolean,
    activeColor: Color,
    isDark: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDisabledClick: (() -> Unit)? = null,
    preAdaptedColor: Boolean = false
) {
    val view = LocalView.current
    val resolvedActiveColor = if (preAdaptedColor) activeColor else adaptAccentColor(activeColor, isDark)
    val offTrackColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerHighest else Color(0xFFE5E5EA)
    val disabledTrackColor = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color(0xFFE5E5EA)
    val checkedProgress by animateFloatAsState(
        targetValue = if (checked && enabled) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "switch_track_prog"
    )
    val trackColor = if (!enabled) disabledTrackColor else lerp(offTrackColor, resolvedActiveColor, checkedProgress)
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = tween(durationMillis = 220, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)),
        label = "switch_thumb"
    )

    Box(
        modifier = modifier
            .size(width = 50.dp, height = 28.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (enabled) {
                    LaClaveHaptics.tick(view)
                    onCheckedChange(!checked)
                } else {
                    onDisabledClick?.invoke()
                }
            }
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .shadow(elevation = 3.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(if (isDark) Color(0xFFF5F7FA) else Color.White)
        )
    }
}

/**
 * 1:1 复刻原版滑动胶囊分段控制器
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LaClaveSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    activeTextColor: Color,
    isDark: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    cornerRadius: Dp = 10.dp,
    innerPadding: Dp = 2.dp,
    fontSize: TextUnit? = null,
    trackColor: Color = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F5),
    thumbColor: Color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White,
    borderColor: Color? = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA),
    preAdaptedColor: Boolean = false
) {
    val dimens = LocalLaClaveDimens.current
    val view = LocalView.current
    val resolvedFontSize = fontSize ?: dimens.textSm
    val hasSelection = selectedIndex in options.indices
    var lastValidIndex by remember { mutableIntStateOf(if (hasSelection) selectedIndex else 0) }
    if (hasSelection) {
        lastValidIndex = selectedIndex
    }
    val thumbAlpha by animateFloatAsState(
        targetValue = if (hasSelection) 1f else 0f,
        animationSpec = tween(250),
        label = "seg_alpha"
    )

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(trackColor)
            .then(
                if (borderColor != null) Modifier.border(1.dp, borderColor, RoundedCornerShape(cornerRadius))
                else Modifier
            )
            .padding(innerPadding)
    ) {
        val segWidth = maxWidth / options.size.coerceAtLeast(1)
        val thumbOffset by animateDpAsState(
            targetValue = segWidth * lastValidIndex,
            animationSpec = tween(durationMillis = 300, easing = CubicBezierEasing(0.25f, 0.8f, 0.25f, 1f)),
            label = "seg_offset"
        )

        Surface(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segWidth)
                .fillMaxHeight()
                .alpha(thumbAlpha),
            shape = RoundedCornerShape((cornerRadius - innerPadding).coerceAtLeast(4.dp)),
            color = thumbColor,
            shadowElevation = if (isDark) 0.dp else 4.dp
        ) {}

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, label ->
                val isSelected = idx == selectedIndex
                val resolvedActiveText = if (preAdaptedColor) activeTextColor else adaptAccentColor(activeTextColor, isDark)
                val inactiveText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
                val selectProg by animateFloatAsState(
                    targetValue = if (isSelected) 1f else 0f,
                    animationSpec = tween(200),
                    label = "seg_text_prog"
                )
                val textColor = lerp(inactiveText, resolvedActiveText, selectProg)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (selectedIndex != idx) {
                                LaClaveHaptics.tick(view)
                            }
                            onSelect(idx)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = resolvedFontSize,
                        fontWeight = LaClaveBoldWeight,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.langTextFade()
                    )
                }
            }
        }
    }
}

/**
 * 1:1 复刻原版无浮动标签纯圆角方框输入框
 */
@Composable
fun LaClaveInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    isError: Boolean = false,
    autoFocus: Boolean = false,
    cornerRadius: Dp = 14.dp,
    minHeight: Dp = 51.dp,
    maxHeight: Dp = Dp.Unspecified,
    fontSize: TextUnit? = null,
    fontWeight: FontWeight = FontWeight.Normal,
    fontFamily: FontFamily = FontFamily.Default,
    textAlign: TextAlign = TextAlign.Start,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    internalScroll: Boolean = false,
    externalScrollState: ScrollState? = null,
    verticalPadding: Dp = Dp.Unspecified,
    fixedSingleLineTextHeight: Dp = Dp.Unspecified,
    placeholderColor: Color? = null,
    placeholderFontSize: TextUnit? = null,
    trailingContent: (@Composable BoxScope.() -> Unit)? = null,
    trailingReservedPadding: Dp = 0.dp
) {
    val dimens = LocalLaClaveDimens.current
    val resolvedFontSize = fontSize ?: dimens.textBase
    val inputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            delay(80L)
            inputFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    val bgColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
    val borderColor = when {
        isError -> if (isDark) MaterialTheme.colorScheme.error else Color(0xFFFF3B30)
        isDark -> MaterialTheme.colorScheme.outlineVariant
        else -> Color(0xFFE5E5EA)
    }
    val textColor = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
    val resolvedPlaceholderColor = placeholderColor ?: if (isDark) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    } else {
        Color(0xFF8E8E93)
    }
    val scrollState = if (internalScroll) (externalScrollState ?: rememberScrollState()) else null
    val stretchOverscroll = if (internalScroll) remember { Animatable(0f) } else null
    val scrollScope = if (internalScroll) rememberCoroutineScope() else null
    if (internalScroll && scrollState != null && stretchOverscroll != null) {
        LaunchedEffect(scrollState.isScrollInProgress) {
            if (!scrollState.isScrollInProgress && stretchOverscroll.value != 0f) {
                stretchOverscroll.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
            }
        }
    }
    val nestedScrollConnection = if (internalScroll && scrollState != null && stretchOverscroll != null && scrollScope != null) {
        remember(scrollState) {
            object : NestedScrollConnection {
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (scrollState.maxValue > 0 && available.y != 0f) {
                        if (source == NestedScrollSource.UserInput) {
                            val next = (stretchOverscroll.value + available.y * 0.35f).coerceIn(-160f, 160f)
                            scrollScope.launch { stretchOverscroll.snapTo(next) }
                        }
                        // 内部可滚动时消费垂直余量，防止溢出误触发外层表单整体滚动
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    if (stretchOverscroll.value != 0f) {
                        stretchOverscroll.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                    }
                    return if (scrollState.maxValue > 0 && available.y != 0f) {
                        Velocity(0f, available.y)
                    } else {
                        Velocity.Zero
                    }
                }
            }
        }
    } else null
    val fillBoundedHeight = internalScroll && maxHeight == Dp.Unspecified

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight, max = maxHeight)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(cornerRadius))
            .then(
                if (internalScroll && scrollState != null && stretchOverscroll != null) {
                    Modifier.drawWithContent {
                        drawContent()
                        val maxScroll = scrollState.maxValue.toFloat()
                        if (maxScroll > 0f) {
                            val verticalMargin = 8.dp.toPx()
                            val rightMargin = 4.dp.toPx()
                            val barWidth = 3.dp.toPx()
                            val trackHeight = (size.height - verticalMargin * 2f).coerceAtLeast(12f)
                            val thumbRatio = (size.height / (size.height + maxScroll)).coerceIn(0.14f, 1f)
                            val baseHeight = (trackHeight * thumbRatio).coerceAtLeast(22.dp.toPx())
                            val stretch = stretchOverscroll.value
                            val compress = 1f - (abs(stretch) / 160f).coerceIn(0f, 0.45f)
                            val thumbHeight = (baseHeight * compress).coerceAtLeast(12.dp.toPx())
                            val progress = (scrollState.value.toFloat() / maxScroll).coerceIn(0f, 1f)
                            val thumbY = when {
                                stretch > 1f -> verticalMargin
                                stretch < -1f -> size.height - verticalMargin - thumbHeight
                                else -> verticalMargin + (trackHeight - thumbHeight) * progress
                            }
                            val isActive = scrollState.isScrollInProgress || abs(stretch) > 1f
                            val barColor = if (isDark) {
                                Color.White.copy(alpha = if (isActive) 0.48f else 0.28f)
                            } else {
                                Color.Black.copy(alpha = if (isActive) 0.38f else 0.22f)
                            }
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(size.width - rightMargin - barWidth, thumbY),
                                size = Size(barWidth, thumbHeight),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            )
                        }
                    }
                } else Modifier
            ),
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    ) {
        val density = LocalDensity.current
        val fixedSingleLineHeightSp = if (singleLine && fixedSingleLineTextHeight != Dp.Unspecified) {
            with(density) { fixedSingleLineTextHeight.toSp() }
        } else {
            TextUnit.Unspecified
        }
        val baseTextStyle = TextStyle(
            fontSize = resolvedFontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            textAlign = textAlign,
            color = textColor
        )
        val resolvedTextStyle = if (fixedSingleLineHeightSp != TextUnit.Unspecified) {
            LocalTextStyle.current.merge(baseTextStyle.copy(lineHeight = fixedSingleLineHeightSp))
        } else {
            baseTextStyle
        }
        val resolvedVerticalPadding = if (verticalPadding != Dp.Unspecified) {
            verticalPadding
        } else if (singleLine) {
            12.dp
        } else {
            14.dp
        }
        val resolvedCursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
        val inputModifier = Modifier
            .fillMaxWidth()
            .then(if (fillBoundedHeight) Modifier.fillMaxHeight() else Modifier)
            .focusRequester(inputFocusRequester)

        val renderDecoration: @Composable (Boolean, @Composable () -> Unit) -> Unit = { isEmptyNow, innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fillBoundedHeight) Modifier.fillMaxHeight() else Modifier)
                    .then(
                        if (internalScroll && scrollState != null && nestedScrollConnection != null) {
                            Modifier
                                .nestedScroll(nestedScrollConnection)
                                .verticalScroll(scrollState)
                        } else Modifier
                    )
                    .padding(
                        start = 14.dp,
                        end = 14.dp + trailingReservedPadding,
                        top = resolvedVerticalPadding,
                        bottom = resolvedVerticalPadding
                    )
                    .then(
                        if (singleLine && fixedSingleLineTextHeight != Dp.Unspecified) {
                            Modifier.height(fixedSingleLineTextHeight)
                        } else Modifier
                    ),
                contentAlignment = when {
                    textAlign == TextAlign.Center -> Alignment.Center
                    singleLine -> Alignment.CenterStart
                    else -> Alignment.TopStart
                }
            ) {
                if (isEmptyNow) {
                    Text(
                        text = placeholder,
                        fontSize = placeholderFontSize ?: resolvedFontSize,
                        fontFamily = fontFamily,
                        textAlign = textAlign,
                        lineHeight = fixedSingleLineHeightSp,
                        maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                        color = resolvedPlaceholderColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                innerTextField()
            }
        }

        // 单行明文或密码场景使用 TextField v2 / BasicSecureTextField 共享状态，支持长文本拖动光标自动滚屏且显隐切换不丢光标
        val isPasswordMasked = visualTransformation is PasswordVisualTransformation
        val useTextFieldV2 = singleLine && (visualTransformation == VisualTransformation.None || isPasswordMasked)
        if (useTextFieldV2) {
            val textFieldState = rememberTextFieldState(initialText = value)
            val latestValue by rememberUpdatedState(value)
            val latestOnValueChange by rememberUpdatedState(onValueChange)
            LaunchedEffect(textFieldState) {
                snapshotFlow { textFieldState.text.toString() to (textFieldState.composition != null) }
                    .collect { (text, isComposing) ->
                        if (text != latestValue) {
                            latestOnValueChange(text)
                            // 非拼音组词态下若外部受控校验拒绝了本次输入（value 未同步更新），下一帧立即回滚防脱节叠加
                            if (!isComposing) {
                                withFrameNanos { }
                                if (textFieldState.composition == null &&
                                    textFieldState.text.toString() == text &&
                                    text != latestValue
                                ) {
                                    textFieldState.setTextAndPlaceCursorAtEnd(latestValue)
                                }
                            }
                        }
                    }
            }
            LaunchedEffect(value) {
                if (textFieldState.text.toString() != value) {
                    textFieldState.setTextAndPlaceCursorAtEnd(value)
                }
            }
            val bridgedActionHandler = remember(keyboardActions, keyboardOptions.imeAction) {
                val callback = when (keyboardOptions.imeAction) {
                    ImeAction.Done -> keyboardActions.onDone
                    ImeAction.Go -> keyboardActions.onGo
                    ImeAction.Next -> keyboardActions.onNext
                    ImeAction.Previous -> keyboardActions.onPrevious
                    ImeAction.Search -> keyboardActions.onSearch
                    ImeAction.Send -> keyboardActions.onSend
                    else -> keyboardActions.onDone
                }
                callback?.let { cb ->
                    KeyboardActionHandler { performDefaultAction ->
                        val scope = object : KeyboardActionScope {
                            override fun defaultKeyboardAction(imeAction: ImeAction) {
                                performDefaultAction()
                            }
                        }
                        cb.invoke(scope)
                    }
                }
            }
            if (isPasswordMasked) {
                BasicSecureTextField(
                    state = textFieldState,
                    enabled = enabled,
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    keyboardOptions = keyboardOptions,
                    onKeyboardAction = bridgedActionHandler,
                    textStyle = resolvedTextStyle,
                    cursorBrush = resolvedCursorBrush,
                    decorator = { innerTextField -> renderDecoration(textFieldState.text.isEmpty(), innerTextField) },
                    modifier = inputModifier
                )
            } else {
                BasicTextField(
                    state = textFieldState,
                    enabled = enabled,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = keyboardOptions,
                    onKeyboardAction = bridgedActionHandler,
                    textStyle = resolvedTextStyle,
                    cursorBrush = resolvedCursorBrush,
                    decorator = { innerTextField -> renderDecoration(textFieldState.text.isEmpty(), innerTextField) },
                    modifier = inputModifier
                )
            }
        } else {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                textStyle = resolvedTextStyle,
                cursorBrush = resolvedCursorBrush,
                decorationBox = { innerTextField -> renderDecoration(value.isEmpty(), innerTextField) },
                modifier = inputModifier
            )
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * 1:1 复刻原版全屏暗色半透明居中/偏上卡片容器，支持原地微缩进出场与系统返回键拦截
 */
@Composable
fun LaClaveModalContainer(
    isDark: Boolean,
    onDismiss: () -> Unit,
    visible: Boolean = true,
    dismissOnBackdrop: Boolean = true,
    dismissOnBackPress: Boolean = true,
    maxWidth: Dp = 340.dp,
    widthFraction: Float = 0.85f,
    cornerRadius: Dp = 24.dp,
    topOffsetFraction: Float? = null,
    contentPadding: Dp = 25.dp,
    verticalPadding: Dp = contentPadding,
    content: @Composable ColumnScope.() -> Unit
) {
    var shouldRender by remember { mutableStateOf(visible) }
    val progress = remember { Animatable(if (visible) 1f else 0f) }

    LaunchedEffect(visible) {
        if (visible) {
            shouldRender = true
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
            )
        } else if (shouldRender) {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 180, easing = CubicBezierEasing(0.25f, 1f, 0.5f, 1f))
            )
            shouldRender = false
        }
    }

    if (!shouldRender) return

    BackHandler(enabled = visible && dismissOnBackPress) { onDismiss() }

    val p = progress.value.coerceIn(0f, 1f)
    val cardScale = if (visible) 0.92f + 0.08f * p else 0.94f + 0.06f * p

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(90f)
            .background(Color.Black.copy(alpha = 0.6f * p))
            .imePadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (visible && dismissOnBackdrop) onDismiss()
            },
        contentAlignment = if (topOffsetFraction != null) Alignment.TopCenter else Alignment.Center
    ) {
        val topPad = if (topOffsetFraction != null) maxHeight * topOffsetFraction else 0.dp
        ExemptLargeOnlyFontScale {
            Surface(
                modifier = Modifier
                    .padding(top = topPad)
                    .fillMaxWidth(widthFraction)
                    .widthIn(max = maxWidth)
                    .graphicsLayer {
                        alpha = p
                        scaleX = cardScale
                        scaleY = cardScale
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = RoundedCornerShape(cornerRadius),
                color = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White,
                border = if (isDark) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                shadowElevation = 20.dp * p
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = contentPadding, vertical = verticalPadding),
                    content = content
                )
            }
        }
    }
}

/**
 * 统一复用的原版双按钮确认弹窗 (消除各处 AlertDialog)
 */
@Composable
fun LaClaveConfirmDialog(
    isDark: Boolean,
    title: String,
    confirmText: String,
    confirmColor: Color,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    visible: Boolean = true,
    icon: ImageVector? = null,
    iconTint: Color = confirmColor,
    message: String? = null,
    extraContent: (@Composable () -> Unit)? = null
) {
    val dimens = LocalLaClaveDimens.current
    val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
    val resolvedConfirmColor = adaptAccentColor(confirmColor, isDark)
    val resolvedIconTint = adaptAccentColor(iconTint, isDark)
    val mutedText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)

    LaClaveModalContainer(
        isDark = isDark,
        visible = visible,
        onDismiss = onDismiss,
        widthFraction = 0.80f,
        maxWidth = 320.dp,
        cornerRadius = 20.dp,
        contentPadding = 24.dp
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedIconTint,
                modifier = Modifier
                    .size(dimens.iconXl)
                    .align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(10.dp))
        }
        Text(
            text = title,
            fontSize = dimens.textLg,
            fontWeight = LaClaveBoldWeight,
            color = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = message,
                fontSize = dimens.textSm,
                color = mutedText,
                textAlign = TextAlign.Center,
                lineHeight = dimens.textSm * 1.5f,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (extraContent != null) {
            extraContent()
        }
        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(cancelBg)
                    .jellyClickable(enabled = visible, onClick = onDismiss)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = LocalAppStrings.current.cancel,
                    fontSize = dimens.textBase,
                    fontWeight = LaClaveBoldWeight,
                    color = mutedText
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .shadow(8.dp, RoundedCornerShape(12.dp), ambientColor = resolvedConfirmColor, spotColor = resolvedConfirmColor)
                    .clip(RoundedCornerShape(12.dp))
                    .background(resolvedConfirmColor)
                    .jellyClickable(enabled = visible, onClick = onConfirm)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = confirmText,
                    fontSize = dimens.textBase,
                    fontWeight = LaClaveBoldWeight,
                    color = onAccentColor(isDark)
                )
            }
        }
    }
}

/**
 * 无缩放质感缓动复选框行：
 * - 复选框底色与边框按 160ms 同色相缓动填充，对勾延迟 35ms 随 180ms 淡入
 * - 标签通过隐藏粗体占位锁定最大宽度，细体与粗体双层交叉淡入淡出，彻底杜绝频闪与右侧排版挤压
 * - 支持可选右侧固定细体必填标记（如 "✱"），不随勾选状态变化
 */
@Composable
fun LaClaveSmoothCheckboxRow(
    label: String,
    checked: Boolean,
    accentColor: Color,
    onAccent: Color,
    primaryText: Color,
    mutedText: Color,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    fontSize: TextUnit = TextUnit.Unspecified,
    trailingRequiredMark: String? = null
) {
    val dimens = LocalLaClaveDimens.current
    val resolvedFontSize = if (fontSize == TextUnit.Unspecified) dimens.textSm else fontSize
    val bgProg by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "smooth_cb_bg"
    )
    val fgProg by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(
            durationMillis = 180,
            delayMillis = if (checked) 35 else 0,
            easing = FastOutSlowInEasing
        ),
        label = "smooth_cb_fg"
    )
    val textProg by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "smooth_cb_text"
    )

    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onToggle
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(accentColor.copy(alpha = bgProg))
                .border(
                    width = 1.5.dp,
                    color = lerp(mutedText, accentColor, bgProg),
                    shape = RoundedCornerShape(5.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (fgProg > 0.01f) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = onAccent.copy(alpha = fgProg),
                    modifier = Modifier.size(12.5.dp)
                )
            }
        }
        Spacer(Modifier.width(spacing))
        Box(contentAlignment = Alignment.CenterStart) {
            // 隐藏粗体占位锁定最大宽度，避免细体与粗体切换时挤压相邻元素
            Text(
                text = label,
                fontSize = resolvedFontSize,
                fontWeight = LaClaveBoldWeight,
                color = Color.Transparent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (textProg < 0.99f) {
                Text(
                    text = label,
                    fontSize = resolvedFontSize,
                    fontWeight = FontWeight.Normal,
                    color = mutedText.copy(alpha = (1f - textProg).coerceIn(0f, 1f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (textProg > 0.01f) {
                Text(
                    text = label,
                    fontSize = resolvedFontSize,
                    fontWeight = LaClaveBoldWeight,
                    color = primaryText.copy(alpha = textProg.coerceIn(0f, 1f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!trailingRequiredMark.isNullOrEmpty()) {
            Spacer(Modifier.weight(1f))
            Text(
                text = trailingRequiredMark,
                fontSize = resolvedFontSize,
                fontWeight = FontWeight.Normal,
                color = mutedText,
                maxLines = 1
            )
        }
    }
}
