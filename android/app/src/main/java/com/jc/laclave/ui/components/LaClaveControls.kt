package com.jc.laclave.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import kotlinx.coroutines.delay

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
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else if (isDark) Color(0xFF444444) else Color(0xFFE5E5EA),
        label = "switch_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "switch_thumb"
    )

    Box(
        modifier = modifier
            .size(width = 50.dp, height = 28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .shadow(elevation = 3.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(Color.White)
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
    trackColor: Color = if (isDark) Color(0xFF000000) else Color(0xFFF5F5F5),
    thumbColor: Color = if (isDark) Color(0xFF333333) else Color.White,
    borderColor: Color? = if (isDark) Color(0xFF333333) else Color(0xFFE5E5EA)
) {
    val dimens = LocalLaClaveDimens.current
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
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) activeTextColor else Color(0xFF8E8E93),
                    animationSpec = tween(200),
                    label = "seg_text"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = resolvedFontSize,
                        fontWeight = LaClaveBoldWeight,
                        color = textColor,
                        maxLines = 1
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
    fontSize: TextUnit? = null,
    fontWeight: FontWeight = FontWeight.Normal,
    fontFamily: FontFamily = FontFamily.Default,
    textAlign: TextAlign = TextAlign.Start,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    internalScroll: Boolean = false,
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
    val bgColor = if (isDark) Color.Black else Color(0xFFF5F5F7)
    val borderColor = when {
        isError -> Color(0xFFFF3B30)
        isDark -> Color(0xFF444444)
        else -> Color(0xFFE5E5EA)
    }
    val textColor = if (isDark) Color.White else Color.Black

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(cornerRadius)),
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            textStyle = TextStyle(
                fontSize = resolvedFontSize,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                textAlign = textAlign,
                color = textColor
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (internalScroll) Modifier.fillMaxHeight().verticalScroll(rememberScrollState()) else Modifier)
                        .padding(
                            start = 14.dp,
                            end = 14.dp + trailingReservedPadding,
                            top = if (singleLine) 12.dp else 14.dp,
                            bottom = if (singleLine) 12.dp else 14.dp
                        ),
                    contentAlignment = when {
                        textAlign == TextAlign.Center -> Alignment.Center
                        singleLine -> Alignment.CenterStart
                        else -> Alignment.TopStart
                    }
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = resolvedFontSize,
                            fontFamily = fontFamily,
                            textAlign = textAlign,
                            color = Color(0xFF8E8E93),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    innerTextField()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (internalScroll) Modifier.fillMaxHeight() else Modifier)
                .focusRequester(inputFocusRequester)
        )
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * 1:1 复刻原版全屏暗色半透明居中/偏上卡片容器，自带系统返回键拦截
 */
@Composable
fun LaClaveModalContainer(
    isDark: Boolean,
    onDismiss: () -> Unit,
    dismissOnBackdrop: Boolean = true,
    dismissOnBackPress: Boolean = true,
    maxWidth: Dp = 340.dp,
    widthFraction: Float = 0.85f,
    cornerRadius: Dp = 24.dp,
    topOffsetFraction: Float? = null,
    slideDownEnter: Boolean = false,
    contentPadding: Dp = 25.dp,
    verticalPadding: Dp = contentPadding,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(enabled = dismissOnBackPress) { onDismiss() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(90f)
            .background(Color.Black.copy(alpha = 0.6f))
            .imePadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (dismissOnBackdrop) onDismiss()
            },
        contentAlignment = if (topOffsetFraction != null) Alignment.TopCenter else Alignment.Center
    ) {
        val topPad = if (topOffsetFraction != null) maxHeight * topOffsetFraction else 0.dp
        ExemptLargeOnlyFontScale {
            AnimatedVisibility(
                visible = true,
                enter = if (slideDownEnter) {
                    fadeIn(tween(350)) + slideInVertically(tween(550)) { -80 }
                } else {
                    fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.9f)
                }
            ) {
                Surface(
                    modifier = Modifier
                        .padding(top = topPad)
                        .fillMaxWidth(widthFraction)
                        .widthIn(max = maxWidth)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {},
                    shape = RoundedCornerShape(cornerRadius),
                    color = if (isDark) Color(0xFF1C1C1E) else Color.White,
                    shadowElevation = 20.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = contentPadding, vertical = verticalPadding),
                        content = content
                    )
                }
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
    icon: ImageVector? = null,
    iconTint: Color = confirmColor,
    message: String? = null,
    extraContent: (@Composable () -> Unit)? = null
) {
    val dimens = LocalLaClaveDimens.current
    val cancelBg = if (isDark) Color.Black else Color(0xFFF5F5F7)

    LaClaveModalContainer(
        isDark = isDark,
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
                tint = iconTint,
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
            color = if (isDark) Color.White else Color.Black,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = message,
                fontSize = dimens.textSm,
                color = Color(0xFF8E8E93),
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
                    .jellyClickable(onClick = onDismiss)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "取消",
                    fontSize = dimens.textBase,
                    fontWeight = LaClaveBoldWeight,
                    color = Color(0xFF8E8E93)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .shadow(8.dp, RoundedCornerShape(12.dp), ambientColor = confirmColor, spotColor = confirmColor)
                    .clip(RoundedCornerShape(12.dp))
                    .background(confirmColor)
                    .jellyClickable(onClick = onConfirm)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = confirmText,
                    fontSize = dimens.textBase,
                    fontWeight = LaClaveBoldWeight,
                    color = Color.White
                )
            }
        }
    }
}
