package com.jc.laclave.ui.vault

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.components.ColorPaletteGrid
import com.jc.laclave.ui.components.HotpBadgeIcon
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.PasskeyBadgeIcon
import com.jc.laclave.ui.components.TotpBadgeIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.i18n.VaultLayoutPolicy
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalFontSizeMode
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class VaultListFilterKey(
    val sortMode: String,
    val filterAutofill: Boolean,
    val filterTotp: Boolean,
    val filterPasskey: Boolean
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VaultCategoryScreen(
    notes: List<PassNoteDto>,
    passkeys: List<PasskeyCredentialDto> = emptyList(),
    isDark: Boolean,
    selectedCategory: String?,
    expandedCardIds: Set<Long>,
    visiblePasswordIds: Set<Long>,
    fastCatEditEnabled: Boolean,
    allowPasswordCopy: Boolean,
    vaultSortMode: String = "created_asc",
    onSelectCategory: (String?) -> Unit,
    onToggleCardExpand: (Long) -> Unit,
    onTogglePasswordVisibility: (Long) -> Unit,
    onLongPressEditNote: (Long) -> Unit,
    onLongPressEditCategory: (String) -> Unit,
    onOpenQuickMove: (Long) -> Unit,
    onCopyPassword: (String) -> Unit,
    onUpdateVaultSortMode: (String) -> Unit = {},
    onShowAlert: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val dimens = LocalLaClaveDimens.current
    val s = LocalAppStrings.current
    val fontMode = LocalFontSizeMode.current
    val density = LocalDensity.current
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)

    val categoryColorMap = remember(notes) {
        val map = linkedMapOf<String, String>()
        notes.forEach { n ->
            if (!map.containsKey(n.category)) map[n.category] = n.color ?: VibrantColors.PALETTE[0]
        }
        map
    }
    val categoryCounts = remember(notes) { notes.groupingBy { it.category }.eachCount() }
    val allCategories = remember(categoryCounts) { categoryCounts.keys.toList() }
    val useSingleColumnLayout = remember(s.language.code, allCategories, fontMode) {
        VaultLayoutPolicy.useSingleColumnVaultLayout(s.language.code, allCategories, fontMode)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (notes.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = s.vaultEmpty,
                    fontSize = dimens.textLg,
                    fontWeight = LaClaveBoldWeight,
                    color = mutedColor.copy(alpha = 0.55f),
                    letterSpacing = 1.sp
                )
            }
        } else {
            AnimatedContent(
                targetState = selectedCategory,
                transitionSpec = {
                    if (targetState != null) {
                        (fadeIn(tween(260)) + slideInHorizontally(tween(300)) { it / 5 }) togetherWith fadeOut(tween(180))
                    } else {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    }
                },
                label = "vault_view_switch"
            ) { currentCat ->
                if (currentCat == null) {
                    val badgeSize = if (fontMode == "small") 32.dp else 36.dp
                    val badgeFontSize = if (fontMode == "small") 11.6.sp else 14.9.sp

                    if (useSingleColumnLayout) {
                        // 单列全圆角胶囊列表：外边距 25dp 对齐顶栏；左内边距=半圆半径对齐上下直线起点；
                        // 计数胶囊高度实测对齐左侧分类名字号真实行高，右沿严格对齐顶部栏 240dp 滑块右沿
                        val capsuleHeight = if (fontMode == "small") 54.dp else 58.dp
                        val capsuleRadius = capsuleHeight / 2f
                        val chevronSize = capsuleHeight / 3f
                        val chevronPad = capsuleHeight / 3f
                        val titleMeasurer = rememberTextMeasurer()
                        val titleTextStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                            fontSize = dimens.textXl,
                            fontWeight = FontWeight.Black
                        )
                        val countPillHeight = remember(dimens.textXl, density) {
                            val measuredPx = titleMeasurer.measure("Ag", style = titleTextStyle).size.height
                            with(density) { measuredPx.toDp() }.coerceIn(24.dp, capsuleHeight - 16.dp)
                        }
                        val singleListState = rememberLazyListState()
                        var singleCascadeActive by remember { mutableStateOf(true) }
                        LaunchedEffect(Unit) {
                            delay(420L)
                            singleCascadeActive = false
                        }
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            // 顶栏滑块宽 240dp 居中，其右沿距屏右 = (maxWidth - 240dp)/2；减去胶囊右外距 25dp 即计数胶囊右沿距胶囊右边缘距离
                            val pillRightInsetFromCapsule = ((maxWidth - 240.dp) / 2f - 25.dp)
                                .coerceAtLeast(chevronPad + chevronSize + 8.dp)
                            val gapBetweenPillAndChevron = (pillRightInsetFromCapsule - chevronPad - chevronSize)
                                .coerceAtLeast(8.dp)
                            LazyColumn(
                                state = singleListState,
                                contentPadding = PaddingValues(start = 25.dp, end = 25.dp, top = 20.dp, bottom = 80.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(allCategories, key = { _, cat -> cat }) { index, cat ->
                                    val hex = categoryColorMap[cat] ?: VibrantColors.PALETTE[0]
                                    val catColor = parseHexColor(hex, isDark = isDark)

                                    val shouldAnimateEnter = singleCascadeActive && !singleListState.isScrollInProgress && index < 10
                                    val enterAlpha = remember(cat) { Animatable(if (shouldAnimateEnter) 0f else 1f) }
                                    val startOffsetPx = with(density) { (-15).dp.toPx() }
                                    val enterY = remember(cat) { Animatable(if (shouldAnimateEnter) startOffsetPx else 0f) }
                                    LaunchedEffect(cat) {
                                        if (shouldAnimateEnter) {
                                            delay(index * 36L)
                                            val spec = tween<Float>(durationMillis = 360, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))
                                            launch { enterAlpha.animateTo(1f, spec) }
                                            launch { enterY.animateTo(0f, spec) }
                                        }
                                    }

                                    val interaction = remember { MutableInteractionSource() }
                                    val pressed by interaction.collectIsPressedAsState()
                                    val jellyScale by animateFloatAsState(
                                        targetValue = if (pressed) 0.95f else 1f,
                                        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
                                        label = "cat_capsule_jelly"
                                    )

                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                alpha = enterAlpha.value
                                                translationY = enterY.value
                                                scaleX = jellyScale
                                                scaleY = jellyScale
                                            }
                                            .clip(CircleShape)
                                            .border(1.dp, borderColor, CircleShape)
                                            .combinedClickable(
                                                interactionSource = interaction,
                                                indication = null,
                                                onClick = { onSelectCategory(cat) },
                                                onLongClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onLongPressEditCategory(cat)
                                                }
                                            )
                                            .animateItem(
                                                fadeInSpec = null,
                                                fadeOutSpec = null,
                                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                                            ),
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surface,
                                        shadowElevation = if (isDark) 0.dp else 3.dp
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(capsuleHeight)
                                                .padding(start = capsuleRadius, end = chevronPad),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = cat,
                                                fontSize = dimens.textXl,
                                                fontWeight = FontWeight.Black,
                                                color = catColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = 12.dp)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .widthIn(min = countPillHeight * 1.55f)
                                                    .height(countPillHeight)
                                                    .shadow(6.dp, CircleShape)
                                                    .clip(CircleShape)
                                                    .background(catColor)
                                                    .padding(horizontal = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = (categoryCounts[cat] ?: 0).toString(),
                                                    fontSize = badgeFontSize,
                                                    fontWeight = LaClaveBoldWeight,
                                                    color = onAccentColor(isDark),
                                                    lineHeight = badgeFontSize
                                                )
                                            }
                                            Spacer(Modifier.width(gapBetweenPillAndChevron))
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = mutedColor.copy(alpha = 0.65f),
                                                modifier = Modifier.size(chevronSize)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 80.dp),
                            horizontalArrangement = Arrangement.spacedBy(15.dp),
                            verticalArrangement = Arrangement.spacedBy(15.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(allCategories, key = { _, cat -> cat }) { index, cat ->
                                val hex = categoryColorMap[cat] ?: VibrantColors.PALETTE[0]
                                val catColor = parseHexColor(hex, isDark = isDark)

                                val enterAlpha = remember(cat) { Animatable(0f) }
                                val startOffsetPx = with(density) { (-15).dp.toPx() }
                                val enterY = remember(cat) { Animatable(startOffsetPx) }
                                LaunchedEffect(cat) {
                                    delay((index * 50L).coerceAtMost(600L))
                                    val spec = tween<Float>(durationMillis = 400, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))
                                    launch { enterAlpha.animateTo(1f, spec) }
                                    launch { enterY.animateTo(0f, spec) }
                                }

                                val interaction = remember { MutableInteractionSource() }
                                val pressed by interaction.collectIsPressedAsState()
                                val jellyScale by animateFloatAsState(
                                    targetValue = if (pressed) 0.95f else 1f,
                                    animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
                                    label = "cat_jelly"
                                )

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = enterAlpha.value
                                            translationY = enterY.value
                                            scaleX = jellyScale
                                            scaleY = jellyScale
                                        }
                                        .clip(RoundedCornerShape(20.dp))
                                        .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                                        .combinedClickable(
                                            interactionSource = interaction,
                                            indication = null,
                                            onClick = { onSelectCategory(cat) },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onLongPressEditCategory(cat)
                                            }
                                        )
                                        .animateItem(
                                            fadeInSpec = null,
                                            fadeOutSpec = null,
                                            placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                                        ),
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    shadowElevation = if (isDark) 0.dp else 3.dp
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 21.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = cat,
                                            fontSize = dimens.textXl,
                                            fontWeight = FontWeight.Black,
                                            color = catColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .widthIn(min = badgeSize)
                                                .height(badgeSize)
                                                .shadow(6.dp, RoundedCornerShape(badgeSize / 2))
                                                .clip(RoundedCornerShape(badgeSize / 2))
                                                .background(catColor)
                                                .padding(horizontal = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = (categoryCounts[cat] ?: 0).toString(),
                                                fontSize = badgeFontSize,
                                                fontWeight = LaClaveBoldWeight,
                                                color = onAccentColor(isDark),
                                                lineHeight = badgeFontSize
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val catHex = categoryColorMap[currentCat] ?: VibrantColors.PALETTE[0]
                    val catColor = parseHexColor(catHex, isDark = isDark)
                    val catNotes = remember(notes, currentCat) {
                        notes.filter { it.category == currentCat }
                    }
                    val passkeyEntryIds = remember(passkeys) {
                        passkeys.mapNotNull { it.entryId }.toHashSet()
                    }
                    val showPasskeyFilter = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                        passkeys.isNotEmpty()
                    var filterAutofill by remember(currentCat) { mutableStateOf(false) }
                    var filterTotp by remember(currentCat) { mutableStateOf(false) }
                    var filterPasskey by remember(currentCat) { mutableStateOf(false) }
                    LaunchedEffect(showPasskeyFilter) {
                        if (!showPasskeyFilter) filterPasskey = false
                    }
                    var editHintNonce by remember(currentCat) { mutableIntStateOf(1) }
                    var editHintVisible by remember(currentCat) { mutableStateOf(false) }
                    LaunchedEffect(currentCat, editHintNonce, catNotes.isNotEmpty()) {
                        if (catNotes.isEmpty() || editHintNonce <= 0) {
                            editHintVisible = false
                            return@LaunchedEffect
                        }
                        if (editHintNonce == 1) {
                            delay(180L)
                        }
                        editHintVisible = true
                        delay(4000L)
                        editHintVisible = false
                    }
                    val editHintAlpha by animateFloatAsState(
                        targetValue = if (editHintVisible && catNotes.isNotEmpty()) 1f else 0f,
                        animationSpec = tween(
                            durationMillis = if (editHintVisible) 240 else 280,
                            easing = FastOutSlowInEasing
                        ),
                        label = "vault_hold_edit_hint_alpha"
                    )
                    var showSortMenu by remember(currentCat) { mutableStateOf(false) }
                    var renderSortMenu by remember(currentCat) { mutableStateOf(false) }
                    LaunchedEffect(showSortMenu) {
                        if (showSortMenu) {
                            renderSortMenu = true
                        } else {
                            delay(150L)
                            renderSortMenu = false
                        }
                    }

                    val popupBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
                    val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
                    val listTransitionKey = VaultListFilterKey(
                        sortMode = vaultSortMode,
                        filterAutofill = filterAutofill,
                        filterTotp = filterTotp,
                        filterPasskey = showPasskeyFilter && filterPasskey
                    )

                    Box(modifier = Modifier.fillMaxSize()) {
                        // 顶部轻提示：垂直居中于顶部滑块下沿（-10dp）与「返回归档」文本上沿（+24dp）正中（+7dp）
                        if (editHintAlpha > 0.01f) {
                            ExemptLargeOnlyFontScale {
                                val hintDimens = LocalLaClaveDimens.current
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(20.dp)
                                        .offset(y = (-3).dp)
                                        .graphicsLayer { alpha = editHintAlpha }
                                        .zIndex(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.vaultHoldCardToEditHint,
                                        fontSize = hintDimens.textXs,
                                        fontWeight = FontWeight.Normal,
                                        color = mutedColor.copy(alpha = 0.65f),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 20.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .jellyClickable { onSelectCategory(null) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronLeft,
                                    contentDescription = s.vaultBackToCategories,
                                    tint = catColor,
                                    modifier = Modifier.size(dimens.iconLg)
                                )
                                Text(
                                    text = s.vaultBackToCategories,
                                    fontSize = dimens.textLg,
                                    fontWeight = LaClaveBoldWeight,
                                    color = catColor,
                                    maxLines = 1
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // 无边框主题色直触筛选开关（左：自动填充、TOTP）+ 右侧当前排序图标下拉
                                VaultQuickFilterToggle(
                                    icon = Icons.Rounded.Link,
                                    contentDescription = s.cdFilterAutofill,
                                    checked = filterAutofill,
                                    accentColor = catColor,
                                    isDark = isDark,
                                    onToggle = {
                                        showSortMenu = false
                                        filterAutofill = !filterAutofill
                                    }
                                )
                                VaultQuickFilterToggle(
                                    icon = TotpBadgeIcon,
                                    contentDescription = s.cdFilterTotp,
                                    checked = filterTotp,
                                    accentColor = catColor,
                                    isDark = isDark,
                                    onToggle = {
                                        showSortMenu = false
                                        filterTotp = !filterTotp
                                    }
                                )
                                if (showPasskeyFilter) {
                                    VaultQuickFilterToggle(
                                        icon = PasskeyBadgeIcon,
                                        contentDescription = s.cdFilterPasskey,
                                        checked = filterPasskey,
                                        accentColor = catColor,
                                        isDark = isDark,
                                        onToggle = {
                                            showSortMenu = false
                                            filterPasskey = !filterPasskey
                                        }
                                    )
                                }

                                Box {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .jellyClickable {
                                                showSortMenu = !showSortMenu
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        VaultSortOrderIcon(
                                            sortMode = vaultSortMode,
                                            tint = catColor,
                                            size = dimens.iconSm
                                        )
                                    }

                                    if (renderSortMenu) {
                                        val shadowPadX = 12.dp
                                        val shadowPadTop = 4.dp
                                        val shadowPadBottom = 20.dp
                                        val offsetX = with(density) { shadowPadX.roundToPx() }
                                        val offsetY = with(density) { (40.dp - shadowPadTop).roundToPx() }
                                        Popup(
                                            alignment = Alignment.TopEnd,
                                            offset = IntOffset(offsetX, offsetY),
                                            onDismissRequest = { showSortMenu = false },
                                            properties = PopupProperties(focusable = true)
                                        ) {
                                            CompositionLocalProvider(LocalDensity provides density) {
                                                var menuAnimVisible by remember { mutableStateOf(false) }
                                                LaunchedEffect(showSortMenu) {
                                                    menuAnimVisible = showSortMenu
                                                }
                                                Box(modifier = Modifier.width(196.dp + shadowPadX * 2)) {
                                                    androidx.compose.animation.AnimatedVisibility(
                                                        visible = menuAnimVisible,
                                                        enter = expandVertically(
                                                            animationSpec = tween(180, easing = FastOutSlowInEasing),
                                                            expandFrom = Alignment.Top
                                                        ) + fadeIn(tween(160, easing = FastOutSlowInEasing)),
                                                        exit = shrinkVertically(
                                                            animationSpec = tween(140, easing = FastOutSlowInEasing),
                                                            shrinkTowards = Alignment.Top
                                                        ) + fadeOut(tween(120, easing = FastOutSlowInEasing))
                                                    ) {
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
                                                                    .width(196.dp)
                                                                    .shadow(
                                                                        elevation = 16.dp,
                                                                        shape = RoundedCornerShape(14.dp),
                                                                        ambientColor = Color.Black.copy(alpha = 0.28f),
                                                                        spotColor = Color.Black.copy(alpha = 0.28f)
                                                                    ),
                                                                shape = RoundedCornerShape(14.dp),
                                                                color = popupBg,
                                                                border = BorderStroke(1.dp, borderColor)
                                                            ) {
                                                                Column {
                                                                    VaultSortMenuRow(
                                                                        sortMode = "created_asc",
                                                                        label = s.vaultSortOldest,
                                                                        selected = vaultSortMode == "created_asc",
                                                                        accentColor = catColor,
                                                                        primaryText = primaryText,
                                                                        onClick = {
                                                                            onUpdateVaultSortMode("created_asc")
                                                                            showSortMenu = false
                                                                        }
                                                                    )
                                                                    HorizontalDivider(color = borderColor)
                                                                    VaultSortMenuRow(
                                                                        sortMode = "created_desc",
                                                                        label = s.vaultSortNewest,
                                                                        selected = vaultSortMode == "created_desc",
                                                                        accentColor = catColor,
                                                                        primaryText = primaryText,
                                                                        onClick = {
                                                                            onUpdateVaultSortMode("created_desc")
                                                                            showSortMenu = false
                                                                        }
                                                                    )
                                                                    HorizontalDivider(color = borderColor)
                                                                    VaultSortMenuRow(
                                                                        sortMode = "title_az",
                                                                        label = s.vaultSortTitleAz,
                                                                        selected = vaultSortMode == "title_az",
                                                                        accentColor = catColor,
                                                                        primaryText = primaryText,
                                                                        onClick = {
                                                                            onUpdateVaultSortMode("title_az")
                                                                            showSortMenu = false
                                                                        }
                                                                    )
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

                        AnimatedContent(
                            targetState = listTransitionKey,
                            transitionSpec = {
                                fadeIn(tween(60)) togetherWith fadeOut(tween(130, easing = FastOutSlowInEasing))
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            label = "vault_category_reload"
                        ) { activeStateKey ->
                            val filteredForKey = remember(catNotes, passkeyEntryIds, activeStateKey) {
                                val filtered = catNotes.filter { note ->
                                    (!activeStateKey.filterAutofill || note.uris.isNotEmpty()) &&
                                        (!activeStateKey.filterTotp || !note.totpUri.isNullOrBlank()) &&
                                        (!activeStateKey.filterPasskey || note.id in passkeyEntryIds)
                                }
                                when (activeStateKey.sortMode) {
                                    "created_desc" -> filtered.sortedByDescending { it.id }
                                    "title_az" -> filtered.sortedWith { a, b ->
                                        val cmp = VaultMatcher.compareIssuerAtoZPinyin(a.title, b.title)
                                        if (cmp != 0) cmp else a.id.compareTo(b.id)
                                    }
                                    else -> filtered.sortedBy { it.id }
                                }
                            }

                            if (catNotes.isNotEmpty() && filteredForKey.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(bottom = 80.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = s.vaultFilterEmpty,
                                            fontSize = dimens.textBase,
                                            fontWeight = LaClaveBoldWeight,
                                            color = mutedColor
                                        )
                                        Spacer(Modifier.height(14.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(catColor.copy(alpha = if (isDark) 0.18f else 0.12f))
                                                .jellyClickable {
                                                    filterAutofill = false
                                                    filterTotp = false
                                                    filterPasskey = false
                                                }
                                                .padding(horizontal = 16.dp, vertical = 9.dp)
                                        ) {
                                            Text(
                                                text = s.vaultClearFilter,
                                                fontSize = dimens.textSm,
                                                fontWeight = LaClaveBoldWeight,
                                                color = catColor
                                            )
                                        }
                                    }
                                }
                            } else {
                                key(activeStateKey) {
                                    val listState = rememberLazyListState()
                                    var cascadeActive by remember { mutableStateOf(true) }
                                    LaunchedEffect(Unit) {
                                        delay(340L)
                                        cascadeActive = false
                                    }

                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(bottom = 80.dp)
                                    ) {
                                        itemsIndexed(filteredForKey, key = { _, item -> item.id }) { index, note ->
                                            val isExp = note.id in expandedCardIds
                                            val isPwdVisible = note.id in visiblePasswordIds
                                            val noteColor = remember(note.color, isDark) {
                                                parseHexColor(note.color, isDark = isDark)
                                            }
                                            val cardInteraction = remember(note.id) { MutableInteractionSource() }

                                            val shouldAnimateEnter = cascadeActive && !listState.isScrollInProgress && index <= 6
                                            val itemAlpha = remember(note.id) {
                                                Animatable(if (shouldAnimateEnter) 0f else 1f)
                                            }
                                            val itemStartOffsetPx = with(density) { 14.dp.toPx() }
                                            val itemOffsetY = remember(note.id) {
                                                Animatable(if (shouldAnimateEnter) itemStartOffsetPx else 0f)
                                            }
                                            LaunchedEffect(note.id) {
                                                if (shouldAnimateEnter) {
                                                    delay(index * 36L)
                                                    launch {
                                                        itemAlpha.animateTo(
                                                            1f,
                                                            tween(durationMillis = 240, easing = FastOutSlowInEasing)
                                                        )
                                                    }
                                                    launch {
                                                        itemOffsetY.animateTo(
                                                            0f,
                                                            tween(durationMillis = 280, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
                                                        )
                                                    }
                                                }
                                            }

                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .graphicsLayer {
                                                        alpha = itemAlpha.value
                                                        translationY = itemOffsetY.value
                                                    }
                                                    .clip(RoundedCornerShape(20.dp))
                                                    .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                                                    .combinedClickable(
                                                        interactionSource = cardInteraction,
                                                        indication = null,
                                                        onClick = { editHintNonce++ },
                                                        onLongClick = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onLongPressEditNote(note.id)
                                                        }
                                                    )
                                                    .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                                                shape = RoundedCornerShape(20.dp),
                                                color = MaterialTheme.colorScheme.surface
                                            ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 15.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = note.title,
                                                        fontSize = dimens.textLg,
                                                        fontWeight = FontWeight.Black,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f).padding(end = 10.dp)
                                                    )
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        if (note.uris.isNotEmpty()) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Link,
                                                                contentDescription = s.cdAutofillConfigured,
                                                                tint = noteColor.copy(alpha = 0.85f),
                                                                modifier = Modifier.size(15.dp)
                                                            )
                                                        }
                                                        if (!note.totpUri.isNullOrBlank()) {
                                                            val isHotpNote = note.totpUri.startsWith("otpauth://hotp/", ignoreCase = true)
                                                            Icon(
                                                                imageVector = if (isHotpNote) HotpBadgeIcon else TotpBadgeIcon,
                                                                contentDescription = s.cdTotpConfigured,
                                                                tint = noteColor.copy(alpha = 0.85f),
                                                                modifier = Modifier.size(15.dp)
                                                            )
                                                        }
                                                        if (note.id in passkeyEntryIds) {
                                                            Icon(
                                                                imageVector = PasskeyBadgeIcon,
                                                                contentDescription = s.cdPasskeyConfigured,
                                                                tint = noteColor.copy(alpha = 0.85f),
                                                                modifier = Modifier.size(15.dp)
                                                            )
                                                        }
                                                        Surface(
                                                            color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7),
                                                            shape = RoundedCornerShape(14.dp),
                                                            modifier = Modifier.jellyClickable {
                                                                if (fastCatEditEnabled) onOpenQuickMove(note.id)
                                                                else onShowAlert(s.vaultFastCatEditHintToast)
                                                            }
                                                        ) {
                                                            Text(
                                                                text = note.category,
                                                                fontSize = dimens.textSm,
                                                                fontWeight = LaClaveBoldWeight,
                                                                color = noteColor,
                                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                                            )
                                                        }
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(10.dp))

                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Person,
                                                        contentDescription = null,
                                                        tint = mutedColor,
                                                        modifier = Modifier.size(dimens.iconSm)
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Text(
                                                        text = note.account,
                                                        fontSize = dimens.textBase,
                                                        color = mutedColor
                                                    )
                                                }

                                                Spacer(modifier = Modifier.height(10.dp))

                                                val pwd = note.password.orEmpty()
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Key,
                                                            contentDescription = null,
                                                            tint = mutedColor,
                                                            modifier = Modifier.size(dimens.iconSm)
                                                        )
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        Text(
                                                            text = if (isPwdVisible) pwd else "••••••••",
                                                            fontSize = dimens.textBase,
                                                            fontFamily = FontFamily.Monospace,
                                                            color = mutedColor
                                                        )
                                                    }
                                                    if (allowPasswordCopy && isPwdVisible && pwd.isNotEmpty()) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.ContentCopy,
                                                            contentDescription = s.cdCopyPassword,
                                                            tint = mutedColor,
                                                            modifier = Modifier
                                                                .size(dimens.iconBase)
                                                                .jellyClickable { onCopyPassword(pwd) }
                                                        )
                                                    }
                                                }

                                                val extra = note.extra.orEmpty()
                                                if (isExp && extra.isNotBlank()) {
                                                    Spacer(modifier = Modifier.height(15.dp))
                                                    val dashColor = if (isDark) MaterialTheme.colorScheme.outline else Color(0xFFE5E5EA)
                                                    Canvas(modifier = Modifier.fillMaxWidth().height(1.dp)) {
                                                        drawLine(
                                                            color = dashColor,
                                                            start = Offset.Zero,
                                                            end = Offset(size.width, 0f),
                                                            strokeWidth = 1.dp.toPx(),
                                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(15.dp))
                                                    Text(
                                                        text = extra,
                                                        fontSize = dimens.textSm,
                                                        color = mutedColor,
                                                        lineHeight = dimens.textSm * 1.6f
                                                    )
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                                                    horizontalArrangement = Arrangement.End,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = if (isPwdVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                        contentDescription = if (isPwdVisible) s.cdHidePassword else s.cdShowPassword,
                                                        tint = mutedColor,
                                                        modifier = Modifier
                                                            .size(dimens.iconBase)
                                                            .jellyClickable { onTogglePasswordVisibility(note.id) }
                                                    )
                                                    if (extra.isNotBlank()) {
                                                        Spacer(modifier = Modifier.width(15.dp))
                                                        Icon(
                                                            imageVector = if (isExp) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                            contentDescription = s.cardLabelExtra,
                                                            tint = mutedColor,
                                                            modifier = Modifier
                                                                .size(dimens.iconLg)
                                                                .jellyClickable { onToggleCardExpand(note.id) }
                                                        )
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
            }
        }
    }
    }
}

/**
 * 仓库排序图标：
 * - "title_az" 使用系统 SortByAlpha
 * - "created_desc" / "created_asc" 使用系统无衬线粗体 "NEW" 与实心三角箭头组成均衡方形，严格对齐筛选图标尺寸
 */
@Composable
private fun VaultSortOrderIcon(
    sortMode: String,
    tint: Color,
    size: Dp
) {
    if (sortMode == "title_az") {
        Icon(
            imageVector = Icons.Rounded.SortByAlpha,
            contentDescription = LocalAppStrings.current.cdVaultSortMode,
            tint = tint,
            modifier = Modifier.size(size)
        )
        return
    }
    val isNewToOld = sortMode == "created_desc"
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val fontSizeSp = with(density) { (size * 0.40f).toSp() }
    val newStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = fontSizeSp,
        letterSpacing = (-0.3).sp,
        color = tint
    )
    val measuredNew = remember(fontSizeSp) { textMeasurer.measure("NEW", style = newStyle) }
    val arrowPath = remember { Path() }

    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val arrowW = w * 0.44f
        val arrowH = h * 0.25f
        val centerX = w / 2f

        arrowPath.reset()
        if (isNewToOld) {
            val topY = h * 0.08f
            arrowPath.moveTo(centerX, topY)
            arrowPath.lineTo(centerX + arrowW / 2f, topY + arrowH)
            arrowPath.lineTo(centerX - arrowW / 2f, topY + arrowH)
            arrowPath.close()
        } else {
            val bottomY = h * 0.92f
            arrowPath.moveTo(centerX - arrowW / 2f, bottomY - arrowH)
            arrowPath.lineTo(centerX + arrowW / 2f, bottomY - arrowH)
            arrowPath.lineTo(centerX, bottomY)
            arrowPath.close()
        }
        drawPath(path = arrowPath, color = tint)

        val textX = ((w - measuredNew.size.width) / 2f).coerceAtLeast(0f)
        val textY = if (isNewToOld) {
            (h * 0.94f - measuredNew.size.height).coerceAtLeast(h * 0.36f)
        } else {
            (h * 0.06f).coerceAtMost(h * 0.64f - measuredNew.size.height)
        }
        drawText(
            textLayoutResult = measuredNew,
            color = tint,
            topLeft = Offset(textX, textY)
        )
    }
}

@Composable
private fun VaultQuickFilterToggle(
    icon: ImageVector,
    contentDescription: String,
    checked: Boolean,
    accentColor: Color,
    isDark: Boolean,
    onToggle: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val bgAlpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "vault_filter_bg_alpha"
    )
    val iconProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(
            durationMillis = 180,
            delayMillis = if (checked) 35 else 0,
            easing = FastOutSlowInEasing
        ),
        label = "vault_filter_fg_prog"
    )
    val iconColor = lerp(accentColor, onAccentColor(isDark), iconProgress)
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accentColor.copy(alpha = bgAlpha))
            .jellyClickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(dimens.iconSm)
        )
    }
}

