package dev.ponkotuapps.picTsumu.common.ui

/** 取込み全体の進捗。コピー量は全画像の累計、完了枚数はサムネイル準備済みの画像数。 */
data class ImageImportProgress(
    val copiedBytes: Long? = null,
    val generatingThumbnail: Boolean = false,
    val thumbnailProgress: Pair<Long, Long>? = null,
    val cancelEnabled: Boolean = false,
    val completedImages: Int = 0,
    val totalImages: Int = 1,
    private val completedCopiedBytes: Long = 0L,
) {
    /** コピー元のバイト数は画像単位で通知されるので、準備済み画像分を加算する。 */
    fun copied(fileBytes: Long): ImageImportProgress =
        copy(copiedBytes = completedCopiedBytes + fileBytes)

    fun thumbnailStarted(fileBytes: Long): ImageImportProgress =
        copied(fileBytes).copy(generatingThumbnail = true)

    fun thumbnailRows(row: Long, total: Long): ImageImportProgress =
        if (generatingThumbnail) copy(thumbnailProgress = row to total) else this

    /** サムネイルまで準備できた時点を一枚の完了とし、バッチでは次の画像へ進む。 */
    fun imagePrepared(): ImageImportProgress {
        check(completedImages < totalImages)
        return copy(
            completedImages = completedImages + 1,
            completedCopiedBytes = checkNotNull(copiedBytes),
            generatingThumbnail = totalImages == 1 && generatingThumbnail,
            thumbnailProgress = thumbnailProgress.takeIf { totalImages == 1 },
        )
    }
}
