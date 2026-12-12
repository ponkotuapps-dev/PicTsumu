package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat

/** Explicitly request selected access on API 34+; full access takes precedence when both are granted. */
internal fun hasFullImageAccess(api: Int, fullGranted: Boolean, selectedGranted: Boolean): Boolean = when {
    fullGranted -> true
    api >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && selectedGranted -> false
    else -> false
}

/** 指定 API レベルで画像アクセスを要求する権限名を返す。 */
@SuppressLint("NewApi") // The supplied API level controls which permission names are returned.
internal fun imageReadPermissions(api: Int): Array<String> = when {
    api >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )

    api >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** Let the system present eligible image apps instead of silently selecting a default. */
internal fun imageAppChooser(): Intent = Intent.createChooser(
    Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
    null,
)

/** 複数選択の ClipData の順番を維持し、単一選択の data にも対応する。 */
internal fun pickedImageUris(result: Intent?): List<Uri> =
    result?.clipData?.let { clip ->
        (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
    }?.takeIf { it.isNotEmpty() } ?: listOfNotNull(result?.data)

/** 現在の画像読取り権限が全画像へのアクセスを許すかを返す。 */
@SuppressLint("NewApi") // Access to newer permission names is guarded by the runtime API level.
internal fun Context.hasFullImageAccess(): Boolean {
    fun granted(
        permission: String,
    ) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    val api = Build.VERSION.SDK_INT
    val full = granted(
        if (api >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        },
    )
    val selected = api >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    return hasFullImageAccess(api, full, selected)
}
