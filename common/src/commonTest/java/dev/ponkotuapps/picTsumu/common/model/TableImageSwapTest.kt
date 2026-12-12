@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

internal class TableImageSwapTest : FreeSpec({
    fun p(x: Int, y: Int = 0) = ProjectTable.Point(x, y)
    fun cell(x: Int, y: Int, path: String, color: Long = 0) =
        ProjectTable.Cell(
            x,
            y,
            path,
            ProjectTable.ImageSettings(backgroundArgb = color),
            ProjectTable.SourceSize(x.toLong() + 1, y.toLong() + 1),
            listOf(path)
        )

    "交換プレビューは表外の新規結合と飛び地を元の形状で示す" {
        val table = ProjectTable(
            0,
            3,
            3,
            listOf(cell(0, 0, "/a"), cell(2, 2, "/b")),
            listOf(ProjectTable.Merge(0, 0, 1, 0, p(0, 0))),
        )
        val selection = table.prepareSwapSelection(setOf(p(0), p(2, 2)))
        selection.destinationRegions(p(-1, 0)).map {
            listOf(it.left, it.top, it.right, it.bottom)
        }.toSet() shouldBe setOf(listOf(-3, 0, -2, 0), listOf(-1, 2, -1, 2))
        selection.destinationRegions(p(0, -1)).map {
            listOf(it.left, it.top, it.right, it.bottom)
        }.toSet() shouldBe setOf(listOf(0, -3, 1, -3), listOf(2, -1, 2, -1))
    }
    "矩形の画像交換は設定・元寸法・警告・参照を正しく維持する" {
        val cells = List(8) { i -> cell(i % 4, i / 4, "/$i", i.toLong()) }
        val table = ProjectTable(0, 4, 2, cells, emptyList())
        val selected = setOf(p(0, 0), p(1, 0), p(0, 1), p(1, 1))
        val swap = table.prepareSwap(selected, p(2))
        val result = swap.apply()
        result.revision shouldBe 1
        result.references().toSet() shouldBe table.references().toSet()
        result.cells shouldBe cells.map { original ->
            val image = cells.single { it.x == (original.x xor 2) && it.y == original.y }
            image.copy(x = original.x, y = original.y)
        }
        table.revision shouldBe 0
    }
    "飛び地の交換では空セルも対象にし、選択していない隙間と外側はそのまま" {
        val a = cell(0, 0, "/a", 1)
        val gap1 = cell(1, 0, "/gap1", 2)
        val gap2 = cell(4, 0, "/gap2", 3)
        val b = cell(5, 0, "/b", 4)
        val table = ProjectTable(0, 6, 1, listOf(a, gap1, gap2, b), emptyList())
        val selection = setOf(p(0), p(2))
        val result = table.prepareSwap(selection, p(3)).apply()
        // 左端が空になるため1列だけ正規化される。それ以外の相対位置は維持。
        result.cells.toSet() shouldBe setOf(a.copy(x = 2), gap1.copy(x = 0), gap2.copy(x = 3), b.copy(x = 1))
        result.columns shouldBe 4
        result.references().toSet() shouldBe table.references().toSet()
    }
    "実セルの重複と不正な表外座標を拒否し、端からの拡張と飛び地を許可する" {
        val table = ProjectTable(0, 6, 1, List(6) { cell(it, 0, "/$it") }, emptyList())
        val contiguous = setOf(p(0), p(1))
        shouldThrow<IllegalArgumentException> { table.prepareSwap(contiguous, p(1)) }
        val expanded = table.prepareSwap(contiguous, p(5)).apply()
        expanded.columns shouldBe 7
        expanded.cells.associate {
            it.x to it.imageFile
        } shouldBe mapOf(0 to "/5", 2 to "/2", 3 to "/3", 4 to "/4", 5 to "/0", 6 to "/1")
        val left = table.prepareSwap(contiguous, p(-1)).apply()
        left.columns shouldBe 8
        left.cells.associate {
            it.x to it.imageFile
        } shouldBe mapOf(0 to "/0", 1 to "/1", 4 to "/2", 5 to "/3", 6 to "/4", 7 to "/5")
        shouldThrow<IllegalArgumentException> { table.prepareSwap(contiguous, p(-2)) }
        shouldThrow<IllegalArgumentException> { table.prepareSwap(contiguous, p(-1, -1)) }
        val sparse = setOf(p(0), p(2))
        val result = table.prepareSwap(sparse, p(1)).apply()
        result.cells.map { it.imageFile } shouldBe listOf("/1", "/0", "/3", "/2", "/4", "/5")
    }
    "同形の結合セルのみを対応させ、解除位置を維持する" {
        val a = cell(0, 0, "/a", 10)
        val b = cell(2, 0, "/b", 20)
        val c = cell(3, 0, "/c", 30)
        val d = cell(5, 0, "/d", 40)
        val merges = listOf(ProjectTable.Merge(0, 0, 1, 0, p(1)), ProjectTable.Merge(3, 0, 4, 0, p(3)))
        val table = ProjectTable(0, 6, 1, listOf(a, b, c, d), merges)
        val selection = setOf(p(1), p(2)) // 結合の一部でも元の論理セル全体を指定する。
        val result = table.prepareSwap(selection, p(3)).apply()
        result.merges shouldBe merges
        result.cells.map { it.imageFile } shouldBe listOf("/c", "/d", "/a", "/b")
        result.cells.map { it.settings } shouldBe listOf(c.settings, d.settings, a.settings, b.settings)
        // 相手側が通常セルだけ、あるいは結合の途中をアンカーにする場合は拒否。
        val mismatched = table.copy(merges = listOf(merges.first()))
        shouldThrow<IllegalArgumentException> { mismatched.prepareSwap(selection, p(3)) }
        shouldThrow<IllegalArgumentException> { table.prepareSwap(selection, p(4)) }
    }
    "空の結合セルに画像を置いて逆側を空結合にする" {
        val a = cell(0, 0, "/a", 9)
        val anchor = cell(2, 0, "/b")
        val source = ProjectTable(
            0,
            5,
            1,
            listOf(a, anchor),
            listOf(
                ProjectTable.Merge(0, 0, 1, 0, p(1)),
                ProjectTable.Merge(3, 0, 4, 0, null),
            )
        )
        val result = source.prepareSwap(setOf(p(0)), p(4)).apply()
        result.cells.single { it.imageFile == "/a" } shouldBe a.copy(x = 3)
        result.merges shouldBe listOf(ProjectTable.Merge(0, 0, 1, 0, null), ProjectTable.Merge(3, 0, 4, 0, p(3)))
    }
    "右下にはみ出す範囲は既存画像と交換し、表外部分は空欄として扱う" {
        val cells = listOf(
            cell(0, 0, "/a", 1),
            cell(1, 0, "/b", 2),
            cell(0, 1, "/c", 3),
            cell(1, 1, "/d", 4),
            cell(2, 2, "/e", 5),
            cell(0, 2, "/keep", 6)
        )
        val table = ProjectTable(0, 3, 3, cells, emptyList())
        val selected = setOf(p(0, 0), p(1, 0), p(0, 1), p(1, 1))
        val result = table.prepareSwap(selected, p(2, 2)).apply()
        result.columns shouldBe 4
        result.rows shouldBe 4
        result.cells.associate { p(it.x, it.y) to it.imageFile } shouldBe mapOf(
            p(0, 0) to "/e", p(2, 2) to "/a", p(3, 2) to "/b", p(2, 3) to "/c", p(3, 3) to "/d", p(0, 2) to "/keep"
        )
        result.cells.single { it.imageFile == "/a" }.settings shouldBe cells[0].settings
        result.cells.single { it.imageFile == "/b" }.settings shouldBe cells[1].settings
        result.references().toSet() shouldBe table.references().toSet()
    }
    "四辺の新領域へ全セルを交換しても最小矩形を維持する" {
        val table = ProjectTable(0, 2, 2, List(4) { cell(it % 2, it / 2, "/$it") }, emptyList())
        val selection = table.cells.mapTo(mutableSetOf()) { p(it.x, it.y) }
        for (target in listOf(p(-1, 0), p(2, 0), p(0, -1), p(0, 2))) {
            val result = table.prepareSwap(selection, target).apply()
            result.columns shouldBe 2
            result.rows shouldBe 2
            result.cells.toSet() shouldBe table.cells.toSet()
        }
    }
    "複数選択の結合形状は表外の新領域だけに追加でき、既存セルとの不一致は拒否する" {
        val a = cell(0, 0, "/a")
        val b = cell(2, 0, "/b")
        val c = cell(3, 0, "/c")
        val table = ProjectTable(0, 4, 1, listOf(a, b, c), listOf(ProjectTable.Merge(0, 0, 1, 0, p(1))))
        val selection = setOf(p(0), p(1), p(2))
        val result = table.prepareSwap(selection, p(4)).apply()
        result.columns shouldBe 7
        result.merges shouldBe listOf(ProjectTable.Merge(0, 0, 1, 0, null), ProjectTable.Merge(4, 0, 5, 0, p(4)))
        result.cells.toSet() shouldBe setOf(a.copy(x = 4), b.copy(x = 6), c)
        shouldThrow<IllegalArgumentException> { table.prepareSwap(selection, p(3)) }
    }
    "交換で旧最大寸法を超える拡張を許可する" {
        val table = ProjectTable(
            0,
            1024,
            1,
            listOf(cell(0, 0, "/keep"), cell(1, 0, "/a"), cell(1023, 0, "/b")),
            emptyList()
        )
        val selection = setOf(p(1), p(2))
        table.prepareSwapSelection(selection).isTargetAllowed(p(1024)) shouldBe true
        table.prepareSwap(selection, p(1024)).apply().columns shouldBe 1025
        val all = setOf(p(0), p(1), p(1023))
        table.prepareSwapSelection(all).isTargetAllowed(p(1024)) shouldBe true
        table.prepareSwap(all, p(1024)).apply().columns shouldBe 1024
    }
})
