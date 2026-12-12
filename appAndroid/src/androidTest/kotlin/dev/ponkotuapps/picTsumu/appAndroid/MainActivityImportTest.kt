@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.OperationController
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Uses a separate project directory and the same result handler as the Photo Picker. */
internal class MainActivityImportTest : FreeSpec({
    lateinit var directory: File
    var previousFolder = ""
    beforeEach {
        previousFolder = koin.get<AppPref>().androidOutputFolder.value
        org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().apply {
            operationError = null
            cleanupWarning = null
            temporaryWorkError = null
        }
        AndroidImportJob.takeFailure()
        directory = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "activity-project-${System.nanoTime()}"
        )
        directory.mkdir() shouldBe true
        MainActivity.projectDirectoryOverride = directory
    }
    afterEach {
        koin.get<AppPref>().androidOutputFolder.set(previousFolder)
        org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().apply {
            operationError = null
            cleanupWarning = null
            temporaryWorkError = null
        }
        AndroidSaveJob.dismiss()
        MainActivity.projectDirectoryOverride = null
        directory.deleteRecursively() shouldBe true
    }

    "Android 固有の画面状態は StateFlow に反映され画面再生成後も保持される" {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.viewModel.activityState.update { state -> state.copy(permissionDenied = true) }
                it.viewModel.activityState.update { state -> state.copy(activityError = "test error") }
                it.viewModel.activityState.value.permissionDenied shouldBe true
                it.viewModel.activityState.value.activityError shouldBe "test error"
            }
            scenario.recreate()
            scenario.onActivity {
                it.viewModel.activityState.value.permissionDenied shouldBe true
                it.viewModel.activityState.value.activityError shouldBe "test error"
                it.viewModel.activityState.update { state -> state.copy(permissionDenied = false) }
                it.viewModel.activityState.update { state -> state.copy(activityError = null) }
            }
        }
    }

    "Activity の弱参照は再生成時に更新され破棄時に解除される" {
        lateinit var model: MainViewModel
        lateinit var previousActivity: MainActivity
        lateinit var operations: OperationController
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                model = activity.viewModel
                previousActivity = activity
                operations = model.picTsumuController.operationController
                (model.activity.value?.get() === activity) shouldBe true
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                (activity.viewModel === model) shouldBe true
                (activity.viewModel.picTsumuController.operationController === operations) shouldBe true
                (activity !== previousActivity) shouldBe true
                (model.activity.value?.get() === activity) shouldBe true
                model.detachActivity(previousActivity)
                (model.activity.value?.get() === activity) shouldBe true
            }
        }
        model.activity.value shouldBe null
    }

    "初期ロードはキュー待ちから LOADING として編集を禁止する" {
        val state = org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>()
        val started = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        state.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
            started.countDown()
            release.await()
        }
        check(started.await(10, TimeUnit.SECONDS))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    it.loadedUiState shouldBe null
                    state.loadStatus shouldBe dev.ponkotuapps.picTsumu.common.ui.LoadStatus.LOADING
                    state.busyReason shouldBe dev.ponkotuapps.picTsumu.common.ui.BusyReason.LOADING
                    state.isBusy shouldBe true
                    state.enqueueBusy(
                        dev.ponkotuapps.picTsumu.common.ui.QueueItemType.EDIT,
                        dev.ponkotuapps.picTsumu.common.ui.BusyReason.EDITING_TABLE
                    ) {
                    } shouldBe false
                }
                release.complete(Unit)
                awaitActivity(scenario) { it.loadedUiState != null && !it.loadedUiState!!.isBusy }
                state.busyReason shouldBe dev.ponkotuapps.picTsumu.common.ui.BusyReason.IDLE
            }
        } finally {
            release.complete(Unit)
        }
    }

    "ピッカー結果や配置先を保留中は後から届く共有を拒否する" {
        val shared = Uri.parse("content://example.invalid/shared")
        val picked = Uri.parse("content://example.invalid/picked")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null && !it.loadedUiState!!.isBusy }
            scenario.onActivity { activity ->
                val launchIntent = activity.intent
                try {
                    val viewModel = activity.viewModel
                    val incoming = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(android.content.Intent.EXTRA_STREAM, shared)
                    }
                    viewModel.imageImportController.pendingPlacement = 1 to 2
                    InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, incoming)
                    viewModel.activityState.value.deferredShareError shouldBe OperationError.SHARE_BUSY
                    viewModel.imageImportController.pendingPlacement shouldBe (1 to 2)
                    viewModel.imageImportController.pendingPlacement = null
                    viewModel.activityState.update { it.copy(deferredShareError = null) }
                    viewModel.imageImportController.pendingPickedImage = Triple(listOf(picked), 0, 0)
                    InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, incoming)
                    viewModel.activityState.value.deferredShareError shouldBe OperationError.SHARE_BUSY
                    viewModel.imageImportController.pendingPickedImage shouldBe Triple(listOf(picked), 0, 0)
                    viewModel.activityState.value.pendingSharedImage shouldBe null
                    viewModel.imageImportController.pendingPickedImage = null
                    viewModel.activityState.update { it.copy(deferredShareError = null) }
                } finally {
                    // ActivityScenario は起動 Intent と現在の Intent を照合して終了を監視する。
                    activity.intent = launchIntent
                }
            }
        }
    }

    "他の処理中に届いたピッカー結果は完了後に取り込む" {
        val source = File(directory, "picked-while-busy.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null && !it.loadedUiState!!.isBusy }
            scenario.onActivity { activity ->
                val state = activity.viewModel.uiState
                state.updateBusyReason(dev.ponkotuapps.picTsumu.common.ui.BusyReason.EDITING_TABLE)
                activity.viewModel.imageImportController.pendingPlacement = 0 to 0
                activity.viewModel.imageImportController.receivePickedImages(listOf(Uri.fromFile(source)))
                activity.viewModel.imageImportController.pendingPickedImage shouldBe
                    Triple(listOf(Uri.fromFile(source)), 0, 0)
                state.table.cells.isEmpty() shouldBe true
                state.clearBusyReason(dev.ponkotuapps.picTsumu.common.ui.BusyReason.EDITING_TABLE)
            }
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
        }
    }

    "複数ピッカー結果を順番通り同一行へ一括確定し元画像を保持する" {
        val sources = listOf(android.graphics.Color.RED, android.graphics.Color.BLUE).mapIndexed { index, color ->
            File(directory, "batch-$index.png").also { file ->
                val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(color)
                    file.outputStream().use {
                        check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        }
        val originals = sources.map { it.readBytes().toList() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState?.isBusy == false }
            scenario.onActivity { activity ->
                activity.viewModel.imageImportController.pendingPlacement = 0 to 0
                activity.viewModel.imageImportController.receivePickedImages(sources.map(Uri::fromFile))
            }
            confirmDropColumns()
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 2 && it.loadedUiState?.isBusy == false }
            val table = AndroidProjectRepository(directory).load()
            table.columns shouldBe 2
            table.rows shouldBe 1
            table.cells.sortedBy { it.x }.map { File(it.imageFile).readBytes().toList() } shouldBe originals
            sources.map { it.readBytes().toList() } shouldBe originals
            table.cells.forEach { File(it.imageFile + ".thum").isFile shouldBe true }
        }
    }

    "複数ピッカー結果の途中が不正なら準備済み画像も配置しない" {
        val valid = File(directory, "valid.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            valid.outputStream().use { input.copyTo(it) }
        }
        val invalid = File(directory, "invalid.png").apply { writeText("not an image") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState?.isBusy == false }
            scenario.onActivity { activity ->
                activity.viewModel.imageImportController.pendingPlacement = 0 to 0
                activity.viewModel.imageImportController.receivePickedImages(
                    listOf(Uri.fromFile(valid), Uri.fromFile(invalid)),
                )
            }
            confirmDropColumns()
            awaitActivity(scenario) {
                it.loadedUiState?.operationError == OperationError.LOAD && it.loadedUiState?.isBusy == false
            }
            AndroidProjectRepository(directory).load().cells.isEmpty() shouldBe true
            File(directory, "images").listFiles().orEmpty().isEmpty() shouldBe true
            valid.isFile shouldBe true
            invalid.readText() shouldBe "not an image"
        }
    }

    "取込み制御が使用中なら選択結果を保持し解放後に取り込む" {
        val source = File(directory, "picked-while-import-control-busy.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null && !it.loadedUiState!!.isBusy }
            val control = checkNotNull(AndroidImportJob.start())
            try {
                scenario.onActivity { activity ->
                    activity.viewModel.imageImportController.pendingPlacement = 0 to 0
                    activity.viewModel.imageImportController.receivePickedImages(listOf(Uri.fromFile(source)))
                }
                SystemClock.sleep(500)
                scenario.onActivity { activity ->
                    activity.viewModel.imageImportController.pendingPickedImage shouldBe
                        Triple(listOf(Uri.fromFile(source)), 0, 0)
                    activity.viewModel.uiState.table.cells.isEmpty() shouldBe true
                }
                AndroidImportJob.finish(control, failed = false)
                awaitActivity(
                    scenario
                ) { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
                scenario.onActivity { it.viewModel.imageImportController.pendingPickedImage shouldBe null }
            } finally {
                AndroidImportJob.finish(control, failed = false)
            }
        }
    }

    "共有画像は取込みを受け付けるまで配置待ちを保持する" {
        val source = File(directory, "shared-while-import-control-busy.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        val uri = Uri.fromFile(source)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null && !it.loadedUiState!!.isBusy }
            val control = checkNotNull(AndroidImportJob.start())
            try {
                scenario.onActivity { activity ->
                    val model = activity.viewModel
                    model.activityState.update { it.copy(pendingSharedImage = uri) }
                    model.imageImportController.acceptSharedImage(uri, 0, 0) shouldBe false
                    model.activityState.value.pendingSharedImage shouldBe uri
                }
                AndroidImportJob.finish(control, failed = false)
                scenario.onActivity { activity ->
                    activity.viewModel.imageImportController.acceptSharedImage(uri, 0, 0) shouldBe true
                    activity.viewModel.activityState.value.pendingSharedImage shouldBe null
                }
                awaitActivity(
                    scenario
                ) { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
            } finally {
                AndroidImportJob.finish(control, failed = false)
            }
        }
    }

    "初期ロード中に届いた画像選択結果を完了後に取り込む" {
        val state = org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>()
        val source = File(directory, "picked-before-load.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        val started = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        state.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
            started.countDown()
            release.await()
        }
        check(started.await(10, TimeUnit.SECONDS))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    it.loadedUiState shouldBe null
                    it.viewModel.imageImportController.pendingPickedImage = Triple(listOf(Uri.fromFile(source)), 0, 0)
                }
                release.complete(Unit)
                awaitActivity(
                    scenario
                ) { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
            }
        } finally {
            release.complete(Unit)
        }
    }

    "保留中のピッカー・共有画像は新しい ViewModel で復元し同じ ViewModel では再投入しない" {
        val source = File(directory, "pending-image.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null && !it.loadedUiState!!.isBusy }
            scenario.onActivity { activity ->
                val original = activity.viewModel
                val pending = Triple(
                    listOf(Uri.fromFile(source), Uri.fromFile(File(directory, "second.png"))),
                    2,
                    -1,
                )
                original.imageImportController.pendingPickedImage = pending
                original.activityState.update {
                    it.copy(pendingSharedImage = pending.first.first(), openFailureHistory = true)
                }
                val bundle = android.os.Bundle()
                original.saveState(bundle)
                original.imageImportController.pendingPickedImage = null
                original.activityState.update { it.copy(pendingSharedImage = null, openFailureHistory = false) }
                original.loadOrRestore(activity, bundle)
                original.imageImportController.pendingPickedImage shouldBe null
                original.activityState.value.pendingSharedImage shouldBe null
                original.activityState.value.openFailureHistory shouldBe false
                val restored = MainViewModel(
                    original.uiState,
                    activity.application,
                    directory,
                    org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.pref.AppPref>()
                )
                restored.loadOrRestore(activity, bundle)
                restored.imageImportController.pendingPickedImage shouldBe pending
                restored.activityState.value.pendingSharedImage shouldBe pending.first.first()
                restored.activityState.value.openFailureHistory shouldBe true
            }
        }
    }

    "キュー待機中の取込みも進捗を表示し中止できる" {
        val state = org.koin.core.context.GlobalContext.get().get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>()
        val source = File(directory, "queued-input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        val started = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitActivity(scenario) { it.loadedUiState != null && !it.loadedUiState!!.isBusy }
                state.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
                    started.countDown()
                    release.await()
                }
                check(started.await(10, TimeUnit.SECONDS))
                scenario.onActivity {
                    it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(source), 0, 0)
                    state.busyReason shouldBe dev.ponkotuapps.picTsumu.common.ui.BusyReason.IMPORTING_IMAGE
                    AndroidImportJob.state.value?.copiedBytes shouldBe 0L
                    AndroidImportJob.cancel()
                    AndroidImportJob.state.value?.cancelEnabled shouldBe false
                }
                release.complete(Unit)
                awaitActivity(scenario) { AndroidImportJob.state.value == null && !state.isBusy }
                state.table.cells.isEmpty() shouldBe true
                source.exists() shouldBe true
            }
        } finally {
            release.complete(Unit)
            AndroidImportJob.cancel()
        }
    }

    "取込み中の再生成後も進捗と中止を表示する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val fifo = File(directory, "slow-input")
        android.system.Os.mkfifo(fifo.absolutePath, 384)
        val sent = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writer = Thread {
            fifo.outputStream().use { output ->
                output.write(ByteArray(65536))
                output.flush()
                sent.countDown()
                release.await(15, TimeUnit.SECONDS)
            }
        }.apply {
            isDaemon = true
            start()
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitActivity(scenario) { it.loadedUiState != null }
                scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(fifo)) }
                check(sent.await(10, TimeUnit.SECONDS))
                val deadline = SystemClock.uptimeMillis() + 15_000
                while ((AndroidImportJob.state.value?.copiedBytes ?: 0) < 65536 &&
                    SystemClock.uptimeMillis() < deadline
                    ) SystemClock.sleep(
                        25
                    )
                (AndroidImportJob.state.value?.copiedBytes ?: 0) shouldBe 65536L
                scenario.recreate()
                fun find(
                    node: android.view.accessibility.AccessibilityNodeInfo?,
                    labels: Set<String>
                ): android.view.accessibility.AccessibilityNodeInfo? {
                    node ?: return null
                    if (node.text?.toString() in labels) return node
                    for (i in 0 until node.childCount) find(node.getChild(i), labels)?.let { return it }
                    return null
                }
                val end = SystemClock.uptimeMillis() + 15_000
                var clicked = false
                while (!clicked && SystemClock.uptimeMillis() < end) {
                    instrumentation.waitForIdleSync()
                    val root = instrumentation.uiAutomation.rootInActiveWindow
                    if (find(root, setOf("Importing image", "画像を取り込み中")) != null) {
                        var node = find(root, setOf("Cancel", "キャンセル"))
                        while (node != null && !node.isClickable) node = node.parent
                        clicked = node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) ==
                            true
                    }
                    if (!clicked) SystemClock.sleep(50)
                }
                check(clicked) { "import cancellation dialog was not available after recreation" }
                awaitActivity(scenario) { it.loadedUiState != null && it.loadedUiState?.isBusy == false }
                check(writer.isAlive) { "writer ended before cancellation completed" }
                release.countDown()
                scenario.onActivity {
                    it.loadedUiState!!.table.cells.isEmpty() shouldBe true
                    it.viewModel.uiState.operationError shouldBe null
                }
                AndroidProjectRepository(directory).load().cells.isEmpty() shouldBe true
                File(directory, "images").listFiles()!!.size shouldBe 0
            }
        } finally {
            release.countDown()
            writer.join(10_000)
        }
    }

    "終了後の再起動は取込み中の共有状態を再利用する" {
        val fifo = File(directory, "reopen-pipe")
        android.system.Os.mkfifo(fifo.absolutePath, 384)
        val image = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val sent = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writer = Thread {
            fifo.outputStream().use { output ->
                output.write(image)
                output.flush()
                sent.countDown()
                release.await(20, TimeUnit.SECONDS)
            }
        }.apply {
            isDaemon = true
            start()
        }
        lateinit var originalState: dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
        try {
            ActivityScenario.launch(MainActivity::class.java).use { first ->
                awaitActivity(first) { it.loadedUiState != null }
                first.onActivity {
                    originalState = it.viewModel.uiState
                    it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(fifo))
                }
                check(sent.await(10, TimeUnit.SECONDS))
            }
            ActivityScenario.launch(MainActivity::class.java).use { reopened ->
                reopened.onActivity {
                    val shared = it.viewModel.uiState
                    check(shared === originalState)
                    it.loadedUiState shouldBe shared
                    shared.loadStatus shouldBe dev.ponkotuapps.picTsumu.common.ui.LoadStatus.READY
                    shared.isBusy shouldBe true
                    shared.busyReason shouldBe dev.ponkotuapps.picTsumu.common.ui.BusyReason.IMPORTING_IMAGE
                    shared.enqueueBusy(
                        dev.ponkotuapps.picTsumu.common.ui.QueueItemType.EDIT,
                        dev.ponkotuapps.picTsumu.common.ui.BusyReason.EDITING_TABLE
                    ) {
                    } shouldBe false
                }
                release.countDown()
                awaitActivity(
                    reopened
                ) { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
                AndroidProjectRepository(directory).load().cells.size shouldBe 1
            }
        } finally {
            release.countDown()
            AndroidImportJob.cancel()
            writer.join(10_000)
        }
    }

    "画面終了後も取込み結果を共有状態に反映する" {
        val fifo = File(directory, "closed-activity-pipe")
        android.system.Os.mkfifo(fifo.absolutePath, 384)
        val image = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val sent = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writer = Thread {
            fifo.outputStream().use { output ->
                output.write(image)
                output.flush()
                sent.countDown()
                release.await(20, TimeUnit.SECONDS)
            }
        }.apply {
            isDaemon = true
            start()
        }
        lateinit var shared: dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitActivity(scenario) { it.loadedUiState != null }
                scenario.onActivity {
                    shared = it.viewModel.uiState
                    it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(fifo))
                }
                check(sent.await(10, TimeUnit.SECONDS))
            }
            release.countDown()
            val end = SystemClock.uptimeMillis() + 20_000
            while ((shared.snapshot.value.table.cells.size != 1 || shared.snapshot.value.isBusy) &&
                SystemClock.uptimeMillis() < end
                ) SystemClock.sleep(
                    25
                )
            shared.snapshot.value.table.cells.size shouldBe 1
            shared.snapshot.value.isBusy shouldBe false
        } finally {
            release.countDown()
            AndroidImportJob.cancel()
            writer.join(10_000)
        }
    }

    "画面終了後の編集失敗を共有状態に保持する" {
        val started = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        lateinit var shared: dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitActivity(scenario) { it.loadedUiState != null }
                scenario.onActivity { activity ->
                    shared = activity.viewModel.uiState
                    shared.operationError = null
                    shared.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
                        started.countDown()
                        release.await()
                    }
                }
                check(started.await(10, TimeUnit.SECONDS))
                scenario.onActivity { activity ->
                    val expected = activity.loadedUiState!!.table
                    activity.viewModel.picTsumuController.tableController.onEditGrid(
                        dev.ponkotuapps.picTsumu.common.model.GridEdit.REMOVE_ROW,
                        0,
                        expected,
                    )
                }
            }
            release.complete(Unit)
            val end = SystemClock.uptimeMillis() + 20_000
            while (shared.snapshot.value.operationError == null && SystemClock.uptimeMillis() < end) SystemClock.sleep(
                25
            )
            shared.snapshot.value.operationError shouldBe dev.ponkotuapps.picTsumu.common.ui.OperationError.GRID_EDIT
            shared.snapshot.value.isBusy shouldBe false
            ActivityScenario.launch(MainActivity::class.java).use { reopened ->
                awaitActivity(reopened) { it.loadedUiState != null }
                reopened.onActivity { it.viewModel.uiState.operationError shouldBe OperationError.GRID_EDIT }
            }
        } finally {
            release.complete(Unit)
            runCatching { shared.operationError = null }
        }
    }

    "取込み失敗を再生成後の画面に表示する" {
        val fifo = File(directory, "invalid-pipe")
        android.system.Os.mkfifo(fifo.absolutePath, 384)
        val sent = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writer = Thread {
            fifo.outputStream().use { output ->
                output.write("invalid image".toByteArray())
                output.flush()
                sent.countDown()
                release.await(15, TimeUnit.SECONDS)
            }
        }.apply {
            isDaemon = true
            start()
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitActivity(scenario) { it.loadedUiState != null }
                scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(fifo)) }
                check(sent.await(10, TimeUnit.SECONDS))
                scenario.recreate()
                release.countDown()
                awaitActivity(
                    scenario
                ) { it.loadedUiState != null && it.viewModel.uiState.operationError == OperationError.LOAD }
                scenario.onActivity { it.loadedUiState!!.table.cells.isEmpty() shouldBe true }
                scenario.recreate()
                awaitActivity(
                    scenario
                ) { it.loadedUiState != null && it.viewModel.uiState.operationError == OperationError.LOAD }
                val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
                fun containsError(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
                    node ?: return false
                    if (node.text?.toString() in setOf("Could not load the image", "画像を読み込めませんでした")) return true
                    return (0 until node.childCount).any { containsError(node.getChild(it)) }
                }
                val visibleEnd = SystemClock.uptimeMillis() + 5_000
                while (!containsError(automation.rootInActiveWindow) &&
                    SystemClock.uptimeMillis() < visibleEnd
                    ) SystemClock.sleep(
                        25
                    )
                check(
                    containsError(automation.rootInActiveWindow)
                ) { "import failure dialog was not shown after recreation" }
                AndroidProjectRepository(directory).load().cells.isEmpty() shouldBe true
                File(directory, "images").listFiles()!!.size shouldBe 0
            }
        } finally {
            release.countDown()
            writer.join(10_000)
            AndroidImportJob.cancel()
        }
    }

    "サムネイル処理中に画面から中止して元画像と表を保持する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val source = File(directory, "progressive.jpg")
        instrumentation.context.assets.open("progressive-cancel.jpg").use { input ->
            source.outputStream().use {
                input.copyTo(it)
            }
        }
        val original = source.readBytes()
        val fifo = File(directory, "progressive-pipe")
        android.system.Os.mkfifo(fifo.absolutePath, 384)
        val sent = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writer = Thread {
            fifo.outputStream().use { output ->
                output.write(original)
                output.flush()
                sent.countDown()
                release.await(15, TimeUnit.SECONDS)
            }
        }.apply {
            isDaemon = true
            start()
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitActivity(scenario) { it.loadedUiState != null }
                scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(fifo)) }
                check(sent.await(10, TimeUnit.SECONDS))
                fun find(
                    node: android.view.accessibility.AccessibilityNodeInfo?,
                    labels: Set<String>
                ): android.view.accessibility.AccessibilityNodeInfo? {
                    node ?: return null
                    if (node.text?.toString() in labels) return node
                    for (i in 0 until node.childCount) find(node.getChild(i), labels)?.let { return it }
                    return null
                }
                val dialogEnd = SystemClock.uptimeMillis() + 10_000
                var root: android.view.accessibility.AccessibilityNodeInfo? = null
                while (SystemClock.uptimeMillis() < dialogEnd) {
                    instrumentation.waitForIdleSync()
                    root = instrumentation.uiAutomation.rootInActiveWindow
                    if (find(root, setOf("Importing image", "画像を取り込み中")) != null) break
                    SystemClock.sleep(25)
                }
                check(find(root, setOf("Importing image", "画像を取り込み中")) != null) { "import dialog is missing" }
                release.countDown()
                val end = SystemClock.uptimeMillis() + 20_000
                var observed = false
                while (SystemClock.uptimeMillis() < end) {
                    observed = File("/proc/self/fd").listFiles().orEmpty().any { fd ->
                        val target = try { android.system.Os.readlink(fd.absolutePath) } catch (_: Exception) { "" }
                        target.contains("/.pictsumu-render-") && target.contains("/pictsumu-") &&
                            target.endsWith(" (deleted)")
                    }
                    if (observed || AndroidImportJob.state.value == null) break
                    SystemClock.sleep(1)
                }
                check(observed) { "thumbnail intermediate decode was not observed" }
                root = instrumentation.uiAutomation.rootInActiveWindow
                var cancel = find(root, setOf("Cancel", "キャンセル"))
                while (cancel != null && !cancel.isClickable) cancel = cancel.parent
                check(cancel?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true)
                awaitActivity(scenario) { AndroidImportJob.state.value == null && it.loadedUiState?.isBusy == false }
                scenario.onActivity {
                    it.loadedUiState!!.table.cells.isEmpty() shouldBe true
                    it.viewModel.uiState.operationError shouldBe null
                }
                source.readBytes().toList() shouldBe original.toList()
                AndroidProjectRepository(directory).load().cells.isEmpty() shouldBe true
                File(directory, "images").listFiles()!!.size shouldBe 0
                File(directory, "thumbnail-work").listFiles().orEmpty().size shouldBe 0
            }
        } finally {
            release.countDown()
            AndroidImportJob.cancel()
            writer.join(10_000)
            val cleanupEnd = SystemClock.uptimeMillis() + 20_000
            while (AndroidImportJob.state.value != null && SystemClock.uptimeMillis() < cleanupEnd) SystemClock.sleep(
                25
            )
            check(AndroidImportJob.state.value == null) { "import did not stop during test cleanup" }
        }
    }

    "保存タブから指定フォルダへ画像を保存して表を維持する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val source = File(directory, "picked.png")
        instrumentation.context.assets.open("input.png").use { input -> source.outputStream().use { input.copyTo(it) } }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null }
            scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(source)) }
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
            scenario.onActivity {
                it.viewModel.picTsumuController.saveController.onOutputNameChange("ui-save-${System.nanoTime()}")
                it.viewModel.picTsumuController.saveController.onOutputFolderChange("PicTsumuTest")
                it.viewModel.picTsumuController.saveController.onOutputSettingsChange(
                    it.loadedUiState!!.table.output.copy(
                        format = dev.ponkotuapps.picTsumu.common.model.ProjectTable.OutputFormat.WEBP,
                        webpQuality = 90,
                        outer = dev.ponkotuapps.picTsumu.common.model.ProjectTable.Padding(1, 2, 3, 4),
                        horizontalGap = 5
                    )
                )
                it.loadedUiState!!.select(dev.ponkotuapps.picTsumu.common.ui.Screen.Save)
            }
            awaitActivity(scenario) {
                !it.viewModel.uiState.previewLoading && it.viewModel.uiState.previewImage != null &&
                    it.loadedUiState?.isBusy == false
            }
            scenario.onActivity { it.viewModel.picTsumuController.saveController.onSave() }
            val deadline = SystemClock.uptimeMillis() + 30_000
            while (AndroidSaveJob.state.value is SaveState.Running &&
                SystemClock.uptimeMillis() < deadline
                ) SystemClock.sleep(
                    20
                )
            val result = AndroidSaveJob.state.value
            check(result is SaveState.Succeeded) { "Save failed: $result" }
            try {
                result.output.relativePath shouldBe "Pictures/PicTsumuTest/"
                result.output.displayName.endsWith(".webp") shouldBe true
                val saved = context.contentResolver.openInputStream(result.output.uri)!!.use {
                    android.graphics.BitmapFactory.decodeStream(it)
                }
                requireNotNull(saved).recycle()
                awaitActivity(scenario) { it.loadedUiState?.isBusy == false }
                scenario.onActivity { it.loadedUiState!!.table.cells.size shouldBe 1 }
                scenario.recreate()
                awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 1 }
                scenario.onActivity {
                    it.loadedUiState!!.table.output.format shouldBe
                        dev.ponkotuapps.picTsumu.common.model.ProjectTable.OutputFormat.WEBP
                    it.loadedUiState!!.table.output.webpQuality shouldBe 90
                    it.loadedUiState!!.table.output.outer shouldBe
                        dev.ponkotuapps.picTsumu.common.model.ProjectTable.Padding(1, 2, 3, 4)
                    it.loadedUiState!!.table.output.horizontalGap shouldBe 5L
                    it.viewModel.picTsumuController.preferences.androidOutputFolder.value shouldBe "PicTsumuTest"
                }
            } finally { context.contentResolver.delete(result.output.uri, null, null) }
        }
    }

    "取込み後の表から JNI プレビューを生成する" {
        val source = File(directory, "picked.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null }
            scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(source)) }
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false }
            scenario.onActivity { it.loadedUiState!!.select(dev.ponkotuapps.picTsumu.common.ui.Screen.Save) }
            awaitActivity(scenario) {
                !it.viewModel.uiState.previewLoading && (
                    it.viewModel.uiState.previewImage != null ||
                        it.viewModel.uiState.previewError != null
                    )
            }
            scenario.onActivity {
                it.viewModel.uiState.previewError shouldBe null
                (
                    it.viewModel.uiState.previewImage!!.width > 0 &&
                        it.viewModel.uiState.previewImage!!.height > 0
                    ) shouldBe
                    true
                it.loadedUiState!!.isBusy shouldBe false
            }
        }
    }

    "選択結果を取り込み Activity の再生成後も表を復元する" {
        val source = File(directory, "picked.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null }
            scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(null) }
            scenario.onActivity { it.loadedUiState!!.table.cells.isEmpty() shouldBe true }
            scenario.onActivity { it.viewModel.picTsumuController.saveController.onOutputNameChange("旅行-😀") }
            scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(source)) }
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 1 }
            scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(source), -1, 0) }
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 2 }
            scenario.recreate()
            awaitActivity(
                scenario
            ) { it.loadedUiState?.table?.cells?.size == 2 && it.loadedUiState?.outputName == "旅行-😀" }
            val expected = AndroidProjectRepository(directory).load()
            expected.cells.size shouldBe 2
            expected.columns shouldBe 2
            expected.cells.map { it.x }.toSet() shouldBe setOf(0, 1)
            expected.cells.map { it.imageFile }.toSet().size shouldBe 2
            expected.output.nameTemplate shouldBe "旅行-😀"
            expected.cells.forEach { cell ->
                AndroidProjectRepository(directory).imageFile(cell.imageFile).readBytes().toList() shouldBe
                    source.readBytes().toList()
            }
            scenario.onActivity {
                it.viewModel.picTsumuController.tableController.onRemoveImage(0, 0)
            }
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 1 }
            scenario.recreate()
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.size == 1 }
            scenario.onActivity { it.loadedUiState!!.table.columns shouldBe 1 }
            scenario.onActivity {
                it.viewModel.picTsumuController.tableController.onRemoveImage(0, 0)
            }
            awaitActivity(scenario) { it.loadedUiState?.table?.cells?.isEmpty() == true }
            val empty = AndroidProjectRepository(directory).load()
            empty.rows shouldBe 1
            empty.columns shouldBe 1
            empty.output.nameTemplate shouldBe "旅行-😀"
            source.exists() shouldBe true
        }
    }

    "出力名と保存先は確定直後にそれぞれ保存される" {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null && !it.loadedUiState!!.isBusy }
            val saved = CountDownLatch(1)
            scenario.onActivity {
                it.viewModel.picTsumuController.saveController.onOutputNameChange("confirmed-name")
                it.viewModel.picTsumuController.saveController.onOutputFolderChange("PicTsumuTest/confirmed")
                it.viewModel.uiState.enqueue(
                    dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER
                ) { saved.countDown() }
            }
            check(saved.await(10, TimeUnit.SECONDS))
            val stored = AndroidProjectRepository(directory).load()
            stored.output.nameTemplate shouldBe "confirmed-name"
            koin.get<AppPref>().androidOutputFolder.value shouldBe "PicTsumuTest/confirmed"
        }
    }

    "出力名と保存先を Activity の Bundle に保存しない" {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null }
            scenario.onActivity {
                val bundle = android.os.Bundle()
                it.viewModel.saveState(bundle)
                bundle.containsKey("output_name_draft") shouldBe false
                bundle.containsKey("output_folder_draft") shouldBe false
            }
        }
    }

    "読めない画像では空表を保持してエラーを表示する" {
        val source = File(directory, "invalid").apply { writeText("not an image") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(scenario) { it.loadedUiState != null }
            scenario.onActivity { it.viewModel.imageImportController.acceptPickedImage(Uri.fromFile(source)) }
            awaitActivity(scenario) { it.viewModel.uiState.operationError != null }
            scenario.onActivity { it.loadedUiState!!.table.cells.isEmpty() shouldBe true }
            AndroidProjectRepository(directory).load().cells.isEmpty() shouldBe true
        }
    }

    "破損した保存済み表を空表として開かない" {
        val project = File(directory, "project.json").apply { writeText("broken") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitActivity(
                scenario
            ) {
                (it.viewModel.picTsumuController.operationController as AndroidOperationController)
                    .presentation.loadStatus.value == LoadStatus.FAILED
            }
            scenario.onActivity { it.loadedUiState shouldBe null }
            project.readText() shouldBe "broken"
        }
    }
})

