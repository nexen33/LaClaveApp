package com.jc.laclave.ui.home

import androidx.compose.ui.graphics.graphicsLayer

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.ui.components.PassCardItem
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeSearchScreen(
    notes: List<PassNoteDto>,
    searchQuery: String,
    debouncedQuery: String,
    expandedCardId: Long?,
    visiblePasswordIds: Set<Long>,
    allowPasswordCopy: Boolean,
    isDark: Boolean,
    onQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onToggleExpand: (Long) -> Unit,
    onTogglePasswordVisibility: (Long) -> Unit,
    onLongPressEdit: (Long) -> Unit,
    onCopyAccount: (String) -> Unit,
    onCopyPassword: (String) -> Unit,
    onCopyExtraLine: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val dimens = LocalLaClaveDimens.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val trimmed = debouncedQuery.trim()
    val rawResults = remember(notes, trimmed) {
        VaultMatcher.searchNotes(notes, trimmed)
    }
    var isClearingSearch by remember { mutableStateOf(false) }
    var lockedHeaderText by remember { mutableStateOf("") }
    var stableViewportHeight by remember { mutableStateOf(0.dp) }
    val clearingAlpha by animateFloatAsState(
        targetValue = if (isClearingSearch) 0f else 1f,
        animationSpec = tween(400),
        label = "clear_alpha"
    )
    val clearingOffsetY by animateDpAsState(
        targetValue = if (isClearingSearch) (-30).dp else 0.dp,
        animationSpec = tween(400),
        label = "clear_y"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (maxHeight > stableViewportHeight) {
            stableViewportHeight = maxHeight
        }
        val effectiveHeight = if (stableViewportHeight > 0.dp) stableViewportHeight else maxHeight
        // 按满屏可视高度无感裁决最大展示条数 (max = 7)，避免底部“上划以取消搜索”与搜索框冲突且不受软键盘弹起抖动影响
        val availableStackDp = (effectiveHeight - 166.dp).value
        val maxVisibleCount = (((availableStackDp - 140f) / 76f).toInt() + 1).coerceIn(3, 7)

        val results = remember(rawResults, maxVisibleCount) { rawResults.take(maxVisibleCount) }
        val hasMore = rawResults.size > maxVisibleCount
        val activeIndex = remember(results, expandedCardId) {
            if (expandedCardId == null) -1 else results.indexOfFirst { it.id == expandedCardId }
        }
        val isSingleOrExpanded = results.size == 1 || expandedCardId != null

        if (trimmed.isNotEmpty() && !isClearingSearch) {
            lockedHeaderText = if (hasMore) "为您检索到以下账号 (仅显示前${maxVisibleCount}个)：" else "为您检索到以下账号："
        }
        // 搜索有结果时平滑淡出背景钥匙与 Blob，并叠加柔和底色遮罩
        val backdropAlpha by animateFloatAsState(
            targetValue = if (results.isNotEmpty()) 0f else 1f,
            animationSpec = tween(400),
            label = "backdrop_alpha"
        )
        val scrimAlpha by animateFloatAsState(
            targetValue = if (results.isNotEmpty()) 0.85f else 0f,
            animationSpec = tween(400),
            label = "scrim_alpha"
        )
        if (backdropAlpha > 0.01f) {
            CyberKeyBackdrop(
                isDark = isDark,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(backdropAlpha)
                    .then(
                        if (results.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(12.dp)
                        } else Modifier
                    )
            )
        }

        if (scrimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = scrimAlpha))
            )
        }

        // 扑克牌垂直叠放列表 + 上划渐隐清除搜索 (Initial Pass 监听，避免被 verticalScroll 吞噬)
        val swipeUpThresholdPx = with(density) { 60.dp.toPx() }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 10.dp)
                .pointerInput(results.isNotEmpty(), isClearingSearch, swipeUpThresholdPx) {
                    if (results.isEmpty() || isClearingSearch) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val startY = down.position.y
                        var lastY = startY
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            lastY = change.position.y
                            if (!change.pressed) break
                        }
                        if (startY - lastY > swipeUpThresholdPx) {
                            isClearingSearch = true
                            focusManager.clearFocus()
                            scope.launch {
                                delay(420L)
                                onClearSearch()
                                isClearingSearch = false
                            }
                        }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = trimmed.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .offset(y = clearingOffsetY)
                    .alpha(clearingAlpha)
            ) {
                Text(
                    text = lockedHeaderText,
                    fontSize = dimens.textSm,
                    fontWeight = LaClaveBoldWeight,
                    color = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93),
                    modifier = Modifier.padding(bottom = 20.dp)
                )
            }

            if (results.isNotEmpty()) {
                val containerTopPadding by animateDpAsState(
                    targetValue = if (isSingleOrExpanded) 20.dp else 0.dp,
                    animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                    label = "single_card_top_pad"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(0.88f)
                        .widthIn(max = 380.dp)
                        .offset(y = clearingOffsetY)
                        .alpha(clearingAlpha)
                        .verticalScroll(rememberScrollState())
                        .padding(top = containerTopPadding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val stackMinHeight = if (isSingleOrExpanded) 0.dp else ((results.size - 1) * 76 + 140).dp
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(1f)
                            .heightIn(min = stackMinHeight)
                    ) {
                        results.forEachIndexed { index, note ->
                            val isExpanded = expandedCardId == note.id
                            val isHidden = expandedCardId != null && !isExpanded
                            val cardSingleOrExpanded = results.size == 1 || isExpanded

                            val targetOffsetY = when {
                                isHidden && activeIndex >= 0 && index < activeIndex -> (-420).dp
                                isHidden -> 520.dp
                                cardSingleOrExpanded -> 0.dp
                                else -> (index * 76).dp
                            }
                            val offsetY by animateDpAsState(
                                targetValue = targetOffsetY,
                                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                label = "stack_y_$index"
                            )
                            val scale by animateFloatAsState(
                                targetValue = if (isHidden) 0.8f else 1f,
                                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                label = "stack_scale_$index"
                            )
                            val alpha by animateFloatAsState(
                                targetValue = if (isHidden) 0f else 1f,
                                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                label = "stack_alpha_$index"
                            )

                            PassCardItem(
                                note = note,
                                index = index,
                                isDark = isDark,
                                isExpanded = cardSingleOrExpanded,
                                isPasswordVisible = note.id in visiblePasswordIds,
                                allowPasswordCopy = allowPasswordCopy,
                                onToggleExpand = { onToggleExpand(note.id) },
                                onTogglePasswordVisibility = { onTogglePasswordVisibility(note.id) },
                                onLongPressEdit = { onLongPressEdit(note.id) },
                                onCopyAccount = onCopyAccount,
                                onCopyPassword = onCopyPassword,
                                onCopyExtraLine = onCopyExtraLine,
                                modifier = Modifier
                                    .zIndex((10 + index).toFloat())
                                    .offset(y = offsetY)
                                    .then(if (cardSingleOrExpanded) Modifier else Modifier.height(140.dp))
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                    .alpha(alpha)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 160.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val hintTextColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
                        Text(
                            text = "上划以取消搜索",
                            fontSize = dimens.textSm,
                            fontWeight = LaClaveBoldWeight,
                            color = hintTextColor.copy(alpha = if (isClearingSearch) 0f else 0.6f),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                        if (results.size > 1 && expandedCardId != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "点按卡片以返回至搜索结果",
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = hintTextColor.copy(alpha = if (isClearingSearch) 0f else 0.6f),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // 底部悬浮搜索框：退出输入法时严格保持在把手之上平顺跟随；仅在输入法弹起阶段叠加小幅度缓动落位
        val density = androidx.compose.ui.platform.LocalDensity.current
        val extraImeDp = with(density) {
            (WindowInsets.ime.getBottom(density) - WindowInsets.navigationBars.getBottom(density))
                .coerceAtLeast(0)
                .toDp()
        }
        val isImeOpen = extraImeDp > 48.dp
        val imeSettleOffsetDp = remember { androidx.compose.animation.core.Animatable(0f) }
        var prevImeOpen by remember { androidx.compose.runtime.mutableStateOf(isImeOpen) }
        androidx.compose.runtime.LaunchedEffect(isImeOpen) {
            if (isImeOpen && !prevImeOpen) {
                imeSettleOffsetDp.animateTo(
                    targetValue = -10f,
                    animationSpec = tween(
                        durationMillis = 120,
                        easing = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                    )
                )
                imeSettleOffsetDp.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 320,
                        easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                    )
                )
            } else if (!isImeOpen && prevImeOpen) {
                imeSettleOffsetDp.snapTo(0f)
            }
            prevImeOpen = isImeOpen
        }
        val baseIdleClearance by animateDpAsState(
            targetValue = if (searchQuery.trim().isNotEmpty()) 18.dp else 85.dp,
            animationSpec = tween(220),
            label = "search_bottom"
        )
        val bottomClearance = (baseIdleClearance - extraImeDp).coerceAtLeast(18.dp)
        val searchBg = if (isDark) MaterialTheme.colorScheme.surface else Color.White
        val searchBorder = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val searchMuted = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 25.dp, end = 25.dp, bottom = bottomClearance)
                .graphicsLayer {
                    translationY = with(density) { imeSettleOffsetDp.value.dp.toPx() }
                },
            shape = RoundedCornerShape(20.dp),
            color = searchBg,
            shadowElevation = if (isDark) 4.dp else 6.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, searchBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = searchMuted,
                    modifier = Modifier.size(dimens.iconBase)
                )
                val searchInputHeightDp = with(density) { (dimens.textLg * 1.5f).toDp() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(searchInputHeightDp)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val searchFieldState = rememberTextFieldState(initialText = searchQuery)
                    val latestSearchQuery by rememberUpdatedState(searchQuery)
                    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
                    LaunchedEffect(searchFieldState) {
                        snapshotFlow { searchFieldState.text.toString() }
                            .collect { text ->
                                if (text != latestSearchQuery) {
                                    latestOnQueryChange(text)
                                }
                            }
                    }
                    LaunchedEffect(searchQuery) {
                        if (searchFieldState.text.toString() != searchQuery) {
                            searchFieldState.setTextAndPlaceCursorAtEnd(searchQuery)
                        }
                    }
                    BasicTextField(
                        state = searchFieldState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = LocalTextStyle.current.merge(
                            TextStyle(
                                fontSize = dimens.textLg,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = KeyboardActionHandler { focusManager.clearFocus() },
                        decorator = { innerTextField ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchFieldState.text.isEmpty()) {
                                    Text(
                                        text = "可搜标题或账号...",
                                        fontSize = dimens.textLg,
                                        color = searchMuted
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清空搜索",
                        tint = searchMuted,
                        modifier = Modifier
                            .size(dimens.iconBase)
                            .jellyClickable {
                                focusManager.clearFocus()
                                onClearSearch()
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun CyberKeyBackdrop(isDark: Boolean, modifier: Modifier = Modifier) {
    // 物理显示时钟步进：仅在 Canvas DrawScope 读取状态，实现 120Hz 零 Compose 重组与零堆分配
    val elapsedSecState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var startNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                elapsedSecState.floatValue = (frameNanos - startNanos) / 1_000_000_000f
            }
        }
    }

    val density = LocalDensity.current
    val keyPainter = rememberVectorPainter(Icons.Filled.VpnKey)
    val blobPath = remember { Path() }
    val blobXs = remember { FloatArray(12) }
    val blobYs = remember { FloatArray(12) }
    val stroke1 = remember(density) {
        with(density) {
            Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)))
        }
    }
    val stroke2 = remember(density) {
        with(density) { Stroke(width = 2.dp.toPx()) }
    }
    val stroke3 = remember(density) {
        with(density) {
            Stroke(
                width = 3.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 12f))
            )
        }
    }
    val ring1Color = remember(isDark) {
        (if (isDark) Color(0xFFF5CE42) else Color(0xFFFFCC00)).copy(alpha = if (isDark) 0.38f else 0.5f)
    }
    val ring2Color = remember(isDark) {
        (if (isDark) Color(0xFF64AEFF) else Color(0xFF007AFF)).copy(alpha = if (isDark) 0.30f else 0.4f)
    }
    val ring3Color = remember(isDark) {
        (if (isDark) Color(0xFFC884F0) else Color(0xFFAF52DE)).copy(alpha = if (isDark) 0.30f else 0.4f)
    }
    val glowColor = remember(isDark) {
        if (isDark) Color(0x1F9492F5) else Color(0x28AF52DE)
    }
    val gradColors = remember(isDark) {
        if (isDark) {
            listOf(
                Color(0xB3FF6E66),
                Color(0xB3C884F0),
                Color(0xB36FD0F7),
                Color(0xB3FF6E66)
            )
        } else {
            listOf(
                Color(0x80FF3B30),
                Color(0x80AF52DE),
                Color(0x805AC8FA),
                Color(0x80FF3B30)
            )
        }
    }

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val elapsedSec = elapsedSecState.floatValue
            val spin1 = (elapsedSec % 15f) / 15f * 360f
            val spin2 = 360f - (elapsedSec % 20f) / 20f * 360f
            val spin3 = (elapsedSec % 25f) / 25f * 360f
            val morphPhase = (elapsedSec % 9f) / 9f * (Math.PI * 2.0).toFloat()
            val center = Offset(size.width / 2f, size.height * 0.40f)

            rotate(spin1, pivot = center) {
                drawOrganicBlob(
                    center = center,
                    baseRadius = 105.dp.toPx(),
                    phase = morphPhase,
                    amplitude = 0.055f,
                    color = ring1Color,
                    stroke = stroke1,
                    path = blobPath,
                    xs = blobXs,
                    ys = blobYs
                )
            }
            rotate(spin2, pivot = center) {
                drawOrganicBlob(
                    center = center,
                    baseRadius = 140.dp.toPx(),
                    phase = morphPhase + 1.4f,
                    amplitude = 0.045f,
                    color = ring2Color,
                    stroke = stroke2,
                    path = blobPath,
                    xs = blobXs,
                    ys = blobYs
                )
            }
            rotate(spin3, pivot = center) {
                drawOrganicBlob(
                    center = center,
                    baseRadius = 175.dp.toPx(),
                    phase = morphPhase + 2.8f,
                    amplitude = 0.040f,
                    color = ring3Color,
                    stroke = stroke3,
                    path = blobPath,
                    xs = blobXs,
                    ys = blobYs
                )
            }
            // 柔和钥匙背景光晕 (对齐 @keyframes cyberFlow drop-shadow)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowColor, Color.Transparent),
                    center = center,
                    radius = 96.dp.toPx()
                ),
                center = center,
                radius = 96.dp.toPx()
            )
        }

        // 流光渐变钥匙独立离屏图层 (1:1 复刻 HomeView.tsx:88-90)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        ) {
            val elapsedSec = elapsedSecState.floatValue
            val sweepCycle = (elapsedSec % 6f) / 3f
            val sweepFraction = if (sweepCycle <= 1f) sweepCycle else 2f - sweepCycle
            val center = Offset(size.width / 2f, size.height * 0.40f)
            val keySize = 124.dp.toPx()
            val keyTopLeft = Offset(center.x - keySize / 2f, center.y - keySize / 2f)
            val gradStart = keyTopLeft.x - keySize * 0.5f + sweepFraction * keySize * 1.4f

            translate(left = keyTopLeft.x, top = keyTopLeft.y) {
                with(keyPainter) {
                    draw(size = Size(keySize, keySize))
                }
            }
            drawRect(
                brush = Brush.linearGradient(
                    colors = gradColors,
                    start = Offset(gradStart, keyTopLeft.y),
                    end = Offset(gradStart + keySize * 1.2f, keyTopLeft.y + keySize)
                ),
                topLeft = keyTopLeft,
                size = Size(keySize, keySize),
                blendMode = BlendMode.SrcIn
            )
        }
    }
}

private fun DrawScope.drawOrganicBlob(
    center: Offset,
    baseRadius: Float,
    phase: Float,
    amplitude: Float,
    color: Color,
    stroke: Stroke,
    path: Path,
    xs: FloatArray,
    ys: FloatArray
) {
    val points = xs.size
    val step = (2.0 * Math.PI / points).toFloat()
    for (i in 0 until points) {
        val angle = i * step
        // 整数倍周期相位，确保 0..2π 重置绝对平滑无跳变抽动
        val deform = sin(angle * 2f + phase) * 0.6f + cos(angle * 3f - phase * 2f) * 0.4f
        val r = baseRadius * (1f + amplitude * deform)
        xs[i] = center.x + r * cos(angle)
        ys[i] = center.y + r * sin(angle)
    }

    path.reset()
    path.moveTo((xs[points - 1] + xs[0]) * 0.5f, (ys[points - 1] + ys[0]) * 0.5f)
    for (i in 0 until points) {
        val next = (i + 1) % points
        path.quadraticTo(
            xs[i],
            ys[i],
            (xs[i] + xs[next]) * 0.5f,
            (ys[i] + ys[next]) * 0.5f
        )
    }
    path.close()
    drawPath(path = path, color = color, style = stroke)
}
