package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec
import io.kotest.matchers.shouldBe
import io.kotest.assertions.throwables.shouldThrowAny

class ThumbnailResultTest : FreeSpec() {
    init {
        "parsesStructuredResult" {
            (ThumbnailResult.fromCliLine("RESULT {\"sourceWidth\":2,\"sourceHeight\":4,\"thumbnailWidth\":1,\"thumbnailHeight\":2}")) shouldBe (ThumbnailResult(2, 4, 1, 2))
            (ThumbnailResult.fromCliLine("PROGRESS 1 2")) shouldBe null
            shouldThrowAny { ThumbnailResult.fromCliLine("RESULT {\"sourceWidth\":0}") }
        }
    }
}
