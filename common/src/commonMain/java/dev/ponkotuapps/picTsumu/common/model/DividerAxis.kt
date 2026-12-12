package dev.ponkotuapps.picTsumu.common.model

/** Logical tracks and the final output scale along one axis. */
internal data class DividerAxis(
    val starts: FloatArray,
    val sizes: FloatArray,
    val scale: Float,
    val outerStart: Float,
    val outerEnd: Float,
) {
    fun end(index: Int): Float = starts[index] + sizes[index]

    /** Each grid boundary has a junction band, including both outer edges. */
    fun junctions(spacing: Long, thickness: Long): List<Pair<Float, Float>> = buildList {
        add(outerStart to starts.first())
        val inset = ((spacing - thickness) / 2.0).toFloat()
        for (index in 0 until starts.lastIndex) {
            add((end(index) + inset) to (starts[index + 1] - inset))
        }
        add(end(starts.lastIndex) to outerEnd)
    }
}

/** Draw continuous runs of edges between junctions, including the outer edges. */
internal fun addTableDividers(
    commands: MutableList<DrawCommand>,
    table: ProjectTable,
    columns: DividerAxis,
    rows: DividerAxis,
) {
    val xJunctions = columns.junctions(table.output.horizontalSpacing, table.output.verticalDivider.effectiveThickness)
    val yJunctions = rows.junctions(table.output.verticalSpacing, table.output.horizontalDivider.effectiveThickness)
    for (vertical in listOf(true, false)) {
        val divider = if (vertical) table.output.verticalDivider else table.output.horizontalDivider
        if (!divider.isVisible) continue
        val across = if (vertical) columns else rows
        val along = if (vertical) rows else columns
        val acrossJunctions = if (vertical) xJunctions else yJunctions
        val alongJunctions = if (vertical) yJunctions else xJunctions
        val blocked = blockedDividerTracks(table.merges, vertical, across)

        fun appendRun(boundary: Int, firstTrack: Int, endTrack: Int) {
            if (firstTrack >= endTrack) return
            val (start, end) = acrossJunctions[boundary]
            // Include the junction at each endpoint, but never protrude beyond it into a blocked track.
            val from = alongJunctions[firstTrack].first
            val to = alongJunctions[endTrack].second
            if (to <= from) return
            require(end > start) { "divider thickness cannot be represented" }
            val bounds = if (vertical) {
                DrawBounds(start * across.scale, from * along.scale, end * across.scale, to * along.scale)
            } else {
                DrawBounds(from * along.scale, start * across.scale, to * along.scale, end * across.scale)
            }
            commands += DrawCommand.Fill(bounds, divider.argb.toUInt())
        }

        // The outer boundaries are continuous; interior ones omit the tracks crossed by a merge.
        val trackCount = along.starts.size
        appendRun(0, 0, trackCount)
        for (index in 0 until across.starts.lastIndex) {
            var cursor = 0
            for (range in blocked[index].sortedBy { it.first }) {
                appendRun(index + 1, cursor, range.first)
                cursor = maxOf(cursor, range.last + 1)
            }
            appendRun(index + 1, cursor, trackCount)
        }
        appendRun(across.starts.size, 0, trackCount)
    }
}

/** A merge blocks edges only on the tracks where it crosses that boundary. */
private fun blockedDividerTracks(
    merges: List<ProjectTable.Merge>,
    vertical: Boolean,
    across: DividerAxis,
): Array<MutableList<IntRange>> {
    val blocked = Array(across.starts.lastIndex) { mutableListOf<IntRange>() }
    for (merge in merges) {
        val first = if (vertical) merge.left else merge.top
        val last = if (vertical) merge.right else merge.bottom
        val alongStart = if (vertical) merge.top else merge.left
        val alongEnd = if (vertical) merge.bottom else merge.right
        val tracks = alongStart..alongEnd
        for (index in first until last) blocked[index].add(tracks)
    }
    return blocked
}
