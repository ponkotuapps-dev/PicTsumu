package dev.ponkotuapps.picTsumu.common.model

/** An internal row/column operation, indexed in the table before the edit. */
enum class GridEdit { INSERT_ROW, INSERT_COLUMN, REMOVE_ROW, REMOVE_COLUMN }

/** 指定行が存在し、セルや結合を含まず、削除後も１行以上残るかを返す。 */
fun ProjectTable.canRemoveRow(row: Int): Boolean = rows > 1 && row in 0 until rows &&
    cells.none { it.y == row } && merges.none { row in it.top..it.bottom }

/** 指定列が存在し、セルや結合を含まず、削除後も１列以上残るかを返す。 */
fun ProjectTable.canRemoveColumn(column: Int): Boolean = columns > 1 && column in 0 until columns &&
    cells.none { it.x == column } && merges.none { column in it.left..it.right }

fun ProjectTable.canInsertRow(index: Int): Boolean =
    rows < ProjectTable.MAX_GRID_EDGE && index in 1 until rows &&
        merges.none { it.top < index && index <= it.bottom }

fun ProjectTable.canInsertColumn(index: Int): Boolean =
    columns < ProjectTable.MAX_GRID_EDGE && index in 1 until columns &&
        merges.none { it.left < index && index <= it.right }

/** Insert only inside the current table; deleting a merge reference is not allowed. */
fun ProjectTable.editGrid(operation: GridEdit, index: Int): ProjectTable {
    validate()
    require(revision < Long.MAX_VALUE)
    val row = operation == GridEdit.INSERT_ROW || operation == GridEdit.REMOVE_ROW
    val insertion = operation == GridEdit.INSERT_ROW || operation == GridEdit.INSERT_COLUMN
    if (insertion) {
        require(if (row) canInsertRow(index) else canInsertColumn(index))
    } else {
        require(if (row) canRemoveRow(index) else canRemoveColumn(index))
    }
    fun coordinate(value: Int): Int = when {
        insertion && value >= index -> value + 1
        !insertion && value > index -> value - 1
        else -> value
    }
    val movedCells = cells.map { cell ->
        if (row) cell.copy(y = coordinate(cell.y)) else cell.copy(x = coordinate(cell.x))
    }
    val movedMerges = merges.map { merge ->
        val restore = merge.restore?.let { point ->
            if (row) point.copy(y = coordinate(point.y)) else point.copy(x = coordinate(point.x))
        }
        if (row) {
            merge.copy(top = coordinate(merge.top), bottom = coordinate(merge.bottom), restore = restore)
        } else {
            merge.copy(left = coordinate(merge.left), right = coordinate(merge.right), restore = restore)
        }
    }
    fun remap(sizes: Map<Int, ProjectTable.AxisSize>) =
        sizes.filterKeys { insertion || it != index }.mapKeys { coordinate(it.key) }
    val delta = if (insertion) 1 else -1
    return copy(
        revision = revision + 1,
        rows = rows + if (row) delta else 0,
        columns = columns + if (row) 0 else delta,
        rowSizes = if (row) remap(rowSizes) else rowSizes,
        columnSizes = if (row) columnSizes else remap(columnSizes),
        cells = movedCells,
        merges = movedMerges
    ).also { it.validate() }
}
