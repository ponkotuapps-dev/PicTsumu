package dev.ponkotuapps.picTsumu.appAndroid

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.util.koin
import java.io.File

/** Android の編集画面と画像選択・保存・共有などの OS 操作を接続する Activity。 */
class MainActivity : ComponentActivity() {

    companion object {
        /**
         * Instrumentation substitutes an isolated directory.
         * no external intent can set it.
         */
        @Volatile
        internal var projectDirectoryOverride: File? = null
    }

    /** 画面再生成後も維持される Android 固有の画面状態と操作。 */
    internal val viewModel by lazy {
        ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                /** 共通状態とプロジェクト保存先を渡して ViewModel を作る。 */
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MainViewModel(koin.get(), application, projectDirectoryOverride ?: filesDir, appPref) as T
            },
        )[MainViewModel::class.java]
    }

    /** 保存に必要な実行時権限の要求とその結果を受け取る。 */
    internal val savePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.receiveSavePermissions(this)
    }

    /** ZIP ピッカーの結果を受け取る。 */
    internal val archivePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.receiveArchivePickerResult(uri)
    }

    /** OS の写真ピッカーで選択した画像を受け取る。 */
    internal val picker = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris -> viewModel.imageImportController.receivePickedImages(uris) }

    /** 画像アプリから選択された画像を受け取る。 */
    internal val galleryPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.imageImportController.receivePickedImages(
            if (result.resultCode == RESULT_OK) pickedImageUris(result.data) else emptyList(),
        )
    }

    /** Android の画像閲覧権限を要求する。 */
    internal val imagePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.picTsumuController.settingsController.refreshPlatformSettings()
    }

    /** Android の状態復元に必要な画面情報を保存する。 */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        viewModel.saveState(outState)
    }

    /** 表のロードまたは状態復元を開始し、初回 Intent と Compose 画面を接続する。 */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.loadOrRestore(this, savedInstanceState)
        setContent {
            MainActivityContent(
                viewModel = viewModel,
                lifecycle = lifecycle,
                window = window,
                windowManager = windowManager,
            )
        }
    }

    /** 起動済み Activity に届いた共有・失敗履歴要求を処理する。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIntent(intent)
    }

    /** 設定画面から戻った場合を含め、現在の閲覧権限を反映する。 */
    override fun onResume() {
        super.onResume()
        viewModel.picTsumuController.settingsController.refreshPlatformSettings()
    }

    /** 画面が非表示になる前に、失敗した出力設定の保存を再試行する。 */
    override fun onPause() {
        viewModel.picTsumuController.saveController.savePendingOutputSettings()
        super.onPause()
    }

    /** Activity 終了時、未完了の保存権限要求を回収する。 */
    override fun onDestroy() {
        viewModel.onActivityDestroyed(this)
        super.onDestroy()
    }
}
