@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class TableInsertionTest : FreeSpec() {
    init {
        "emptyTableAndFourEdgesAreNormalized" {
            val empty = ProjectTable(0, 1, 1, emptyList(), emptyList())
            for ((x, y) in listOf(0 to 0, -1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
                val first = empty.insertImage(x, y, "/a")
                (first.columns to first.rows) shouldBe (1 to 1)
                (first.cells.single().let { it.x to it.y }) shouldBe (0 to 0)
            }
            val first = empty.insertImage(0, 0, "/a")
            val upper = first.insertImage(0, -1, "/b")
            (upper.cells.map { it.x to it.y }.toSet()) shouldBe (setOf(0 to 1, 0 to 0))
            val left = upper.insertImage(-1, 1, "/c")
            (left.columns to left.rows) shouldBe (2 to 2)
            (
                left.cells.associate {
                    it.imageFile to (it.x to it.y)
                }
                ) shouldBe (mapOf("/a" to (1 to 1), "/b" to (1 to 0), "/c" to (0 to 1)))
            (left.insertImage(2, 0, "/d").columns) shouldBe (3)
            (left.insertImage(0, 2, "/d").rows) shouldBe (3)
            (left.insertImage(0, 0, "/d").cells.size) shouldBe (4)
        }

        "mergesMoveWithTheirRestorePointAndCannotReceiveAnImage" {
            val table = ProjectTable(
                7,
                2,
                2,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b")),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)))
            )
            table.validate()
            shouldThrow<IllegalArgumentException> { table.insertImage(1, 0, "/c") }
            shouldThrow<IllegalArgumentException> { table.insertImage(1, 1, "/c") }
            shouldThrow<IllegalArgumentException> { table.insertImage(-1, -1, "/c") }
            val result = table.insertImage(-1, 1, "/c")
            (result.merges.single()) shouldBe (ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0)))
            (result.revision) shouldBe (8L)
        }

        "an empty merge receives an image at its representative" {
            val table = ProjectTable(
                0,
                3,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a")),
                listOf(ProjectTable.Merge(1, 0, 2, 0, null))
            )
            shouldThrow<IllegalArgumentException> { table.insertImage(2, 0, "/b") }
            val result = table.insertImage(1, 0, "/b")
            result.cells.last().imageFile shouldBe "/b"
            result.merges.single().restore shouldBe ProjectTable.Point(1, 0)
        }

        "dimensionLimitIsRejected" {
            val table = ProjectTable(
                0,
                1024,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1023, 0, "/b")),
                emptyList()
            )
            shouldThrow<IllegalArgumentException> { table.insertImage(1024, 0, "/c") }
            (table.columns) shouldBe (1024)
        }
    }
}