private fun awaitActivity(scenario: ActivityScenario<MainActivity>, predicate: (MainActivity) -> Boolean) {
    val deadline = SystemClock.uptimeMillis() + 15_000
    while (SystemClock.uptimeMillis() < deadline) {
        var satisfied = false
        scenario.onActivity { satisfied = predicate(it) }
        if (satisfied) return
        SystemClock.sleep(25)
    }
    error("Timed out waiting for activity state")
}

/** Multiple picker results always await the wrap-column dialog, even for two images. */
private fun confirmDropColumns() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val deadline = SystemClock.uptimeMillis() + 15_000
    while (SystemClock.uptimeMillis() < deadline) {
        instrumentation.waitForIdleSync()
        val root = instrumentation.uiAutomation.rootInActiveWindow
        val dialogVisible = listOf("Add multiple images: wrap columns", "まとめて追加：折返し列数").any { title ->
            root?.findAccessibilityNodeInfosByText(title).orEmpty().any { it.isVisibleToUser }
        }
        if (dialogVisible) {
            val confirmed = root?.findAccessibilityNodeInfosByText("OK").orEmpty().any { candidate ->
                var node: AccessibilityNodeInfo? = candidate
                while (node != null && !node.isClickable) node = node.parent
                node?.isEnabled == true && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            if (confirmed) return
        }
        SystemClock.sleep(50)
    }
    error("Wrap-column dialog did not become available")
}
