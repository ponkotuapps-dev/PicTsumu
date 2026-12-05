@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.runner.junit4.FreeSpec
import java.io.File

/** The host stops only the process started by the first opt-in phase. */
internal class RealProcessRecoveryTest : FreeSpec({
    val phase = InstrumentationRegistry.getArguments().getString("processRecovery")
    "実保存を開始して外部からのプロセス停止を待つ".config(enabled = phase == "start") {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val root = File(context.cacheDir, "real-process-recovery")
        check(root.mkdir())
        val images = File(root, "images").apply { check(mkdir()) }
        val input = File(images, "20261130-000000-1")
        instrumentation.context.assets.open(
            "input.png"
        ).use { source -> input.outputStream().use { source.copyTo(it) } }
        File(root, "original.png").writeBytes(input.readBytes())
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.path, dimensions)
        val name = "PicTsumu-process-recovery-${System.nanoTime()}"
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
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 32768)
            )
        )
        AndroidProjectStore(File(root, "project.json")).save(table)
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        MainActivity.projectDirectoryOverride = root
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
                check(loaded)
                val existing = context.cacheDir.listFiles().orEmpty().toSet()
                scenario.onActivity { check(AndroidSaveJob.start(it, table, LayoutOptions(), "PicTsumuTest")) }
                val progress = koin.get<PicTsumuUiState>().saveProgress
                while (progress.value.total == 0L && AndroidSaveJob.state.value is SaveState.Running &&
                    SystemClock.uptimeMillis() < deadline
                    ) SystemClock.sleep(
                        20
                    )
                check(progress.value.total > 0 && AndroidSaveJob.state.value is SaveState.Running)
                val work = context.cacheDir.listFiles().orEmpty().single {
                    it !in existing &&
                        it.name.matches(Regex("save-[0-9]+"))
                }
                check(File(work, "request.json").isFile)
                File(root, "ready").writeText("${Process.myPid()}\n${work.name}\n$name\n")
                val stopDeadline = SystemClock.uptimeMillis() + 60_000
                while (AndroidSaveJob.state.value is SaveState.Running && SystemClock.uptimeMillis() < stopDeadline) {
                    File(root, "progress").writeText("${progress.value.row} ${progress.value.total}")
                    SystemClock.sleep(100)
                }
                error("Host did not stop the running save")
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
            AndroidSaveJob.dismiss()
            folderPref.set(previousFolder)
            MainActivity.projectDirectoryOverride = null
        }
    }
    "再起動後に表と入力を保持し中断した保存領域を回収して再保存する".config(enabled = phase == "verify") {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "real-process-recovery")
        val (_, workName, name) = File(root, "ready").readLines()
        check(workName.matches(Regex("save-[0-9]+")))
        val work = File(context.cacheDir, workName)
        check(work.isDirectory) { "Interrupted save work was not left behind" }
        val original = checkNotNull(AndroidProjectStore(File(root, "project.json")).load())
        val input = File(original.cells.single().imageFile)
        val bytes = File(root, "original.png").readBytes()
        fun absent() {
            @Suppress("DEPRECATION")
            val includingPending = MediaStore.setIncludePending(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            context.contentResolver.query(
                includingPending,
                arrayOf(MediaStore.Images.Media._ID),
                "${MediaStore.Images.Media.DISPLAY_NAME} = ?",
                arrayOf("$name.png"),
                null
            )!!.use { check(it.count == 0) }
        }
        MainActivity.projectDirectoryOverride = root
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 30_000
                var restored = false
                while (!restored && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity {
                        restored = it.loadedUiState?.let { state ->
                            state.table == original &&
                                !state.isBusy
                        } == true
                    }
                    if (!restored) SystemClock.sleep(20)
                }
                check(restored)
                check(!work.exists() && input.readBytes().contentEquals(bytes))
                absent()
                val retry = original.copy(
                    output = original.output.copy(
                        sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 1024)
                    )
                )
                scenario.onActivity { check(AndroidSaveJob.start(it, retry, LayoutOptions(), "PicTsumuTest")) }
                val retryDeadline = SystemClock.uptimeMillis() + 30_000
                while (AndroidSaveJob.state.value is SaveState.Running &&
                    SystemClock.uptimeMillis() < retryDeadline
                    ) SystemClock.sleep(
                        20
                    )
                val result = AndroidSaveJob.state.value
                check(result is SaveState.Succeeded) { "Retry failed: $result" }
                try {
                    val decoded = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(
                        result.output.uri
                    )!!.use { BitmapFactory.decodeStream(it, null, decoded) }
                    check(maxOf(decoded.outWidth, decoded.outHeight) == 1024)
                    check(input.readBytes().contentEquals(bytes))
                } finally { context.contentResolver.delete(result.output.uri, null, null) }
            }
        } finally {
            AndroidSaveJob.dismiss()
            MainActivity.projectDirectoryOverride = null
            root.deleteRecursively()
        }
    }
})
