package com.jc.laclave.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 全局正方形 PA/SS 矢量图标（24x24 视口，与 TotpBadgeIcon 同源无衬线宽体 2x2 几何轮廓）：
 * - 上排 "PA" (P: 2.0..10.8 中心 6.4，A: 12.0..22.0 中心 17.0)
 * - 下排 "SS" 严格按列对齐上方 P 与 A（左 S: 1.85..10.75 中心 6.30，右 S: 12.55..21.45 中心 17.00）
 */
val PasskeyBadgeIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "PasskeyBadge",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 上左：P (x: 2.0..10.8, y: 2.0..10.8, 中心 6.4)
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(2.0f, 2.0f)
            lineTo(6.9f, 2.0f)
            curveTo(9.25f, 2.0f, 10.8f, 3.22f, 10.8f, 5.2f)
            curveTo(10.8f, 7.18f, 9.25f, 8.4f, 6.9f, 8.4f)
            lineTo(4.45f, 8.4f)
            lineTo(4.45f, 10.8f)
            lineTo(2.0f, 10.8f)
            close()
            // P 内孔
            moveTo(4.45f, 4.12f)
            lineTo(4.45f, 6.28f)
            lineTo(6.7f, 6.28f)
            curveTo(7.75f, 6.28f, 8.35f, 5.86f, 8.35f, 5.2f)
            curveTo(8.35f, 4.54f, 7.75f, 4.12f, 6.7f, 4.12f)
            close()
        }

        // 上右：A (x: 12.0..22.0, y: 2.0..10.8, 中心 17.0)
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(15.65f, 2.0f)
            lineTo(18.35f, 2.0f)
            lineTo(22.0f, 10.8f)
            lineTo(19.45f, 10.8f)
            lineTo(18.75f, 8.95f)
            lineTo(15.25f, 8.95f)
            lineTo(14.55f, 10.8f)
            lineTo(12.0f, 10.8f)
            close()
            // A 内孔
            moveTo(17.0f, 4.25f)
            lineTo(15.95f, 7.0f)
            lineTo(18.05f, 7.0f)
            close()
        }

        // 下排双 S (左 x: 1.85..10.75 对齐 P；右 dx=10.70 -> x: 12.55..21.45 中心 17.0 对齐 A)
        for (dx in floatArrayOf(0f, 10.70f)) {
            path(fill = fill) {
                moveTo(10.50f + dx, 15.6f)
                lineTo(8.20f + dx, 15.98f)
                curveTo(8.05f + dx, 15.25f, 7.40f + dx, 14.88f, 6.30f + dx, 14.88f)
                curveTo(5.18f + dx, 14.88f, 4.52f + dx, 15.2f, 4.52f + dx, 15.72f)
                curveTo(4.52f + dx, 16.22f, 4.98f + dx, 16.48f, 6.68f + dx, 16.82f)
                curveTo(9.28f + dx, 17.34f, 10.75f + dx, 18.08f, 10.75f + dx, 19.55f)
                curveTo(10.75f + dx, 21.2f, 9.10f + dx, 22.15f, 6.40f + dx, 22.15f)
                curveTo(3.65f + dx, 22.15f, 2.05f + dx, 21.18f, 1.85f + dx, 19.45f)
                lineTo(4.20f + dx, 19.08f)
                curveTo(4.36f + dx, 19.9f, 5.12f + dx, 20.32f, 6.40f + dx, 20.32f)
                curveTo(7.56f + dx, 20.32f, 8.30f + dx, 19.96f, 8.30f + dx, 19.42f)
                curveTo(8.30f + dx, 18.88f, 7.80f + dx, 18.62f, 6.05f + dx, 18.28f)
                curveTo(3.48f + dx, 17.78f, 1.98f + dx, 17.05f, 1.98f + dx, 15.68f)
                curveTo(1.98f + dx, 14.08f, 3.65f + dx, 13.05f, 6.30f + dx, 13.05f)
                curveTo(8.78f + dx, 13.05f, 10.25f + dx, 13.95f, 10.50f + dx, 15.6f)
                close()
            }
        }
    }.build()
}

/**
 * 未关联/解除关联 Passkey 对角斜线矢量图标：在 PA/SS 基础上叠加与 TotpOffBadgeIcon 同款斜杠及留白断口
 */
