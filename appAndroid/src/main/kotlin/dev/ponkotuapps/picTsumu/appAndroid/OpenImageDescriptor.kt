package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ContentResolver
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.CancellationSignal
import java.io.IOException

/** Ask the provider to stop opening when the user cancels the import. */
internal fun openImageDescriptor(
    resolver: ContentResolver,
    uri: Uri,
    control: AndroidImportControl,
): AssetFileDescriptor {
    val signal = CancellationSignal()
    control.attachOpening(signal)
    try {
        control.checkCancelled()
        return resolver.openAssetFileDescriptor(
            uri,
            "r",
            signal,
        ) ?: throw IOException("openAssetFileDescriptor returns null. uri=$uri")
    } finally {
        control.detachOpening(signal)
    }
}
