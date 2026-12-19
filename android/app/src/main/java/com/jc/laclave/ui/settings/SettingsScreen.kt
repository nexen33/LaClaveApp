package com.jc.laclave.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AssignmentReturned
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jc.laclave.core.security.BiometricAuthHelper
import com.jc.laclave.core.security.BiometricHardwareType
import com.jc.laclave.data.prefs.AppSettings
import com.jc.laclave.ui.auth.FaceIdIcon
import com.jc.laclave.ui.components.AutoCopyIcon
import com.jc.laclave.ui.components.GitHubMarkIcon
import com.jc.laclave.ui.components.LaClaveConfirmDialog
import com.jc.laclave.ui.components.LaClaveSegmentedControl
import com.jc.laclave.ui.components.LaClaveSwitch
import com.jc.laclave.ui.components.OpenFormatExportIcon
import com.jc.laclave.ui.components.SettingsPaletteIcon
import com.jc.laclave.ui.components.ThirdPartyImportIcon
import com.jc.laclave.ui.components.TotpBadgeIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.AppLanguage
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.i18n.langTextFade
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.PacificoFontFamily
import com.jc.laclave.ui.theme.adaptAccentColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SETTINGS_OFFICIAL_RELEASES_URL = "https://github.com/nexen33/LaClaveApp/releases"

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRequestReassignColors: () -> Unit,
    onRequestDisableBio: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenOpenFormatExport: () -> Unit = {},
    onOpenThirdPartyImport: () -> Unit = {},
    onOpenSmartConvert: () -> Unit,
    onOpenTotpExport: () -> Unit = {},
    onOpenTotpImport: () -> Unit = {},
    onOpenTotpManagement: () -> Unit = {},
    onRequestChangePinStandard: (Int) -> Unit,
    onRequestChangePin: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenAutofillGuide: () -> Unit = {},
    onBeforeExternalJump: () -> Unit,
    onShowAlert: (String, Boolean, AlertSeverity) -> Unit
) {
    val isDark = settings.themeMode == "dark"
    val dimens = LocalLaClaveDimens.current
    val context = LocalContext.current
    val s = LocalAppStrings.current
    val bioHardware = remember(context) { BiometricAuthHelper.resolveHardwareType(context) }
    val hasBioHardware = bioHardware != BiometricHardwareType.NONE
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val neutralIconColor = settingsNeutralIconColor(isDark)
    val paletteMode = settings.settingsPaletteMode

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 25.dp, end = 25.dp, top = 15.dp)
    ) {
        ExemptLargeOnlyFontScale {
            val exemptDimens = LocalLaClaveDimens.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 20.dp)
            ) {
                Text(
                    text = "La Clave",
                    fontFamily = PacificoFontFamily,
                    fontSize = exemptDimens.text3xl,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(end = 10.dp)
                )
                Text(
                    text = s.settingsHeaderSuffix,
                    fontSize = exemptDimens.text3xl,
                    fontWeight = LaClaveBoldWeight,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    modifier = Modifier.langTextFade()
                )
            }
        }

        SettingsGroup(title = s.settingsGroupGlobalPrefs, groupId = SettingsGroupId.GLOBAL_PREFS, paletteMode = paletteMode, isDark = isDark) {
            val groupAccent = LocalSettingsGroupColors.current.accent
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TextFields,
                        contentDescription = null,
                        tint = neutralIconColor,
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Text(
                        text = s.settingsFontSize,
                        fontSize = dimens.textBase,
                        fontWeight = LaClaveBoldWeight,
                        maxLines = 1,
                        modifier = Modifier.langTextFade()
                    )
                }
                ExemptLargeOnlyFontScale {
                    val exemptDimens = LocalLaClaveDimens.current
                    val keys = listOf("small", "standard", "large")
                    LaClaveSegmentedControl(
                        options = listOf(s.settingsFontSmall, s.settingsFontStandard, s.settingsFontLarge),
                        selectedIndex = keys.indexOf(settings.fontSizeMode).let { if (it >= 0) it else 1 },
                        activeTextColor = groupAccent,
                        isDark = isDark,
                        onSelect = { idx -> onUpdateSettings { it.copy(fontSizeMode = keys[idx]) } },
                        modifier = Modifier.width(175.dp),
                        height = 33.dp,
                        cornerRadius = 10.dp,
                        innerPadding = 3.dp,
                        fontSize = exemptDimens.textSm,
                        preAdaptedColor = true
                    )
                }
            }
            SettingsDivider(isDark)
            // 语言选择下拉行：与上下滑块同高同质感，复用纯垂直 Popup 展开/收起动效
            LanguageDropdownRow(
                title = s.settingsLanguage,
                currentLanguageCode = settings.appLanguage,
                neutralIconColor = neutralIconColor,
                groupAccent = groupAccent,
                isDark = isDark,
                onSelectLanguage = { lang ->
                    if (lang.code != settings.appLanguage) {
                        onUpdateSettings { it.copy(appLanguage = lang.code) }
                    }
                }
            )
            SettingsDivider(isDark)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                ) {
                    Icon(
                        imageVector = SettingsPaletteIcon,
                        contentDescription = null,
                        tint = neutralIconColor,
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Text(
                        text = s.settingsPalette,
                        fontSize = dimens.textBase,
                        fontWeight = LaClaveBoldWeight,
                        maxLines = 1,
                        modifier = Modifier.langTextFade()
                    )
                }
                ExemptLargeOnlyFontScale {
                    val exemptDimens = LocalLaClaveDimens.current
                    val modes = listOf("classic", "soft")
                    LaClaveSegmentedControl(
                        options = listOf(s.settingsPaletteClassic, s.settingsPaletteSoft),
                        selectedIndex = if (paletteMode == "soft") 1 else 0,
                        activeTextColor = groupAccent,
                        isDark = isDark,
                        onSelect = { idx -> onUpdateSettings { it.copy(settingsPaletteMode = modes[idx]) } },
                        modifier = Modifier.width(116.dp),
                        height = 33.dp,
                        cornerRadius = 10.dp,
                        innerPadding = 3.dp,
                        fontSize = exemptDimens.textSm,
                        preAdaptedColor = true
                    )
                }
            }
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = if (isDark) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                title = s.settingsDarkMode,
                checked = isDark,
                isDark = isDark,
                verticalPadding = 18.dp,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(themeMode = if (checked) "dark" else "light") }
                }
            )
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = Icons.Rounded.Vibration,
                title = s.settingsHaptics,
                checked = settings.hapticEnabled,
                isDark = isDark,
                verticalPadding = 18.dp,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(hapticEnabled = enabled) }
                }
            )
        }

        Spacer(Modifier.height(20.dp))

        SettingsGroup(title = s.settingsGroupQuickEdit, groupId = SettingsGroupId.QUICK_EDIT, paletteMode = paletteMode, isDark = isDark) {
            val groupAccent = LocalSettingsGroupColors.current.accent
            SettingSwitchRow(
                icon = Icons.Rounded.Bolt,
                title = s.settingsFastCatEdit,
                subtitle = s.settingsFastCatEditSub,
                checked = settings.fastCatEditEnabled,
                isDark = isDark,
                onCheckedChange = { v -> onUpdateSettings { it.copy(fastCatEditEnabled = v) } }
            )
            SettingsDivider(isDark)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = neutralIconColor,
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Column(modifier = Modifier.langTextFade()) {
                        Text(s.settingsReassignColors, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                        Text(s.settingsReassignColorsSub, fontSize = dimens.textXs, color = mutedColor)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7))
                        .jellyClickable { onRequestReassignColors() }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = s.execute,
                        fontSize = dimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = groupAccent,
                        modifier = Modifier.langTextFade()
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        val autofillManager = remember(context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(AutofillManager::class.java)
            } else null
        }
        var isAutofillServiceEnabled by remember {
            mutableStateOf(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching { autofillManager?.hasEnabledAutofillServices() == true }.getOrDefault(false)
                } else false
            )
        }
        val serviceRequiredHint = { onShowAlert(s.settingsAutofillEnableFirstToast, false, AlertSeverity.INFO) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val lifecycleOwner = LocalLifecycleOwner.current
            var pendingDisableVerification by remember { mutableStateOf(false) }
            DisposableEffect(lifecycleOwner, autofillManager) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        val actual = runCatching {
                            autofillManager?.hasEnabledAutofillServices() == true
                        }.getOrDefault(false)
                        isAutofillServiceEnabled = actual
                        if (pendingDisableVerification) {
                            pendingDisableVerification = false
                            if (actual) {
                                onShowAlert(s.settingsAutofillDisableFailToast, false, AlertSeverity.ERROR)
                            }
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val supportsInline = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

            SettingsGroup(
                title = s.settingsGroupAutofill,
                groupId = SettingsGroupId.AUTOFILL,
                paletteMode = paletteMode,
                isDark = isDark,
                headerTrailing = {
                    val headerTint = LocalSettingsGroupColors.current.headerTitle
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = s.cdAutofillGuide,
                        tint = headerTint,
                        modifier = Modifier
                            .size(18.dp)
                            .jellyClickable(onClick = onOpenAutofillGuide)
                    )
                }
            ) {
                val groupAccent = LocalSettingsGroupColors.current.accent
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Password,
                            contentDescription = null,
                            tint = neutralIconColor,
                            modifier = Modifier.size(dimens.iconBase)
                        )
                        Spacer(Modifier.width(15.dp))
                        Column(modifier = Modifier.langTextFade()) {
                            Text(s.settingsAutofillService, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                            AnimatedContent(
                                targetState = isAutofillServiceEnabled,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                                label = "autofill_service_subtitle"
                            ) { enabled ->
                                Text(
                                    text = if (enabled) {
                                        s.settingsAutofillServiceSubEnabled
                                    } else {
                                        s.settingsAutofillServiceSubDisabled
                                    },
                                    fontSize = dimens.textXs,
                                    color = mutedColor
                                )
                            }
                        }
                    }

                    LaClaveSwitch(
                        checked = isAutofillServiceEnabled,
                        activeColor = groupAccent,
                        isDark = isDark,
                        preAdaptedColor = true,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable) {
                                pendingDisableVerification = false
                                onBeforeExternalJump()
                                try {
                                    val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                                        .setData(Uri.parse("package:${context.packageName}"))
                                    context.startActivity(intent)
                                } catch (_: ActivityNotFoundException) {
                                    onShowAlert(s.settingsAutofillOpenSettingsFailToast, false, AlertSeverity.ERROR)
                                }
                            } else {
                                // 优先尝试 API 26+ 原生自降权关闭，若被 OEM 系统拦截再回退跳转设置页核验
                                runCatching { autofillManager?.disableAutofillServices() }
                                val stillEnabled = runCatching {
                                    autofillManager?.hasEnabledAutofillServices() == true
                                }.getOrDefault(true)
                                if (!stillEnabled) {
                                    pendingDisableVerification = false
                                    isAutofillServiceEnabled = false
                                } else {
                                    pendingDisableVerification = true
                                    onBeforeExternalJump()
                                    try {
                                        val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                                            .setData(Uri.parse("package:${context.packageName}"))
                                        context.startActivity(intent)
                                    } catch (_: ActivityNotFoundException) {
                                        pendingDisableVerification = false
                                        onShowAlert(s.settingsAutofillDisableFailToast, false, AlertSeverity.ERROR)
                                    }
                                }
                            }
                        }
                    )
                }
                SettingsDivider(isDark)
                val inlineEnabled = isAutofillServiceEnabled && supportsInline && settings.autofillInlineEnabled
                SettingSwitchRow(
                    icon = if (inlineEnabled) Icons.Rounded.Keyboard else Icons.Rounded.ChatBubble,
                    iconScaleY = if (inlineEnabled) 1f else -1f,
                    title = s.settingsAutofillInline,
                    subtitle = s.settingsAutofillInlineSub,
                    checked = if (supportsInline) settings.autofillInlineEnabled else false,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled && supportsInline,
                    onDisabledClick = {
                        if (!supportsInline) {
                            onShowAlert(s.settingsAutofillNotSupportedToast, false, AlertSeverity.ERROR)
                        } else {
                            serviceRequiredHint()
                        }
                    },
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillInlineEnabled = v) } }
                )
                SettingsDivider(isDark)
                SettingSwitchRow(
                    icon = Icons.Rounded.VerifiedUser,
                    title = s.settingsAutofillOnlyBound,
                    subtitle = s.settingsAutofillOnlyBoundSub,
                    checked = settings.autofillOnlyBoundEnabled,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled,
                    onDisabledClick = serviceRequiredHint,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillOnlyBoundEnabled = v) } }
                )
                SettingsDivider(isDark)
                SettingSwitchRow(
                    icon = Icons.Rounded.Link,
                    title = s.settingsAutofillAutoLearn,
                    subtitle = s.settingsAutofillAutoLearnSub,
                    checked = settings.autofillAutoLearnEnabled,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled,
                    onDisabledClick = serviceRequiredHint,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillAutoLearnEnabled = v) } }
                )
                SettingsDivider(isDark)
                SettingSwitchRow(
                    icon = Icons.Rounded.Save,
                    title = s.settingsAutofillSavePrompt,
                    subtitle = s.settingsAutofillSavePromptSub,
                    checked = settings.autofillSavePromptEnabled,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled,
                    onDisabledClick = serviceRequiredHint,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillSavePromptEnabled = v) } }
                )
                SettingsDivider(isDark)
                SettingSwitchRow(
                    icon = Icons.Rounded.Web,
                    title = if (settings.fontSizeMode == "large") s.settingsAutofillCompatBrowserLarge else s.settingsAutofillCompatBrowser,
                    animateTitle = true,
                    subtitle = s.settingsAutofillCompatBrowserSub,
                    animateSubtitle = true,
                    checked = settings.autofillCompatBrowserSaveEnabled,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled && settings.autofillSavePromptEnabled,
                    onDisabledClick = {
                        if (!isAutofillServiceEnabled) {
                            serviceRequiredHint()
                        } else {
                            onShowAlert(s.settingsAutofillEnableFirstToast, false, AlertSeverity.INFO)
                        }
                    },
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillCompatBrowserSaveEnabled = v) } }
                )
            }

            Spacer(Modifier.height(20.dp))
        }

        SettingsGroup(title = s.settingsGroupTotp, groupId = SettingsGroupId.TOTP, paletteMode = paletteMode, isDark = isDark) {
            SettingSwitchRow(
                icon = TotpBadgeIcon,
                title = s.settingsTotpQuickExpand,
                subtitle = null,
                checked = settings.totpSearchQuickExpandEnabled,
                isDark = isDark,
                verticalPadding = 18.dp,
                onCheckedChange = { v -> onUpdateSettings { it.copy(totpSearchQuickExpandEnabled = v) } }
            )
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = AutoCopyIcon,
                title = s.settingsTotpAutoCopy,
                subtitle = s.settingsTotpAutoCopySub,
                checked = settings.autofillAutoCopyTotpEnabled,
                isDark = isDark,
                enabled = isAutofillServiceEnabled,
                onDisabledClick = serviceRequiredHint,
                onCheckedChange = { v -> onUpdateSettings { it.copy(autofillAutoCopyTotpEnabled = v) } }
            )
            SettingsDivider(isDark)
            SettingActionRow(
                icon = Icons.Rounded.PlaylistRemove,
                title = s.settingsTotpManage,
                subtitle = s.settingsTotpManageSub,
                isDark = isDark,
                onClick = onOpenTotpManagement
            )
            SettingsDivider(isDark)
            SettingActionRow(
                icon = Icons.Rounded.FileUpload,
                title = s.settingsTotpExport,
                subtitle = s.settingsTotpExportSub,
                isDark = isDark,
                onClick = onOpenTotpExport
            )
            SettingsDivider(isDark)
            SettingActionRow(
                icon = Icons.Rounded.FileDownload,
                title = s.settingsTotpImport,
                subtitle = s.settingsTotpImportSub,
                isDark = isDark,
                onClick = onOpenTotpImport
            )
        }

        Spacer(Modifier.height(20.dp))

        SettingsGroup(title = s.settingsGroupSecurity, groupId = SettingsGroupId.ACCESS_SECURITY, paletteMode = paletteMode, isDark = isDark) {
            val groupAccent = LocalSettingsGroupColors.current.accent
            SettingSwitchRow(
                icon = if (bioHardware == BiometricHardwareType.FACE) FaceIdIcon else Icons.Rounded.Fingerprint,
                title = s.settingsBioUnlock,
                subtitle = when (bioHardware) {
                    BiometricHardwareType.FACE -> s.settingsBioFaceSub
                    BiometricHardwareType.FINGERPRINT -> s.settingsBioFingerprintSub
                    BiometricHardwareType.NONE -> s.settingsBioNoHardwareSub
                },
                checked = if (hasBioHardware) settings.bioEnabled else false,
                isDark = isDark,
                enabled = hasBioHardware,
                onDisabledClick = { onShowAlert(s.settingsBioNoHardwareToast, false, AlertSeverity.ERROR) },
                onCheckedChange = { enable ->
                    if (!enable) onRequestDisableBio()
                    else onUpdateSettings { it.copy(bioEnabled = true) }
                }
            )
            SettingsDivider(isDark)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Dialpad,
                        contentDescription = null,
                        tint = neutralIconColor,
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Column(modifier = Modifier.langTextFade()) {
                        Text(s.settingsPinStandard, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                        Text(s.settingsPinStandardSub, fontSize = dimens.textXs, color = mutedColor)
                    }
                }
                ExemptLargeOnlyFontScale {
                    val exemptDimens = LocalLaClaveDimens.current
                    val lens = listOf(4, 6)
                    LaClaveSegmentedControl(
                        options = listOf(s.settingsPin4, s.settingsPin6),
                        selectedIndex = if (settings.pinLength == 6) 1 else 0,
                        activeTextColor = groupAccent,
                        isDark = isDark,
                        onSelect = { idx -> onRequestChangePinStandard(lens[idx]) },
                        modifier = Modifier.width(116.dp),
                        height = 33.dp,
                        cornerRadius = 10.dp,
                        innerPadding = 3.dp,
                        fontSize = exemptDimens.textSm,
                        preAdaptedColor = true
                    )
                }
            }
            SettingsDivider(isDark)
            SettingActionRow(Icons.Rounded.Pin, s.settingsChangePin, s.settingsChangePinSub, isDark, onRequestChangePin)
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = Icons.Rounded.Shuffle,
                title = s.settingsShuffleKeypad,
                subtitle = s.settingsShuffleKeypadSub,
                checked = settings.shuffleKeypadEnabled,
                isDark = isDark,
                onCheckedChange = { v -> onUpdateSettings { it.copy(shuffleKeypadEnabled = v) } }
            )
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = if (settings.allowScreenshot) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                title = s.settingsAllowScreenshot,
                subtitle = s.settingsAllowScreenshotSub,
                checked = settings.allowScreenshot,
                isDark = isDark,
                onCheckedChange = { v -> onUpdateSettings { it.copy(allowScreenshot = v) } }
            )
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = Icons.Rounded.ContentCopy,
                title = s.settingsAllowPasswordCopy,
                subtitle = s.settingsAllowPasswordCopySub,
                checked = settings.allowPasswordCopy,
                isDark = isDark,
                onCheckedChange = { v -> onUpdateSettings { it.copy(allowPasswordCopy = v) } }
            )
        }

        Spacer(Modifier.height(20.dp))

        SettingsGroup(title = s.settingsGroupData, groupId = SettingsGroupId.DATA_MANAGEMENT, paletteMode = paletteMode, isDark = isDark) {
            SettingActionRow(Icons.Rounded.Lock, s.settingsCryptoExport, s.settingsCryptoExportSub, isDark, onOpenExport)
            SettingsDivider(isDark)
            SettingActionRow(Icons.Rounded.Key, s.settingsCryptoImport, s.settingsCryptoImportSub, isDark, onOpenImport)
            SettingsDivider(isDark)
            SettingActionRow(OpenFormatExportIcon, s.settingsOpenFormatExport, s.settingsOpenFormatExportSub, isDark, onOpenOpenFormatExport)
            SettingsDivider(isDark)
            SettingActionRow(ThirdPartyImportIcon, s.settingsThirdPartyImport, s.settingsThirdPartyImportSub, isDark, onOpenThirdPartyImport)
            SettingsDivider(isDark)
            SettingActionRow(Icons.Rounded.AssignmentReturned, s.settingsSmartConvert, s.settingsSmartConvertSub, isDark, onOpenSmartConvert)
        }

        ExemptLargeOnlyFontScale {
            val exemptDimens = LocalLaClaveDimens.current
            val footerScope = rememberCoroutineScope()
            var isJumpingRelease by remember { mutableStateOf(false) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsFooterPill(
                        leadingIcon = Icons.Outlined.Info,
                        label = s.settingsFooterAbout,
                        trailingIcon = null,
                        isDark = isDark,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenAbout
                    )
                    SettingsFooterPill(
                        leadingIcon = GitHubMarkIcon,
                        label = s.settingsFooterUpdate,
                        trailingIcon = Icons.Rounded.NorthEast,
                        isDark = isDark,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (isJumpingRelease) return@SettingsFooterPill
                            isJumpingRelease = true
                            onShowAlert(s.settingsFooterJumpReleaseToast, false, AlertSeverity.INFO)
                            footerScope.launch {
                                delay(650L)
                                onBeforeExternalJump()
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(SETTINGS_OFFICIAL_RELEASES_URL)
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                                isJumpingRelease = false
                            }
                        }
                    )
                }
                // 胶囊与第一行信息的间距为两行信息间距（8.dp）的 2 倍
                Spacer(Modifier.height(16.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "A secure local password vault 🛡️",
                        fontSize = exemptDimens.textXs,
                        fontWeight = LaClaveBoldWeight,
                        color = mutedColor
                    )
                    Text(
                        "© 2026 Tun & PaMa AG",
                        fontSize = exemptDimens.textXs,
                        fontWeight = LaClaveBoldWeight,
                        color = mutedColor
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    groupId: SettingsGroupId,
    paletteMode: String,
    isDark: Boolean,
    headerTrailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val targetColors = resolveSettingsGroupColors(groupId, paletteMode, isDark)
    // 使用 Oklab 默认色彩空间进行 350ms 原地平滑属性插值，避免整组重建与闪烁
    val animatedAccent by animateColorAsState(
        targetValue = targetColors.accent,
        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
        label = "settings_group_accent_${groupId.name}"
    )
    val animatedHeaderTitle by animateColorAsState(
        targetValue = targetColors.headerTitle,
        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
        label = "settings_group_header_${groupId.name}"
    )
    val groupColors = SettingsGroupColors(
        accent = animatedAccent,
        headerTitle = animatedHeaderTitle
    )

    CompositionLocalProvider(LocalSettingsGroupColors provides groupColors) {
        Column {
            if (headerTrailing != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = dimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = animatedHeaderTitle,
                        modifier = Modifier.langTextFade()
                    )
                    headerTrailing()
                }
            } else {
                Text(
                    text = title,
                    fontSize = dimens.textSm,
                    fontWeight = LaClaveBoldWeight,
                    color = animatedHeaderTitle,
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .langTextFade()
                )
            }
            val border = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, border, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp), content = content)
            }
        }
    }
}

