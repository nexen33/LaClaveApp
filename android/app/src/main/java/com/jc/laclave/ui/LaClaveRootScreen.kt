package com.jc.laclave.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jc.laclave.core.security.SecureClipboardManager
import com.jc.laclave.core.totp.TotpImportSource
import com.jc.laclave.ui.auth.AuthSplashScreen
import com.jc.laclave.ui.auth.PinKeypadSheet
import com.jc.laclave.ui.components.FloatingAlertBanner
import com.jc.laclave.ui.components.LaClaveConfirmDialog
import com.jc.laclave.ui.components.LaClaveHaptics
import com.jc.laclave.ui.components.TopNavHeader
import com.jc.laclave.ui.editor.AutofillConfigTopDrawer
import com.jc.laclave.ui.editor.BoundTotpProjection
import com.jc.laclave.ui.editor.PassEditorDrawer
import com.jc.laclave.ui.editor.PasskeyDetailTopDrawer
import com.jc.laclave.ui.editor.hasRetainedOrRecommendedUnboundPasskey
import com.jc.laclave.ui.editor.PasswordGeneratorTopDrawer
import com.jc.laclave.ui.editor.TotpConfigTopDrawer
import com.jc.laclave.ui.home.HomeSearchScreen
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.AppStringsRegistry
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.i18n.LocalLangTextAlphaProvider
import com.jc.laclave.ui.i18n.LocalLangTextOffsetYProvider
import com.jc.laclave.ui.i18n.VaultLayoutPolicy
import com.jc.laclave.ui.settings.AboutDialog
import com.jc.laclave.ui.settings.AutofillGuideDialog
import com.jc.laclave.ui.settings.CryptoBackupDialogs
import com.jc.laclave.ui.settings.OpenFormatExportDialog
import com.jc.laclave.ui.settings.PasskeyManagementDialog
import com.jc.laclave.ui.settings.SettingsGroupId
import com.jc.laclave.ui.settings.SettingsScreen
import com.jc.laclave.ui.settings.ThirdPartyImportDialog
import com.jc.laclave.ui.settings.TotpExchangeDialogs
import com.jc.laclave.ui.settings.TotpManagementDialog
import com.jc.laclave.ui.settings.resolveSettingsGroupColors
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.state.CryptoDialogMode
import com.jc.laclave.ui.state.LaClaveUiState
import com.jc.laclave.ui.state.LaClaveViewModel
import com.jc.laclave.ui.state.MainTab
import com.jc.laclave.ui.state.PasswordGenConfig
import com.jc.laclave.ui.state.PinModalMode
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LaClaveTheme
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.vault.VaultCategoryDialogs
import com.jc.laclave.ui.vault.VaultCategoryScreen
import kotlinx.coroutines.delay

