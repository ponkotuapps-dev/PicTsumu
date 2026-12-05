package dev.ponkotuapps.picTsumu.common.ui

/** プラットフォームの画像取り込み処理が報告する進捗と中断可否。 */
data class ImageImportProgress(
    val copiedBytes: Long? = null,
    val generatingThumbnail: Boolean = false,
    val thumbnailProgress: Pair<Long, Long>? = null,
    val cancelEnabled: Boolean = false,
)
