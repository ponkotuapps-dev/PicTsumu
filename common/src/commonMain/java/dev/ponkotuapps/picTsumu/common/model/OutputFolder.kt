package dev.ponkotuapps.picTsumu.common.model

internal const val MAX_OUTPUT_FOLDER_LENGTH = 1024
private const val MAX_COMPONENT_BYTES = 255

/** Path below Android Pictures; an empty value selects Pictures itself. */
fun validAndroidOutputFolder(folder: String): Boolean {
    if (folder.isEmpty()) return true
    if (folder.length > MAX_OUTPUT_FOLDER_LENGTH || folder.startsWith('/') || folder.endsWith('/') || '\\' in folder) {
        return false
    }
    return folder.split('/').all { part ->
        part.isNotBlank() && part != "." && part != ".." && !part.endsWith(' ') && !part.endsWith('.') &&
            part.encodeToByteArray().size <= MAX_COMPONENT_BYTES &&
            part.none { it.isISOControl() || it in "<>:\"|?*" }
    }
}
