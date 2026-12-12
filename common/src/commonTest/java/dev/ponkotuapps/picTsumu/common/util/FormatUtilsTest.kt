package dev.ponkotuapps.picTsumu.common.util

import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class FormatUtilsTest : FreeSpec() {
    init {
        "formats integers with three digit groups and preserves the sign" {
            0L.toCommaString() shouldBe "0"
            999L.toCommaString() shouldBe "999"
            1_000L.toCommaString() shouldBe "1,000"
            123_456_789L.toCommaString() shouldBe "123,456,789"
            (-999L).toCommaString() shouldBe "-999"
            (-1_000L).toCommaString() shouldBe "-1,000"
            (-123_456_789L).toCommaString() shouldBe "-123,456,789"
        }
        "formats Int values with the same rules" {
            1_000.toCommaString() shouldBe "1,000"
            Int.MAX_VALUE.toCommaString() shouldBe "2,147,483,647"
            Int.MIN_VALUE.toCommaString() shouldBe "-2,147,483,648"
        }
        "formats the full Long range without overflow" {
            Long.MAX_VALUE.toCommaString() shouldBe "9,223,372,036,854,775,807"
            Long.MIN_VALUE.toCommaString() shouldBe "-9,223,372,036,854,775,808"
        }
    }
}
