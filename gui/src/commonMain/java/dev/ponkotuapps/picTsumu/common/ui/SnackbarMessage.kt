package dev.ponkotuapps.picTsumu.common.ui

private const val MAX_SNACKBAR_LENGTH = 160
private const val ELLIPSIS_LENGTH = 3

/** 長い通知を短縮し、UTF-16 のサロゲートペアを分断しない。 */
internal fun shortSnackbarMessage(message: String): String {
    if (message.length <= MAX_SNACKBAR_LENGTH) return message
    var end = MAX_SNACKBAR_LENGTH - ELLIPSIS_LENGTH
    if (message[end - 1] in '\uD800'..'\uDBFF' && message[end] in '\uDC00'..'\uDFFF') end--
    return message.take(end) + "…"
}
