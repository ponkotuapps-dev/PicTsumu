@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.DesktopController
import dev.ponkotuapps.picTsumu.appJvm.JvmLogPrinter
import dev.ponkotuapps.picTsumu.appJvm.JvmPrefStore
import dev.ponkotuapps.picTsumu.appJvm.JvmPrefStoreFactory
import dev.ponkotuapps.picTsumu.appJvm.SwingDispatcherProvider
import dev.ponkotuapps.picTsumu.appJvm.desktopPrefModule
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.pref.prefStore
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.koinApplication
import java.nio.file.Files
import javax.swing.SwingUtilities

internal class DesktopPrefStoreTest : FreeSpec({
    "Desktop の保存先は再起動後も復元される" {
        val root = Files.createTempDirectory("pictsumu-output-folder-")
        try {
            val file = root.resolve("prefs.json")
            val dispatchers = SwingDispatcherProvider()
            val store = JvmPrefStore(file, dispatchers)
            val path = root.resolve("旅行 photos").toString()
            AppPref(store).desktopOutputFolder.set(path)
            withContext(dispatchers.io) { store.updateDurably { } }
            AppPref(JvmPrefStore(file, dispatchers)).desktopOutputFolder.value shouldBe path
        } finally { root.toFile().deleteRecursively() }
    }
    "Koin のファクトリは名前別に保存し変更を通知する" {
        val root = Files.createTempDirectory("pictsumu-pref-test-")
        val app = koinApplication { modules(desktopPrefModule(root, JvmLogPrinter())) }
        try {
            val factory = app.koin.get<PrefStoreFactory>()
            val first = factory.prefStore("表/設定")
            val other = factory.prefStore("other")
            (factory.prefStore("表/設定") === first) shouldBe true
            first.get("name").first() shouldBe null
            val changes = CoroutineScope(
                currentCoroutineContext()
            ).async(start = CoroutineStart.UNDISPATCHED) { first.get("name").take(3).toList() }
            first.update {
                set("name", "猫")
                set("remove", "value")
            }
            yield()
            first.all().value shouldBe mapOf("name" to "猫", "remove" to "value")
            first.get("name").first() shouldBe "猫"
            other.all().value shouldBe emptyMap()
            first.update { remove("remove") }
            first.all().value shouldBe mapOf("name" to "猫")
            val failure = runCatching {
                first.update {
                    set("name", "未保存")
                    error("abort")
                }
            }
            failure.isFailure shouldBe true
            first.get("name").first() shouldBe "猫"
            first.update { set("name", "犬") }
            withTimeout(5_000) { changes.await() } shouldBe listOf(null, "猫", "犬")
            coroutineScope {
                repeat(20) { i -> launch { first.update { set("key$i", "$i") } } }
            }
            withContext(app.koin.get<DispatcherProvider>().io) { first.updateDurably { } }
            val reopened = JvmPrefStoreFactory(root, app.koin.get()).prefStore("表/設定")
            reopened.all().value shouldBe first.all().value
            first.clear()
            first.all().value shouldBe emptyMap()
            withContext(app.koin.get<DispatcherProvider>().io) { first.updateDurably { } }
            JvmPrefStoreFactory(root, app.koin.get()).prefStore("表/設定").all().value shouldBe emptyMap()
        } finally {
            app.close()
            root.toFile().deleteRecursively()
        }
    }
    "durable update waits for ordered writes and reports persistence errors" {
        val root = Files.createTempDirectory("pictsumu-durable-prefs-")
        try {
            val file = root.resolve("prefs.json")
            val store = JvmPrefStore(file, SwingDispatcherProvider())
            repeat(50) { index -> store.update { set("counter", index.toString()) } }
            withContext(SwingDispatcherProvider().io) { store.updateDurably { set("committed", "yes") } }
            JvmPrefStore(file, SwingDispatcherProvider()).all().value shouldBe mapOf(
                "counter" to "49",
                "committed" to "yes"
            )
            shouldThrow<IllegalStateException> {
                store.updateDurably {
                    set("committed", "no")
                    error("abort")
                }
            }
            store.all().value["committed"] shouldBe "yes"
            val obstruction = Files.writeString(root.resolve("not-a-directory"), "x")
            val failing = JvmPrefStore(obstruction.resolve("prefs.json"), SwingDispatcherProvider())
            shouldThrow<java.io.IOException> { failing.updateDurably { set("a", "b") } }
            failing.all().value shouldBe emptyMap()
        } finally { root.toFile().deleteRecursively() }
    }
    "共通の prefStore 関数が Desktop のグローバル Koin から取得する" {
        val root = Files.createTempDirectory("pictsumu-pref-global-")
        startKoin { modules(desktopPrefModule(root, JvmLogPrinter())) }
        try {
            val dispatchers = dispatcherProvider
            (dispatchers === koin.get<DispatcherProvider>()) shouldBe true
            (dispatchers is SwingDispatcherProvider) shouldBe true
            (dispatchers.main === Dispatchers.Swing) shouldBe true
            (dispatchers.mainImmediate === Dispatchers.Swing.immediate) shouldBe true
            withContext(dispatchers.io) {
                SwingUtilities.isEventDispatchThread() shouldBe false
                withContext(dispatchers.main) { SwingUtilities.isEventDispatchThread() } shouldBe true
                SwingUtilities.isEventDispatchThread() shouldBe false
            }
            withContext(dispatchers.main) { SwingUtilities.isEventDispatchThread() } shouldBe true
            withContext(dispatchers.mainImmediate) { SwingUtilities.isEventDispatchThread() } shouldBe true
            val controller = DesktopController(
                root,
                root.resolve("unused-cli"),
                preferences = koin.get(),
                dispatchers = dispatchers,
            )
            val uiState = controller.uiState
            try {
                val runsOnEdt = CompletableDeferred<Boolean>()
                uiState.enqueue(QueueItemType.OTHER) { runsOnEdt.complete(SwingUtilities.isEventDispatchThread()) }
                withTimeout(5_000) { runsOnEdt.await() } shouldBe true
            } finally {
                controller.closeAndJoin()
            }
            val store = prefStore("global")
            store.update { set("key", "value") }
            prefStore("global").get("key").first() shouldBe "value"
        } finally {
            stopKoin()
            root.toFile().deleteRecursively()
        }
    }
})