@Composable
private fun VaultSortMenuRow(
    sortMode: String,
    label: String,
    selected: Boolean,
    accentColor: Color,
    primaryText: Color,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VaultSortOrderIcon(
                sortMode = sortMode,
                tint = if (selected) accentColor else primaryText.copy(alpha = 0.72f),
                size = 16.dp
            )
            Text(
                text = label,
                fontSize = dimens.textSm,
                fontWeight = LaClaveBoldWeight,
                color = if (selected) accentColor else primaryText,
                maxLines = 1
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VaultCategoryDialogs(
    notes: List<PassNoteDto>,
    isDark: Boolean,
    quickMoveNoteId: Long?,
    editingCategoryName: String?,
    onDismissEditCategory: () -> Unit,
    onSaveCategoryEdit: (oldName: String, newName: String, colorHex: String) -> Unit,
    onDismissQuickMove: () -> Unit,
    onConfirmQuickMove: (noteId: Long, targetCategory: String, colorHex: String) -> Unit,
    onShowAlert: (String) -> Unit
) {
    var latchedEditCat by remember { mutableStateOf<String?>(null) }
    if (editingCategoryName != null) latchedEditCat = editingCategoryName
    var latchedMoveId by remember { mutableStateOf<Long?>(null) }
    if (quickMoveNoteId != null) latchedMoveId = quickMoveNoteId

    val dimens = LocalLaClaveDimens.current
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val primaryTextColor = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
    val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
    val s = LocalAppStrings.current
    val categoryColorMap = remember(notes) {
        val map = linkedMapOf<String, String>()
        notes.forEach { n ->
            if (!map.containsKey(n.category)) map[n.category] = n.color ?: VibrantColors.PALETTE[0]
        }
        map
    }
    val allCategories = remember(notes) { notes.map { it.category }.distinct() }

    // 修改分类属性弹窗 (外移至 Root 顶层，避免被父层 blur 连带模糊)
    val activeEditCat = latchedEditCat
    if (activeEditCat != null) {
        val editVisible = editingCategoryName != null
        val currentHex = categoryColorMap[activeEditCat] ?: VibrantColors.PALETTE[0]
        var nameInput by remember(activeEditCat, editVisible) {
            mutableStateOf(if (editVisible) activeEditCat else activeEditCat)
        }
        var colorInput by remember(activeEditCat) { mutableStateOf(currentHex) }
        val disabledColors = remember(notes, activeEditCat) {
            notes.filter { it.category != activeEditCat }.mapNotNull { it.color }.toSet()
        }

        LaClaveModalContainer(
            isDark = isDark,
            visible = editVisible,
            onDismiss = onDismissEditCategory,
            widthFraction = 0.80f,
            maxWidth = 320.dp,
            cornerRadius = 20.dp,
            contentPadding = 25.dp
        ) {
            Text(
                text = s.vaultEditCategoryTitle,
                fontSize = dimens.textLg,
                fontWeight = LaClaveBoldWeight,
                color = primaryTextColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(15.dp))
            val isNameLengthValid = VaultLayoutPolicy.isValidCategoryNameLength(
                candidate = nameInput,
                originalName = null,
                languageCode = s.language.code
            )
            val canSaveCategory = editVisible && nameInput.trim().isNotEmpty() && isNameLengthValid
            val saveBtnBg by animateColorAsState(
                targetValue = if (canSaveCategory) parseHexColor(colorInput, isDark = isDark) else cancelBg,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "cat_edit_save_bg"
            )
            val saveBtnText by animateColorAsState(
                targetValue = if (canSaveCategory) onAccentColor(isDark) else mutedColor,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "cat_edit_save_text"
            )
            LaClaveInputBox(
                value = nameInput,
                onValueChange = { next ->
                    if (editVisible) {
                        val wasValid = VaultLayoutPolicy.isValidCategoryNameLength(nameInput, null, s.language.code)
                        val nowValid = VaultLayoutPolicy.isValidCategoryNameLength(next, null, s.language.code)
                        nameInput = next
                        if (wasValid && !nowValid) {
                            onShowAlert(s.vaultCategoryNameTooLong)
                        }
                    }
                },
                placeholder = s.vaultCategoryNamePlaceholder,
                isDark = isDark,
                enabled = editVisible,
                isError = !isNameLengthValid,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(15.dp))
            ColorPaletteGrid(
                selectedColorHex = colorInput,
                disabledColors = disabledColors,
                onSelectColor = { if (editVisible) colorInput = it },
                onDisabledClick = { if (editVisible) onShowAlert(s.vaultColorOccupied) },
                isDark = isDark,
                showBorder = false
            )
            Spacer(Modifier.height(25.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(cancelBg)
                        .jellyClickable(enabled = editVisible, onClick = onDismissEditCategory)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(s.cancel, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight, color = mutedColor)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(saveBtnBg)
                        .jellyClickable(enabled = canSaveCategory) { onSaveCategoryEdit(activeEditCat, nameInput, colorInput) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(s.saveChanges, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight, color = saveBtnText)
                }
            }
        }
    }

    // 敏捷转移分类滚动弹窗
    val activeMoveId = latchedMoveId
    if (activeMoveId != null) {
        val moveVisible = quickMoveNoteId != null
        val noteToMove = notes.find { it.id == activeMoveId }
        LaClaveModalContainer(
            isDark = isDark,
            visible = moveVisible,
            onDismiss = onDismissQuickMove,
            widthFraction = 0.85f,
            maxWidth = 340.dp,
            cornerRadius = 24.dp,
            contentPadding = 25.dp
        ) {
            Text(
                text = s.vaultQuickMoveTitle,
                fontSize = dimens.textXl,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                color = primaryTextColor,
                modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)
            )
            LazyColumn(
                modifier = Modifier
                    .heightIn(max = 280.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            ) {
                items(allCategories) { cat ->
                    val isCurrent = noteToMove?.category == cat
                    val colorHex = categoryColorMap[cat] ?: VibrantColors.PALETTE[0]
                    val tint = parseHexColor(colorHex, isDark = isDark)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isCurrent) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = moveVisible && !isCurrent,
                                onClick = { onConfirmQuickMove(activeMoveId, cat, colorHex) }
                            )
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = cat, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight, color = tint)
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(dimens.iconBase)
                            )
                        }
                    }
                    HorizontalDivider(color = borderColor)
                }
            }
            Spacer(modifier = Modifier.height(15.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA))
                    .jellyClickable(enabled = moveVisible, onClick = onDismissQuickMove)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = s.cancel,
                    fontSize = dimens.textBase,
                    fontWeight = LaClaveBoldWeight,
                    color = primaryTextColor
                )
            }
        }
    }
}
