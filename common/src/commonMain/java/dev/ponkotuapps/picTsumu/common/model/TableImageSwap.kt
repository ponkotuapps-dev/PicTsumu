package dev.ponkotuapps.picTsumu.common.model

/**
 * 異なる画像入りの論理セル同士で画像本体と付随メタデータだけを交換する。
 * セルの描画設定、結合範囲、結合解除位置は変更しない。
 */
fun ProjectTable.swapImages(first: ProjectTable.Point, second: ProjectTable.Point): ProjectTable {
    validate()
    require(revision < Long.MAX_VALUE)
    fun representative(point: ProjectTable.Point): ProjectTable.Point {
        require(point.x in 0 until columns && point.y in 0 until rows)
        return merges.firstOrNull { point.x in it.left..it.right && point.y in it.top..it.bottom }
            ?.let { ProjectTable.Point(it.left, it.top) } ?: point
    }
    val a = representative(first)
    val b = representative(second)
    require(a != b) { "cannot exchange an image with itself" }
    val imageA = requireNotNull(cells.firstOrNull { it.x == a.x && it.y == a.y }) { "source image is missing" }
    val imageB = requireNotNull(cells.firstOrNull { it.x == b.x && it.y == b.y }) { "destination image is missing" }
    fun ProjectTable.Cell.withImage(image: ProjectTable.Cell) =
        copy(imageFile = image.imageFile, sourceSize = image.sourceSize, warnings = image.warnings.toList())
    return copy(revision = revision + 1, cells = cells.map {
        when (it) {
            imageA -> it.withImage(imageB)
            imageB -> it.withImage(imageA)
            else -> it
        }
    }).also { it.validate() }
}
