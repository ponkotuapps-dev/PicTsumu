package dev.ponkotuapps.picTsumu.appAndroid

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.FileDescriptor
import java.io.IOException
import java.io.InputStream

private const val UNSIGNED_BYTE_MASK = 0xff
private const val POLL_TIMEOUT_MS = 100

/** Poll pipes before reading so a stalled provider can be cancelled without closing its writer. */
internal class CancellableImageInput(
    private val input: InputStream,
    private val descriptor: FileDescriptor,
    private val control: AndroidImportControl,
) : InputStream() {
    /** 記述子の poll が利用可能かどうか。 */
    private var pollingSupported = true

    /** 中止を確認して１バイトを読み、終端では -1 を返す。 */
    override fun read(): Int {
        val byte = ByteArray(1)
        return if (read(byte, 0, 1) < 0) -1 else byte[0].toInt() and UNSIGNED_BYTE_MASK
    }

    /** 中止を確認しつつ読み取り可能になるまで待ち、入力からバイトを読む。 */
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (offset < 0 || length < 0 || offset > buffer.size - length) {
            throw IndexOutOfBoundsException(
                "offset=$offset length=$length bufferSize=${buffer.size}"
            )
        }
        if (length == 0) return 0
        while (pollingSupported) {
            control.checkCancelled()
            val poll = StructPollfd().apply {
                fd = descriptor
                events = OsConstants.POLLIN.toShort()
            }
            val ready = try { Os.poll(arrayOf(poll), POLL_TIMEOUT_MS) } catch (error: ErrnoException) {
                when (error.errno) {
                    OsConstants.EINTR -> 0
                    OsConstants.EINVAL, OsConstants.ENOSYS -> {
                        pollingSupported = false
                        0
                    }
                    else -> throw IOException("Cannot wait for image input", error)
                }
            }
            if (ready != 0) {
                if (poll.revents.toInt() and OsConstants.POLLNVAL != 0) {
                    throw IOException("Invalid image input descriptor")
                }
                break // Read also reports EOF or an error for POLLHUP/POLLERR.
            }
        }
        control.checkCancelled()
        return input.read(buffer, offset, length)
    }

    /** 元の入力ストリームを閉じる。 */
    override fun close() = input.close()
}
