package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ClipData
import android.content.Intent

/** Grant the recipient read access only to the selected published image. */
internal fun publishedImageIntent(
    image: PublishedImage,
    share: Boolean,
): Intent {
    require(image.uri.scheme == "content") { "Unsupported output URI" }
    val uri = image.uri
    val mime = when (image.displayName.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> throw IllegalArgumentException("Unsupported output image format")
    }
    return Intent(if (share) Intent.ACTION_SEND else Intent.ACTION_VIEW).apply {
        if (share) {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
        } else {
            setDataAndType(uri, mime)
        }
        clipData = ClipData.newRawUri("image", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
