@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.model.DrawBounds
import dev.ponkotuapps.picTsumu.common.model.DrawCommand
import dev.ponkotuapps.picTsumu.common.model.DrawRequest
import dev.ponkotuapps.picTsumu.common.model.LayoutSource
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec

internal class OutputLimitTest : FreeSpec({
    "画像のない表には出力寸法を作らない" {
        val table = ProjectTable(0, 1, 1, emptyList(), emptyList())
        shouldThrow<IllegalArgumentException> { TableLayout.plan(table, "/out", "/work") }
            .message shouldBe "cannot plan output without images"
    }
    "WebP の寸法上限を超えた要求を拒否する" {
        val command = DrawCommand.Fill(DrawBounds(0f, 0f, 1f, 16_384f), 0u)
        shouldThrow<IllegalArgumentException> {
            DrawRequest("/out", "/work", listOf(command), format = ProjectTable.OutputFormat.WEBP)
        }.message shouldBe "WEBP dimensions exceed 16383: 1x16384"
    }
    "細長い画像の全体縮小は短辺を１ピクセルにする" {
        val table = ProjectTable(
            revision = 0,
            columns = 1,
            rows = 1,
            cells = listOf(ProjectTable.Cell(0, 0, "/image")),
            merges = emptyList(),
            output = ProjectTable.OutputSettings(
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 10),
            ),
        )
        val plan = TableLayout.plan(table, mapOf("/image" to LayoutSource("/image", 1, 10_000)), "/out", "/work")
        plan.outputSize() shouldBe (1 to 10)
    }
})
