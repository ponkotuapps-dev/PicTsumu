package dev.ponkotuapps.picTsumu.common.model

/** A cell may lose at most [slack] logical pixels across the inclusive track range it occupies. */
internal data class WhitespaceConstraint(val first: Int, val last: Int, val slack: Double)

/**
 * Reduce only enabled tracks, preserving all baseline cell display extents.
 * Single-track constraints are applied first; merged spans share their allowed reduction
 * in proportion to the remaining reducible dimensions. Later constraints can only reduce
 * the permitted reduction, so previously satisfied constraints stay satisfied.
 */
internal fun reduceTrackWhitespace(
    sizes: FloatArray,
    settings: Map<Int, ProjectTable.AxisSize>,
    emptyMinimum: Float,
    constraints: List<WhitespaceConstraint>,
) {
    val covered = BooleanArray(sizes.size)
    for (constraint in constraints) {
        for (i in constraint.first..constraint.last) covered[i] = true
    }
    val reductions = DoubleArray(sizes.size) { i ->
        val setting = settings[i] ?: ProjectTable.AxisSize.default
        if (!setting.reduceWhitespace || !covered[i]) {
            0.0
        } else {
            val minimum = when (setting.mode) {
                ProjectTable.AxisSizeMode.FIXED -> sizes[i].toDouble()
                ProjectTable.AxisSizeMode.AT_LEAST -> maxOf(emptyMinimum.toDouble(), setting.pixels.toDouble())
                ProjectTable.AxisSizeMode.AUTO -> emptyMinimum.toDouble()
                ProjectTable.AxisSizeMode.WEIGHT -> 0.0
            }
            (sizes[i] - minimum).coerceAtLeast(0.0)
        }
    }
    // Direct constraints must take precedence over shared constraints to avoid losing useful slack.
    for (constraint in constraints.sortedBy { it.last - it.first }) {
        val range = constraint.first..constraint.last
        val available = range.sumOf { reductions[it] }
        if (available > constraint.slack) {
            val proportion = constraint.slack / available
            for (i in range) reductions[i] *= proportion
        }
    }
    for (i in sizes.indices) {
        sizes[i] = (sizes[i] - reductions[i]).toFloat().coerceIn(0f, sizes[i])
    }
}
