package com.jc.laclave.ui.home

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
        if (trimmed.isEmpty()) emptyList()
        else {
            val lower = trimmed.lowercase()
            val titlePrefix = mutableListOf<PassNoteDto>()
            val titleContains = mutableListOf<PassNoteDto>()
            val accountPrefix = mutableListOf<PassNoteDto>()
            val accountContains = mutableListOf<PassNoteDto>()
            val smartTitleMultiToken = mutableListOf<PassNoteDto>()
            val smartAccountMultiToken = mutableListOf<PassNoteDto>()
            val smartTitleGlued = mutableListOf<PassNoteDto>()
            val smartAccountGlued = mutableListOf<PassNoteDto>()
            val queryTokens = tokenizeSearchText(lower)
            val compactQuery = lower.replace(Regex("\\s+"), "")
            notes.forEach { n ->
                val t = n.title.lowercase()
                val a = n.account.lowercase()
                when {
                    t.startsWith(lower) -> titlePrefix.add(n)
                    t.contains(lower) -> titleContains.add(n)
                    a.startsWith(lower) -> accountPrefix.add(n)
                    a.contains(lower) -> accountContains.add(n)
                    matchesAllTokens(t, queryTokens) -> smartTitleMultiToken.add(n)
                    matchesAllTokens(a, queryTokens) -> smartAccountMultiToken.add(n)
                    matchesGluedTokens(t, compactQuery) -> smartTitleGlued.add(n)
                    matchesGluedTokens(a, compactQuery) -> smartAccountGlued.add(n)
                }
            }
            val titleComparator = Comparator<PassNoteDto> { x, y ->
                compareSearchRemainder(stripKeyword(x.title, lower), stripKeyword(y.title, lower))
            }
            val accountComparator = Comparator<PassNoteDto> { x, y ->
                compareSearchRemainder(stripKeyword(x.account, lower), stripKeyword(y.account, lower))
            }
            titlePrefix.sortWith(titleComparator)
            titleContains.sortWith(titleComparator)
            accountPrefix.sortWith(accountComparator)
            accountContains.sortWith(accountComparator)
            smartTitleMultiToken.sortWith(titleComparator)
            smartAccountMultiToken.sortWith(accountComparator)
            smartTitleGlued.sortWith(titleComparator)
            smartAccountGlued.sortWith(accountComparator)
            titlePrefix + titleContains + accountPrefix + accountContains +
                smartTitleMultiToken + smartAccountMultiToken + smartTitleGlued + smartAccountGlued
        }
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
                    color = Color(0xFF8E8E93),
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
                                    .zIndex(if (isExpanded) 200f else (10 + index).toFloat())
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
                        Text(
                            text = "上划以取消搜索",
                            fontSize = dimens.textSm,
                            fontWeight = LaClaveBoldWeight,
                            color = Color(0xFF8E8E93).copy(alpha = if (isClearingSearch) 0f else 0.6f),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                        if (results.size > 1 && expandedCardId != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "点按卡片以返回至搜索结果",
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = Color(0xFF8E8E93).copy(alpha = if (isClearingSearch) 0f else 0.6f),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // 底部悬浮搜索框：100% 不透明纯净白/暗底 + 柔和投影，随外层容器同步贴紧抽屉把手上方
        val bottomClearance by animateDpAsState(
            targetValue = if (searchQuery.trim().isNotEmpty()) 18.dp else 85.dp,
            animationSpec = tween(250),
            label = "search_bottom"
        )
        val searchBg = if (isDark) Color(0xFF1C1C1E) else Color.White
        val searchBorder = if (isDark) Color(0xFF444444) else Color(0xFFE5E5EA)

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 25.dp, end = 25.dp, bottom = bottomClearance),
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
                    tint = Color(0xFF8E8E93),
                    modifier = Modifier.size(dimens.iconBase)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "可搜标题或账号...",
                            fontSize = dimens.textLg,
                            color = Color(0xFF8E8E93)
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = dimens.textLg,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清空搜索",
                        tint = Color(0xFF8E8E93),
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
    val transition = rememberInfiniteTransition(label = "cyber_backdrop")
    val spin1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(15000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin1"
    )
    val spin2 by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(20000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin2"
    )
    val spin3 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(25000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin3"
    )
    val morphPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "morph"
    )
    val sweepFraction by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Reverse),
        label = "sweep"
    )

    val keyPainter = rememberVectorPainter(Icons.Filled.VpnKey)

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height * 0.40f)
            val c1 = if (isDark) Color(0xFF40E0D0) else Color(0xFFFFCC00)
            val c2 = if (isDark) Color(0xFFFF9500) else Color(0xFF007AFF)
            val c3 = if (isDark) Color(0xFF59A5F0) else Color(0xFFAF52DE)

            rotate(spin1, pivot = center) {
                drawOrganicBlob(
                    center = center,
                    baseRadius = 105.dp.toPx(),
                    phase = morphPhase,
                    amplitude = 0.055f,
                    color = c1.copy(alpha = 0.5f),
                    stroke = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)))
                )
            }
            rotate(spin2, pivot = center) {
                drawOrganicBlob(
                    center = center,
                    baseRadius = 140.dp.toPx(),
                    phase = morphPhase + 1.4f,
                    amplitude = 0.045f,
                    color = c2.copy(alpha = 0.4f),
                    stroke = Stroke(width = 2.dp.toPx())
                )
            }
            rotate(spin3, pivot = center) {
                drawOrganicBlob(
                    center = center,
                    baseRadius = 175.dp.toPx(),
                    phase = morphPhase + 2.8f,
                    amplitude = 0.040f,
                    color = c3.copy(alpha = 0.4f),
                    stroke = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 12f))
                    )
                )
            }
            // 柔和钥匙背景光晕 (对齐 @keyframes cyberFlow drop-shadow)
            val glowColor = if (isDark) Color(0x285BE2D4) else Color(0x28AF52DE)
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
            val center = Offset(size.width / 2f, size.height * 0.40f)
            val keySize = 124.dp.toPx()
            val keyTopLeft = Offset(center.x - keySize / 2f, center.y - keySize / 2f)
            val gradStart = keyTopLeft.x - keySize * 0.5f + sweepFraction * keySize * 1.4f
            val gradColors = if (isDark) {
                listOf(Color(0xFFE48706), Color(0xFF9C7EBA), Color(0xFF5BE2D4), Color(0xFFD96666))
            } else {
                listOf(
                    Color(0x80FF3B30),
                    Color(0x80AF52DE),
                    Color(0x805AC8FA),
                    Color(0x80FF3B30)
                )
            }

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
    stroke: Stroke
) {
    val points = 12
    val radii = FloatArray(points) { i ->
        val angle = (i * 2.0 * Math.PI / points).toFloat()
        // 整数倍周期相位，确保 0..2π 重置绝对平滑无跳变抽动
        val deform = sin(angle * 2f + phase) * 0.6f + cos(angle * 3f - phase * 2f) * 0.4f
        baseRadius * (1f + amplitude * deform)
    }
    val coords = Array(points) { i ->
        val angle = (i * 2.0 * Math.PI / points).toFloat()
        Offset(center.x + radii[i] * cos(angle), center.y + radii[i] * sin(angle))
    }

    val path = Path()
    val startMid = Offset((coords[points - 1].x + coords[0].x) / 2f, (coords[points - 1].y + coords[0].y) / 2f)
    path.moveTo(startMid.x, startMid.y)
    for (i in 0 until points) {
        val curr = coords[i]
        val next = coords[(i + 1) % points]
        val mid = Offset((curr.x + next.x) / 2f, (curr.y + next.y) / 2f)
        path.quadraticTo(curr.x, curr.y, mid.x, mid.y)
    }
    path.close()
    drawPath(path = path, color = color, style = stroke)
}

