package com.jc.laclave.autofill

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

private val AutofillSheetEnterEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val AutofillSheetExitEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
internal const val AUTOFILL_SHEET_ENTER_DURATION_MS = 240
internal const val AUTOFILL_SHEET_EXIT_DURATION_MS = 180

/**
 * 自动填充通用 GPU 合成底部弹窗容器：
 * - 全程仅驱动 RenderLayer 级 translationY 与 alpha，零模糊与零重排，保障低性能设备上的帧率稳定
 * - 进场：240ms Ease-Out Expo；退场：180ms Ease-Out Quart
 */
@Composable
internal fun AutofillAnimatedBottomSheet(
    visible: Boolean,
    scrimAlpha: Float = 0.55f,
    zIndex: Float = 0f,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val fallbackSlidePx = remember(density) { with(density) { 280.dp.toPx() } }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = AUTOFILL_SHEET_ENTER_DURATION_MS,
                    easing = AutofillSheetEnterEasing
                )
            )
        } else {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = AUTOFILL_SHEET_EXIT_DURATION_MS,
                    easing = AutofillSheetExitEasing
                )
            )
        }
    }

    val p = progress.value
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (zIndex > 0f) Modifier.zIndex(zIndex) else Modifier)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha * p))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = visible,
                    onClick = onDismiss
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { sheetHeightPx = it.height }
                .graphicsLayer {
                    val slidePx = if (sheetHeightPx > 0) sheetHeightPx.toFloat() else fallbackSlidePx
                    translationY = (1f - p) * slidePx
                    alpha = if (visible) {
                        (p / 0.4f).coerceIn(0f, 1f)
                    } else {
                        (p / 0.85f).coerceIn(0f, 1f)
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            content()
        }
    }
}

