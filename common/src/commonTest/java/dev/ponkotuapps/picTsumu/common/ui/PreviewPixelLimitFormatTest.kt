@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.ui.settings.formatPreviewPixelLimit
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

internal class PreviewPixelLimitFormatTest : FreeSpec({
    "画素数は整数または小数1桁で正確に表せる最大の単位でのみ略記する" {
        val cases = mapOf(
            1L to "1",
            999L to "999",
            1000L to "1K",
            1024L to "1Ki",
            100_000L to "100K",
            1_000_000L to "1M",
            1_500_000L to "1.5M",
            1_572_864L to "1.5Mi",
            1_500_001L to "1500001",
            1_048_576L to "1Mi",
            16_777_216L to "16Mi",
            1_000_000_000L to "1G",
            1_073_741_824L to "1Gi",
            16_777_217L to "16777217",
            1_024_000L to "1000Ki",
            Long.MAX_VALUE to Long.MAX_VALUE.toString(),
        )
        for ((input, expected) in cases) formatPreviewPixelLimit(input) shouldBe expected
    }
})
