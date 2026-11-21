package dev.ponkotuapps.picTsumu.common.ui

import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

class TableVisibleColumnsTest : FreeSpec() {
    init {
        "visible columns include both boundaries and bounded overscan" {
            tableVisibleColumns(1000, 0, 250, 100, 48) shouldBe 0..3
            tableVisibleColumns(1000, 500, 250, 100, 48) shouldBe 3..8
            tableVisibleColumns(1000, 99_950, 250, 100, 48) shouldBe 998..999
            tableVisibleColumns(1, 0, 0, 100, 0) shouldBe 0..0
        }
    }
}
