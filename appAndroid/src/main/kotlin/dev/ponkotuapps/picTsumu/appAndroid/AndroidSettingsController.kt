package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.core.net.toUri
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.JvmSettingsController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.image_access_description
import dev.ponkotuapps.picTsumu.common.resources.image_access_full
import dev.ponkotuapps.picTsumu.common.resources.image_access_limited
import dev.ponkotuapps.picTsumu.common.resources.image_access_request
import dev.ponkotuapps.picTsumu.common.resources.image_access_request_failed
import dev.ponkotuapps.picTsumu.common.resources.image_access_settings
import dev.ponkotuapps.picTsumu.common.resources.image_access_settings_failed
import dev.ponkotuapps.picTsumu.common.resources.image_access_title
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceDescription
import dev.ponkotuapps.picTsumu.common.util.runCleanupActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.io.InputStream

/** Android 固有の権限・リソース・排他回収の境界。 */
internal class AndroidSettingsController(
    parent: PicTsumuController,
    private val viewModel: MainViewModel,
    private val repository: AndroidProjectRepository,
    private val application: Application,
    private val projectRoot: File,
    failureDatabase: () -> FailureDatabase,
) : JvmSettingsController(parent, failureDatabase) {
    private val fullImageAccess = MutableStateFlow(false)

    /**
     * 設定タブのプラットフォーム固有項目をComposeする
     */
    @Composable
    override fun PlatformSettings(enabled: Boolean) {
        val full = fullImageAccess.collectAsState().value
        PreferenceDescription(
            title = stringResource(Res.string.image_access_title),
            subtitle = stringResource(Res.string.image_access_description),
        )
        PreferenceDescription(
            title = stringResource(
                when {
                    full -> Res.string.image_access_full
                    else -> Res.string.image_access_limited
                },
            ),
        )
        if (!full) {
            PreferenceAction(
                title = stringResource(Res.string.image_access_request),
                enabled = enabled,
                onClick = {
                    performImageAccessAction(Res.string.image_access_request_failed) {
                        it.imagePermissions.launch(imageReadPermissions(Build.VERSION.SDK_INT))
                    }
                },
            )
        }
        PreferenceAction(
            title = stringResource(Res.string.image_access_settings),
            enabled = enabled,
            onClick = {
                performImageAccessAction(Res.string.image_access_settings_failed) {
                    it.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            "package:${application.packageName}".toUri(),
                        ),
                    )
                }
            },
        )
    }

    override fun refreshPlatformSettings() {
        fullImageAccess.value = application.hasFullImageAccess()
    }

    override fun openOssResource(source: OssSource): InputStream =
        application.resources.openRawResource(
            when (source) {
                OssSource.Gradle -> R.raw.gradle_dependencies
                OssSource.Rust -> R.raw.rust_dependencies
                OssSource.Native -> R.raw.native_dependencies
            },
        )

    override fun canInspectTemporaryWork(): Boolean = AndroidImportJob.state.value == null

    override fun inspectWork(clear: Boolean, onDeferred: () -> Unit): Long = synchronized(AndroidSaveJob) {
        check(AndroidSaveJob.state.value !is SaveState.Running && AndroidSaveJob.permissionRequest.value == null) {
            "A save is active"
        }
        check(AndroidImportJob.state.value == null) { "An import is active" }
        val cacheDir = application.cacheDir
        if (clear) {
            runCleanupActions(
                listOf(
                    { repository.recoverInterruptedWork(cacheDir) },
                    { clearAndroidImportTemporaryFiles(projectRoot) },
                    { recoverAndroidThumbnailWork(projectRoot) },
                ),
            )
        }
        androidTemporaryWorkBytes(cacheDir, projectRoot)
    }

    override fun reportCleanupWarnings() {
        repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
    }

    private fun performImageAccessAction(failureTitle: StringResource, action: (MainActivity) -> Unit) {
        val activity: MainActivity? = viewModel.activity.value?.get()
        if (activity == null) return
        if (uiState.isBusy) return
        try {
            action(activity)
        } catch (failure: RuntimeException) {
            reportFailure(failure)
            picTsumuController.dialogScope.launch {
                val title = getString(failureTitle)
                viewModel.activityState.update {
                    it.copy(activityError = "$title: ${failure.message ?: failure}")
                }
            }
        }
    }
}
