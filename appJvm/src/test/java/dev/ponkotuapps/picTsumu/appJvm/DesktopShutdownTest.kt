package dev.ponkotuapps.picTsumu.appJvm

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal class DesktopShutdownTest : FreeSpec({
    "初期化済み資源を逆順に閉じ、一つの失敗後も残りの終了処理を実行する" {
        val events = mutableListOf<String>()
        val shutdown = DesktopShutdown(
            onFailure = { name, _ -> events += "$name failed" },
            onComplete = { events += "complete" },
        )
        shutdown.acquire("telemetry", { Unit }) { events += "telemetry" }
        shutdown.acquire("controller", { Unit }) {
            events += "controller"
            error("test")
        }
        shutdown.acquire("window", { Unit }) { events += "window" }
        shutdown.close()
        shutdown.close()
        shouldThrow<IllegalStateException> { shutdown.acquire("late", { Unit }) {} }
        events shouldBe listOf("window", "controller", "controller failed", "telemetry", "complete")
    }

    "通常終了とshutdown hookの競合で二重に閉じず後続の呼出しも終了を待つ" {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val secondEntered = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        val events = mutableListOf<String>()
        val shutdown = DesktopShutdown(
            onFailure = { _, failure -> throw AssertionError(failure) },
            onComplete = { events += "complete" },
        )
        shutdown.acquire("controller", { Unit }) {
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            events += "controller"
        }
        try {
            val normal = executor.submit { shutdown.close() }
            entered.await(5, TimeUnit.SECONDS) shouldBe true
            val hook = executor.submit {
                secondEntered.countDown()
                shutdown.close()
            }
            secondEntered.await(5, TimeUnit.SECONDS) shouldBe true
            hook.isDone shouldBe false
            release.countDown()
            normal.get(5, TimeUnit.SECONDS)
            hook.get(5, TimeUnit.SECONDS)
            events shouldBe listOf("controller", "complete")
        } finally {
            release.countDown()
            executor.shutdownNow()
            executor.awaitTermination(5, TimeUnit.SECONDS) shouldBe true
        }
    }
})
