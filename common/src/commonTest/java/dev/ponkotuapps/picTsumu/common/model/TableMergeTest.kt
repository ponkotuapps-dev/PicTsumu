@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class TableMergeTest : FreeSpec() {
    init {
        "merge retains the first image in reading order and restores its original cell" {
            val table = ProjectTable(
                0,
                2,
                2,
                listOf(
                    ProjectTable.Cell(1, 0, "/first"),
                    ProjectTable.Cell(0, 1, "/second"),
                ),
                emptyList()
            )
            val selection =
                setOf(
                    ProjectTable.Point(0, 0),
                    ProjectTable.Point(1, 0),
                    ProjectTable.Point(0, 1),
                    ProjectTable.Point(1, 1)
                )
            val proposal = table.prepareMerge(selection)
            proposal.removedImages.map { it.imageFile } shouldBe listOf("/second")
            table.cells.size shouldBe 2
            val merged = proposal.apply()
            merged.cells.single().imageFile shouldBe "/first"
            merged.merges.single().restore shouldBe ProjectTable.Point(1, 0)
            val restored = merged.unmergeAt(1, 1)
            restored.cells.single().imageFile shouldBe "/first"
            restored.merges shouldBe emptyList()
            (restored.columns to restored.rows) shouldBe (1 to 1)
        }
        "nonrectangular selection is rejected without changing the table" {
            val table =
                ProjectTable(0, 2, 2, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b")), emptyList())
            shouldThrow<IllegalArgumentException> {
                table.prepareMerge(
                    setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 1))
                )
            }
            table.cells.size shouldBe 2
        }
        "existing merge is expanded and its original restore point survives" {
            val table = ProjectTable(
                0,
                3,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 0, "/b")),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)))
            )
            val merged = table.prepareMerge(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(2, 0))).apply()
            merged.merges.single() shouldBe ProjectTable.Merge(0, 0, 2, 0, ProjectTable.Point(1, 0))
            merged.unmergeAt(2, 0).cells.single().imageFile shouldBe "/a"
        }
    }
}
