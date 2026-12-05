@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.pref.prefStore
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

internal class AndroidPrefStoreTest : FreeSpec({
    "同期保存は完了後に再読込でき、中断した更新を適用しない" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "durable-${System.nanoTime()}"
        val store = AndroidPrefStoreFactory(context).prefStore(name)
        store.update { set("before", "1") }
        store.updateDurably { set("after", "2") }
        AndroidPrefStoreFactory(context).prefStore(name).all().value shouldBe mapOf("before" to "1", "after" to "2")
        val failure = runCatching {
            store.updateDurably {
                set("after", "bad")
                error("abort")
            }
        }
        failure.isFailure shouldBe true
        store.all().value["after"] shouldBe "2"
        store.clear()
    }

    "アプリの Koin ファクトリはストアごとに保存し変更を通知する" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        (koin.get<Context>() === context.applicationContext) shouldBe true
        val dispatchers = dispatcherProvider
        (dispatchers === koin.get<DispatcherProvider>()) shouldBe true
        withContext(dispatchers.main) { Looper.myLooper() == Looper.getMainLooper() } shouldBe true
        withContext(dispatchers.mainImmediate) { Looper.myLooper() == Looper.getMainLooper() } shouldBe true
        val factory = koin.get<PrefStoreFactory>()
        val name = "表/設定-${System.nanoTime()}"
        val first = factory.prefStore(name)
        val other = factory.prefStore("$name-other")
        try {
            (factory.prefStore(name) === first) shouldBe true
            (prefStore(name) === first) shouldBe true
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
            other.all().value shouldBe emptyMap()
            first.update { remove("remove") }
            first.all().value shouldBe mapOf("name" to "猫")
            runCatching {
                first.update {
                    set("name", "未保存")
                    error("abort")
                }
            }.isFailure shouldBe true
            first.get("name").first() shouldBe "猫"
            first.update { set("name", "犬") }
            withTimeout(5_000) { changes.await() } shouldBe listOf(null, "猫", "犬")
            coroutineScope { repeat(20) { i -> launch { first.update { set("key$i", "$i") } } } }
            AndroidPrefStoreFactory(context).prefStore(name).all().value shouldBe first.all().value
            first.clear()
            AndroidPrefStoreFactory(context).prefStore(name).all().value shouldBe emptyMap()
        } finally {
            first.clear()
            other.clear()
        }
    }
    "呼び出し元から渡された Context をそのまま利用する" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wrapper = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = error("applicationContext must not be accessed")
        }
        val store = AndroidPrefStoreFactory(wrapper).prefStore("context-${System.nanoTime()}")
        try {
            store.update { set("key", "value") }
            store.get("key").first() shouldBe "value"
        } finally { store.clear() }
    }
})
