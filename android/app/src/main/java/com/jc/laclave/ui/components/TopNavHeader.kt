package com.jc.laclave.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.MainTab
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor

@Composable
fun TopNavHeader(
    activeTab: MainTab,
    isDark: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onExitClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    ExemptLargeOnlyFontScale {
        val dimens = LocalLaClaveDimens.current
        val s = LocalAppStrings.current
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val topPad = maxOf(statusBarTop + 4.dp, 45.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 25.dp, end = 25.dp, top = topPad, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = s.cdExitApp,
                    tint = adaptAccentColor(Color(0xFFFFB74D), isDark),
                    modifier = Modifier
                        .size(dimens.iconLg)
                        .rotate(180f)
                        .jellyClickable(onClick = onExitClick)
                )
            }

            val selectedIdx = when (activeTab) {
                MainTab.HOME -> 0
                MainTab.VAULT -> 1
                MainTab.SETTINGS -> -1
            }

            LaClaveSegmentedControl(
                options = listOf(s.navSearch, s.navVault),
                selectedIndex = selectedIdx,
                activeTextColor = MaterialTheme.colorScheme.onBackground,
                isDark = isDark,
                onSelect = { idx ->
                    onSelectTab(if (idx == 0) MainTab.HOME else MainTab.VAULT)
                },
                modifier = Modifier.width(240.dp),
                height = 44.dp,
                cornerRadius = 14.dp,
                innerPadding = 3.dp,
                fontSize = dimens.textBase,
                trackColor = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFE5E5EA),
                thumbColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White,
                borderColor = null
            )

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = s.cdSettings,
                    tint = if (activeTab == MainTab.SETTINGS) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
                    },
                    modifier = Modifier
                        .size(dimens.iconLg)
                        .jellyClickable(onClick = onSettingsClick)
                )
            }
        }
    }
}
