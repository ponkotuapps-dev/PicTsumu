@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.hours

/** Opt-in, externally prepared request; the host streams and verifies the output. */
internal class NativeStressTest : FreeSpec({
    "測定付き JNI 巨大画像描画".config(
        enabled = InstrumentationRegistry.getArguments().getString("nativeStress") == "true",
        timeout = 2.hours
    ) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val work = File(context.cacheDir, "native-stress")
        val workPaths = setOf(
            work.absolutePath,
            work.canonicalPath,
            "/data/data/${context.packageName}/cache/native-stress"
        )
        val request = File(work, "request.json")
        check(request.isFile)
        val ready = File(work, "ready")
        val start = File(work, "start")
        val samples = File(work, "samples.tsv")
        val running = AtomicBoolean(true)
        val samplingFailure = AtomicReference<Throwable?>()
        val began = SystemClock.elapsedRealtime()
        fun sample(): String {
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
            var bytes = 0L
            var allocated = 0L
            val seen = mutableSetOf<Pair<Long, Long>>()
            fun account(path: String) {
                // A descriptor may disappear between listing and sampling.
                val stat: StructStat = try {
                    Os.stat(path)
                } catch (_: ErrnoException) {
                    return
                } catch (_: SecurityException) {
                    return
                }
                if (OsConstants.S_ISREG(stat.st_mode) && seen.add(stat.st_dev to stat.st_ino)) {
                    bytes += stat.st_size
                    allocated += stat.st_blocks * 512L
                }
            }
            work.walkTopDown().filter { it.isFile }.forEach { account(it.path) }
            // The C codec's backing stores are unlinked immediately after creation.
            val namedBytes = bytes
            val namedAllocated = allocated
            val descriptors = File("/proc/self/fd").listFiles().orEmpty()
            descriptors.forEach { fd ->
                val link = runCatching { Os.readlink(fd.path) }.getOrNull()
                if (link != null && workPaths.any { link.startsWith(it + "/") } && link.endsWith(" (deleted)")) {
                    account(
                        fd.path
                    )
                }
            }
            return listOf(
                SystemClock.elapsedRealtime() - began, info.totalPss, info.nativePss,
                status["VmRSS"]?.substringBefore(
                    ' '
                ),
                status["VmHWM"]?.substringBefore(
                    ' '
                ),
                Debug.getNativeHeapAllocatedSize(), bytes, allocated, bytes - namedBytes, allocated - namedAllocated,
                descriptors.size, io["read_bytes"], io["write_bytes"]
            ).joinToString(
                "\t"
            )
        }
        samples.writeText(
            "ms\tpss_kib\tnative_pss_kib\trss_kib\trss_hwm_kib\tnative_heap_bytes\twork_bytes\t" +
                "work_allocated_bytes\tunlinked_bytes\tunlinked_allocated_bytes\tfd_count\tread_bytes\twrite_bytes\n"
        )
        samples.appendText(sample() + "\n")
        ready.writeText(Process.myPid().toString())
        val deadline = SystemClock.elapsedRealtime() + 60_000
        while (!start.isFile && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
        check(start.isFile) { "Host did not start stress test" }
        val groups = File("/proc/self/cgroup").readLines()
        File(work, "cgroup.txt").writeText(groups.joinToString("\n", postfix = "\n"))
        for (group in groups) {
            if (!group.startsWith("0::")) continue
            val path = File("/sys/fs/cgroup", group.substringAfter("0::").trimStart('/'))
            for (name in listOf("memory.max", "memory.high", "memory.swap.max", "memory.current")) {
                val value = runCatching {
                    File(
                        path,
                        name
                    ).readText().trim()
                }.getOrElse { "unavailable: ${it.javaClass.simpleName}" }
                File(work, "cgroup.txt").appendText("$name=$value\n")
            }
        }
        coroutineScope {
            val handle = NativeBridge.createCancelHandle()
            val sampler = launch(dispatcherProvider.io) {
                try {
                    while (running.get()) {
                        samples.appendText(sample() + "\n")
                        delay(1000)
                    }
                } catch (failure: Throwable) {
                    samplingFailure.set(failure)
                }
            }
            val log = File(work, "renderer.log")
            withSamplingCleanup(block = {
                val result = NativeBridge.render(
                    request.absolutePath,
                    handle,
                    object : NativeBridge.Events {
                        override fun onProgress(row: Long, total: Long) {
                            if (row == total || row % 1000L == 0L) {
                                log.appendText(
                                    "PROGRESS $row $total\n"
                                )
                            }
                        }
                        override fun onWarning(message: String) { log.appendText("WARNING $message\n") }
                        override fun onLog(message: String) { log.appendText("LOG $message\n") }
                        override fun onError(message: String) { log.appendText("ERROR $message\n") }
                    }
                )
                check(result == 0) { "JNI render failed ($result): ${log.takeIf { it.isFile }?.readText()}" }
            }, cleanup = {
                running.set(false)
                withContext(NonCancellable) { sampler.join() }
                check(NativeBridge.releaseCancelHandle(handle) == 0)
                samples.appendText(sample() + "\n")
                samplingFailure.get()?.let { throw IllegalStateException("Resource sampling failed", it) }
            })
        }
    }
})

/** Keep the primary rendering exception when asynchronous sampling cleanup also fails. */
private suspend fun withSamplingCleanup(block: () -> Unit, cleanup: suspend () -> Unit) {
    try {
        block()
    } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
        // Preserve the original render or cancellation failure.
        try {
            cleanup()
        } catch (@Suppress("TooGenericExceptionCaught") cleanupFailure: Throwable) {
            // Both failures are relevant to the measurement.
            if (failure !== cleanupFailure) failure.addSuppressed(cleanupFailure)
        }
        throw failure
    }
    cleanup()
}
