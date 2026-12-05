package dev.ponkotuapps.picTsumu.common.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** サムネイル生成時に取得した、EXIF の向きを反映した画像寸法。
 * @property sourceWidth 元画像の幅（ピクセル）。
 * @property sourceHeight 元画像の高さ（ピクセル）。
 * @property thumbnailWidth 生成したサムネイルの幅（ピクセル）。
 * @property thumbnailHeight 生成したサムネイルの高さ（ピクセル）。
 */
data class ThumbnailResult(
    val sourceWidth: Long,
    val sourceHeight: Long,
    val thumbnailWidth: Long,
    val thumbnailHeight: Long,
) {

    companion object {
        /** Parse the CLI's structured result line; diagnostic lines are not results. */
        fun fromCliLine(line: String): ThumbnailResult? {
            if (!line.startsWith("RESULT ")) return null
            val obj = Json.parseToJsonElement(line.removePrefix("RESULT ")).jsonObject
            require(obj.keys == setOf("sourceWidth", "sourceHeight", "thumbnailWidth", "thumbnailHeight"))
            return ThumbnailResult(
                obj.getValue("sourceWidth").jsonPrimitive.long,
                obj.getValue("sourceHeight").jsonPrimitive.long,
                obj.getValue("thumbnailWidth").jsonPrimitive.long,
                obj.getValue("thumbnailHeight").jsonPrimitive.long,
            )
        }
    }
    init {
        require(sourceWidth > 0 && sourceHeight > 0 && thumbnailWidth > 0 && thumbnailHeight > 0)
    }
}
