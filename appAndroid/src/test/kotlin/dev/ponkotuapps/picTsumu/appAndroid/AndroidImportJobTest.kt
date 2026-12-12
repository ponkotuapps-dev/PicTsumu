@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.InterruptedIOException

internal class AndroidImportJobTest : FreeSpec({
    "中止要求中の読取り失敗は中止ではない" {
        isAndroidImportCancellation(java.io.IOException("read failed"), true) shouldBe false
        isAndroidImportCancellation(AndroidImportCancelledException(), true) shouldBe true
    }
    "取込み待機中も進捗と中止状態を公開し終了時に消す" {
        val control = checkNotNull(AndroidImportJob.start())
        try {
            AndroidImportJob.state.value shouldBe ImageImportProgress(copiedBytes = 0, cancelEnabled = true)
            AndroidImportJob.start() shouldBe null
            AndroidImportJob.cancel()
            AndroidImportJob.state.value shouldBe ImageImportProgress(copiedBytes = 0, cancelEnabled = false)
            shouldThrow<InterruptedIOException> { control.checkCancelled() }
            AndroidImportJob.copied(control, 42)
            AndroidImportJob.state.value shouldBe ImageImportProgress(copiedBytes = 42, cancelEnabled = false)
        } finally {
            AndroidImportJob.finish(control, failed = false)
        }
        AndroidImportJob.state.value shouldBe null
        AndroidImportJob.takeFailure() shouldBe false
    }
    "サムネイルの行進捗と後処理状態は中止時も保持する" {
        val control = checkNotNull(AndroidImportJob.start())
        try {
            AndroidImportJob.generatingThumbnail(control, 100)
            AndroidImportJob.thumbnailProgress(control, 1, 2)
            AndroidImportJob.state.value shouldBe ImageImportProgress(100, true, 1L to 2L, true)
            AndroidImportJob.thumbnailProgress(control, 2, 2)
            AndroidImportJob.cancel()
            AndroidImportJob.state.value shouldBe ImageImportProgress(100, true, 2L to 2L, false)
        } finally {
            AndroidImportJob.finish(control, failed = false)
        }
    }
    "複数画像はコピー量を累積しサムネイル完成時だけ完了枚数を進める" {
        val control = checkNotNull(AndroidImportJob.start(totalImages = 3))
        try {
            AndroidImportJob.state.value?.totalImages shouldBe 3
            AndroidImportJob.state.value?.completedImages shouldBe 0
            AndroidImportJob.generatingThumbnail(control, 100)
            AndroidImportJob.thumbnailProgress(control, 2, 2)
            AndroidImportJob.state.value?.completedImages shouldBe 0
            AndroidImportJob.imagePrepared(control)
            AndroidImportJob.state.value?.completedImages shouldBe 1
            AndroidImportJob.state.value?.copiedBytes shouldBe 100L
            AndroidImportJob.state.value?.generatingThumbnail shouldBe false
            AndroidImportJob.state.value?.thumbnailProgress shouldBe null
            AndroidImportJob.copied(control, 20)
            AndroidImportJob.state.value?.copiedBytes shouldBe 120L
            AndroidImportJob.generatingThumbnail(control, 50)
            AndroidImportJob.state.value?.copiedBytes shouldBe 150L
            AndroidImportJob.imagePrepared(control)
            AndroidImportJob.state.value?.completedImages shouldBe 2
            AndroidImportJob.cancel()
            AndroidImportJob.copied(control, 30)
            AndroidImportJob.state.value?.copiedBytes shouldBe 180L
            AndroidImportJob.state.value?.completedImages shouldBe 2
            AndroidImportJob.state.value?.cancelEnabled shouldBe false
        } finally {
            AndroidImportJob.finish(control, failed = false)
        }
    }
    "古い取込みの完了通知は新しい取込みを消さない" {
        val first = checkNotNull(AndroidImportJob.start())
        AndroidImportJob.finish(first, failed = false)
        val second = checkNotNull(AndroidImportJob.start())
        try {
            AndroidImportJob.finish(first, failed = true)
            AndroidImportJob.state.value shouldBe ImageImportProgress(copiedBytes = 0, cancelEnabled = true)
            AndroidImportJob.takeFailure() shouldBe false
            second.beginCommit()
            AndroidImportJob.cancel()
            AndroidImportJob.state.value shouldBe ImageImportProgress(copiedBytes = 0, cancelEnabled = true)
        } finally {
            AndroidImportJob.finish(second, failed = false)
        }
        AndroidImportJob.state.value shouldBe null
    }
})
