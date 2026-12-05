@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.runner.junit4.FreeSpec
import org.json.JSONObject
import java.io.File
import kotlin.time.Duration.Companion.hours

/** Measure the actual editor → KMP layout → foreground service → MediaStore path. */
internal class ForegroundResourceTest : FreeSpec({
    "画面と Foreground Service を含む保存資源測定".config(
        enabled = InstrumentationRegistry.getArguments().getString("foregroundStress") == "true",
        timeout = 2.hours,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val work = File(context.cacheDir, "native-stress")
        val request = JSONObject(File(work, "request.json").readText())
        val commands = request.getJSONArray("drawCommands")
        val first = commands.getJSONObject(0)
        val width = first.getInt("right") - first.getInt("left")
        val height = first.getInt("bottom") - first.getInt("top")
        check(width > 0 && height > 0)
        val size = ProjectTable.SourceSize(width.toLong(), height.toLong())
        val cells = (0 until commands.length()).map { index ->
            val command = commands.getJSONObject(index)
            check(command.getString("type") == "image")
            val x = command.getInt("left")
            val y = command.getInt("top")
            check(
                x % width == 0 && y % height == 0 && command.getInt("right") == x + width && command.getInt("bottom") ==
                    y + height
            )
            ProjectTable.Cell(x / width, y / height, command.getString("filePath"), sourceSize = size)
        }
        val name = "PicTsumu-foreground-resource-${System.nanoTime()}"
        val table = ProjectTable(
            0,
            cells.maxOf { it.x } + 1,
            cells.maxOf { it.y } + 1,
            cells,
            emptyList(),
            ProjectTable.OutputSettings(
                nameTemplate = name,
                pngCompressionLevel = 1
            )
        )
        val project = File(work, "project").apply { check(mkdir()) }
        AndroidProjectStore(File(project, "project.json")).save(table)
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        MainActivity.projectDirectoryOverride = project
        val samples = File(work, "samples.tsv")
        val log = File(work, "renderer.log")
        val began = SystemClock.elapsedRealtime()
        val initialCache = context.cacheDir.listFiles().orEmpty().toSet()
        val rowLog = koin.get<PicTsumuUiState>().saveProgress
        fun sample() {
            val info = Debug.MemoryInfo().also(Debug::getMemoryInfo)
            val status = File(
                "/proc/self/status"
            ).readLines().associate { it.substringBefore(':') to it.substringAfter(':').trim() }
            val io = runCatching {
                File(
                    "/proc/self/io"
                ).readLines().associate { it.substringBefore(':') to it.substringAfter(':').trim() }
            }.getOrDefault(
                emptyMap()
            )
            val saveWork = context.cacheDir.listFiles().orEmpty().filter {
                it !in initialCache && it.name.matches(Regex("save-[0-9]+"))
            }
            val bytes = saveWork.sumOf { root -> root.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
            val values =
                listOf(
                    SystemClock.elapsedRealtime() - began, info.totalPss, info.nativePss,
                    status["VmRSS"]?.substringBefore(
                        ' '
                    ),
                    status["VmHWM"]?.substringBefore(
                        ' '
                    ),
                    Debug.getNativeHeapAllocatedSize(), bytes, io["read_bytes"], io["write_bytes"]
                )
            samples.appendText(values.joinToString("\t") + "\n")
            log.appendText("PROGRESS ${rowLog.value.row} ${rowLog.value.total}\n")
        }
        val folderPref = koin.get<AppPref>().androidOutputFolder
        val previousFolder = folderPref.value
        folderPref.set("PicTsumuTest")
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val loadedDeadline = SystemClock.elapsedRealtime() + 30_000
                var loaded = false
                while (!loaded && SystemClock.elapsedRealtime() < loadedDeadline) {
                    scenario.onActivity {
                        loaded = it.loadedUiState?.let { state ->
                            !state.isBusy && state.table ==
                                table
                        } == true
                    }
                    if (!loaded) SystemClock.sleep(50)
                }
                check(loaded) { "Foreground measurement project did not load" }
                // Let the initial editor frame settle before measuring the baseline.
                instrumentation.waitForIdleSync()
                samples.writeText(
                    "ms\tpss_kib\tnative_pss_kib\trss_kib\trss_hwm_kib\tnative_heap_bytes\twork_bytes\t" +
                        "read_bytes\twrite_bytes\n"
                )
                log.writeText("Editor is ready\n")
                sample()
                File(work, "ready").writeText(Process.myPid().toString())
                val startDeadline = SystemClock.elapsedRealtime() + 60_000
                while (!File(work, "start").isFile && SystemClock.elapsedRealtime() < startDeadline) SystemClock.sleep(
                    50
                )
                check(File(work, "start").isFile)
                File(work, "cgroup.txt").writeText(File("/proc/self/cgroup").readText())
                scenario.onActivity { it.viewModel.picTsumuController.saveController.onSave() }
                val saveDeadline = SystemClock.elapsedRealtime() + 900_000
                var sawRunning = false
                while (SystemClock.elapsedRealtime() < saveDeadline) {
                    val state = AndroidSaveJob.state.value
                    sample()
                    if (state is SaveState.Running) sawRunning = true
                    if (state is SaveState.Succeeded || state is SaveState.Failed || state is SaveState.Cancelled) break
                    SystemClock.sleep(250)
                }
                check(sawRunning) { "Foreground save was not observed running" }
                val result = AndroidSaveJob.state.value
                check(result is SaveState.Succeeded) { "Foreground save failed: $result" }
                check(result.output.relativePath == "Pictures/PicTsumuTest/")
                // Publish the test artifact to the private test cache for host-side verification.
                // This copy is outside the measured save and never touches other media.
                try {
                    context.contentResolver.openInputStream(result.output.uri)!!.use { input ->
                        File(work, "output.png").outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                    }
                } finally {
                    check(context.contentResolver.delete(result.output.uri, null, null) == 1)
                    AndroidSaveJob.dismiss()
                }
                check(!koin.get<PicTsumuUiState>().isBusy)
            }
        } finally {
            AndroidSaveJob.cancel()
            val deadline = SystemClock.elapsedRealtime() + 30_000
            while (AndroidSaveJob.state.value is SaveState.Running &&
                SystemClock.elapsedRealtime() < deadline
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
})
