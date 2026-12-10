package com.jc.laclave.ui.editor

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.util.LruCache
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import com.jc.laclave.core.autofill.InstalledAppCatalog
import com.jc.laclave.core.autofill.InstalledLauncherApp
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.LaClaveSegmentedControl
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalFontSizeMode
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private object TopDrawerAppIconCache {
    val cache = LruCache<String, ImageBitmap>(48)
}

/**
 * 顶部滑入式自动填充配置抽屉：
 * - 锁存主题分类色防止收起动画期间回退红色
 * - 移除内部 imePadding，按 WindowInsets.ime 实时避让输入法（仅压缩列表，保证手输包名与双按钮完整）
 * - 满宽多停靠点指数柔光呼吸阴影，并向主编辑抽屉实时上报可视底边坐标实现单源磁吸联动
 */
@Composable
fun AutofillConfigTopDrawer(
    isOpen: Boolean,
    isDark: Boolean,
    accentHex: String?,
    accountTitle: String = "",
    initialUris: List<String>,
    baseSunkTopInRootPx: Float?,
    onWorkingUrisChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
    onLiveBottomChanged: (Float?) -> Unit,
    onShowAlert: (String) -> Unit
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dimens = LocalLaClaveDimens.current
    val fontMode = LocalFontSizeMode.current
    val zhInputTextHeight = with(density) { (dimens.textBase * 1.25f).toDp() }
    val enInputTextHeight = with(density) { (dimens.textBase * 1.15f).toDp() }

    // 锁存最近一次有效分类色，避免收起瞬间外层清空 accentHex 后闪现默认红
    var latchedAccentHex by remember { mutableStateOf(accentHex ?: "#007AFF") }
    LaunchedEffect(accentHex) {
        if (!accentHex.isNullOrBlank()) {
            latchedAccentHex = accentHex
        }
    }
    val accent = parseHexColor(latchedAccentHex, fallback = Color(0xFF007AFF), isDark = isDark)
    val muted = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val drawerBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
    val dividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF0F0F0)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)

    var workingUris by remember(isOpen) { mutableStateOf(initialUris.distinct()) }
    var newlyAddedUri by remember(isOpen) { mutableStateOf<String?>(null) }
    var displayedUris by remember(isOpen) { mutableStateOf(workingUris) }
    val chipListState = rememberLazyListState()
    fun updateWorkingUris(next: List<String>) {
        val distinct = next.distinct()
        newlyAddedUri = distinct.firstOrNull { it !in workingUris }
        workingUris = distinct
        if (distinct.isNotEmpty()) {
            displayedUris = distinct
        }
        onWorkingUrisChange(distinct)
    }
    LaunchedEffect(workingUris) {
        val added = newlyAddedUri
        if (added != null && workingUris.isNotEmpty()) {
            val idx = workingUris.indexOf(added)
            if (idx >= 0) {
                chipListState.animateScrollToItem(idx)
            }
        }
    }
    var activeTab by remember(isOpen) { mutableIntStateOf(0) }
    var appSearchQuery by remember(isOpen) { mutableStateOf("") }
    var domainInput by remember(isOpen) { mutableStateOf("") }
    var showManualPackage by remember(isOpen) { mutableStateOf(false) }
    var manualPackageInput by remember(isOpen) { mutableStateOf("") }

    val installedApps by InstalledAppCatalog.appsFlow.collectAsState()
    val appsLoaded by InstalledAppCatalog.isLoadedFlow.collectAsState()
    var shouldPlayLoadCascade by remember(isOpen) { mutableStateOf(!appsLoaded) }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            InstalledAppCatalog.refreshIncremental(context)
        } else {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(isOpen, appsLoaded) {
        if (isOpen && appsLoaded && shouldPlayLoadCascade) {
            delay(650L)
            shouldPlayLoadCascade = false
        }
    }

    val appLabelMap = remember(installedApps) {
        installedApps.associate { it.canonicalUri to it.label }
    }
    val recommendedApps = remember(installedApps, accountTitle, appSearchQuery) {
        if (appSearchQuery.isBlank() && accountTitle.isNotBlank()) {
            VaultMatcher.recommendAppsForTitle(installedApps, accountTitle)
        } else {
            emptyList()
        }
    }
    val filteredApps = remember(installedApps, appSearchQuery) {
        val q = appSearchQuery.trim()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
    }

    // 进度 0f = 完全收起在屏幕上方之外；1f = 滑入展开就位
    val slideProgress = remember { Animatable(0f) }
    var shouldRender by remember { mutableStateOf(isOpen) }
    var measuredDrawerHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(isOpen) {
        if (isOpen) {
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

    val infiniteTransition = rememberInfiniteTransition(label = "autofill_drawer_glow")
    val glowBreath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_breath"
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
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val gapPx = with(density) { 14.dp.toPx() }
        val baseMaxHeightPx = if (baseSunkTopInRootPx != null && baseSunkTopInRootPx > 0f) {
            (baseSunkTopInRootPx - gapPx).coerceIn(
                with(density) { 320.dp.toPx() },
                screenHeightPx * 0.78f
            )
        } else {
            screenHeightPx * 0.68f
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

        // 点击抽屉下方空白区域关闭配置面板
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
                    .shadow(
                        elevation = 8.dp,
                        shape = drawerShape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = drawerShape,
                color = drawerBg
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 主标题起点对齐顶栏「搜索/仓库」滑块顶部位置
                    ExemptLargeOnlyFontScale {
                        val titleDimens = LocalLaClaveDimens.current
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 25.dp, end = 25.dp, top = headerTopPad, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(titleDimens.iconBase)
                            )
                            Text(
                                text = "配置自动填充",
                                fontSize = titleDimens.text2xl,
                                fontWeight = FontWeight.Black,
                                color = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .padding(horizontal = 25.dp, vertical = 12.dp)
                    ) {
                        val chipEnterEaseOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
                        val chipExitEaseOut = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
                        AnimatedVisibility(
                            visible = workingUris.isNotEmpty(),
                            enter = expandVertically(
                                animationSpec = tween(durationMillis = 260, easing = chipEnterEaseOut),
                                expandFrom = Alignment.Top
                            ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                            exit = fadeOut(animationSpec = tween(durationMillis = 150)) +
                                shrinkVertically(
                                    animationSpec = tween(
                                        durationMillis = 220,
                                        delayMillis = 60,
                                        easing = chipExitEaseOut
                                    ),
                                    shrinkTowards = Alignment.Top
                                )
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                LazyRow(
                                    state = chipListState,
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(items = displayedUris, key = { it }) { uri ->
                                        val isNewlyAdded = uri == newlyAddedUri
                                        val enterSlideDp = remember(uri) {
                                            Animatable(if (isNewlyAdded) 28f else 0f)
                                        }
                                        LaunchedEffect(uri) {
                                            if (enterSlideDp.value > 0f) {
                                                enterSlideDp.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = tween(
                                                        durationMillis = 260,
                                                        easing = chipEnterEaseOut
                                                    )
                                                )
                                            }
                                        }
                                        val isApp = uri.startsWith(UriNormalizer.APP_SCHEME_PREFIX, ignoreCase = true)
                                        val display = if (isApp) {
                                            appLabelMap[uri] ?: UriNormalizer.extractPackageName(uri) ?: uri
                                        } else {
                                            UriNormalizer.normalizeWebUri(uri)?.host ?: uri
                                        }
                                        Row(
                                            modifier = Modifier
                                                .animateItem(
                                                    fadeInSpec = tween(180, easing = chipEnterEaseOut),
                                                    placementSpec = tween(260, easing = chipEnterEaseOut),
                                                    fadeOutSpec = tween(150, easing = chipExitEaseOut)
                                                )
                                                .graphicsLayer {
                                                    translationX = with(density) { enterSlideDp.value.dp.toPx() }
                                                }
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(accent.copy(alpha = if (isDark) 0.18f else 0.14f))
                                                .padding(start = 8.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isApp) Icons.Rounded.Smartphone else Icons.Rounded.Public,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = display,
                                                fontSize = dimens.textXs,
                                                fontWeight = LaClaveBoldWeight,
                                                color = accent,
                                                maxLines = 1
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "移除",
                                                tint = accent,
                                                modifier = Modifier
                                                    .size(15.dp)
                                                    .jellyClickable { updateWorkingUris(workingUris.filterNot { it == uri }) }
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        }

                        LaClaveSegmentedControl(
                            options = listOf("已安装应用", "网址域名"),
                            selectedIndex = activeTab,
                            activeTextColor = accent,
                            isDark = isDark,
                            onSelect = {
                                if (activeTab != it) {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    activeTab = it
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            cornerRadius = 11.dp,
                            innerPadding = 3.dp,
                            fontSize = dimens.textSm
                        )

                        Spacer(Modifier.height(12.dp))

                        // Tab 切换使用非线性 SizeTransform 平滑伸缩抽屉高度，配合磁吸同步联动下方编辑抽屉
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                (fadeIn(tween(180)) togetherWith fadeOut(tween(120))).using(
                                    SizeTransform(clip = false) { _, _ ->
                                        tween(
                                            durationMillis = 360,
                                            easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                        )
                                    }
                                )
                            },
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth(),
                            label = "autofill_config_tab_content"
                        ) { tab ->
                            if (tab == 0) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    LaClaveInputBox(
                                        value = appSearchQuery,
                                        onValueChange = { appSearchQuery = it },
                                        placeholder = "搜索应用名称或包名...",
                                        isDark = isDark,
                                        minHeight = Dp.Unspecified,
                                        verticalPadding = 11.dp,
                                        fixedSingleLineTextHeight = zhInputTextHeight,
                                        cornerRadius = 12.dp,
                                        trailingReservedPadding = if (appSearchQuery.isNotEmpty()) 38.dp else 0.dp,
                                        trailingContent = if (appSearchQuery.isNotEmpty()) {
                                            {
                                                TopDrawerClearButton(
                                                    isDark = isDark,
                                                    modifier = Modifier
                                                        .align(Alignment.CenterEnd)
                                                        .padding(end = 10.dp),
                                                    onClick = { appSearchQuery = "" }
                                                )
                                            }
                                        } else null
                                    )

                                    Spacer(Modifier.height(10.dp))

                                    val steadyLoadingHeightDp = (effectiveMaxHeightDp - 230.dp).coerceIn(180.dp, 380.dp)
                                    if (!appsLoaded || filteredApps.isEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f, fill = false)
                                                .fillMaxWidth()
                                                .height(steadyLoadingHeightDp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (!appsLoaded) "正在加载应用列表..." else "未找到匹配应用",
                                                fontSize = dimens.textSm,
                                                color = muted
                                            )
                                        }
                                    } else {
                                        val recVisualCount = recommendedApps.size
                                        val allowCascade = shouldPlayLoadCascade && appSearchQuery.isBlank()
                                        LazyColumn(
                                            modifier = Modifier
                                                .weight(1f, fill = false)
                                                .fillMaxWidth()
                                                .heightIn(min = 96.dp, max = 500.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
                                            contentPadding = PaddingValues(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (recommendedApps.isNotEmpty()) {
                                                item("rec_header") {
                                                    Text(
                                                        text = "推荐结果",
                                                        fontSize = dimens.textXs,
                                                        fontWeight = LaClaveBoldWeight,
                                                        color = accent,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                                    )
                                                }
                                                    itemsIndexed(
                                                        items = recommendedApps,
                                                        key = { _, app -> "rec_${app.packageName}" }
                                                    ) { idx, app ->
                                                        val bound = app.canonicalUri in workingUris
                                                        TopDrawerAppRow(
                                                            app = app,
                                                            bound = bound,
                                                            accent = accent,
                                                            isDark = isDark,
                                                            slotBg = slotBg,
                                                            muted = muted,
                                                            visualIndex = idx,
                                                            animateCascade = allowCascade && idx < 7,
                                                            onToggle = {
                                                                updateWorkingUris(
                                                                    if (bound) {
                                                                        workingUris.filterNot { it == app.canonicalUri }
                                                                    } else {
                                                                        workingUris + app.canonicalUri
                                                                    }
                                                                )
                                                            }
                                                        )
                                                    }
                                                    item("rec_divider") {
                                                        HorizontalDivider(
                                                            color = dividerColor,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                                itemsIndexed(
                                                    items = filteredApps,
                                                    key = { _, app -> app.packageName }
                                                ) { idx, app ->
                                                    val bound = app.canonicalUri in workingUris
                                                    val visualIndex = recVisualCount + idx
                                                    TopDrawerAppRow(
                                                        app = app,
                                                        bound = bound,
                                                        accent = accent,
                                                        isDark = isDark,
                                                        slotBg = slotBg,
                                                        muted = muted,
                                                        visualIndex = visualIndex,
                                                        animateCascade = allowCascade && visualIndex < 7,
                                                        onToggle = {
                                                            updateWorkingUris(
                                                                if (bound) {
                                                                    workingUris.filterNot { it == app.canonicalUri }
                                                                } else {
                                                                    workingUris + app.canonicalUri
                                                                }
                                                            )
                                                        }
                                                    )
                                                }
                                        }
                                    }

                                    Spacer(Modifier.height(8.dp))

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateContentSize(
                                                animationSpec = tween(260, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                                            )
                                    ) {
                                        if (!showManualPackage) {
                                            Row(
                                                modifier = Modifier
                                                    .jellyClickable { showManualPackage = true }
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                                                Text("手动输入包名", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = accent)
                                            }
                                        } else {
                                            LaClaveInputBox(
                                                value = manualPackageInput,
                                                onValueChange = { manualPackageInput = it },
                                                placeholder = "如: com.example.app",
                                                isDark = isDark,
                                                minHeight = Dp.Unspecified,
                                                verticalPadding = 11.dp,
                                                fixedSingleLineTextHeight = enInputTextHeight,
                                                cornerRadius = 12.dp,
                                                trailingReservedPadding = if (manualPackageInput.isNotEmpty()) 90.dp else 58.dp,
                                                trailingContent = {
                                                    Row(
                                                        modifier = Modifier
                                                            .align(Alignment.CenterEnd)
                                                            .padding(end = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        if (manualPackageInput.isNotEmpty()) {
                                                            TopDrawerClearButton(
                                                                isDark = isDark,
                                                                onClick = { manualPackageInput = "" }
                                                            )
                                                        }
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .background(accent)
                                                                .jellyClickable {
                                                                    val normalized = UriNormalizer.normalizeAppPackage(manualPackageInput)
                                                                    if (normalized == null) {
                                                                        onShowAlert("包名格式错误，请输入合法包名")
                                                                    } else {
                                                                        if (normalized !in workingUris) {
                                                                            updateWorkingUris(workingUris + normalized)
                                                                        }
                                                                        manualPackageInput = ""
                                                                    }
                                                                }
                                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                                        ) {
                                                            Text("添加", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = onAccentColor(isDark))
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    LaClaveInputBox(
                                        value = domainInput,
                                        onValueChange = { domainInput = it },
                                        placeholder = "输入域名或网址，如 github.com",
                                        isDark = isDark,
                                        minHeight = Dp.Unspecified,
                                        verticalPadding = 11.dp,
                                        fixedSingleLineTextHeight = zhInputTextHeight,
                                        cornerRadius = 12.dp,
                                        trailingReservedPadding = if (domainInput.isNotEmpty()) 96.dp else 62.dp,
                                        trailingContent = {
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.CenterEnd)
                                                    .padding(end = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (domainInput.isNotEmpty()) {
                                                    TopDrawerClearButton(
                                                        isDark = isDark,
                                                        onClick = { domainInput = "" }
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(accent)
                                                        .jellyClickable {
                                                            val normalized = UriNormalizer.normalizeWebUri(domainInput)
                                                            if (normalized == null) {
                                                                onShowAlert("网址格式错误或协议受限")
                                                            } else {
                                                                if (normalized.normalizedOrigin !in workingUris) {
                                                                    updateWorkingUris(workingUris + normalized.normalizedOrigin)
                                                                }
                                                                domainInput = ""
                                                            }
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                                ) {
                                                    Text("添加", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = onAccentColor(isDark))
                                                }
                                            }
                                        }
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "支持粘贴完整登录链接，将自动清洗保留安全域名。",
                                        fontSize = dimens.textXs,
                                        color = muted
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    // 底部双按钮完全对齐 PassEditorDrawer（1:1 均分、20.dp 间距、16.dp 圆角）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 25.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        val btnModifier = if (fontMode == "large") Modifier.weight(1f).height(56.dp) else Modifier.weight(1f)
                        Box(
                            modifier = btnModifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(slotBg)
                                .jellyClickable {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    onDismiss()
                                }
                                .then(if (fontMode != "large") Modifier.padding(vertical = 15.dp) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "取消",
                                fontSize = dimens.textLg,
                                fontWeight = LaClaveBoldWeight,
                                color = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
                            )
                        }
                        Box(
                            modifier = btnModifier
                                .shadow(10.dp, RoundedCornerShape(16.dp), ambientColor = accent, spotColor = accent)
                                .clip(RoundedCornerShape(16.dp))
                                .background(accent)
                                .jellyClickable {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    onConfirm(workingUris)
                                }
                                .then(if (fontMode != "large") Modifier.padding(vertical = 15.dp) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "保存配置",
                                fontSize = dimens.textLg,
                                fontWeight = LaClaveBoldWeight,
                                color = onAccentColor(isDark)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopDrawerClearButton(
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA))
            .jellyClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "清空",
            tint = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93),
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun TopDrawerAppRow(
    app: InstalledLauncherApp,
    bound: Boolean,
    accent: Color,
    isDark: Boolean,
    slotBg: Color,
    muted: Color,
    visualIndex: Int,
    animateCascade: Boolean,
    onToggle: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val dimens = LocalLaClaveDimens.current

    val rowAlpha = remember(animateCascade) { Animatable(if (animateCascade) 0f else 1f) }
    val startOffsetPx = remember(density) { with(density) { 14.dp.toPx() } }
    val rowOffsetY = remember(animateCascade) { Animatable(if (animateCascade) startOffsetPx else 0f) }
    LaunchedEffect(animateCascade) {
        if (animateCascade) {
            delay(visualIndex * 45L)
            val spec = tween<Float>(durationMillis = 260, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
            launch { rowAlpha.animateTo(1f, spec) }
            launch { rowOffsetY.animateTo(0f, spec) }
        }
    }

    val iconBitmap by produceState<ImageBitmap?>(
        initialValue = TopDrawerAppIconCache.cache.get(app.packageName),
        key1 = app.packageName
    ) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(app.packageName)
                    drawable.toBitmap(width = 72, height = 72).asImageBitmap().also {
                        TopDrawerAppIconCache.cache.put(app.packageName, it)
                    }
                }.getOrNull()
            }
            value = loaded
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = rowAlpha.value
                translationY = rowOffsetY.value
            }
            .clip(RoundedCornerShape(10.dp))
            .background(if (bound) accent.copy(alpha = if (isDark) 0.18f else 0.10f) else Color.Transparent)
            .jellyClickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap!!,
                    contentDescription = null,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(slotBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = null,
                        tint = muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = app.label,
                    fontSize = dimens.textSm,
                    fontWeight = LaClaveBoldWeight,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    fontSize = dimens.textXs,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (bound) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选择",
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
