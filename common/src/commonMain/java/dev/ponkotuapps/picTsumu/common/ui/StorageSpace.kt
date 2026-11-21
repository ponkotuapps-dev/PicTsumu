package dev.ponkotuapps.picTsumu.common.ui

/** Formats an available-byte count without implying an estimate of the required space. */
internal fun formatStorageSpace(bytes: Long): String {
    require(bytes >= 0)
    val mib = 1L shl 20
    val gib = 1L shl 30
    val tib = 1L shl 40
    val (unit, label) = when {
        bytes >= tib -> tib to "TiB"
        bytes >= gib -> gib to "GiB"
        bytes >= mib -> mib to "MiB"
        else -> return "$bytes B"
    }
    val whole = bytes / unit
    val tenth = (bytes % unit) * 10 / unit
    return if (tenth == 0L) "$whole $label" else "$whole.$tenth $label"
}

/** Pending and confirmed-full checks block saving; an unavailable measurement remains unknown. */
internal fun canSaveWithWorkSpace(checkRequired: Boolean, result: Result<Long>?): Boolean =
    !checkRequired || (result != null && result.getOrNull() != 0L)

/** A selected directory explicitly reported invalid cannot be used as an output. */
internal fun canSaveWithDestinationSpace(checkRequired: Boolean, result: Result<Long>?): Boolean =
    !checkRequired || (canSaveWithWorkSpace(true, result) && result?.exceptionOrNull() !is IllegalArgumentException)

/** プレビューが必要な場合は生成済みで、処理中・エラー状態ではないことを確認する。 */
internal fun canSaveWithPreview(required: Boolean, requested: Boolean, loading: Boolean, error: String?, hasImage: Boolean): Boolean =
    !required || (requested && !loading && error == null && hasImage)
