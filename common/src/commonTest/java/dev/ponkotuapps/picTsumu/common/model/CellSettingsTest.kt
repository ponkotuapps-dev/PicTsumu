@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class CellSettingsTest : FreeSpec() {
    init {
        "bulk patch changes checked fields only for selected images" {
            val first = ProjectTable.ImageSettings(padding = ProjectTable.Padding(1, 2, 3, 4), backgroundArgb = 7)
            val second = ProjectTable.ImageSettings(padding = ProjectTable.Padding(5, 6, 7, 8), backgroundArgb = 9)
            val third = ProjectTable.ImageSettings(padding = ProjectTable.Padding(11, 12, 13, 14))
            val table = ProjectTable(
                1,
                3,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", first),
                    ProjectTable.Cell(1, 0, "/b", second),
                    ProjectTable.Cell(2, 0, "/c", third)
                ),
                emptyList()
            )
            val points = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
            val result = table.patchImageSettings(
                points,
                ImageSettingsPatch(top = 99, sizeLimit = ProjectTable.SizeLimit())
            )
            result.cells[0].settings shouldBe first.copy(padding = first.padding.copy(top = 99))
            result.cells[1].settings shouldBe second.copy(padding = second.padding.copy(top = 99))
            result.cells[2].settings shouldBe third
            result.revision shouldBe 2L
            table.cells[0].settings shouldBe first
            shouldThrow<IllegalArgumentException> { table.patchImageSettings(points, ImageSettingsPatch(left = -1)) }
            shouldThrow<IllegalArgumentException> {
                table.patchImageSettings(
                    points,
                    ImageSettingsPatch(sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 0))
                )
            }
        }
        "reset changes selected images only and leaves unrelated properties intact" {
            val old = ProjectTable.ImageSettings(
                quarterTurns = 1,
                padding = ProjectTable.Padding(4, 3, 2, 1),
                backgroundArgb = 7
            )
            val defaults = ProjectTable.ImageSettings(
                padding = ProjectTable.Padding(1, 2, 3, 4),
                backgroundArgb = 0xffaabbcc,
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, 200)
            )
            val table = ProjectTable(
                5,
                3,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", old), ProjectTable.Cell(2, 0, "/b", old)),
                emptyList()
            )
            val updated = table.resetImageSettings(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)), defaults)
            updated.cells.first().settings shouldBe old.copy(
                padding = defaults.padding,
                backgroundArgb =
                defaults.backgroundArgb,
                sizeLimit = defaults.sizeLimit
            )
            updated.cells.last().settings shouldBe old
            updated.revision shouldBe 6
            table.cells.first().settings shouldBe old
            updated.resetImageSettings(setOf(ProjectTable.Point(0, 0)), defaults).revision shouldBe 6
            shouldThrow<IllegalArgumentException> {
                table.resetImageSettings(
                    setOf(ProjectTable.Point(3, 0)),
                    defaults
                )
            }
        }
    }
}
