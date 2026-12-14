@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.ui.table.TableHorizontalGeometry
import dev.ponkotuapps.picTsumu.common.ui.table.tableHorizontalGeometry
import dev.ponkotuapps.picTsumu.common.ui.table.tableVisibleColumns
import dev.ponkotuapps.picTsumu.common.ui.table.tableZoomScrollOffset
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class TableVisibleColumnsTest : FreeSpec() {
    init {
        "visible columns include both boundaries and bounded overscan" {
            tableVisibleColumns(1000, 0, 250, 100, 48) shouldBe 0..3
            tableVisibleColumns(1000, 500, 250, 100, 48) shouldBe 3..8
            tableVisibleColumns(1000, 99_950, 250, 100, 48) shouldBe 998..999
            tableVisibleColumns(1, 0, 0, 100, 0) shouldBe 0..0
        }
        "small content is centered including edges and padding" {
            tableHorizontalGeometry(1, 400, 100, 48, 16) shouldBe TableHorizontalGeometry(150, 0f)
            tableHorizontalGeometry(1, 400, 100, 0, 16) shouldBe TableHorizontalGeometry(150, 0f)
            tableHorizontalGeometry(3, 500, 100, 48, 16) shouldBe TableHorizontalGeometry(100, 0f)
        }
        "oversize content scrolls through the padding at both ends" {
            tableHorizontalGeometry(4, 400, 100, 48, 16) shouldBe TableHorizontalGeometry(64, 128f)
            tableHorizontalGeometry(4, 400, 100, 0, 16) shouldBe TableHorizontalGeometry(16, 32f)
            tableHorizontalGeometry(2, 328, 100, 48, 16) shouldBe TableHorizontalGeometry(64, 0f)
        }
        "zoom preserves the selected cell coordinate through a centering transition" {
            val centered = tableHorizontalGeometry(3, 500, 100, 48, 16)
            val enlarged = tableHorizontalGeometry(3, 500, 200, 48, 16)
            tableZoomScrollOffset(0f, 250f, 100, 200, centered, enlarged) shouldBe 114f
            tableZoomScrollOffset(114f, 250f, 200, 100, enlarged, centered) shouldBe 0f
        }
    }
}
