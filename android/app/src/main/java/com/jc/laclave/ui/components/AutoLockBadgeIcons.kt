package com.jc.laclave.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 前台自动锁定专属矢量图标（24x24 视口，单色几何负空间透底风格）：
 * - 偏左上圆角竖屏手机外框，右下角沿倒计时表盘外扩 1.3f 做真实透明月牙裁切
 * - 完整倒计时秒表（顶部表冠 + 实心表盘 + 内镂空 12-3 点指针）浮于手机前景右下角
 */
val ForegroundAutoLockIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "ForegroundAutoLock",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 1. 后层竖屏手机轮廓 (x: 2.4..13.4, y: 2.0..20.8)，右下角沿圆心 (16.4, 16.4) R=6.5 弧形真实裁切让位
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            // 外轮廓顺时针：顶边 -> 右竖边至 y=10.63 -> 透明裁切月牙弧至底边 x=11.62 -> 左底圆角 -> 左竖边 -> 左顶圆角
            moveTo(4.6f, 2.0f)
            lineTo(11.2f, 2.0f)
            curveTo(12.415f, 2.0f, 13.4f, 2.985f, 13.4f, 4.2f)
            lineTo(13.4f, 10.63f)
            arcTo(
                horizontalEllipseRadius = 6.5f,
                verticalEllipseRadius = 6.5f,
                theta = 0f,
                isMoreThanHalf = false,
                isPositiveArc = false,
                x1 = 11.62f,
                y1 = 20.8f
            )
            lineTo(4.6f, 20.8f)
            curveTo(3.385f, 20.8f, 2.4f, 19.815f, 2.4f, 18.6f)
            lineTo(2.4f, 4.2f)
            curveTo(2.4f, 2.985f, 3.385f, 2.0f, 4.6f, 2.0f)
            close()

            // 内屏空腔挖空 (x: 4.1..11.7, y: 4.3..17.9)，同样在右下象限沿 R=7.75 内缩避让保证右下边框完整闭合
            moveTo(4.9f, 4.3f)
            lineTo(10.9f, 4.3f)
            curveTo(11.34f, 4.3f, 11.7f, 4.66f, 11.7f, 5.1f)
            lineTo(11.7f, 10.22f)
            arcTo(
                horizontalEllipseRadius = 7.75f,
                verticalEllipseRadius = 7.75f,
                theta = 0f,
                isMoreThanHalf = false,
                isPositiveArc = false,
                x1 = 8.80f,
                y1 = 17.9f
            )
            lineTo(4.9f, 17.9f)
            curveTo(4.46f, 17.9f, 4.1f, 17.54f, 4.1f, 17.1f)
            lineTo(4.1f, 5.1f)
            curveTo(4.1f, 4.66f, 4.46f, 4.3f, 4.9f, 4.3f)
            close()

            // 顶部听筒胶囊镂空
            addRoundedRect(6.5f, 2.85f, 9.3f, 3.55f, 0.35f)
            // 底部指示短条镂空
            addRoundedRect(6.4f, 19.0f, 9.4f, 19.75f, 0.37f)
        }

        // 2. 前景完整倒计时秒表：顶部表冠 + 完整圆形实心表盘 (16.4, 16.4, R=5.15) + 内镂空圆润倒计时指针
        path(fill = fill) {
            // 表冠横帽
            addRoundedRect(14.7f, 8.95f, 18.1f, 10.2f, 0.62f)
            // 表冠连接颈
            addRoundedRect(15.75f, 9.9f, 17.05f, 11.6f, 0.3f)
        }
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            addCircleClockwise(16.4f, 16.4f, 5.15f)
            // 表盘内倒计时指针（12 点竖针 -> 圆心 -> 3 点横针，圆头粗壮清晰）
            addStopwatchHandsCutout(16.4f, 16.4f)
        }
    }.build()
}

/**
 * 后台自动锁定专属矢量图标（24x24 视口，单色几何负空间透底风格）：
 * - 偏左上完整无断口竖屏手机占据前景层
 * - 同款倒计时秒表置于手机背后右下角，左侧沿手机右外缘外扩 1.3f 做真实透明垂直切口，完整露出表冠、圆心指针与右侧表盘
 */
val BackgroundAutoLockIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "BackgroundAutoLock",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 1. 前景完整竖屏手机轮廓 (x: 2.4..13.4, y: 2.0..20.8)，完全闭合不被遮挡
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            addRoundedRect(2.4f, 2.0f, 13.4f, 20.8f, 2.2f)
            // 屏幕内腔挖空 (x: 4.1..11.7, y: 4.3..17.9)
            addRoundedRect(4.1f, 4.3f, 11.7f, 17.9f, 0.8f)
            // 顶部听筒胶囊镂空
            addRoundedRect(6.5f, 2.85f, 9.3f, 3.55f, 0.35f)
            // 底部指示短条镂空
            addRoundedRect(6.4f, 19.0f, 9.4f, 19.75f, 0.37f)
        }

        // 2. 背景层倒计时秒表（顶部表冠位于 x: 14.7..18.1 完整露出）
        path(fill = fill) {
            addRoundedRect(14.7f, 8.95f, 18.1f, 10.2f, 0.62f)
            addRoundedRect(15.75f, 9.9f, 17.05f, 11.6f, 0.3f)
        }
        // 秒表表盘 (16.4, 16.4, R=5.15) 左侧被手机外缘 x=13.4 + 1.30 = 14.70 透明切缝整齐遮挡
        // 圆与 x=14.70 交点：dy = sqrt(5.15^2 - 1.70^2) = 4.861 -> yTop = 11.539, yBot = 21.261
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(14.70f, 11.54f)
            arcTo(
                horizontalEllipseRadius = 5.15f,
                verticalEllipseRadius = 5.15f,
                theta = 0f,
                isMoreThanHalf = true,
                isPositiveArc = true,
                x1 = 14.70f,
                y1 = 21.26f
            )
            lineTo(14.70f, 11.54f)
            close()

            // 同款内镂空圆润倒计时指针（位于 x >= 15.72，完全露在切缝右侧，清晰可读）
            addStopwatchHandsCutout(16.4f, 16.4f)
        }
    }.build()
}

private fun PathBuilder.addStopwatchHandsCutout(cx: Float, cy: Float) {
    // 一体化圆头 L 形指针：12 点方向 (cy - 2.95) 至圆心，再向右至 3 点方向 (cx + 2.65)，线宽 1.36f
    val halfW = 0.68f
    moveTo(cx - halfW, cy - 2.45f)
    curveTo(cx - halfW, cy - 3.05f, cx + halfW, cy - 3.05f, cx + halfW, cy - 2.45f)
    lineTo(cx + halfW, cy - halfW)
    lineTo(cx + 2.25f, cy - halfW)
    curveTo(cx + 2.85f, cy - halfW, cx + 2.85f, cy + halfW, cx + 2.25f, cy + halfW)
    lineTo(cx - 0.12f, cy + halfW)
    curveTo(cx - halfW, cy + halfW, cx - halfW, cy + 0.12f, cx - halfW, cy - 0.12f)
    close()
}

private fun PathBuilder.addCircleClockwise(cx: Float, cy: Float, r: Float) {
    val k = r * 0.55228475f
    moveTo(cx, cy - r)
    curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
    curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
    curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
    curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
    close()
}

private fun PathBuilder.addRoundedRect(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    radius: Float
) {
    val k = radius * 0.55228475f
    moveTo(left + radius, top)
    lineTo(right - radius, top)
    curveTo(right - radius + k, top, right, top + radius - k, right, top + radius)
    lineTo(right, bottom - radius)
    curveTo(right, bottom - radius + k, right - radius + k, bottom, right - radius, bottom)
    lineTo(left + radius, bottom)
    curveTo(left + radius - k, bottom, left, bottom - radius + k, left, bottom - radius)
    lineTo(left, top + radius)
    curveTo(left, top + radius - k, left + radius - k, top, left + radius, top)
    close()
}
