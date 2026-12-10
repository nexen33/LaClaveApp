package com.jc.laclave.ui.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.components.ColorPaletteGrid
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.state.EditorDraft
import com.jc.laclave.ui.state.PasswordGenerator
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalFontSizeMode
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * 1:1 复刻原版 PassDrawer.tsx 贴底双横线物理拉出抽屉：
 * - 收起态计入系统导航栏底部安全区，仅露出 60dp 把手，消除矩形阴影白框伪影
 * - 展开态顶部留白 5dp 紧贴顶栏下方；下滑关闭期间保留表单内容直至沉底
 * - 全部输入框采用无浮动标签原生圆角方框 LaClaveInputBox，内嵌分类浮层与「随机」按钮
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PassEditorDrawer(
    isOpen: Boolean,
    isSearchDrawerHidden: Boolean,
    isDark: Boolean,
    editingNote: PassNoteDto?,
    editorUris: List<String>,
    editorDraft: EditorDraft?,
    isAutofillConfigOpen: Boolean,
    magneticTopDrawerBottomPx: Float?,
    allNotes: List<PassNoteDto>,
    onOpenNew: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (PassNoteDto) -> Unit,
    onRequestDelete: (Long) -> Unit,
    onOpenAutofillBinding: (accentHex: String) -> Unit,
    onDraftChange: (EditorDraft) -> Unit,
    onBaseSunkTopMeasured: (Float) -> Unit,
    onShowAlert: (String) -> Unit
) {
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val dimens = LocalLaClaveDimens.current
    val fontMode = LocalFontSizeMode.current
    val scope = rememberCoroutineScope()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    val categoryColorMap = remember(allNotes) {
        val map = linkedMapOf<String, String>()
        allNotes.forEach { n ->
            if (!map.containsKey(n.category)) map[n.category] = n.color ?: VibrantColors.PALETTE[0]
        }
        map
    }
    val existingCats = remember(categoryColorMap) {
        (listOf("银行", "邮箱", "其他") + categoryColorMap.keys).distinct()
    }
    val usedColors = remember(categoryColorMap) { categoryColorMap.values.toSet() }
    val isOverloaded = usedColors.size >= VibrantColors.PALETTE.size
    val fallbackColor = remember(usedColors) {
        VibrantColors.PALETTE.firstOrNull { it !in usedColors } ?: VibrantColors.PALETTE[0]
    }

    var cachedEditingId by remember { mutableStateOf<Long?>(null) }
    var cachedUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var displayedUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var wasAutofillConfigOpen by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("银行") }
    var isCustomCategory by remember { mutableStateOf(false) }
    var customCategoryName by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf(categoryColorMap["银行"] ?: fallbackColor) }
    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf("") }
    var catMenuExpanded by remember { mutableStateOf(false) }

    fun syncDraft(
        nextEditingId: Long? = cachedEditingId,
        nextTitle: String = title,
        nextSelectedCat: String = selectedCategory,
        nextIsCustomCat: Boolean = isCustomCategory,
        nextCustomCatName: String = customCategoryName,
        nextColorHex: String = selectedColorHex,
        nextAccount: String = account,
        nextPassword: String = password,
        nextExtra: String = extra
    ) {
        onDraftChange(
            EditorDraft(
                editingNoteId = nextEditingId,
                title = nextTitle,
                selectedCategory = nextSelectedCat,
                isCustomCategory = nextIsCustomCat,
                customCategoryName = nextCustomCatName,
                selectedColorHex = nextColorHex,
                account = nextAccount,
                password = nextPassword,
                extra = nextExtra
            )
        )
    }

    // 仅在 isOpen == true 且切换目标条目时同步表单，优先恢复 editorDraft 以保证锁屏重解锁零丢失
    LaunchedEffect(isOpen, editingNote?.id) {
        if (isOpen) {
            val draft = editorDraft
            if (draft != null) {
                cachedEditingId = draft.editingNoteId
                title = draft.title
                selectedCategory = draft.selectedCategory
                isCustomCategory = draft.isCustomCategory
                customCategoryName = draft.customCategoryName
                selectedColorHex = draft.selectedColorHex
                account = draft.account
                password = draft.password
                extra = draft.extra
            } else {
                cachedEditingId = editingNote?.id
                title = editingNote?.title ?: ""
                selectedCategory = editingNote?.category ?: "银行"
                isCustomCategory = false
                customCategoryName = ""
                selectedColorHex = editingNote?.color ?: categoryColorMap["银行"] ?: fallbackColor
                account = editingNote?.account ?: ""
                password = editingNote?.password ?: ""
                extra = editingNote?.extra ?: ""
            }
            catMenuExpanded = false
        }
    }
    LaunchedEffect(isOpen, editorUris) {
        if (isOpen) {
            cachedUris = editorUris
            if (!isAutofillConfigOpen && !wasAutofillConfigOpen) {
                displayedUris = editorUris
            }
        }
    }
    LaunchedEffect(isAutofillConfigOpen) {
        if (isAutofillConfigOpen) {
            wasAutofillConfigOpen = true
            focusManager.clearFocus(force = true)
            catMenuExpanded = false
        } else if (wasAutofillConfigOpen) {
            // 配置面板开始收回后在编辑抽屉回位收尾瞬间同步铭牌，保证缩扩与新配色淡入干脆跟手
            delay(170L)
            wasAutofillConfigOpen = false
            displayedUris = cachedUris
        }
    }

    val activeCatName = if (isCustomCategory) customCategoryName.trim() else selectedCategory
    val boundColorHex = categoryColorMap[activeCatName]
    val disabledPaletteColors = remember(boundColorHex, usedColors, activeCatName, allNotes) {
        if (boundColorHex != null) {
            VibrantColors.PALETTE.filterNot { it.equals(boundColorHex, ignoreCase = true) }.toSet()
        } else {
            allNotes.filter { it.category != activeCatName }.mapNotNull { it.color }.toSet()
        }
    }
    val activeAccent = parseHexColor(selectedColorHex, isDark = isDark)

    var containerTopInRootPx by remember { mutableStateOf(0f) }
    var surfaceTopInRootPx by remember { mutableStateOf(0f) }
    var titleRowBottomInDrawerPx by remember { mutableStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                containerTopInRootPx = coords.positionInRoot().y
            }
            .zIndex(30f)
    ) {
        val fullHeightPx = with(density) { maxHeight.toPx() }
        val handleHeightPx = with(density) { 60.dp.toPx() }
        val openTopPx = 0f
        val navBarBottomPx = with(density) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx()
        }
        val collapsedVisiblePx = handleHeightPx + navBarBottomPx.coerceAtMost(with(density) { 20.dp.toPx() })
        val collapsedOffsetPx = (fullHeightPx - collapsedVisiblePx).coerceAtLeast(openTopPx)
        val measuredSunkOffsetPx = if (titleRowBottomInDrawerPx > 0f) {
            (fullHeightPx - titleRowBottomInDrawerPx - navBarBottomPx - with(density) { 10.dp.toPx() })
                .coerceIn(fullHeightPx * 0.35f, fullHeightPx * 0.80f)
        } else {
            fullHeightPx * 0.65f
        }
        val isMagneticActive = isOpen && (isAutofillConfigOpen || magneticTopDrawerBottomPx != null)
        val targetOffsetPx = when {
            isMagneticActive && magneticTopDrawerBottomPx != null ->
                (magneticTopDrawerBottomPx + with(density) { 14.dp.toPx() } - containerTopInRootPx)
                    .coerceIn(openTopPx, measuredSunkOffsetPx)
            isOpen -> openTopPx
            isSearchDrawerHidden -> fullHeightPx + handleHeightPx
            else -> collapsedOffsetPx
        }

        val offsetY = remember { Animatable(targetOffsetPx) }
        var isGestureDragging by remember { mutableStateOf(false) }
        var isProgrammaticTransition by remember { mutableStateOf(false) }

        LaunchedEffect(isOpen, containerTopInRootPx, measuredSunkOffsetPx) {
            if (isOpen) {
                onBaseSunkTopMeasured(containerTopInRootPx + measuredSunkOffsetPx)
            }
        }

        // 顶部配置抽屉存在期间由其可视底边单源磁吸驱动，始终锁紧 14dp 间距
        LaunchedEffect(isMagneticActive, targetOffsetPx) {
            if (isMagneticActive && !isGestureDragging) {
                offsetY.snapTo(targetOffsetPx)
            }
        }

        // 非人为销毁兜底：若配置抽屉已不存在于组合树，强制将主编辑抽屉回位至常规位置
        LaunchedEffect(isOpen, isAutofillConfigOpen, magneticTopDrawerBottomPx) {
            if (isOpen && isAutofillConfigOpen && magneticTopDrawerBottomPx == null) {
                delay(480L)
                if (!isGestureDragging) {
                    isProgrammaticTransition = true
                    offsetY.animateTo(openTopPx, animationSpec = spatialSpec)
                    isProgrammaticTransition = false
                }
            }
        }

        LaunchedEffect(isOpen, isSearchDrawerHidden, isMagneticActive) {
            if (!isMagneticActive) {
                isProgrammaticTransition = true
                offsetY.animateTo(targetOffsetPx, animationSpec = spatialSpec)
                isProgrammaticTransition = false
            }
        }

        // 视口尺寸因键盘弹出/收起变化时直接吸附，杜绝抽屉内容闪现再变空白
        LaunchedEffect(collapsedOffsetPx, fullHeightPx) {
            if (!isGestureDragging && !isProgrammaticTransition && !isMagneticActive) {
                offsetY.snapTo(targetOffsetPx)
            }
        }

        val drawerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        val inputBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
        val pmBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
        val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
        val dividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF0F0F0)
        val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val showDrawerContent = isOpen || isGestureDragging || (isProgrammaticTransition && offsetY.value < collapsedOffsetPx - 4f)
        val openProgress = ((collapsedOffsetPx - offsetY.value) / (collapsedOffsetPx - openTopPx).coerceAtLeast(1f))
            .coerceIn(0f, 1f)
        val drawerContentAlpha = if (openProgress >= 0.5f) {
            1f
        } else {
            val fadeProgress = ((0.5f - openProgress) / (0.5f - 0.04f)).coerceIn(0f, 1f)
            cos(fadeProgress * (Math.PI / 2.0)).toFloat().coerceIn(0f, 1f)
        }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, offsetY.value.roundToInt()) },
            shape = drawerShape,
            color = inputBg,
            shadowElevation = if (isOpen) 20.dp else 8.dp
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        surfaceTopInRootPx = coords.positionInRoot().y
                    }
            ) {
                // 顶部物理拉出双横线把手区 (手势跟随 + 渐近有界越界回弹 + iOS 阻尼比 1.0 带速度弹簧)
                val velocityTracker = remember { VelocityTracker() }
                val maxOverscrollPx = with(density) { 28.dp.toPx() }
                var rawDragY by remember { mutableStateOf(0f) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(isOpen, isAutofillConfigOpen, fullHeightPx, collapsedOffsetPx) {
                            if (isAutofillConfigOpen) return@pointerInput
                            detectVerticalDragGestures(
                                onDragStart = {
                                    isGestureDragging = true
                                    rawDragY = offsetY.value
                                    velocityTracker.resetTracking()
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    rawDragY += dragAmount
                                    val clamped = when {
                                        rawDragY < openTopPx -> {
                                            val excess = openTopPx - rawDragY
                                            openTopPx - maxOverscrollPx * (1f - 1f / (1f + excess / maxOverscrollPx))
                                        }
                                        rawDragY > collapsedOffsetPx -> {
                                            val excess = rawDragY - collapsedOffsetPx
                                            collapsedOffsetPx + maxOverscrollPx * (1f - 1f / (1f + excess / maxOverscrollPx))
                                        }
                                        else -> rawDragY
                                    }
                                    scope.launch { offsetY.snapTo(clamped) }
                                },
                                onDragCancel = {
                                    isGestureDragging = false
                                    scope.launch {
                                        offsetY.animateTo(
                                            targetValue = if (isOpen) openTopPx else collapsedOffsetPx,
                                            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                                        )
                                    }
                                },
                                onDragEnd = {
                                    isGestureDragging = false
                                    val vy = velocityTracker.calculateVelocity().y
                                    val dismissThresholdPx = with(density) { 50.dp.toPx() }
                                    val openThresholdPx = with(density) { 30.dp.toPx() }
                                    val gestureSpring = spring<Float>(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                    scope.launch {
                                        if (isOpen) {
                                            if (offsetY.value > openTopPx + dismissThresholdPx || vy > 700f) {
                                                onDismiss()
                                                offsetY.animateTo(collapsedOffsetPx, animationSpec = gestureSpring, initialVelocity = vy)
                                            } else {
                                                offsetY.animateTo(openTopPx, animationSpec = gestureSpring, initialVelocity = vy)
                                            }
                                        } else {
                                            if (offsetY.value < collapsedOffsetPx - openThresholdPx || vy < -700f) {
                                                onOpenNew()
                                                offsetY.animateTo(openTopPx, animationSpec = gestureSpring, initialVelocity = vy)
                                            } else {
                                                offsetY.animateTo(collapsedOffsetPx, animationSpec = gestureSpring, initialVelocity = vy)
                                            }
                                        }
                                    }
                                }
                            )
                        }
                        .clickable(
                            enabled = !isOpen && !isAutofillConfigOpen,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onOpenNew() }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 50.dp, height = 4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF8E8E93).copy(alpha = 0.8f))
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 35.dp, height = 4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF8E8E93).copy(alpha = 0.5f))
                        )
                    }

                    if (showDrawerContent) {
                        ExemptLargeOnlyFontScale {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = drawerContentAlpha }
                            ) {
                            val headerDimens = LocalLaClaveDimens.current
                            val isAutofillConfigured = displayedUris.isNotEmpty()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 25.dp, end = 25.dp, bottom = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (cachedEditingId != null) "编辑账号" else "新增账号",
                                        fontSize = headerDimens.text2xl,
                                        fontWeight = FontWeight.Black,
                                        color = primaryText,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (cachedEditingId != null) {
                                        val delBg = if (isDark) Color(0xFF3A1F22) else Color(0xFFFFEBEE)
                                        val delFg = if (isDark) Color(0xFFFF7A72) else Color(0xFFD32F2F)
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(delBg)
                                                .jellyClickable { cachedEditingId?.let(onRequestDelete) }
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = null,
                                                tint = delFg,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = "删除",
                                                fontSize = headerDimens.textSm,
                                                fontWeight = LaClaveBoldWeight,
                                                color = delFg,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                val targetBadgeBg = when {
                                    isAutofillConfigured -> activeAccent.copy(alpha = if (isDark) 0.18f else 0.14f)
                                    isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    else -> Color(0xFFF5F5F7)
                                }
                                val targetBadgeFg = if (isAutofillConfigured) activeAccent else mutedColor
                                val badgeBg by animateColorAsState(
                                    targetValue = targetBadgeBg,
                                    animationSpec = tween(220),
                                    label = "autofill_badge_bg"
                                )
                                val badgeFg by animateColorAsState(
                                    targetValue = targetBadgeFg,
                                    animationSpec = tween(220),
                                    label = "autofill_badge_fg"
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(badgeBg)
                                        .jellyClickable(enabled = !isAutofillConfigOpen) {
                                            onOpenAutofillBinding(selectedColorHex)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AnimatedContent(
                                        targetState = isAutofillConfigured,
                                        transitionSpec = {
                                            (fadeIn(tween(180)) togetherWith fadeOut(tween(110))).using(
                                                SizeTransform(clip = false) { _, _ ->
                                                    tween(durationMillis = 220, easing = FastOutSlowInEasing)
                                                }
                                            )
                                        },
                                        label = "autofill_badge_content"
                                    ) { configured ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = if (configured) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                                                contentDescription = null,
                                                tint = badgeFg,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = if (configured) "自动填充" else "配置自动填充",
                                                fontSize = headerDimens.textSm,
                                                fontWeight = LaClaveBoldWeight,
                                                color = badgeFg,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = dividerColor)
                            }
                        }
                    }

                if (showDrawerContent) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .graphicsLayer { alpha = drawerContentAlpha }
                    ) {
                        val isCompactKeyboardViewport = maxHeight < 380.dp
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (isCompactKeyboardViewport) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                                .padding(start = 25.dp, end = 25.dp, top = 14.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                        var titleBoxHeightPx by remember { mutableIntStateOf(0) }
                        val syncedFieldHeightDp = if (titleBoxHeightPx > 0) with(density) { titleBoxHeightPx.toDp() } else 46.dp
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    val bottomInDrawer = (coords.positionInRoot().y + coords.size.height) - surfaceTopInRootPx
                                    if (bottomInDrawer > 0f && !isAutofillConfigOpen) {
                                        titleRowBottomInDrawerPx = bottomInDrawer
                                    }
                                },
                            horizontalArrangement = Arrangement.spacedBy(15.dp)
                        ) {
                            Column(modifier = Modifier.weight(1.3f)) {
                                Text("账号标题", fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedColor, modifier = Modifier.padding(bottom = 5.dp))
                                LaClaveInputBox(
                                    value = title,
                                    onValueChange = { title = it; syncDraft(nextTitle = it) },
                                    placeholder = "如: ING Bank",
                                    isDark = isDark,
                                    minHeight = 44.dp,
                                    fontWeight = LaClaveBoldWeight,
                                    modifier = Modifier.onGloballyPositioned { titleBoxHeightPx = it.size.height }
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text("分类", fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedColor, modifier = Modifier.padding(bottom = 5.dp))
                                if (isCustomCategory) {
                                    LaClaveInputBox(
                                        value = customCategoryName,
                                        onValueChange = {
                                            if (it.length <= 5) {
                                                customCategoryName = it
                                                val bound = categoryColorMap[it.trim()]
                                                if (bound != null) selectedColorHex = bound
                                                syncDraft(
                                                    nextCustomCatName = it,
                                                    nextColorHex = bound ?: selectedColorHex
                                                )
                                            } else {
                                                onShowAlert("分类名称最多只能输入 5 个字")
                                            }
                                        },
                                        placeholder = "输入新分类",
                                        isDark = isDark,
                                        minHeight = syncedFieldHeightDp,
                                        trailingReservedPadding = 32.dp,
                                        trailingContent = {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "取消自定义",
                                                tint = mutedColor,
                                                modifier = Modifier
                                                    .align(Alignment.CenterEnd)
                                                    .padding(end = 10.dp)
                                                    .size(dimens.iconBase)
                                                    .jellyClickable {
                                                        isCustomCategory = false
                                                        selectedCategory = "银行"
                                                        val resetColor = categoryColorMap["银行"] ?: fallbackColor
                                                        selectedColorHex = resetColor
                                                        syncDraft(
                                                            nextSelectedCat = "银行",
                                                            nextIsCustomCat = false,
                                                            nextColorHex = resetColor
                                                        )
                                                    }
                                            )
                                        }
                                    )
                                } else {
                                    var catBoxWidthPx by remember { mutableIntStateOf(0) }
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(syncedFieldHeightDp)
                                                .onGloballyPositioned { catBoxWidthPx = it.size.width }
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(pmBg)
                                                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) { catMenuExpanded = !catMenuExpanded }
                                                .padding(horizontal = 14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = selectedCategory,
                                                fontSize = dimens.textBase,
                                                fontWeight = LaClaveBoldWeight,
                                                color = if (categoryColorMap.containsKey(selectedCategory)) activeAccent else MaterialTheme.colorScheme.onSurface
                                            )
                                            Icon(
                                                imageVector = if (catMenuExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                contentDescription = null,
                                                tint = mutedColor,
                                                modifier = Modifier.size(dimens.iconBase)
                                            )
                                        }

                                        // 真正悬浮在表单之上的圆角滚动分类浮层 (继承 392dp 缩放密度并预留完整投影画布防 PopupWindow 裁剪)
                                        if (catMenuExpanded && catBoxWidthPx > 0) {
                                            val popupWidthDp = with(density) { catBoxWidthPx.toDp() }
                                            val shadowPadX = 14.dp
                                            val shadowPadTop = 4.dp
                                            val shadowPadBottom = 22.dp
                                            val popupOffsetX = with(density) { (-shadowPadX).roundToPx() }
                                            val popupOffsetY = with(density) { (syncedFieldHeightDp + 8.dp - shadowPadTop).roundToPx() }
                                            val dropDividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
                                            Popup(
                                                alignment = Alignment.TopStart,
                                                offset = IntOffset(popupOffsetX, popupOffsetY),
                                                onDismissRequest = { catMenuExpanded = false },
                                                properties = PopupProperties(focusable = true)
                                            ) {
                                                CompositionLocalProvider(LocalDensity provides density) {
                                                    Box(
                                                        modifier = Modifier.padding(
                                                            start = shadowPadX,
                                                            end = shadowPadX,
                                                            top = shadowPadTop,
                                                            bottom = shadowPadBottom
                                                        )
                                                    ) {
                                                        Surface(
                                                            modifier = Modifier
                                                                .width(popupWidthDp)
                                                                .heightIn(max = 200.dp)
                                                                .shadow(
                                                                    elevation = 16.dp,
                                                                    shape = RoundedCornerShape(14.dp),
                                                                    ambientColor = Color.Black.copy(alpha = 0.30f),
                                                                    spotColor = Color.Black.copy(alpha = 0.30f)
                                                                ),
                                                            shape = RoundedCornerShape(14.dp),
                                                            color = pmBg,
                                                            border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
                                                        ) {
                                                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                                                existingCats.forEach { cat ->
                                                                    val isSel = cat == selectedCategory
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .fillMaxWidth()
                                                                            .clickable {
                                                                                isCustomCategory = false
                                                                                selectedCategory = cat
                                                                                if (!categoryColorMap.containsKey(cat) && isOverloaded) {
                                                                                    onShowAlert("色盘已全部分配！现开放自由选择。")
                                                                                }
                                                                                val nextHex = categoryColorMap[cat] ?: fallbackColor
                                                                                selectedColorHex = nextHex
                                                                                catMenuExpanded = false
                                                                                syncDraft(
                                                                                    nextSelectedCat = cat,
                                                                                    nextIsCustomCat = false,
                                                                                    nextColorHex = nextHex
                                                                                )
                                                                            }
                                                                            .padding(horizontal = 18.dp, vertical = 14.dp)
                                                                    ) {
                                                                        Text(
                                                                            text = cat,
                                                                            fontSize = dimens.textBase,
                                                                            fontWeight = if (isSel) LaClaveBoldWeight else FontWeight.Normal,
                                                                            color = if (isSel && categoryColorMap.containsKey(cat)) parseHexColor(categoryColorMap[cat], isDark = isDark) else MaterialTheme.colorScheme.onSurface
                                                                        )
                                                                    }
                                                                    HorizontalDivider(color = dropDividerColor)
                                                                }
                                                                Box(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .clickable {
                                                                            if (isOverloaded) onShowAlert("色盘已全部分配！现开放自由选择。")
                                                                            isCustomCategory = true
                                                                            customCategoryName = ""
                                                                            selectedColorHex = fallbackColor
                                                                            catMenuExpanded = false
                                                                            syncDraft(
                                                                                nextIsCustomCat = true,
                                                                                nextCustomCatName = "",
                                                                                nextColorHex = fallbackColor
                                                                            )
                                                                        }
                                                                        .padding(horizontal = 18.dp, vertical = 14.dp)
                                                                ) {
                                                                    Text("自定义", fontSize = dimens.textBase, color = MaterialTheme.colorScheme.onSurface)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Column {
                            Text(
                                text = if (isOverloaded) "标记颜色 (限制解除)" else "标记颜色 (与分类绑定)",
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = mutedColor,
                                modifier = Modifier.padding(bottom = 5.dp)
                            )
                            ColorPaletteGrid(
                                selectedColorHex = selectedColorHex,
                                disabledColors = disabledPaletteColors,
                                onSelectColor = {
                                    selectedColorHex = it
                                    syncDraft(nextColorHex = it)
                                },
                                onDisabledClick = {
                                    onShowAlert(if (boundColorHex != null) "已被绑定颜色" else "已被其他分类占用")
                                },
                                isDark = isDark
                            )
                        }

                        Column {
                            Text("账号", fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedColor, modifier = Modifier.padding(bottom = 5.dp))
                            LaClaveInputBox(
                                value = account,
                                onValueChange = { account = it; syncDraft(nextAccount = it) },
                                placeholder = "用户名/邮箱/手机号",
                                isDark = isDark,
                                minHeight = 44.dp
                            )
                        }

                        Column {
                            Text("密码", fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedColor, modifier = Modifier.padding(bottom = 5.dp))
                            LaClaveInputBox(
                                value = password,
                                onValueChange = { password = it; syncDraft(nextPassword = it) },
                                placeholder = "自定义/随机",
                                isDark = isDark,
                                minHeight = 44.dp,
                                trailingReservedPadding = 68.dp,
                                trailingContent = {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .padding(4.dp)
                                            .height(36.dp)
                                            .shadow(4.dp, RoundedCornerShape(10.dp), ambientColor = activeAccent, spotColor = activeAccent)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(activeAccent)
                                            .jellyClickable {
                                                val generated = PasswordGenerator.generate()
                                                password = generated
                                                syncDraft(nextPassword = generated)
                                            }
                                            .padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "随机",
                                            fontSize = dimens.textSm,
                                            fontWeight = LaClaveBoldWeight,
                                            color = onAccentColor(isDark)
                                        )
                                    }
                                }
                            )
                        }

                        Column(
                            modifier = if (isCompactKeyboardViewport) {
                                Modifier.fillMaxWidth()
                            } else {
                                Modifier.weight(1f).fillMaxWidth()
                            }
                        ) {
                            Text("附加信息 (最多 8 行)", fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedColor, modifier = Modifier.padding(bottom = 5.dp))
                            LaClaveInputBox(
                                value = extra,
                                onValueChange = {
                                    if (it.lines().size <= 8) {
                                        extra = it
                                        syncDraft(nextExtra = it)
                                    } else onShowAlert("最多输入 8 行")
                                },
                                placeholder = "如密保问题...",
                                isDark = isDark,
                                singleLine = false,
                                minHeight = 60.dp,
                                internalScroll = !isCompactKeyboardViewport,
                                modifier = if (isCompactKeyboardViewport) {
                                    Modifier.fillMaxWidth().height(96.dp)
                                } else {
                                    Modifier.weight(1f).fillMaxWidth()
                                }
                            )
                        }
                        }
                    }

                    HorizontalDivider(color = dividerColor)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .then(if (!isAutofillConfigOpen) Modifier.imePadding() else Modifier)
                            .padding(horizontal = 25.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        val btnModifier = if (fontMode == "large") Modifier.weight(1f).height(56.dp) else Modifier.weight(1f)
                        Box(
                            modifier = btnModifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(cancelBg)
                                .jellyClickable(onClick = onDismiss)
                                .then(if (fontMode != "large") Modifier.padding(vertical = 15.dp) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "取消",
                                fontSize = dimens.textLg,
                                fontWeight = LaClaveBoldWeight,
                                color = primaryText
                            )
                        }
                        Box(
                            modifier = btnModifier
                                .shadow(10.dp, RoundedCornerShape(16.dp), ambientColor = activeAccent, spotColor = activeAccent)
                                .clip(RoundedCornerShape(16.dp))
                                .background(activeAccent)
                                .jellyClickable {
                                    val finalCat = if (isCustomCategory) customCategoryName.trim() else selectedCategory
                                    if (title.isBlank() || finalCat.isBlank() || (account.isBlank() && password.isBlank())) {
                                        onShowAlert("请填写标题，并提供账号或密码！")
                                        return@jellyClickable
                                    }
                                    val note = PassNoteDto(
                                        id = cachedEditingId ?: System.currentTimeMillis(),
                                        title = title.trim(),
                                        category = finalCat,
                                        color = categoryColorMap[finalCat] ?: selectedColorHex,
                                        account = account.trim(),
                                        password = password,
                                        extra = extra.trim(),
                                        updatedAt = System.currentTimeMillis(),
                                        uris = cachedUris
                                    )
                                    onSave(note)
                                }
                                .then(if (fontMode != "large") Modifier.padding(vertical = 15.dp) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "确认保存",
                                fontSize = dimens.textLg,
                                fontWeight = LaClaveBoldWeight,
                                color = onAccentColor(isDark)
                            )
                        }
                    }
                }
            }
            if (isAutofillConfigOpen) {
                // 配置抽屉展开期间彻底封锁原抽屉内部一切触控与编辑
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(10f)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        }
                )
            }
            }
        }
    }
}
