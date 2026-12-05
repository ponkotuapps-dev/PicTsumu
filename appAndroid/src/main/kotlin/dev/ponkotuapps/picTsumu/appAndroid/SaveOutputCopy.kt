package dev.ponkotuapps.picTsumu.appAndroid

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CancellationException

private const val COPY_BUFFER_BYTES = 64 * 1024

/** 保存先へ固定長バッファでコピーし、中止と進捗しない読込みを検出する。 */
internal fun copySaveOutput(input: InputStream, output: OutputStream, cancelled: () -> Boolean) {
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    while (true) {
        if (cancelled()) throw CancellationException("Cancelled")
        val count = input.read(buffer)
        if (count < 0) break
        if (count == 0) throw IOException("Input stream made no progress")
        output.write(buffer, 0, count)
    }
}
