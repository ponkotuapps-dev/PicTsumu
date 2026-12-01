package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.ThumbnailResult
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Owns at most one short-lived CLI render. Never call await or close on the UI thread. */
class DesktopRender internal constructor(private val executable: Path, private val windows: Boolean, private val inputLock: Path? = null) : AutoCloseable {

    companion object {
        /** Bound individual lines as well as the retained log. Continue draining oversized lines. */
        private fun drain(input: InputStream, consume: (String) -> Unit) {
            input.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                val line = StringBuilder()
                var truncated = false
                while (true) {
                    val c = reader.read()
                    if (c < 0 || c == 10) {
                        if (line.isNotEmpty() || truncated) consume(
                            line.toString()
                                .trimEnd('\r') + if (truncated) "…" else "",
                        )
                        line.setLength(0); truncated = false
                        if (c < 0) break
                    } else if (line.length < 8192) line.append(c.toChar()) else truncated = true
                }
            }
        }
    }
    /** レンダラーから通知された行単位の進捗。
     * @property row 処理済みの行位置。
     * @property total 全行数。
     */
    data class Progress(
        val row: Long,
        val total: Long,
    )

    /** CLI 処理の進捗・警告・ログと完了結果を取得した時点の状態。
     * @property progress 最新の行進捗。
     * @property warnings 保持されている警告。
     * @property log 警告と進捗以外の出力。
     * @property exitCode 終了済みならプロセスの終了コード。
     * @property cancelled 中止を要求したかどうか。
     * @property thumbnail 正常終了したサムネイル処理の結果。
     * @property protocolError 不正または不足した結果に関するエラー。
     */
    data class Snapshot(
        val progress: Progress?,
        val warnings: List<String>,
        val log: String,
        val exitCode: Int?,
        val cancelled: Boolean,
        val thumbnail: ThumbnailResult? = null,
        val protocolError: String? = null,
    )

    /** 起動中または終了済みの renderer プロセスを表す。 */
    inner class Job internal constructor(
        internal val process: Process,
        private val command: String,
        private val onProgress: (Progress) -> Unit,
    ) {
        /** 現在の行進捗。 */
        private var progress: Progress? = null
        /** 保持中の警告。件数の上限に達すると古い警告から捨てる。 */
        private val warnings = ArrayDeque<String>()
        /** 標準出力と標準エラーから保持する処理ログ。 */
        private val log = StringBuilder()
        /** プロセス終了後に記録する終了コード。 */
        private var exitCode: Int? = null
        /** 中止要求を送ったかどうか。 */
        private var cancelled = false
        /** CLI から受信したサムネイル生成結果。 */
        private var thumbnail: ThumbnailResult? = null
        /** サムネイル結果の重複・欠落・不正を表すエラー。 */
        private var protocolError: String? = null
        /** Windows の中止制御が利用可能になったかどうか。 */
        private var controlReady = false

        /** 現在の進捗と結果を待機せずに返す。 */
        fun snapshot(): Snapshot = synchronized(lock) {
            Snapshot(
                progress,
                warnings.toList(),
                log.toString(),
                exitCode,
                cancelled,
                thumbnail.takeIf { exitCode == 0 && protocolError == null },
                protocolError,
            )
        }

        /** プロセスの終了と出力の読取りを待ち、最終状態を返す。 */
        fun await(): Snapshot = synchronized(lock) {
            while (exitCode == null) lock.wait()
            Snapshot(
                progress,
                warnings.toList(),
                log.toString(),
                exitCode,
                cancelled,
                thumbnail.takeIf { exitCode == 0 && protocolError == null },
                protocolError,
            )
        }

        /** renderer の中止を非同期に要求し、応答しなければ強制終了する。 */
        fun cancel() {
            synchronized(lock) {
                if (exitCode != null || cancelled) return
                cancelled = true
                thread(name = "render-cancel-timeout", isDaemon = true) {
                    if (windows) {
                        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                        val ready = synchronized(lock) {
                            while (!controlReady && exitCode == null && System.nanoTime() < deadline) {
                                val remaining = deadline - System.nanoTime()
                                if (remaining > 0) TimeUnit.NANOSECONDS.timedWait(lock, remaining)
                            }
                            controlReady && exitCode == null
                        }
                        if (ready) runCatching {
                            val started = process.info().startInstant().orElseThrow().toEpochMilli()
                            val helper = ProcessBuilder(executable.toString(), "__desktop-cancel", process.pid().toString(), started.toString())
                                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
                            if (!helper.waitFor(2, TimeUnit.SECONDS)) {
                                helper.destroyForcibly()
                                error("Windows cancellation helper timed out")
                            }
                            check(helper.exitValue() == 0) { "Windows cancellation helper failed" }
                        }.onFailure { line(it.message ?: it.toString(), stdout = false) }
                        val remaining = (deadline - System.nanoTime()).coerceAtLeast(0)
                        if (!process.waitFor(remaining, TimeUnit.NANOSECONDS)) {
                            line("Windows renderer did not stop; terminating it", stdout = false)
                            process.destroyForcibly()
                        }
                    } else {
                        // ProcessHandle keeps the output streams available while SIGTERM is handled.
                        process.toHandle().destroy()
                        if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly()
                    }
                }
            }
        }

        /** 出力行を進捗・サムネイル結果・警告・処理ログに振り分ける。 */
        internal fun line(line: String, stdout: Boolean) = synchronized(lock) {
            if (windows && stdout && line == "CONTROL READY") {
                controlReady = true
                lock.notifyAll()
                return@synchronized
            }
            val parts = line.split(' ')
            val row = if (stdout && parts.size == 3 && parts[0] == "PROGRESS") parts[1].toLongOrNull() else null
            val total = if (row != null) parts[2].toLongOrNull() else null
            if (row != null && total != null && row in 0..total && total > 0) {
                val update = Progress(row, total)
                progress = update
                onProgress(update)
            } else if (stdout && command == "thumbnail" && line.startsWith("RESULT ")) {
                if (thumbnail != null) protocolError = "duplicate thumbnail result"
                else try {
                    thumbnail = ThumbnailResult.fromCliLine(line)
                } catch (_: Exception) {
                    protocolError = "invalid thumbnail result"
                }
            } else if (stdout && line.startsWith("WARNING ")) {
                if (warnings.size == 100) warnings.removeFirst()
                warnings.addLast(line.removePrefix("WARNING "))
            } else {
                val text = (if (stdout) "" else "[stderr] ") + line + "\n"
                log.append(text)
                if (log.length > 65_536) log.delete(0, log.length - 65_536)
            }
        }

        /** 出力の読取り完了後に終了コードを記録し、待機者に通知する。 */
        internal fun finish(code: Int) = synchronized(lock) {
            if (command == "thumbnail" && code == 0 && thumbnail == null) protocolError = "missing thumbnail result"
            exitCode = code
            if (active === this) active = null
            lock.notifyAll()
        }

        /** 標準入力への要求送信失敗を記録し、実行中のプロセスを終了する。 */
        internal fun requestWriteFailed(error: Exception) = synchronized(lock) {
            if (exitCode == null && !cancelled) {
                line("Cannot send renderer request: ${error.message ?: error}", stdout = false)
                process.destroyForcibly()
            }
        }
    }

    /** 実行中ジョブとその状態、終了待機を同期するロック。 */
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val lock = Object()

    /** 現在実行中のジョブ。 */
    private var active: Job? = null
    /** 新しい処理の開始を禁止したかどうか。 */
    private var closed = false
    constructor(executable: Path) : this(executable, System.getProperty("os.name").startsWith("Windows"))

    /** Request file is owned by caller and must remain available through process exit. */
    fun start(request: Path): Job = startCommand("render", request)
    /** 要求ファイルを使ってサムネイル生成を開始する。 */
    fun startThumbnail(request: Path): Job = startCommand("thumbnail", request)
    /** 作業ディレクトリの回復処理を開始する。 */
    internal fun recoverWork(directory: Path): Job = startCommand("__recover-work", directory)
    /** プレビュー用ディレクトリの回復処理を開始する。 */
    internal fun recoverPreview(directory: Path): Job = startCommand("__recover-preview", directory)
    /** Windows では出力記録を回収し、それ以外では未回収の記録を通知する。 */
    internal fun recoverOutputRecords(directory: Path): Job =
        startCommand(if (windows) "__recover-output-records" else "__inspect-output-records", directory)
    /** JSON 要求を標準入力で渡して描画を開始する。 */
    internal fun startJson(json: String, previewLock: Path? = null, trackOutput: Boolean = false, onProgress: (Progress) -> Unit = {}): Job =
        startCommand("render", Path.of("-"), json.toByteArray(StandardCharsets.UTF_8), previewLock, trackOutput, onProgress)
    /** JSON 要求を標準入力で渡してサムネイル生成を開始する。 */
    internal fun startThumbnailJson(json: String, onProgress: (Progress) -> Unit = {}): Job =
        startCommand("thumbnail", Path.of("-"), json.toByteArray(StandardCharsets.UTF_8), onProgress = onProgress)

    /** 単一の CLI 子プロセスを起動し、出力読取りと終了監視を開始する。 */
    private fun startCommand(command: String, request: Path, payload: ByteArray? = null, previewLock: Path? = null, trackOutput: Boolean = false, onProgress: (Progress) -> Unit = {}): Job = synchronized(lock) {
        check(!closed) { "render client is closed" }
        check(active == null) { "a render is already running" }
        require(payload == null || payload.size <= 1024 * 1024) { "request exceeds size limit" }
        require(!trackOutput || (command == "render" && payload != null && previewLock == null)) { "output tracking requires a non-preview render" }
        val args = buildList {
            add(executable.toString()); add("--desktop-parent-pipe")
            if (payload != null) add("--desktop-request-stdin")
            if (payload != null && inputLock != null) { add("--desktop-input-lock"); add(inputLock.toString()) }
            if (previewLock != null) { add("--desktop-preview-lock"); add(previewLock.toString()) }
            if (trackOutput) add("--desktop-output-tracking")
            if (windows) add("--desktop-control")
            add(command); add(request.toString())
        }
        val process = ProcessBuilder(args).start()
        val job = Job(process, command, onProgress)
        active = job
        val out = thread(name = "render-stdout", isDaemon = true) { drain(process.inputStream) { job.line(it, true) } }
        val err = thread(name = "render-stderr", isDaemon = true) { drain(process.errorStream) { job.line(it, false) } }
        thread(name = "render-wait", isDaemon = true) {
            val code = process.waitFor()
            out.join(); err.join()
            job.finish(code)
        }
        if (payload != null) thread(name = "render-request-stdin", isDaemon = true) {
            try {
                val length = payload.size
                process.outputStream.write(byteArrayOf((length ushr 24).toByte(), (length ushr 16).toByte(), (length ushr 8).toByte(), length.toByte()))
                process.outputStream.write(payload)
                process.outputStream.flush()
            } catch (error: Exception) {
                job.requestWriteFailed(error)
            }
        }
        job
    }

    /** 新規処理を禁止し、実行中の処理を中止して終了を待つ。 */
    override fun close() {
        val job = synchronized(lock) { closed = true; active }
        if (job != null) {
            job.cancel()
            if (!job.process.waitFor(8, TimeUnit.SECONDS)) throw IllegalStateException("render process did not stop")
            job.await()
        }
    }
}