@Composable
private fun SettingsDivider(isDark: Boolean) {
    HorizontalDivider(color = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF0F0F0))
}

@Composable
private fun SettingSwitchRow(
    icon: ImageVector,
    title: String,
    animateTitle: Boolean = false,
    subtitle: String? = null,
    animateSubtitle: Boolean = false,
    checked: Boolean,
    isDark: Boolean,
    iconScaleY: Float = 1f,
    verticalPadding: androidx.compose.ui.unit.Dp = 15.dp,
    enabled: Boolean = true,
    onDisabledClick: (() -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val neutralIconColor = settingsNeutralIconColor(isDark)
    val groupAccent = LocalSettingsGroupColors.current.accent
    val subtitleColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!enabled && onDisabledClick != null) {
                    Modifier.jellyClickable(onClick = onDisabledClick)
                } else {
                    Modifier
                }
            )
            .padding(vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
                .alpha(if (enabled) 1f else 0.55f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = neutralIconColor,
                modifier = Modifier
                    .size(dimens.iconBase)
                    .then(if (iconScaleY != 1f) Modifier.graphicsLayer { scaleY = iconScaleY } else Modifier)
            )
            Spacer(Modifier.width(15.dp))
            Column(modifier = Modifier.langTextFade()) {
                if (animateTitle) {
                    AnimatedContent(
                        targetState = title,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                        label = "setting_switch_title"
                    ) { animTitle ->
                        Text(animTitle, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                    }
                } else {
                    Text(title, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                }
                if (subtitle != null) {
                    if (animateSubtitle) {
                        AnimatedContent(
                            targetState = subtitle,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                            label = "setting_switch_subtitle"
                        ) { animSubtitle ->
                            Text(animSubtitle, fontSize = dimens.textXs, color = subtitleColor)
                        }
                    } else {
                        Text(subtitle, fontSize = dimens.textXs, color = subtitleColor)
                    }
                }
            }
        }
        LaClaveSwitch(
            checked = checked,
            activeColor = groupAccent,
            isDark = isDark,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            onDisabledClick = onDisabledClick,
            preAdaptedColor = true
        )
    }
}

