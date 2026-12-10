package com.jc.laclave.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PassCardItem(
    note: PassNoteDto,
    index: Int,
    isDark: Boolean,
    isExpanded: Boolean,
    isPasswordVisible: Boolean,
    allowPasswordCopy: Boolean,
    onToggleExpand: () -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onLongPressEdit: () -> Unit,
    onCopyAccount: (String) -> Unit,
    onCopyPassword: (String) -> Unit,
    onCopyExtraLine: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val dimens = LocalLaClaveDimens.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val screenWidthPx = context.resources.displayMetrics.widthPixels.toFloat() + with(density) { 24.dp.toPx() }

    val slideInX = remember(note.id) { Animatable(-screenWidthPx) }
    LaunchedEffect(note.id) {
        delay((index * 45L).coerceAtMost(220L))
        slideInX.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 380, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
        )
    }

    val expandedAlpha = remember(isExpanded) { Animatable(if (isExpanded) 0f else 1f) }
    LaunchedEffect(isExpanded) {
        if (isExpanded) {
            delay(150L)
            expandedAlpha.animateTo(1f, tween(300))
        }
    }

    val catColor = parseHexColor(note.color, isDark = isDark)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val slotBg = if (isDark) Color.Transparent else Color.White
    val btnBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA)
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = slideInX.value }
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, borderColor, RoundedCornerShape(24.dp))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleExpand,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPressEdit()
                }
            )
            .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
        shape = RoundedCornerShape(24.dp),
        color = if (isDark) MaterialTheme.colorScheme.surface.copy(alpha = 0.98f) else Color(0xFAFFFFFF),
        shadowElevation = if (isExpanded) 12.dp else 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = note.title,
                    fontSize = dimens.text2xl,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = dimens.text2xl * 1.2f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 15.dp)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (note.uris.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = "已配置自动填充",
                            tint = catColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Surface(
                        color = catColor,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = note.category,
                            fontSize = dimens.textXs,
                            fontWeight = LaClaveBoldWeight,
                            color = onAccentColor(isDark),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier.graphicsLayer { alpha = expandedAlpha.value },
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // 账号行
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(slotBg)
                            .padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 15.dp)) {
                            Text("账号", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = note.account,
                                fontSize = dimens.textBase,
                                fontWeight = LaClaveBoldWeight,
                                lineHeight = dimens.textBase * 1.25f,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        SquareIconAction(
                            bg = btnBg,
                            iconTint = catColor,
                            icon = Icons.Rounded.ContentCopy,
                            contentDescription = "复制账号",
                            onClick = { onCopyAccount(note.account) }
                        )
                    }

                    // 密码行
                    val pwd = note.password.orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(slotBg)
                            .padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 15.dp)) {
                            Text("密码", fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                            Spacer(modifier = Modifier.height(1.dp))
                            AnimatedContent(
                                targetState = isPasswordVisible,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                                label = "pwd_vis"
                            ) { vis ->
                                Text(
                                    text = if (vis) pwd else "••••••••",
                                    fontSize = dimens.textBase,
                                    fontWeight = LaClaveBoldWeight,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 2.sp,
                                    lineHeight = dimens.textBase * 1.25f,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (allowPasswordCopy && isPasswordVisible && pwd.isNotEmpty()) {
                                SquareIconAction(
                                    bg = btnBg,
                                    iconTint = catColor,
                                    icon = Icons.Rounded.ContentCopy,
                                    contentDescription = "复制密码",
                                    onClick = { onCopyPassword(pwd) }
                                )
                            }
                            SquareIconAction(
                                bg = btnBg,
                                iconTint = MaterialTheme.colorScheme.onSurface,
                                icon = if (isPasswordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (isPasswordVisible) "隐藏密码" else "显示密码",
                                onClick = onTogglePasswordVisibility
                            )
                        }
                    }

                    // 附加信息逐行独立复制 (最多 8 行)
                    val extraLines = remember(note.extra) {
                        note.extra.orEmpty()
                            .lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .take(8)
                    }
                    if (extraLines.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "附加信息",
                                fontSize = dimens.textXs,
                                fontWeight = LaClaveBoldWeight,
                                color = mutedColor,
                                modifier = Modifier.padding(start = 14.dp, bottom = 2.dp)
                            )
                            extraLines.forEach { line ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(slotBg)
                                        .padding(start = 14.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = line,
                                        fontSize = dimens.textSm,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        lineHeight = dimens.textSm * 1.2f,
                                        modifier = Modifier.weight(1f).padding(end = 15.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(btnBg)
                                            .jellyClickable { onCopyExtraLine(line) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "复制附加信息",
                                            tint = catColor,
                                            modifier = Modifier.size(13.3.dp)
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

@Composable
private fun SquareIconAction(
    bg: Color,
    iconTint: Color,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .jellyClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(dimens.iconSm)
        )
    }
}
