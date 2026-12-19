package com.jc.laclave.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 开放格式导出专属矢量图标（24x24 视口，平面圆角几何风格）：
 * 上方三个圆角实心应用方块 + 中间圆角实心向上箭头 + 底部短托线
 */
val OpenFormatExportIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "OpenFormatExport",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 上方三个代表外部应用的圆角实心方块 (5.6 x 5.4, r = 1.55)
        path(fill = fill) {
            addRoundedRect(2.0f, 1.9f, 7.6f, 7.3f, 1.55f)
            addRoundedRect(9.2f, 1.9f, 14.8f, 7.3f, 1.55f)
            addRoundedRect(16.4f, 1.9f, 22.0f, 7.3f, 1.55f)
        }

        // 中间居中实心圆角向上箭头 (y: 9.2 .. 18.4)
        path(fill = fill) {
            moveTo(11.1f, 9.75f)
            quadTo(12.0f, 8.85f, 12.9f, 9.75f)
            lineTo(16.75f, 13.6f)
            quadTo(17.4f, 14.25f, 16.95f, 14.9f)
            quadTo(16.6f, 15.25f, 16.0f, 15.25f)
            lineTo(13.55f, 15.25f)
            lineTo(13.55f, 17.2f)
            quadTo(13.55f, 18.4f, 12.35f, 18.4f)
            lineTo(11.65f, 18.4f)
            quadTo(10.45f, 18.4f, 10.45f, 17.2f)
            lineTo(10.45f, 15.25f)
            lineTo(8.0f, 15.25f)
            quadTo(7.4f, 15.25f, 7.05f, 14.9f)
            quadTo(6.6f, 14.25f, 7.25f, 13.6f)
            close()
        }

        // 底部居中圆角短托线 (x: 5.5 .. 18.5, y: 20.1 .. 22.1)
        path(fill = fill) {
            addRoundedRect(5.5f, 20.1f, 18.5f, 22.1f, 1.0f)
        }
    }.build()
}

/**
 * 导入第三方密码本专属矢量图标（24x24 视口，平面圆角几何风格）：
 * 上方三个圆角实心应用方块 + 中间圆角实心向下箭头 + 底部短托线
 */
val ThirdPartyImportIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "ThirdPartyImport",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 上方三个代表外部应用的圆角实心方块 (5.6 x 5.4, r = 1.55)
        path(fill = fill) {
            addRoundedRect(2.0f, 1.9f, 7.6f, 7.3f, 1.55f)
            addRoundedRect(9.2f, 1.9f, 14.8f, 7.3f, 1.55f)
            addRoundedRect(16.4f, 1.9f, 22.0f, 7.3f, 1.55f)
        }

        // 中间居中实心圆角向下箭头 (y: 9.2 .. 18.4)
        path(fill = fill) {
            moveTo(11.65f, 9.2f)
            lineTo(12.35f, 9.2f)
            quadTo(13.55f, 9.2f, 13.55f, 10.4f)
            lineTo(13.55f, 12.35f)
            lineTo(16.0f, 12.35f)
            quadTo(16.6f, 12.35f, 16.95f, 12.7f)
            quadTo(17.4f, 13.35f, 16.75f, 14.0f)
            lineTo(12.9f, 17.85f)
            quadTo(12.0f, 18.75f, 11.1f, 17.85f)
            lineTo(7.25f, 14.0f)
            quadTo(6.6f, 13.35f, 7.05f, 12.7f)
            quadTo(7.4f, 12.35f, 8.0f, 12.35f)
            lineTo(10.45f, 12.35f)
            lineTo(10.45f, 10.4f)
            quadTo(10.45f, 9.2f, 11.65f, 9.2f)
            close()
        }

        // 底部居中圆角短托线 (x: 5.5 .. 18.5, y: 20.1 .. 22.1)
        path(fill = fill) {
            addRoundedRect(5.5f, 20.1f, 18.5f, 22.1f, 1.0f)
        }
    }.build()
}

