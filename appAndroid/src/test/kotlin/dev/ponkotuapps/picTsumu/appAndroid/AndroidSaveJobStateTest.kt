@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Context
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.SaveJobRequest
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal class AndroidSaveJobStateTest : FreeSpec({
    val ui = dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState()
    beforeSpec { org.koin.core.context.startKoin { modules(org.koin.dsl.module { single { ui } }) } }
    afterSpec { org.koin.core.context.stopKoin() }
    "権限待ち要求は変更から独立して一度だけ取り出せる" {
        AndroidSaveJob.takePermissionRequest()
        AndroidSaveJob.complete(SaveState.Idle)
        val cells = mutableListOf(ProjectTable.Cell(0, 0, "/original"))
        val table = ProjectTable(0, 1, 1, cells, emptyList())
        val request = SaveJobRequest(table, LayoutOptions(), "folder")
        try {
            AndroidSaveJob.beginPermissionRequest(request) shouldBe true
            cells.clear()
            AndroidSaveJob.beginPermissionRequest(request) shouldBe false
            val stored = checkNotNull(AndroidSaveJob.takePermissionRequest())
            stored.table.cells.single().imageFile shouldBe "/original"
            stored.folder shouldBe "folder"
            AndroidSaveJob.takePermissionRequest() shouldBe null
            AndroidSaveJob.state.value shouldBe SaveState.Idle
        } finally {
            AndroidSaveJob.takePermissionRequest()
            AndroidSaveJob.complete(SaveState.Idle)
        }
    }
    "保存権限要求はその時点の画面コールバックで起動し拒否結果を処理する" {
        val activityState = MutableStateFlow(MainActivityState())
        val controller = AndroidOutputController(
            ui,
            mockk<Application>(),
            activityState,
        )
        val context = mockk<Context>()
        val permissions = listOf("test.permission")
        try {
            var launched: List<String>? = null
            controller.requestSave(
                SaveJobRequest(ui.table, LayoutOptions(), ""),
                context,
                { permissions },
                confirmPermission = {
                    launched shouldBe null
                    AndroidSaveJob.permissionRequest.value shouldBe null
                    ui.busyReason shouldBe BusyReason.SAVE_PERMISSION
                    true
                },
            ) { launched = it.toList() }
            launched shouldBe permissions
            ui.busyReason shouldBe BusyReason.SAVE_PERMISSION
            checkNotNull(AndroidSaveJob.permissionRequest.value)
            // Activity の再生成後は、結果を届けた側の引数を使用する。
            controller.receiveSavePermissions(mockk<Context>()) { permissions }
            activityState.value.permissionDenied shouldBe true
            AndroidSaveJob.permissionRequest.value shouldBe null
            ui.busyReason shouldBe BusyReason.IDLE
        } finally {
            AndroidSaveJob.takePermissionRequest()
            ui.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
    }
    "通知権限の説明中は再保存を拒否し取消後に予約を解放する" {
        val activityState = MutableStateFlow(MainActivityState())
        val controller = AndroidOutputController(ui, mockk<Application>(), activityState)
        val context = mockk<Context>()
        val request = SaveJobRequest(ui.table, LayoutOptions(), "")
        val permissions = { listOf("test.permission") }
        val entered = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Boolean>()
        try {
            coroutineScope {
                val pending = launch {
                    controller.requestSave(
                        request,
                        context,
                        permissions,
                        confirmPermission = {
                            entered.complete(Unit)
                            answer.await()
                        },
                    ) { error("cancelled explanation must not launch permissions") }
                }
                entered.await()
                ui.busyReason shouldBe BusyReason.SAVE_PERMISSION
                AndroidSaveJob.permissionRequest.value shouldBe null
                controller.requestSave(
                    request,
                    context,
                    permissions,
                    confirmPermission = { error("another explanation must not be shown") },
                ) { error("another permission request must not be launched") }
                answer.complete(false)
                pending.join()
            }
            ui.busyReason shouldBe BusyReason.IDLE
            AndroidSaveJob.permissionRequest.value shouldBe null
            activityState.value shouldBe MainActivityState()
        } finally {
            AndroidSaveJob.takePermissionRequest()
            ui.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
    }
    "説明待機の画面破棄でも通知権限を要求せず予約を解放する" {
        val activityState = MutableStateFlow(MainActivityState())
        val controller = AndroidOutputController(ui, mockk<Application>(), activityState)
        try {
            io.kotest.assertions.throwables.shouldThrow<kotlinx.coroutines.CancellationException> {
                controller.requestSave(
                    SaveJobRequest(ui.table, LayoutOptions(), ""),
                    mockk<Context>(),
                    { listOf("test.permission") },
                    confirmPermission = { throw kotlinx.coroutines.CancellationException("screen disposed") },
                ) { error("disposed explanation must not launch permissions") }
            }
            ui.busyReason shouldBe BusyReason.IDLE
            AndroidSaveJob.permissionRequest.value shouldBe null
            activityState.value.activityError shouldBe null
        } finally {
            AndroidSaveJob.takePermissionRequest()
            ui.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
    }
    "保存権限ピッカー起動失敗時に予約と要求を回収する" {
        val activityState = MutableStateFlow(MainActivityState())
        val controller = AndroidOutputController(
            ui,
            mockk<Application>(),
            activityState,
        )
        try {
            controller.requestSave(
                SaveJobRequest(ui.table, LayoutOptions(), ""),
                mockk<Context>(),
                { listOf("test.permission") },
                confirmPermission = { true },
            ) {
                error("permission launcher failed")
            }
            activityState.value.activityError shouldBe "permission launcher failed"
            AndroidSaveJob.permissionRequest.value shouldBe null
            ui.busyReason shouldBe BusyReason.IDLE
        } finally {
            AndroidSaveJob.takePermissionRequest()
            ui.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
    }
    "進捗とログの同時更新でどちらも失わない" {
        try {
            repeat(200) { index ->
                AndroidSaveJob.complete(SaveState.Running)
                coroutineScope {
                    val start = CompletableDeferred<Unit>()
                    val progress = launch(AndroidDispatcherProvider().default) {
                        start.await()
                        AndroidSaveJob.progress(index.toLong(), 200)
                    }
                    val log = launch(AndroidDispatcherProvider().default) {
                        start.await()
                        AndroidSaveJob.log("message-$index")
                    }
                    start.complete(Unit)
                    progress.join()
                    log.join()
                }
                val state = ui.saveProgress.value
                state.row shouldBe index.toLong()
                state.total shouldBe 200L
                state.log.endsWith("message-$index\n") shouldBe true
            }
        } finally {
            AndroidSaveJob.complete(SaveState.Idle)
        }
    }
    "Activity がなくても保存完了時に編集禁止を解除する" {
        try {
            ui.updateBusyReason(BusyReason.SAVE_PERMISSION)
            AndroidSaveJob.complete(SaveState.Running)
            ui.busyReason shouldBe BusyReason.SAVING
            AndroidSaveJob.complete(SaveState.Cancelled)
            ui.busyReason shouldBe BusyReason.IDLE
            ui.updateBusyReason(BusyReason.EDITING_TABLE)
            AndroidSaveJob.complete(SaveState.Idle)
            ui.busyReason shouldBe BusyReason.EDITING_TABLE
        } finally {
            ui.clearBusyReason(BusyReason.EDITING_TABLE)
            AndroidSaveJob.complete(SaveState.Idle)
        }
    }
    "完了後の進捗やログは完了状態を変更しない" {
        try {
            AndroidSaveJob.complete(SaveState.Failed("failure"))
            AndroidSaveJob.progress(1, 10)
            AndroidSaveJob.log("late callback")
            AndroidSaveJob.state.value shouldBe SaveState.Failed("failure")
        } finally {
            AndroidSaveJob.complete(SaveState.Idle)
        }
    }
    "通知処理が失敗しても保存結果を確定する" {
        val errors = mutableListOf<Throwable>()
        val stopFailure = IllegalStateException("stop failed")
        val notificationFailure = IllegalStateException("notification failed")
        var completed: SaveState? = null
        completeSaveJob(
            state = SaveState.Failed("save failed"),
            foreground = true,
            stopForeground = { throw stopFailure },
            notifyResult = { throw notificationFailure },
            report = errors::add,
            complete = { completed = it },
        )
        errors shouldBe listOf(stopFailure, notificationFailure)
        completed shouldBe SaveState.Failed("save failed")
        var notified = false
        completeSaveJob(
            state = SaveState.Cancelled,
            foreground = false,
            stopForeground = { error("not foreground") },
            notifyResult = { notified = true },
            report = errors::add,
            complete = { completed = it },
        )
        notified shouldBe false
        completed shouldBe SaveState.Cancelled
    }
    "保存開始時の例外をスタックトレース付きで履歴に記録する" {
        val failure = IllegalStateException("foreground start failed")
        var recorded: dev.ponkotuapps.picTsumu.common.db.SaveFailure? = null
        val state = saveFailureState(failure) { recorded = it }
        state shouldBe SaveState.Failed("foreground start failed")
        val entry = requireNotNull(recorded)
        (entry.timestampMillis > 0) shouldBe true
        entry.errorDetail.contains("IllegalStateException: foreground start failed") shouldBe true
    }
    "保存用作業領域の回収失敗を検出する" {
        val directory = java.nio.file.Files.createTempDirectory("save-cleanup-test").toFile()
        try {
            saveWorkCleanupFailure(directory) { true } shouldBe null
            val failure = saveWorkCleanupFailure(directory) { false }
            check(failure is java.io.IOException)
            check(failure.message!!.contains(directory.path))
            val denied = SecurityException("denied")
            saveWorkCleanupFailure(directory) { throw denied } shouldBe denied
        } finally {
            directory.deleteRecursively()
        }
        saveWorkCleanupFailure(directory) { false } shouldBe null
    }
    "中止後でも未完成画像を回収できなければ失敗を表示する" {
        val cancelled = java.util.concurrent.CancellationException("cancelled")
        val cleanup = IllegalStateException("delete denied")
        saveCleanupFailure("content://test/image/1", cancelled) { 1 } shouldBe cancelled
        val failure = saveCleanupFailure("content://test/image/1", cancelled) { throw cleanup }
        check(failure is IncompleteImageCleanupException)
        val missing = saveCleanupFailure("content://test/image/2", cancelled) { 0 }
        check(missing is IncompleteImageCleanupException)
        missing.suppressedExceptions.single().message shouldBe "The incomplete image was not removed"
        isSaveCancellation(cancelled) shouldBe true
        isSaveCancellation(failure) shouldBe false
        failure.message!!.contains("content://test/image/1") shouldBe true
        failure.cause shouldBe cancelled
        failure.suppressedExceptions.toList() shouldBe listOf(cleanup)
        val state = saveFailureState(failure) { entry ->
            entry.errorDetail.contains("delete denied") shouldBe true
        }
        state.message.contains("Could not remove incomplete image") shouldBe true
    }
    "JNI の失敗は中止要求と競合しても失敗として保持する" {
        val error = io.kotest.assertions.throwables.shouldThrow<java.io.IOException> {
            checkNativeSaveResult(1, true, "decode failed")
        }
        error.message shouldBe "decode failed"
        isSaveCancellation(error) shouldBe false
        io.kotest.assertions.throwables.shouldThrow<java.util.concurrent.CancellationException> {
            checkNativeSaveResult(4, true, "")
        }
        io.kotest.assertions.throwables.shouldThrow<java.util.concurrent.CancellationException> {
            checkNativeSaveResult(0, true, "")
        }
        checkNativeSaveResult(0, false, "")
    }
    "履歴の記録に失敗しても元の保存失敗を返す" {
        val failure = IllegalStateException("save failed")
        val databaseFailure = IllegalStateException("database unavailable")
        val state = saveFailureState(failure) { throw databaseFailure }
        state shouldBe SaveState.Failed("save failed")
        failure.suppressedExceptions.toList() shouldBe listOf(databaseFailure)
    }
})
