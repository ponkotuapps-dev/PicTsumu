package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.repository.ProjectDocument
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** Desktop のアトミックなファイル置換。文書形式は JVM 共通。 */
internal class DesktopProjectStore(private val root: Path) {
    private val project = root.resolve("project.json")

    fun load(): ProjectTable? {
        if (Files.notExists(project)) return null
        return Files.newInputStream(project).use { ProjectDocument.decode(it) }
    }

    fun save(table: ProjectTable) {
        val bytes = ProjectDocument.encode(table)
        Files.createDirectories(root)
        val temp = Files.createTempFile(root, ".project-", ".tmp")
        try {
            FileChannel.open(temp, StandardOpenOption.WRITE).use { channel ->
                val buffer = ByteBuffer.wrap(bytes)
                while (buffer.hasRemaining()) channel.write(buffer)
                channel.force(true)
            }
            Files.move(temp, project, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
