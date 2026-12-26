package com.jc.laclave.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpCodeSnapshot
import com.jc.laclave.core.totp.TotpGenerator
import kotlinx.coroutines.delay

/**
 * 全局正方形 TO/TP 矢量图标（24x24 视口，无衬线宽体几何轮廓）
 * 上排 "TO" + 下排 "TP" 构成均衡正方形外轮廓，在 15dp 角标与 23dp 标题下均清晰锐利
 */
val TotpBadgeIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "TotpBadge",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 上左：T (x: 2.0..10.5, y: 2.0..10.8)
        path(fill = fill) {
            moveTo(2.0f, 2.0f)
            lineTo(10.5f, 2.0f)
            lineTo(10.5f, 4.35f)
            lineTo(7.45f, 4.35f)
            lineTo(7.45f, 10.8f)
            lineTo(5.05f, 10.8f)
            lineTo(5.05f, 4.35f)
            lineTo(2.0f, 4.35f)
            close()
        }

        // 上右：O 环 (x: 12.0..22.0, y: 2.0..10.8)
        path(fill = fill) {
            // 外环
            moveTo(17.0f, 1.85f)
            curveTo(19.95f, 1.85f, 22.0f, 3.72f, 22.0f, 6.4f)
            curveTo(22.0f, 9.08f, 19.95f, 10.95f, 17.0f, 10.95f)
            curveTo(14.05f, 10.95f, 12.0f, 9.08f, 12.0f, 6.4f)
            curveTo(12.0f, 3.72f, 14.05f, 1.85f, 17.0f, 1.85f)
            close()
            // 内孔（反向路径挖空）
            moveTo(17.0f, 4.05f)
            curveTo(15.48f, 4.05f, 14.45f, 5.0f, 14.45f, 6.4f)
            curveTo(14.45f, 7.8f, 15.48f, 8.75f, 17.0f, 8.75f)
            curveTo(18.52f, 8.75f, 19.55f, 7.8f, 19.55f, 6.4f)
            curveTo(19.55f, 5.0f, 18.52f, 4.05f, 17.0f, 4.05f)
            close()
        }

        // 下左：T (x: 2.0..10.5, y: 13.2..22.0)
        path(fill = fill) {
            moveTo(2.0f, 13.2f)
            lineTo(10.5f, 13.2f)
            lineTo(10.5f, 15.55f)
            lineTo(7.45f, 15.55f)
            lineTo(7.45f, 22.0f)
            lineTo(5.05f, 22.0f)
            lineTo(5.05f, 15.55f)
            lineTo(2.0f, 15.55f)
            close()
        }

        // 下右：P (x: 12.6..21.8, y: 13.2..22.0)
        path(fill = fill) {
            moveTo(12.6f, 13.2f)
            lineTo(17.75f, 13.2f)
            curveTo(20.15f, 13.2f, 21.7f, 14.42f, 21.7f, 16.4f)
            curveTo(21.7f, 18.38f, 20.15f, 19.6f, 17.75f, 19.6f)
            lineTo(15.05f, 19.6f)
            lineTo(15.05f, 22.0f)
            lineTo(12.6f, 22.0f)
            close()
            // P 内孔（反向路径挖空）
            moveTo(15.05f, 15.32f)
            lineTo(15.05f, 17.48f)
            lineTo(17.55f, 17.48f)
            curveTo(18.6f, 17.48f, 19.22f, 17.06f, 19.22f, 16.4f)
            curveTo(19.22f, 15.74f, 18.6f, 15.32f, 17.55f, 15.32f)
            close()
        }
    }.build()
}

/**
 * 全局正方形 HO/TP 矢量图标（24x24 视口，与 TotpBadgeIcon 同源无衬线宽体几何轮廓）
 */
val HotpBadgeIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "HotpBadge",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 上左：H (x: 2.0..10.5, y: 2.0..10.8)
        path(fill = fill) {
            moveTo(2.0f, 2.0f)
            lineTo(4.4f, 2.0f)
            lineTo(4.4f, 5.25f)
            lineTo(8.1f, 5.25f)
            lineTo(8.1f, 2.0f)
            lineTo(10.5f, 2.0f)
            lineTo(10.5f, 10.8f)
            lineTo(8.1f, 10.8f)
            lineTo(8.1f, 7.55f)
            lineTo(4.4f, 7.55f)
            lineTo(4.4f, 10.8f)
            lineTo(2.0f, 10.8f)
            close()
        }

        // 上右：O 环 (x: 12.0..22.0, y: 2.0..10.8)
        path(fill = fill) {
            moveTo(17.0f, 1.85f)
            curveTo(19.95f, 1.85f, 22.0f, 3.72f, 22.0f, 6.4f)
            curveTo(22.0f, 9.08f, 19.95f, 10.95f, 17.0f, 10.95f)
            curveTo(14.05f, 10.95f, 12.0f, 9.08f, 12.0f, 6.4f)
            curveTo(12.0f, 3.72f, 14.05f, 1.85f, 17.0f, 1.85f)
            close()
            moveTo(17.0f, 4.05f)
            curveTo(15.48f, 4.05f, 14.45f, 5.0f, 14.45f, 6.4f)
            curveTo(14.45f, 7.8f, 15.48f, 8.75f, 17.0f, 8.75f)
            curveTo(18.52f, 8.75f, 19.55f, 7.8f, 19.55f, 6.4f)
            curveTo(19.55f, 5.0f, 18.52f, 4.05f, 17.0f, 4.05f)
            close()
        }

        // 下左：T (x: 2.0..10.5, y: 13.2..22.0)
        path(fill = fill) {
            moveTo(2.0f, 13.2f)
            lineTo(10.5f, 13.2f)
            lineTo(10.5f, 15.55f)
            lineTo(7.45f, 15.55f)
            lineTo(7.45f, 22.0f)
            lineTo(5.05f, 22.0f)
            lineTo(5.05f, 15.55f)
            lineTo(2.0f, 15.55f)
            close()
        }

        // 下右：P (x: 12.6..21.8, y: 13.2..22.0)
        path(fill = fill) {
            moveTo(12.6f, 13.2f)
            lineTo(17.75f, 13.2f)
            curveTo(20.15f, 13.2f, 21.7f, 14.42f, 21.7f, 16.4f)
            curveTo(21.7f, 18.38f, 20.15f, 19.6f, 17.75f, 19.6f)
            lineTo(15.05f, 19.6f)
            lineTo(15.05f, 22.0f)
            lineTo(12.6f, 22.0f)
            close()
            moveTo(15.05f, 15.32f)
            lineTo(15.05f, 17.48f)
            lineTo(17.55f, 17.48f)
            curveTo(18.6f, 17.48f, 19.22f, 17.06f, 19.22f, 16.4f)
            curveTo(19.22f, 15.74f, 18.6f, 15.32f, 17.55f, 15.32f)
            close()
        }
    }.build()
}

/**
 * 未配置 TOTP 对角斜线矢量图标：在 TO/TP 基础上叠加斜杠与留白断口，对齐 Material LinkOff 语义
 */
val TotpOffBadgeIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "TotpOffBadge",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 上左 T（右侧留出斜杠断口）
        path(fill = fill) {
            moveTo(2.0f, 4.4f)
            lineTo(2.0f, 2.0f)
            lineTo(3.5f, 2.0f)
            lineTo(5.9f, 4.4f)
            close()
            moveTo(5.05f, 6.95f)
            lineTo(7.45f, 9.35f)
            lineTo(7.45f, 10.8f)
            lineTo(5.05f, 10.8f)
            close()
            moveTo(7.4f, 2.0f)
            lineTo(10.5f, 2.0f)
            lineTo(10.5f, 4.35f)
            lineTo(8.3f, 4.35f)
            lineTo(7.45f, 5.2f)
            lineTo(7.45f, 2.0f)
            close()
        }

        // 上右 O（完整）
        path(fill = fill) {
            moveTo(17.0f, 1.85f)
            curveTo(19.95f, 1.85f, 22.0f, 3.72f, 22.0f, 6.4f)
            curveTo(22.0f, 9.08f, 19.95f, 10.95f, 17.0f, 10.95f)
            curveTo(14.05f, 10.95f, 12.0f, 9.08f, 12.0f, 6.4f)
            curveTo(12.0f, 3.72f, 14.05f, 1.85f, 17.0f, 1.85f)
            close()
            moveTo(17.0f, 4.05f)
            curveTo(15.48f, 4.05f, 14.45f, 5.0f, 14.45f, 6.4f)
            curveTo(14.45f, 7.8f, 15.48f, 8.75f, 17.0f, 8.75f)
            curveTo(18.52f, 8.75f, 19.55f, 7.8f, 19.55f, 6.4f)
            curveTo(19.55f, 5.0f, 18.52f, 4.05f, 17.0f, 4.05f)
            close()
        }

        // 下左 T（左下部分，远离对角线）
        path(fill = fill) {
            moveTo(2.0f, 13.2f)
            lineTo(10.1f, 13.2f)
            lineTo(10.5f, 13.6f)
            lineTo(10.5f, 15.55f)
            lineTo(7.45f, 15.55f)
            lineTo(7.45f, 22.0f)
            lineTo(5.05f, 22.0f)
            lineTo(5.05f, 15.55f)
            lineTo(2.0f, 15.55f)
            close()
        }

        // 下右 P（右上半拱避开斜杠，左下柱避开斜杠）
        path(fill = fill) {
            moveTo(15.7f, 13.2f)
            lineTo(17.75f, 13.2f)
            curveTo(20.15f, 13.2f, 21.7f, 14.42f, 21.7f, 16.4f)
            curveTo(21.7f, 17.5f, 21.2f, 18.4f, 20.3f, 18.95f)
            lineTo(18.55f, 17.2f)
            curveTo(19.0f, 17.02f, 19.22f, 16.75f, 19.22f, 16.4f)
            curveTo(19.22f, 15.74f, 18.6f, 15.32f, 17.55f, 15.32f)
            lineTo(16.67f, 15.32f)
            close()
            moveTo(12.6f, 16.2f)
            lineTo(15.05f, 18.65f)
            lineTo(15.05f, 22.0f)
            lineTo(12.6f, 22.0f)
            close()
        }

        // 左上至右下斜杠
        path(fill = fill) {
            moveTo(1.7f, 2.95f)
            lineTo(2.95f, 1.7f)
            lineTo(22.3f, 21.05f)
            lineTo(21.05f, 22.3f)
            close()
        }
    }.build()
}