/**
 * TOTP 自动复制到剪贴板专属矢量图标（24x24 视口）：
 * 1:1 复刻标准圆角叠页复制外轮廓，在前层矩形内腔正中嵌入上下等距的无衬线大写字母 A
 */
val AutoCopyIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "AutoCopyBadge",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 后层左/上圆角叠页 (精确对齐标准 Rounded ContentCopy 外轮廓)
        path(fill = fill) {
            moveTo(15.0f, 1.0f)
            horizontalLineTo(4.0f)
            curveTo(2.9f, 1.0f, 2.0f, 1.9f, 2.0f, 3.0f)
            verticalLineTo(16.0f)
            curveTo(2.0f, 16.55f, 2.45f, 17.0f, 3.0f, 17.0f)
            curveTo(3.55f, 17.0f, 4.0f, 16.55f, 4.0f, 16.0f)
            verticalLineTo(4.0f)
            curveTo(4.0f, 3.45f, 4.45f, 3.0f, 5.0f, 3.0f)
            horizontalLineTo(15.0f)
            curveTo(15.55f, 3.0f, 16.0f, 2.55f, 16.0f, 2.0f)
            curveTo(16.0f, 1.45f, 15.55f, 1.0f, 15.0f, 1.0f)
            close()
        }

        // 前层圆角空心矩形框 (外框 x: 6..21, y: 5..23；内腔 x: 8..19, y: 7..21)
        path(fill = fill) {
            // 外轮廓（顺时针）
            moveTo(19.0f, 5.0f)
            horizontalLineTo(8.0f)
            curveTo(6.9f, 5.0f, 6.0f, 5.9f, 6.0f, 7.0f)
            verticalLineTo(21.0f)
            curveTo(6.0f, 22.1f, 6.9f, 23.0f, 8.0f, 23.0f)
            horizontalLineTo(19.0f)
            curveTo(20.1f, 23.0f, 21.0f, 22.1f, 21.0f, 21.0f)
            verticalLineTo(7.0f)
            curveTo(21.0f, 5.9f, 20.1f, 5.0f, 19.0f, 5.0f)
            close()
            // 内腔挖空（逆时针，圆角半径 1.0）
            moveTo(19.0f, 20.0f)
            curveTo(19.0f, 20.55f, 18.55f, 21.0f, 18.0f, 21.0f)
            horizontalLineTo(9.0f)
            curveTo(8.45f, 21.0f, 8.0f, 20.55f, 8.0f, 20.0f)
            verticalLineTo(8.0f)
            curveTo(8.0f, 7.45f, 8.45f, 7.0f, 9.0f, 7.0f)
            horizontalLineTo(18.0f)
            curveTo(18.55f, 7.0f, 19.0f, 7.45f, 19.0f, 8.0f)
            close()
        }

        // 内腔正中无衬线实心大写字母 A (x: 10.1..16.9, 居中于 13.5；y: 10.2..17.8, 上下内边距均为 3.2)
        path(fill = fill) {
            // A 外轮廓（顺时针）
            moveTo(12.68f, 10.2f)
            lineTo(14.32f, 10.2f)
            lineTo(16.9f, 17.8f)
            lineTo(15.22f, 17.8f)
            lineTo(14.68f, 16.05f)
            lineTo(12.32f, 16.05f)
            lineTo(11.78f, 17.8f)
            lineTo(10.1f, 17.8f)
            close()
            // A 内部三角孔（逆时针挖空）
            moveTo(12.72f, 14.72f)
            lineTo(14.28f, 14.72f)
            lineTo(13.5f, 12.15f)
            close()
        }
    }.build()
}

/**
 * 设置页配色专属矢量图标（24x24 视口，四周留 2dp 安全边距，单色实心支持外部 tint）：
 * - 偏左上方圆润 6 齿设置齿轮，右下象限以半径 ~6.7f 弧形路径真实裁切收口，留出 ~1.6f 透明负空间
 * - 右下角叠加简化版 3 孔圆润小调色盘，浅/深色底色下镂空过渡完全透底
 */
val SettingsPaletteIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "SettingsPalette",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 1. 偏左上方圆润 6 齿设置齿轮（EvenOdd 奇偶填充确保中心大圆孔绝对透明镂空；右下象限沿调色盘外扩 1.55f 弧线裁切）
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            // 起点：齿轮右侧与 1.55f 镂空弧交点 (15.55, 10.75)
            moveTo(15.55f, 10.75f)
            // 右上齿 (330°)
            lineTo(17.1f, 9.55f)
            quadTo(17.75f, 9.02f, 17.32f, 8.22f)
            lineTo(16.28f, 6.42f)
            quadTo(15.82f, 5.65f, 14.98f, 5.95f)
            lineTo(13.25f, 6.58f)
            // 齿谷至顶部齿 (270°)
            quadTo(12.52f, 6.08f, 11.75f, 5.82f)
            lineTo(11.42f, 3.88f)
            quadTo(11.26f, 3.0f, 10.35f, 3.0f)
            lineTo(8.85f, 3.0f)
            quadTo(7.94f, 3.0f, 7.78f, 3.88f)
            lineTo(7.45f, 5.82f)
            // 齿谷至左上齿 (210°)
            quadTo(6.68f, 6.08f, 5.95f, 6.58f)
            lineTo(4.22f, 5.95f)
            quadTo(3.38f, 5.65f, 2.92f, 6.42f)
            lineTo(1.88f, 8.22f)
            quadTo(1.45f, 9.02f, 2.1f, 9.55f)
            lineTo(3.62f, 10.75f)
            // 齿谷至左下齿 (150°)
            quadTo(3.55f, 11.35f, 3.62f, 11.95f)
            lineTo(2.1f, 13.15f)
            quadTo(1.45f, 13.68f, 1.88f, 14.48f)
            lineTo(2.92f, 16.28f)
            quadTo(3.38f, 17.05f, 4.22f, 16.75f)
            lineTo(5.95f, 16.12f)
            // 齿谷至底部齿 (90°)
            quadTo(6.68f, 16.62f, 7.45f, 16.88f)
            lineTo(7.78f, 18.82f)
            quadTo(7.94f, 19.7f, 8.85f, 19.7f)
            lineTo(10.35f, 19.7f)
            quadTo(10.95f, 19.7f, 11.22f, 19.25f)
            // 沿调色盘圆心 (16.7, 16.7) 外扩 1.55f（半径 6.75f）的真透明月牙负空间圆弧平滑收口
            arcTo(
                horizontalEllipseRadius = 6.75f,
                verticalEllipseRadius = 6.75f,
                theta = 0f,
                isMoreThanHalf = false,
                isPositiveArc = true,
                x1 = 15.55f,
                y1 = 10.75f
            )
            close()

            // 齿轮中心饱满圆孔（圆心 9.6, 11.35，半径 2.95，EvenOdd 绝对透底）
            addCircleCounterClockwise(9.6f, 11.35f, 2.95f)
        }

        // 2. 右下角简化圆润小调色盘（圆心 16.7, 16.7，外径 ~5.15，底部拇指弯钩 + 拱形排列颜料圆孔）
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(16.7f, 11.55f)
            curveTo(19.6f, 11.55f, 21.85f, 13.68f, 21.85f, 16.42f)
            curveTo(21.85f, 18.08f, 20.68f, 19.12f, 19.28f, 19.12f)
            lineTo(18.42f, 19.12f)
            curveTo(17.88f, 19.12f, 17.5f, 19.52f, 17.5f, 20.02f)
            curveTo(17.5f, 20.32f, 17.64f, 20.58f, 17.82f, 20.8f)
            curveTo(18.06f, 21.08f, 17.92f, 21.9f, 16.7f, 21.9f)
            curveTo(13.85f, 21.9f, 11.55f, 19.6f, 11.55f, 16.7f)
            curveTo(11.55f, 13.85f, 13.85f, 11.55f, 16.7f, 11.55f)
            close()

            // 沿调色盘上半弧均匀排列的 4 个圆润颜料小孔
            addCircleCounterClockwise(13.65f, 16.05f, 0.85f)
            addCircleCounterClockwise(15.35f, 13.95f, 0.85f)
            addCircleCounterClockwise(18.05f, 13.95f, 0.85f)
            addCircleCounterClockwise(19.75f, 16.05f, 0.85f)
        }
    }.build()
}

