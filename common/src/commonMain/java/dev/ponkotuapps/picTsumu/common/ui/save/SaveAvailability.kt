package dev.ponkotuapps.picTsumu.common.ui.save

/** Pending and confirmed-full checks block saving; an unavailable measurement remains unknown. */
internal fun canSaveWithWorkSpace(checkRequired: Boolean, result: Result<Long>?): Boolean =
    !checkRequired || (result != null && result.getOrNull() != 0L)

/** A selected directory explicitly reported invalid cannot be used as an output. */
internal fun canSaveWithDestinationSpace(checkRequired: Boolean, result: Result<Long>?): Boolean =
    !checkRequired || (canSaveWithWorkSpace(true, result) && result?.exceptionOrNull() !is IllegalArgumentException)

/** プレビューが必要な場合は生成済みで、処理中・エラー状態ではないことを確認する。 */
internal fun canSaveWithPreview(
    required: Boolean,
    requested: Boolean,
    loading: Boolean,
    error: String?,
    hasImage: Boolean
): Boolean =
    !required || (requested && !loading && error == null && hasImage)
