@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.DesktopSession
import dev.ponkotuapps.picTsumu.appJvm.testDesktopRender
import dev.ponkotuapps.picTsumu.common.model.DrawBounds
import dev.ponkotuapps.picTsumu.common.model.DrawCommand
import dev.ponkotuapps.picTsumu.common.model.DrawRequest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

internal class DesktopSessionTest {
    private fun table() = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/a")), emptyList())

    @Test fun completionAndFailurePreserveTable() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-session-")
        try {
            val request = dir.resolve("request.json")
            val output = dir.resolve("out.png")
            val spec = DrawRequest(
                output.toString(),
                dir.toString(),
                listOf(DrawCommand.Fill(DrawBounds(0f, 0f, 1f, 1f), 0xff000000u))
            )
            Files.writeString(request, spec.toJson())
            DesktopSession(table(), testDesktopRender(cli)).use { session ->
                assertEquals(0, session.start(request).await().exitCode)
                assertEquals(table(), session.state().table)
                Files.writeString(request, "invalid")
                assertNotEquals(0, session.start(request).await().exitCode)
                assertEquals(table(), session.state().table)
                session.edit { it.copy(revision = 1) }
                assertEquals(1, session.state().table.revision)
            }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun processingLocksEditsAndSecondStartUntilChildEnds() {
        if (System.getProperty("os.name").startsWith("Windows")) return
        val dir = Files.createTempDirectory("pictsumu-session-lock-")
        try {
            val fake = dir.resolve("fake")
            Files.writeString(fake, "#!/bin/sh\nexec sleep 60\n")
            assertTrue(fake.toFile().setExecutable(true))
            DesktopSession(table(), testDesktopRender(fake)).use { session ->
                val job = session.start(dir.resolve("request"))
                assertTrue(session.state().processing)
                assertFailsWith<IllegalStateException> { session.edit { it.copy(revision = 1) } }
                assertFailsWith<IllegalStateException> { session.start(dir.resolve("another")) }
                assertEquals(table(), session.state().table)
                session.cancel()
                assertTrue(job.await().cancelled)
                assertFalse(session.state().processing)
                assertEquals(table(), session.state().table)
                assertEquals(1, session.edit { it.copy(revision = 1) }.revision)
            }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun closeStopsRunningChild() {
        if (System.getProperty("os.name").startsWith("Windows")) return
        val dir = Files.createTempDirectory("pictsumu-session-close-")
        try {
            val fake = dir.resolve("fake")
            Files.writeString(fake, "#!/bin/sh\nexec sleep 60\n")
            assertTrue(fake.toFile().setExecutable(true))
            val session = DesktopSession(table(), testDesktopRender(fake))
            val job = session.start(dir.resolve("request"))
            session.close()
            assertTrue(job.await().cancelled)
            assertFalse(session.state().processing)
            assertFailsWith<IllegalStateException> { session.edit { it.copy(revision = 1) } }
            assertFailsWith<IllegalStateException> { session.start(dir.resolve("request")) }
        } finally { dir.toFile().deleteRecursively() }
    }
}
