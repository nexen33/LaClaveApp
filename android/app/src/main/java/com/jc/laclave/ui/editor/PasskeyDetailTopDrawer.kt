package com.jc.laclave.ui.editor

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.South
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.jc.laclave.core.autofill.UriNormalizer
import com.jc.laclave.core.autofill.VaultMatcher
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.passkey.PasskeyCryptoEngine
import com.jc.laclave.ui.components.DrawerBottomActionBar
import com.jc.laclave.ui.components.LaClaveHaptics
import com.jc.laclave.ui.components.PasskeyBadgeIcon
import com.jc.laclave.ui.components.PasskeyOffBadgeIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalFontSizeMode
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface PasskeyCardConfirmAction {
    data object None : PasskeyCardConfirmAction
    data class Unlink(val credentialId: String) : PasskeyCardConfirmAction
    data class Delete(val credentialId: String) : PasskeyCardConfirmAction
}

private data class RankedUnboundPasskeyItem(
    val passkey: PasskeyCredentialDto,
    val score: Int,
    val isRecommended: Boolean
)

/**
 * 顶部滑入式关联 Passkey 详情与重关联抽屉：
 * - 整体结构、动力学、U 型高斯呼吸灯与磁吸下压深度（密码框底部 + 10dp）与 TOTP 配置抽屉严格对齐
 * - 已绑定态：左 5 行信息（标签/域名/账号/创建日期/最近使用）+ 右上角解除关联 / 右下角删除，点击任一按钮在对方位置锚定角落展开二次确认并于 4s 后或点击空白处逆向恢复
 * - 解绑确认后平滑转入“↓ 从已有的通行密钥添加”推荐列表，点选后立即回到常规已绑定态并由底部取消/保存配置统一落盘
 */
