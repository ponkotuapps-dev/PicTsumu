package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import dev.ponkotuapps.picTsumu.common.model.DialogController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import kotlinx.coroutines.flow.update

/** Android の保存権限、保存済み画像の操作、通知結果を管理する。 */
internal class AndroidDialogController(
    parent: PicTsumuController,
    private val viewModel: MainViewModel,
    private val application: Application,
) : DialogController(parent) {
    private val presentation by lazy {
        AndroidDialogPresentation(
            viewModel.viewModelScope,
            uiState.snapshot,
            viewModel.activityState,
            uiState.archive,
            uiState.saveState,
            ::launchPublishedImage,
        )
    }
    override val dialogState get() = presentation.dialogState
    override val savedImagePresentation get() = presentation.savedImagePresentation

    override fun onDismissPermission() {
        viewModel.activityState.update { it.copy(permissionDenied = false) }
    }

    override fun onOpenAppSettings() {
        onDismissPermission()
        viewModel.activity.value?.get()?.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${application.packageName}".toUri()),
        )
    }

    override fun onDismissSavedImage() {
        AndroidSaveJob.dismiss()
    }

    override fun onFailureHistoryOpened() {
        viewModel.activityState.update { it.copy(openFailureHistory = false) }
        viewModel.activity.value?.get()?.intent?.removeExtra(AndroidSaveService.EXTRA_FAILURE_HISTORY)
        AndroidSaveJob.dismiss()
    }

    override fun dismissPlatformError(): Boolean = when {
        viewModel.activityState.value.activityError != null -> {
            viewModel.activityState.update { it.copy(activityError = null) }
            true
        }
        uiState.saveState.value is SaveState.Failed || uiState.saveState.value is SaveState.Cancelled -> {
            AndroidSaveJob.dismiss()
            true
        }
        else -> false
    }

    /** 保存済み画像を外部アプリで開くか、共有先を選択する。
     * @param image 操作対象の保存済み画像。
     * @param share true なら共有、false なら閲覧する。
     * @param failurePrefix 起動に失敗した場合にエラー詳細の先頭へ付ける文言。
     */
    private fun launchPublishedImage(image: PublishedImage, share: Boolean, failurePrefix: String) {
        val current: MainActivity? = viewModel.activity.value?.get()
        if (current == null) return
        try {
            val intent = publishedImageIntent(image, share)
            current.startActivity(
                when {
                    share -> Intent.createChooser(intent, null)
                    else -> intent
                },
            )
            AndroidSaveJob.dismiss()
        } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
            // Platform/lifecycle callbacks may fail during external activity launch.
            reportFailure(ex)
            viewModel.activityState.update {
                it.copy(activityError = failurePrefix + (ex.message ?: ex.toString()))
            }
        }
    }
}
