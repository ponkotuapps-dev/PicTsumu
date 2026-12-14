package dev.ponkotuapps.picTsumu.common.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Google Material Symbols Outlined pan_tool, 24dp (Apache License 2.0).
 * https://fonts.gstatic.com/render/v1/Material+Symbols+Outlined/24dp/pan_tool.kt?var=opsz,wght,FILL,GRAD@24,400,0,0
 */
internal val PanToolIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "pan_tool",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
        .apply {
            path(
                fill = SolidColor(Color.Black),
                fillAlpha = 1f,
                stroke = null,
                strokeAlpha = 1f,
                strokeLineWidth = 1f,
                strokeLineCap = StrokeCap.Butt,
                strokeLineJoin = StrokeJoin.Bevel,
                strokeLineMiter = 1f,
                pathFillType = PathFillType.Companion.NonZero,
            ) {
                moveTo(10.05f, 23f)
                quadTo(9.3f, 23f, 8.65f, 22.66f)
                reflectiveQuadTo(7.58f, 21.7f)
                lineTo(1.2f, 12.38f)
                lineTo(1.8f, 11.8f)
                quadTo(2.28f, 11.33f, 2.93f, 11.25f)
                reflectiveQuadToRelative(1.18f, 0.3f)
                lineTo(7f, 13.58f)
                verticalLineTo(4f)
                quadTo(7f, 3.57f, 7.29f, 3.29f)
                reflectiveQuadTo(8f, 3f)
                reflectiveQuadTo(8.71f, 3.29f)
                reflectiveQuadTo(9f, 4f)
                verticalLineTo(17.43f)
                lineTo(5.3f, 14.83f)
                lineToRelative(3.92f, 5.73f)
                quadToRelative(0.13f, 0.2f, 0.35f, 0.32f)
                reflectiveQuadTo(10.05f, 21f)
                horizontalLineToRelative(3.47f)
                horizontalLineTo(17f)
                quadToRelative(0.82f, 0f, 1.41f, -0.59f)
                reflectiveQuadTo(19f, 19f)
                verticalLineTo(5f)
                quadTo(19f, 4.57f, 19.29f, 4.29f)
                reflectiveQuadTo(20f, 4f)
                quadToRelative(0.43f, 0f, 0.71f, 0.29f)
                reflectiveQuadTo(21f, 5f)
                verticalLineTo(19f)
                quadToRelative(0f, 1.65f, -1.17f, 2.82f)
                reflectiveQuadTo(17f, 23f)
                horizontalLineTo(10.05f)
                close()
                moveTo(11f, 12f)
                verticalLineTo(2f)
                quadTo(11f, 1.57f, 11.29f, 1.29f)
                reflectiveQuadTo(12f, 1f)
                reflectiveQuadToRelative(0.71f, 0.29f)
                reflectiveQuadTo(13f, 2f)
                verticalLineTo(12f)
                horizontalLineTo(11f)
                close()
                moveToRelative(4f, 0f)
                verticalLineTo(3f)
                quadTo(15f, 2.57f, 15.29f, 2.29f)
                reflectiveQuadTo(16f, 2f)
                quadToRelative(0.43f, 0f, 0.71f, 0.29f)
                reflectiveQuadTo(17f, 3f)
                verticalLineToRelative(9f)
                horizontalLineTo(15f)
                close()
                moveToRelative(-2.85f, 4.5f)
                close()
            }
        }
        .build()
}
