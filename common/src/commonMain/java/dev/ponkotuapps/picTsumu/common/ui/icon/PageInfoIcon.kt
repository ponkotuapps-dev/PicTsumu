package dev.ponkotuapps.picTsumu.common.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Google Material Symbols Outlined page_info, 24dp (Apache License 2.0).
 * https://fonts.gstatic.com/render/v1/Material+Symbols+Outlined/24dp/page_info.kt?var=opsz,wght,FILL,GRAD@24,400,0,0
 */
internal val PageInfoIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "page_info",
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
                moveTo(15.09f, 19.16f)
                quadTo(14f, 18.08f, 14f, 16.5f)
                reflectiveQuadToRelative(1.09f, -2.66f)
                reflectiveQuadToRelative(2.66f, -1.09f)
                reflectiveQuadToRelative(2.66f, 1.09f)
                quadToRelative(1.09f, 1.09f, 1.09f, 2.66f)
                reflectiveQuadToRelative(-1.09f, 2.66f)
                reflectiveQuadToRelative(-2.66f, 1.09f)
                quadToRelative(-1.57f, 0f, -2.66f, -1.09f)
                close()
                moveToRelative(3.9f, -1.43f)
                quadTo(19.5f, 17.23f, 19.5f, 16.5f)
                quadToRelative(0f, -0.72f, -0.51f, -1.24f)
                reflectiveQuadTo(17.75f, 14.75f)
                quadToRelative(-0.72f, 0f, -1.24f, 0.51f)
                quadTo(16f, 15.78f, 16f, 16.5f)
                reflectiveQuadToRelative(0.51f, 1.24f)
                quadToRelative(0.51f, 0.51f, 1.24f, 0.51f)
                quadToRelative(0.73f, 0f, 1.24f, -0.51f)
                close()
                moveTo(4f, 17.5f)
                verticalLineToRelative(-2f)
                horizontalLineToRelative(8f)
                verticalLineToRelative(2f)
                horizontalLineTo(4f)
                close()
                moveTo(3.59f, 10.16f)
                quadTo(2.5f, 9.07f, 2.5f, 7.5f)
                reflectiveQuadTo(3.59f, 4.84f)
                reflectiveQuadTo(6.25f, 3.75f)
                reflectiveQuadTo(8.91f, 4.84f)
                quadTo(10f, 5.93f, 10f, 7.5f)
                reflectiveQuadTo(8.91f, 10.16f)
                quadTo(7.83f, 11.25f, 6.25f, 11.25f)
                reflectiveQuadTo(3.59f, 10.16f)
                close()
                moveTo(7.49f, 8.74f)
                quadTo(8f, 8.23f, 8f, 7.5f)
                quadTo(8f, 6.77f, 7.49f, 6.26f)
                reflectiveQuadTo(6.25f, 5.75f)
                reflectiveQuadTo(5.01f, 6.26f)
                reflectiveQuadTo(4.5f, 7.5f)
                reflectiveQuadTo(5.01f, 8.74f)
                reflectiveQuadTo(6.25f, 9.25f)
                reflectiveQuadTo(7.49f, 8.74f)
                close()
                moveTo(12f, 8.5f)
                verticalLineToRelative(-2f)
                horizontalLineToRelative(8f)
                verticalLineToRelative(2f)
                horizontalLineTo(12f)
                close()
                moveToRelative(5.75f, 8f)
                close()
                moveTo(6.25f, 7.5f)
                close()
            }
        }
        .build()
}
