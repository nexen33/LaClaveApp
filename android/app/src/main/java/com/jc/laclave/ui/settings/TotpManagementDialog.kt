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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlaylistRemove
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
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.totp.ImportedTotpDto
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.core.totp.UnifiedTotpEntry
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import kotlinx.coroutines.delay

private sealed interface TotpManageModalMode {
    data object List : TotpManageModalMode
    data class ConfirmDeleteOne(val entry: UnifiedTotpEntry) : TotpManageModalMode
    data class ConfirmClearAll(val totalCount: Int, val boundCount: Int) : TotpManageModalMode
}

@Composable
fun TotpManagementDialog(
    isOpen: Boolean,
    isDark: Boolean,
    notes: List<PassNoteDto>,
    importedTotps: List<ImportedTotpDto>,
    groupAccent: Color? = null,
    onDeleteOne: (fingerprint: String, orderKey: String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val rawEntries = remember(notes, importedTotps) {
        TotpExchangeService.buildUnifiedTotpEntries(notes, importedTotps)
            .sortedWith { a, b ->
                val issuerCmp = VaultMatcher.compareIssuerAtoZPinyin(a.config.issuer, b.config.issuer)
                if (issuerCmp != 0) return@sortedWith issuerCmp
                val accCmp = a.config.account.lowercase().compareTo(b.config.account.lowercase())
                if (accCmp != 0) return@sortedWith accCmp
                a.fingerprint.compareTo(b.fingerprint)
            }
    }

    var latchedEntries by remember { mutableStateOf(rawEntries) }
    if (isOpen) {
        latchedEntries = rawEntries
    }
    val displayEntries = if (isOpen) rawEntries else latchedEntries

    var modalMode by remember { mutableStateOf<TotpManageModalMode>(TotpManageModalMode.List) }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            modalMode = TotpManageModalMode.List
        }
    }

    LaClaveModalContainer(
        isDark = isDark,
        visible = isOpen,
        onDismiss = {
            if (isOpen) {
                if (modalMode is TotpManageModalMode.List) onDismiss() else modalMode = TotpManageModalMode.List
            }
        },
        dismissOnBackdrop = false,
        dismissOnBackPress = true,
        widthFraction = 0.88f,
        maxWidth = 360.dp,
        cornerRadius = 24.dp,
        topOffsetFraction = when {
            modalMode !is TotpManageModalMode.List -> 0.22f
            displayEntries.size >= 7 -> 0.11f
            else -> 0.14f
        },
        contentPadding = 22.dp,
        verticalPadding = 24.dp
    ) {
        val dimens = LocalLaClaveDimens.current
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val mutedText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
        val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
        val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
        val tealAccent = groupAccent ?: adaptAccentColor(Color(0xFF4DD0E1), isDark)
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
            label = "totp_management_mode"
        ) { mode ->
            when (mode) {
                TotpManageModalMode.List -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlaylistRemove,
                                    contentDescription = null,
                                    tint = tealAccent,
                                    modifier = Modifier.size(dimens.iconBase)
                                )
                                Text(
                                    text = LocalAppStrings.current.totpManageTitle,
                                    fontSize = dimens.textXl,
                                    fontWeight = FontWeight.Black,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(tealAccent.copy(alpha = if (isDark) 0.18f else 0.14f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${displayEntries.size}",
                                        fontSize = dimens.textXs,
                                        fontWeight = LaClaveBoldWeight,
                                        color = tealAccent,
                                        maxLines = 1
                                    )
                                }
                            }

                            Text(
                                text = LocalAppStrings.current.totpManageClearAll,
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = dangerColor,
                                modifier = Modifier
                                    .alpha(if (displayEntries.isEmpty()) 0.35f else 1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(
                                        if (displayEntries.isEmpty()) {
                                            Modifier
                                        } else {
                                            Modifier.jellyClickable {
                                                modalMode = TotpManageModalMode.ConfirmClearAll(
                                                    totalCount = displayEntries.size,
                                                    boundCount = displayEntries.count { it.isBound }
                                                )
                                            }
                                        }
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        if (displayEntries.isEmpty()) {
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
                                    text = LocalAppStrings.current.totpManageEmpty,
                                    fontSize = dimens.textSm,
                                    color = mutedText,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            val density = LocalDensity.current
                            var measuredRowHeightPx by remember { mutableIntStateOf(0) }
                            val fallbackRowHeightDp = 56.dp
                            val rowHeightDp = if (measuredRowHeightPx > 0) {
                                with(density) { measuredRowHeightPx.toDp() }
                            } else {
                                fallbackRowHeightDp
                            }
                            val visibleRowCount = displayEntries.size.coerceIn(5, 7)
                            val targetListHeight = rowHeightDp * visibleRowCount + 5.dp * (visibleRowCount - 1) + 12.dp
                            val animatedListHeight by animateDpAsState(
                                targetValue = targetListHeight,
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                label = "totp_manage_list_height"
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
                                itemsIndexed(displayEntries, key = { _, item -> item.fingerprint }) { index, entry ->
                                    val dismissState = rememberSwipeToDismissBoxState()
                                    LaunchedEffect(dismissState.currentValue) {
                                        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                                            modalMode = TotpManageModalMode.ConfirmDeleteOne(entry)
                                            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                                        }
                                    }

                                    SwipeToDismissBox(
                                        state = dismissState,
                                        enableDismissFromStartToEnd = false,
                                        enableDismissFromEndToStart = true,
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
                                                    contentDescription = LocalAppStrings.current.delete,
                                                    tint = dangerColor,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    ) {
                                        val s = LocalAppStrings.current
                                        val issuerLabel = entry.config.issuer.ifBlank { s.totpUnnamedIssuer }
                                        val accountLabel = entry.config.account.ifBlank {
                                            if (entry.config.isHotp) {
                                                s.hotpDigitsCounter(entry.config.digits, entry.config.counter)
                                            } else {
                                                s.totpDigitsPeriod(entry.config.digits, entry.config.period)
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (index == 0) {
                                                        Modifier.onSizeChanged {
                                                            if (it.height > 0) measuredRowHeightPx = it.height
                                                        }
                                                    } else {
                                                        Modifier
                                                    }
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
                                                    text = issuerLabel,
                                                    fontSize = dimens.textSm,
                                                    fontWeight = LaClaveBoldWeight,
                                                    color = primaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = accountLabel,
                                                    fontSize = dimens.textXs,
                                                    color = mutedText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (entry.isBound) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(7.dp))
                                                            .background(tealAccent.copy(alpha = if (isDark) 0.18f else 0.12f))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = s.totpBoundCountBadge(entry.boundNotes.size),
                                                            fontSize = 10.5.sp,
                                                            fontWeight = LaClaveBoldWeight,
                                                            color = tealAccent,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                }

                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(cancelBg)
                                                        .jellyClickable {
                                                            modalMode = TotpManageModalMode.ConfirmDeleteOne(entry)
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = LocalAppStrings.current.cdDeleteItem,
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
                                    .jellyClickable(onClick = onDismiss)
                                    .padding(vertical = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = LocalAppStrings.current.close,
                                    fontSize = dimens.textBase,
                                    fontWeight = LaClaveBoldWeight,
                                    color = primaryText
                                )
                            }
                        }
                    }
                }

                is TotpManageModalMode.ConfirmDeleteOne -> {
                    val targetEntry = mode.entry
                    val s = LocalAppStrings.current
                    val issuerLabel = targetEntry.config.issuer.ifBlank { s.totpUnnamedIssuer }
                    val accountLabel = targetEntry.config.account.ifBlank {
                        if (targetEntry.config.isHotp) {
                            s.hotpDigitsCounter(targetEntry.config.digits, targetEntry.config.counter)
                        } else {
                            s.totpDigitsPeriod(targetEntry.config.digits, targetEntry.config.period)
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = s.totpManageDeleteOneTitle,
                            fontSize = dimens.textXl,
                            fontWeight = FontWeight.Black,
                            color = primaryText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))

                        // 强调高亮即将删除的条目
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
                                    text = issuerLabel,
                                    fontSize = dimens.textBase,
                                    fontWeight = FontWeight.Black,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = accountLabel,
                                    fontSize = dimens.textXs,
                                    color = mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (targetEntry.isBound) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(dangerColor.copy(alpha = 0.16f))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = s.totpBoundCountBadge(targetEntry.boundNotes.size),
                                        fontSize = 10.5.sp,
                                        fontWeight = LaClaveBoldWeight,
                                        color = dangerColor
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        val warningBody = when {
                            targetEntry.boundNotes.size > 1 -> s.totpManageDeleteMultiBoundDesc(targetEntry.boundNotes.size)
                            targetEntry.isBound -> s.totpManageDeleteBoundDesc
                            else -> s.totpManageDeleteUnboundDesc
                        }
                        Text(
                            text = warningBody,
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
                                        .jellyClickable { modalMode = TotpManageModalMode.List }
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.cancel,
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = primaryText
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(dangerColor)
                                        .jellyClickable {
                                            onDeleteOne(targetEntry.fingerprint, targetEntry.orderKey)
                                            modalMode = TotpManageModalMode.List
                                        }
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.totpManageConfirmDelete,
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = onAccentColor(isDark)
                                    )
                                }
                            }
                        }
                    }
                }

                is TotpManageModalMode.ConfirmClearAll -> {
                    var countdown by remember { mutableIntStateOf(5) }
                    LaunchedEffect(Unit) {
                        while (countdown > 0) {
                            delay(1000L)
                            countdown--
                        }
                    }
                    val canConfirmClear = countdown == 0
                    val confirmBtnBg by animateColorAsState(
                        targetValue = if (canConfirmClear) dangerColor else cancelBg,
                        animationSpec = tween(220),
                        label = "clear_totp_btn_bg"
                    )
                    val confirmBtnTextColor by animateColorAsState(
                        targetValue = if (canConfirmClear) onAccentColor(isDark) else mutedText,
                        animationSpec = tween(220),
                        label = "clear_totp_btn_fg"
                    )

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
                        val s = LocalAppStrings.current
                        Text(
                            text = s.totpManageClearAllTitle,
                            fontSize = dimens.textXl,
                            fontWeight = FontWeight.Black,
                            color = primaryText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        val clearWarningText = s.totpManageClearAllDesc(mode.totalCount, mode.boundCount)
                        Text(
                            text = clearWarningText,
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
                                        .jellyClickable { modalMode = TotpManageModalMode.List }
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.cancel,
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = primaryText
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(confirmBtnBg)
                                        .then(
                                            if (canConfirmClear) {
                                                Modifier.jellyClickable {
                                                    onClearAll()
                                                    modalMode = TotpManageModalMode.List
                                                }
                                            } else {
                                                Modifier
                                            }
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
                                        softWrap = false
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

