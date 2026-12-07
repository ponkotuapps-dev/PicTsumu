@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class TableGridEditTest : FreeSpec() {
    init {
        "insertion through a merge is rejected; other boundaries preserve it" {
            val table = ProjectTable(
                1,
                3,
                2,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 1, "/b")),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)))
            )
            shouldThrow<IllegalArgumentException> { table.editGrid(GridEdit.INSERT_COLUMN, 1) }
            val next = table.editGrid(GridEdit.INSERT_COLUMN, 2)
            next.columns shouldBe 4
            next.cells.last().x shouldBe 3
            next.merges.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0))
            next.revision shouldBe 2L
            shouldThrow<IllegalArgumentException> { next.editGrid(GridEdit.REMOVE_COLUMN, 1) }
        }
        "remove an empty internal row and column without deleting merge references" {
            val table =
                ProjectTable(0, 3, 3, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 2, "/b")), emptyList())
            val next = table.editGrid(GridEdit.REMOVE_ROW, 1).editGrid(GridEdit.REMOVE_COLUMN, 1)
            (next.columns to next.rows) shouldBe (2 to 2)
            (next.cells.last().x to next.cells.last().y) shouldBe (1 to 1)
            shouldThrow<IllegalArgumentException> { table.editGrid(GridEdit.REMOVE_ROW, 0) }
            shouldThrow<IllegalArgumentException> { table.editGrid(GridEdit.INSERT_COLUMN, 0) }
        }
    }
}
