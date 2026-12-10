package com.jc.laclave.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AssignmentReturned
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jc.laclave.core.security.BiometricAuthHelper
import com.jc.laclave.core.security.BiometricHardwareType
import com.jc.laclave.data.prefs.AppSettings
import com.jc.laclave.ui.auth.FaceIdIcon
import com.jc.laclave.ui.components.LaClaveConfirmDialog
import com.jc.laclave.ui.components.LaClaveSegmentedControl
import com.jc.laclave.ui.components.LaClaveSwitch
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.PacificoFontFamily
import com.jc.laclave.ui.theme.adaptAccentColor

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRequestReassignColors: () -> Unit,
    onRequestDisableBio: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenSmartConvert: () -> Unit,
    onRequestChangePinStandard: (Int) -> Unit,
    onRequestChangePin: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenAutofillGuide: () -> Unit = {},
    onBeforeExternalJump: () -> Unit,
    onShowAlert: (String, Boolean) -> Unit
) {
    val isDark = settings.themeMode == "dark"
    val dimens = LocalLaClaveDimens.current
    val context = LocalContext.current
    val bioHardware = remember(context) { BiometricAuthHelper.resolveHardwareType(context) }
    val hasBioHardware = bioHardware != BiometricHardwareType.NONE
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val fontSizeIconTint = adaptAccentColor(Color(0xFFFF3B30), isDark)
    val reassignTint = adaptAccentColor(Color(0xFF4DB6AC), isDark)
    val autofillServiceTint = adaptAccentColor(Color(0xFF007AFF), isDark)
    val pinStandardTint = adaptAccentColor(Color(0xFFFF9500), isDark)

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
                    text = "密码本设置",
                    fontSize = exemptDimens.text3xl,
                    fontWeight = LaClaveBoldWeight,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        SettingsGroup(title = "外观偏好", isDark = isDark) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.TextFields,
                        contentDescription = null,
                        tint = fontSizeIconTint,
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Text("字号调整", fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                }
                ExemptLargeOnlyFontScale {
                    val exemptDimens = LocalLaClaveDimens.current
                    val keys = listOf("small", "standard", "large")
                    LaClaveSegmentedControl(
                        options = listOf("缩小", "标准", "放大"),
                        selectedIndex = keys.indexOf(settings.fontSizeMode).let { if (it >= 0) it else 1 },
                        activeTextColor = fontSizeIconTint,
                        isDark = isDark,
                        onSelect = { idx -> onUpdateSettings { it.copy(fontSizeMode = keys[idx]) } },
                        modifier = Modifier.width(175.dp),
                        height = 33.dp,
                        cornerRadius = 10.dp,
                        innerPadding = 3.dp,
                        fontSize = exemptDimens.textSm
                    )
                }
            }
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = if (isDark) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                iconTint = Color(0xFFFFCC00),
                title = "深色模式",
                checked = isDark,
                isDark = isDark,
                verticalPadding = 18.dp,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(themeMode = if (checked) "dark" else "light") }
                }
            )
        }

        Spacer(Modifier.height(20.dp))

        SettingsGroup(title = "快捷修改", isDark = isDark) {
            SettingSwitchRow(
                icon = Icons.Rounded.Bolt,
                iconTint = Color(0xFF4CD964),
                title = "敏捷修改分类",
                subtitle = "点击仓库卡片分类标签快速换组",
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = reassignTint,
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Column {
                        Text("分类颜色随机重分配", fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                        Text("为已有分类重新分配颜色", fontSize = dimens.textXs, color = mutedColor)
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
                        text = "执行",
                        fontSize = dimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = reassignTint
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val lifecycleOwner = LocalLifecycleOwner.current
            val autofillManager = remember(context) { context.getSystemService(AutofillManager::class.java) }
            var isAutofillServiceEnabled by remember {
                mutableStateOf(runCatching { autofillManager?.hasEnabledAutofillServices() == true }.getOrDefault(false))
            }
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
                                onShowAlert("未成功关闭自动填充，请重试", false)
                            }
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val supportsInline = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            val serviceRequiredHint = { onShowAlert("请先启用系统自动填充服务", false) }

            SettingsGroup(
                title = "自动填充",
                isDark = isDark,
                headerTrailing = {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "自动填充功能介绍",
                        tint = mutedColor,
                        modifier = Modifier
                            .size(18.dp)
                            .jellyClickable(onClick = onOpenAutofillGuide)
                    )
                }
            ) {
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
                            tint = autofillServiceTint,
                            modifier = Modifier.size(dimens.iconBase)
                        )
                        Spacer(Modifier.width(15.dp))
                        Column {
                            Text("系统自动填充服务", fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                            AnimatedContent(
                                targetState = isAutofillServiceEnabled,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                                label = "autofill_service_subtitle"
                            ) { enabled ->
                                Text(
                                    text = if (enabled) {
                                        "浏览器使用可能需要单独设置"
                                    } else {
                                        "在应用与浏览器中填充账号信息"
                                    },
                                    fontSize = dimens.textXs,
                                    color = mutedColor
                                )
                            }
                        }
                    }

                    LaClaveSwitch(
                        checked = isAutofillServiceEnabled,
                        activeColor = autofillServiceTint,
                        isDark = isDark,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable) {
                                pendingDisableVerification = false
                                onBeforeExternalJump()
                                try {
                                    val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                                        .setData(Uri.parse("package:${context.packageName}"))
                                    context.startActivity(intent)
                                } catch (_: ActivityNotFoundException) {
                                    onShowAlert("请前往系统设置手动开启自动填充服务", false)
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
                                        onShowAlert("未成功关闭自动填充，请重试", false)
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
                    iconTint = Color(0xFF5856D6),
                    iconScaleY = if (inlineEnabled) 1f else -1f,
                    title = "键盘栏显示填充",
                    subtitle = "关闭则在输入框下方弹出",
                    checked = if (supportsInline) settings.autofillInlineEnabled else false,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled && supportsInline,
                    onDisabledClick = {
                        if (!supportsInline) {
                            onShowAlert("当前系统版本过旧，无法启用", false)
                        } else {
                            serviceRequiredHint()
                        }
                    },
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillInlineEnabled = v) } }
                )
                SettingsDivider(isDark)
                SettingSwitchRow(
                    icon = Icons.Rounded.VerifiedUser,
                    iconTint = Color(0xFF7986CB),
                    title = "仅在已关联项显示填充",
                    subtitle = "开启后在未关联项处保持静默",
                    checked = settings.autofillOnlyBoundEnabled,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled,
                    onDisabledClick = serviceRequiredHint,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillOnlyBoundEnabled = v) } }
                )
                SettingsDivider(isDark)
                SettingSwitchRow(
                    icon = Icons.Rounded.Link,
                    iconTint = Color(0xFF9575CD),
                    title = "自动记忆手选关联",
                    subtitle = "选择填充后自动绑定应用或网址",
                    checked = settings.autofillAutoLearnEnabled,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled,
                    onDisabledClick = serviceRequiredHint,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillAutoLearnEnabled = v) } }
                )
                SettingsDivider(isDark)
                SettingSwitchRow(
                    icon = Icons.Rounded.Save,
                    iconTint = Color(0xFFAF52DE),
                    title = "登录时提示保存/更新密码",
                    subtitle = "由系统原生保存弹窗提示导入",
                    checked = settings.autofillSavePromptEnabled,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled,
                    onDisabledClick = serviceRequiredHint,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillSavePromptEnabled = v) } }
                )
                SettingsDivider(isDark)
                SettingSwitchRow(
                    icon = Icons.Rounded.Web,
                    iconTint = Color(0xFFBA68C8),
                    title = "非 Chrome 浏览器保存兼容",
                    subtitle = if (settings.autofillCompatBrowserSaveEnabled) {
                        "登录填充为密文时需忽略更新提示"
                    } else {
                        "开启后第三方浏览器可提示保存"
                    },
                    animateSubtitle = true,
                    checked = settings.autofillCompatBrowserSaveEnabled,
                    isDark = isDark,
                    enabled = isAutofillServiceEnabled && settings.autofillSavePromptEnabled,
                    onDisabledClick = {
                        if (!isAutofillServiceEnabled) {
                            serviceRequiredHint()
                        } else {
                            onShowAlert("请先启用登录时提示保存/更新密码", false)
                        }
                    },
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autofillCompatBrowserSaveEnabled = v) } }
                )
            }

            Spacer(Modifier.height(20.dp))
        }

        SettingsGroup(title = "访问安全", isDark = isDark) {
            SettingSwitchRow(
                icon = if (bioHardware == BiometricHardwareType.FACE) FaceIdIcon else Icons.Rounded.Fingerprint,
                iconTint = Color(0xFFFF3B30),
                title = "生物识别解锁",
                subtitle = "关闭则强制使用密码",
                checked = if (hasBioHardware) settings.bioEnabled else false,
                isDark = isDark,
                enabled = hasBioHardware,
                onDisabledClick = { onShowAlert("未检测到生物识别硬件", false) },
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Rounded.Dialpad,
                        contentDescription = null,
                        tint = pinStandardTint,
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Column {
                        Text("访问密码标准", fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                        Text("切换将要求强制重置", fontSize = dimens.textXs, color = mutedColor)
                    }
                }
                ExemptLargeOnlyFontScale {
                    val exemptDimens = LocalLaClaveDimens.current
                    val lens = listOf(4, 6)
                    LaClaveSegmentedControl(
                        options = listOf("4 位", "6 位"),
                        selectedIndex = if (settings.pinLength == 6) 1 else 0,
                        activeTextColor = pinStandardTint,
                        isDark = isDark,
                        onSelect = { idx -> onRequestChangePinStandard(lens[idx]) },
                        modifier = Modifier.width(116.dp),
                        height = 33.dp,
                        cornerRadius = 10.dp,
                        innerPadding = 3.dp,
                        fontSize = exemptDimens.textSm
                    )
                }
            }
            SettingsDivider(isDark)
            SettingActionRow(Icons.Rounded.Pin, Color(0xFFFFCC00), "修改访问密码", "在当前密码标准下修改", isDark, onRequestChangePin)
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = Icons.Rounded.Shuffle,
                iconTint = Color(0xFFAF52DE),
                title = "开屏乱序键盘",
                subtitle = "防窥视乱序布局",
                checked = settings.shuffleKeypadEnabled,
                isDark = isDark,
                onCheckedChange = { v -> onUpdateSettings { it.copy(shuffleKeypadEnabled = v) } }
            )
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = if (settings.allowScreenshot) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                iconTint = Color(0xFF7986CB),
                title = "密码截屏权限",
                subtitle = "密码明文状态下截屏",
                checked = settings.allowScreenshot,
                isDark = isDark,
                onCheckedChange = { v -> onUpdateSettings { it.copy(allowScreenshot = v) } }
            )
            SettingsDivider(isDark)
            SettingSwitchRow(
                icon = Icons.Rounded.ContentCopy,
                iconTint = Color(0xFF5856D6),
                title = "密码复制权限",
                subtitle = "密码明文状态下复制",
                checked = settings.allowPasswordCopy,
                isDark = isDark,
                onCheckedChange = { v -> onUpdateSettings { it.copy(allowPasswordCopy = v) } }
            )
        }

        Spacer(Modifier.height(20.dp))

        SettingsGroup(title = "数据管理", isDark = isDark) {
            SettingActionRow(Icons.Rounded.Lock, Color(0xFF007AFF), "加密导出密码本", "独立 AES 加密保护", isDark, onOpenExport)
            SettingsDivider(isDark)
            SettingActionRow(Icons.Rounded.Key, Color(0xFFAF52DE), "解密恢复密码本", "从加密文件恢复数据", isDark, onOpenImport)
            SettingsDivider(isDark)
            SettingActionRow(Icons.Rounded.AssignmentReturned, Color(0xFFFF8A65), "从剪贴板智能转换", "从个人记录导入(仅支持段落式)", isDark, onOpenSmartConvert)
        }

        ExemptLargeOnlyFontScale {
            val exemptDimens = LocalLaClaveDimens.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 40.dp)
                    .jellyClickable(onClick = onOpenAbout),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("- © 2026 La Clave -", fontSize = exemptDimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                Text("A secure local password vault 🛡️", fontSize = exemptDimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                Text("Tun & PaMa AG", fontSize = exemptDimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    isDark: Boolean,
    headerTrailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val titleColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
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
                    color = titleColor
                )
                headerTrailing()
            }
        } else {
            Text(
                text = title,
                fontSize = dimens.textSm,
                fontWeight = LaClaveBoldWeight,
                color = titleColor,
                modifier = Modifier.padding(bottom = 10.dp)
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

@Composable
private fun SettingsDivider(isDark: Boolean) {
    HorizontalDivider(color = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFF0F0F0))
}

@Composable
private fun SettingSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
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
    val resolvedTint = adaptAccentColor(iconTint, isDark)
    val subtitleColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = verticalPadding),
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
                tint = resolvedTint,
                modifier = Modifier
                    .size(dimens.iconBase)
                    .then(if (iconScaleY != 1f) Modifier.graphicsLayer { scaleY = iconScaleY } else Modifier)
            )
            Spacer(Modifier.width(15.dp))
            Column {
                Text(title, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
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
            activeColor = resolvedTint,
            isDark = isDark,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            onDisabledClick = onDisabledClick
        )
    }
}

@Composable
private fun SettingActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    val resolvedTint = adaptAccentColor(iconTint, isDark)
    val subtitleColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .jellyClickable(onClick = onClick)
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = resolvedTint,
            modifier = Modifier.size(dimens.iconBase)
        )
        Spacer(Modifier.width(15.dp))
        Column {
            Text(title, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
            Text(subtitle, fontSize = dimens.textXs, color = subtitleColor)
        }
    }
}
