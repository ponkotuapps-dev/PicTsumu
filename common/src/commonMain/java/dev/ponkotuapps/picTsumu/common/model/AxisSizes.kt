package dev.ponkotuapps.picTsumu.common.model

/** Keep only settings belonging to surviving axes, using the new origin. */
internal fun Map<Int, ProjectTable.AxisSize>.normalizedAxis(min: Int, max: Int) =
    filterKeys { it in min..max }.mapKeys { it.key - min }

/** Change one axis without changing image placement. Automatic settings need no stored entry. */
fun ProjectTable.updateAxisSize(row: Boolean, index: Int, size: ProjectTable.AxisSize): ProjectTable {
    validate()
    size.validate()
    require(index in 0 until (if (row) rows else columns))
    val old = if (row) rowSizes else columnSizes
    val updated = if (size.mode == ProjectTable.AxisSizeMode.AUTO) old - index else old + (index to size)
    if (updated == old) return detached()
    check(revision < Long.MAX_VALUE)
    return copy(
        revision = revision + 1,
        rowSizes = if (row) updated else rowSizes,
        columnSizes = if (row) columnSizes else updated,
    ).also { it.validate() }
}
