@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class TableRemovalTest : FreeSpec() {
    init {
        "removesOuterSpaceAndKeepsInnerSpaceAndSettings" {
            val table = ProjectTable(
                4,
                3,
                3,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b"), ProjectTable.Cell(2, 2, "/c")),
                emptyList(),
                ProjectTable.OutputSettings(nameTemplate = "keep")
            )
            val result = table.removeImage(0, 0)
            (result.columns to result.rows) shouldBe (2 to 2)
            (result.cells.map { it.x to it.y }) shouldBe (listOf(0 to 0, 1 to 1))
            (result.output.nameTemplate) shouldBe ("keep")
            (result.revision) shouldBe (5L)
            val single = result.removeImage(0, 0)
            (single.columns to single.rows) shouldBe (1 to 1)
            (single.cells.single().imageFile) shouldBe ("/c")
            val empty = single.removeImage(0, 0)
            (empty.columns to empty.rows) shouldBe (1 to 1)
            (empty.cells.isEmpty()) shouldBe true
            (empty.output.nameTemplate) shouldBe ("keep")
            shouldThrow<IllegalArgumentException> { empty.removeImage(0, 0) }
        }

        "removes selected images together before normalizing coordinates" {
            val table = ProjectTable(
                2,
                4,
                2,
                listOf(
                    ProjectTable.Cell(0, 0, "/a"),
                    ProjectTable.Cell(1, 0, "/b"),
                    ProjectTable.Cell(3, 1, "/c")
                ),
                listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(1, 0)))
            )
            val result = table.removeImages(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)))
            result.revision shouldBe 3L
            result.cells.single().imageFile shouldBe "/c"
            result.merges.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, null)
            (result.cells.single().x to result.cells.single().y) shouldBe (2 to 1)
            result.removeImages(setOf(ProjectTable.Point(2, 1))).let {
                it.cells shouldBe emptyList()
                it.merges shouldBe emptyList()
                (it.columns to it.rows) shouldBe (1 to 1)
            }
            table.cells.size shouldBe 3
        }

        "retainsEmptyMergesAndMovesTheirRestorePoints" {
            val table = ProjectTable(
                0,
                4,
                3,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 1, "/b"), ProjectTable.Cell(3, 2, "/c")),
                listOf(ProjectTable.Merge(2, 1, 3, 1, ProjectTable.Point(3, 1)))
            )
            val withoutA = table.removeImage(0, 0)
            (withoutA.columns to withoutA.rows) shouldBe (2 to 2)
            (withoutA.merges.single()) shouldBe (ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)))
            val withoutB = withoutA.removeImage(0, 0)
            (withoutB.merges.single()) shouldBe (ProjectTable.Merge(0, 0, 1, 0, null))
            val empty = withoutB.removeImage(1, 1)
            (empty.cells.isEmpty()) shouldBe true
            (empty.merges.isEmpty()) shouldBe true
        }
    }
}
