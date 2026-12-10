package com.jc.laclave.ui.vault

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.components.ColorPaletteGrid
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalFontSizeMode
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VaultCategoryScreen(
    notes: List<PassNoteDto>,
    isDark: Boolean,
    selectedCategory: String?,
    expandedCardIds: Set<Long>,
    visiblePasswordIds: Set<Long>,
    fastCatEditEnabled: Boolean,
    allowPasswordCopy: Boolean,
    onSelectCategory: (String?) -> Unit,
    onToggleCardExpand: (Long) -> Unit,
    onTogglePasswordVisibility: (Long) -> Unit,
    onLongPressEditNote: (Long) -> Unit,
    onLongPressEditCategory: (String) -> Unit,
    onOpenQuickMove: (Long) -> Unit,
    onCopyPassword: (String) -> Unit,
    onShowAlert: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val dimens = LocalLaClaveDimens.current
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

    Box(modifier = Modifier.fillMaxSize()) {
        if (notes.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "目前无任何账号信息",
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
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 21.dp)
                                ) {
                                    Text(
                                        text = cat,
                                        fontSize = dimens.textXl,
                                        fontWeight = FontWeight.Black,
                                        color = catColor,
                                        modifier = Modifier.align(Alignment.CenterStart)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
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
                } else {
                    val catHex = categoryColorMap[currentCat] ?: VibrantColors.PALETTE[0]
                    val catColor = parseHexColor(catHex, isDark = isDark)
                    val catNotes = remember(notes, currentCat) {
                        notes.filter { it.category == currentCat }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(top = 20.dp, bottom = 20.dp)
                                .jellyClickable { onSelectCategory(null) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = "返回归档",
                                tint = catColor,
                                modifier = Modifier.size(dimens.iconLg)
                            )
                            Text(
                                text = "返回归档",
                                fontSize = dimens.textLg,
                                fontWeight = LaClaveBoldWeight,
                                color = catColor
                            )
                        }

                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 80.dp)
                        ) {
                            items(catNotes, key = { it.id }) { note ->
                                val isExp = note.id in expandedCardIds
                                val isPwdVisible = note.id in visiblePasswordIds
                                val noteColor = parseHexColor(note.color, isDark = isDark)

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onLongPressEditNote(note.id)
                                            }
                                        )
                                        .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                                        .animateItem(),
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
                                                        contentDescription = "已配置自动填充",
                                                        tint = noteColor.copy(alpha = 0.85f),
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                                Surface(
                                                    color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7),
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier.jellyClickable {
                                                        if (fastCatEditEnabled) onOpenQuickMove(note.id)
                                                        else onShowAlert("请在设置中开启「敏捷修改分类」")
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
                                                    contentDescription = "复制密码",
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
                                                contentDescription = "显隐密码",
                                                tint = mutedColor,
                                                modifier = Modifier
                                                    .size(dimens.iconBase)
                                                    .jellyClickable { onTogglePasswordVisibility(note.id) }
                                            )
                                            if (extra.isNotBlank()) {
                                                Spacer(modifier = Modifier.width(15.dp))
                                                Icon(
                                                    imageVector = if (isExp) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                    contentDescription = "展开附加信息",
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
                text = "修改分类属性",
                fontSize = dimens.textLg,
                fontWeight = LaClaveBoldWeight,
                color = primaryTextColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(15.dp))
            LaClaveInputBox(
                value = nameInput,
                onValueChange = {
                    if (editVisible) {
                        if (it.length <= 5) nameInput = it
                        else onShowAlert("分类名称最多只能输入 5 个字")
                    }
                },
                placeholder = "分类名称",
                isDark = isDark,
                enabled = editVisible,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(15.dp))
            ColorPaletteGrid(
                selectedColorHex = colorInput,
                disabledColors = disabledColors,
                onSelectColor = { if (editVisible) colorInput = it },
                onDisabledClick = { if (editVisible) onShowAlert("已被其他分类占用") },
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
                    Text("取消", fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight, color = mutedColor)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(parseHexColor(colorInput, isDark = isDark))
                        .jellyClickable(enabled = editVisible) { onSaveCategoryEdit(activeEditCat, nameInput, colorInput) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存修改", fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight, color = onAccentColor(isDark))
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
                text = "转移到其他分类",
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
                    text = "取消",
                    fontSize = dimens.textBase,
                    fontWeight = LaClaveBoldWeight,
                    color = primaryTextColor
                )
            }
        }
    }
}
