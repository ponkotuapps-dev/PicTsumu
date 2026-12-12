@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class TableMovementTest : FreeSpec() {
    init {
        "selection expands merged cells while retaining gaps and snapshot ownership" {
            val points = mutableSetOf(ProjectTable.Point(2, 2), ProjectTable.Point(5, 3))
            val merge = ProjectTable.Merge(1, 1, 3, 2, null)
            val other = ProjectTable.Merge(4, 0, 5, 0, null)
            val selection = TableSelection(points, listOf(merge, other))
            points.clear()
            selection.merges shouldBe listOf(merge)
            selection.isSelected(1, 1) shouldBe true
            selection.isSelected(3, 2) shouldBe true
            selection.isSelected(5, 3) shouldBe true
            selection.isSelected(4, 2) shouldBe false
            selection.isSelected(5, 0) shouldBe false
            selection.left shouldBe 1
            selection.top shouldBe 1
            selection.width shouldBe 5
            selection.height shouldBe 3
            selection.singleAnchor shouldBe null

            val single = TableSelection(setOf(ProjectTable.Point(2, 2)), listOf(merge))
            single.singleAnchor shouldBe ProjectTable.Point(1, 1)
        }
        "preview anchors the entire sparse range to the left or above" {
            val table = ProjectTable(
                0,
                3,
                3,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 2, "/b")),
                emptyList(),
            )
            val selected = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(2, 2))
            fun preview(x: Int, y: Int) = table.prepareMove(selected, ProjectTable.Point(x, y))
                .destinationRegions().map { it.left to it.top }.toSet()
            preview(-1, 0) shouldBe setOf(-3 to 0, -1 to 2)
            preview(0, -1) shouldBe setOf(0 to -3, 2 to -1)
            preview(2, 2) shouldBe setOf(2 to 2, 4 to 4)
        }
        "sparse move preserves gaps and identifies overwritten images" {
            val table = ProjectTable(
                0,
                4,
                2,
                listOf(
                    ProjectTable.Cell(0, 0, "/a"),
                    ProjectTable.Cell(2, 0, "/b"),
                    ProjectTable.Cell(1, 1, "/c"),
                    ProjectTable.Cell(3, 1, "/d"),
                ),
                emptyList()
            )
            val move = table.prepareMove(
                setOf(ProjectTable.Point(0, 0), ProjectTable.Point(2, 0)),
                ProjectTable.Point(1, 1)
            )
            move.overwrittenImages.map { it.imageFile } shouldBe listOf("/c", "/d")
            val result = move.apply()
            result.cells.map { it.imageFile }.toSet() shouldBe setOf("/a", "/b")
            result.cells.map { it.x to it.y }.toSet() shouldBe setOf(0 to 0, 2 to 0)
            table.cells.size shouldBe 4
        }
        "overlapping move reads original cells and does not warn for selected destinations" {
            val table =
                ProjectTable(
                    0,
                    3,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b"), ProjectTable.Cell(2, 0, "/c")),
                    emptyList()
                )
            val move = table.prepareMove(
                setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)),
                ProjectTable.Point(1, 0)
            )
            move.overwrittenImages.map { it.imageFile } shouldBe listOf("/c")
            move.apply().cells.map { it.imageFile } shouldBe listOf("/a", "/b")
        }
        "a single image can replace an occupied merge without destroying the merge" {
            val settings = ProjectTable.ImageSettings(horizontalAlign = 1, verticalAlign = 2, scaleRatio = 3)
            val table = ProjectTable(
                0,
                3,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", settings),
                    ProjectTable.Cell(1, 0, "/b")
                ),
                listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0)))
            )
            val move = table.prepareMove(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(2, 0))
            move.overwrittenImages.map { it.imageFile } shouldBe listOf("/b")
            val result = move.apply()
            result.cells.single() shouldBe ProjectTable.Cell(0, 0, "/a", settings)
            result.merges.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0))
            result.columns shouldBe 2
            table.cells.size shouldBe 2
        }
        "a single image can enter an empty merge, and a merged source can move into another merge" {
            val empty = ProjectTable(
                0,
                3,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a")),
                listOf(ProjectTable.Merge(1, 0, 2, 0, null))
            )
            val emptyMove = empty.prepareMove(setOf(ProjectTable.Point(0, 0)), ProjectTable.Point(1, 0))
            emptyMove.overwrittenImages shouldBe emptyList()
            emptyMove.apply().merges.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0))
            val merged = ProjectTable(
                0,
                4,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 0, "/b")),
                listOf(
                    ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)),
                    ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(3, 0))
                )
            )
            val result = merged.prepareMove(
                setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)),
                ProjectTable.Point(3, 0)
            ).apply()
            result.cells.single() shouldBe ProjectTable.Cell(2, 0, "/a")
            result.merges shouldBe listOf(ProjectTable.Merge(0, 0, 1, 0, null), merged.merges[1])
        }
        "moving one image from a merge to an empty cell does not overwrite its neighbor" {
            val a = ProjectTable.Cell(0, 0, "/a", ProjectTable.ImageSettings(backgroundArgb = 123))
            val c = ProjectTable.Cell(3, 0, "/c")
            val table = ProjectTable(
                0,
                4,
                1,
                listOf(a, c),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)))
            )
            val move = table.prepareMove(
                setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)),
                ProjectTable.Point(2, 0)
            )
            move.overwrittenImages shouldBe emptyList()
            val result = move.apply()
            result.cells shouldBe listOf(a.copy(x = 2), c)
            result.merges shouldBe listOf(table.merges.single().copy(restore = null))
            result.columns shouldBe 4
            val occupied = table.prepareMove(setOf(ProjectTable.Point(1, 0)), ProjectTable.Point(3, 0))
            occupied.overwrittenImages shouldBe listOf(c)
            occupied.apply().cells shouldBe listOf(a.copy(x = 3))
        }
        "複数セルを右下へはみ出す目的地に移動すると必要分だけ拡張する" {
            val a = ProjectTable.Cell(0, 0, "/a")
            val b = ProjectTable.Cell(1, 0, "/b")
            val c = ProjectTable.Cell(0, 1, "/c")
            val d = ProjectTable.Cell(1, 1, "/d")
            val old = ProjectTable.Cell(2, 2, "/old")
            val keep = ProjectTable.Cell(0, 2, "/keep")
            val table = ProjectTable(0, 3, 3, listOf(a, b, c, d, old, keep), emptyList())
            val move = table.prepareMove(
                setOf(
                    ProjectTable.Point(0, 0),
                    ProjectTable.Point(1, 0),
                    ProjectTable.Point(0, 1),
                    ProjectTable.Point(1, 1)
                ),
                ProjectTable.Point(2, 2)
            )
            move.overwrittenImages shouldBe listOf(old)
            val result = move.apply()
            result.columns shouldBe 4
            result.rows shouldBe 2
            result.cells.toSet() shouldBe setOf(
                a.copy(x = 2, y = 0), b.copy(x = 3, y = 0), c.copy(x = 2, y = 1),
                d.copy(x = 3, y = 1), keep.copy(y = 0)
            )
        }
        "表内のアンカーからはみ出した結合範囲も移動する" {
            val a = ProjectTable.Cell(0, 0, "/a")
            val b = ProjectTable.Cell(2, 0, "/b")
            val keep = ProjectTable.Cell(0, 1, "/keep")
            val table =
                ProjectTable(
                    0,
                    3,
                    2,
                    listOf(a, b, keep),
                    listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)))
                )
            val result = table.prepareMove(
                setOf(ProjectTable.Point(0, 0), ProjectTable.Point(2, 0)),
                ProjectTable.Point(2, 1)
            ).apply()
            result.columns shouldBe 5
            result.rows shouldBe 1
            result.cells.toSet() shouldBe setOf(a.copy(x = 2), b.copy(x = 4), keep.copy(y = 0))
            result.merges shouldBe listOf(ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(3, 0)))
        }
        "表内目的地からの拡張が旧寸法上限を超えても許可する" {
            val table = ProjectTable(
                0,
                1024,
                2,
                listOf(
                    ProjectTable.Cell(0, 0, "/a"),
                    ProjectTable.Cell(1, 0, "/b"),
                    ProjectTable.Cell(0, 1, "/keep"),
                    ProjectTable.Cell(1023, 1, "/right")
                ),
                emptyList()
            )
            table.prepareMove(
                setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)),
                ProjectTable.Point(1023, 0)
            ).apply().columns shouldBe 1025
        }
        "range moves still reject partial overwrite of a merged cell" {
            val table = ProjectTable(
                0,
                5,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/a"),
                    ProjectTable.Cell(1, 0, "/b"),
                    ProjectTable.Cell(3, 0, "/c")
                ),
                listOf(ProjectTable.Merge(3, 0, 4, 0, ProjectTable.Point(3, 0)))
            )
            shouldThrow<IllegalArgumentException> {
                table.prepareMove(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)), ProjectTable.Point(2, 0))
            }
        }
        "move candidates agree with the plan for sparse, merged, overlapping and edge targets" {
            val table = ProjectTable(
                0,
                6,
                2,
                listOf(
                    ProjectTable.Cell(0, 0, "/a"),
                    ProjectTable.Cell(1, 0, "/b"),
                    ProjectTable.Cell(3, 0, "/c"),
                    ProjectTable.Cell(5, 0, "/d"),
                ),
                listOf(
                    ProjectTable.Merge(3, 0, 4, 0, ProjectTable.Point(3, 0)),
                    ProjectTable.Merge(5, 0, 5, 1, ProjectTable.Point(5, 0)),
                ),
            )
            val selections = listOf(
                setOf(ProjectTable.Point(0, 0)),
                setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)),
                setOf(ProjectTable.Point(0, 0), ProjectTable.Point(2, 1)),
                setOf(ProjectTable.Point(3, 0), ProjectTable.Point(5, 0)),
            )
            for (selected in selections) {
                val selection = table.prepareMoveSelection(selected)
                for (y in -1..table.rows) for (x in -1..table.columns) {
                    val target = ProjectTable.Point(x, y)
                    val expected = runCatching { table.prepareMove(selected, target).apply() }.isSuccess
                    selection.isTargetAllowed(target) shouldBe expected
                    selection.isTargetAllowed(target) shouldBe expected
                }
            }
            val range = table.prepareMoveSelection(selections[1])
            range.isTargetAllowed(ProjectTable.Point(1, 0)) shouldBe true
            range.isTargetAllowed(ProjectTable.Point(2, 0)) shouldBe false
            range.isTargetAllowed(ProjectTable.Point(3, 0)) shouldBe true
            range.isTargetAllowed(ProjectTable.Point(5, 0)) shouldBe false
        }
        "move candidate dimension validation accounts for normalization" {
            val table = ProjectTable(
                0,
                1024,
                2,
                listOf(
                    ProjectTable.Cell(0, 0, "/a"),
                    ProjectTable.Cell(1, 0, "/b"),
                    ProjectTable.Cell(1024 - 1, 1, "/keep"),
                ),
                emptyList(),
            )
            val points = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
            val selection = table.prepareMoveSelection(points)
            selection.isTargetAllowed(ProjectTable.Point(-1, 0)) shouldBe true
            selection.isTargetAllowed(ProjectTable.Point(1024, 1)) shouldBe true
            selection.isTargetAllowed(ProjectTable.Point(1024 - 1, 0)) shouldBe true
        }
        "image exchange moves settings with images and preserves merges" {
            val a = ProjectTable.Cell(
                0,
                0,
                "/a",
                ProjectTable.ImageSettings(horizontalAlign = 1, verticalAlign = 2, scaleRatio = 3),
                ProjectTable.SourceSize(80, 60),
                listOf("warning a")
            )
            val b = ProjectTable.Cell(
                2,
                0,
                "/b",
                ProjectTable.ImageSettings(backgroundArgb = 0xffabcdef),
                ProjectTable.SourceSize(30, 90),
                listOf("warning b")
            )
            val table =
                ProjectTable(0, 4, 1, listOf(a, b), listOf(ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(3, 0))))
            val exchanged = table.swapImages(ProjectTable.Point(0, 0), ProjectTable.Point(3, 0))
            exchanged.cells shouldBe listOf(
                b.copy(x = a.x, y = a.y),
                a.copy(x = b.x, y = b.y)
            )
            exchanged.merges shouldBe table.merges
            exchanged.columns shouldBe table.columns
            exchanged.references().toSet() shouldBe table.references().toSet()
            val emptySwap = table.swapImages(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
            emptySwap.cells.toSet() shouldBe setOf(a, b.copy(x = 1))
            emptySwap.merges shouldBe listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0)))
            shouldThrow<IllegalArgumentException> {
                table.swapImages(
                    ProjectTable.Point(2, 0),
                    ProjectTable.Point(3, 0)
                )
            }
        }
        "choosing the same merged cell preserves its image and restore position" {
            val table = ProjectTable(
                0,
                5,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/a"),
                    ProjectTable.Cell(1, 0, "/b"),
                    ProjectTable.Cell(4, 0, "/c"),
                ),
                listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0)))
            )
            val move = table.prepareMove(setOf(ProjectTable.Point(2, 0)), ProjectTable.Point(2, 0))
            move.overwrittenImages shouldBe emptyList()
            val result = move.apply()
            result.merges.single() shouldBe table.merges.single()
            result.cells.map { it.imageFile to it.x } shouldBe listOf("/a" to 0, "/b" to 1, "/c" to 4)
        }
        "four outside edges expand and normalize without overwriting images" {
            val table =
                ProjectTable(0, 2, 2, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b")), emptyList())
            val selected = setOf(ProjectTable.Point(0, 0))
            for ((target, expected) in listOf(
                ProjectTable.Point(-1, 1) to setOf(0 to 0, 2 to 0),
                ProjectTable.Point(2, 1) to setOf(1 to 0, 0 to 0),
                ProjectTable.Point(1, -1) to setOf(0 to 0, 0 to 2),
                ProjectTable.Point(1, 2) to setOf(0 to 1, 0 to 0),
            )) {
                val move = table.prepareMove(selected, target)
                move.overwrittenImages shouldBe emptyList()
                move.apply().cells.map { it.x to it.y }.toSet() shouldBe expected
            }
            shouldThrow<IllegalArgumentException> { table.prepareMove(selected, ProjectTable.Point(-1, -1)) }
        }
        "moving all images outside still normalizes to the smallest rectangle" {
            val table =
                ProjectTable(0, 2, 1, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")), emptyList())
            val selected = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
            for (target in listOf(
                ProjectTable.Point(-1, 0),
                ProjectTable.Point(2, 0),
                ProjectTable.Point(0, -1),
                ProjectTable.Point(0, 1)
            )) {
                val result = table.prepareMove(selected, target).apply()
                result.columns shouldBe 2
                result.rows shouldBe 1
                result.cells.map { it.x to it.y } shouldBe listOf(0 to 0, 1 to 0)
            }
        }
        "single image from a merge moves outside without moving the merge and respects dimension limits" {
            val table = ProjectTable(
                0,
                3,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(2, 0, "/b")),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)))
            )
            val result = table.prepareMove(setOf(ProjectTable.Point(1, 0)), ProjectTable.Point(-1, 0)).apply()
            result.merges.single() shouldBe ProjectTable.Merge(1, 0, 2, 0, null)
            result.cells.first().x shouldBe 0
            result.cells.last().x shouldBe 3
            val tall =
                ProjectTable(
                    0,
                    1,
                    1024,
                    listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(0, 1023, "/b")),
                    emptyList()
                )
            tall.prepareMove(
                setOf(ProjectTable.Point(0, 0)),
                ProjectTable.Point(0, -1)
            ).apply().rows shouldBe 1025
        }
        "fully covering a destination merge removes it after confirmation" {
            val table = ProjectTable(
                0,
                3,
                2,
                listOf(
                    ProjectTable.Cell(0, 1, "/a"),
                    ProjectTable.Cell(1, 1, "/b"),
                    ProjectTable.Cell(1, 0, "/old"),
                ),
                listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0)))
            )
            val move = table.prepareMove(
                setOf(ProjectTable.Point(0, 1), ProjectTable.Point(1, 1)),
                ProjectTable.Point(1, 0)
            )
            move.overwrittenImages.map { it.imageFile } shouldBe listOf("/old")
            val result = move.apply()
            result.merges shouldBe emptyList()
            result.cells.map { it.imageFile } shouldBe listOf("/a", "/b")
        }
    }
}
