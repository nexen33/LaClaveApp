package com.jc.laclave.ui.auth

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.R
import com.jc.laclave.core.security.BiometricAuthHelper
import com.jc.laclave.core.security.BiometricHardwareType
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.PacificoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.sin

internal val FaceIdIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "FaceIdMinimal",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val stroke = SolidColor(Color.White)
        path(
            fill = null,
            stroke = stroke,
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // 四角定位框
            moveTo(3.5f, 8.2f); verticalLineTo(5.8f); quadTo(3.5f, 3.5f, 5.8f, 3.5f); horizontalLineTo(8.2f)
            moveTo(15.8f, 3.5f); horizontalLineTo(18.2f); quadTo(20.5f, 3.5f, 20.5f, 5.8f); verticalLineTo(8.2f)
            moveTo(3.5f, 15.8f); verticalLineTo(18.2f); quadTo(3.5f, 20.5f, 5.8f, 20.5f); horizontalLineTo(8.2f)
            moveTo(15.8f, 20.5f); horizontalLineTo(18.2f); quadTo(20.5f, 20.5f, 20.5f, 18.2f); verticalLineTo(15.8f)
            // 双眼
            moveTo(9f, 8.8f); verticalLineTo(10.6f)
            moveTo(15f, 8.8f); verticalLineTo(10.6f)
            // 鼻梁与温和微笑弧线
            moveTo(12f, 8.8f); verticalLineTo(12.2f); quadTo(12f, 13.4f, 10.6f, 13.4f)
            moveTo(8.8f, 15.6f); quadTo(12f, 18.2f, 15.2f, 15.6f)
        }
    }.build()
}

@Composable
fun AuthSplashScreen(
    isDark: Boolean,
    skipAnimation: Boolean,
    autoTriggerBiometric: Boolean,
    disableTrigger: Boolean,
    onTriggerBiometric: () -> Unit,
    onOpenPinKeypad: () -> Unit
) {
    val context = LocalContext.current
    val s = LocalAppStrings.current
    val hardwareType = remember(context) { BiometricAuthHelper.resolveHardwareType(context) }
    var showPrompt by remember(skipAnimation) { mutableStateOf(skipAnimation) }
    val bgAlpha = remember(skipAnimation) { Animatable(if (skipAnimation) 1f else 0f) }
    val sweepProgress = remember(skipAnimation) { Animatable(0f) }

    LaunchedEffect(skipAnimation) {
        if (!skipAnimation) {
            launch { bgAlpha.animateTo(1f, animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)) }
            launch {
                sweepProgress.animateTo(
                    1f,
                    animationSpec = tween(durationMillis = 1000, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
                )
            }
            delay(200L)
            showPrompt = true
            if (autoTriggerBiometric) {
                delay(320L)
                onTriggerBiometric()
            }
        }
    }

    ExemptLargeOnlyFontScale {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isDark) Color(0xFF111317) else Color.Black)
                .clickable(
                    enabled = showPrompt && !disableTrigger,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onTriggerBiometric()
                }
        ) {
            val topPadding = maxHeight * 0.12f

            Image(
                painter = painterResource(id = R.drawable.laclave_bgr2_q95),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = bgAlpha.value }
            )
            if (isDark) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0E1014).copy(alpha = 0.48f))
                )
            }

            // 1:1 复刻原版左下→右上 45° 非阻塞斜向流光 (不随 showPrompt 硬截断)
            if (!skipAnimation && sweepProgress.value > 0f && sweepProgress.value < 1f) {
                Canvas(modifier = Modifier.fillMaxSize().clipToBounds()) {
                    val p = sweepProgress.value
                    val envelope = sin(p * Math.PI).toFloat().coerceIn(0f, 1f)
                    val peakAlpha = envelope * 0.40f
                    if (peakAlpha > 0.005f) {
                        val diag = hypot(size.width, size.height)
                        val travel = -diag + p * diag * 2f
                        val bandWidth = diag * 0.45f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        rotate(degrees = -45f, pivot = center) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = peakAlpha),
                                        Color.Transparent
                                    ),
                                    startX = center.x + travel - bandWidth / 2f,
                                    endX = center.x + travel + bandWidth / 2f
                                ),
                                topLeft = Offset(center.x - diag, center.y - diag),
                                size = Size(diag * 2f, diag * 2f)
                            )
                        }
                    }
                }
            }

            val slideUpEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
            AnimatedVisibility(
                visible = showPrompt,
                enter = fadeIn(tween(420, easing = slideUpEase)) +
                    slideInVertically(tween(420, easing = slideUpEase)) { it },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding, start = 24.dp, end = 24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top
                ) {
                    val textShadow = Shadow(color = Color.Black.copy(alpha = 0.85f), offset = Offset(0f, 4f), blurRadius = 15f)
                    Text(
                        text = "La Clave",
                        fontFamily = PacificoFontFamily,
                        fontSize = 28.5.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 2.sp,
                        color = Color.White,
                        style = TextStyle(shadow = textShadow)
                    )
                    Spacer(modifier = Modifier.height(30.dp))
                    val promptLabel = when (hardwareType) {
                        BiometricHardwareType.FINGERPRINT -> s.splashTapFingerprintOrPin
                        BiometricHardwareType.FACE -> s.splashTapFaceOrPin
                        BiometricHardwareType.NONE -> s.splashTapPinUnlock
                    }
                    Text(
                        text = promptLabel,
                        fontSize = 20.sp,
                        fontWeight = LaClaveBoldWeight,
                        letterSpacing = 1.sp,
                        color = Color.White.copy(alpha = 0.9f),
                        style = TextStyle(shadow = textShadow)
                    )
                    Spacer(modifier = Modifier.height(35.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hardwareType != BiometricHardwareType.NONE) {
                            ShadowedSplashIcon(
                                imageVector = if (hardwareType == BiometricHardwareType.FACE) FaceIdIcon else Icons.Rounded.Fingerprint,
                                contentDescription = if (hardwareType == BiometricHardwareType.FACE) s.cdFaceAuth else s.cdFingerprintAuth,
                                modifier = Modifier
                                    .size(46.dp)
                                    .jellyClickable(enabled = !disableTrigger) { onTriggerBiometric() }
                            )
                            Text(
                                text = "/",
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Light,
                                color = Color.White.copy(alpha = 0.5f),
                                style = TextStyle(shadow = textShadow)
                            )
                        }
                        ShadowedSplashIcon(
                            imageVector = Icons.Rounded.Dialpad,
                            contentDescription = s.cdPinAuth,
                            modifier = Modifier
                                .size(46.dp)
                                .jellyClickable(enabled = !disableTrigger) { onOpenPinKeypad() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShadowedSplashIcon(
    imageVector: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color.Black.copy(alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.78f else 0.40f),
            modifier = Modifier
                .fillMaxSize()
                .offset(y = 3.dp)
                .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(5.dp) else Modifier)
        )
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.fillMaxSize()
        )
    }
}
