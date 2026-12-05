package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.withCleanup
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption

private const val LEASE_TIMEOUT_SECONDS = 10L
private const val LEASE_RETRY_MS = 25L

/** Keeps managed inputs alive across the app and its renderer processes. */
internal class DesktopInputLease private constructor(
    private val channel: FileChannel,
    private var lock: FileLock
) : AutoCloseable {

    companion object {
        const val MARKER = ".input-owners.lock"
        private val MAGIC = "PicTsumu Desktop inputs v1\n".toByteArray(Charsets.UTF_8)

        /** Run recovery only while no other app or renderer owns inputs. */
        fun acquire(root: Path, recover: () -> Unit): DesktopInputLease {
            ensureDesktopDataRoot(root)
            val marker = root.resolve(MARKER)
            val created = try {
                Files.createFile(marker)
                true
            } catch (_: java.nio.file.FileAlreadyExistsException) { false }
            val channel = FileChannel.open(
                marker,
                StandardOpenOption.READ,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS
            )
            try {
                val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(LEASE_TIMEOUT_SECONDS)
                while (true) {
                    recoverExclusively(channel, created, recover)
                    val shared = tryInputLock { channel.tryLock(0, Long.MAX_VALUE, true) }
                    if (shared != null) {
                        verifySharedLock(channel, shared)
                        return DesktopInputLease(channel, shared)
                    }
                    checkIo(System.nanoTime() < deadline) { "Input storage is busy" }
                    Thread.sleep(LEASE_RETRY_MS)
                }
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Close or release the acquired lease on any exception before handing it to the caller.
                e.addCleanupFailure { channel.close() }
                throw e
            }
        }

        /** Initialize and recover only while holding the exclusive input lock. */
        private fun recoverExclusively(channel: FileChannel, created: Boolean, recover: () -> Unit) {
            val exclusive = tryInputLock { channel.tryLock() } ?: return
            try {
                if (created && channel.size() == 0L) {
                    val bytes = ByteBuffer.wrap(MAGIC)
                    while (bytes.hasRemaining()) channel.write(bytes)
                    channel.force(true)
                }
                verify(channel)
                // An older app or renderer may predate the marker. Do not sweep on its creation.
                if (!created) recover()
            } finally {
                exclusive.release()
            }
        }

        private fun tryInputLock(action: () -> FileLock?): FileLock? = try {
            action()
        } catch (e: OverlappingFileLockException) {
            throw IOException("Input storage is already open in this process", e)
        }

        private fun verifySharedLock(channel: FileChannel, lock: FileLock) {
            try {
                checkIo(lock.isShared) { "Shared input locks are unavailable" }
                verify(channel)
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Close or release the acquired lease on any exception before handing it to the caller.
                e.addCleanupFailure { lock.release() }
                throw e
            }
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

    /** The controller serializes this with imports and renders in its project operation queue. */
    fun tryExclusive(action: () -> Unit): Boolean {
        lock.release()
        return withCleanup(
            block = {
                val exclusive = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
                if (exclusive == null) {
                    false
                } else {
                    withCleanup(block = action, cleanup = { exclusive.release() })
                    true
                }
            },
            cleanup = ::restoreSharedLease,
        )
    }

    /** Do not resume app work without the shared lease, even after interruption. */
    private fun restoreSharedLease() {
        var interrupted = false
        try {
            while (true) {
                val shared = try {
                    channel.tryLock(0, Long.MAX_VALUE, true)
                } catch (_: OverlappingFileLockException) { null }
                if (shared != null) {
                    if (!shared.isShared) {
                        shared.release()
                        throw IOException("Shared input locks are unavailable")
                    }
                    lock = shared
                    break
                }
                try { Thread.sleep(LEASE_RETRY_MS) } catch (_: InterruptedException) { interrupted = true }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }
}
