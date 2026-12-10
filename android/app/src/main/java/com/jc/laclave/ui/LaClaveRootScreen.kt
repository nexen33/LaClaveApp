package com.jc.laclave.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jc.laclave.ui.auth.AuthSplashScreen
import com.jc.laclave.ui.auth.PinKeypadSheet
import com.jc.laclave.ui.components.FloatingAlertBanner
import com.jc.laclave.ui.components.LaClaveConfirmDialog
import com.jc.laclave.ui.components.TopNavHeader
import com.jc.laclave.ui.editor.AutofillConfigTopDrawer
import com.jc.laclave.ui.editor.PassEditorDrawer
import com.jc.laclave.ui.home.HomeSearchScreen
import com.jc.laclave.ui.settings.AboutDialog
import com.jc.laclave.ui.settings.AutofillGuideDialog
import com.jc.laclave.ui.settings.CryptoBackupDialogs
import com.jc.laclave.ui.settings.SettingsScreen
import com.jc.laclave.ui.state.CryptoDialogMode
import com.jc.laclave.ui.state.LaClaveUiState
import com.jc.laclave.ui.state.LaClaveViewModel
import com.jc.laclave.ui.state.MainTab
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
    onRequestCreateExportFile: (String) -> Unit,
    onRequestOpenImportFile: () -> Unit,
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val isDark = state.settings.themeMode == "dark"
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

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
            state.showAboutDialog -> viewModel.setShowAboutDialog(false)
            state.showAutofillGuideDialog -> viewModel.setShowAutofillGuideDialog(false)
            state.showAutofillBindingDialog -> viewModel.closeAutofillBindingDialog()
            state.deleteConfirmNoteId != null -> viewModel.requestDeleteNote(null)
            state.showBioDisableConfirm -> viewModel.setShowBioDisableConfirm(false)
            state.quickMoveNoteId != null -> viewModel.openQuickMoveCategory(null)
            state.editingCategoryName != null -> viewModel.openEditCategory(null)
            state.showColorReassignConfirm -> viewModel.setShowColorReassignConfirm(false)
            state.isEditorOpen -> viewModel.closeEditor()
            state.expandedHomeCardId != null -> viewModel.toggleHomeCardExpand(state.expandedHomeCardId)
            state.activeTab == MainTab.HOME && state.searchQuery.isNotEmpty() -> viewModel.clearSearchImmediately()
            state.activeTab == MainTab.VAULT && state.selectedVaultCategory != null -> viewModel.selectVaultCategory(null)
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressMs <= 2000L) {
                    onExitApp()
                } else {
                    lastBackPressMs = now
                    viewModel.showAlert("再划一次退出 App", isBottom = true)
                }
            }
        }
    }

    val rawNonConfigBlur = when {
        state.pinDialog.isOpen -> if (state.pinDialog.mode == PinModalMode.VERIFY_LAUNCH) 18.dp else 22.dp
        state.cryptoDialog.isOpen || state.showAboutDialog || state.showAutofillGuideDialog ||
            state.deleteConfirmNoteId != null || state.quickMoveNoteId != null ||
            state.editingCategoryName != null || state.showColorReassignConfirm ||
            state.showBioDisableConfirm -> 8.dp
        else -> 0.dp
    }
    val nonConfigBlurRadius by animateDpAsState(
        targetValue = rawNonConfigBlur,
        animationSpec = tween(durationMillis = 280),
        label = "root_blur_radius"
    )
    val solidBackdropAlpha by animateFloatAsState(
        targetValue = if (state.showAutofillBindingDialog) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (state.showAutofillBindingDialog) 360 else 440,
            easing = FastOutSlowInEasing
        ),
        label = "config_solid_backdrop_alpha"
    )
    var topNavHeightPx by remember { mutableIntStateOf(0) }
    var baseSunkTopInRootPx by remember { mutableStateOf<Float?>(null) }
    var liveTopDrawerBottomPx by remember { mutableStateOf<Float?>(null) }

    LaClaveTheme(
        isDark = isDark,
        fontSizeMode = state.settings.fontSizeMode
    ) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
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

                        val shouldPadIme = !state.isEditorOpen && !state.cryptoDialog.isOpen && !state.pinDialog.isOpen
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
                                        searchQuery = state.searchQuery,
                                        debouncedQuery = state.debouncedQuery,
                                        expandedCardId = state.expandedHomeCardId,
                                        visiblePasswordIds = state.visiblePasswordIds,
                                        allowPasswordCopy = state.settings.allowPasswordCopy,
                                        isDark = isDark,
                                        onQueryChange = viewModel::updateSearchQuery,
                                        onClearSearch = viewModel::clearSearchImmediately,
                                        onToggleExpand = viewModel::toggleHomeCardExpand,
                                        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
                                        onLongPressEdit = { id -> viewModel.openEditor(id) },
                                        onCopyAccount = { acc -> viewModel.copySensitive(context, acc, "账号已复制", markSensitive = false) },
                                        onCopyPassword = { pwd -> viewModel.copySensitive(context, pwd, "密码复制成功") },
                                        onCopyExtraLine = { line -> viewModel.copySensitive(context, line, "附加信息已复制") }
                                    )

                                    MainTab.VAULT -> VaultCategoryScreen(
                                        notes = state.notes,
                                        isDark = isDark,
                                        selectedCategory = state.selectedVaultCategory,
                                        expandedCardIds = state.expandedVaultCardIds,
                                        visiblePasswordIds = state.visiblePasswordIds,
                                        fastCatEditEnabled = state.settings.fastCatEditEnabled,
                                        allowPasswordCopy = state.settings.allowPasswordCopy,
                                        onSelectCategory = viewModel::selectVaultCategory,
                                        onToggleCardExpand = viewModel::toggleVaultCardExpand,
                                        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
                                        onLongPressEditNote = { id -> viewModel.openEditor(id) },
                                        onLongPressEditCategory = viewModel::openEditCategory,
                                        onOpenQuickMove = viewModel::openQuickMoveCategory,
                                        onCopyPassword = { pwd -> viewModel.copySensitive(context, pwd, "密码复制成功") },
                                        onShowAlert = { msg -> viewModel.showAlert(msg) }
                                    )

                                    MainTab.SETTINGS -> SettingsScreen(
                                        settings = state.settings,
                                        onUpdateSettings = viewModel::updateSettings,
                                        onRequestReassignColors = { viewModel.setShowColorReassignConfirm(true) },
                                        onRequestDisableBio = { viewModel.setShowBioDisableConfirm(true) },
                                        onOpenExport = { viewModel.openCryptoDialog(CryptoDialogMode.EXPORT) },
                                        onOpenImport = {
                                            viewModel.scanLatestBackupOrPickFile(context, onRequestOpenImportFile)
                                        },
                                        onOpenSmartConvert = { viewModel.openCryptoDialog(CryptoDialogMode.SMART_CONVERT) },
                                        onRequestChangePinStandard = { len ->
                                            if (state.settings.pinLength != len) {
                                                viewModel.openPinDialog(PinModalMode.FORCE_CHANGE_OLD, targetLength = len)
                                            }
                                        },
                                        onRequestChangePin = { viewModel.openPinDialog(PinModalMode.CHANGE_OLD) },
                                        onOpenAbout = { viewModel.setShowAboutDialog(true) },
                                        onOpenAutofillGuide = { viewModel.setShowAutofillGuideDialog(true) },
                                        onBeforeExternalJump = { viewModel.autoLock.isSystemIntentActive = true },
                                        onShowAlert = { msg, isBottom -> viewModel.showAlert(msg, isBottom) }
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
                        .padding(top = topInsetDp)
                        .then(
                            if (nonConfigBlurRadius > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.blur(nonConfigBlurRadius)
                            } else Modifier
                        )
                ) {
                    val editingNote = state.editingNoteId?.let { id -> state.notes.find { it.id == id } }
                    PassEditorDrawer(
                        isOpen = state.isEditorOpen,
                        isSearchDrawerHidden = isSearchDrawerHidden,
                        isDark = isDark,
                        editingNote = editingNote,
                        editorUris = state.editorUris,
                        editorDraft = state.editorDraft,
                        isAutofillConfigOpen = state.showAutofillBindingDialog,
                        magneticTopDrawerBottomPx = liveTopDrawerBottomPx,
                        allNotes = state.notes,
                        onOpenNew = { viewModel.openEditor(null) },
                        onDismiss = viewModel::closeEditor,
                        onSave = viewModel::saveNote,
                        onRequestDelete = { id -> viewModel.requestDeleteNote(id) },
                        onOpenAutofillBinding = viewModel::openAutofillBindingDialog,
                        onDraftChange = viewModel::updateEditorDraft,
                        onBaseSunkTopMeasured = { baseSunkTopInRootPx = it },
                        onShowAlert = { msg -> viewModel.showAlert(msg) }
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
                    onLiveBottomChanged = { liveTopDrawerBottomPx = it },
                    onShowAlert = { msg -> viewModel.showAlert(msg, isBottom = false) }
                )

                Box(modifier = Modifier.fillMaxSize().zIndex(60f)) {
                CryptoBackupDialogs(
                    state = state.cryptoDialog,
                    isDark = isDark,
                    onDismiss = viewModel::closeCryptoDialog,
                    onExportConfirm = { pwd -> viewModel.exportBackupToDocuments(context, pwd, onRequestCreateExportFile) },
                    onImportConfirm = viewModel::executeImportBackup,
                    onSmartImportUseDiscovered = { viewModel.loadDiscoveredBackupAndPromptPassword(context) },
                    onSmartImportManualPick = {
                        viewModel.closeCryptoDialog()
                        onRequestOpenImportFile()
                    },
                    onSmartConvertParse = viewModel::parseSmartConvert,
                    onSmartConvertBack = { viewModel.openCryptoDialog(CryptoDialogMode.SMART_CONVERT) },
                    onSmartConvertCommit = viewModel::confirmSmartConvertAppend,
                    onShowAlert = { msg -> viewModel.showAlert(msg) }
                )

                AboutDialog(
                    isOpen = state.showAboutDialog,
                    isDark = isDark,
                    appVersion = appVersion,
                    onShowAlert = { msg -> viewModel.showAlert(msg, isBottom = false) },
                    onBeforeExternalJump = { viewModel.autoLock.isSystemIntentActive = true },
                    onDismiss = { viewModel.setShowAboutDialog(false) }
                )

                AutofillGuideDialog(
                    isOpen = state.showAutofillGuideDialog,
                    isDark = isDark,
                    onDismiss = { viewModel.setShowAutofillGuideDialog(false) }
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
                    onShowAlert = { msg -> viewModel.showAlert(msg) }
                )

                LaClaveConfirmDialog(
                    isDark = isDark,
                    visible = state.deleteConfirmNoteId != null,
                    title = "确认删除此账号？",
                    message = "此操作不可逆，删除后数据将无法找回。",
                    confirmText = "确认删除",
                    confirmColor = adaptAccentColor(Color(0xFFA10022), isDark),
                    onDismiss = { viewModel.requestDeleteNote(null) },
                    onConfirm = viewModel::confirmDeleteNote
                )

                LaClaveConfirmDialog(
                    isDark = isDark,
                    visible = state.showColorReassignConfirm,
                    title = "确认需要重分配颜色？",
                    message = "将为仓库中已有分类重新分配随机色彩\n该操作后立即生效记忆！",
                    confirmText = "确认执行",
                    confirmColor = adaptAccentColor(Color(0xFF4DB6AC), isDark),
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
                    title = "确认关闭生物识别？",
                    message = "关闭后进入 App 仅可输入数字密码\n请确保您已牢记当前密码！",
                    confirmText = "确认关闭",
                    confirmColor = adaptAccentColor(Color(0xFFFF3B30), isDark),
                    onDismiss = { viewModel.setShowBioDisableConfirm(false) },
                    onConfirm = viewModel::confirmDisableBiometric,
                    extraContent = if (if (state.showBioDisableConfirm) state.isDefaultPin else latchedDefaultPin) {
                        {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "⚠️ 当前仍为默认密码(1234)\n强烈建议更改！",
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
