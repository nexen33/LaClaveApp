package com.jc.laclave.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.onAccentColor

/**
 * 三抽屉共享减高底部双按钮栏（外 8.dp + 按钮 44.dp，合计释放 22.dp 为编辑抽屉 TOTP 区域分担一半高度）
 * 外包 ExemptLargeOnlyFontScale 并取消 fontMode 硬编码分支，确保三档字号变化幅度完全一致
 */
@Composable
fun DrawerBottomActionBar(
    isDark: Boolean,
    accentColor: Color,
    cancelText: String = LocalAppStrings.current.cancel,
    confirmText: String,
    cancelBgColor: Color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7),
    confirmEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    ExemptLargeOnlyFontScale {
        val dimens = LocalLaClaveDimens.current
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val shape = RoundedCornerShape(15.dp)

        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 25.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(shape)
                    .background(cancelBgColor)
                    .jellyClickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = cancelText,
                    fontSize = dimens.textLg,
                    fontWeight = LaClaveBoldWeight,
                    color = primaryText,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .shadow(
                        elevation = if (confirmEnabled) 10.dp else 0.dp,
                        shape = shape,
                        ambientColor = accentColor,
                        spotColor = accentColor
                    )
                    .clip(shape)
                    .background(if (confirmEnabled) accentColor else accentColor.copy(alpha = 0.45f))
                    .jellyClickable(enabled = confirmEnabled, onClick = onConfirm),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = confirmText,
                    fontSize = dimens.textLg,
                    fontWeight = LaClaveBoldWeight,
                    color = onAccentColor(isDark),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

