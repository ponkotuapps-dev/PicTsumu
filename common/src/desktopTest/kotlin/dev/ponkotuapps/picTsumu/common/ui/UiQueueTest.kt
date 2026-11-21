package dev.ponkotuapps.picTsumu.common.ui

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicIntegerArray
import kotlin.concurrent.thread

class UiQueueTest : FreeSpec({
    "ピッカーからの busy 引き継ぎ中に別の編集を受け付けない" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        state.enqueueLoad("project") { state.completeInitialLoad("project", state.table) } shouldBe true
        withTimeout(5_000) { state.snapshot.first { it.loadStatus == LoadStatus.READY && !it.isBusy } }
        state.tryBeginBusy(BusyReason.PICKING_IMAGE) shouldBe true
        val release = CompletableDeferred<Unit>()
        state.enqueueBusyFrom(QueueItemType.IMPORT, BusyReason.PICKING_IMAGE, BusyReason.EDITING_TABLE) { release.await() } shouldBe true
        state.busyReason shouldBe BusyReason.EDITING_TABLE
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {} shouldBe false
        release.complete(Unit)
        withTimeout(5_000) { state.snapshot.first { !it.isBusy } }
        state.closeQueue()
    }
    "画面操作とキュー処理が同時に開始しても一方だけを受け付ける" {
        for (reason in listOf(BusyReason.PICKING_DESTINATION, BusyReason.SAVE_PERMISSION)) repeat(50) {
            val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
            val start = CountDownLatch(1)
            val release = CompletableDeferred<Unit>()
            val accepted = AtomicIntegerArray(2)
            val picker = thread {
                start.await()
                if (state.tryBeginBusy(reason)) accepted.set(0, 1)
            }
            val queued = thread {
                start.await()
                if (state.enqueueBusy(QueueItemType.PREVIEW, BusyReason.PREVIEW) { release.await() }) accepted.set(1, 1)
            }
            start.countDown()
            picker.join(5_000); queued.join(5_000)
            check(!picker.isAlive && !queued.isAlive)
            (accepted.get(0) + accepted.get(1)) shouldBe 1
            if (accepted.get(0) == 1) state.clearBusyReason(reason)
            release.complete(Unit)
            withTimeout(5_000) { state.snapshot.first { !it.isBusy } }
            state.closeQueue()
        }
    }
    "回収警告が同時に追加されても対象と理由を失わない" {
        val state = PicTsumuUiState()
        val start = CountDownLatch(1)
        val producers = (0 until 4).map { producer ->
            thread {
                start.await()
                repeat(25) { index ->
                    state.addCleanupWarning("/path/$producer/$index" to "reason-$producer-$index")
                }
            }
        }
        start.countDown()
        producers.forEach { it.join(5_000); check(!it.isAlive) }
        val expected = (0 until 4).flatMap { producer ->
            (0 until 25).map { index -> "/path/$producer/$index" to "reason-$producer-$index" }
        }.toSet()
        state.snapshot.value.cleanupWarnings.size shouldBe 100
        state.snapshot.value.cleanupWarnings.toSet() shouldBe expected
        repeat(100) { state.dismissCleanupWarning() }
        state.cleanupWarning shouldBe null
    }
    "並行する投入と終了で各項目の完了処理は一度だけ呼ばれる" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val entered = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        val start = CountDownLatch(1)
        val counts = AtomicIntegerArray(210)
        state.enqueue(QueueItemType.OTHER) { entered.complete(Unit); never.await() }
        withTimeout(5_000) { entered.await() }
        for (index in 0 until 10) {
            state.enqueue(QueueItemType.OTHER, onCompletion = { counts.incrementAndGet(index) }) { error("must not run") }
        }
        val producers = (0 until 4).map { producer ->
            thread(name = "queue-test-$producer") {
                start.await()
                repeat(50) { offset ->
                    val index = 10 + producer * 50 + offset
                    try {
                        state.enqueue(QueueItemType.OTHER, onCompletion = { counts.incrementAndGet(index) }) { error("must not run") }
                    } catch (_: IllegalStateException) {
                        // 終了済みなら送信が拒否される。
                    }
                }
            }
        }
        start.countDown()
        withTimeout(5_000) { state.closeQueue() }
        producers.forEach { it.join(5_000); check(!it.isAlive) }
        for (index in 0 until counts.length()) counts.get(index) shouldBe 1
    }
    "破棄時の後処理が失敗しても残りの項目と busy を解放する" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val started = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        val reported = mutableListOf<QueueItemType>()
        val lastDiscarded = CompletableDeferred<Unit>()
        state.onQueueFailure = { type, _ -> reported.add(type) }
        state.enqueue(QueueItemType.OTHER) { started.complete(Unit); never.await() }
        withTimeout(5_000) { started.await() }
        state.enqueue(QueueItemType.SETTINGS, onCompletion = { error("cleanup failed") }) { error("must not run") }
        state.enqueueBusy(QueueItemType.IMPORT, BusyReason.IMPORTING_IMAGE, onDiscard = { error("discard failed") }) { error("must not run") } shouldBe true
        state.enqueue(QueueItemType.OTHER, onCompletion = { lastDiscarded.complete(Unit) }) { error("must not run") }
        withTimeout(5_000) { state.closeQueue() }
        reported shouldBe listOf(QueueItemType.SETTINGS, QueueItemType.IMPORT)
        lastDiscarded.isCompleted shouldBe true
        state.isBusy shouldBe false
    }
    "the same project is not reloaded while its shared edit is running" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val project = "project-a"
        state.enqueueLoad(project) {
            check(state.completeInitialLoad(project, state.table))
        } shouldBe true
        withTimeout(5_000) { state.snapshot.first { it.loadStatus == LoadStatus.READY && !it.isBusy } }
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {
            entered.complete(Unit)
            release.await()
        } shouldBe true
        withTimeout(5_000) { entered.await() }
        state.enqueueLoad(project) { error("same project was reloaded") } shouldBe false
        state.loadStatus shouldBe LoadStatus.READY
        state.busyReason shouldBe BusyReason.EDITING_TABLE
        state.isBusy shouldBe true
        release.complete(Unit)
        withTimeout(5_000) { state.snapshot.first { !it.isBusy } }
        state.closeQueue()
    }

    "initial load reserves LOADING while waiting and prevents edits" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val blocking = CompletableDeferred<Unit>()
        val releaseBlocker = CompletableDeferred<Unit>()
        val loading = CompletableDeferred<Unit>()
        val finishLoad = CompletableDeferred<Unit>()
        state.enqueue(QueueItemType.OTHER) { blocking.complete(Unit); releaseBlocker.await() }
        withTimeout(5_000) { blocking.await() }
        val project = "project-a"
        state.enqueueLoad(project) {
            state.beginLoading()
            loading.complete(Unit)
            finishLoad.await()
            state.completeInitialLoad(project, state.table) shouldBe true
        } shouldBe true
        state.loadStatus shouldBe LoadStatus.LOADING
        state.busyReason shouldBe BusyReason.LOADING
        state.isBusy shouldBe true
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {} shouldBe false
        state.enqueueLoad(project) { error("duplicate load") } shouldBe false
        releaseBlocker.complete(Unit)
        withTimeout(5_000) { loading.await() }
        state.busyReason shouldBe BusyReason.LOADING
        finishLoad.complete(Unit)
        withTimeout(5_000) { state.snapshot.first { it.loadStatus == LoadStatus.READY && !it.isBusy } }
        state.busyReason shouldBe BusyReason.IDLE
        state.closeQueue()
    }

    "reopening a saved project does not replace its save busy reason" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val project = "project-a"
        state.enqueueLoad(project) { state.completeInitialLoad(project, state.table) } shouldBe true
        withTimeout(5_000) { state.snapshot.first { it.loadStatus == LoadStatus.READY && !it.isBusy } }
        state.updateBusyReason(BusyReason.SAVING)
        state.enqueueLoad(project) { error("save triggered reload") } shouldBe false
        state.enqueueLoad("other-project") { error("loaded while saving") } shouldBe false
        state.loadStatus shouldBe LoadStatus.READY
        state.busyReason shouldBe BusyReason.SAVING
        state.isBusy shouldBe true
        state.clearBusyReason(BusyReason.SAVING)
        state.closeQueue()
    }

    "discarding an initial load reports failure and releases LOADING" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val started = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        state.enqueue(QueueItemType.OTHER) { started.complete(Unit); never.await() }
        withTimeout(5_000) { started.await() }
        state.enqueueLoad("project-a") { error("discarded load ran") } shouldBe true
        state.busyReason shouldBe BusyReason.LOADING
        state.isBusy shouldBe true
        state.closeQueue()
        state.loadStatus shouldBe LoadStatus.FAILED
        state.busyReason shouldBe BusyReason.IDLE
        state.isBusy shouldBe false
    }

    "closing a queue before it starts rejects new work" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        state.closeQueue()
        var discarded = 0
        var completed = 0
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE, onDiscard = { discarded++ }) {} shouldBe false
        runCatching { state.enqueue(QueueItemType.OTHER, onCompletion = { completed++ }) {} }.isFailure shouldBe true
        discarded shouldBe 1
        completed shouldBe 1
        state.busyReason shouldBe BusyReason.IDLE
    }

    "a cancelled scope discards busy work before the receiver starts" {
        val executor = Executors.newSingleThreadExecutor()
        val dispatcher = executor.asCoroutineDispatcher()
        val occupied = CountDownLatch(1)
        val release = CountDownLatch(1)
        val parent = SupervisorJob()
        try {
            executor.submit { occupied.countDown(); release.await() }
            check(occupied.await(5, TimeUnit.SECONDS))
            val state = PicTsumuUiState(queueScope = CoroutineScope(parent + dispatcher))
            state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) { error("cancelled work ran") } shouldBe true
            parent.cancel()
            release.countDown()
            withTimeout(5_000) { state.closeQueue() }
            state.busyReason shouldBe BusyReason.IDLE
        } finally {
            release.countDown()
            parent.cancel()
            dispatcher.close()
        }
    }

    "closing waits for running cleanup and discards queued busy work" {
        coroutineScope {
            val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
            val entered = CompletableDeferred<Unit>()
            val never = CompletableDeferred<Unit>()
            val cleaning = CompletableDeferred<Unit>()
            val allowCleanup = CompletableDeferred<Unit>()
            state.enqueue(QueueItemType.OTHER) {
                try {
                    entered.complete(Unit)
                    never.await()
                } finally {
                    withContext(NonCancellable) {
                        cleaning.complete(Unit)
                        allowCleanup.await()
                    }
                }
            }
            withTimeout(5_000) { entered.await() }
            state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) { error("queued work ran") } shouldBe true
            val closing = async { state.closeQueue() }
            try {
                withTimeout(5_000) { cleaning.await() }
                closing.isCompleted shouldBe false
                state.busyReason shouldBe BusyReason.EDITING_TABLE
            } finally {
                allowCleanup.complete(Unit)
            }
            withTimeout(5_000) { closing.await() }
            state.busyReason shouldBe BusyReason.IDLE
            state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {} shouldBe false
        }
    }

    "busy work reserves immediately and rejects other work until completion" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val blockerStarted = CompletableDeferred<Unit>()
        val releaseBlocker = CompletableDeferred<Unit>()
        val busyStarted = CompletableDeferred<Unit>()
        val releaseBusy = CompletableDeferred<Unit>()
        state.enqueue(QueueItemType.OTHER) { blockerStarted.complete(Unit); releaseBlocker.await() }
        withTimeout(5_000) { blockerStarted.await() }
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {
            busyStarted.complete(Unit); releaseBusy.await()
        } shouldBe true
        state.busyReason shouldBe BusyReason.EDITING_TABLE
        state.enqueueBusy(QueueItemType.PREVIEW, BusyReason.PREVIEW) {} shouldBe false
        releaseBlocker.complete(Unit)
        withTimeout(5_000) { busyStarted.await() }
        state.busyReason shouldBe BusyReason.EDITING_TABLE
        releaseBusy.complete(Unit)
        withTimeout(5_000) { state.snapshot.first { !it.isBusy } }
        state.closeQueue()
    }

    "concurrent busy requests admit only one operation" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val gate = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        val pool = Executors.newFixedThreadPool(2)
        try {
            val requests = List(2) {
                pool.submit<Boolean> {
                    gate.await()
                    state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) { release.await() }
                }
            }
            gate.countDown()
            requests.map { it.get(5, TimeUnit.SECONDS) }.count { it } shouldBe 1
            state.busyReason shouldBe BusyReason.EDITING_TABLE
            release.complete(Unit)
            withTimeout(5_000) { state.snapshot.first { !it.isBusy } }
        } finally {
            release.complete(Unit)
            state.closeQueue()
            pool.shutdownNow()
        }
    }

    "busy work releases its reservation when it fails" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val failed = CompletableDeferred<Unit>()
        state.onQueueFailure = { _, _ -> failed.complete(Unit) }
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {
            throw IllegalStateException("test")
        } shouldBe true
        withTimeout(5_000) { failed.await() }
        state.busyReason shouldBe BusyReason.IDLE
        state.closeQueue()
    }

    "discarded busy work and a closed queue release their reservations" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val entered = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        state.enqueue(QueueItemType.OTHER) { entered.complete(Unit); never.await() }
        withTimeout(5_000) { entered.await() }
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) { error("discarded work ran") } shouldBe true
        state.closeQueue()
        withTimeout(5_000) { state.snapshot.first { !it.isBusy } }
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {} shouldBe false
        state.busyReason shouldBe BusyReason.IDLE
    }

    "a completed table is applied while keeping the busy reason and name draft" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        state.updateOutputName("draft")
        state.updateBusyReason(BusyReason.EDITING_TABLE)
        state.replaceTableWhileBusy(ProjectTable(1, 1, 1, emptyList(), emptyList()), BusyReason.EDITING_TABLE)
        state.busyReason shouldBe BusyReason.EDITING_TABLE
        state.table.revision shouldBe 1L
        state.table.output.nameTemplate shouldBe "draft"
        state.outputName shouldBe "draft"
        state.closeQueue()
    }

    "queue cancellation runs cleanup without reporting an operation error" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val entered = CompletableDeferred<Unit>()
        val cleanup = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        var reported = false
        state.onQueueFailure = { _, _ -> reported = true }
        state.enqueue(QueueItemType.EDIT) {
            try {
                entered.complete(Unit)
                never.await()
            } finally {
                cleanup.complete(Unit)
            }
        }
        withTimeout(5_000) { entered.await() }
        state.closeQueue()
        withTimeout(5_000) { cleanup.await() }
        reported shouldBe false
    }

    "cancelled running work can publish its final preview state" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val entered = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        state.enqueueBusy(QueueItemType.PREVIEW, BusyReason.PREVIEW) {
            state.previewLoading = true
            try {
                entered.complete(Unit)
                never.await()
            } catch (_: CancellationException) {
                state.previewError = "cancelled"
            } finally {
                state.previewLoading = false
            }
        } shouldBe true
        withTimeout(5_000) { entered.await() }
        state.closeQueue()
        state.previewError shouldBe "cancelled"
        state.previewLoading shouldBe false
        state.busyReason shouldBe BusyReason.IDLE
    }

    "an operation cancellation does not cancel the queue" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val done = CompletableDeferred<Unit>()
        val errors = mutableListOf<QueueItemType>()
        state.onQueueFailure = { type, _ -> errors.add(type) }
        state.enqueue(QueueItemType.EDIT) { throw CancellationException("operation stopped") }
        state.enqueue(QueueItemType.LOAD) { done.complete(Unit) }
        withTimeout(5_000) { done.await() }
        errors.toList() shouldBe listOf(QueueItemType.EDIT)
        state.closeQueue()
    }

    "a failing error reporter does not stop subsequent work" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val done = CompletableDeferred<Unit>()
        val reported = CompletableDeferred<QueueItemType>()
        state.onQueueFailure = { type, _ -> reported.complete(type); error("reporting failed") }
        state.enqueue(QueueItemType.EDIT) { error("operation failed") }
        state.enqueue(QueueItemType.PREVIEW) { done.complete(Unit) }
        withTimeout(5_000) { done.await() }
        reported.await() shouldBe QueueItemType.EDIT
        state.closeQueue()
    }

    "queue waits for suspended operations and continues after failure" {
        val state = PicTsumuUiState(queueScope = CoroutineScope(Dispatchers.Default))
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        state.onQueueFailure = { type, _ -> events.add("failed:$type") }
        state.enqueue(QueueItemType.LOAD) {
            events.add("first")
            entered.complete(Unit)
            release.await()
            events.add("released")
        }
        state.enqueue(QueueItemType.EDIT) { throw IllegalStateException("test") }
        state.enqueue(QueueItemType.PREVIEW) { events.add("last"); done.complete(Unit) }
        withTimeout(5_000) { entered.await() }
        events.toList() shouldBe listOf("first")
        release.complete(Unit)
        withTimeout(5_000) { done.await() }
        events.toList() shouldBe listOf("first", "released", "failed:EDIT", "last")
        state.closeQueue()
        runCatching { state.enqueue(QueueItemType.OTHER) {} }.isFailure shouldBe true
    }
})
