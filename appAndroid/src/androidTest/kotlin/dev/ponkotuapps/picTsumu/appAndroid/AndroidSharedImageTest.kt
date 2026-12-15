@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class AndroidSharedImageTest : FreeSpec({
    "初回ロード中に届いた共有画像を保留してロード後に配置待ちにする" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "shared-loading-${System.nanoTime()}").apply { check(mkdir()) }
        val state = org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>()
        val started = java.util.concurrent.CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val uri = Uri.parse("content://example.invalid/shared-loading")
        MainActivity.projectDirectoryOverride = root
        state.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
            started.countDown()
            release.await()
        }
        check(started.await(10, java.util.concurrent.TimeUnit.SECONDS))
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                scenario.onActivity {
                    it.loadedUiState shouldBe null
                    state.loadStatus shouldBe dev.ponkotuapps.picTsumu.common.ui.LoadStatus.LOADING
                    it.viewModel.activityState.value.pendingSharedImages shouldBe listOf(uri)
                    it.viewModel.activityState.value.deferredShareError shouldBe null
                }
                release.complete(Unit)
                val deadline = SystemClock.uptimeMillis() + 15_000
                var ready = false
                while (!ready && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity {
                        ready = it.loadedUiState != null && !it.loadedUiState!!.isBusy &&
                            it.viewModel.activityState.value.pendingSharedImages == listOf(uri)
                    }
                    if (!ready) SystemClock.sleep(25)
                }
                check(ready) { "shared image was not retained after initial load" }
            }
        } finally {
            release.complete(Unit)
            MainActivity.projectDirectoryOverride = null
            root.deleteRecursively()
        }
    }

    "共有画像を再生成後に指定セルへコピーする" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val root = File(context.cacheDir, "shared-image-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = root
        val original = instrumentation.context.assets.open("input.png").use { it.readBytes() }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "pictsumu-share-${System.nanoTime()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PicTsumuTest")
        }
        val uri = requireNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            context.contentResolver.openOutputStream(uri)!!.use { it.write(original) }
            val resolverIntent = Intent(Intent.ACTION_SEND).setType("image/png").setPackage(context.packageName)

            @Suppress("DEPRECATION")
            val handlers = context.packageManager.queryIntentActivities(
                resolverIntent,
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
            )
            check(
                handlers.any { it.activityInfo.name == MainActivity::class.java.name }
            ) { "share target is not registered" }
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "image/png"
                clipData = ClipData.newRawUri("image", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                fun await(condition: (MainActivity) -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 20_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        var ready = false
                        scenario.onActivity { ready = condition(it) }
                        if (ready) return
                        SystemClock.sleep(25)
                    }
                    error("Timed out waiting for shared image state")
                }
                fun find(node: AccessibilityNodeInfo?, labels: Set<String>): AccessibilityNodeInfo? {
                    node ?: return null
                    if (node.text?.toString() in labels) return node
                    if (node.contentDescription?.toString()?.substringAfterLast(". ") in labels) return node
                    for (i in 0 until node.childCount) find(node.getChild(i), labels)?.let { return it }
                    return null
                }
                await {
                    it.loadedUiState != null && it.viewModel.activityState.value.pendingSharedImages == listOf(uri)
                }
                scenario.recreate()
                await {
                    it.loadedUiState != null && it.viewModel.activityState.value.pendingSharedImages == listOf(uri)
                }
                val end = SystemClock.uptimeMillis() + 10_000
                var clicked = false
                while (!clicked && SystemClock.uptimeMillis() < end) {
                    instrumentation.waitForIdleSync()
                    val rootNode = instrumentation.uiAutomation.rootInActiveWindow
                    val notice =
                        find(
                            rootNode,
                            setOf(
                                "Choose an empty cell or an add button to start placing images.",
                                "共有された画像を配置する空セルまたは追加ボタンを選んでください。"
                            )
                        )
                    var cell = find(rootNode, setOf("Place image", "画像を配置"))
                    while (cell != null && !cell.isClickable) cell = cell.parent
                    if (notice != null) clicked = cell?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                    if (!clicked) SystemClock.sleep(25)
                }
                check(clicked) { "shared image placement was not available" }
                await {
                    it.viewModel.activityState.value.pendingSharedImages == null &&
                        it.loadedUiState?.table?.cells?.size ==
                        1 && it.loadedUiState?.isBusy == false
                }
                val stored = AndroidProjectRepository(root).load().cells.single()
                File(stored.imageFile).readBytes().toList() shouldBe original.toList()
                context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toList() } shouldBe
                    original.toList()
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            context.contentResolver.delete(uri, null, null)
            root.deleteRecursively()
        }
    }

    "配置待ちの画像は新しい共有で上書きしない" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "shared-busy-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = root
        val first = Uri.parse("content://example.invalid/first")
        val second = Uri.parse("content://example.invalid/second")
        fun share(a: Uri, b: Uri) = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND_MULTIPLE
            type = "image/png"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(a, b))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ActivityScenario.launch<MainActivity>(share(first, second)).use { scenario ->
                fun await(condition: (MainActivity) -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 15_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        var ready = false
                        scenario.onActivity { ready = condition(it) }
                        if (ready) return
                        SystemClock.sleep(25)
                    }
                    error("Timed out waiting for shared image state")
                }
                await {
                    it.loadedUiState != null &&
                        it.viewModel.activityState.value.pendingSharedImages == listOf(first, second)
                }
                context.startActivity(
                    share(second, first).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
                await { it.viewModel.uiState.operationError == OperationError.SHARE_BUSY }
                scenario.onActivity {
                    it.viewModel.activityState.value.pendingSharedImages shouldBe listOf(first, second)
                }
                scenario.recreate()
                await {
                    it.viewModel.activityState.value.pendingSharedImages == listOf(first, second) &&
                        it.viewModel.uiState.operationError ==
                        OperationError.SHARE_BUSY
                }
                fun find(node: AccessibilityNodeInfo?, labels: Set<String>): AccessibilityNodeInfo? {
                    node ?: return null
                    if (node.text?.toString() in labels) return node
                    for (i in 0 until node.childCount) find(node.getChild(i), labels)?.let { return it }
                    return null
                }
                fun click(labels: Set<String>) {
                    val deadline = SystemClock.uptimeMillis() + 10_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                        var node =
                            find(InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow, labels)
                        while (node != null && !node.isClickable) node = node.parent
                        if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
                        SystemClock.sleep(25)
                    }
                    error("could not click $labels")
                }
                click(setOf("Close", "閉じる"))
                await { it.viewModel.uiState.operationError == null }
                click(setOf("Cancel", "キャンセル"))
                await { it.viewModel.activityState.value.pendingSharedImages == null }
                scenario.onActivity { it.loadedUiState!!.table.cells.isEmpty() shouldBe true }
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            root.deleteRecursively()
        }
    }

    "不正な共有は配置を開始せずエラーを表示する" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "shared-invalid-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = root
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "image/png"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 15_000
                var shown = false
                while (!shown && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity {
                        shown = it.loadedUiState != null && it.viewModel.uiState.operationError ==
                            OperationError.SHARE_INVALID
                    }
                    if (!shown) SystemClock.sleep(25)
                }
                check(shown) { "invalid share was not reported" }
                scenario.onActivity {
                    it.viewModel.activityState.value.pendingSharedImages shouldBe null
                    it.loadedUiState!!.table.cells.isEmpty() shouldBe true
                }
            }
        } finally {
            // プロセス共通状態に残るエラーを次の試験へ持ち越さない。
            org.koin.core.context.GlobalContext.get()
                .get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().operationError = null
            MainActivity.projectDirectoryOverride = null
            root.deleteRecursively()
        }
    }
})
