package dev.ponkotuapps.picTsumu.common.ui.save

import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.MAX_DISPLAY_IMAGE_EDGE
import dev.ponkotuapps.picTsumu.common.model.MAX_PREVIEW_PIXELS
import dev.ponkotuapps.picTsumu.common.model.ProjectTable

/** 画面寸法・画素数上限とプレビューの画素に影響する入力を識別する。タブ切替や保存名は含めない。 */
@ConsistentCopyVisibility
data class PreviewRequestKey private constructor(
    val layout: ProjectTable,
    val width: Int,
    val height: Int,
    val options: LayoutOptions,
    val maxPixels: Long,
) {
    companion object {
        /** 保存形式・圧縮品質・保存名・保存先・リビジョンは固定品質WebPのプレビューに影響しない。 */
        fun create(
            table: ProjectTable,
            width: Int,
            height: Int,
            options: LayoutOptions,
            maxPixels: Long = DEFAULT_PREVIEW_MAX_PIXELS
        ): PreviewRequestKey =
            PreviewRequestKey(
                table.copy(
                    revision = 0,
                    pendingCellDefaults = null,
                    output = table.output.copy(
                        nameTemplate = "PicTsumu",
                        androidRelativeFolder = "",
                        format = ProjectTable.OutputFormat.PNG,
                        jpegQuality = 92,
                        webpQuality = 90,
                        pngCompressionLevel = null,
                    )
                ),
                width.coerceAtMost(MAX_DISPLAY_IMAGE_EDGE),
                height.coerceAtMost(MAX_DISPLAY_IMAGE_EDGE),
                options,
                maxPixels.coerceAtMost(MAX_PREVIEW_PIXELS),
            )
    }
}
