package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Grant the recipient read access only to the selected published image. */
internal fun publishedImageIntent(
    context: Context,
    image: PublishedImage,
    share: Boolean,
): Intent {
    val uri = when (image.uri.scheme) {
        "content" -> image.uri
        "file" -> FileProvider.getUriForFile(context, "${context.packageName}.saved-images", File(requireNotNull(image.uri.path)))
        else -> throw IllegalArgumentException("Unsupported output URI")
    }
    val mime = when (image.displayName.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> throw IllegalArgumentException("Unsupported output image format")
    }
    return Intent(if (share) Intent.ACTION_SEND else Intent.ACTION_VIEW).apply {
        if (share) { type = mime; putExtra(Intent.EXTRA_STREAM, uri) } else setDataAndType(uri, mime)
        clipData = ClipData.newRawUri("image", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
