package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.checkIoNotNull
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** Holds the parent side of a shared preview-work lock until rendering and reading finish. */
internal class DesktopPreviewWork private constructor(
    val directory: Path,
    private val channel: FileChannel,
    private val lock: FileLock,
) : AutoCloseable {

    companion object {
        private val MAGIC = "PicTsumu Desktop preview v1\n".toByteArray(Charsets.UTF_8)

        fun create(root: Path): DesktopPreviewWork {
            Files.createDirectories(root)
            val directory = Files.createTempDirectory(root, ".preview-")
            var channel: FileChannel? = null
            var lock: FileLock? = null
            try {
                channel = FileChannel.open(
                    directory.resolve("owner.lock"), StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.READ, StandardOpenOption.WRITE
                )
                // Windows also blocks writes by the holder of a shared lock.
                // The renderer's whole-file lock still overlaps this range.
                val lockStart = MAGIC.size.toLong()
                lock = checkIoNotNull(channel.tryLock(lockStart, Long.MAX_VALUE - lockStart, true)) {
                    "Preview work is locked"
                }
                checkIo(lock.isShared) { "Shared preview locks are unavailable" }
                val bytes = ByteBuffer.wrap(MAGIC)
                while (bytes.hasRemaining()) channel.write(bytes)
                channel.force(true)
                return DesktopPreviewWork(directory, channel, lock)
            } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                // Release partially acquired preview resources after any creation failure.
                failure.addCleanupFailure { lock?.release() }
                failure.addCleanupFailure { channel?.close() }
                failure.addCleanupFailure {
                    checkIo(directory.toFile().deleteRecursively()) { "Cannot remove preview work: $directory" }
                }
                throw failure
            }
        }
    }
    val marker: Path get() = directory.resolve("owner.lock")

    override fun close() {
        try { lock.release() } finally { channel.close() }
        if (!directory.toFile().deleteRecursively()) throw IOException("Cannot remove preview work: $directory")
    }
}
