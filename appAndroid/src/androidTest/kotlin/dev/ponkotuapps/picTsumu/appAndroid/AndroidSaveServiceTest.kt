@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.runBlocking
import java.io.File

internal class AndroidSaveServiceTest : FreeSpec({
    "service start failure is recorded before the failed state is shown" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = koin.get<FailureDatabase>()
        val before = runBlocking { database.failures().list().map { it.id }.toSet() }
        val message = "injected foreground start failure ${System.nanoTime()}"
        val failingContext = object : android.content.ContextWrapper(context) {
            override fun startForegroundService(service: android.content.Intent): android.content.ComponentName? {
                error(message)
            }
        }
        try {
            AndroidSaveJob.start(
                failingContext, ProjectTable(0, 1, 1, emptyList(), emptyList()), LayoutOptions(), ""
            ) shouldBe
                false
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (AndroidSaveJob.state.value is SaveState.Running &&
                SystemClock.uptimeMillis() < deadline
                ) SystemClock.sleep(
                    20
                )
            AndroidSaveJob.state.value shouldBe SaveState.Failed(message)
            val added = runBlocking { database.failures().list().filter { it.id !in before } }
            added.size shouldBe 1
            added.single().errorDetail.contains(message) shouldBe true
        } finally {
            AndroidSaveJob.dismiss()
            runBlocking {
                database.failures().list().filter {
                    it.id !in before && it.errorDetail.contains(message)
                }.forEach { database.failures().delete(it.id) }
            }
        }
    }
    "foreground service renders and publishes a saved image" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val directory = File(context.cacheDir, "service-test-${System.nanoTime()}")
        check(directory.mkdir())
        val input = File(directory, "input.png")
        instrumentation.context.assets.open(
            "icc-nonsrgb.png"
        ).use { source -> input.outputStream().use { source.copyTo(it) } }
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.path, dimensions)
        val table = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(
                    0,
                    0,
                    input.absolutePath,
                    sourceSize = ProjectTable.SourceSize(dimensions.outWidth.toLong(), dimensions.outHeight.toLong())
                )
            ),
            emptyList(),
            ProjectTable.OutputSettings(nameTemplate = "PicTsumu-service-${System.nanoTime()}")
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { AndroidSaveJob.start(it, table, LayoutOptions(), "PicTsumuTest") shouldBe true }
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
                    val logLines = koin.get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>()
                        .saveProgress.value.log.lineSequence().filter { it.isNotEmpty() }.toList()
                    logLines.first() shouldBe "Render started"
                    logLines.last() shouldBe "Render completed"
                    logLines.count { it == "Render completed" } shouldBe 1
                    check(
                        koin.get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().saveProgress.value.log.contains(
                            "unsupported color profile"
                        )
                    ) {
                        koin.get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().saveProgress.value.log
                    }
                    AndroidSaveJob.dismiss()
                    check(
                        koin.get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().saveProgress.value.log.contains(
                            "unsupported color profile"
                        )
                    )
                    val bitmap = context.contentResolver.openInputStream(
                        result.output.uri
                    )!!.use { BitmapFactory.decodeStream(it) }
                    requireNotNull(bitmap)
                    try {
                        (bitmap.width to bitmap.height) shouldBe (dimensions.outWidth to dimensions.outHeight)
                    } finally { bitmap.recycle() }
                } finally { context.contentResolver.delete(result.output.uri, null, null) }
            }
        } finally {
            AndroidSaveJob.dismiss()
            directory.deleteRecursively()
        }
    }
    "cancelling a just-started job does not publish an image" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val directory = File(context.cacheDir, "service-cancel-${System.nanoTime()}")
        check(directory.mkdir())
        val input = File(directory, "input.png")
        instrumentation.context.assets.open(
            "input.png"
        ).use { source -> input.outputStream().use { source.copyTo(it) } }
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.path, dimensions)
        val name = "PicTsumu-cancel-${System.nanoTime()}"
        val table = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(
                    0,
                    0,
                    input.absolutePath,
                    sourceSize = ProjectTable.SourceSize(dimensions.outWidth.toLong(), dimensions.outHeight.toLong())
                )
            ),
            emptyList(),
            ProjectTable.OutputSettings(nameTemplate = name)
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    AndroidSaveJob.start(it, table, LayoutOptions(), "PicTsumuTest") shouldBe true
                    AndroidSaveJob.cancel()
                }
                val deadline = SystemClock.uptimeMillis() + 30_000
                while (AndroidSaveJob.state.value is SaveState.Running &&
                    SystemClock.uptimeMillis() < deadline
                    ) SystemClock.sleep(
                        20
                    )
                AndroidSaveJob.state.value shouldBe SaveState.Cancelled
                context.contentResolver.query(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(android.provider.MediaStore.Images.Media._ID),
                    "${android.provider.MediaStore.Images.Media.DISPLAY_NAME} = ?",
                    arrayOf("$name.png"),
                    null
                )!!.use { it.count shouldBe 0 }
            }
        } finally {
            AndroidSaveJob.dismiss()
            directory.deleteRecursively()
        }
    }
    "renderer failure is retained in the failure database" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val database = koin.get<FailureDatabase>()
        val before = runBlocking { database.failures().list().map { it.id }.toSet() }
        val missing = File(context.cacheDir, "missing-${System.nanoTime()}.png")
        val table = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(
                    0,
                    0,
                    missing.absolutePath,
                    sourceSize = ProjectTable.SourceSize(2, 2)
                )
            ),
            emptyList()
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { AndroidSaveJob.start(it, table, LayoutOptions(), "PicTsumuTest") shouldBe true }
                val deadline = SystemClock.uptimeMillis() + 30_000
                while (AndroidSaveJob.state.value is SaveState.Running &&
                    SystemClock.uptimeMillis() < deadline
                    ) SystemClock.sleep(
                        20
                    )
                check(
                    AndroidSaveJob.state.value is SaveState.Failed
                ) { "Expected failure: ${AndroidSaveJob.state.value}" }
                val added = runBlocking { database.failures().list().filter { it.id !in before } }
                added.size shouldBe 1
                (added.single().timestampMillis > 0) shouldBe true
                added.single().errorDetail.contains("IOException") shouldBe true
                val notificationManager = context.getSystemService(android.app.NotificationManager::class.java)
                val notificationDeadline = SystemClock.uptimeMillis() + 10_000
                var notification: android.service.notification.StatusBarNotification? = null
                while (notification == null && SystemClock.uptimeMillis() < notificationDeadline) {
                    notification = notificationManager.activeNotifications.firstOrNull { it.id == 1002 }
                    if (notification == null) SystemClock.sleep(20)
                }
                (requireNotNull(notification).notification.contentIntent != null) shouldBe true
            }
        } finally {
            runBlocking {
                database.failures().list().filter { it.id !in before }.forEach {
                    database.failures().delete(
                        it.id
                    )
                }
            }
            AndroidSaveJob.dismiss()
        }
    }
    "activity recreation reconnects to the same save" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val directory = File(context.cacheDir, "service-recreate-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        val input = File(directory, "input.png")
        instrumentation.context.assets.open(
            "input.png"
        ).use { source -> input.outputStream().use { source.copyTo(it) } }
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.path, dimensions)
        val table = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(
                    0,
                    0,
                    input.absolutePath,
                    sourceSize = ProjectTable.SourceSize(dimensions.outWidth.toLong(), dimensions.outHeight.toLong())
                )
            ),
            emptyList(),
            ProjectTable.OutputSettings(
                nameTemplate = "recreate-${System.nanoTime()}",
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 1024)
            )
        )
        AndroidProjectStore(File(directory, "project.json")).save(table)
        val folderPref = koin.get<AppPref>().androidOutputFolder
        val previousFolder = folderPref.value
        folderPref.set("PicTsumuTest")
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val loadDeadline = SystemClock.uptimeMillis() + 15_000
                var loaded = false
                while (!loaded && SystemClock.uptimeMillis() < loadDeadline) {
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    if (!loaded) SystemClock.sleep(20)
                }
                check(loaded)
                scenario.onActivity { it.viewModel.picTsumuController.saveController.onSave() }
                scenario.recreate()
                val deadline = SystemClock.uptimeMillis() + 30_000
                while (AndroidSaveJob.state.value is SaveState.Running &&
                    SystemClock.uptimeMillis() < deadline
                    ) SystemClock.sleep(
                        20
                    )
                val result = AndroidSaveJob.state.value
                check(result is SaveState.Succeeded) { "Save failed after recreation: $result" }
                try {
                    var restored = false
                    while (!restored && SystemClock.uptimeMillis() < deadline) {
                        scenario.onActivity {
                            restored = it.loadedUiState?.table?.cells == table.cells &&
                                it.loadedUiState?.isBusy == false
                        }
                        if (!restored) SystemClock.sleep(20)
                    }
                    restored shouldBe true
                    val size = context.contentResolver.openInputStream(result.output.uri)!!.use {
                        BitmapFactory.Options().apply {
                            inJustDecodeBounds = true
                            BitmapFactory.decodeStream(it, null, this)
                        }
                    }
                    maxOf(size.outWidth, size.outHeight) shouldBe 1024
                } finally { context.contentResolver.delete(result.output.uri, null, null) }
            }
        } finally {
            folderPref.set(previousFolder)
            MainActivity.projectDirectoryOverride = null
            AndroidSaveJob.dismiss()
            directory.deleteRecursively()
        }
    }
    "activity recreation keeps a running save cancellable" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val directory = File(context.cacheDir, "service-recreate-cancel-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        val input = File(directory, "input.png")
        instrumentation.context.assets.open(
            "input.png"
        ).use { source -> input.outputStream().use { source.copyTo(it) } }
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.path, dimensions)
        val name = "recreate-cancel-${System.nanoTime()}"
        val table = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(
                    0,
                    0,
                    input.absolutePath,
                    sourceSize = ProjectTable.SourceSize(dimensions.outWidth.toLong(), dimensions.outHeight.toLong())
                )
            ),
            emptyList(),
            ProjectTable.OutputSettings(
                nameTemplate = name,
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 4096)
            )
        )
        AndroidProjectStore(File(directory, "project.json")).save(table)
        val folderPref = koin.get<AppPref>().androidOutputFolder
        val previousFolder = folderPref.value
        folderPref.set("PicTsumuTest")
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 30_000
                var loaded = false
                while (!loaded && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { loaded = it.loadedUiState != null }
                    if (!loaded) SystemClock.sleep(20)
                }
                check(loaded) { "Editor did not load" }
                val existingWork = context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("save-") }.toSet()
                val originalInput = input.readBytes()
                scenario.onActivity { it.viewModel.picTsumuController.saveController.onSave() }
                while (koin.get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().saveProgress.value.total == 0L &&
                    SystemClock.uptimeMillis() < deadline
                    ) SystemClock.sleep(
                        20
                    )
                check(koin.get<dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState>().saveProgress.value.total > 0L) {
                    "Renderer did not report progress"
                }
                check(AndroidSaveJob.state.value is SaveState.Running) {
                    "Save finished before recreation: ${AndroidSaveJob.state.value}"
                }
                val activeWork = context.cacheDir.listFiles().orEmpty().filter {
                    it.name.startsWith("save-") &&
                        it !in existingWork
                }
                check(
                    activeWork.size == 1 && activeWork.single().isDirectory
                ) { "Cannot identify active work directory: $activeWork" }
                val work = activeWork.single()
                check(File(work, "request.json").isFile) { "Active request is missing" }
                scenario.recreate()
                var reconnected = false
                val reconnectDeadline = SystemClock.uptimeMillis() + 30_000
                while (!reconnected && AndroidSaveJob.state.value is SaveState.Running &&
                    SystemClock.uptimeMillis() < reconnectDeadline
                ) {
                    scenario.onActivity { reconnected = it.loadedUiState?.isBusy == true }
                    if (!reconnected) SystemClock.sleep(20)
                }
                check(reconnected) { "Activity did not reconnect to running save: ${AndroidSaveJob.state.value}" }
                check(
                    work.isDirectory && File(work, "request.json").isFile
                ) { "Activity recreation removed active work" }
                input.readBytes().contentEquals(originalInput) shouldBe true
                val notification = context.getSystemService(android.app.NotificationManager::class.java)
                check(notification.activeNotifications.any { it.id == 1001 }) { "Foreground notification missing" }
                fun nodes(
                    node: android.view.accessibility.AccessibilityNodeInfo?
                ): List<android.view.accessibility.AccessibilityNodeInfo> =
                    if (node == null) {
                        emptyList()
                    } else {
                        listOf(node) + (0 until node.childCount).flatMap {
                            nodes(node.getChild(it))
                        }
                    }
                var clicked = false
                val cancelDeadline = SystemClock.uptimeMillis() + 30_000
                while (!clicked && AndroidSaveJob.state.value is SaveState.Running &&
                    SystemClock.uptimeMillis() < cancelDeadline
                ) {
                    var node = nodes(instrumentation.uiAutomation.rootInActiveWindow)
                        .firstOrNull { it.text?.toString() in setOf("Cancel", "キャンセル") }
                    while (node != null && !node.isClickable) node = node.parent
                    clicked = node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true
                    if (!clicked) SystemClock.sleep(20)
                }
                check(clicked) { "Recreated activity did not expose the cancel button" }
                while (AndroidSaveJob.state.value is SaveState.Running &&
                    SystemClock.uptimeMillis() < cancelDeadline
                    ) SystemClock.sleep(
                        20
                    )
                AndroidSaveJob.state.value shouldBe SaveState.Cancelled
                work.exists() shouldBe false
                input.readBytes().contentEquals(originalInput) shouldBe true
                context.contentResolver.query(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(android.provider.MediaStore.Images.Media._ID),
                    "${android.provider.MediaStore.Images.Media.DISPLAY_NAME} = ?",
                    arrayOf("$name.png"),
                    null
                )!!.use { it.count shouldBe 0 }
            }
        } finally {
            AndroidSaveJob.cancel()
            val deadline = SystemClock.uptimeMillis() + 30_000
            while (AndroidSaveJob.state.value is SaveState.Running &&
                SystemClock.uptimeMillis() < deadline
                ) SystemClock.sleep(
                    20
                )
            (AndroidSaveJob.state.value as? SaveState.Succeeded)?.let {
                context.contentResolver.delete(
                    it.output.uri,
                    null,
                    null
                )
            }
            folderPref.set(previousFolder)
            MainActivity.projectDirectoryOverride = null
            AndroidSaveJob.dismiss()
            directory.deleteRecursively()
        }
    }
    "failure-history intent is consumed when activity starts" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        AndroidSaveJob.complete(SaveState.Failed("test"))
        try {
            val intent = android.content.Intent(context, MainActivity::class.java)
                .putExtra(AndroidSaveService.EXTRA_FAILURE_HISTORY, true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ActivityScenario.launch<MainActivity>(intent).use {
                val deadline = SystemClock.uptimeMillis() + 15_000
                while (AndroidSaveJob.state.value is SaveState.Failed &&
                    SystemClock.uptimeMillis() < deadline
                    ) SystemClock.sleep(
                        20
                    )
                AndroidSaveJob.state.value shouldBe SaveState.Idle
            }
        } finally { AndroidSaveJob.dismiss() }
    }
})
