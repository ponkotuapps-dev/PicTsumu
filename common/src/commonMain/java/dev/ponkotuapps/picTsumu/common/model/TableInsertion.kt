package dev.ponkotuapps.picTsumu.common.model

/** Add one image to an empty cell or a neighbouring edge, then normalize the table. */
fun ProjectTable.insertImage(
    x: Int,
    y: Int,
    imageFile: String,
    settings: ProjectTable.ImageSettings = ProjectTable.ImageSettings()
): ProjectTable {
    validate()
    settings.validate()
    require(revision < Long.MAX_VALUE && cells.size < ProjectTable.MAX_IMAGE_COUNT)
    require(ProjectTable.validImageFile(imageFile))
    val inside = x in 0 until columns && y in 0 until rows
    val beside = (x == -1 || x == columns) && y in 0 until rows ||
        (y == -1 || y == rows) && x in 0 until columns
    require(inside || beside) { "image must be placed in a cell or on an edge" }
    require(cells.none { it.x == x && it.y == y }) { "cell already contains an image" }
    val merge = merges.firstOrNull { x in it.left..it.right && y in it.top..it.bottom }
    require(merge == null || (x == merge.left && y == merge.top)) { "cell is a merge reference" }
    return when {
        merge != null -> copy(
            revision = revision + 1,
            cells = cells + ProjectTable.Cell(x, y, imageFile, settings),
            merges = merges.map { if (it == merge) it.copy(restore = ProjectTable.Point(x, y)) else it },
        ).also { it.validate() }
        cells.isEmpty() -> copy(revision = revision + 1, cells = listOf(ProjectTable.Cell(0, 0, imageFile, settings)))
            .also { it.validate() }
        else -> insertOnGrid(x, y, imageFile, settings)
    }
}

private fun ProjectTable.insertOnGrid(
    x: Int,
    y: Int,
    imageFile: String,
    settings: ProjectTable.ImageSettings,
): ProjectTable {
    val shiftX = if (x == -1) 1 else 0
    val shiftY = if (y == -1) 1 else 0
    val width = columns + if (x == -1 || x == columns) 1 else 0
    val height = rows + if (y == -1 || y == rows) 1 else 0
    require(width <= ProjectTable.MAX_GRID_EDGE && height <= ProjectTable.MAX_GRID_EDGE) { "table size limit exceeded" }
    val movedCells = cells.map { it.copy(x = it.x + shiftX, y = it.y + shiftY) }
    val movedMerges = merges.map { merge ->
        merge.copy(
            left = merge.left + shiftX,
            right = merge.right + shiftX,
            top = merge.top + shiftY,
            bottom = merge.bottom + shiftY,
            restore = merge.restore?.let { it.copy(x = it.x + shiftX, y = it.y + shiftY) }
        )
    }
    return copy(
        revision = revision + 1,
        columns = width,
        rows = height,
        rowSizes = rowSizes.mapKeys { it.key + shiftY },
        columnSizes = columnSizes.mapKeys { it.key + shiftX },
        cells = movedCells + ProjectTable.Cell(x + shiftX, y + shiftY, imageFile, settings),
        merges = movedMerges
    )
        .also { it.validate() }
}
