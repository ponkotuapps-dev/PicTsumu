package dev.ponkotuapps.picTsumu.common.model

/** Path below Android Pictures; an empty value selects Pictures itself. */
fun validAndroidOutputFolder(folder: String): Boolean {
    if (folder.isEmpty()) return true
    if (folder.length > 1024 || folder.startsWith('/') || folder.endsWith('/') || '\\' in folder) return false
    return folder.split('/').all { part ->
        part.isNotBlank() && part != "." && part != ".." && !part.endsWith(' ') && !part.endsWith('.') &&
            part.encodeToByteArray().size <= 255 &&
            part.none { it.code < 32 || it.code in 127..159 || it in "<>:\"|?*" }
    }
}
