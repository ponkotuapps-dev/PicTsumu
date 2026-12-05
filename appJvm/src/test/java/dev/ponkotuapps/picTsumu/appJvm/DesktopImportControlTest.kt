@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.io.InterruptedIOException

internal class DesktopImportControlTest : FreeSpec({
    "cancel before thumbnail attachment cancels the thumbnail and prevents commit" {
        val control = DesktopImportControl()
        var stopped = 0
        control.cancel() shouldBe true
        control.attachThumbnail { stopped++ }
        stopped shouldBe 1
        shouldThrow<InterruptedIOException> { control.checkCancelled() }
        shouldThrow<InterruptedIOException> { control.beginCommit() }
        control.cancel() shouldBe false
    }
    "cancel after attachment requests thumbnail cancellation" {
        val control = DesktopImportControl()
        var stopped = 0
        control.attachThumbnail { stopped++ }
        control.cancel() shouldBe true
        stopped shouldBe 1
        control.detachThumbnail()
        control.cancel() shouldBe false
    }
    "commit makes a later cancellation ineligible" {
        val control = DesktopImportControl()
        control.beginCommit()
        control.cancel() shouldBe false
        control.checkCancelled()
    }
})
