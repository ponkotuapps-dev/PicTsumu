package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import dev.ponkotuapps.picTsumu.common.model.MAX_THUMBNAIL_EDGE
import dev.ponkotuapps.picTsumu.common.model.MAX_THUMBNAIL_FILE_BYTES
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.IOException

/** 管理サムネイルを寸法とファイルサイズを検査して読み込む。 */
internal fun loadAndroidThumbnail(imageFile: String): ImageBitmap? {
    val file = File("$imageFile.thum")
    if (!file.isFile) return null
    if (file.length() !in 1..MAX_THUMBNAIL_FILE_BYTES) throw IOException("Invalid thumbnail size: $file")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth !in 1..MAX_THUMBNAIL_EDGE || bounds.outHeight !in 1..MAX_THUMBNAIL_EDGE) throw IOException("Invalid thumbnail dimensions: $file")
    return (BitmapFactory.decodeFile(file.absolutePath) ?: throw IOException("Cannot decode thumbnail: $file")).asImageBitmap()
}
