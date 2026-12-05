@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import io.kotest.matchers.shouldBe
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One isolated workspace for each JNI test, with the same request protocol as the app. */
internal class NativeRenderFixture {
    lateinit var work: File
        private set

    fun request(output: File, commands: JSONArray): File {
        val spec = JSONObject().put("version", 1)
            .put("output", JSONObject().put("filePath", output.absolutePath).put("format", "png"))
            .put("workDir", work.absolutePath)
            .put("drawCommands", commands)
        return File(work, "request-${System.nanoTime()}.json").apply { writeText(spec.toString(), Charsets.UTF_8) }
    }

    fun fill(): JSONArray = JSONArray().put(
        JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
            .put("right", 3).put("bottom", 2).put("color", "#FF00FF00")
    )

    fun open() {
        work = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "native-render-test-${System.nanoTime()}",
        )
        work.mkdir() shouldBe true
    }

    fun close() {
        if (::work.isInitialized) work.deleteRecursively() shouldBe true
    }
}

/** Capture JNI event callbacks for pixel, progress, and failure assertions. */
internal class NativeRenderEvents(val progress: (Long, Long) -> Unit = { _, _ -> }) : NativeBridge.Events {
    val logs = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    val errors = mutableListOf<String>()
    override fun onProgress(row: Long, total: Long) = progress(row, total)
    override fun onWarning(message: String) { warnings.add(message) }
    override fun onLog(message: String) { logs.add(message) }
    override fun onError(message: String) { errors.add(message) }
}

/** Poll transient native file descriptors at the original real-time interval. */
internal fun pauseNativeWorkerPoll() {
    Thread.sleep(1)
}
