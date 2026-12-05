package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.unit.IntSize
import dev.ponkotuapps.picTsumu.common.model.MAX_DISPLAY_IMAGE_EDGE

/** プラットフォーム固有の表示構成。画面寸法はディスプレイの変更に応じて更新する。 */
data class AppPlatformConfig(
    val previewScreenSize: IntSize = IntSize(MAX_DISPLAY_IMAGE_EDGE, MAX_DISPLAY_IMAGE_EDGE),
    val showDesktopOutputFolder: Boolean = false,
    val showAndroidOutputFolder: Boolean = false,
)
