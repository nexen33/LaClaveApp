package com.jc.laclave.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jc.laclave.ui.state.AlertBannerState
import com.jc.laclave.ui.state.AlertSeverity
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LocalIsDarkTheme
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor

@Composable
fun FloatingAlertBanner(alert: AlertBannerState?) {
    var lastAlert by remember { mutableStateOf<AlertBannerState?>(null) }
    if (alert != null) {
        lastAlert = alert
    }
    val activeAlert = alert ?: lastAlert ?: return

    ExemptLargeOnlyFontScale {
        val dimens = LocalLaClaveDimens.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(100f)
                .then(
                    if (activeAlert.isBottom) Modifier.navigationBarsPadding().padding(bottom = 126.dp)
                    else Modifier.statusBarsPadding().padding(top = 56.dp)
                ),
            contentAlignment = if (activeAlert.isBottom) Alignment.BottomCenter else Alignment.TopCenter
        ) {
            AnimatedVisibility(
                visible = alert != null,
                enter = fadeIn() + slideInVertically(
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                ) {
                    if (activeAlert.isBottom) it / 2 else -it / 2
                },
                exit = fadeOut() + slideOutVertically { if (activeAlert.isBottom) it / 2 else -it / 2 }
            ) {
                val isDark = LocalIsDarkTheme.current
                val (icon, rawTint) = when (activeAlert.severity) {
                    AlertSeverity.SUCCESS -> Icons.Rounded.CheckCircle to Color(0xFF34C759)
                    AlertSeverity.ERROR -> Icons.Rounded.Error to Color(0xFFFF3B30)
                    AlertSeverity.INFO -> Icons.Rounded.Info to Color(0xFFFF9500)
                }
                val tint = adaptAccentColor(rawTint, isDark)

                val bannerBg = if (isDark) {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f)
                } else {
                    Color(0xF2FFFFFF)
                }
                // 预留圆角阴影缓冲间距，防止 slideInVertically + fadeIn 进场期间硬切底部阴影形成矩形黑边
                Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = bannerBg,
                        border = if (isDark) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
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
                                text = activeAlert.message,
                                fontSize = dimens.textBase,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}