/**
 * 极简开源仓库标志单色矢量图标（24x24 视口，支持外部 tint）
 */
val GitHubMarkIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "GitHubMark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)
        path(fill = fill) {
            moveTo(12.0f, 2.0f)
            curveTo(6.48f, 2.0f, 2.0f, 6.59f, 2.0f, 12.25f)
            curveTo(2.0f, 16.78f, 4.87f, 20.62f, 8.84f, 21.98f)
            curveTo(9.34f, 22.07f, 9.52f, 21.76f, 9.52f, 21.49f)
            curveTo(9.52f, 21.25f, 9.51f, 20.61f, 9.51f, 19.77f)
            curveTo(6.73f, 20.39f, 6.14f, 18.4f, 6.14f, 18.4f)
            curveTo(5.68f, 17.22f, 5.03f, 16.9f, 5.03f, 16.9f)
            curveTo(4.12f, 16.27f, 5.1f, 16.28f, 5.1f, 16.28f)
            curveTo(6.1f, 16.35f, 6.63f, 17.34f, 6.63f, 17.34f)
            curveTo(7.52f, 18.9f, 8.97f, 18.45f, 9.54f, 18.19f)
            curveTo(9.63f, 17.53f, 9.89f, 17.08f, 10.17f, 16.82f)
            curveTo(7.95f, 16.56f, 5.62f, 15.69f, 5.62f, 11.78f)
            curveTo(5.62f, 10.67f, 6.01f, 9.76f, 6.65f, 9.05f)
            curveTo(6.55f, 8.79f, 6.2f, 7.75f, 6.75f, 6.35f)
            curveTo(6.75f, 6.35f, 7.59f, 6.07f, 9.5f, 7.39f)
            curveTo(10.3f, 7.16f, 11.15f, 7.05f, 12.0f, 7.04f)
            curveTo(12.85f, 7.05f, 13.7f, 7.16f, 14.5f, 7.39f)
            curveTo(16.41f, 6.07f, 17.25f, 6.35f, 17.25f, 6.35f)
            curveTo(17.8f, 7.75f, 17.45f, 8.79f, 17.35f, 9.05f)
            curveTo(17.99f, 9.76f, 18.38f, 10.67f, 18.38f, 11.78f)
            curveTo(18.38f, 15.7f, 16.04f, 16.56f, 13.82f, 16.81f)
            curveTo(14.18f, 17.13f, 14.5f, 17.75f, 14.5f, 18.71f)
            curveTo(14.5f, 20.08f, 14.49f, 21.18f, 14.49f, 21.49f)
            curveTo(14.49f, 21.76f, 14.67f, 22.08f, 15.18f, 21.98f)
            curveTo(19.14f, 20.62f, 22.0f, 16.78f, 22.0f, 12.25f)
            curveTo(22.0f, 6.59f, 17.52f, 2.0f, 12.0f, 2.0f)
            close()
        }
    }.build()
}

private fun PathBuilder.addCircleCounterClockwise(cx: Float, cy: Float, r: Float) {
    val k = r * 0.55228475f
    moveTo(cx, cy - r)
    curveTo(cx - k, cy - r, cx - r, cy - k, cx - r, cy)
    curveTo(cx - r, cy + k, cx - k, cy + r, cx, cy + r)
    curveTo(cx + k, cy + r, cx + r, cy + k, cx + r, cy)
    curveTo(cx + r, cy - k, cx + k, cy - r, cx, cy - r)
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
