package dev.ponkotuapps.picTsumu.appAndroid

import android.net.Uri
import dev.ponkotuapps.picTsumu.common.ui.OperationError

/**
 * Android 固有のダイアログ・権限・共有画像の表示状態
 */
internal data class MainActivityState(
    //! 保存に必要な権限を拒否されたなら真
    val permissionDenied: Boolean = false,
    /** Activity が開始した操作の失敗詳細。 */
    val activityError: String? = null,
    /** 旧 Android で Downloads 書込み権限が拒否された。 */
    val archivePermissionDenied: Boolean = false,
    // 失敗履歴を開く要求があるなら真
    val openFailureHistory: Boolean = false,
    // 配置先の選択を待つ共有画像
    val pendingSharedImage: Uri? = null,
    /** 読込みや他の処理が終わるまで保留するピッカー結果と配置先。 */
    val pendingPickedImage: Triple<Uri, Int, Int>? = null,
    // 表示を保留している共有画像のエラー
    val deferredShareError: OperationError? = null,
)
