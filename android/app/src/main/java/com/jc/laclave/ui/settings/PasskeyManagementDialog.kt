package com.jc.laclave.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.PasskeyBadgeIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import kotlinx.coroutines.delay

private sealed interface PasskeyManageModalMode {
    data object List : PasskeyManageModalMode
    data class ConfirmUnlinkOne(val passkey: PasskeyCredentialDto, val boundTitle: String) : PasskeyManageModalMode
    data class ConfirmDeleteOne(val passkey: PasskeyCredentialDto, val boundTitle: String?) : PasskeyManageModalMode
    data class ConfirmClearAll(val totalCount: Int, val boundCount: Int) : PasskeyManageModalMode
}

@Composable
fun PasskeyManagementDialog(
    isOpen: Boolean,
    isDark: Boolean,
    passkeys: List<PasskeyCredentialDto>,
    notes: List<PassNoteDto>,
    groupAccent: Color? = null,
    onUnlinkOne: (credentialId: String) -> Unit,
    onDeleteOne: (credentialId: String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sortedPasskeys = remember(isOpen, passkeys) {
        if (!isOpen) emptyList()
        else passkeys.sortedWith(
            compareBy<PasskeyCredentialDto>({ it.rpId.lowercase() }, { it.userName.lowercase() }, { it.credentialId })
        )
    }
    val noteTitleById = remember(isOpen, notes) {
        if (!isOpen) emptyMap()
        else notes.associate { it.id to it.title }
    }

    var latchedPasskeys by remember { mutableStateOf<List<PasskeyCredentialDto>>(emptyList()) }
    var latchedNoteTitleById by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    if (isOpen) {
        latchedPasskeys = sortedPasskeys
        latchedNoteTitleById = noteTitleById
    }
    val displayPasskeys = if (isOpen) sortedPasskeys else latchedPasskeys
    val displayNoteTitleById = if (isOpen) noteTitleById else latchedNoteTitleById

    var modalMode by remember { mutableStateOf<PasskeyManageModalMode>(PasskeyManageModalMode.List) }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            modalMode = PasskeyManageModalMode.List
        } else {
            // 等待弹窗退场动画结束后清空锁存元数据，避免锁屏后强引用残留
            delay(400L)
            latchedPasskeys = emptyList()
            latchedNoteTitleById = emptyMap()
            modalMode = PasskeyManageModalMode.List
        }
    }

    // 列表变空或确认目标已被外部删除/解绑时自动回退至列表态
    LaunchedEffect(isOpen, sortedPasskeys, modalMode) {
        if (!isOpen) return@LaunchedEffect
        val stale = when (val mode = modalMode) {
            PasskeyManageModalMode.List -> false
            is PasskeyManageModalMode.ConfirmClearAll -> sortedPasskeys.isEmpty()
            is PasskeyManageModalMode.ConfirmDeleteOne -> sortedPasskeys.none { it.credentialId == mode.passkey.credentialId }
            is PasskeyManageModalMode.ConfirmUnlinkOne -> {
                val cur = sortedPasskeys.firstOrNull { it.credentialId == mode.passkey.credentialId }
                cur == null || cur.entryId == null
            }
        }
        if (stale) {
            modalMode = PasskeyManageModalMode.List
        }
    }

    LaClaveModalContainer(
        isDark = isDark,
        visible = isOpen,
        onDismiss = {
            if (isOpen) {
                if (modalMode is PasskeyManageModalMode.List) onDismiss()
                else modalMode = PasskeyManageModalMode.List
            }
        },
        dismissOnBackdrop = false,
        dismissOnBackPress = true,
        widthFraction = 0.88f,
        maxWidth = 360.dp,
        cornerRadius = 24.dp,
        topOffsetFraction = when {
            modalMode !is PasskeyManageModalMode.List -> 0.22f
            displayPasskeys.size >= 7 -> 0.11f
            else -> 0.14f
        },
        contentPadding = 22.dp,
        verticalPadding = 24.dp
    ) {
        val dimens = LocalLaClaveDimens.current
        val s = LocalAppStrings.current
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val mutedText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
        val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
        val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
        val accentColor = groupAccent ?: adaptAccentColor(Color(0xFF5856D6), isDark)
        val dangerColor = adaptAccentColor(Color(0xFFFF3B30), isDark)

        AnimatedContent(
            targetState = modalMode,
            transitionSpec = {
                (fadeIn(tween(220)) togetherWith fadeOut(tween(150))) using SizeTransform(
                    clip = false,
                    sizeAnimationSpec = { _, _ ->
                        tween(durationMillis = 320, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
                    }
                )
            },
            label = "passkey_management_mode"
        ) { mode ->
            when (mode) {
                PasskeyManageModalMode.List -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = PasskeyBadgeIcon,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(dimens.iconBase)
                                )
                                Text(
                                    text = s.passkeyManageTitle,
                                    fontSize = dimens.textXl,
                                    fontWeight = FontWeight.Black,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(accentColor.copy(alpha = if (isDark) 0.18f else 0.14f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${displayPasskeys.size}",
                                        fontSize = dimens.textXs,
                                        fontWeight = LaClaveBoldWeight,
                                        color = accentColor,
                                        maxLines = 1
                                    )
                                }
                            }

                            Text(
                                text = s.totpManageClearAll,
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = dangerColor,
                                modifier = Modifier
                                    .alpha(if (displayPasskeys.isEmpty()) 0.35f else 1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(
                                        if (displayPasskeys.isEmpty()) {
                                            Modifier
                                        } else {
                                            Modifier.jellyClickable(enabled = isOpen && modalMode is PasskeyManageModalMode.List) {
                                                if (!isOpen || modalMode !is PasskeyManageModalMode.List) return@jellyClickable
                                                modalMode = PasskeyManageModalMode.ConfirmClearAll(
                                                    totalCount = displayPasskeys.size,
                                                    boundCount = displayPasskeys.count { it.entryId != null && displayNoteTitleById.containsKey(it.entryId) }
                                                )
                                            }
                                        }
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        if (displayPasskeys.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(slotBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = s.passkeyManageEmpty,
                                    fontSize = dimens.textSm,
                                    color = mutedText,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            val density = LocalDensity.current
                            var measuredRowHeightPx by remember { mutableIntStateOf(0) }
                            val rowHeightDp = if (measuredRowHeightPx > 0) {
                                with(density) { measuredRowHeightPx.toDp() }
                            } else {
                                56.dp
                            }
                            val visibleRowCount = displayPasskeys.size.coerceIn(5, 7)
                            val targetListHeight = rowHeightDp * visibleRowCount + 5.dp * (visibleRowCount - 1) + 12.dp
                            val animatedListHeight by animateDpAsState(
                                targetValue = targetListHeight,
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                label = "passkey_manage_list_height"
                            )

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(animatedListHeight)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(slotBg)
                                    .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
                                contentPadding = PaddingValues(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                itemsIndexed(displayPasskeys, key = { _, item -> item.credentialId }) { index, pk ->
                                    val boundTitle = pk.entryId?.let { displayNoteTitleById[it] }
                                    val dismissState = rememberSwipeToDismissBoxState()
                                    LaunchedEffect(dismissState.currentValue) {
                                        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                                            if (isOpen && modalMode is PasskeyManageModalMode.List) {
                                                modalMode = PasskeyManageModalMode.ConfirmDeleteOne(pk, boundTitle)
                                            }
                                            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                                        }
                                    }

                                    SwipeToDismissBox(
                                        state = dismissState,
                                        enableDismissFromStartToEnd = false,
                                        enableDismissFromEndToStart = isOpen && modalMode is PasskeyManageModalMode.List,
                                        backgroundContent = {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(dangerColor.copy(alpha = if (isDark) 0.28f else 0.16f))
                                                    .padding(horizontal = 14.dp),
                                                contentAlignment = Alignment.CenterEnd
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = s.delete,
                                                    tint = dangerColor,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    ) {
                                        val userLabel = pk.userName.ifBlank { pk.userDisplayName.ifBlank { pk.rpName } }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (index == 0) {
                                                        Modifier.onSizeChanged {
                                                            if (it.height > 0) measuredRowHeightPx = it.height
                                                        }
                                                    } else Modifier
                                                )
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = 8.dp)
                                            ) {
                                                Text(
                                                    text = pk.rpId,
                                                    fontSize = dimens.textSm,
                                                    fontWeight = LaClaveBoldWeight,
                                                    color = primaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (userLabel.isNotBlank()) {
                                                    Text(
                                                        text = userLabel,
                                                        fontSize = dimens.textXs,
                                                        color = mutedText,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(7.dp))
                                                        .background(
                                                            if (boundTitle != null) {
                                                                accentColor.copy(alpha = if (isDark) 0.18f else 0.12f)
                                                            } else {
                                                                cancelBg
                                                            }
                                                        )
                                                        .then(
                                                            if (boundTitle != null) {
                                                                Modifier.jellyClickable(enabled = isOpen && modalMode is PasskeyManageModalMode.List) {
                                                                    if (!isOpen || modalMode !is PasskeyManageModalMode.List) return@jellyClickable
                                                                    modalMode = PasskeyManageModalMode.ConfirmUnlinkOne(pk, boundTitle)
                                                                }
                                                            } else Modifier
                                                        )
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = if (boundTitle != null) s.passkeyManageBoundTag else s.passkeyManageUnboundTag,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = LaClaveBoldWeight,
                                                        color = if (boundTitle != null) accentColor else mutedText,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(cancelBg)
                                                        .jellyClickable(enabled = isOpen && modalMode is PasskeyManageModalMode.List) {
                                                            if (!isOpen || modalMode !is PasskeyManageModalMode.List) return@jellyClickable
                                                            modalMode = PasskeyManageModalMode.ConfirmDeleteOne(pk, boundTitle)
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = s.cdDeleteItem,
                                                        tint = mutedText,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        ExemptLargeOnlyFontScale {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(cancelBg)
                                    .jellyClickable(enabled = isOpen, onClick = onDismiss)
                                    .padding(vertical = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = s.close,
                                    fontSize = dimens.textBase,
                                    fontWeight = LaClaveBoldWeight,
                                    color = primaryText
                                )
                            }
                        }
                    }
                }

                is PasskeyManageModalMode.ConfirmUnlinkOne -> {
                    val target = mode.passkey
                    val boundTitle = mode.boundTitle
                    val userLabel = target.userName.ifBlank { target.userDisplayName.ifBlank { target.rpName } }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = s.passkeyManageUnlinkOneTitle,
                            fontSize = dimens.textXl,
                            fontWeight = FontWeight.Black,
                            color = primaryText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(accentColor.copy(alpha = if (isDark) 0.14f else 0.08f))
                                .border(1.5.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = target.rpId,
                                    fontSize = dimens.textBase,
                                    fontWeight = FontWeight.Black,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (userLabel.isNotBlank()) {
                                    Text(
                                        text = userLabel,
                                        fontSize = dimens.textXs,
                                        color = mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 112.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(accentColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = boundTitle,
                                    fontSize = 10.5.sp,
                                    fontWeight = LaClaveBoldWeight,
                                    color = accentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = s.passkeyManageUnlinkDesc,
                            fontSize = dimens.textSm,
                            color = mutedText,
                            textAlign = TextAlign.Center,
                            lineHeight = dimens.textSm * 1.45f
                        )

                        Spacer(Modifier.height(20.dp))

                        ExemptLargeOnlyFontScale {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(cancelBg)
                                        .jellyClickable(enabled = isOpen) { modalMode = PasskeyManageModalMode.List }
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.cancel,
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                var unlinkConsumed by remember(mode) { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(accentColor)
                                        .jellyClickable(enabled = isOpen && !unlinkConsumed) {
                                            unlinkConsumed = true
                                            onUnlinkOne(target.credentialId)
                                            modalMode = PasskeyManageModalMode.List
                                        }
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.passkeyManageConfirmUnlink,
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = onAccentColor(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                is PasskeyManageModalMode.ConfirmDeleteOne -> {
                    val target = mode.passkey
                    val boundTitle = mode.boundTitle
                    val userLabel = target.userName.ifBlank { target.userDisplayName.ifBlank { target.rpName } }
                    var countdown by remember(mode) { mutableIntStateOf(3) }
                    LaunchedEffect(mode) {
                        while (countdown > 0) {
                            delay(1000L)
                            countdown--
                        }
                    }
                    val canConfirmDelete = countdown == 0
                    val deleteBtnBg by animateColorAsState(
                        targetValue = if (canConfirmDelete) dangerColor else cancelBg,
                        animationSpec = tween(220),
                        label = "del_pk_one_btn_bg"
                    )
                    val deleteBtnFg by animateColorAsState(
                        targetValue = if (canConfirmDelete) onAccentColor(isDark) else mutedText,
                        animationSpec = tween(220),
                        label = "del_pk_one_btn_fg"
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = s.passkeyManageDeleteOneTitle,
                            fontSize = dimens.textXl,
                            fontWeight = FontWeight.Black,
                            color = primaryText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(dangerColor.copy(alpha = if (isDark) 0.14f else 0.08f))
                                .border(1.5.dp, dangerColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = target.rpId,
                                    fontSize = dimens.textBase,
                                    fontWeight = FontWeight.Black,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (userLabel.isNotBlank()) {
                                    Text(
                                        text = userLabel,
                                        fontSize = dimens.textXs,
                                        color = mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (boundTitle != null) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 112.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(dangerColor.copy(alpha = 0.16f))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = boundTitle,
                                        fontSize = 10.5.sp,
                                        fontWeight = LaClaveBoldWeight,
                                        color = dangerColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = if (boundTitle != null) {
                                s.passkeyManageDeleteBoundDesc
                            } else {
                                s.passkeyManageDeleteStandaloneDesc
                            },
                            fontSize = dimens.textSm,
                            color = mutedText,
                            textAlign = TextAlign.Center,
                            lineHeight = dimens.textSm * 1.45f
                        )

                        Spacer(Modifier.height(20.dp))

                        ExemptLargeOnlyFontScale {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(cancelBg)
                                        .jellyClickable(enabled = isOpen) { modalMode = PasskeyManageModalMode.List }
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.cancel,
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                var deleteConsumed by remember(mode) { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(deleteBtnBg)
                                        .then(
                                            if (canConfirmDelete) {
                                                Modifier.jellyClickable(enabled = isOpen && !deleteConsumed) {
                                                    deleteConsumed = true
                                                    onDeleteOne(target.credentialId)
                                                    modalMode = PasskeyManageModalMode.List
                                                }
                                            } else Modifier
                                        )
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.passkeyManageConfirmDeleteCountdown(countdown),
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = deleteBtnFg,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                is PasskeyManageModalMode.ConfirmClearAll -> {
                    var countdown by remember(mode) { mutableIntStateOf(5) }
                    LaunchedEffect(mode) {
                        while (countdown > 0) {
                            delay(1000L)
                            countdown--
                        }
                    }
                    val canConfirmClear = countdown == 0
                    val confirmBtnBg by animateColorAsState(
                        targetValue = if (canConfirmClear) dangerColor else cancelBg,
                        animationSpec = tween(220),
                        label = "clear_passkey_btn_bg"
                    )
                    val confirmBtnTextColor by animateColorAsState(
                        targetValue = if (canConfirmClear) onAccentColor(isDark) else mutedText,
                        animationSpec = tween(220),
                        label = "clear_passkey_btn_fg"
                    )
                    var clearConsumed by remember(mode) { mutableStateOf(false) }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = dangerColor,
                            modifier = Modifier.size(dimens.iconXl)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = s.passkeyManageClearAllTitle,
                            fontSize = dimens.textXl,
                            fontWeight = FontWeight.Black,
                            color = primaryText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = s.passkeyManageClearAllDesc(mode.totalCount, mode.boundCount),
                            fontSize = dimens.textSm,
                            color = mutedText,
                            textAlign = TextAlign.Center,
                            lineHeight = dimens.textSm * 1.45f
                        )
                        Spacer(Modifier.height(22.dp))

                        ExemptLargeOnlyFontScale {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(cancelBg)
                                        .jellyClickable(enabled = isOpen) { modalMode = PasskeyManageModalMode.List }
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.cancel,
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(confirmBtnBg)
                                        .then(
                                            if (canConfirmClear) {
                                                Modifier.jellyClickable(enabled = isOpen && !clearConsumed) {
                                                    clearConsumed = true
                                                    onClearAll()
                                                    modalMode = PasskeyManageModalMode.List
                                                }
                                            } else Modifier
                                        )
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.totpManageConfirmClear(countdown),
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = confirmBtnTextColor,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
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