val PasskeyOffBadgeIcon: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ImageVector.Builder(
        name = "PasskeyOffBadge",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        val fill = SolidColor(Color.Black)

        // 上左 P（右上拱部与左下立柱分别留出对角斜杠断口）
        path(fill = fill) {
            moveTo(4.7f, 2.0f)
            lineTo(6.9f, 2.0f)
            curveTo(9.25f, 2.0f, 10.8f, 3.22f, 10.8f, 5.2f)
            curveTo(10.8f, 6.28f, 10.3f, 7.12f, 9.45f, 7.65f)
            lineTo(7.72f, 5.92f)
            curveTo(8.14f, 5.74f, 8.35f, 5.5f, 8.35f, 5.2f)
            curveTo(8.35f, 4.54f, 7.75f, 4.12f, 6.7f, 4.12f)
            lineTo(5.92f, 4.12f)
            close()
            // P 左下立柱（避开对角斜杠）
            moveTo(2.0f, 4.85f)
            lineTo(4.45f, 7.3f)
            lineTo(4.45f, 10.8f)
            lineTo(2.0f, 10.8f)
            close()
        }

        // 上右 A（主体完整，左下角微让对角斜杠断口）
        path(fill = fill, pathFillType = PathFillType.EvenOdd) {
            moveTo(15.65f, 2.0f)
            lineTo(18.35f, 2.0f)
            lineTo(22.0f, 10.8f)
            lineTo(19.45f, 10.8f)
            lineTo(18.75f, 8.95f)
            lineTo(15.25f, 8.95f)
            lineTo(14.55f, 10.8f)
            lineTo(12.9f, 10.8f)
            lineTo(12.55f, 9.45f)
            close()
            moveTo(17.0f, 4.25f)
            lineTo(15.95f, 7.0f)
            lineTo(18.05f, 7.0f)
            close()
        }

        // 下左 S（与 PasskeyBadgeIcon 左 S 严格同坐标，远离对角线完整保留）
        path(fill = fill) {
            moveTo(10.50f, 15.6f)
            lineTo(8.20f, 15.98f)
            curveTo(8.05f, 15.25f, 7.40f, 14.88f, 6.30f, 14.88f)
            curveTo(5.18f, 14.88f, 4.52f, 15.2f, 4.52f, 15.72f)
            curveTo(4.52f, 16.22f, 4.98f, 16.48f, 6.68f, 16.82f)
            curveTo(9.28f, 17.34f, 10.75f, 18.08f, 10.75f, 19.55f)
            curveTo(10.75f, 21.2f, 9.10f, 22.15f, 6.40f, 22.15f)
            curveTo(3.65f, 22.15f, 2.05f, 21.18f, 1.85f, 19.45f)
            lineTo(4.20f, 19.08f)
            curveTo(4.36f, 19.9f, 5.12f, 20.32f, 6.40f, 20.32f)
            curveTo(7.56f, 20.32f, 8.30f, 19.96f, 8.30f, 19.42f)
            curveTo(8.30f, 18.88f, 7.80f, 18.62f, 6.05f, 18.28f)
            curveTo(3.48f, 17.78f, 1.98f, 17.05f, 1.98f, 15.68f)
            curveTo(1.98f, 14.08f, 3.65f, 13.05f, 6.30f, 13.05f)
            curveTo(8.78f, 13.05f, 10.25f, 13.95f, 10.50f, 15.6f)
            close()
        }

        // 下右 S（与 PasskeyBadgeIcon 右 S 严格同坐标 x: 12.55..21.45 中心 17.0 对齐 A，避开对角斜杠）
        path(fill = fill) {
            // 右上半弧（位于斜杠上方）
            moveTo(15.20f, 13.15f)
            curveTo(15.80f, 13.08f, 16.40f, 13.05f, 17.00f, 13.05f)
            curveTo(19.48f, 13.05f, 20.95f, 13.95f, 21.20f, 15.6f)
            lineTo(18.90f, 15.98f)
            curveTo(18.75f, 15.25f, 18.10f, 14.88f, 17.00f, 14.88f)
            curveTo(16.74f, 14.88f, 16.52f, 14.90f, 16.32f, 14.94f)
            close()
            // 右侧中下腹突出角（位于斜杠上方）
            moveTo(18.92f, 17.15f)
            curveTo(20.62f, 17.60f, 21.45f, 18.35f, 21.45f, 19.55f)
            curveTo(21.45f, 19.78f, 21.42f, 20.00f, 21.34f, 20.20f)
            lineTo(19.08f, 17.94f)
            close()
            // 左下半弧（位于斜杠下方）
            moveTo(12.55f, 19.45f)
            lineTo(14.90f, 19.08f)
            curveTo(15.06f, 19.9f, 15.82f, 20.32f, 17.10f, 20.32f)
            curveTo(17.64f, 20.32f, 18.08f, 20.22f, 18.42f, 20.06f)
            lineTo(19.88f, 21.52f)
            curveTo(19.12f, 21.94f, 18.12f, 22.15f, 17.10f, 22.15f)
            curveTo(14.35f, 22.15f, 12.75f, 21.18f, 12.55f, 19.45f)
            close()
        }

        // 左上至右下对角斜杠（与 TotpOffBadgeIcon 1:1 同款几何）
        path(fill = fill) {
            moveTo(1.7f, 2.95f)
            lineTo(2.95f, 1.7f)
            lineTo(22.3f, 21.05f)
            lineTo(21.05f, 22.3f)
            close()
        }
    }.build()
}
