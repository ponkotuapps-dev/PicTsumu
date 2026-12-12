@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

internal class TableDropPlacementTest : FreeSpec({
    val a = ProjectTable.Cell(0, 0, "/a", ProjectTable.ImageSettings(backgroundArgb = 123))
    val table = ProjectTable(0, 1, 1, listOf(a), emptyList())
    fun images(count: Int) = List(count) { ProjectTable.Cell(0, 0, "/new-$it") }

    "10枚を3列で折り返し、表を一度だけ拡張する" {
        val plan = table.prepareDropPlacement(0, 0, 10, 3)
        plan.overwrittenCount shouldBe 1
        val placed = plan.apply(images(10))
        placed.columns shouldBe 3
        placed.rows shouldBe 4
        placed.revision shouldBe 1
        placed.cells.map { it.x to it.y } shouldBe List(10) { it % 3 to it / 3 }
        placed.cells.first().settings shouldBe a.settings
        placed.cells.last().settings shouldBe ProjectTable.ImageSettings()
    }
    "中断時は完成分だけを置換し、未処理セルを残す" {
        val existing = table.copy(columns = 2, cells = listOf(a, ProjectTable.Cell(1, 0, "/b")))
        val result = existing.prepareDropPlacement(0, 0, 10, 3).apply(images(1))
        result.columns shouldBe 2
        result.rows shouldBe 1
        result.cells.associate { it.x to it.imageFile } shouldBe mapOf(0 to "/new-0", 1 to "/b")
        val partial = table.prepareDropPlacement(0, 0, 10, 3).apply(images(4))
        partial.columns shouldBe 3
        partial.rows shouldBe 2
        partial.cells.map { it.x to it.y } shouldBe listOf(0 to 0, 1 to 0, 2 to 0, 0 to 1)
    }
    "複数画像の矩形に重なる結合は未使用の末尾セルでも解除を計画する" {
        val merged = ProjectTable(
            0,
            4,
            2,
            listOf(a, ProjectTable.Cell(3, 0, "/b")),
            listOf(ProjectTable.Merge(1, 1, 2, 1, null))
        )
        val plan = merged.prepareDropPlacement(0, 0, 4, 3)
        plan.mergesToUnmerge shouldBe merged.merges
        plan.overwrittenCount shouldBe 1
        plan.apply(images(4)).merges shouldBe emptyList()
        plan.apply(images(3)).merges shouldBe merged.merges
        merged.merges.size shouldBe 1
    }
    "結合解除後の復元位置が配置範囲外なら画像を残し、範囲内なら上書き数に含める" {
        val b = ProjectTable.Cell(1, 0, "/b", ProjectTable.ImageSettings(backgroundArgb = 456))
        val merged = ProjectTable(
            0,
            4,
            1,
            listOf(a, b, ProjectTable.Cell(3, 0, "/c")),
            listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0)))
        )
        val partial = merged.prepareDropPlacement(0, 0, 2, 2)
        partial.mergesToUnmerge shouldBe merged.merges
        partial.overwrittenCount shouldBe 1
        val result = partial.apply(images(2))
        result.merges shouldBe emptyList()
        result.cells.associateBy { it.x }[2] shouldBe b.copy(x = 2)
        val full = merged.prepareDropPlacement(0, 0, 3, 3)
        full.overwrittenCount shouldBe 2
        val replaced = full.apply(images(3))
        replaced.cells.single { it.x == 2 }.settings shouldBe b.settings
        replaced.cells.single { it.x == 3 }.imageFile shouldBe "/c"
        full.apply(images(1)).merges shouldBe merged.merges
        full.apply(images(2)) shouldBe result
    }
    "単独ドロップは結合内の代表セルを置換し復元位置と設定を維持する" {
        val merged = ProjectTable(
            0,
            3,
            1,
            listOf(a, ProjectTable.Cell(1, 0, "/b")),
            listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0)))
        )
        val plan = merged.prepareDropPlacement(2, 0, 1, 1)
        plan.overwrittenCount shouldBe 1
        val result = plan.apply(images(1))
        result.merges shouldBe merged.merges
        result.cells.last().x shouldBe 1
        result.cells.last().imageFile shouldBe "/new-0"
        val emptyMerge = merged.copy(cells = listOf(a), merges = listOf(merged.merges.single().copy(restore = null)))
        val emptyPlan = emptyMerge.prepareDropPlacement(2, 0, 1, 1)
        emptyPlan.overwrittenCount shouldBe 0
        emptyPlan.apply(images(1)).merges.single().restore shouldBe ProjectTable.Point(1, 0)
    }
    "左外側でも既存座標を保ち、最小矩形に正規化する" {
        val result = table.prepareDropPlacement(-1, 0, 2, 2).apply(images(2))
        result.columns shouldBe 2
        result.cells.map { it.x } shouldBe listOf(0, 1)
    }
    "一枚のドロップは四辺の追加位置でも従来どおり配置できる" {
        for ((target, expected) in listOf(
            ProjectTable.Point(-1, 0) to setOf(0 to 0, 1 to 0),
            ProjectTable.Point(1, 0) to setOf(0 to 0, 1 to 0),
            ProjectTable.Point(0, -1) to setOf(0 to 0, 0 to 1),
            ProjectTable.Point(0, 1) to setOf(0 to 0, 0 to 1),
        )) {
            val placed = table.prepareDropPlacement(target.x, target.y, 1, 1).apply(images(1))
            placed.cells.map { it.x to it.y }.toSet() shouldBe expected
            placed.references().toSet() shouldBe setOf("/a", "/new-0")
        }
    }
    "旧画像数・行列上限を超える配置も許可する" {
        val tall = table.prepareDropPlacement(0, 0, 1100, 1).apply(images(1100))
        tall.rows shouldBe 1100
        tall.cells.size shouldBe 1100
        val wide = ProjectTable(0, 1024, 1, listOf(a, ProjectTable.Cell(1023, 0, "/b")), emptyList())
        wide.prepareDropPlacement(1023, 0, 2, 2).apply(images(2)).columns shouldBe 1025
    }
    "空の結合セルへ交換すると両方の結合状態を維持する" {
        val source = ProjectTable(
            0,
            4,
            1,
            listOf(a),
            listOf(
                ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(1, 0)),
                ProjectTable.Merge(2, 0, 3, 0, null),
            )
        )
        val swapped = source.swapImages(ProjectTable.Point(1, 0), ProjectTable.Point(3, 0))
        swapped.cells.single() shouldBe a.copy(x = 2)
        swapped.merges.map { it.restore } shouldBe listOf(null, ProjectTable.Point(2, 0))
    }
})
