@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

/** The shell UID creates and shares an image that the app cannot otherwise read. */
internal class AndroidSharedGrantTest : FreeSpec({
    "別 UID の共有 URI は権限を受けてから指定セルにコピーできる".config(enabledIf = { Build.VERSION.SDK_INT >= 31 }) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "share-grant-${System.nanoTime()}").apply { check(mkdir()) }
        MainActivity.projectDirectoryOverride = directory
        val original = instrumentation.context.assets.open("input.png").use { it.readBytes() }
        val name = "pictsumushell${System.nanoTime()}.png"
        val sourcePath = "/sdcard/Pictures/PicTsumuAutomation/$name"
        fun shellBytes(command: String): ByteArray = automation.executeShellCommand(command).let { descriptor ->
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
        fun shell(command: String): String = shellBytes(command).toString(Charsets.UTF_8)
        var uri: Uri? = null
        try {
            shell("mkdir -p /sdcard/Pictures/PicTsumuAutomation")
            val pipe = automation.executeShellCommandRw("tee $sourcePath")
            ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { it.write(original) }
            val echoed = ParcelFileDescriptor.AutoCloseInputStream(pipe[0]).use { it.readBytes() }
            check(echoed.contentEquals(original)) { "shell could not write the test image" }
            val fileInfo = shell("ls -l $sourcePath")
            check(fileInfo.contains(name)) { "shell image was not created: $fileInfo" }
            shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$sourcePath")
            val deadline = SystemClock.uptimeMillis() + 10_000
            var id: String? = null
            while (id == null && SystemClock.uptimeMillis() < deadline) {
                val rows = shell(
                    "content query --uri content://media/external_primary/images/media --projection _id:_display_name"
                )
                id = Regex("_id=(\\d+), _display_name=${Regex.escape(name)}(?:\\s|$)").find(rows)?.groupValues?.get(1)
                if (id == null) SystemClock.sleep(100)
            }
            checkNotNull(
                id
            ) {
                "shell-created image was not indexed; file=$fileInfo; rows=${shell(
                    "content query --uri content://media/external_primary/images/media --projection _id:_display_name"
                )}"
            }
            val image = Uri.parse("content://media/external_primary/images/media/$id")
            uri = image
            val denied = try {
                context.contentResolver.openInputStream(
                    image
                )?.close()
                false
            } catch (_: SecurityException) { true }
            check(denied) { "app could already read the image; this test would not establish a URI grant" }
            val activity = instrumentation.startActivitySync(
                android.content.Intent(context, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ) as MainActivity
            try {
                fun await(condition: (MainActivity) -> Boolean) {
                    val awaitDeadline = SystemClock.uptimeMillis() + 20_000
                    while (SystemClock.uptimeMillis() < awaitDeadline) {
                        var ready = false
                        instrumentation.runOnMainSync { ready = condition(activity) }
                        if (ready) return
                        SystemClock.sleep(25)
                    }
                    error("Timed out waiting for shared grant")
                }
                await { it.loadedUiState != null }
                val result = shell(
                    "am start -W -a android.intent.action.SEND -d $image -t image/png --eu " +
                        "android.intent.extra.STREAM $image --grant-read-uri-permission --activity-single-top " +
                        "--activity-clear-top -n ${context.packageName}/.MainActivity"
                )
                check(!result.contains("Error")) { "shell share failed: $result" }
                await { it.viewModel.activityState.value.pendingSharedImages == listOf(image) }
                check(
                    context.checkUriPermission(
                        image, android.os.Process.myPid(), android.os.Process.myUid(),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    ) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                ) { "URI grant was not delivered" }
                val grantedBytes = requireNotNull(context.contentResolver.openInputStream(image)).use { it.readBytes() }
                check(
                    grantedBytes.contentEquals(original)
                ) { "shared provider bytes differ: ${grantedBytes.size} vs ${original.size}" }
                fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
                    node ?: return null
                    if (node.contentDescription?.toString()?.substringAfterLast(". ") in
                        setOf("Place image", "画像を配置")
                    ) {
                        return node
                    }
                    for (i in 0 until node.childCount) find(node.getChild(i))?.let { return it }
                    return null
                }
                val clickDeadline = SystemClock.uptimeMillis() + 10_000
                var clicked = false
                while (!clicked && SystemClock.uptimeMillis() < clickDeadline) {
                    instrumentation.waitForIdleSync()
                    var node = find(automation.rootInActiveWindow)
                    while (node != null && !node.isClickable) node = node.parent
                    clicked = node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                    if (!clicked) SystemClock.sleep(25)
                }
                check(clicked) { "placement cell was not available" }
                await {
                    it.viewModel.uiState.operationError != null || (
                        it.viewModel.activityState.value.pendingSharedImages ==
                            null && it.loadedUiState?.table?.cells?.size == 1 && it.loadedUiState?.isBusy == false
                        )
                }
                instrumentation.runOnMainSync {
                    check(
                        activity.viewModel.uiState.operationError == null
                    ) { "import failed: ${activity.viewModel.uiState.operationError}" }
                }
                val imported = AndroidProjectRepository(directory).load().cells.single()
                File(imported.imageFile).readBytes().toList() shouldBe original.toList()
                shellBytes("content read --uri $image").toList() shouldBe original.toList()
            } finally { instrumentation.runOnMainSync { activity.finish() } }
        } finally {
            uri?.let { shell("content delete --uri $it") }
            shell("rm -f $sourcePath")
            shell("rmdir /sdcard/Pictures/PicTsumuAutomation")
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