/**
 * 轻量 TOTP 实时算码状态：对齐系统整秒边界 (+16ms 防早醒竞态) 刷新，未配置时零开销
 */
@Composable
fun rememberTotpSnapshot(totpUri: String?): TotpCodeSnapshot? {
    val config = remember(totpUri) {
        totpUri?.takeIf { it.isNotBlank() }?.let { OtpAuthParser.parseOtpAuthUri(it) }
    }
    var snapshot by remember(config) {
        mutableStateOf(config?.let { TotpGenerator.generateSnapshot(it) })
    }
    LaunchedEffect(config) {
        if (config == null) {
            snapshot = null
            return@LaunchedEffect
        }
        if (config.isHotp) {
            snapshot = TotpGenerator.generateHotpSnapshot(config)
            return@LaunchedEffect
        }
        while (true) {
            val safeNow = System.currentTimeMillis().coerceAtLeast(0L)
            snapshot = TotpGenerator.generateSnapshot(config, safeNow)
            delay((1000L - (safeNow % 1000L)) + 16L)
        }
    }
    return snapshot
}

/**
 * 机械表针式阶梯倒计时进度：
 * - 每整秒短促缓出步进（320ms）+ 清晰停顿（~680ms），消除低帧轮询微卡顿感
 * - 周期翻转（1 -> 30）执行 420ms 顺滑回充扫满；绑定 resetKey 防切码误扫
 */
@Composable
fun rememberSteppedTotpProgress(
    snapshot: TotpCodeSnapshot?,
    resetKey: Any?
): State<Float> {
    val discreteTarget = if (snapshot == null || snapshot.isHotp || snapshot.totalPeriodSeconds <= 0) {
        0f
    } else {
        (snapshot.remainingSeconds.toFloat() / snapshot.totalPeriodSeconds.toFloat()).coerceIn(0f, 1f)
    }
    val progressAnim = remember(resetKey) { Animatable(discreteTarget) }
    var prevRemaining by remember(resetKey) {
        mutableIntStateOf(snapshot?.remainingSeconds ?: -1)
    }

    LaunchedEffect(resetKey, snapshot?.remainingSeconds, snapshot?.totalPeriodSeconds, snapshot?.isHotp) {
        if (snapshot == null || snapshot.isHotp || snapshot.totalPeriodSeconds <= 0) {
            progressAnim.snapTo(0f)
            prevRemaining = -1
            return@LaunchedEffect
        }
        val curr = snapshot.remainingSeconds
        when {
            prevRemaining < 0 -> {
                progressAnim.snapTo(discreteTarget)
            }
            curr > prevRemaining -> {
                progressAnim.animateTo(
                    targetValue = discreteTarget,
                    animationSpec = tween(
                        durationMillis = 420,
                        easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                    )
                )
            }
            curr < prevRemaining -> {
                progressAnim.animateTo(
                    targetValue = discreteTarget,
                    animationSpec = tween(
                        durationMillis = 320,
                        easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                    )
                )
            }
        }
        prevRemaining = curr
    }

    return progressAnim.asState()
}

/**
 * 英/德语编辑抽屉随机密码按钮专属双行宽体矢量图标（36x22 视口，无衬线宽体几何轮廓）：
 * - 上排 "RAN" + 下排 "DOM"，视觉体量与中文「随机」按钮 1:1 匹配
 */
val RandomBadgeIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "RandomBadge",
        defaultWidth = 28.dp,
        defaultHeight = 17.dp,
        viewportWidth = 36f,
        viewportHeight = 22f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 上排 R (x: 1.5..10.5, y: 1.5..9.8)
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(1.5f, 1.5f)
            lineTo(6.8f, 1.5f)
            curveTo(9.0f, 1.5f, 10.3f, 2.55f, 10.3f, 4.25f)
            curveTo(10.3f, 5.45f, 9.6f, 6.3f, 8.4f, 6.65f)
            lineTo(10.6f, 9.8f)
            lineTo(7.9f, 9.8f)
            lineTo(6.0f, 7.0f)
            lineTo(3.8f, 7.0f)
            lineTo(3.8f, 9.8f)
            lineTo(1.5f, 9.8f)
            close()
            // R 内孔
            moveTo(3.8f, 3.35f)
            lineTo(3.8f, 5.2f)
            lineTo(6.5f, 5.2f)
            curveTo(7.45f, 5.2f, 8.0f, 4.82f, 8.0f, 4.28f)
            curveTo(8.0f, 3.72f, 7.45f, 3.35f, 6.5f, 3.35f)
            close()
        }

        // 上排 A (x: 12.2..22.8, y: 1.5..9.8)
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(16.1f, 1.5f)
            lineTo(18.9f, 1.5f)
            lineTo(22.8f, 9.8f)
            lineTo(20.2f, 9.8f)
            lineTo(19.45f, 8.1f)
            lineTo(15.55f, 8.1f)
            lineTo(14.8f, 9.8f)
            lineTo(12.2f, 9.8f)
            close()
            // A 内孔
            moveTo(17.5f, 3.65f)
            lineTo(16.3f, 6.35f)
            lineTo(18.7f, 6.35f)
            close()
        }

        // 上排 N (x: 24.4..34.5, y: 1.5..9.8)
        path(fill = fill) {
            moveTo(24.4f, 1.5f)
            lineTo(26.7f, 1.5f)
            lineTo(32.2f, 6.95f)
            lineTo(32.2f, 1.5f)
            lineTo(34.5f, 1.5f)
            lineTo(34.5f, 9.8f)
            lineTo(32.2f, 9.8f)
            lineTo(26.7f, 4.35f)
            lineTo(26.7f, 9.8f)
            lineTo(24.4f, 9.8f)
            close()
        }

        // 下排 D (x: 1.5..11.2, y: 12.2..20.5)
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(1.5f, 12.2f)
            lineTo(6.4f, 12.2f)
            curveTo(9.4f, 12.2f, 11.2f, 13.85f, 11.2f, 16.35f)
            curveTo(11.2f, 18.85f, 9.4f, 20.5f, 6.4f, 20.5f)
            lineTo(1.5f, 20.5f)
            close()
            // D 内孔
            moveTo(3.8f, 14.1f)
            lineTo(3.8f, 18.6f)
            lineTo(6.25f, 18.6f)
            curveTo(7.9f, 18.6f, 8.85f, 17.72f, 8.85f, 16.35f)
            curveTo(8.85f, 14.98f, 7.9f, 14.1f, 6.25f, 14.1f)
            close()
        }

        // 下排 O (x: 12.7..22.5, y: 12.1..20.6)
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(17.6f, 12.1f)
            curveTo(20.55f, 12.1f, 22.5f, 13.85f, 22.5f, 16.35f)
            curveTo(22.5f, 18.85f, 20.55f, 20.6f, 17.6f, 20.6f)
            curveTo(14.65f, 20.6f, 12.7f, 18.85f, 12.7f, 16.35f)
            curveTo(12.7f, 13.85f, 14.65f, 12.1f, 17.6f, 12.1f)
            close()
            // O 内孔
            moveTo(17.6f, 14.05f)
            curveTo(16.05f, 14.05f, 15.05f, 14.95f, 15.05f, 16.35f)
            curveTo(15.05f, 17.75f, 16.05f, 18.65f, 17.6f, 18.65f)
            curveTo(19.15f, 18.65f, 20.15f, 17.75f, 20.15f, 16.35f)
            curveTo(20.15f, 14.95f, 19.15f, 14.05f, 17.6f, 14.05f)
            close()
        }

        // 下排 M (x: 24.0..34.5, y: 12.2..20.5)
        path(fill = fill) {
            moveTo(24.0f, 12.2f)
            lineTo(26.55f, 12.2f)
            lineTo(29.25f, 16.9f)
            lineTo(31.95f, 12.2f)
            lineTo(34.5f, 12.2f)
            lineTo(34.5f, 20.5f)
            lineTo(32.25f, 20.5f)
            lineTo(32.25f, 15.55f)
            lineTo(29.95f, 19.45f)
            lineTo(28.55f, 19.45f)
            lineTo(26.25f, 15.55f)
            lineTo(26.25f, 20.5f)
            lineTo(24.0f, 20.5f)
            close()
        }
    }.build()
}

