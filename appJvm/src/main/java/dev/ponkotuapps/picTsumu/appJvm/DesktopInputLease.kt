package dev.ponkotuapps.picTsumu.appJvm

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** Keeps managed inputs alive across the app and its renderer processes. */
internal class DesktopInputLease private constructor(private val channel: FileChannel, private var lock: FileLock) : AutoCloseable {

    companion object {
        const val MARKER = ".input-owners.lock"
        private val MAGIC = "PicTsumu Desktop inputs v1\n".toByteArray(Charsets.UTF_8)

        /** Run recovery only while no other app or renderer owns inputs. */
        fun acquire(root: Path, recover: () -> Unit): DesktopInputLease {
            ensureDesktopDataRoot(root)
            val marker = root.resolve(MARKER)
            val created = try { Files.createFile(marker); true } catch (_: java.nio.file.FileAlreadyExistsException) { false }
            val channel = FileChannel.open(marker, StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
            try {
                val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10)
                while (true) {
                    val exclusive = try { channel.tryLock() } catch (e: OverlappingFileLockException) {
                        throw IOException("Input storage is already open in this process", e)
                    }
                    if (exclusive != null) {
                        try {
                            if (created && channel.size() == 0L) {
                                val bytes = ByteBuffer.wrap(MAGIC)
                                while (bytes.hasRemaining()) channel.write(bytes)
                                channel.force(true)
                            }
                            verify(channel)
                            // An older app or renderer may predate the marker. Do not sweep on its creation.
                            if (!created) recover()
                        } finally { exclusive.release() }
                    }
                    val shared = try { channel.tryLock(0, Long.MAX_VALUE, true) } catch (e: OverlappingFileLockException) {
                        throw IOException("Input storage is already open in this process", e)
                    }
                    if (shared != null) {
                        if (!shared.isShared) { shared.release(); throw IOException("Shared input locks are unavailable") }
                        try { verify(channel) } catch (e: Exception) { shared.release(); throw e }
                        return DesktopInputLease(channel, shared)
                    }
                    if (System.nanoTime() >= deadline) throw IOException("Input storage is busy")
                    Thread.sleep(25)
                }
            } catch (e: Exception) { channel.close(); throw e }
        }

        private fun verify(channel: FileChannel) {
            if (channel.size() != MAGIC.size.toLong()) throw IOException("Invalid input owner marker")
            val buffer = ByteBuffer.allocate(MAGIC.size)
            channel.position(0)
            while (buffer.hasRemaining()) if (channel.read(buffer) < 0) throw IOException("Invalid input owner marker")
            if (!buffer.array().contentEquals(MAGIC)) throw IOException("Invalid input owner marker")
        }
    }
    override fun close() { try { lock.release() } finally { channel.close() } }

    /** The controller serializes this with imports and renders on its I/O executor. */
    fun tryExclusive(action: () -> Unit): Boolean {
        lock.release()
        var interrupted = false
        try {
            val exclusive = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
            if (exclusive == null) return false
            try { action() } finally { exclusive.release() }
            return true
        } finally {
            // Do not resume app work without restoring its shared lease, even on interruption.
            while (true) {
                val shared = try { channel.tryLock(0, Long.MAX_VALUE, true) } catch (_: OverlappingFileLockException) { null }
                if (shared != null) {
                    if (!shared.isShared) { shared.release(); throw IOException("Shared input locks are unavailable") }
                    lock = shared
                    break
                }
                try { Thread.sleep(25) } catch (_: InterruptedException) { interrupted = true }
            }
            if (interrupted) Thread.currentThread().interrupt()
        }
    }
}
