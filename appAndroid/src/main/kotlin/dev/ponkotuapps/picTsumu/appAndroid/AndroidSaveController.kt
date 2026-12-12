package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewModelScope
import dev.ponkotuapps.picTsumu.common.model.JvmSaveController
import dev.ponkotuapps.picTsumu.common.model.OutputFolderType
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.SaveJobRequest
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.save_permission_continue
import dev.ponkotuapps.picTsumu.common.resources.save_permission_explanation
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import kotlinx.coroutines.launch
import java.nio.file.Path

/** Android の永続化・描画・権限要求の境界。 */
internal class AndroidSaveController(
    parent: PicTsumuController,
    private val viewModel: MainViewModel,
    private val repository: AndroidProjectRepository,
    private val application: Application,
) : JvmSaveController(parent, viewModel.viewModelScope) {
    override val outputFolderType = OutputFolderType.Android
    override val workDirectory: Path get() = application.cacheDir.toPath()

    override fun writeOutputName(table: ProjectTable) {
        repository.updateOutputName(table.output.nameTemplate)
    }

    override fun writeOutputSettings(table: ProjectTable) {
        repository.updateOutputSettings(table.output)
    }

    override fun startSave(request: SaveJobRequest) {
        if (viewModel.activity.value?.get() == null) return
        picTsumuController.dialogScope.launch {
            viewModel.outputController.requestSave(
                request = request,
                context = application,
                missingPermissions = { missingSavePermissions(application) },
                confirmPermission = {
                    picTsumuController.contentRegistry.dialogConfirm(
                        Res.string.save_permission_explanation,
                        confirmId = Res.string.save_permission_continue,
                    )
                },
            ) { permissions ->
                // 説明の待機中は Activity を保持せず、実際の起動時に弱参照を解決する。
                checkNotNull(viewModel.activity.value?.get()).savePermissions.launch(permissions)
            }
        }
    }

    /** 古い Activity の結果を受け付けず、現在の権限状態を確認する。 */
    fun receiveSavePermissions(current: MainActivity) {
        if (viewModel.activity.value?.get() !== current) return
        viewModel.outputController.receiveSavePermissions(current) { missingSavePermissions(current) }
    }

    override suspend fun renderPreview(plan: (String, String) -> String): ImageBitmap =
        viewModel.outputController.renderPreview(plan)

    @Suppress("DEPRECATION")
    override fun resolveDestinationDirectory(directory: String): Path {
        require(validAndroidOutputFolder(directory))
        require(android.os.Environment.getExternalStorageState() == android.os.Environment.MEDIA_MOUNTED)
        return android.os.Environment.getExternalStorageDirectory().toPath()
    }

    override fun availableSpace(directory: Path): Long = android.os.StatFs(directory.toString()).availableBytes
}

/**
 * 不足している実行時権限を列挙する
 */
internal fun missingSavePermissions(context: Context) = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) != PackageManager.PERMISSION_GRANTED
    ) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}
