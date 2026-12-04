package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import java.nio.file.Path

/** In-memory owner for a single table and single render; persistence and UI binding are separate. */
class DesktopSession(
    initial: ProjectTable,
    private val renderer: DesktopRender,
) : AutoCloseable {

    data class State(val table: ProjectTable, val processing: Boolean, val render: DesktopRender.Snapshot?)

    private val lock = Any()
    private var table = initial.detached().also { it.validate() }
    private var current: DesktopRender.Job? = null
    private var closed = false

    fun state(): State = synchronized(lock) {
        val render = current?.snapshot()
        State(table.detached(), render != null && render.exitCode == null, render)
    }

    /** All table and settings changes routed through this owner are serialized with start. */
    fun edit(change: (ProjectTable) -> ProjectTable): ProjectTable = synchronized(lock) {
        check(!closed) { "session is closed" }
        check(current?.snapshot()?.exitCode != null || current == null) { "editing is disabled during rendering" }
        val updated = change(table.detached()).detached()
        updated.validate()
        table = updated
        table.detached()
    }

    /** Caller owns the request file and must keep it unchanged until the job ends. */
    fun start(request: Path): DesktopRender.Job = synchronized(lock) {
        check(!closed) { "session is closed" }
        check(current?.snapshot()?.exitCode != null || current == null) { "a render is already running" }
        renderer.start(request).also { current = it }
    }

    fun cancel() = synchronized(lock) { current?.cancel() }

    /** Waits for the child; invoke from an application shutdown/background thread. */
    override fun close() {
        synchronized(lock) { closed = true }
        renderer.close()
    }
}
