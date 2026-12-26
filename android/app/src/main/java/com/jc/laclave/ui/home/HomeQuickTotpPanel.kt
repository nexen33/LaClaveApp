package com.jc.laclave.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.jc.laclave.core.totp.TotpGenerator
import com.jc.laclave.core.totp.UnifiedTotpEntry
import com.jc.laclave.ui.components.HotpBadgeIcon
import com.jc.laclave.ui.components.LaClaveHaptics
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.components.rememberSteppedTotpProgress
import com.jc.laclave.ui.components.rememberTotpSnapshot
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 首页快捷 TOTP 极简灰白条形卡片列表：
 * - 复用机械阶梯倒计时与瀑布流进场
 * - 离屏边缘 Alpha 羽化
 * - 容器级长按拖拽排序（中点滞回防闪烁 + 边缘自动滚动 + SpringBoard 兄弟避让）
 */
@Composable
internal fun HomeQuickTotpPanel(
    entries: List<UnifiedTotpEntry>,
    isDark: Boolean,
    visible: Boolean,
    bottomPadding: Dp,
    onCopyTotp: (code: String, periodSeconds: Int) -> Unit,
    onIncrementHotp: (fingerprint: String) -> Unit = {},
    onPersistOrder: (List<String>) -> Unit,
    onDraggingStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val dimens = LocalLaClaveDimens.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current

    val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val cardBg = if (isDark) MaterialTheme.colorScheme.surface else Color.White
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val warningColor = adaptAccentColor(Color(0xFFFF9500), isDark)
    val dragAccentColor = adaptAccentColor(Color(0xFFFFB74D), isDark)

    val localItems = remember { mutableStateListOf<UnifiedTotpEntry>() }
    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var cascadeActive by remember(visible) { mutableStateOf(visible) }
    var hintVisible by remember(visible) { mutableStateOf(false) }
    val flowSweepState = remember { mutableFloatStateOf(0f) }

    var draggingKey by remember { mutableStateOf<String?>(null) }
    var draggingOffsetY by remember { mutableFloatStateOf(0f) }
    var settlingKey by remember { mutableStateOf<String?>(null) }
    val settlingOffsetY = remember { Animatable(0f) }
    var pendingPersistedOrderKeys by remember { mutableStateOf<List<String>?>(null) }
    var autoScrollVelocityPxPerSec by remember { mutableFloatStateOf(0f) }
    var hasMovedSinceDragStart by remember { mutableStateOf(false) }

    val latestOnCopyTotp by rememberUpdatedState(onCopyTotp)
    val latestOnPersistOrder by rememberUpdatedState(onPersistOrder)
    val latestOnDraggingChanged by rememberUpdatedState(onDraggingStateChanged)

    LaunchedEffect(entries, draggingKey) {
        if (draggingKey == null) {
            val pending = pendingPersistedOrderKeys
            if (pending != null) {
                val incomingKeys = entries.map { it.orderKey }
                val localKeys = localItems.map { it.orderKey }
                if (incomingKeys == pending) {
                    pendingPersistedOrderKeys = null
                    if (localItems.toList() != entries) {
                        localItems.clear()
                        localItems.addAll(entries)
                    }
                } else if (incomingKeys.toSet() != localKeys.toSet()) {
                    pendingPersistedOrderKeys = null
                    localItems.clear()
                    localItems.addAll(entries)
                }
                return@LaunchedEffect
            }
            if (localItems.toList() != entries) {
                localItems.clear()
                localItems.addAll(entries)
            }
        } else if (entries.none { it.orderKey == draggingKey }) {
            draggingKey = null
            draggingOffsetY = 0f
            settlingKey = null
            pendingPersistedOrderKeys = null
            autoScrollVelocityPxPerSec = 0f
            hasMovedSinceDragStart = false
            latestOnDraggingChanged(false)
            localItems.clear()
            localItems.addAll(entries)
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            lazyListState.scrollToItem(0, 0)
            launch {
                var startNanos = -1L
                while (isActive) {
                    withFrameNanos { frameNanos ->
                        if (startNanos < 0L) startNanos = frameNanos
                        val elapsedSec = (frameNanos - startNanos) / 1_000_000_000f
                        val sweepCycle = (elapsedSec % 6f) / 3f
                        flowSweepState.floatValue = if (sweepCycle <= 1f) sweepCycle else 2f - sweepCycle
                    }
                }
            }
            launch {
                delay(220L)
                hintVisible = true
            }
            delay(380L)
            cascadeActive = false
        } else {
            hintVisible = false
            draggingKey = null
            draggingOffsetY = 0f
            settlingKey = null
            autoScrollVelocityPxPerSec = 0f
            hasMovedSinceDragStart = false
            latestOnDraggingChanged(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose { latestOnDraggingChanged(false) }
    }

    fun trySwapDraggedItem() {
        val activeKey = draggingKey ?: return
        val currentIdx = localItems.indexOfFirst { it.orderKey == activeKey }
        if (currentIdx < 0) return
        val visibleInfos = lazyListState.layoutInfo.visibleItemsInfo
        val draggedInfo = visibleInfos.firstOrNull { it.key == activeKey } ?: return
        val draggedCenterY = draggedInfo.offset + draggingOffsetY + draggedInfo.size / 2f

        val prevInfo = visibleInfos.firstOrNull { it.index == currentIdx - 1 }
        if (prevInfo != null && draggedCenterY < prevInfo.offset + prevInfo.size / 2f) {
            val lockTopAnchor = currentIdx == 1 && lazyListState.firstVisibleItemIndex <= 1
            draggingOffsetY += (draggedInfo.offset - prevInfo.offset).toFloat()
            val moved = localItems.removeAt(currentIdx)
            localItems.add(currentIdx - 1, moved)
            if (lockTopAnchor) {
                lazyListState.requestScrollToItem(0, 0)
            }
            hasMovedSinceDragStart = true
            LaClaveHaptics.tick(view)
            return
        }

        val nextInfo = visibleInfos.firstOrNull { it.index == currentIdx + 1 }
        if (nextInfo != null && draggedCenterY > nextInfo.offset + nextInfo.size / 2f) {
            val lockTopAnchor = currentIdx == 0 && lazyListState.firstVisibleItemIndex == 0
            val spacing = (nextInfo.offset - (draggedInfo.offset + draggedInfo.size)).coerceAtLeast(0)
            draggingOffsetY -= (nextInfo.size + spacing).toFloat()
            val moved = localItems.removeAt(currentIdx)
            localItems.add(currentIdx + 1, moved)
            if (lockTopAnchor) {
                lazyListState.requestScrollToItem(0, 0)
            }
            hasMovedSinceDragStart = true
            LaClaveHaptics.tick(view)
        }
    }

    LaunchedEffect(draggingKey) {
        if (draggingKey == null) return@LaunchedEffect
        var lastFrameMs = -1L
        while (isActive && draggingKey != null) {
            withFrameMillis { frameMs ->
                if (lastFrameMs >= 0L) {
                    val v = autoScrollVelocityPxPerSec
                    if (v != 0f) {
                        val dtSec = ((frameMs - lastFrameMs).coerceIn(0L, 48L)) / 1000f
                        val requested = v * dtSec
                        val canScroll = if (requested < 0f) {
                            lazyListState.canScrollBackward
                        } else {
                            lazyListState.canScrollForward
                        }
                        if (canScroll) {
                            val consumed = lazyListState.dispatchRawDelta(requested)
                            if (consumed != 0f) {
                                draggingOffsetY += consumed
                                trySwapDraggedItem()
                            }
                        }
                    }
                }
                lastFrameMs = frameMs
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(durationMillis = 160)),
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = bottomPadding)
    ) {
        val hintAlpha by animateFloatAsState(
            targetValue = if (hintVisible && visible && localItems.isNotEmpty()) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (hintVisible && visible) 220 else 140,
                easing = FastOutSlowInEasing
            ),
            label = "quick_totp_hint_alpha"
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            // 独立顶栏操作提示：视觉垂直居中于顶部「搜索/仓库」滑块（-10dp）与首张卡片（+24dp）正中（+7dp），放大字号回锁标准字号防裁切
            val s = LocalAppStrings.current
            if (hintAlpha > 0.01f) {
                ExemptLargeOnlyFontScale {
                    val hintDimens = LocalLaClaveDimens.current
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .offset(y = (-5).dp)
                            .graphicsLayer { alpha = hintAlpha }
                            .zIndex(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (localItems.size == 1) {
                            Text(
                                text = s.quickTotpHintTapCopy,
                                fontSize = hintDimens.textXs,
                                fontWeight = FontWeight.Normal,
                                color = mutedColor.copy(alpha = 0.65f),
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        } else {
                            Row(
                                modifier = Modifier.width(240.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.quickTotpHintTapCopy,
                                        fontSize = hintDimens.textXs,
                                        fontWeight = FontWeight.Normal,
                                        color = mutedColor.copy(alpha = 0.65f),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                }
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.quickTotpHintHoldSort,
                                        fontSize = hintDimens.textXs,
                                        fontWeight = FontWeight.Normal,
                                        color = mutedColor.copy(alpha = 0.65f),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (localItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = s.quickTotpEmptyTitle,
                            fontSize = dimens.textLg,
                            fontWeight = LaClaveBoldWeight,
                            color = primaryText.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = s.quickTotpEmptySubtitle,
                            fontSize = dimens.textSm,
                            color = mutedColor,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                val topFadePx = with(density) { 16.dp.toPx() }
                val bottomFadePx = with(density) { 22.dp.toPx() }
                val hotZonePx = with(density) { 48.dp.toPx() }
                val maxAutoScrollPxPerSec = with(density) { 480.dp.toPx() }

                LazyColumn(
                    state = lazyListState,
                    contentPadding = PaddingValues(top = 12.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    userScrollEnabled = draggingKey == null,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 12.dp)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            if (size.height > topFadePx + bottomFadePx) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black),
                                        startY = 0f,
                                        endY = topFadePx
                                    ),
                                    topLeft = Offset.Zero,
                                    size = Size(size.width, topFadePx),
                                    blendMode = BlendMode.DstIn
                                )
                                val bottomStart = size.height - bottomFadePx
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(Color.Black, Color.Transparent),
                                        startY = bottomStart,
                                        endY = size.height
                                    ),
                                    topLeft = Offset(0f, bottomStart),
                                    size = Size(size.width, bottomFadePx),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startOffset ->
                                    val hit = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                        startOffset.y >= info.offset && startOffset.y <= info.offset + info.size
                                    } ?: return@detectDragGesturesAfterLongPress
                                    val item = localItems.getOrNull(hit.index)
                                        ?: return@detectDragGesturesAfterLongPress
                                    settlingKey = null
                                    draggingKey = item.orderKey
                                    draggingOffsetY = 0f
                                    autoScrollVelocityPxPerSec = 0f
                                    hasMovedSinceDragStart = false
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestOnDraggingChanged(true)
                                },
                                onDrag = { change, dragAmount ->
                                    if (draggingKey == null) return@detectDragGesturesAfterLongPress
                                    change.consume()
                                    draggingOffsetY += dragAmount.y
                                    val viewportH = lazyListState.layoutInfo.viewportEndOffset.toFloat()
                                    val pointerY = change.position.y
                                    autoScrollVelocityPxPerSec = when {
                                        pointerY < hotZonePx -> {
                                            -((hotZonePx - pointerY) / hotZonePx).coerceIn(0f, 1f) * maxAutoScrollPxPerSec
                                        }
                                        viewportH > 0f && pointerY > viewportH - hotZonePx -> {
                                            ((pointerY - (viewportH - hotZonePx)) / hotZonePx).coerceIn(0f, 1f) * maxAutoScrollPxPerSec
                                        }
                                        else -> 0f
                                    }
                                    trySwapDraggedItem()
                                },
                                onDragEnd = {
                                    val activeKey = draggingKey
                                    val residualOffset = draggingOffsetY
                                    val shouldPersist = hasMovedSinceDragStart
                                    val orderedKeys = if (shouldPersist) {
                                        localItems.map { it.orderKey }
                                    } else {
                                        emptyList()
                                    }
                                    val finalIndex = if (activeKey != null) {
                                        localItems.indexOfFirst { it.orderKey == activeKey }
                                    } else {
                                        -1
                                    }
                                    if (shouldPersist && orderedKeys.isNotEmpty()) {
                                        pendingPersistedOrderKeys = orderedKeys
                                    }
                                    draggingKey = null
                                    draggingOffsetY = 0f
                                    autoScrollVelocityPxPerSec = 0f
                                    hasMovedSinceDragStart = false
                                    latestOnDraggingChanged(false)
                                    if (shouldPersist && orderedKeys.isNotEmpty()) {
                                        latestOnPersistOrder(orderedKeys)
                                    }
                                    if (activeKey != null && abs(residualOffset) > 0.5f) {
                                        settlingKey = activeKey
                                        coroutineScope.launch {
                                            settlingOffsetY.snapTo(residualOffset)
                                            settlingOffsetY.animateTo(
                                                0f,
                                                tween(durationMillis = 150, easing = FastOutSlowInEasing)
                                            )
                                            if (settlingKey == activeKey) {
                                                settlingKey = null
                                            }
                                        }
                                    }
                                    if (shouldPersist && finalIndex >= 0) {
                                        coroutineScope.launch {
                                            val layout = lazyListState.layoutInfo
                                            val viewportEnd = layout.viewportEndOffset
                                            val targetInfo = layout.visibleItemsInfo.firstOrNull { it.index == finalIndex }
                                            if (finalIndex == 0 && (lazyListState.firstVisibleItemIndex > 0 || lazyListState.firstVisibleItemScrollOffset > 0)) {
                                                lazyListState.animateScrollToItem(0, 0)
                                            } else if (targetInfo != null) {
                                                val topOverflow = topFadePx - targetInfo.offset
                                                val bottomOverflow = (targetInfo.offset + targetInfo.size) - (viewportEnd - bottomFadePx)
                                                if (topOverflow > 2f) {
                                                    lazyListState.animateScrollBy(-topOverflow)
                                                } else if (bottomOverflow > 2f) {
                                                    lazyListState.animateScrollBy(bottomOverflow)
                                                }
                                            }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    val activeKey = draggingKey
                                    val residualOffset = draggingOffsetY
                                    val shouldPersist = hasMovedSinceDragStart
                                    val orderedKeys = if (shouldPersist) {
                                        localItems.map { it.orderKey }
                                    } else {
                                        emptyList()
                                    }
                                    if (shouldPersist && orderedKeys.isNotEmpty()) {
                                        pendingPersistedOrderKeys = orderedKeys
                                    }
                                    draggingKey = null
                                    draggingOffsetY = 0f
                                    autoScrollVelocityPxPerSec = 0f
                                    hasMovedSinceDragStart = false
                                    latestOnDraggingChanged(false)
                                    if (shouldPersist && orderedKeys.isNotEmpty()) {
                                        latestOnPersistOrder(orderedKeys)
                                    }
                                    if (activeKey != null && abs(residualOffset) > 0.5f) {
                                        settlingKey = activeKey
                                        coroutineScope.launch {
                                            settlingOffsetY.snapTo(residualOffset)
                                            settlingOffsetY.animateTo(
                                                0f,
                                                tween(durationMillis = 150, easing = FastOutSlowInEasing)
                                            )
                                            if (settlingKey == activeKey) {
                                                settlingKey = null
                                            }
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    itemsIndexed(localItems, key = { _, item -> item.orderKey }) { index, entry ->
                        val isDragged = draggingKey == entry.orderKey
                        val isSettling = settlingKey == entry.orderKey
                        val shouldCascade = visible && cascadeActive && !lazyListState.isScrollInProgress && index <= 8
                        val enterAlpha = remember(entry.orderKey, visible) {
                            Animatable(if (shouldCascade) 0f else 1f)
                        }
                        val startOffsetPx = with(density) { 14.dp.toPx() }
                        val enterOffsetY = remember(entry.orderKey, visible) {
                            Animatable(if (shouldCascade) startOffsetPx else 0f)
                        }
                        LaunchedEffect(entry.orderKey, visible) {
                            if (shouldCascade) {
                                delay(index * 36L)
                                launch {
                                    enterAlpha.animateTo(
                                        1f,
                                        tween(durationMillis = 240, easing = FastOutSlowInEasing)
                                    )
                                }
                                launch {
                                    enterOffsetY.animateTo(
                                        0f,
                                        tween(durationMillis = 280, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
                                    )
                                }
                            }
                        }

                        val dragScale by animateFloatAsState(
                            targetValue = if (isDragged) 1.025f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "quick_totp_drag_scale"
                        )
                        val interaction = remember { MutableInteractionSource() }
                        val isPressed by interaction.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(
                            targetValue = if (isPressed && draggingKey == null) 0.975f else 1f,
                            animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                            label = "quick_totp_press_scale"
                        )

                        val baseItemModifier = Modifier
                            .fillMaxWidth(0.88f)
                            .widthIn(max = 380.dp)
                            .graphicsLayer {
                                alpha = enterAlpha.value
                                val dragDelta = when {
                                    isDragged -> draggingOffsetY
                                    isSettling -> settlingOffsetY.value
                                    else -> 0f
                                }
                                translationY = enterOffsetY.value + dragDelta
                                val combinedScale = dragScale * pressScale
                                scaleX = combinedScale
                                scaleY = combinedScale
                            }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragged || isSettling) 10f else 0f)
                                .then(
                                    if (isDragged || isSettling) {
                                        Modifier
                                    } else {
                                        Modifier.animateItem(
                                            fadeInSpec = null,
                                            fadeOutSpec = null,
                                            placementSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            QuickTotpCardRow(
                                entry = entry,
                                isDark = isDark,
                                isDragged = isDragged,
                                cardBg = cardBg,
                                borderColor = borderColor,
                                primaryText = primaryText,
                                mutedColor = mutedColor,
                                warningColor = warningColor,
                                dragAccentColor = dragAccentColor,
                                flowSweepProvider = { flowSweepState.floatValue },
                                interactionSource = interaction,
                                onTapCopy = { code, periodSec ->
                                    if (draggingKey == null) {
                                        latestOnCopyTotp(code, periodSec)
                                    }
                                },
                                onRefreshHotp = {
                                    if (draggingKey == null) {
                                        onIncrementHotp(entry.fingerprint)
                                    }
                                },
                                modifier = baseItemModifier
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTotpCardRow(
    entry: UnifiedTotpEntry,
    isDark: Boolean,
    isDragged: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    mutedColor: Color,
    warningColor: Color,
    dragAccentColor: Color,
    flowSweepProvider: () -> Float,
    interactionSource: MutableInteractionSource,
    onTapCopy: (code: String, periodSeconds: Int) -> Unit,
    onRefreshHotp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val dimens = LocalLaClaveDimens.current
    val view = LocalView.current
    val isHotp = entry.config.isHotp
    val snapshot = rememberTotpSnapshot(entry.canonicalUri)
    val steppedProgress = rememberSteppedTotpProgress(
        snapshot = snapshot,
        resetKey = entry.orderKey
    )
    val isExpiringSoon = !isHotp && snapshot != null && TotpGenerator.isExpiringSoon(snapshot.remainingSeconds)
    val codeColor by animateColorAsState(
        targetValue = if (isExpiringSoon) warningColor else primaryText,
        animationSpec = tween(220),
        label = "quick_totp_code_color"
    )
    val warningBlend by animateFloatAsState(
        targetValue = if (isExpiringSoon) 1f else 0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "quick_totp_bar_warn_blend"
    )
    val baseFlowColors = remember(isDark) {
        if (isDark) {
            listOf(
                Color(0xFFFF6E66),
                Color(0xFFC884F0),
                Color(0xFF6FD0F7),
                Color(0xFFFF6E66)
            )
        } else {
            listOf(
                Color(0xFFFF3B30),
                Color(0xFFAF52DE),
                Color(0xFF5AC8FA),
                Color(0xFFFF3B30)
            )
        }
    }
    val trackColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        Color(0xFFE5E5EA)
    }
    val activeBorder by animateColorAsState(
        targetValue = if (isDragged) dragAccentColor else borderColor,
        animationSpec = tween(160),
        label = "quick_totp_drag_border"
    )
    var copyPulseNonce by remember(entry.orderKey) { mutableIntStateOf(0) }
    val copyPulseProgress = remember(entry.orderKey) { Animatable(0f) }
    LaunchedEffect(copyPulseNonce) {
        if (copyPulseNonce > 0) {
            copyPulseProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 120, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
            )
            delay(90L)
            copyPulseProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
    }
    val pulseFrac = copyPulseProgress.value.coerceIn(0f, 1f)
    val finalBorderColor = lerp(activeBorder, dragAccentColor, pulseFrac)
    val finalBorderWidth = if (isDragged) 1.5.dp else (1f + 0.5f * pulseFrac).dp

    val issuerLabel = entry.config.issuer.ifBlank { LocalAppStrings.current.totpUnnamedIssuer }
    val accountLabel = entry.config.account.trim()

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = snapshot != null
            ) {
                snapshot?.let { snap ->
                    copyPulseNonce++
                    onTapCopy(snap.code, if (snap.isHotp) 0 else snap.totalPeriodSeconds)
                }
            },
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        shadowElevation = when {
            isDragged -> if (isDark) 8.dp else 12.dp
            isDark -> 0.dp
            else -> 2.dp
        },
        border = BorderStroke(finalBorderWidth, finalBorderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(
                visible = isDragged,
                enter = expandHorizontally(
                    expandFrom = Alignment.Start,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                ) + fadeIn(tween(160)),
                exit = shrinkHorizontally(
                    shrinkTowards = Alignment.Start,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                ) + fadeOut(tween(120))
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragIndicator,
                    contentDescription = null,
                    tint = dragAccentColor,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(18.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = issuerLabel,
                        fontSize = dimens.textBase,
                        fontWeight = LaClaveBoldWeight,
                        color = primaryText,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isHotp) {
                        Icon(
                            imageVector = HotpBadgeIcon,
                            contentDescription = null,
                            tint = mutedColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                if (accountLabel.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = accountLabel,
                        fontSize = dimens.textXs,
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isHotp) {
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(28.dp)
                        .jellyClickable {
                            LaClaveHaptics.tick(view)
                            onRefreshHotp()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = LocalAppStrings.current.cdRefreshHotp,
                        tint = mutedColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.width(IntrinsicSize.Max),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = snapshot?.let { TotpGenerator.formatCode(it.code) } ?: "--- ---",
                    fontSize = dimens.textXl,
                    fontWeight = FontWeight.Bold,
                    color = codeColor,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(trackColor)
                        .drawBehind {
                            if (!isHotp) {
                                val p = steppedProgress.value.coerceIn(0f, 1f)
                                if (p > 0f) {
                                    val sweep = flowSweepProvider()
                                    val gradStart = -size.width * 0.35f + sweep * size.width * 1.1f
                                    val blendedColors = List(baseFlowColors.size) { idx ->
                                        lerp(baseFlowColors[idx], warningColor, warningBlend)
                                    }
                                    drawRoundRect(
                                        brush = Brush.linearGradient(
                                            colors = blendedColors,
                                            start = Offset(gradStart, 0f),
                                            end = Offset(gradStart + size.width * 1.15f, 0f)
                                        ),
                                        size = Size(size.width * p, size.height),
                                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                                    )
                                }
                            }
                        }
                )
            }
        }
    }
}
