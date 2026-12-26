package com.jc.laclave.ui.editor

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.core.totp.TotpGenerator
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.components.ColorPaletteGrid
import com.jc.laclave.ui.components.DrawerBottomActionBar
import com.jc.laclave.ui.components.HotpBadgeIcon
import com.jc.laclave.ui.components.LaClaveHaptics
import com.jc.laclave.ui.components.LaClaveInputBox
import com.jc.laclave.ui.components.PasskeyBadgeIcon
import com.jc.laclave.ui.components.PasskeyOffBadgeIcon
import com.jc.laclave.ui.components.RandomBadgeIcon
import com.jc.laclave.ui.components.TotpBadgeIcon
import com.jc.laclave.ui.components.TotpOffBadgeIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.components.rememberSteppedTotpProgress
import com.jc.laclave.ui.components.rememberTotpSnapshot
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.i18n.VaultLayoutPolicy
import com.jc.laclave.ui.state.EditorDraft
import com.jc.laclave.ui.state.PasswordGenConfig
import com.jc.laclave.ui.state.PasswordGenerator
import com.jc.laclave.ui.state.PasswordStrengthAdvisor
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalFontSizeMode
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt

enum class ActiveTopConfigDrawer { NONE, AUTOFILL, TOTP, PASSWORD_GEN, PASSKEY_DETAIL }

