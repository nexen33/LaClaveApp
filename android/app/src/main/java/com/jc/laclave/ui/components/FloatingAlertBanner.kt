package com.jc.laclave.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jc.laclave.ui.state.AlertBannerState
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LocalLaClaveDimens

@Composable
fun FloatingAlertBanner(alert: AlertBannerState?) {
    if (alert == null) return

    ExemptLargeOnlyFontScale {
        val dimens = LocalLaClaveDimens.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(100f)
                .then(
                    if (alert.isBottom) Modifier.navigationBarsPadding().padding(bottom = 140.dp)
                    else Modifier.statusBarsPadding().padding(top = 70.dp)
                ),
            contentAlignment = if (alert.isBottom) Alignment.BottomCenter else Alignment.TopCenter
        ) {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn() + slideInVertically(
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                ) {
                    if (alert.isBottom) it / 2 else -it / 2
                },
                exit = fadeOut() + slideOutVertically { if (alert.isBottom) it / 2 else -it / 2 }
            ) {
                val (icon, tint) = when (alert.severity) {
                    AlertSeverity.SUCCESS -> Icons.Rounded.CheckCircle to Color(0xFF34C759)
                    AlertSeverity.ERROR -> Icons.Rounded.Error to Color(0xFFFF3B30)
                    AlertSeverity.INFO -> Icons.Rounded.Info to Color(0xFFFF9500)
                }

                val bannerBg = if (MaterialTheme.colorScheme.surface == Color(0xFF1C1C1E)) {
                    Color(0xF22C2C2E)
                } else {
                    Color(0xF2FFFFFF)
                }
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = bannerBg,
                    shadowElevation = 10.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 36.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(dimens.iconLg)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = alert.message,
                            fontSize = dimens.textBase,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