@Composable
fun PasskeyDetailTopDrawer(
    isOpen: Boolean,
    isDark: Boolean,
    accentHex: String?,
    currentEditingNoteId: Long?,
    accountTitle: String,
    accountName: String,
    editorUris: List<String>,
    boundPasskeys: List<PasskeyCredentialDto>,
    allPasskeys: List<PasskeyCredentialDto>,
    unlinkedPasskeyHistory: Map<String, Long>,
    baseSunkTopInRootPx: Float?,
    addedSunkTopInRootPx: Float?,
    onLinkPasskey: (credentialId: String, entryId: Long) -> Unit,
    onUnlinkPasskey: (credentialId: String) -> Unit,
    onDeletePasskey: (credentialId: String) -> Unit,
    onDismiss: () -> Unit,
    onLiveBottomChanged: (Float?) -> Unit
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val dimens = LocalLaClaveDimens.current
    val fontMode = LocalFontSizeMode.current
    val s = LocalAppStrings.current

    var latchedAccentHex by remember { mutableStateOf(accentHex ?: "#5856D6") }
    LaunchedEffect(accentHex) {
        if (!accentHex.isNullOrBlank()) {
            latchedAccentHex = accentHex
        }
    }
    val accent = parseHexColor(latchedAccentHex, fallback = Color(0xFF5856D6), isDark = isDark)
    val muted = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
    val drawerBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
    val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
    val innerChipBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White
    val dividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF0F0F0)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val dangerColor = adaptAccentColor(Color(0xFFFF3B30), isDark)

    var selectedBoundId by remember { mutableStateOf<String?>(null) }
    var pendingSelectedPasskey by remember { mutableStateOf<PasskeyCredentialDto?>(null) }
    var confirmAction by remember { mutableStateOf<PasskeyCardConfirmAction>(PasskeyCardConfirmAction.None) }
    var deleteCountdown by remember { mutableIntStateOf(0) }
    var stayInPickerAfterUnlink by remember { mutableStateOf(false) }

    val activePasskey = pendingSelectedPasskey
        ?: boundPasskeys.firstOrNull { it.credentialId == selectedBoundId }
        ?: boundPasskeys.firstOrNull()

    // 切换凭证时立即复位二次确认态与删除倒计时，杜绝误删相邻 Passkey
    LaunchedEffect(activePasskey?.credentialId) {
        confirmAction = PasskeyCardConfirmAction.None
        deleteCountdown = 0
    }

    // 解绑确认 4s 自动恢复；删除确认先 3s 冷却再给 4s 确认窗口自动恢复常态
    LaunchedEffect(confirmAction, activePasskey?.credentialId) {
        when (val action = confirmAction) {
            PasskeyCardConfirmAction.None -> {
                deleteCountdown = 0
            }
            is PasskeyCardConfirmAction.Unlink -> {
                deleteCountdown = 0
                delay(4000L)
                if (confirmAction == action) {
                    confirmAction = PasskeyCardConfirmAction.None
                }
            }
            is PasskeyCardConfirmAction.Delete -> {
                if (deleteCountdown <= 0) {
                    deleteCountdown = 3
                }
                while (deleteCountdown > 0) {
                    delay(1000L)
                    deleteCountdown--
                }
                delay(4000L)
                if (confirmAction == action) {
                    confirmAction = PasskeyCardConfirmAction.None
                }
            }
        }
    }

    // 锁存最后一条展示过的 Passkey，仅开启态更新，防止删除自动收起动效期间内容瞬白
    var latchedActivePasskey by remember { mutableStateOf<PasskeyCredentialDto?>(null) }
    if (isOpen && activePasskey != null) {
        latchedActivePasskey = activePasskey
    }

    val isPickerMode = activePasskey == null

    val slideProgress = remember { Animatable(0f) }
    var shouldRender by remember { mutableStateOf(isOpen) }
    var measuredDrawerHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            LaClaveHaptics.lightImpact(view)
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
            selectedBoundId = null
            confirmAction = PasskeyCardConfirmAction.None
            deleteCountdown = 0
            pendingSelectedPasskey = null
            latchedActivePasskey = null
            stayInPickerAfterUnlink = false
            onLiveBottomChanged(null)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onLiveBottomChanged(null)
        }
    }

    if (!shouldRender) return

    val hasRetainedOrRecommendedForNote = remember(
        currentEditingNoteId,
        accountTitle,
        accountName,
        editorUris,
        allPasskeys,
        unlinkedPasskeyHistory
    ) {
        hasRetainedOrRecommendedUnboundPasskey(
            allPasskeys = allPasskeys,
            currentEditingNoteId = currentEditingNoteId,
            accountTitle = accountTitle,
            accountName = accountName,
            editorUris = editorUris,
            unlinkedPasskeyHistory = unlinkedPasskeyHistory
        )
    }

    LaunchedEffect(
        isOpen,
        boundPasskeys.size,
        hasRetainedOrRecommendedForNote,
        pendingSelectedPasskey,
        stayInPickerAfterUnlink
    ) {
        if (
            isOpen &&
            boundPasskeys.isEmpty() &&
            pendingSelectedPasskey == null &&
            !hasRetainedOrRecommendedForNote &&
            !stayInPickerAfterUnlink
        ) {
            confirmAction = PasskeyCardConfirmAction.None
            deleteCountdown = 0
            onDismiss()
        }
    }

    val unboundPasskeys = remember(allPasskeys) {
        allPasskeys.filter { it.entryId == null }
    }
    val rankedUnboundPasskeys = remember(
        unboundPasskeys,
        currentEditingNoteId,
        accountTitle,
        accountName,
        editorUris,
        unlinkedPasskeyHistory
    ) {
        rankUnboundPasskeys(
            unboundPasskeys = unboundPasskeys,
            currentEditingNoteId = currentEditingNoteId,
            accountTitle = accountTitle,
            accountName = accountName,
            editorUris = editorUris,
            unlinkedPasskeyHistory = unlinkedPasskeyHistory
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "passkey_drawer_glow")
    val glowBreathState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "passkey_glow_breath"
    )

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val headerTopPad = maxOf(statusBarTop + 4.dp, 45.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(40f)
    ) {
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val gapPx = with(density) { 14.dp.toPx() }
        var headerHeightPx by remember { mutableIntStateOf(0) }
        var footerHeightPx by remember { mutableIntStateOf(0) }

        val minComfortablePx = minOf(with(density) { 360.dp.toPx() }, screenHeightPx * 0.72f)
        val effectiveMaxHeightPx = if (baseSunkTopInRootPx != null && baseSunkTopInRootPx > 0f) {
            (baseSunkTopInRootPx - gapPx).coerceIn(minComfortablePx, screenHeightPx * 0.72f)
        } else {
            maxOf(screenHeightPx * 0.56f, minComfortablePx)
        }
        val effectiveMaxHeightDp = with(density) { effectiveMaxHeightPx.toDp() }

        val hasMultiBoundTabs = pendingSelectedPasskey == null && boundPasskeys.size > 1
        val minBoundWorkspaceDp = (if (fontMode == "large") 156.dp else 142.dp) + if (hasMultiBoundTabs) 36.dp else 0.dp
        val chromeHeightPx = if (headerHeightPx > 0 && footerHeightPx > 0) {
            headerHeightPx + footerHeightPx + with(density) { 28.dp.toPx().roundToInt() }
        } else {
            with(density) { (headerTopPad + 144.dp).toPx().roundToInt() }
        }
        val availableForWorkspaceDp = with(density) {
            (effectiveMaxHeightPx - chromeHeightPx).toDp()
        }.coerceAtLeast(minBoundWorkspaceDp)
        val exactBoundWorkspaceDp = if (addedSunkTopInRootPx != null && addedSunkTopInRootPx > 0f) {
            with(density) { (addedSunkTopInRootPx - gapPx - chromeHeightPx).toDp() }
                .coerceIn(minBoundWorkspaceDp, availableForWorkspaceDp)
        } else {
            if (fontMode == "large") 168.dp else 154.dp
        }
        val pickerWorkspaceDp = minOf(
            availableForWorkspaceDp,
            maxOf(exactBoundWorkspaceDp, 196.dp)
        )
        val animatedWorkspaceHeight by animateDpAsState(
            targetValue = if (isPickerMode) pickerWorkspaceDp else exactBoundWorkspaceDp,
            animationSpec = tween(
                durationMillis = 360,
                easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
            ),
            label = "passkey_workspace_height"
        )

        val travelPx = if (measuredDrawerHeightPx > 0) {
            measuredDrawerHeightPx.toFloat() + with(density) { 36.dp.toPx() }
        } else {
            effectiveMaxHeightPx + with(density) { 36.dp.toPx() }
        }

        // 点击抽屉下方空白区域关闭抽屉
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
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
                .offset { IntOffset(0, (-travelPx * (1f - slideProgress.value)).roundToInt()) }
                .onGloballyPositioned { coords ->
                    if (coords.size.height > 0) {
                        measuredDrawerHeightPx = coords.size.height
                        onLiveBottomChanged(coords.positionInRoot().y + coords.size.height)
                    }
                }
                .drawBehind {
                    val glowAlpha = (0.30f + glowBreathState.value * 0.32f) * slideProgress.value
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
                    .shadow(elevation = 8.dp, shape = drawerShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (confirmAction != PasskeyCardConfirmAction.None) {
                            confirmAction = PasskeyCardConfirmAction.None
                            deleteCountdown = 0
                        }
                    },
                shape = drawerShape,
                color = drawerBg
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 标题行：列表态右侧淡入“↓ 从已有的通行密钥添加”静态状态标签，绑定态淡出留白
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { if (it.height > 0) headerHeightPx = it.height }
                            .padding(start = 25.dp, end = 25.dp, top = headerTopPad, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ExemptLargeOnlyFontScale {
                            val titleDimens = LocalLaClaveDimens.current
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = PasskeyBadgeIcon,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(titleDimens.iconBase)
                                )
                                Text(
                                    text = s.passkeyDetailTitle,
                                    fontSize = titleDimens.text2xl,
                                    fontWeight = FontWeight.Black,
                                    color = primaryText,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        val statusFontSize = ((dimens.textXs.value + dimens.textSm.value) / 2f).sp
                        val arrowSizeDp = with(density) { statusFontSize.toDp() }
                        AnimatedContent(
                            targetState = isPickerMode,
                            modifier = Modifier.widthIn(max = 165.dp),
                            transitionSpec = {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(150))
                            },
                            label = "passkey_header_trailing"
                        ) { picking ->
                            if (picking) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.South,
                                        contentDescription = null,
                                        tint = muted,
                                        modifier = Modifier.size(arrowSizeDp)
                                    )
                                    Text(
                                        text = s.passkeyDetailLinkFromExisting,
                                        fontSize = statusFontSize,
                                        fontWeight = LaClaveBoldWeight,
                                        color = muted,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Spacer(Modifier.size(1.dp))
                            }
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    // 主功能区：在已绑定详卡与“从已有的通行密钥添加”推荐列表间平滑过渡
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 25.dp, vertical = 14.dp)
                            .height(animatedWorkspaceHeight)
                    ) {
                        AnimatedContent(
                            targetState = isPickerMode,
                            transitionSpec = {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(150))
                            },
                            label = "passkey_drawer_body"
                        ) { picking ->
                            if (picking) {
                                PasskeyRelinkPickerPane(
                                    rankedItems = rankedUnboundPasskeys,
                                    accent = accent,
                                    isDark = isDark,
                                    slotBg = slotBg,
                                    muted = muted,
                                    borderColor = borderColor,
                                    enabled = isOpen,
                                    onPick = { picked ->
                                        confirmAction = PasskeyCardConfirmAction.None
                                        deleteCountdown = 0
                                        pendingSelectedPasskey = picked
                                    }
                                )
                            } else {
                                val displayPk = activePasskey ?: latchedActivePasskey
                                if (displayPk != null) {
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (pendingSelectedPasskey == null && boundPasskeys.size > 1) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                boundPasskeys.forEachIndexed { idx, item ->
                                                    val isSel = item.credentialId == displayPk.credentialId
                                                    val tabLabel = item.userName.ifBlank { item.rpId }
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(
                                                                if (isSel) accent.copy(alpha = if (isDark) 0.22f else 0.14f)
                                                                else slotBg
                                                            )
                                                            .jellyClickable(enabled = isOpen) {
                                                                selectedBoundId = item.credentialId
                                                                confirmAction = PasskeyCardConfirmAction.None
                                                                deleteCountdown = 0
                                                            }
                                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = "${idx + 1}. $tabLabel",
                                                            fontSize = dimens.textXs,
                                                            fontWeight = LaClaveBoldWeight,
                                                            color = if (isSel) accent else muted,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        val isConfirmingUnlink = confirmAction == PasskeyCardConfirmAction.Unlink(displayPk.credentialId)
                                        val isConfirmingDelete = confirmAction == PasskeyCardConfirmAction.Delete(displayPk.credentialId)
                                        val canExecuteDelete = isConfirmingDelete && deleteCountdown == 0

                                        val cardBorderColor by animateColorAsState(
                                            targetValue = when {
                                                isConfirmingUnlink -> accent
                                                isConfirmingDelete -> dangerColor
                                                else -> borderColor
                                            },
                                            animationSpec = tween(220),
                                            label = "pk_card_border_color"
                                        )
                                        val cardBorderWidth by animateDpAsState(
                                            targetValue = if (isConfirmingUnlink || isConfirmingDelete) 1.5.dp else 1.dp,
                                            animationSpec = tween(220),
                                            label = "pk_card_border_width"
                                        )

                                        val unlinkBtnBg by animateColorAsState(
                                            targetValue = if (isConfirmingUnlink) dangerColor else innerChipBg,
                                            animationSpec = tween(200),
                                            label = "pk_unlink_btn_bg"
                                        )
                                        val unlinkBtnFg by animateColorAsState(
                                            targetValue = if (isConfirmingUnlink) onAccentColor(isDark) else primaryText,
                                            animationSpec = tween(200),
                                            label = "pk_unlink_btn_fg"
                                        )
                                        val unlinkBtnBorder by animateColorAsState(
                                            targetValue = if (isConfirmingUnlink) dangerColor else borderColor,
                                            animationSpec = tween(200),
                                            label = "pk_unlink_btn_border"
                                        )
                                        val delBtnBg by animateColorAsState(
                                            targetValue = when {
                                                canExecuteDelete -> dangerColor
                                                isConfirmingDelete -> if (isDark) cancelBg else muted
                                                else -> dangerColor.copy(alpha = if (isDark) 0.18f else 0.11f)
                                            },
                                            animationSpec = tween(240, easing = FastOutSlowInEasing),
                                            label = "pk_card_del_bg"
                                        )
                                        val delBtnFg by animateColorAsState(
                                            targetValue = when {
                                                canExecuteDelete -> onAccentColor(isDark)
                                                isConfirmingDelete -> if (isDark) muted else slotBg
                                                else -> dangerColor
                                            },
                                            animationSpec = tween(240, easing = FastOutSlowInEasing),
                                            label = "pk_card_del_fg"
                                        )

                                        val createdLabel = remember(displayPk.createdAt) { formatPasskeyDate(displayPk.createdAt) }
                                        val lastUsedLabel = remember(displayPk.lastUsedAt) {
                                            if (displayPk.lastUsedAt > 0L) formatPasskeyDate(displayPk.lastUsedAt) else null
                                        }
                                        val isNativeAppOrigin = displayPk.origin?.startsWith("android:apk-key-hash:") == true
                                        val userText = displayPk.userName.ifBlank {
                                            displayPk.userDisplayName.ifBlank { displayPk.rpName }
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(slotBg)
                                                .border(cardBorderWidth, cardBorderColor, RoundedCornerShape(16.dp))
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            // 左侧 5 行：第 1 行应用/网址+ES256 标签、第 2 行域名标题、第 3 行账号、第 4 行创建于、第 5 行最近使用
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight(),
                                                verticalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    PasskeyMetaChip(
                                                        label = if (isNativeAppOrigin) s.passkeyDetailAppTag else s.passkeyDetailSiteTag,
                                                        bg = accent.copy(alpha = if (isDark) 0.20f else 0.13f),
                                                        fg = accent
                                                    )
                                                    PasskeyMetaChip(
                                                        label = PasskeyCryptoEngine.algorithmDisplayName(displayPk.algorithm),
                                                        bg = innerChipBg,
                                                        fg = muted,
                                                        borderColor = borderColor
                                                    )
                                                }
                                                Text(
                                                    text = displayPk.rpId,
                                                    fontSize = dimens.textBase,
                                                    fontWeight = FontWeight.Black,
                                                    color = primaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = userText,
                                                    fontSize = dimens.textSm,
                                                    fontWeight = LaClaveBoldWeight,
                                                    color = primaryText.copy(alpha = 0.86f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = s.passkeyDetailCreatedDate(createdLabel ?: "--"),
                                                    fontSize = dimens.textXs,
                                                    color = muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = lastUsedLabel?.let { s.passkeyDetailLastUsedDate(it) }
                                                        ?: s.passkeyDetailNeverUsed,
                                                    fontSize = dimens.textXs,
                                                    color = muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            // 右侧上下互换槽位：外包 ExemptLargeOnlyFontScale 防止大字号挤压左侧元数据，维持中文单行提示不变
                                            ExemptLargeOnlyFontScale {
                                                val slotDimens = LocalLaClaveDimens.current
                                                Column(
                                                    modifier = Modifier.fillMaxHeight(),
                                                    horizontalAlignment = Alignment.End,
                                                    verticalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    AnimatedContent(
                                                        targetState = isConfirmingDelete,
                                                        contentAlignment = Alignment.TopEnd,
                                                        transitionSpec = {
                                                            fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                                        },
                                                        label = "pk_top_right_slot"
                                                    ) { showingDeleteWarning ->
                                                        if (showingDeleteWarning) {
                                                            Text(
                                                                text = if (isNativeAppOrigin) {
                                                                    s.passkeyDetailDeleteAppWarning
                                                                } else {
                                                                    s.passkeyDetailDeleteSiteWarning
                                                                },
                                                                fontSize = 11.sp,
                                                                fontWeight = LaClaveBoldWeight,
                                                                color = dangerColor,
                                                                textAlign = TextAlign.End,
                                                                lineHeight = 14.5.sp
                                                            )
                                                        } else {
                                                            Row(
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(10.dp))
                                                                    .background(unlinkBtnBg)
                                                                    .border(1.dp, unlinkBtnBorder, RoundedCornerShape(10.dp))
                                                                    .jellyClickable(enabled = isOpen) {
                                                                        if (!isConfirmingUnlink) {
                                                                            deleteCountdown = 0
                                                                            confirmAction = PasskeyCardConfirmAction.Unlink(displayPk.credentialId)
                                                                        } else {
                                                                            confirmAction = PasskeyCardConfirmAction.None
                                                                            if (pendingSelectedPasskey != null) {
                                                                                pendingSelectedPasskey = null
                                                                            } else {
                                                                                stayInPickerAfterUnlink = true
                                                                                onUnlinkPasskey(displayPk.credentialId)
                                                                            }
                                                                        }
                                                                    }
                                                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = PasskeyOffBadgeIcon,
                                                                    contentDescription = null,
                                                                    tint = unlinkBtnFg,
                                                                    modifier = Modifier.size(14.dp)
                                                                )
                                                                Text(
                                                                    text = if (isConfirmingUnlink) {
                                                                        s.passkeyDetailConfirmUnlinkAction
                                                                    } else {
                                                                        s.passkeyManageUnlinkAction
                                                                    },
                                                                    fontSize = slotDimens.textXs,
                                                                    fontWeight = LaClaveBoldWeight,
                                                                    color = unlinkBtnFg,
                                                                    maxLines = 1,
                                                                    softWrap = false
                                                                )
                                                            }
                                                        }
                                                    }

                                                    AnimatedContent(
                                                        targetState = isConfirmingUnlink,
                                                        contentAlignment = Alignment.BottomEnd,
                                                        transitionSpec = {
                                                            fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                                        },
                                                        label = "pk_bottom_right_slot"
                                                    ) { showingUnlinkWarning ->
                                                        if (showingUnlinkWarning) {
                                                            Text(
                                                                text = s.passkeyDetailConfirmUnlinkPrompt,
                                                                fontSize = slotDimens.textXs,
                                                                fontWeight = LaClaveBoldWeight,
                                                                color = dangerColor,
                                                                textAlign = TextAlign.End,
                                                                lineHeight = slotDimens.textXs * 1.4f
                                                            )
                                                        } else {
                                                            val delWidthEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
                                                            val isCoolingDown = isConfirmingDelete && !canExecuteDelete
                                                            Row(
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(10.dp))
                                                                    .background(delBtnBg)
                                                                    .animateContentSize(
                                                                        animationSpec = tween(260, easing = delWidthEase),
                                                                        alignment = Alignment.CenterEnd
                                                                    )
                                                                    .then(
                                                                        if (isCoolingDown) {
                                                                            // 冷却期主动消费触控防止穿透至父级 Surface 误取消确认态
                                                                            Modifier.clickable(
                                                                                interactionSource = remember { MutableInteractionSource() },
                                                                                indication = null
                                                                            ) {}
                                                                        } else {
                                                                            Modifier.jellyClickable(enabled = isOpen) {
                                                                                if (!isConfirmingDelete) {
                                                                                    // 同步置初值 3 杜绝首帧重组 0s 击穿
                                                                                    deleteCountdown = 3
                                                                                    confirmAction = PasskeyCardConfirmAction.Delete(displayPk.credentialId)
                                                                                } else if (canExecuteDelete) {
                                                                                    confirmAction = PasskeyCardConfirmAction.None
                                                                                    deleteCountdown = 0
                                                                                    stayInPickerAfterUnlink = false
                                                                                    if (pendingSelectedPasskey?.credentialId == displayPk.credentialId) {
                                                                                        pendingSelectedPasskey = null
                                                                                    }
                                                                                    onDeletePasskey(displayPk.credentialId)
                                                                                }
                                                                            }
                                                                        }
                                                                    )
                                                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Delete,
                                                                    contentDescription = null,
                                                                    tint = delBtnFg,
                                                                    modifier = Modifier.size(15.dp)
                                                                )
                                                                Text(
                                                                    text = if (isConfirmingDelete) {
                                                                        s.passkeyManageConfirmDeleteCountdown(deleteCountdown)
                                                                    } else {
                                                                        s.delete
                                                                    },
                                                                    fontSize = slotDimens.textXs,
                                                                    fontWeight = LaClaveBoldWeight,
                                                                    color = delBtnFg,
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
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    DrawerBottomActionBar(
                        isDark = isDark,
                        accentColor = accent,
                        confirmText = s.drawerSaveConfig,
                        cancelBgColor = cancelBg,
                        confirmEnabled = isOpen,
                        modifier = Modifier.onSizeChanged { if (it.height > 0) footerHeightPx = it.height },
                        onCancel = {
                            if (!isOpen) return@DrawerBottomActionBar
                            confirmAction = PasskeyCardConfirmAction.None
                            deleteCountdown = 0
                            onDismiss()
                        },
                        onConfirm = {
                            if (!isOpen) return@DrawerBottomActionBar
                            confirmAction = PasskeyCardConfirmAction.None
                            deleteCountdown = 0
                            val chosen = pendingSelectedPasskey
                            if (chosen != null && currentEditingNoteId != null) {
                                onLinkPasskey(chosen.credentialId, currentEditingNoteId)
                            }
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PasskeyRelinkPickerPane(
    rankedItems: List<RankedUnboundPasskeyItem>,
    accent: Color,
    isDark: Boolean,
    slotBg: Color,
    muted: Color,
    borderColor: Color,
    enabled: Boolean,
    onPick: (PasskeyCredentialDto) -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val s = LocalAppStrings.current

    if (rankedItems.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(slotBg)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = s.passkeyDetailNoUnbound,
                fontSize = dimens.textSm,
                color = muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(slotBg)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
            contentPadding = PaddingValues(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(rankedItems, key = { it.passkey.credentialId }) { item ->
                val pk = item.passkey
                val userLabel = pk.userName.ifBlank { pk.userDisplayName.ifBlank { pk.rpName } }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White)
                        .jellyClickable(enabled = enabled) { onPick(pk) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                if (item.isRecommended) accent.copy(alpha = if (isDark) 0.22f else 0.14f)
                                else slotBg
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = PasskeyBadgeIcon,
                            contentDescription = null,
                            tint = if (item.isRecommended) accent else muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = pk.rpId,
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (item.isRecommended) {
                                Text(
                                    text = s.totpRecommendedBadge,
                                    fontSize = dimens.textXs,
                                    fontWeight = LaClaveBoldWeight,
                                    color = accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(accent.copy(alpha = if (isDark) 0.22f else 0.12f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (userLabel.isNotBlank()) {
                            Text(
                                text = userLabel,
                                fontSize = dimens.textXs,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 统一单源判断当前账号是否存在“此前解绑未删”或“推荐匹配的未绑定独立 Passkey”，供编辑抽屉右栏显隐与顶抽屉共用
 */
internal fun hasRetainedOrRecommendedUnboundPasskey(
    allPasskeys: List<PasskeyCredentialDto>,
    currentEditingNoteId: Long?,
    accountTitle: String,
    accountName: String,
    editorUris: List<String>,
    unlinkedPasskeyHistory: Map<String, Long>
): Boolean {
    if (currentEditingNoteId == null) return false
    val unbound = allPasskeys.filter { it.entryId == null }
    if (unbound.isEmpty()) return false
    if (unbound.any { unlinkedPasskeyHistory[it.credentialId] == currentEditingNoteId }) return true
    return rankUnboundPasskeys(
        unboundPasskeys = unbound,
        currentEditingNoteId = currentEditingNoteId,
        accountTitle = accountTitle,
        accountName = accountName,
        editorUris = editorUris,
        unlinkedPasskeyHistory = unlinkedPasskeyHistory
    ).any { it.isRecommended }
}

private fun rankUnboundPasskeys(
    unboundPasskeys: List<PasskeyCredentialDto>,
    currentEditingNoteId: Long?,
    accountTitle: String,
    accountName: String,
    editorUris: List<String>,
    unlinkedPasskeyHistory: Map<String, Long>
): List<RankedUnboundPasskeyItem> {
    val boundHosts = editorUris.mapNotNull { UriNormalizer.normalizeWebUri(it)?.host }
    val boundBaseDomains = editorUris.mapNotNull { UriNormalizer.normalizeWebUri(it)?.baseDomain }.toSet()

    return unboundPasskeys.map { pk ->
        val rp = pk.rpId.lowercase(Locale.ROOT)
        val rpBase = UriNormalizer.extractSafeBaseDomain(rp) ?: rp
        val rpBrand = rpBase.substringBefore('.')
        val historyScore = if (currentEditingNoteId != null && unlinkedPasskeyHistory[pk.credentialId] == currentEditingNoteId) {
            120
        } else 0
        val uriScore = when {
            boundHosts.any { it == rp || it.endsWith(".$rp") || rp.endsWith(".$it") } -> 105
            rpBase in boundBaseDomains -> 95
            else -> 0
        }
        val titleScore = maxOf(
            VaultMatcher.scoreTotpAffinity(accountTitle, accountName, pk.rpName, pk.userName),
            VaultMatcher.scoreTotpAffinity(accountTitle, accountName, rpBrand, pk.userName)
        )
        val best = maxOf(historyScore, uriScore, titleScore)
        RankedUnboundPasskeyItem(
            passkey = pk,
            score = best,
            isRecommended = best >= 40
        )
    }.sortedWith(
        compareByDescending<RankedUnboundPasskeyItem> { it.isRecommended }
            .thenByDescending { it.score }
            .thenBy { it.passkey.rpId.lowercase(Locale.ROOT) }
            .thenBy { it.passkey.userName.lowercase(Locale.ROOT) }
    )
}

@Composable
private fun PasskeyMetaChip(
    label: String,
    bg: Color,
    fg: Color,
    borderColor: Color? = null
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .then(if (borderColor != null) Modifier.border(0.8.dp, borderColor, RoundedCornerShape(6.dp)) else Modifier)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = LaClaveBoldWeight,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun formatPasskeyDate(timestampMs: Long): String? {
    if (timestampMs <= 0L) return null
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMs))
    }.getOrNull()
}
