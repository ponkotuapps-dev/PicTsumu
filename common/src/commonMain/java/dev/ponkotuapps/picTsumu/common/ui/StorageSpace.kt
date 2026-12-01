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
