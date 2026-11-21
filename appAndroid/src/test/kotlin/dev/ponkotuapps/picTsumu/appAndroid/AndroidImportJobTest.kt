package dev.ponkotuapps.picTsumu.appAndroid

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.InterruptedIOException

class AndroidImportJobTest : FreeSpec({
    "中止要求中の読取り失敗は中止ではない" {
        isAndroidImportCancellation(java.io.IOException("read failed"), true) shouldBe false
        isAndroidImportCancellation(AndroidImportCancelledException(), true) shouldBe true
    }
    "取込み待機中も進捗と中止状態を公開し終了時に消す" {
        val control = checkNotNull(AndroidImportJob.start())
        try {
            AndroidImportJob.state.value shouldBe AndroidImportJob.Progress(0, false)
            AndroidImportJob.start() shouldBe null
            AndroidImportJob.cancel()
            AndroidImportJob.state.value shouldBe AndroidImportJob.Progress(0, true)
            shouldThrow<InterruptedIOException> { control.checkCancelled() }
            AndroidImportJob.copied(control, 42)
            AndroidImportJob.state.value shouldBe AndroidImportJob.Progress(42, true)
        } finally {
            AndroidImportJob.finish(control, failed = false)
        }
        AndroidImportJob.state.value shouldBe null
        AndroidImportJob.takeFailure() shouldBe false
    }
    "古い取込みの完了通知は新しい取込みを消さない" {
        val first = checkNotNull(AndroidImportJob.start())
        AndroidImportJob.finish(first, failed = false)
        val second = checkNotNull(AndroidImportJob.start())
        try {
            AndroidImportJob.finish(first, failed = true)
            AndroidImportJob.state.value shouldBe AndroidImportJob.Progress(0, false)
            AndroidImportJob.takeFailure() shouldBe false
            second.beginCommit()
            AndroidImportJob.cancel()
            AndroidImportJob.state.value shouldBe AndroidImportJob.Progress(0, false)
        } finally {
            AndroidImportJob.finish(second, failed = false)
        }
        AndroidImportJob.state.value shouldBe null
    }
})
