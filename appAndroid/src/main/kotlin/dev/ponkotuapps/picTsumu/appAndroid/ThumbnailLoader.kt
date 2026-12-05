package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.ponkotuapps.picTsumu.common.model.MAX_THUMBNAIL_EDGE
import dev.ponkotuapps.picTsumu.common.model.MAX_THUMBNAIL_FILE_BYTES
import dev.ponkotuapps.picTsumu.common.util.checkIo
import java.io.File
import java.io.IOException

/** 管理サムネイルを寸法とファイルサイズを検査して読み込む。 */
internal fun loadAndroidThumbnail(imageFile: String): ImageBitmap? {
    val file = File("$imageFile.thum")
    if (!file.isFile) return null
    checkIo(file.length() in 1..MAX_THUMBNAIL_FILE_BYTES) { "Invalid thumbnail size: $file" }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    checkIo(bounds.outWidth in 1..MAX_THUMBNAIL_EDGE && bounds.outHeight in 1..MAX_THUMBNAIL_EDGE) {
        "Invalid thumbnail dimensions: $file"
    }
    return (BitmapFactory.decodeFile(file.absolutePath) ?: throw IOException("Cannot decode thumbnail: $file"))
        .asImageBitmap()
}
