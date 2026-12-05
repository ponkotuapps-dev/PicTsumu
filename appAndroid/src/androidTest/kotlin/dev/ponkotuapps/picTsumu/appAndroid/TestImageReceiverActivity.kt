@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log

/** Runs under the test APK UID and reports whether the received URI is readable. */
internal class TestImageReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val incoming: Intent? = getIntent()

        @Suppress("DEPRECATION")
        val uri: Uri? = if (Intent.ACTION_SEND.equals(
                incoming?.action
            )
        ) {
            incoming?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        } else {
            incoming?.data
        }
        var result = "READ_OK"
        try {
            val stream = contentResolver.openInputStream(uri ?: error("missing URI"))
                ?: error("missing stream")
            val signature = ByteArray(8)
            val count = stream.read(signature)
            stream.close()
            if (count != 8 || !java.util.Arrays.equals(
                    signature,
                    byteArrayOf(
                        0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d,
                        0x0a, 0x1a, 0x0a
                    )
                )
            ) {
                error("not PNG")
            }
        } catch (e: Exception) {
            result = "READ_FAILED:" + e.javaClass.simpleName + ":" + e.message
        }
        Log.i(
            "PicTsumuTestReceiver",
            result + " action=" + incoming?.action + " uri=" + uri + " uid=" + android.os.Process.myUid()
        )
        finish()
    }
}
