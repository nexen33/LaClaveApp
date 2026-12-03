package com.jc.laclave.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.AssignmentReturned
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jc.laclave.data.prefs.AppSettings
import com.jc.laclave.ui.components.LaClaveConfirmDialog
import com.jc.laclave.ui.components.LaClaveSegmentedControl
import com.jc.laclave.ui.components.LaClaveSwitch
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.PacificoFontFamily

@OptIn(ExperimentalFoundationApi::class)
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
    onOpenAbout: () -> Unit
) {
    val isDark = settings.themeMode == "dark"
    val dimens = LocalLaClaveDimens.current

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
                        tint = Color(0xFF5AC8FA),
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
                        activeTextColor = Color(0xFF5AC8FA),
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
                iconTint = Color(0xFFAF52DE),
                title = "暗黑模式",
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
                        tint = Color(0xFF5856D6),
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Column {
                        Text("分类颜色随机重分配", fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                        Text("为已有分类重新分配颜色", fontSize = dimens.textXs, color = Color(0xFF8E8E93))
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isDark) Color(0xFF333333) else Color(0xFFF5F5F7))
                        .jellyClickable { onRequestReassignColors() }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "执行",
                        fontSize = dimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = Color(0xFF5856D6)
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        SettingsGroup(title = "数据管理", isDark = isDark) {
            SettingActionRow(Icons.Rounded.Lock, Color(0xFF007AFF), "加密导出密码本", "独立 AES 加密保护", onOpenExport)
            SettingsDivider(isDark)
            SettingActionRow(Icons.Rounded.Key, Color(0xFFAF52DE), "解密恢复密码本", "从加密文件恢复数据", onOpenImport)
            SettingsDivider(isDark)
            SettingActionRow(Icons.Rounded.AssignmentReturned, Color(0xFFFF8A65), "从剪贴板智能转换", "从个人记录导入(仅支持段落式)", onOpenSmartConvert)
        }

        Spacer(Modifier.height(20.dp))

        SettingsGroup(title = "访问安全", isDark = isDark) {
            SettingSwitchRow(
                icon = Icons.Rounded.Fingerprint,
                iconTint = Color(0xFFFF3B30),
                title = "生物识别解锁",
                subtitle = "关闭则强制使用密码",
                checked = settings.bioEnabled,
                isDark = isDark,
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
                        tint = Color(0xFFFF9500),
                        modifier = Modifier.size(dimens.iconBase)
                    )
                    Spacer(Modifier.width(15.dp))
                    Column {
                        Text("访问密码标准", fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                        Text("切换将要求强制重置", fontSize = dimens.textXs, color = Color(0xFF8E8E93))
                    }
                }
                ExemptLargeOnlyFontScale {
                    val exemptDimens = LocalLaClaveDimens.current
                    val lens = listOf(4, 6)
                    LaClaveSegmentedControl(
                        options = listOf("4 位", "6 位"),
                        selectedIndex = if (settings.pinLength == 6) 1 else 0,
                        activeTextColor = Color(0xFFFF9500),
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
            SettingActionRow(Icons.Rounded.Pin, Color(0xFFFFCC00), "修改访问密码", "在当前密码标准下修改", onRequestChangePin)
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

        ExemptLargeOnlyFontScale {
            val exemptDimens = LocalLaClaveDimens.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 40.dp)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onDoubleClick = onOpenAbout
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("- © 2026 La Clave -", fontSize = exemptDimens.textXs, fontWeight = LaClaveBoldWeight, color = Color(0xFF8E8E93))
                Text("A secure local password vault 🛡️", fontSize = exemptDimens.textXs, fontWeight = LaClaveBoldWeight, color = Color(0xFF8E8E93))
                Text("Tun & PaMa AG", fontSize = exemptDimens.textXs, fontWeight = LaClaveBoldWeight, color = Color(0xFF8E8E93))
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, isDark: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val dimens = LocalLaClaveDimens.current
    Column {
        Text(
            text = title,
            fontSize = dimens.textSm,
            fontWeight = LaClaveBoldWeight,
            color = Color(0xFF8E8E93),
            modifier = Modifier.padding(bottom = 10.dp)
        )
        val border = if (isDark) Color(0xFF333333) else Color(0xFFE5E5EA)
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
    HorizontalDivider(color = if (isDark) Color(0xFF333333) else Color(0xFFF0F0F0))
}

@Composable
private fun SettingSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    isDark: Boolean,
    verticalPadding: androidx.compose.ui.unit.Dp = 15.dp,
    onCheckedChange: (Boolean) -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(dimens.iconBase)
            )
            Spacer(Modifier.width(15.dp))
            Column {
                Text(title, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
                if (subtitle != null) {
                    Text(subtitle, fontSize = dimens.textXs, color = Color(0xFF8E8E93))
                }
            }
        }
        LaClaveSwitch(checked = checked, activeColor = iconTint, isDark = isDark, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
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
            tint = iconTint,
            modifier = Modifier.size(dimens.iconBase)
        )
        Spacer(Modifier.width(15.dp))
        Column {
            Text(title, fontSize = dimens.textBase, fontWeight = LaClaveBoldWeight)
            Text(subtitle, fontSize = dimens.textXs, color = Color(0xFF8E8E93))
        }
    }
}
