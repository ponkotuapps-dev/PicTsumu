package dev.ponkotuapps.picTsumu.common.ui

private const val MEBIBYTE = 1L shl 20
private const val GIBIBYTE = 1L shl 30
private const val TEBIBYTE = 1L shl 40
private const val DECIMAL_RADIX = 10

/** Formats an available-byte count without implying an estimate of the required space. */
internal fun formatStorageSpace(bytes: Long): String {
    require(bytes >= 0)
    val mib = MEBIBYTE
    val gib = GIBIBYTE
    val tib = TEBIBYTE
    val (unit, label) = when {
        bytes >= tib -> tib to "TiB"
        bytes >= gib -> gib to "GiB"
        bytes >= mib -> mib to "MiB"
        else -> return "$bytes B"
    }
    val whole = bytes / unit
    val tenth = (bytes % unit) * DECIMAL_RADIX / unit
    return if (tenth == 0L) "$whole $label" else "$whole.$tenth $label"
}