@Composable
private fun SettingActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDark: Boolean,
    onClick: () -> Unit,
    showChevron: Boolean = true
) {
    val dimens = LocalLaClaveDimens.current
    val neutralIconColor = settingsNeutralIconColor(isDark)
    val subtitleColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .jellyClickable(onClick = onClick)
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = neutralIconColor,
                modifier = Modifier.size(dimens.iconBase)
            )
            Spacer(Modifier.width(15.dp))
            Column(modifier = Modifier.langTextFade()) {
                Text(title, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                Text(subtitle, fontSize = dimens.textXs, color = subtitleColor)
            }
        }
        if (showChevron) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = subtitleColor.copy(alpha = 0.35f),
                modifier = Modifier.size((dimens.iconBase - 5.dp).coerceAtLeast(15.dp))
            )
        }
    }
}

@Composable
private fun SettingsFooterPill(
    leadingIcon: ImageVector,
    label: String,
    trailingIcon: ImageVector?,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val exemptDimens = LocalLaClaveDimens.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "footer_pill_scale"
    )
    val pillBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFECECF1)
    val pillBorder = if (isDark) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f) else Color(0xFFDCDCE2)
    val contentColor = if (isDark) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f) else Color(0xFF48484A)

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(pillBg)
            .border(1.dp, pillBorder, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = exemptDimens.textSm,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.langTextFade()
        )
        if (trailingIcon != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = contentColor.copy(alpha = 0.72f),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun LanguageDropdownRow(
    title: String,
    currentLanguageCode: String,
    neutralIconColor: Color,
    groupAccent: Color,
    isDark: Boolean,
    onSelectLanguage: (AppLanguage) -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val density = LocalDensity.current
    val currentLang = AppLanguage.fromCode(currentLanguageCode)
    val trackBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
    val trackBorder = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val popupBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black

    var expanded by remember { mutableStateOf(false) }
    var renderMenu by remember { mutableStateOf(false) }
    var triggerWidthPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(expanded) {
        if (expanded) {
            renderMenu = true
        } else if (renderMenu) {
            delay(150L)
            renderMenu = false
        }
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "lang_dropdown_chevron"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Translate,
                contentDescription = null,
                tint = neutralIconColor,
                modifier = Modifier.size(dimens.iconBase)
            )
            Spacer(Modifier.width(15.dp))
            Text(
                text = title,
                fontSize = dimens.textBase,
                fontWeight = LaClaveBoldWeight,
                maxLines = 1,
                modifier = Modifier.langTextFade()
            )
        }

        ExemptLargeOnlyFontScale {
            val exemptDimens = LocalLaClaveDimens.current
            Box {
                Row(
                    modifier = Modifier
                        .width(116.dp)
                        .height(33.dp)
                        .onGloballyPositioned { coords ->
                            if (coords.size.width > 0) triggerWidthPx = coords.size.width
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .background(trackBg)
                        .border(1.dp, trackBorder, RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { expanded = !expanded }
                        .padding(start = 14.dp, end = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = currentLang.nativeLabel,
                        fontSize = exemptDimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = groupAccent,
                        maxLines = 1,
                        modifier = Modifier.langTextFade()
                    )
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = groupAccent,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }

                if (renderMenu && triggerWidthPx > 0) {
                    val popupWidthDp = with(density) { triggerWidthPx.toDp() }.coerceAtLeast(116.dp)
                    val shadowPadX = 12.dp
                    val shadowPadTop = 4.dp
                    val shadowPadBottom = 20.dp
                    val offsetX = with(density) { shadowPadX.roundToPx() }
                    val offsetY = with(density) { (33.dp + 6.dp - shadowPadTop).roundToPx() }
                    Popup(
                        alignment = Alignment.TopEnd,
                        offset = IntOffset(offsetX, offsetY),
                        onDismissRequest = { expanded = false },
                        properties = PopupProperties(focusable = true)
                    ) {
                        CompositionLocalProvider(LocalDensity provides density) {
                            var menuAnimVisible by remember { mutableStateOf(false) }
                            LaunchedEffect(expanded) {
                                menuAnimVisible = expanded
                            }
                            Box(modifier = Modifier.width(popupWidthDp + shadowPadX * 2)) {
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
                                                .width(popupWidthDp)
                                                .shadow(
                                                    elevation = 16.dp,
                                                    shape = RoundedCornerShape(14.dp),
                                                    ambientColor = Color.Black.copy(alpha = 0.28f),
                                                    spotColor = Color.Black.copy(alpha = 0.28f)
                                                ),
                                            shape = RoundedCornerShape(14.dp),
                                            color = popupBg,
                                            border = BorderStroke(1.dp, trackBorder)
                                        ) {
                                            Column {
                                                AppLanguage.entries.forEachIndexed { idx, lang ->
                                                    val isSelected = lang == currentLang
                                                    if (idx > 0) {
                                                        HorizontalDivider(color = trackBorder)
                                                    }
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable(
                                                                interactionSource = remember { MutableInteractionSource() },
                                                                indication = null
                                                            ) {
                                                                expanded = false
                                                                onSelectLanguage(lang)
                                                            }
                                                            .padding(horizontal = 12.dp, vertical = 11.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = lang.nativeLabel,
                                                            fontSize = exemptDimens.textSm,
                                                            fontWeight = if (isSelected) LaClaveBoldWeight else FontWeight.Medium,
                                                            color = if (isSelected) groupAccent else primaryText,
                                                            maxLines = 1
                                                        )
                                                        if (isSelected) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = null,
                                                                tint = groupAccent,
                                                                modifier = Modifier.size(16.dp)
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
