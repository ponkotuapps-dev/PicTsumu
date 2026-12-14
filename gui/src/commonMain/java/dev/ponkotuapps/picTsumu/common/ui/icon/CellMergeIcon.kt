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
 * Google Material Symbols Outlined cell_merge, 24dp (Apache License 2.0).
 * https://fonts.gstatic.com/render/v1/Material+Symbols+Outlined/24dp/cell_merge.kt?var=opsz,wght,FILL,GRAD@24,400,0,0
 */
internal val CellMergeIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "cell_merge",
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
                moveTo(3f, 21f)
                verticalLineTo(15f)
                horizontalLineTo(5f)
                verticalLineToRelative(4f)
                horizontalLineTo(9f)
                verticalLineToRelative(2f)
                horizontalLineTo(3f)
                close()
                moveToRelative(12f, 0f)
                verticalLineTo(19f)
                horizontalLineToRelative(4f)
                verticalLineTo(15f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(6f)
                horizontalLineTo(15f)
                close()
                moveTo(7.18f, 15.83f)
                lineTo(5.75f, 14.43f)
                lineTo(7.18f, 13f)
                horizontalLineTo(2f)
                verticalLineTo(11f)
                horizontalLineTo(7.18f)
                lineTo(5.75f, 9.57f)
                lineTo(7.18f, 8.17f)
                lineTo(11f, 12f)
                lineTo(7.18f, 15.83f)
                close()
                moveToRelative(9.65f, 0f)
                lineTo(13f, 12f)
                lineTo(16.83f, 8.17f)
                lineToRelative(1.43f, 1.4f)
                lineTo(16.83f, 11f)
                horizontalLineTo(22f)
                verticalLineToRelative(2f)
                horizontalLineTo(16.83f)
                lineToRelative(1.43f, 1.42f)
                lineToRelative(-1.43f, 1.4f)
                close()
                moveTo(3f, 9f)
                verticalLineTo(3f)
                horizontalLineTo(9f)
                verticalLineTo(5f)
                horizontalLineTo(5f)
                verticalLineTo(9f)
                horizontalLineTo(3f)
                close()
                moveTo(19f, 9f)
                verticalLineTo(5f)
                horizontalLineTo(15f)
                verticalLineTo(3f)
                horizontalLineToRelative(6f)
                verticalLineTo(9f)
                horizontalLineTo(19f)
                close()
            }
        }
        .build()
}