private fun stripKeyword(source: String, lowerQuery: String): String {
    val idx = source.lowercase().indexOf(lowerQuery)
    if (idx < 0) return source.trim()
    return (source.substring(0, idx) + source.substring(idx + lowerQuery.length)).trim()
}

private val SEARCH_TOKEN_SPLIT_REGEX = Regex("[\\s\\-_./:@]+")

internal fun tokenizeSearchText(lowerText: String): List<String> =
    lowerText.split(SEARCH_TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }

internal fun matchesAllTokens(targetLower: String, queryTokens: List<String>): Boolean {
    if (queryTokens.size < 2) return false
    return queryTokens.all { targetLower.contains(it) }
}

internal fun matchesGluedTokens(targetLower: String, compactQuery: String): Boolean {
    if (compactQuery.length < 2) return false
    val targetTokens = tokenizeSearchText(targetLower).take(12)
    if (targetTokens.size < 2) return false

    fun canCover(pos: Int, usedMask: Int, usedCount: Int): Boolean {
        if (pos == compactQuery.length) return usedCount >= 2
        val remaining = compactQuery.substring(pos)
        for (i in targetTokens.indices) {
            if ((usedMask and (1 shl i)) != 0) continue
            val tok = targetTokens[i]
            if (remaining.startsWith(tok)) {
                if (canCover(pos + tok.length, usedMask or (1 shl i), usedCount + 1)) return true
            } else if (usedCount >= 1 && tok.startsWith(remaining)) {
                return true
            }
        }
        return false
    }
    return canCover(0, 0, 0)
}

private fun searchCharBucket(ch: Char): Int = when {
    ch in 'a'..'z' || ch in 'A'..'Z' -> 0
    ch in '0'..'9' -> 1
    else -> 2
}

private fun compareSearchRemainder(a: String, b: String): Int {
    val minLen = minOf(a.length, b.length)
    for (i in 0 until minLen) {
        val ca = a[i]
        val cb = b[i]
        val pa = searchCharBucket(ca)
        val pb = searchCharBucket(cb)
        if (pa != pb) return pa - pb
        val la = ca.lowercaseChar()
        val lb = cb.lowercaseChar()
        if (la != lb) return la.compareTo(lb)
    }
    return a.length.compareTo(b.length)
}
