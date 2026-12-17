@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry

/** Android の権限ダイアログはアプリの Compose ツリーの外にある。 */
internal fun clickPermissionButton(vararg labels: String) {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val deadline = SystemClock.uptimeMillis() + 15_000
    while (SystemClock.uptimeMillis() < deadline) {
        val root = automation.rootInActiveWindow
        for (label in labels) {
            var node = root?.findAccessibilityNodeInfosByText(label)?.firstOrNull {
                it.isVisibleToUser && it.text?.toString()?.startsWith(label, ignoreCase = true) == true
            }
            while (node != null && !node.isClickable) node = node.parent
            if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
        }
        SystemClock.sleep(70)
    }
    error("Missing Android permission button: ${labels.joinToString()}")
}
