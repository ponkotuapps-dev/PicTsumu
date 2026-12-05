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
 * Google Material Symbols Outlined play_arrow, 24dp, weight 400 (Apache License 2.0).
 * https://fonts.gstatic.com/render/v1/Material+Symbols+Outlined/24dp/play_arrow.kt?var=opsz,wght,FILL,GRAD@24,400,0,0
 */
internal val PlayArrowIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "play_arrow",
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
                moveTo(8f, 19f)
                verticalLineTo(5f)
                lineToRelative(11f, 7f)
                lineTo(8f, 19f)
                close()
                moveToRelative(2f, -7f)
                close()
                moveToRelative(0f, 3.35f)
                lineTo(15.25f, 12f)
                lineTo(10f, 8.65f)
                verticalLineToRelative(6.7f)
                close()
            }
        }
        .build()
}