@Composable
fun LaClaveRootScreen(
    state: LaClaveUiState,
    viewModel: LaClaveViewModel,
    appVersion: String,
    onRequestBiometric: () -> Unit,
    onRequestOpenExportBiometric: () -> Unit = {},
    onRequestCreateExportFile: (String) -> Unit,
    onRequestOpenImportFile: () -> Unit,
    onRequestCreateTotpExportFile: (String, Boolean) -> Unit,
    onRequestOpenTotpImportFile: (TotpImportSource) -> Unit,
    onRequestOpenThirdPartyImportFile: (com.jc.laclave.data.parser.ThirdPartyVaultSource) -> Unit = {},
    onSensitiveVisibilityChanged: (source: String, visible: Boolean) -> Unit = { _, _ -> },
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val isDark = state.settings.themeMode == "dark"
    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var isQuickTotpExpanded by remember { mutableStateOf(false) }

    // 纯文本层微位移呼吸过渡（130ms 轻上浮淡出 -> 切语 -> 240ms EmphasizedDecelerate 从下方轻落位淡入），卡片与图标完全静止
    val targetLanguage = state.settings.appLanguage
    var displayedLanguage by remember { mutableStateOf(targetLanguage) }
    val langTextMotion = remember { Animatable(0f) } // 0=静止, -1=上浮退场至透明, +1=下方透明待进场
    val langExitEase = remember { CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f) }
    val langEnterEase = remember { CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f) }
    LaunchedEffect(targetLanguage) {
        if (targetLanguage == displayedLanguage) {
            if (langTextMotion.value != 0f) {
                langTextMotion.animateTo(0f, tween(240, easing = langEnterEase))
            }
            return@LaunchedEffect
        }
        val remainingExitMs = (130f * (1f - kotlin.math.abs(langTextMotion.value)).coerceIn(0f, 1f))
            .toInt()
            .coerceAtLeast(24)
        langTextMotion.animateTo(-1f, tween(remainingExitMs, easing = langExitEase))
        displayedLanguage = targetLanguage
        langTextMotion.snapTo(1f)
        langTextMotion.animateTo(0f, tween(240, easing = langEnterEase))
    }
    val currentStrings = remember(displayedLanguage) {
        AppLanguage.fromCode(displayedLanguage).strings
    }

    // 监听仓库智能双布局真实切换（冷启动加载完成前不触发；切换后弹出顶部单行绿勾提示）
    val vaultCategories = remember(state.notes) {
        state.notes.map { it.category }.distinct()
    }
    val useSingleColVault = remember(targetLanguage, vaultCategories, state.settings.fontSizeMode) {
        VaultLayoutPolicy.useSingleColumnVaultLayout(
            languageCode = targetLanguage,
            allCategories = vaultCategories,
            fontSizeMode = state.settings.fontSizeMode
        )
    }
    var lastObservedVaultSingleCol by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(state.isAuthPassed, state.isMigrationReady, useSingleColVault) {
        if (!state.isAuthPassed || !state.isMigrationReady) {
            lastObservedVaultSingleCol = null
            return@LaunchedEffect
        }
        val prev = lastObservedVaultSingleCol
        lastObservedVaultSingleCol = useSingleColVault
        if (prev != null && prev != useSingleColVault) {
            // 若由切换语言触发，等待文本落位完成后以新语言弹出提示
            if (displayedLanguage != targetLanguage) {
                delay(380L)
            }
            val msg = AppLanguage.fromCode(targetLanguage).strings.vaultLayoutAdjustedToast
            viewModel.showAlert(msg, isBottom = false, severity = AlertSeverity.SUCCESS)
        }
    }

    LaunchedEffect(
        state.isEditorOpen,
        state.isAuthPassed,
        state.searchQuery,
        state.settings.totpSearchQuickExpandEnabled
    ) {
        if (
            state.isEditorOpen ||
            !state.isAuthPassed ||
            state.searchQuery.isNotEmpty() ||
            !state.settings.totpSearchQuickExpandEnabled
        ) {
            isQuickTotpExpanded = false
        }
    }

    SideEffect {
        LaClaveHaptics.enabled = state.settings.hapticEnabled
    }
    LaunchedEffect(state.hapticConfirmNonce) {
        if (state.hapticConfirmNonce > 0) LaClaveHaptics.confirm(view)
    }
    LaunchedEffect(state.hapticRejectNonce) {
        if (state.hapticRejectNonce > 0) LaClaveHaptics.reject(view)
    }
    LaunchedEffect(state.hapticTickNonce) {
        if (state.hapticTickNonce > 0) LaClaveHaptics.tick(view)
    }

    var isSearchDrawerHidden by remember { mutableStateOf(false) }
    LaunchedEffect(state.activeTab, state.searchQuery) {
        if (state.activeTab == MainTab.HOME && state.searchQuery.trim().isNotEmpty()) {
            isSearchDrawerHidden = true
        } else {
            delay(450L)
            isSearchDrawerHidden = false
        }
    }

    // 开屏开启生物识别时，若从密码面板侧滑退出则返回引导页后 1s 自动重新拉起生物验证
    var wasPinOpenOnSplash by remember { mutableStateOf(false) }
    LaunchedEffect(state.isAuthPassed, state.pinDialog.isOpen, state.settings.bioEnabled, state.isLockedOut) {
        if (state.isAuthPassed) {
            wasPinOpenOnSplash = false
            return@LaunchedEffect
        }
        if (state.pinDialog.isOpen) {
            wasPinOpenOnSplash = true
        } else if (wasPinOpenOnSplash && state.settings.bioEnabled && !state.isLockedOut) {
            wasPinOpenOnSplash = false
            delay(1000L)
            onRequestBiometric()
        } else {
            wasPinOpenOnSplash = false
        }
    }

    BackHandler(enabled = state.isAuthPassed || state.pinDialog.isOpen) {
        when {
            state.pinDialog.isOpen -> viewModel.closePinDialog()
            state.cryptoDialog.isOpen -> viewModel.closeCryptoDialog()
            state.totpExchangeDialog.isOpen -> {
                if (!state.totpExchangeDialog.isProcessing) viewModel.closeTotpExchangeDialog()
            }
            state.thirdPartyImportDialog.isOpen -> {
                if (!state.thirdPartyImportDialog.isProcessing) viewModel.closeThirdPartyImportDialog()
            }
            state.showOpenFormatExportDialog -> {
                if (!state.isOpenFormatExportProcessing) viewModel.closeOpenFormatExportDialog()
            }
            state.showAboutDialog -> viewModel.setShowAboutDialog(false)
            state.showAutofillGuideDialog -> viewModel.setShowAutofillGuideDialog(false)
            state.showTotpManagementDialog -> viewModel.setShowTotpManagementDialog(false)
            state.showPasskeyManagementDialog -> viewModel.setShowPasskeyManagementDialog(false)
            state.showAutofillBindingDialog -> viewModel.closeAutofillBindingDialog()
            state.showTotpConfigDrawer -> viewModel.closeTotpConfigDrawer()
            state.showPasswordGenDrawer -> viewModel.closePasswordGenDrawer()
            state.showPasskeyDetailDrawer -> viewModel.closePasskeyDetailDrawer()
            state.deleteConfirmNoteId != null -> viewModel.requestDeleteNote(null)
            state.showBioDisableConfirm -> viewModel.setShowBioDisableConfirm(false)
            state.quickMoveNoteId != null -> viewModel.openQuickMoveCategory(null)
            state.editingCategoryName != null -> viewModel.openEditCategory(null)
            state.showColorReassignConfirm -> viewModel.setShowColorReassignConfirm(false)
            state.isEditorOpen -> viewModel.closeEditor()
            state.expandedHomeCardId != null -> viewModel.toggleHomeCardExpand(state.expandedHomeCardId)
            state.activeTab == MainTab.HOME && isQuickTotpExpanded -> isQuickTotpExpanded = false
            state.activeTab == MainTab.HOME && state.searchQuery.isNotEmpty() -> viewModel.clearSearchImmediately()
            state.activeTab == MainTab.VAULT && state.selectedVaultCategory != null -> viewModel.selectVaultCategory(null)
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressMs <= 2000L) {
                    onExitApp()
                } else {
                    lastBackPressMs = now
                    viewModel.showAlert(currentStrings.toastSwipeAgainToExit, isBottom = true, severity = AlertSeverity.INFO)
                }
            }
        }
    }

    val rawNonConfigBlur = when {
        state.pinDialog.isOpen -> if (state.pinDialog.mode == PinModalMode.VERIFY_LAUNCH) 18.dp else 22.dp
        state.cryptoDialog.isOpen || state.totpExchangeDialog.isOpen ||
            state.thirdPartyImportDialog.isOpen ||
            state.showOpenFormatExportDialog ||
            state.showAboutDialog || state.showAutofillGuideDialog ||
            state.showTotpManagementDialog || state.showPasskeyManagementDialog ||
            state.deleteConfirmNoteId != null ||
            state.quickMoveNoteId != null || state.editingCategoryName != null ||
            state.showColorReassignConfirm || state.showBioDisableConfirm -> 8.dp
        else -> 0.dp
    }
    val nonConfigBlurRadius by animateDpAsState(
        targetValue = rawNonConfigBlur,
        animationSpec = tween(durationMillis = 280),
        label = "root_blur_radius"
    )
    val isAnyTopDrawerOpen = state.showAutofillBindingDialog ||
        state.showTotpConfigDrawer ||
        state.showPasswordGenDrawer ||
        state.showPasskeyDetailDrawer
    val solidBackdropAlpha by animateFloatAsState(
        targetValue = if (isAnyTopDrawerOpen) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isAnyTopDrawerOpen) 360 else 440,
            easing = FastOutSlowInEasing
        ),
        label = "config_solid_backdrop_alpha"
    )
    var topNavHeightPx by remember { mutableIntStateOf(0) }
    var baseSunkTopInRootPx by remember { mutableStateOf<Float?>(null) }
    var baseTotpSunkTopInRootPx by remember { mutableStateOf<Float?>(null) }
    var baseTotpAddedSunkTopInRootPx by remember { mutableStateOf<Float?>(null) }
    var liveAutofillBottomPx by remember { mutableStateOf<Float?>(null) }
    var liveTotpBottomPx by remember { mutableStateOf<Float?>(null) }
    var livePasswordGenBottomPx by remember { mutableStateOf<Float?>(null) }
    var livePasskeyBottomPx by remember { mutableStateOf<Float?>(null) }

    LaClaveTheme(
        isDark = isDark,
        fontSizeMode = state.settings.fontSizeMode
    ) {
        val density = LocalDensity.current
        // 按布局环境指纹持久化抽屉内部锚点，杜绝锁屏销毁重建后丢失测量坐标导致多下拉错位
        val layoutFingerprint = remember(
            density.density,
            state.settings.fontSizeMode,
            configuration.screenHeightDp,
            configuration.screenWidthDp
        ) {
            "${density.density}|${state.settings.fontSizeMode}|${configuration.screenHeightDp}x${configuration.screenWidthDp}"
        }
        var cachedTitleRowBottomPx by remember(layoutFingerprint) { mutableStateOf(0f) }
        var cachedPasswordRowBottomPx by remember(layoutFingerprint) { mutableStateOf(0f) }
        var cachedAccountRowBottomPx by remember(layoutFingerprint) { mutableStateOf(0f) }

        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalAppStrings provides currentStrings,
            LocalLangTextAlphaProvider provides { (1f - kotlin.math.abs(langTextMotion.value)).coerceIn(0f, 1f) },
            LocalLangTextOffsetYProvider provides { langTextMotion.value * 3.5f }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (nonConfigBlurRadius > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(nonConfigBlurRadius)
                        } else Modifier
                    )
            ) {
                if (!state.isMigrationReady) {
                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                } else if (!state.isAuthPassed) {
                    AuthSplashScreen(
                        isDark = isDark,
                        skipAnimation = state.isAutoLocked,
                        autoTriggerBiometric = !state.isAutoLocked && state.settings.bioEnabled && !state.isLockedOut,
                        disableTrigger = state.pinDialog.isOpen || state.isLockedOut,
                        onTriggerBiometric = {
                            if (state.settings.bioEnabled && !state.isLockedOut) onRequestBiometric()
                            else viewModel.openPinDialog(PinModalMode.VERIFY_LAUNCH)
                        },
                        onOpenPinKeypad = { viewModel.openPinDialog(PinModalMode.VERIFY_LAUNCH) }
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(2f)
                                .onGloballyPositioned { coords ->
                                    if (coords.size.height > 0) {
                                        topNavHeightPx = coords.size.height
                                    }
                                }
                        ) {
                            TopNavHeader(
                                activeTab = state.activeTab,
                                isDark = isDark,
                                onSelectTab = viewModel::selectTab,
                                onExitClick = onExitApp,
                                onSettingsClick = { viewModel.selectTab(MainTab.SETTINGS) }
                            )
                        }

                        val shouldPadIme = !state.isEditorOpen &&
                            !state.cryptoDialog.isOpen &&
                            !state.totpExchangeDialog.isOpen &&
                            !state.thirdPartyImportDialog.isOpen &&
                            !state.showOpenFormatExportDialog &&
                            !state.pinDialog.isOpen
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .then(
                                    if (shouldPadIme) {
                                        Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                                    } else Modifier
                                )
                        ) {
                            AnimatedContent(
                                targetState = state.activeTab,
                                transitionSpec = {
                                    (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.98f)) togetherWith
                                        fadeOut(tween(140))
                                },
                                label = "main_tabs"
                            ) { tab ->
                                when (tab) {
                                    MainTab.HOME -> HomeSearchScreen(
                                        notes = state.notes,
                                        importedTotps = state.importedTotps,
                                        passkeys = state.passkeys,
                                        searchQuery = state.searchQuery,
                                        debouncedQuery = state.debouncedQuery,
                                        expandedCardId = state.expandedHomeCardId,
                                        visiblePasswordIds = state.visiblePasswordIds,
                                        allowPasswordCopy = state.settings.allowPasswordCopy,
                                        isDark = isDark,
                                        totpQuickExpandEnabled = state.settings.totpSearchQuickExpandEnabled,
                                        totpQuickOrder = state.settings.totpQuickOrder,
                                        isQuickTotpExpanded = isQuickTotpExpanded,
                                        onQuickTotpExpandedChange = { isQuickTotpExpanded = it },
                                        onPersistTotpQuickOrder = viewModel::updateTotpQuickOrder,
                                        onQueryChange = viewModel::updateSearchQuery,
                                        onClearSearch = viewModel::clearSearchImmediately,
                                        onToggleExpand = viewModel::toggleHomeCardExpand,
                                        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
                                        onLongPressEdit = { id -> viewModel.openEditor(id) },
                                        onCopyAccount = { acc -> viewModel.copySensitive(context, acc, currentStrings.toastAccountCopied, markSensitive = false) },
                                        onCopyPassword = { pwd -> viewModel.copySensitive(context, pwd, currentStrings.toastPasswordCopied) },
                                        onCopyExtraLine = { line -> viewModel.copySensitive(context, line, currentStrings.toastExtraCopied) },
                                        onCopyTotp = { code, periodSeconds ->
                                            val ttlMs = if (periodSeconds <= 0) {
                                                SecureClipboardManager.CLIPBOARD_CLEAR_DELAY_MS
                                            } else {
                                                SecureClipboardManager.computeTotpRemainingTtlMs(periodSeconds)
                                            }
                                            viewModel.copySensitive(
                                                context = context,
                                                text = code,
                                                alertMessage = currentStrings.toastTotpCopied,
                                                markSensitive = false,
                                                ttlMs = ttlMs
                                            )
                                        },
                                        onIncrementHotp = viewModel::incrementHotpCounter
                                    )

                                    MainTab.VAULT -> VaultCategoryScreen(
                                        notes = state.notes,
                                        passkeys = state.passkeys,
                                        isDark = isDark,
                                        selectedCategory = state.selectedVaultCategory,
                                        expandedCardIds = state.expandedVaultCardIds,
                                        visiblePasswordIds = state.visiblePasswordIds,
                                        fastCatEditEnabled = state.settings.fastCatEditEnabled,
                                        allowPasswordCopy = state.settings.allowPasswordCopy,
                                        vaultSortMode = state.settings.vaultSortMode,
                                        onSelectCategory = viewModel::selectVaultCategory,
                                        onToggleCardExpand = viewModel::toggleVaultCardExpand,
                                        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
                                        onLongPressEditNote = { id -> viewModel.openEditor(id) },
                                        onLongPressEditCategory = viewModel::openEditCategory,
                                        onOpenQuickMove = viewModel::openQuickMoveCategory,
                                        onCopyPassword = { pwd -> viewModel.copySensitive(context, pwd, currentStrings.toastPasswordCopied) },
                                        onUpdateVaultSortMode = viewModel::updateVaultSortMode,
                                        onShowAlert = { msg -> viewModel.showAlert(msg, severity = AlertSeverity.INFO) }
                                    )

                                    MainTab.SETTINGS -> SettingsScreen(
                                        settings = state.settings,
                                        hasStoredPasskeys = state.passkeys.isNotEmpty(),
                                        onUpdateSettings = viewModel::updateSettings,
                                        onRequestReassignColors = { viewModel.setShowColorReassignConfirm(true) },
                                        onRequestDisableBio = { viewModel.setShowBioDisableConfirm(true) },
                                        onOpenExport = { viewModel.openCryptoDialog(CryptoDialogMode.EXPORT) },
                                        onOpenImport = {
                                            viewModel.scanLatestBackupOrPickFile(context, onRequestOpenImportFile)
                                        },
                                        onOpenOpenFormatExport = viewModel::openOpenFormatExportDialog,
                                        onOpenThirdPartyImport = viewModel::openThirdPartyImportDialog,
                                        onOpenSmartConvert = { viewModel.openCryptoDialog(CryptoDialogMode.SMART_CONVERT) },
                                        onOpenTotpExport = viewModel::openTotpExportDialog,
                                        onOpenTotpImport = viewModel::openTotpImportPicker,
                                        onOpenTotpManagement = { viewModel.setShowTotpManagementDialog(true) },
                                        onOpenPasskeyManagement = { viewModel.setShowPasskeyManagementDialog(true) },
                                        onRequestChangePinStandard = { len ->
                                            if (state.settings.pinLength != len) {
                                                viewModel.openPinDialog(PinModalMode.FORCE_CHANGE_OLD, targetLength = len)
                                            }
                                        },
                                        onRequestChangePin = { viewModel.openPinDialog(PinModalMode.CHANGE_OLD) },
                                        onOpenAbout = { viewModel.setShowAboutDialog(true) },
                                        onOpenAutofillGuide = { viewModel.setShowAutofillGuideDialog(true) },
                                        onBeforeExternalJump = { viewModel.autoLock.isSystemIntentActive = true },
                                        onCancelExternalJump = { viewModel.autoLock.isSystemIntentActive = false },
                                        onShowAlert = { msg, isBottom, severity -> viewModel.showAlert(msg, isBottom, severity = severity) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 配置抽屉打开时将底层平滑隐退为无 Blob 的纯色背景，确保双抽屉位于同一清晰视觉前景层
            if (state.isAuthPassed && solidBackdropAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(20f)
                        .background(MaterialTheme.colorScheme.background.copy(alpha = solidBackdropAlpha))
                )
            }

            if (state.isAuthPassed && state.activeTab != MainTab.SETTINGS && topNavHeightPx > 0) {
                val topInsetDp = with(density) { topNavHeightPx.toDp() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(30f)
                        .then(
                            if (nonConfigBlurRadius > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.blur(nonConfigBlurRadius)
                            } else Modifier
                        )
                        .padding(top = topInsetDp)
                ) {
                    val editingNote = state.editingNoteId?.let { id -> state.notes.find { it.id == id } }
                    val editingPasskeys = remember(state.editingNoteId, state.passkeys) {
                        val id = state.editingNoteId
                        if (id == null) emptyList() else state.passkeys.filter { it.entryId == id }
                    }
                    val editingHasRetainedUnlinkedPasskey = remember(
                        state.editingNoteId,
                        editingNote,
                        state.editorDraft?.title,
                        state.editorDraft?.account,
                        state.editorUris,
                        state.passkeys,
                        state.settings.unlinkedPasskeyHistory
                    ) {
                        val id = state.editingNoteId ?: return@remember false
                        val effectiveTitle = state.editorDraft?.title ?: editingNote?.title.orEmpty()
                        val effectiveAccount = state.editorDraft?.account ?: editingNote?.account.orEmpty()
                        hasRetainedOrRecommendedUnboundPasskey(
                            allPasskeys = state.passkeys,
                            currentEditingNoteId = id,
                            accountTitle = effectiveTitle,
                            accountName = effectiveAccount,
                            editorUris = state.editorUris,
                            unlinkedPasskeyHistory = state.settings.unlinkedPasskeyHistory
                        )
                    }
                    val savedPasswordGenConfig = remember(state.settings.passwordGenConfigRaw) {
                        PasswordGenConfig.decodeCompact(state.settings.passwordGenConfigRaw)
                    }
                    PassEditorDrawer(
                        isOpen = state.isEditorOpen,
                        isSearchDrawerHidden = isSearchDrawerHidden,
                        isDark = isDark,
                        editingNote = editingNote,
                        editorUris = state.editorUris,
                        editorTotpUri = state.editorTotpUri,
                        boundPasskeys = editingPasskeys,
                        hasRetainedUnlinkedPasskey = editingHasRetainedUnlinkedPasskey,
                        editorDraft = state.editorDraft,
                        isAutofillConfigOpen = state.showAutofillBindingDialog,
                        isTotpConfigOpen = state.showTotpConfigDrawer,
                        isPasswordGenOpen = state.showPasswordGenDrawer,
                        isPasskeyDetailOpen = state.showPasskeyDetailDrawer,
                        magneticTopDrawerBottomPx = liveAutofillBottomPx,
                        magneticTotpTopDrawerBottomPx = liveTotpBottomPx,
                        magneticPasswordGenTopDrawerBottomPx = livePasswordGenBottomPx,
                        magneticPasskeyTopDrawerBottomPx = livePasskeyBottomPx,
                        passwordGenConfig = savedPasswordGenConfig,
                        generatedPasswordNonce = state.generatedPasswordNonce,
                        allNotes = state.notes,
                        onOpenNew = { viewModel.openEditor(null) },
                        onDismiss = viewModel::closeEditor,
                        onSave = viewModel::saveNote,
                        onRequestDelete = { id -> viewModel.requestDeleteNote(id) },
                        onOpenAutofillBinding = viewModel::openAutofillBindingDialog,
                        onOpenTotpConfig = viewModel::openTotpConfigDrawer,
                        onOpenPasskeyDetail = viewModel::openPasskeyDetailDrawer,
                        onIncrementHotp = viewModel::incrementHotpCounter,
                        onOpenPasswordGenerator = viewModel::openPasswordGenDrawer,
                        onCopyGeneratedPassword = { pwd ->
                            viewModel.copySensitive(
                                context = context,
                                text = pwd,
                                alertMessage = currentStrings.toastPasswordCopiedShort,
                                markSensitive = true,
                                ttlMs = SecureClipboardManager.CLIPBOARD_CLEAR_DELAY_MS
                            )
                        },
                        onDraftChange = viewModel::updateEditorDraft,
                        initialTitleRowBottomInDrawerPx = cachedTitleRowBottomPx,
                        initialPasswordRowBottomInDrawerPx = cachedPasswordRowBottomPx,
                        initialAccountRowBottomInDrawerPx = cachedAccountRowBottomPx,
                        onTitleRowBottomMeasured = { cachedTitleRowBottomPx = it },
                        onPasswordRowBottomMeasured = { cachedPasswordRowBottomPx = it },
                        onAccountRowBottomMeasured = { cachedAccountRowBottomPx = it },
                        onBaseSunkTopMeasured = { baseSunkTopInRootPx = it },
                        onTotpSunkTopMeasured = { baseTotpSunkTopInRootPx = it },
                        onTotpAddedSunkTopMeasured = { baseTotpAddedSunkTopInRootPx = it },
                        onSensitivePasswordVisibleChanged = { visible ->
                            onSensitiveVisibilityChanged("editor_password", visible)
                        },
                        onShowAlert = { msg -> viewModel.showAlert(msg, severity = AlertSeverity.ERROR) }
                    )
                }
            }

            if (state.isAuthPassed) {
                AutofillConfigTopDrawer(
                    isOpen = state.showAutofillBindingDialog,
                    isDark = isDark,
                    accentHex = state.autofillBindingAccentHex,
                    accountTitle = state.editorDraft?.title.orEmpty(),
                    initialUris = state.autofillBindingDraftUris ?: state.editorUris,
                    baseSunkTopInRootPx = baseSunkTopInRootPx,
                    onWorkingUrisChange = viewModel::updateAutofillBindingDraftUris,
                    onDismiss = viewModel::closeAutofillBindingDialog,
                    onConfirm = viewModel::updateEditorUris,
                    onLiveBottomChanged = { liveAutofillBottomPx = it },
                    onShowAlert = { msg -> viewModel.showAlert(msg, isBottom = false, severity = AlertSeverity.ERROR) }
                )

                val boundTotpProjections = remember(state.notes) {
                    state.notes.mapNotNull { note ->
                        note.totpUri?.takeIf { it.isNotBlank() }?.let { uri ->
                            BoundTotpProjection(
                                noteId = note.id,
                                uri = uri,
                                fallbackIssuer = note.title,
                                fallbackAccount = note.account
                            )
                        }
                    }
                }
                TotpConfigTopDrawer(
                    isOpen = state.showTotpConfigDrawer,
                    isAuthPassed = state.isAuthPassed,
                    isDark = isDark,
                    accentHex = state.totpConfigAccentHex,
                    accountTitle = state.editorDraft?.title.orEmpty(),
                    accountName = state.editorDraft?.account.orEmpty(),
                    initialUri = if (state.hasTotpConfigDraft) state.totpConfigDraftUri else state.editorTotpUri,
                    initialPoolTotpId = if (state.hasTotpConfigDraft) state.totpConfigDraftPoolId else state.editorPoolTotpId,
                    importedTotps = state.importedTotps,
                    boundNotes = boundTotpProjections,
                    currentEditingNoteId = state.editingNoteId,
                    baseSunkTopInRootPx = baseTotpSunkTopInRootPx,
                    addedSunkTopInRootPx = baseTotpAddedSunkTopInRootPx,
                    onBeforeCameraPermission = { viewModel.autoLock.isSystemIntentActive = true },
                    onAfterCameraPermission = { viewModel.autoLock.isSystemIntentActive = false },
                    onWorkingTotpChange = viewModel::updateTotpConfigDraft,
                    onDismiss = viewModel::closeTotpConfigDrawer,
                    onConfirm = viewModel::confirmEditorTotp,
                    onLiveBottomChanged = { liveTotpBottomPx = it },
                    onSensitiveSecretVisibleChanged = { visible ->
                        onSensitiveVisibilityChanged("totp_secret_input", visible)
                    },
                    onShowAlert = { msg -> viewModel.showAlert(msg, isBottom = false, severity = AlertSeverity.ERROR) }
                )

                val savedPwdGenCfg = remember(state.settings.passwordGenConfigRaw) {
                    PasswordGenConfig.decodeCompact(state.settings.passwordGenConfigRaw)
                }
                PasswordGeneratorTopDrawer(
                    isOpen = state.showPasswordGenDrawer,
                    isDark = isDark,
                    accentHex = state.passwordGenAccentHex,
                    savedConfig = savedPwdGenCfg,
                    baseSunkTopInRootPx = baseTotpSunkTopInRootPx,
                    onSaveConfig = viewModel::savePasswordGenConfigSuspending,
                    onCopyPassword = { pwd ->
                        viewModel.copySensitive(context, pwd, currentStrings.toastPasswordCopiedShort, markSensitive = true)
                    },
                    onDismiss = viewModel::closePasswordGenDrawer,
                    onUsePassword = viewModel::applyGeneratedPasswordToEditor,
                    onLiveBottomChanged = { livePasswordGenBottomPx = it },
                    onSensitivePasswordVisibleChanged = { visible ->
                        onSensitiveVisibilityChanged("password_gen_drawer", visible)
                    },
                    onShowAlert = { msg -> viewModel.showAlert(msg, isBottom = false, severity = AlertSeverity.ERROR) }
                )

                val editingPasskeysForDrawer = remember(state.editingNoteId, state.passkeys) {
                    val id = state.editingNoteId
                    if (id == null) emptyList() else state.passkeys.filter { it.entryId == id }
                }
                PasskeyDetailTopDrawer(
                    isOpen = state.showPasskeyDetailDrawer,
                    isDark = isDark,
                    accentHex = state.passkeyDetailAccentHex,
                    currentEditingNoteId = state.editingNoteId,
                    accountTitle = state.editorDraft?.title.orEmpty(),
                    accountName = state.editorDraft?.account.orEmpty(),
                    editorUris = state.editorUris,
                    boundPasskeys = editingPasskeysForDrawer,
                    allPasskeys = state.passkeys,
                    unlinkedPasskeyHistory = state.settings.unlinkedPasskeyHistory,
                    baseSunkTopInRootPx = baseTotpSunkTopInRootPx,
                    addedSunkTopInRootPx = baseTotpAddedSunkTopInRootPx,
                    onLinkPasskey = viewModel::linkPasskey,
                    onUnlinkPasskey = viewModel::unlinkPasskey,
                    onDeletePasskey = viewModel::deletePasskey,
                    onDismiss = viewModel::closePasskeyDetailDrawer,
                    onLiveBottomChanged = { livePasskeyBottomPx = it }
                )

                val paletteMode = state.settings.settingsPaletteMode
                val quickEditAccent = resolveSettingsGroupColors(SettingsGroupId.QUICK_EDIT, paletteMode, isDark).accent
                val autofillAccent = resolveSettingsGroupColors(SettingsGroupId.AUTOFILL, paletteMode, isDark).accent
                val totpAccent = resolveSettingsGroupColors(SettingsGroupId.TOTP, paletteMode, isDark).accent
                val dataMgmtAccent = resolveSettingsGroupColors(SettingsGroupId.DATA_MANAGEMENT, paletteMode, isDark).accent

                Box(modifier = Modifier.fillMaxSize().zIndex(60f)) {
                CryptoBackupDialogs(
                    state = state.cryptoDialog,
                    isDark = isDark,
                    showPasskeyOption = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                        state.passkeys.isNotEmpty(),
                    groupAccent = dataMgmtAccent,
                    onDismiss = viewModel::closeCryptoDialog,
                    onExportConfirm = { pwd, options ->
                        viewModel.exportBackupToDocuments(context, pwd, options, onRequestCreateExportFile)
                    },
                    onImportConfirm = viewModel::executeImportBackup,
                    onSmartImportUseDiscovered = { viewModel.loadDiscoveredBackupAndPromptPassword(context) },
                    onSmartImportManualPick = {
                        viewModel.closeCryptoDialog()
                        onRequestOpenImportFile()
                    },
                    onSmartConvertParse = viewModel::parseSmartConvert,
                    onSmartConvertBack = { viewModel.openCryptoDialog(CryptoDialogMode.SMART_CONVERT) },
                    onSmartConvertCommit = viewModel::confirmSmartConvertAppend,
                    onSensitivePasswordVisibleChanged = { visible ->
                        onSensitiveVisibilityChanged("crypto_backup_pwd", visible)
                    },
                    onShowAlert = { msg -> viewModel.showAlert(msg, severity = AlertSeverity.ERROR) }
                )

                TotpExchangeDialogs(
                    state = state.totpExchangeDialog,
                    isDark = isDark,
                    isAuthPassed = state.isAuthPassed,
                    groupAccent = totpAccent,
                    onDismiss = viewModel::closeTotpExchangeDialog,
                    onExportConfirm = { isEncrypted, pwd ->
                        viewModel.exportTotpToDocuments(context, isEncrypted, pwd) { suggestedName ->
                            onRequestCreateTotpExportFile(suggestedName, isEncrypted)
                        }
                    },
                    onPickFileForSource = { source ->
                        if (source == com.jc.laclave.core.totp.TotpImportSource.GOOGLE_AUTH) {
                            viewModel.openTotpGoogleQrImport()
                        } else {
                            viewModel.selectTotpImportSource(source)
                            onRequestOpenTotpImportFile(source)
                        }
                    },
                    onPickGoogleQrImage = {
                        viewModel.selectTotpImportSource(com.jc.laclave.core.totp.TotpImportSource.GOOGLE_AUTH)
                        onRequestOpenTotpImportFile(com.jc.laclave.core.totp.TotpImportSource.GOOGLE_AUTH)
                    },
                    onGoogleQrScanned = viewModel::handleGoogleQrScannedText,
                    onBeforeCameraPermission = { viewModel.autoLock.isSystemIntentActive = true },
                    onAfterCameraPermission = { viewModel.autoLock.isSystemIntentActive = false },
                    onOpenPasteImport = viewModel::openTotpImportPaste,
                    onBackToPicker = viewModel::openTotpImportPicker,
                    onPasteImportConfirm = viewModel::handleTotpImportText,
                    onSubmitImportPassword = viewModel::submitTotpImportPassword,
                    onSensitivePasswordVisibleChanged = { visible ->
                        onSensitiveVisibilityChanged("totp_exchange_pwd", visible)
                    },
                    onShowAlert = { msg -> viewModel.showAlert(msg, severity = AlertSeverity.ERROR) }
                )

                ThirdPartyImportDialog(
                    state = state.thirdPartyImportDialog,
                    isDark = isDark,
                    groupAccent = dataMgmtAccent,
                    onDismiss = viewModel::closeThirdPartyImportDialog,
                    onPickFileForSource = { source ->
                        viewModel.selectThirdPartyImportSource(source)
                        onRequestOpenThirdPartyImportFile(source)
                    },
                    onBackToPicker = viewModel::backToThirdPartySourcePicker,
                    onConfirmImport = viewModel::confirmThirdPartyImport,
                    onPreviewVisibleChanged = { visible ->
                        onSensitiveVisibilityChanged("third_party_import_preview", visible)
                    }
                )

                OpenFormatExportDialog(
                    isOpen = state.showOpenFormatExportDialog,
                    isProcessing = state.isOpenFormatExportProcessing,
                    exportableCount = state.notes.size,
                    isDark = isDark,
                    onDismiss = viewModel::closeOpenFormatExportDialog,
                    onConfirmProceed = { format ->
                        viewModel.requestOpenFormatExportAuth(
                            format = format,
                            onRequestBiometricReauth = onRequestOpenExportBiometric
                        )
                    }
                )

                AboutDialog(
                    isOpen = state.showAboutDialog,
                    isDark = isDark,
                    appVersion = appVersion,
                    onShowAlert = { msg -> viewModel.showAlert(msg, isBottom = false, severity = AlertSeverity.INFO) },
                    onBeforeExternalJump = { viewModel.autoLock.isSystemIntentActive = true },
                    onDismiss = { viewModel.setShowAboutDialog(false) }
                )

                AutofillGuideDialog(
                    isOpen = state.showAutofillGuideDialog,
                    isDark = isDark,
                    groupAccent = autofillAccent,
                    onDismiss = { viewModel.setShowAutofillGuideDialog(false) }
                )

                TotpManagementDialog(
                    isOpen = state.showTotpManagementDialog,
                    isDark = isDark,
                    notes = state.notes,
                    importedTotps = state.importedTotps,
                    groupAccent = totpAccent,
                    onDeleteOne = viewModel::deleteManagedTotp,
                    onClearAll = viewModel::clearAllManagedTotps,
                    onDismiss = { viewModel.setShowTotpManagementDialog(false) }
                )

                PasskeyManagementDialog(
                    isOpen = state.showPasskeyManagementDialog,
                    isDark = isDark,
                    passkeys = state.passkeys,
                    notes = state.notes,
                    groupAccent = autofillAccent,
                    onUnlinkOne = viewModel::unlinkPasskey,
                    onDeleteOne = viewModel::deletePasskey,
                    onClearAll = viewModel::clearAllPasskeys,
                    onDismiss = { viewModel.setShowPasskeyManagementDialog(false) }
                )

                VaultCategoryDialogs(
                    notes = state.notes,
                    isDark = isDark,
                    quickMoveNoteId = state.quickMoveNoteId,
                    editingCategoryName = state.editingCategoryName,
                    onDismissEditCategory = { viewModel.openEditCategory(null) },
                    onSaveCategoryEdit = viewModel::saveCategoryEdit,
                    onDismissQuickMove = { viewModel.openQuickMoveCategory(null) },
                    onConfirmQuickMove = viewModel::moveNoteToCategory,
                    onShowAlert = { msg -> viewModel.showAlert(msg, severity = AlertSeverity.ERROR) }
                )

                LaClaveConfirmDialog(
                    isDark = isDark,
                    visible = state.deleteConfirmNoteId != null,
                    title = currentStrings.confirmDeleteNoteTitle,
                    message = currentStrings.confirmDeleteNoteMessage,
                    confirmText = currentStrings.confirmDeleteNoteAction,
                    confirmColor = adaptAccentColor(Color(0xFFA10022), isDark),
                    onDismiss = { viewModel.requestDeleteNote(null) },
                    onConfirm = viewModel::confirmDeleteNote
                )

                LaClaveConfirmDialog(
                    isDark = isDark,
                    visible = state.showColorReassignConfirm,
                    title = currentStrings.confirmReassignColorsTitle,
                    message = currentStrings.confirmReassignColorsMessage,
                    confirmText = currentStrings.confirmReassignColorsAction,
                    confirmColor = quickEditAccent,
                    onDismiss = { viewModel.setShowColorReassignConfirm(false) },
                    onConfirm = {
                        viewModel.setShowColorReassignConfirm(false)
                        viewModel.reassignCategoryColors()
                    }
                )

                var latchedDefaultPin by remember { mutableStateOf(state.isDefaultPin) }
                if (state.showBioDisableConfirm) {
                    latchedDefaultPin = state.isDefaultPin
                }
                LaClaveConfirmDialog(
                    isDark = isDark,
                    visible = state.showBioDisableConfirm,
                    icon = Icons.Rounded.Fingerprint,
                    iconTint = adaptAccentColor(Color(0xFFFF3B30), isDark),
                    title = currentStrings.confirmDisableBioTitle,
                    message = currentStrings.confirmDisableBioMessage,
                    confirmText = currentStrings.confirmDisableBioAction,
                    confirmColor = adaptAccentColor(Color(0xFFFF3B30), isDark),
                    onDismiss = { viewModel.setShowBioDisableConfirm(false) },
                    onConfirm = viewModel::confirmDisableBiometric,
                    extraContent = if (if (state.showBioDisableConfirm) state.isDefaultPin else latchedDefaultPin) {
                        {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = currentStrings.pinDefaultHint,
                                fontSize = LocalLaClaveDimens.current.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = adaptAccentColor(Color(0xFFFF9500), isDark),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else null
                )
                }
            }

            PinKeypadSheet(
                state = state.pinDialog,
                isDark = isDark,
                pinLength = state.settings.pinLength,
                shuffleEnabled = state.settings.shuffleKeypadEnabled,
                isLockedOut = state.isLockedOut,
                remainingSeconds = state.lockoutRemainingSeconds,
                showDefaultPinHint = state.showDefaultPinHint,
                onDismiss = viewModel::closePinDialog,
                onExitApp = onExitApp,
                onPinComplete = viewModel::submitPinInput
            )

            FloatingAlertBanner(alert = state.alertBanner)
            }
        }
    }
}