/**
 * 1:1 复刻原版 PassDrawer.tsx 贴底双横线物理拉出抽屉：
 * - 收起态计入系统导航栏底部安全区，仅露出 60dp 把手，消除矩形阴影白框伪影
 * - 展开态顶部留白 5dp 紧贴顶栏下方；下滑关闭期间保留表单内容直至沉底
 * - 全部输入框采用无浮动标签原生圆角方框 LaClaveInputBox，内嵌分类浮层与「随机」按钮
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun PassEditorDrawer(
    isOpen: Boolean,
    isSearchDrawerHidden: Boolean,
    isDark: Boolean,
    editingNote: PassNoteDto?,
    editorUris: List<String>,
    editorTotpUri: String?,
    boundPasskeys: List<PasskeyCredentialDto> = emptyList(),
    hasRetainedUnlinkedPasskey: Boolean = false,
    editorDraft: EditorDraft?,
    isAutofillConfigOpen: Boolean,
    isTotpConfigOpen: Boolean = false,
    isPasswordGenOpen: Boolean = false,
    isPasskeyDetailOpen: Boolean = false,
    magneticTopDrawerBottomPx: Float?,
    magneticTotpTopDrawerBottomPx: Float? = null,
    magneticPasswordGenTopDrawerBottomPx: Float? = null,
    magneticPasskeyTopDrawerBottomPx: Float? = null,
    passwordGenConfig: PasswordGenConfig = PasswordGenConfig(),
    generatedPasswordNonce: Long = 0L,
    allNotes: List<PassNoteDto>,
    onOpenNew: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (PassNoteDto) -> Unit,
    onRequestDelete: (Long) -> Unit,
    onOpenAutofillBinding: (accentHex: String) -> Unit,
    onOpenTotpConfig: (accentHex: String) -> Unit = {},
    onOpenPasskeyDetail: (accentHex: String) -> Unit = {},
    onIncrementHotp: (fingerprint: String) -> Unit = {},
    onOpenPasswordGenerator: (accentHex: String) -> Unit = {},
    onCopyGeneratedPassword: (String) -> Unit = {},
    onDraftChange: (EditorDraft) -> Unit,
    initialTitleRowBottomInDrawerPx: Float = 0f,
    initialPasswordRowBottomInDrawerPx: Float = 0f,
    initialAccountRowBottomInDrawerPx: Float = 0f,
    onTitleRowBottomMeasured: (Float) -> Unit = {},
    onPasswordRowBottomMeasured: (Float) -> Unit = {},
    onAccountRowBottomMeasured: (Float) -> Unit = {},
    onBaseSunkTopMeasured: (Float) -> Unit,
    onTotpSunkTopMeasured: (Float) -> Unit = {},
    onTotpAddedSunkTopMeasured: (Float) -> Unit = {},
    onSensitivePasswordVisibleChanged: (Boolean) -> Unit = {},
    onShowAlert: (String) -> Unit
) {
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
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
    val s = LocalAppStrings.current
    val defaultPrimaryCat = s.defaultPresetCategories.first()
    val existingCats = remember(categoryColorMap, s.defaultPresetCategories) {
        (s.defaultPresetCategories + categoryColorMap.keys).distinct()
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
    var cachedTotpUri by remember { mutableStateOf<String?>(null) }
    var displayedTotpUri by remember { mutableStateOf<String?>(null) }
    var wasTotpConfigOpen by remember { mutableStateOf(false) }
    var cachedPasskeyCount by remember { mutableIntStateOf(0) }
    var displayedPasskeyCount by remember { mutableIntStateOf(0) }
    var cachedHasRetainedPasskey by remember { mutableStateOf(false) }
    var displayedHasRetainedPasskey by remember { mutableStateOf(false) }
    var wasPasskeyDetailOpen by remember { mutableStateOf(false) }
    val isAnyConfigOpen = isAutofillConfigOpen || isTotpConfigOpen || isPasswordGenOpen || isPasskeyDetailOpen
    var title by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(defaultPrimaryCat) }
    var isCustomCategory by remember { mutableStateOf(false) }
    var customCategoryName by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf(categoryColorMap[defaultPrimaryCat] ?: fallbackColor) }
    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf("") }
    // 随机生成后的精确快照锁：仅当当前密码与最近一次生成值严格相等时允许临时复制，杜绝手改/撤销绕过禁复制策略
    var lastGeneratedPassword by remember(isOpen, editingNote?.id) { mutableStateOf<String?>(null) }
    var consumedGenNonce by remember(isOpen, editingNote?.id) { mutableLongStateOf(generatedPasswordNonce) }
    var lastTempCopyElapsedMs by remember { mutableLongStateOf(0L) }
    var catMenuExpanded by remember { mutableStateOf(false) }
    var renderCatMenu by remember { mutableStateOf(false) }
    LaunchedEffect(catMenuExpanded) {
        if (catMenuExpanded) {
            renderCatMenu = true
        } else {
            kotlinx.coroutines.delay(150L)
            renderCatMenu = false
        }
    }

    val draftNewNoteId = remember(isOpen, cachedEditingId) { System.currentTimeMillis() }
    val hasVisiblePassword = isOpen && password.isNotBlank()
    LaunchedEffect(hasVisiblePassword) {
        onSensitivePasswordVisibleChanged(hasVisiblePassword)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSensitivePasswordVisibleChanged(false) }
    }

    fun syncDraft(
        nextEditingId: Long? = cachedEditingId,
        nextTitle: String = title,
        nextSelectedCat: String = selectedCategory,
        nextIsCustomCat: Boolean = isCustomCategory,
        nextCustomCatName: String = customCategoryName,
        nextColorHex: String = selectedColorHex,
        nextAccount: String = account,
        nextPassword: String = password,
        nextExtra: String = extra,
        nextTotpUri: String? = cachedTotpUri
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
                extra = nextExtra,
                totpUri = nextTotpUri,
                selectedPoolTotpId = editorDraft?.selectedPoolTotpId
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
                selectedCategory = editingNote?.category ?: defaultPrimaryCat
                isCustomCategory = false
                customCategoryName = ""
                selectedColorHex = editingNote?.color ?: categoryColorMap[defaultPrimaryCat] ?: fallbackColor
                account = editingNote?.account ?: ""
                password = editingNote?.password ?: ""
                extra = editingNote?.extra ?: ""
            }
            catMenuExpanded = false
        }
    }
    LaunchedEffect(isOpen, editorDraft?.password) {
        if (isOpen) {
            val draftPwd = editorDraft?.password
            if (draftPwd != null && draftPwd != password) {
                password = draftPwd
            }
        }
    }
    LaunchedEffect(isOpen, generatedPasswordNonce, editorDraft?.password) {
        if (isOpen && generatedPasswordNonce > 0L && generatedPasswordNonce != consumedGenNonce) {
            consumedGenNonce = generatedPasswordNonce
            val draftPwd = editorDraft?.password
            if (!draftPwd.isNullOrEmpty()) {
                password = draftPwd
                lastGeneratedPassword = draftPwd
            }
        }
    }
    LaunchedEffect(isPasswordGenOpen) {
        if (isPasswordGenOpen) {
            focusManager.clearFocus(force = true)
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
    LaunchedEffect(isOpen, editorTotpUri) {
        if (isOpen) {
            cachedTotpUri = editorTotpUri
            if (!isTotpConfigOpen && !wasTotpConfigOpen) {
                displayedTotpUri = editorTotpUri
            }
        }
    }
    LaunchedEffect(isTotpConfigOpen) {
        if (isTotpConfigOpen) {
            wasTotpConfigOpen = true
            focusManager.clearFocus(force = true)
            catMenuExpanded = false
        } else if (wasTotpConfigOpen) {
            delay(170L)
            wasTotpConfigOpen = false
            displayedTotpUri = cachedTotpUri
        }
    }
    LaunchedEffect(isOpen, editingNote?.id, boundPasskeys.size, hasRetainedUnlinkedPasskey) {
        if (isOpen) {
            cachedPasskeyCount = boundPasskeys.size
            cachedHasRetainedPasskey = hasRetainedUnlinkedPasskey
            if (!isPasskeyDetailOpen && !wasPasskeyDetailOpen) {
                displayedPasskeyCount = boundPasskeys.size
                displayedHasRetainedPasskey = hasRetainedUnlinkedPasskey
            }
        }
    }
    LaunchedEffect(isPasskeyDetailOpen) {
        if (isPasskeyDetailOpen) {
            wasPasskeyDetailOpen = true
            focusManager.clearFocus(force = true)
            catMenuExpanded = false
        } else if (wasPasskeyDetailOpen) {
            // 详情顶抽屉收回并让编辑器回位可见后再同步右栏状态或触发 TOTP 向右延展复位
            delay(170L)
            wasPasskeyDetailOpen = false
            displayedPasskeyCount = cachedPasskeyCount
            displayedHasRetainedPasskey = cachedHasRetainedPasskey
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

    LaunchedEffect(isOpen) {
        if (isOpen) {
            LaClaveHaptics.lightImpact(view)
        }
    }

    var containerTopInRootPx by remember { mutableStateOf(0f) }
    var surfaceTopInRootPx by remember { mutableStateOf(0f) }
    var titleRowBottomInDrawerPx by remember { mutableStateOf(initialTitleRowBottomInDrawerPx) }
    var passwordRowBottomInDrawerPx by remember { mutableStateOf(initialPasswordRowBottomInDrawerPx) }
    var accountRowBottomInDrawerPx by remember { mutableStateOf(initialAccountRowBottomInDrawerPx) }
    LaunchedEffect(initialTitleRowBottomInDrawerPx) {
        if (initialTitleRowBottomInDrawerPx > 0f && titleRowBottomInDrawerPx <= 0f) {
            titleRowBottomInDrawerPx = initialTitleRowBottomInDrawerPx
        }
    }
    LaunchedEffect(initialPasswordRowBottomInDrawerPx) {
        if (initialPasswordRowBottomInDrawerPx > 0f && passwordRowBottomInDrawerPx <= 0f) {
            passwordRowBottomInDrawerPx = initialPasswordRowBottomInDrawerPx
        }
    }
    LaunchedEffect(initialAccountRowBottomInDrawerPx) {
        if (initialAccountRowBottomInDrawerPx > 0f && accountRowBottomInDrawerPx <= 0f) {
            accountRowBottomInDrawerPx = initialAccountRowBottomInDrawerPx
        }
    }
    var latchedTopDrawer by remember { mutableStateOf(ActiveTopConfigDrawer.NONE) }
    LaunchedEffect(
        isAutofillConfigOpen,
        isTotpConfigOpen,
        isPasswordGenOpen,
        isPasskeyDetailOpen,
        magneticTopDrawerBottomPx,
        magneticTotpTopDrawerBottomPx,
        magneticPasswordGenTopDrawerBottomPx,
        magneticPasskeyTopDrawerBottomPx
    ) {
        when {
            isPasskeyDetailOpen -> latchedTopDrawer = ActiveTopConfigDrawer.PASSKEY_DETAIL
            isPasswordGenOpen -> latchedTopDrawer = ActiveTopConfigDrawer.PASSWORD_GEN
            isTotpConfigOpen -> latchedTopDrawer = ActiveTopConfigDrawer.TOTP
            isAutofillConfigOpen -> latchedTopDrawer = ActiveTopConfigDrawer.AUTOFILL
            magneticPasskeyTopDrawerBottomPx == null &&
                magneticPasswordGenTopDrawerBottomPx == null &&
                magneticTotpTopDrawerBottomPx == null &&
                magneticTopDrawerBottomPx == null ->
                latchedTopDrawer = ActiveTopConfigDrawer.NONE
        }
    }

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
        val measuredTotpSunkOffsetPx = if (accountRowBottomInDrawerPx > 0f) {
            (fullHeightPx - accountRowBottomInDrawerPx - navBarBottomPx - with(density) { 10.dp.toPx() })
                .coerceIn(fullHeightPx * 0.28f, fullHeightPx * 0.72f)
        } else {
            fullHeightPx * 0.52f
        }
        val measuredPasswordSunkOffsetPx = if (passwordRowBottomInDrawerPx > 0f) {
            (fullHeightPx - passwordRowBottomInDrawerPx - navBarBottomPx - with(density) { 10.dp.toPx() })
                .coerceIn(fullHeightPx * 0.18f, fullHeightPx * 0.65f)
        } else {
            fullHeightPx * 0.36f
        }
        val activeMagneticBottomPx = when (latchedTopDrawer) {
            ActiveTopConfigDrawer.PASSKEY_DETAIL -> magneticPasskeyTopDrawerBottomPx
            ActiveTopConfigDrawer.PASSWORD_GEN -> magneticPasswordGenTopDrawerBottomPx
            ActiveTopConfigDrawer.TOTP -> magneticTotpTopDrawerBottomPx
            ActiveTopConfigDrawer.AUTOFILL -> magneticTopDrawerBottomPx
            ActiveTopConfigDrawer.NONE ->
                magneticPasskeyTopDrawerBottomPx
                    ?: magneticPasswordGenTopDrawerBottomPx
                    ?: magneticTotpTopDrawerBottomPx
                    ?: magneticTopDrawerBottomPx
        }
        val activeMaxSunkOffsetPx = if (
            latchedTopDrawer == ActiveTopConfigDrawer.TOTP ||
            latchedTopDrawer == ActiveTopConfigDrawer.PASSWORD_GEN ||
            latchedTopDrawer == ActiveTopConfigDrawer.PASSKEY_DETAIL
        ) {
            // 常规长屏下 activeMagneticBottomPx 严格贴合 measuredTotpSunkOffsetPx；短屏触发最小高度兜底时允许继续跟手磁吸下压
            maxOf(measuredTotpSunkOffsetPx, fullHeightPx * 0.85f)
        } else {
            measuredSunkOffsetPx
        }
        val isMagneticActive = isOpen && (isAnyConfigOpen || activeMagneticBottomPx != null)
        val targetOffsetPx = when {
            isMagneticActive && activeMagneticBottomPx != null ->
                (activeMagneticBottomPx + with(density) { 14.dp.toPx() } - containerTopInRootPx)
                    .coerceIn(openTopPx, activeMaxSunkOffsetPx)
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
        LaunchedEffect(isOpen, containerTopInRootPx, measuredTotpSunkOffsetPx) {
            if (isOpen) {
                onTotpSunkTopMeasured(containerTopInRootPx + measuredTotpSunkOffsetPx)
            }
        }
        LaunchedEffect(isOpen, containerTopInRootPx, measuredPasswordSunkOffsetPx) {
            if (isOpen) {
                onTotpAddedSunkTopMeasured(containerTopInRootPx + measuredPasswordSunkOffsetPx)
            }
        }

        // 顶部配置抽屉存在期间由其可视底边单源磁吸驱动，始终锁紧 14dp 间距
        LaunchedEffect(isMagneticActive, targetOffsetPx) {
            if (isMagneticActive && !isGestureDragging) {
                offsetY.snapTo(targetOffsetPx)
            }
        }

        // 非人为销毁兜底：若配置抽屉已不存在于组合树，强制将主编辑抽屉回位至常规位置
        LaunchedEffect(isOpen, isAnyConfigOpen, activeMagneticBottomPx) {
            if (isOpen && isAnyConfigOpen && activeMagneticBottomPx == null) {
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
                        .pointerInput(isOpen, isAnyConfigOpen, fullHeightPx, collapsedOffsetPx) {
                            if (isAnyConfigOpen) return@pointerInput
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
                            enabled = !isOpen && !isAnyConfigOpen,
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
                                        text = if (cachedEditingId != null) s.editorEditAccount else s.editorNewAccount,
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
                                                text = s.delete,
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
                                        .jellyClickable(enabled = !isAnyConfigOpen) {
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
                                                text = if (configured) s.editorAutofillConfigured else s.editorConfigureAutofill,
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
                        val viewportHeightDp = maxHeight
                        val imeBottomPx = WindowInsets.ime.getBottom(density)
                        val isImeVisible = imeBottomPx > 0
                        val textMeasurer = rememberTextMeasurer()

                        val formScrollState = rememberScrollState()
                        val extraInternalScrollState = rememberScrollState()
                        var focusedField by remember(isOpen) { mutableStateOf<String?>(null) }

                        val titleBringer = remember { BringIntoViewRequester() }
                        val accountBringer = remember { BringIntoViewRequester() }
                        val passwordBringer = remember { BringIntoViewRequester() }
                        val extraBringer = remember { BringIntoViewRequester() }

                        var upperFieldsHeightPx by remember { mutableIntStateOf(0) }
                        var extraLabelRowHeightPx by remember { mutableIntStateOf(0) }
                        var passwordSectionHeightPx by remember { mutableIntStateOf(0) }

                        val englishSampleHeightPx = remember(dimens.textBase, fontMode) {
                            textMeasurer.measure(
                                text = "Ag0",
                                style = TextStyle(fontSize = dimens.textBase, fontWeight = FontWeight.Normal),
                                maxLines = 1
                            ).size.height
                        }
                        val editorSingleLineTextHeightDp = maxOf(
                            20.dp,
                            with(density) { englishSampleHeightPx.toDp() }
                        )
                        val editorSingleLineBoxHeightDp = maxOf(
                            44.dp,
                            editorSingleLineTextHeightDp + 24.dp
                        )
                        val fiveLineTextHeightPx = remember(dimens.textBase, fontMode) {
                            textMeasurer.measure(
                                text = "中\n中\n中\n中\n中",
                                style = TextStyle(fontSize = dimens.textBase, fontWeight = FontWeight.Normal)
                            ).size.height
                        }
                        val minFiveLineExtraHeightDp = with(density) { fiveLineTextHeightPx.toDp() } + 28.dp + 6.dp

                        val naturalExtraHeightDp = if (upperFieldsHeightPx > 0 && extraLabelRowHeightPx > 0) {
                            val usedDp = 14.dp + 12.dp + 10.dp + with(density) { (upperFieldsHeightPx + extraLabelRowHeightPx).toDp() }
                            (viewportHeightDp - usedDp).coerceAtLeast(60.dp)
                        } else {
                            96.dp
                        }
                        val isExtraFocused = focusedField == "extra"
                        val targetExtraBoxHeightDp = if (isExtraFocused && naturalExtraHeightDp < minFiveLineExtraHeightDp) {
                            minFiveLineExtraHeightDp
                        } else {
                            naturalExtraHeightDp
                        }
                        val animatedExtraBoxHeightDp by animateDpAsState(
                            targetValue = targetExtraBoxHeightDp,
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                            label = "extra_focus_stretch_height"
                        )

                        LaunchedEffect(isOpen) {
                            if (!isOpen) {
                                focusedField = null
                            }
                        }

                        LaunchedEffect(focusedField, imeBottomPx, targetExtraBoxHeightDp) {
                            val activeBringer = when (focusedField) {
                                "title" -> titleBringer
                                "account" -> accountBringer
                                "password" -> passwordBringer
                                "extra" -> extraBringer
                                else -> null
                            }
                            if (activeBringer != null && (isImeVisible || focusedField == "extra")) {
                                delay(80L)
                                if (focusedField == "password" && passwordSectionHeightPx > 0) {
                                    val extraBottomPx = with(density) { 10.dp.toPx() }
                                    activeBringer.bringIntoView(
                                        Rect(0f, 0f, 1f, passwordSectionHeightPx.toFloat() + extraBottomPx)
                                    )
                                } else {
                                    activeBringer.bringIntoView()
                                    if (focusedField == "extra") {
                                        delay(220L)
                                        activeBringer.bringIntoView()
                                    }
                                }
                            } else if (!isImeVisible && focusedField == null && formScrollState.value > 0) {
                                formScrollState.animateScrollTo(0)
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(
                                    state = formScrollState,
                                    enabled = isImeVisible || focusedField != null || formScrollState.maxValue > 4
                                )
                                .padding(start = 25.dp, end = 25.dp, top = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    if (coords.size.height > 0) {
                                        upperFieldsHeightPx = coords.size.height
                                    }
                                },
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(titleBringer)
                                .onGloballyPositioned { coords ->
                                    val bottomInDrawer = (coords.positionInRoot().y + coords.size.height) - surfaceTopInRootPx
                                    if (bottomInDrawer > 0f && !isAnyConfigOpen && !isImeVisible) {
                                        titleRowBottomInDrawerPx = bottomInDrawer
                                        onTitleRowBottomMeasured(bottomInDrawer)
                                    }
                                },
                            horizontalArrangement = Arrangement.spacedBy(15.dp)
                        ) {
                            Column(modifier = Modifier.weight(1.3f)) {
                                Text(s.editorFieldTitle, fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedColor, modifier = Modifier.padding(bottom = 5.dp))
                                LaClaveInputBox(
                                    value = title,
                                    onValueChange = { title = it; syncDraft(nextTitle = it) },
                                    placeholder = s.editorFieldTitlePlaceholder,
                                    isDark = isDark,
                                    minHeight = 44.dp,
                                    fixedSingleLineTextHeight = editorSingleLineTextHeightDp,
                                    fontWeight = LaClaveBoldWeight,
                                    modifier = Modifier
                                        .onFocusChanged { fs ->
                                            if (fs.isFocused) focusedField = "title"
                                            else if (focusedField == "title") focusedField = null
                                        }
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.editorFieldCategory, fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedColor, modifier = Modifier.padding(bottom = 5.dp))
                                if (isCustomCategory) {
                                    LaClaveInputBox(
                                        value = customCategoryName,
                                        onValueChange = {
                                            if (VaultLayoutPolicy.isValidCategoryNameLength(it, null, s.language.code)) {
                                                customCategoryName = it
                                                val bound = categoryColorMap[it.trim()]
                                                if (bound != null) selectedColorHex = bound
                                                syncDraft(
                                                    nextCustomCatName = it,
                                                    nextColorHex = bound ?: selectedColorHex
                                                )
                                            } else {
                                                onShowAlert(s.vaultCategoryNameTooLong)
                                            }
                                        },
                                        placeholder = s.editorCustomCategoryPlaceholder,
                                        isDark = isDark,
                                        minHeight = editorSingleLineBoxHeightDp,
                                        fixedSingleLineTextHeight = editorSingleLineTextHeightDp,
                                        trailingReservedPadding = 22.dp,
                                        trailingContent = {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = s.cdCancelCustomCategory,
                                                tint = mutedColor,
                                                modifier = Modifier
                                                    .align(Alignment.CenterEnd)
                                                    .padding(end = 10.dp)
                                                    .size(dimens.iconBase)
                                                    .jellyClickable {
                                                        isCustomCategory = false
                                                        selectedCategory = defaultPrimaryCat
                                                        val resetColor = categoryColorMap[defaultPrimaryCat] ?: fallbackColor
                                                        selectedColorHex = resetColor
                                                        syncDraft(
                                                            nextSelectedCat = defaultPrimaryCat,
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
                                                .height(editorSingleLineBoxHeightDp)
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

                                        // 真正悬浮在表单之上的圆角滚动分类浮层 (继承 392dp 缩放密度并预留完整投影画布防 PopupWindow 裁剪，采用纯垂直展开/收起动效)
                                        if (renderCatMenu && catBoxWidthPx > 0) {
                                            val popupWidthDp = with(density) { catBoxWidthPx.toDp() }
                                            val shadowPadX = 14.dp
                                            val shadowPadTop = 4.dp
                                            val shadowPadBottom = 22.dp
                                            val popupOffsetX = with(density) { (-shadowPadX).roundToPx() }
                                            val popupOffsetY = with(density) { (editorSingleLineBoxHeightDp + 8.dp - shadowPadTop).roundToPx() }
                                            val dropDividerColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
                                            Popup(
                                                alignment = Alignment.TopStart,
                                                offset = IntOffset(popupOffsetX, popupOffsetY),
                                                onDismissRequest = { catMenuExpanded = false },
                                                properties = PopupProperties(focusable = true)
                                            ) {
                                                CompositionLocalProvider(LocalDensity provides density) {
                                                    var catMenuAnimVisible by remember { mutableStateOf(false) }
                                                    LaunchedEffect(catMenuExpanded) {
                                                        catMenuAnimVisible = catMenuExpanded
                                                    }
                                                    Box(modifier = Modifier.width(popupWidthDp + shadowPadX * 2)) {
                                                        androidx.compose.animation.AnimatedVisibility(
                                                            visible = catMenuAnimVisible,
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
                                                                                            onShowAlert(s.editorPaletteFullToast)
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
                                                                                    if (isOverloaded) onShowAlert(s.editorPaletteFullToast)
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
                                                                            Text(s.editorCustomCategoryOption, fontSize = dimens.textBase, color = MaterialTheme.colorScheme.onSurface)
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

                        Column {
                            Text(
                                text = if (isOverloaded) s.editorColorLabelUnlocked else s.editorColorLabelBound,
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
                                    onShowAlert(if (boundColorHex != null) s.editorColorBoundToast else s.vaultColorOccupied)
                                },
                                isDark = isDark
                            )
                        }

                        Column(
                            modifier = Modifier
                                .bringIntoViewRequester(accountBringer)
                                .onGloballyPositioned { coords ->
                                    val bottomInDrawer = (coords.positionInRoot().y + coords.size.height) - surfaceTopInRootPx
                                    if (bottomInDrawer > 0f && !isAnyConfigOpen && !isImeVisible) {
                                        accountRowBottomInDrawerPx = bottomInDrawer
                                        onAccountRowBottomMeasured(bottomInDrawer)
                                    }
                                }
                        ) {
                            Text(s.editorFieldAccount, fontSize = dimens.textSm, fontWeight = LaClaveBoldWeight, color = mutedColor, modifier = Modifier.padding(bottom = 5.dp))
                            LaClaveInputBox(
                                value = account,
                                onValueChange = { account = it; syncDraft(nextAccount = it) },
                                placeholder = s.editorFieldAccountPlaceholder,
                                isDark = isDark,
                                minHeight = 44.dp,
                                fixedSingleLineTextHeight = editorSingleLineTextHeightDp,
                                modifier = Modifier.onFocusChanged { fs ->
                                    if (fs.isFocused) focusedField = "account"
                                    else if (focusedField == "account") focusedField = null
                                }
                            )
                        }

                        var randomBtnWidthPx by remember { mutableIntStateOf(0) }
                        val syncedRandomWidthDp = if (randomBtnWidthPx > 0) with(density) { randomBtnWidthPx.toDp() } else 66.dp
                        val isWeakDictLoaded by PasswordStrengthAdvisor.isDictionaryLoaded.collectAsState()
                        var showLowSecurityHint by remember { mutableStateOf(false) }
                        LaunchedEffect(isOpen, password, isWeakDictLoaded) {
                            if (!isOpen || password.isEmpty()) {
                                showLowSecurityHint = false
                                return@LaunchedEffect
                            }
                            val isLow = PasswordStrengthAdvisor.isLowSecurity(password)
                            if (!isLow) {
                                // 密码脱离低安全态时立即取消等待并淡出，零滞后
                                showLowSecurityHint = false
                            } else if (!showLowSecurityHint) {
                                // 仅在首次进入低安全态时等待 700ms 停顿后再平滑淡入，持续低安全不重复闪烁
                                delay(700L)
                                if (PasswordStrengthAdvisor.isLowSecurity(password)) {
                                    showLowSecurityHint = true
                                }
                            }
                        }
                        val lowSecurityAlpha by animateFloatAsState(
                            targetValue = if (showLowSecurityHint) 1f else 0f,
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                            label = "pwd_low_security_alpha"
                        )
                        val lowSecurityRed = adaptAccentColor(Color(0xFFFF3B30), isDark)
                        val tuneInteraction = remember { MutableInteractionSource() }
                        val tunePressed by tuneInteraction.collectIsPressedAsState()
                        val tuneScale by animateFloatAsState(
                            targetValue = if (tunePressed) 0.90f else 1f,
                            animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                            label = "pwd_tune_scale"
                        )
                        val tuneAlpha by animateFloatAsState(
                            targetValue = if (tunePressed) 0.65f else 1f,
                            animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                            label = "pwd_tune_alpha"
                        )
                        val showTempCopyButton = password.isNotEmpty() && password == lastGeneratedPassword
                        val tempCopyInteraction = remember { MutableInteractionSource() }
                        val tempCopyPressed by tempCopyInteraction.collectIsPressedAsState()
                        val tempCopyScale by animateFloatAsState(
                            targetValue = if (tempCopyPressed) 0.90f else 1f,
                            animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                            label = "pwd_temp_copy_scale"
                        )
                        val tempCopyAlpha by animateFloatAsState(
                            targetValue = if (tempCopyPressed) 0.65f else 1f,
                            animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                            label = "pwd_temp_copy_alpha"
                        )
                        Column(
                            modifier = Modifier
                                .bringIntoViewRequester(passwordBringer)
                                .onSizeChanged { size ->
                                    if (size.height > 0) {
                                        passwordSectionHeightPx = size.height
                                    }
                                }
                                .onGloballyPositioned { coords ->
                                    val bottomInDrawer = (coords.positionInRoot().y + coords.size.height) - surfaceTopInRootPx
                                    if (bottomInDrawer > 0f && !isAnyConfigOpen && !isImeVisible) {
                                        passwordRowBottomInDrawerPx = bottomInDrawer
                                        onPasswordRowBottomMeasured(bottomInDrawer)
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .padding(end = 6.dp, bottom = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = s.editorFieldPassword,
                                        fontSize = dimens.textSm,
                                        fontWeight = LaClaveBoldWeight,
                                        color = mutedColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (lowSecurityAlpha > 0.01f) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = s.editorLowSecurityHint,
                                            fontSize = dimens.textXs,
                                            fontWeight = LaClaveBoldWeight,
                                            color = lowSecurityRed.copy(alpha = lowSecurityAlpha),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                // 右侧工具组：左为生成后临时复制按钮，右为自定义生成入口，两按钮外框严格 1:1 等宽等高且内部图标视觉等高居中
                                val tunePillBg = if (isDark) {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    Color(0xFFF5F5F7)
                                }
                                val toolPillHeightDp = dimens.iconSm + 4.dp
                                Row(
                                    modifier = Modifier.padding(end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AnimatedVisibility(
                                        visible = showTempCopyButton,
                                        enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                            expandHorizontally(
                                                animationSpec = tween(200, easing = FastOutSlowInEasing),
                                                expandFrom = Alignment.End
                                            ),
                                        exit = fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                                            shrinkHorizontally(
                                                animationSpec = tween(160, easing = FastOutSlowInEasing),
                                                shrinkTowards = Alignment.End
                                            )
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(end = 6.dp)
                                                .width(syncedRandomWidthDp)
                                                .clickable(
                                                    interactionSource = tempCopyInteraction,
                                                    indication = null,
                                                    enabled = isOpen && !isAnyConfigOpen && showTempCopyButton
                                                ) {
                                                    val nowMs = SystemClock.elapsedRealtime()
                                                    if (nowMs - lastTempCopyElapsedMs < 300L) return@clickable
                                                    val snap = lastGeneratedPassword
                                                    if (!snap.isNullOrEmpty() && snap == password) {
                                                        lastTempCopyElapsedMs = nowMs
                                                        onCopyGeneratedPassword(snap)
                                                    }
                                                }
                                                .padding(bottom = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(toolPillHeightDp)
                                                    .graphicsLayer {
                                                        scaleX = tempCopyScale
                                                        scaleY = tempCopyScale
                                                        alpha = tempCopyAlpha
                                                    }
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(tunePillBg),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                // ContentCopy 矢量墨水占高 91.7%（Tune 为 75%），按 0.82 比例精确对齐视觉高度并垂直居中
                                                Icon(
                                                    imageVector = Icons.Rounded.ContentCopy,
                                                    contentDescription = s.cdCopyGeneratedPassword,
                                                    tint = activeAccent,
                                                    modifier = Modifier.size(dimens.iconSm * 0.82f)
                                                )
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(syncedRandomWidthDp)
                                            .clickable(
                                                interactionSource = tuneInteraction,
                                                indication = null,
                                                enabled = isOpen && !isAnyConfigOpen
                                            ) {
                                                onOpenPasswordGenerator(selectedColorHex)
                                            }
                                            .padding(bottom = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(toolPillHeightDp)
                                                .graphicsLayer {
                                                    scaleX = tuneScale
                                                    scaleY = tuneScale
                                                    alpha = tuneAlpha
                                                }
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(tunePillBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Tune,
                                                contentDescription = s.cdCustomPasswordGen,
                                                tint = mutedColor,
                                                modifier = Modifier.size(dimens.iconSm)
                                            )
                                        }
                                    }
                                }
                            }
                            LaClaveInputBox(
                                value = password,
                                onValueChange = {
                                    if (it != lastGeneratedPassword) {
                                        lastGeneratedPassword = null
                                    }
                                    password = it
                                    syncDraft(nextPassword = it)
                                },
                                placeholder = s.editorFieldPasswordPlaceholder,
                                isDark = isDark,
                                minHeight = 44.dp,
                                fixedSingleLineTextHeight = editorSingleLineTextHeightDp,
                                trailingReservedPadding = 68.dp,
                                modifier = Modifier.onFocusChanged { fs ->
                                    if (fs.isFocused) focusedField = "password"
                                    else if (focusedField == "password") focusedField = null
                                },
                                trailingContent = {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .padding(4.dp)
                                            .height(36.dp)
                                            .onGloballyPositioned {
                                                if (it.size.width in 1..600) {
                                                    randomBtnWidthPx = it.size.width
                                                }
                                            }
                                            .shadow(4.dp, RoundedCornerShape(10.dp), ambientColor = activeAccent, spotColor = activeAccent)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(activeAccent)
                                            .jellyClickable {
                                                val generated = PasswordGenerator.generate(passwordGenConfig)
                                                password = generated
                                                lastGeneratedPassword = generated
                                                syncDraft(nextPassword = generated)
                                            }
                                            .padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (s.language == AppLanguage.ZH) {
                                            Text(
                                                text = "随机",
                                                fontSize = dimens.textSm,
                                                fontWeight = LaClaveBoldWeight,
                                                color = onAccentColor(isDark)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = RandomBadgeIcon,
                                                contentDescription = "Random",
                                                tint = onAccentColor(isDark),
                                                modifier = Modifier.size(width = 28.dp, height = 17.dp)
                                            )
                                        }
                                    }
                                }
                            )
                        }

                        // 无标题 TOTP / Passkey 原地切换行：无绑定且无未删解绑历史时 100% 全宽；有绑定或保留重绑槽时按 1.3:1 + 15dp 对齐上方「账号标题 + 分类框」；仅在彻底删除后淡出右栏并由 TOTP 向右延展复位
                        val isDisplayedPasskeyBound = displayedPasskeyCount > 0
                        val hasDisplayedPasskeySlot = isDisplayedPasskeyBound || displayedHasRetainedPasskey
                        var latchedPasskeyCount by remember(cachedEditingId) {
                            mutableIntStateOf(displayedPasskeyCount.coerceAtLeast(1))
                        }
                        if (displayedPasskeyCount > 0) {
                            latchedPasskeyCount = displayedPasskeyCount
                        }
                        val splitProgressAnim = remember(cachedEditingId) {
                            Animatable(if (hasDisplayedPasskeySlot) 1f else 0f)
                        }
                        val passkeyAlphaAnim = remember(cachedEditingId) {
                            Animatable(if (hasDisplayedPasskeySlot) 1f else 0f)
                        }
                        LaunchedEffect(hasDisplayedPasskeySlot) {
                            if (hasDisplayedPasskeySlot) {
                                if (splitProgressAnim.value < 0.99f) {
                                    splitProgressAnim.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(
                                            durationMillis = 280,
                                            easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                                        )
                                    )
                                }
                                if (passkeyAlphaAnim.value < 0.99f) {
                                    passkeyAlphaAnim.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                    )
                                }
                            } else {
                                if (passkeyAlphaAnim.value > 0.01f || splitProgressAnim.value > 0.01f) {
                                    coroutineScope {
                                        launch {
                                            passkeyAlphaAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                                            )
                                        }
                                        launch {
                                            delay(100L)
                                            splitProgressAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = tween(
                                                    durationMillis = 320,
                                                    easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val splitP = splitProgressAnim.value.coerceIn(0f, 1f)
                        val pkAlpha = passkeyAlphaAnim.value.coerceIn(0f, 1f)

                        val isTotpConfigured = !displayedTotpUri.isNullOrBlank()
                        val totpSnapshot = rememberTotpSnapshot(displayedTotpUri)
                        val iconMoveAnim = remember { Animatable(if (isTotpConfigured) 1f else 0f) }
                        val slotFadeAnim = remember { Animatable(if (isTotpConfigured) 1f else 0f) }
                        val codeFadeAnim = remember { Animatable(if (isTotpConfigured) 1f else 0f) }
                        val timerFadeAnim = remember { Animatable(if (isTotpConfigured) 1f else 0f) }

                        LaunchedEffect(isTotpConfigured) {
                            if (isTotpConfigured) {
                                if (iconMoveAnim.value < 0.99f) {
                                    slotFadeAnim.snapTo(0f)
                                    codeFadeAnim.snapTo(0f)
                                    timerFadeAnim.snapTo(0f)
                                    iconMoveAnim.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(
                                            durationMillis = 300,
                                            easing = CubicBezierEasing(0.45f, 0f, 1f, 1f)
                                        )
                                    )
                                }
                                coroutineScope {
                                    launch {
                                        slotFadeAnim.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                        )
                                    }
                                    launch {
                                        delay(55L)
                                        codeFadeAnim.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                        )
                                    }
                                    launch {
                                        delay(90L)
                                        timerFadeAnim.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                        )
                                    }
                                }
                            } else {
                                if (slotFadeAnim.value > 0.01f || codeFadeAnim.value > 0.01f || timerFadeAnim.value > 0.01f) {
                                    coroutineScope {
                                        launch { slotFadeAnim.animateTo(0f, tween(130)) }
                                        launch { codeFadeAnim.animateTo(0f, tween(130)) }
                                        launch { timerFadeAnim.animateTo(0f, tween(130)) }
                                    }
                                }
                                if (iconMoveAnim.value > 0.01f) {
                                    iconMoveAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = tween(
                                            durationMillis = 260,
                                            easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                                        )
                                    )
                                }
                            }
                        }

                        val moveP = iconMoveAnim.value.coerceIn(0f, 1f)
                        val slotAlpha = slotFadeAnim.value.coerceIn(0f, 1f)
                        val codeAlpha = codeFadeAnim.value.coerceIn(0f, 1f)
                        val timerAlpha = timerFadeAnim.value.coerceIn(0f, 1f)
                        val hintAlpha = (1f - moveP * 2.5f).coerceIn(0f, 1f)

                        val showConfiguredSurface = isTotpConfigured && (slotAlpha > 0.05f || iconMoveAnim.value >= 0.99f)
                        val totpTargetBg = if (showConfiguredSurface) {
                            activeAccent.copy(alpha = if (isDark) 0.16f else 0.11f)
                        } else {
                            cancelBg
                        }
                        val totpBg by animateColorAsState(
                            targetValue = totpTargetBg,
                            animationSpec = tween(220),
                            label = "editor_totp_bg"
                        )
                        val totpTargetBorder = if (showConfiguredSurface) {
                            borderColor.copy(alpha = 0f)
                        } else {
                            borderColor
                        }
                        val totpBorder by animateColorAsState(
                            targetValue = totpTargetBorder,
                            animationSpec = tween(220),
                            label = "editor_totp_border"
                        )

                        var totpBarWidthPx by remember { mutableIntStateOf(0) }
                        var idleContentWidthPx by remember { mutableIntStateOf(0) }

                        val slotHeightDp = (editorSingleLineBoxHeightDp - 8.dp).coerceAtLeast(32.dp)
                        val idleIconSizeDp = 16.dp
                        val configuredIconSizeDp = (slotHeightDp * 0.62f).coerceIn(20.dp, 26.dp)
                        // 全宽态与双栏紧凑态保持左侧图标与实心圆角框尺寸 100% 不变
                        val slotHorizontalPadDp = 10.dp
                        val slotWidthDp = configuredIconSizeDp + slotHorizontalPadDp * 2
                        val targetIconLeftPx = with(density) { (4.dp + slotHorizontalPadDp).toPx() }
                        val idleCenterIconLeftPx = if (totpBarWidthPx > 0 && idleContentWidthPx > 0) {
                            ((totpBarWidthPx - idleContentWidthPx) / 2f).coerceAtLeast(targetIconLeftPx)
                        } else if (totpBarWidthPx > 0) {
                            ((totpBarWidthPx - with(density) { 102.dp.toPx() }) / 2f).coerceAtLeast(targetIconLeftPx)
                        } else {
                            targetIconLeftPx
                        }
                        val iconCurrentLeftPx = idleCenterIconLeftPx + (targetIconLeftPx - idleCenterIconLeftPx) * moveP
                        val animatedIconSizeDp = idleIconSizeDp + (configuredIconSizeDp - idleIconSizeDp) * moveP
                        val travelIconTint = lerp(mutedColor, activeAccent, moveP)
                        val resolvedOnAccent = onAccentColor(isDark)
                        val animatedIconTint = lerp(travelIconTint, resolvedOnAccent, slotAlpha)

                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(editorSingleLineBoxHeightDp)
                        ) {
                            val splitGapDp = 15.dp
                            val compactTotpWidthDp = ((maxWidth - splitGapDp) * (1.3f / 2.3f)).coerceAtLeast(120.dp)
                            val passkeyWidthDp = (maxWidth - splitGapDp - compactTotpWidthDp).coerceAtLeast(88.dp)
                            val currentTotpWidthDp = lerpDp(maxWidth, compactTotpWidthDp, splitP)

                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(currentTotpWidthDp)
                                    .height(editorSingleLineBoxHeightDp)
                                    .onSizeChanged { size ->
                                        if (size.width in 1..3000) {
                                            totpBarWidthPx = size.width
                                        }
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(totpBg)
                                    .border(1.dp, totpBorder, RoundedCornerShape(14.dp))
                                    .jellyClickable(enabled = !isAnyConfigOpen) {
                                        onOpenTotpConfig(selectedColorHex)
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                val snap = totpSnapshot
                                val displayedTotpConfig = remember(displayedTotpUri) {
                                    displayedTotpUri?.takeIf { it.isNotBlank() }?.let { OtpAuthParser.parseOtpAuthUri(it) }
                                }
                                val isHotpConfigured = displayedTotpConfig?.isHotp == true
                                val isExpiring = !isHotpConfigured && snap != null && TotpGenerator.isExpiringSoon(snap.remainingSeconds)
                                val warnColor = adaptAccentColor(Color(0xFFFF3B30), isDark)
                                val codeColor by animateColorAsState(
                                    targetValue = if (isExpiring) warnColor else primaryText,
                                    animationSpec = tween(220),
                                    label = "editor_totp_code_color"
                                )
                                val timerColor by animateColorAsState(
                                    targetValue = if (isExpiring) warnColor else activeAccent,
                                    animationSpec = tween(220),
                                    label = "editor_totp_timer_color"
                                )
                                val steppedProgress = rememberSteppedTotpProgress(snap, displayedTotpUri)
                                val timerFillColor = timerColor.copy(alpha = if (isDark) 0.28f else 0.20f)
                                val compactTrackColor = if (isDark) {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                } else {
                                    Color(0xFFE5E5EA)
                                }

                                // 已配置态三段式布局（图标到位后按递减视觉时延依次淡入；双栏紧凑态切为等宽码+下方圆角细进度条）
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val slotSurfaceBg = if (isDark) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        Color.White.copy(alpha = 0.88f)
                                    }
                                    // 对称实心主题色圆角矩形槽（与「随机」按钮同款实心配色，深色模式同步适配）
                                    Box(
                                        modifier = Modifier
                                            .width(slotWidthDp)
                                            .height(slotHeightDp)
                                            .graphicsLayer { alpha = slotAlpha }
                                            .shadow(
                                                elevation = 4.dp * slotAlpha,
                                                shape = RoundedCornerShape(10.dp),
                                                ambientColor = activeAccent,
                                                spotColor = activeAccent
                                            )
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(activeAccent)
                                    )
                                    Spacer(Modifier.width(lerpDp(12.dp, 0.dp, splitP)))
                                    val useCompactLongHotpFont = isHotpConfigured && splitP > 0.5f && (snap?.code?.length ?: 0) >= 8
                                    val displayCodeFontSize = if (useCompactLongHotpFont) dimens.textLg else dimens.textXl
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(slotHeightDp)
                                            .padding(horizontal = if (isHotpConfigured) lerpDp(0.dp, 2.dp, splitP) else 0.dp)
                                            .graphicsLayer { alpha = codeAlpha },
                                        contentAlignment = BiasAlignment(
                                            horizontalBias = -1f + splitP,
                                            verticalBias = 0f
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier.width(IntrinsicSize.Max),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = snap?.let { TotpGenerator.formatCode(it.code) } ?: "--- ---",
                                                fontSize = displayCodeFontSize,
                                                fontWeight = FontWeight.Black,
                                                color = codeColor,
                                                style = TextStyle(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontFeatureSettings = "tnum",
                                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                                ),
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (!isHotpConfigured && splitP > 0.02f) {
                                                Spacer(Modifier.height(3.dp * splitP))
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(3.dp * splitP)
                                                        .graphicsLayer { alpha = splitP }
                                                        .clip(RoundedCornerShape(1.5.dp))
                                                        .background(compactTrackColor)
                                                        .drawBehind {
                                                            val p = steppedProgress.value.coerceIn(0f, 1f)
                                                            if (p > 0f) {
                                                                drawRoundRect(
                                                                    color = timerColor,
                                                                    size = Size(size.width * p, size.height),
                                                                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                                                                )
                                                            }
                                                        }
                                                )
                                            }
                                        }
                                    }
                                    val hotpCfg = displayedTotpConfig?.takeIf { it.isHotp }
                                    if (hotpCfg != null) {
                                        val hotpBtnWidthDp = lerpDp(syncedRandomWidthDp, slotHeightDp, splitP)
                                        Box(
                                            modifier = Modifier
                                                .height(slotHeightDp)
                                                .width(hotpBtnWidthDp)
                                                .graphicsLayer { alpha = timerAlpha }
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(slotSurfaceBg)
                                                .jellyClickable(enabled = !isAnyConfigOpen) {
                                                    LaClaveHaptics.tick(view)
                                                    onIncrementHotp(TotpExchangeService.secretFingerprint(hotpCfg))
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = s.cdRefreshHotp,
                                                tint = activeAccent,
                                                modifier = Modifier.size(dimens.iconSm)
                                            )
                                        }
                                    } else {
                                        val fullTimerProgress = (1f - splitP).coerceIn(0f, 1f)
                                        if (fullTimerProgress > 0.02f) {
                                            Box(
                                                modifier = Modifier
                                                    .height(slotHeightDp)
                                                    .width(syncedRandomWidthDp * fullTimerProgress)
                                                    .graphicsLayer { alpha = timerAlpha * fullTimerProgress }
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(slotSurfaceBg)
                                                    .drawBehind {
                                                        val p = steppedProgress.value.coerceIn(0f, 1f)
                                                        if (p > 0f) {
                                                            drawRect(
                                                                color = timerFillColor,
                                                                size = Size(size.width * p, size.height)
                                                            )
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = snap?.let { "${it.remainingSeconds}s" } ?: "--",
                                                    fontSize = dimens.textSm,
                                                    fontWeight = LaClaveBoldWeight,
                                                    color = timerColor,
                                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }

                                // 未配置态居中三者严格等距，动态采样整体宽以随容器延展逐帧同步归中
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .onSizeChanged { size ->
                                            if (size.width > 0) idleContentWidthPx = size.width
                                        }
                                        .graphicsLayer { alpha = hintAlpha },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Spacer(modifier = Modifier.size(idleIconSizeDp))
                                    Text(
                                        text = s.editorTotpAdd,
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = mutedColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        text = "TOTP",
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        color = mutedColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }

                                // 独立图标层：未配置随容器延展实时居中；配置后左移到位并放大反色
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .graphicsLayer { translationX = iconCurrentLeftPx }
                                        .size(animatedIconSizeDp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (moveP < 0.99f) {
                                        Icon(
                                            imageVector = TotpOffBadgeIcon,
                                            contentDescription = null,
                                            tint = animatedIconTint,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .alpha(1f - moveP)
                                        )
                                    }
                                    if (moveP > 0.01f) {
                                        Icon(
                                            imageVector = if (isHotpConfigured) HotpBadgeIcon else TotpBadgeIcon,
                                            contentDescription = null,
                                            tint = animatedIconTint,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .alpha(moveP)
                                        )
                                    }
                                }
                            }

                            // 右栏 Passkey 入口条：与上方分类显示框 1:1 对齐；已绑定呈主题色，解绑未删时保留未配置 TOTP 同款灰底外框与斜杠 PA/SS 图标
                            if (pkAlpha > 0.01f) {
                                val pkScale = 0.94f + 0.06f * pkAlpha
                                val pkBarBg by animateColorAsState(
                                    targetValue = if (isDisplayedPasskeyBound) {
                                        activeAccent.copy(alpha = if (isDark) 0.16f else 0.11f)
                                    } else {
                                        cancelBg
                                    },
                                    animationSpec = tween(220),
                                    label = "editor_pk_bar_bg"
                                )
                                val pkBarBorder by animateColorAsState(
                                    targetValue = if (isDisplayedPasskeyBound) {
                                        borderColor.copy(alpha = 0f)
                                    } else {
                                        borderColor
                                    },
                                    animationSpec = tween(220),
                                    label = "editor_pk_bar_border"
                                )
                                val pkBarFg by animateColorAsState(
                                    targetValue = if (isDisplayedPasskeyBound) activeAccent else mutedColor,
                                    animationSpec = tween(220),
                                    label = "editor_pk_bar_fg"
                                )
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .width(passkeyWidthDp)
                                        .height(editorSingleLineBoxHeightDp)
                                        .graphicsLayer {
                                            alpha = pkAlpha
                                            scaleX = pkScale
                                            scaleY = pkScale
                                        }
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(pkBarBg)
                                        .border(1.dp, pkBarBorder, RoundedCornerShape(14.dp))
                                        .jellyClickable(enabled = !isAnyConfigOpen && hasDisplayedPasskeySlot) {
                                            onOpenPasskeyDetail(selectedColorHex)
                                        }
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    AnimatedContent(
                                        targetState = isDisplayedPasskeyBound,
                                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                                        label = "editor_pk_icon"
                                    ) { bound ->
                                        Icon(
                                            imageVector = if (bound) PasskeyBadgeIcon else PasskeyOffBadgeIcon,
                                            contentDescription = null,
                                            tint = pkBarFg,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = s.editorPasskeyLabel,
                                        fontSize = dimens.textSm,
                                        fontWeight = LaClaveBoldWeight,
                                        color = pkBarFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isDisplayedPasskeyBound && latchedPasskeyCount > 1) {
                                        Spacer(Modifier.width(5.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(activeAccent.copy(alpha = if (isDark) 0.24f else 0.16f))
                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$latchedPasskeyCount",
                                                fontSize = 10.5.sp,
                                                fontWeight = LaClaveBoldWeight,
                                                color = activeAccent,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }

                        var extraTitleTextHeightPx by remember { mutableIntStateOf(0) }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { coords ->
                                        if (coords.size.height > 0) {
                                            extraLabelRowHeightPx = coords.size.height
                                        }
                                    }
                            ) {
                                Text(
                                    text = s.editorFieldExtra,
                                    fontSize = dimens.textSm,
                                    fontWeight = LaClaveBoldWeight,
                                    color = mutedColor,
                                    modifier = Modifier
                                        .padding(bottom = 5.dp)
                                        .onGloballyPositioned { coords ->
                                            if (coords.size.height > 0) {
                                                extraTitleTextHeightPx = coords.size.height
                                            }
                                        }
                                )
                                // 内部滚动触控温和外扩：仅覆盖小标题下半高及下方 5dp 间距，不侵入上半部分
                                val topBridgeDp = (with(density) { (extraTitleTextHeightPx / 2f).toDp() } + 5.dp)
                                    .coerceIn(9.dp, 18.dp)
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .height(topBridgeDp)
                                        .pointerInput(extraInternalScrollState) {
                                            detectVerticalDragGestures { change, dragAmount ->
                                                if (extraInternalScrollState.maxValue > 0) {
                                                    change.consume()
                                                    scope.launch { extraInternalScrollState.scrollBy(-dragAmount) }
                                                }
                                            }
                                        }
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bringIntoViewRequester(extraBringer)
                            ) {
                                LaClaveInputBox(
                                    value = extra,
                                    onValueChange = {
                                        if (it.lines().size <= 8) {
                                            extra = it
                                            syncDraft(nextExtra = it)
                                        } else onShowAlert(s.editorFieldExtraMaxLinesToast)
                                    },
                                    placeholder = s.editorFieldExtraPlaceholder,
                                    isDark = isDark,
                                    singleLine = false,
                                    minHeight = 60.dp,
                                    internalScroll = true,
                                    externalScrollState = extraInternalScrollState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(animatedExtraBoxHeightDp)
                                        .onFocusChanged { fs ->
                                            if (fs.isFocused) focusedField = "extra"
                                            else if (focusedField == "extra") focusedField = null
                                        }
                                )
                                // 底部 10dp 留白同作内部滚动外扩热区，且纳入 BringIntoView 范围以预留底部呼吸距离
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .pointerInput(extraInternalScrollState) {
                                            detectVerticalDragGestures { change, dragAmount ->
                                                if (extraInternalScrollState.maxValue > 0) {
                                                    change.consume()
                                                    scope.launch { extraInternalScrollState.scrollBy(-dragAmount) }
                                                }
                                            }
                                        }
                                )
                            }
                        }
                        }
                    }

                    HorizontalDivider(color = dividerColor)
                    DrawerBottomActionBar(
                        isDark = isDark,
                        accentColor = activeAccent,
                        confirmText = s.editorConfirmSave,
                        cancelBgColor = cancelBg,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .then(if (!isAnyConfigOpen) Modifier.imePadding() else Modifier),
                        onCancel = onDismiss,
                        onConfirm = {
                            val finalCat = if (isCustomCategory) customCategoryName.trim() else selectedCategory
                            if (title.isBlank() || finalCat.isBlank() || (account.isBlank() && password.isBlank())) {
                                onShowAlert(s.editorMissingFieldsToast)
                                return@DrawerBottomActionBar
                            }
                            val note = PassNoteDto(
                                id = cachedEditingId ?: draftNewNoteId,
                                title = title.trim(),
                                category = finalCat,
                                color = categoryColorMap[finalCat] ?: selectedColorHex,
                                account = account.trim(),
                                password = password,
                                extra = extra.trim(),
                                updatedAt = System.currentTimeMillis(),
                                uris = cachedUris,
                                totpUri = cachedTotpUri?.takeIf { it.isNotBlank() }
                            )
                            lastGeneratedPassword = null
                            onSave(note)
                        }
                    )
                }
            }
            if (isAnyConfigOpen) {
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
