package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.image_access_description
import dev.ponkotuapps.picTsumu.common.resources.image_access_full
import dev.ponkotuapps.picTsumu.common.resources.image_access_limited
import dev.ponkotuapps.picTsumu.common.resources.image_access_request
import dev.ponkotuapps.picTsumu.common.resources.image_access_settings
import dev.ponkotuapps.picTsumu.common.resources.image_access_title
import dev.ponkotuapps.picTsumu.common.ui.preference.SettingsActionRow
import dev.ponkotuapps.picTsumu.common.ui.preference.SettingsInfoRow
import org.jetbrains.compose.resources.stringResource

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
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    )
    api >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** Let the system present eligible image apps instead of silently selecting a default. */
internal fun imageAppChooser(): Intent = Intent.createChooser(
    Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
    null,
)

/** 現在の画像読取り権限が全画像へのアクセスを許すかを返す。 */
@SuppressLint("NewApi") // Access to newer permission names is guarded by the runtime API level.
internal fun Context.hasFullImageAccess(): Boolean {
    fun granted(
        permission: String
    ) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    val api = Build.VERSION.SDK_INT
    val full = granted(
        if (api >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    )
    val selected = api >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    return hasFullImageAccess(api, full, selected)
}

/** 画像アクセスの状態と権限要求・設定画面への操作を表示する。 */
@Composable
internal fun AndroidImageAccessSettings(
    full: Boolean,
    enabled: Boolean,
    request: () -> Unit,
    openSettings: () -> Unit
) {
    SettingsInfoRow(
        title = stringResource(Res.string.image_access_title),
        subtitle = stringResource(Res.string.image_access_description),
    )
    SettingsInfoRow(stringResource(if (full) Res.string.image_access_full else Res.string.image_access_limited))
    if (!full) SettingsActionRow(stringResource(Res.string.image_access_request), enabled, request)
    SettingsActionRow(stringResource(Res.string.image_access_settings), enabled, openSettings)
}
