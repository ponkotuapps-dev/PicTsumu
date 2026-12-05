package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.ui.window.WindowPlacement
import dev.ponkotuapps.picTsumu.common.pref.PrefStore
import java.awt.GraphicsEnvironment
import java.awt.Toolkit

private const val DEFAULT_WINDOW_WIDTH = 800
private const val DEFAULT_WINDOW_HEIGHT = 600

/** AWTとCompose Desktopが共通で使う論理画面座標。負の画面原点も許容する。 */
internal data class DesktopWindowBounds(val x: Int, val y: Int, val width: Int, val height: Int) {
    val valid: Boolean get() = width > 0 && height > 0
    private val right: Long get() = x.toLong() + width
    private val bottom: Long get() = y.toLong() + height

    /** 二つの矩形が重なる面積。画面座標の加算はLongで行う。 */
    fun intersectionArea(other: DesktopWindowBounds): Long {
        val w = (minOf(right, other.right) - maxOf(x, other.x).toLong()).coerceAtLeast(0)
        val h = (minOf(bottom, other.bottom) - maxOf(y, other.y).toLong()).coerceAtLeast(0)
        return w * h
    }

    /** サイズを作業領域以下にし、矩形全体を画面内へ収める。 */
    fun fitInside(area: DesktopWindowBounds, center: Boolean): DesktopWindowBounds {
        val w = width.coerceIn(1, area.width)
        val h = height.coerceIn(1, area.height)
        val maxX = area.right - w
        val maxY = area.bottom - h
        val newX = if (center) area.x.toLong() + (area.width - w) / 2 else x.toLong().coerceIn(area.x.toLong(), maxX)
        val newY = if (center) area.y.toLong() + (area.height - h) / 2 else y.toLong().coerceIn(area.y.toLong(), maxY)
        return DesktopWindowBounds(newX.toInt(), newY.toInt(), w, h)
    }
}

/** 通常時の矩形と最大化状態。最小化状態は保存しない。 */
internal data class DesktopWindowGeometry(val bounds: DesktopWindowBounds, val maximized: Boolean = false)

/** 主画面から順に、タスクバー等を除いた各画面の論理作業領域を取得する。 */
internal fun desktopWorkAreas(): List<DesktopWindowBounds> {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val primary = environment.defaultScreenDevice
    val devices = listOf(primary) + environment.screenDevices.filter { it != primary }
    return devices.mapNotNull { device ->
        val config = device.defaultConfiguration
        val bounds = config.bounds
        val insets = Toolkit.getDefaultToolkit().getScreenInsets(config)
        DesktopWindowBounds(
            bounds.x + insets.left,
            bounds.y + insets.top,
            bounds.width - insets.left - insets.right,
            bounds.height - insets.top - insets.bottom,
        ).takeIf { it.valid }
    }
}

/** 最も重なる現存画面を選び、重ならない場合は主画面の中央へ復元する。 */
internal fun restoreDesktopWindow(
    saved: DesktopWindowGeometry?,
    workAreas: List<DesktopWindowBounds>,
): DesktopWindowGeometry {
    val areas = workAreas.filter { it.valid }
    val primary = areas.firstOrNull() ?: DesktopWindowBounds(0, 0, DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT)
    val valid = saved?.takeIf { it.bounds.valid }
    val bounds = valid?.bounds ?: DesktopWindowBounds(primary.x, primary.y, DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT)
    val overlap = if (valid == null) {
        null
    } else {
        areas.maxByOrNull { bounds.intersectionArea(it) }
            ?.takeIf { bounds.intersectionArea(it) > 0 }
    }
    return DesktopWindowGeometry(
        bounds.fitInside(overlap ?: primary, center = overlap == null),
        maximized = valid?.maximized == true,
    )
}

/** 描画状態と全画面座標を一組で永続化する。書込み間引きは呼出し側で行う。 */
internal class DesktopWindowPreferences(
    private val store: PrefStore,
    workAreas: List<DesktopWindowBounds>,
) {
    companion object {
        const val STORE_NAME = "desktop-window"

        /** 旧版・欠損・不正値には既定位置を使用する。 */
        private fun decode(values: Map<String, String?>): DesktopWindowGeometry? {
            val x = values["x"]?.toIntOrNull() ?: return null
            val y = values["y"]?.toIntOrNull() ?: return null
            val width = values["width"]?.toIntOrNull() ?: return null
            val height = values["height"]?.toIntOrNull() ?: return null
            val bounds = DesktopWindowBounds(x, y, width, height)
            if (!bounds.valid) return null
            return DesktopWindowGeometry(bounds, values["maximized"] == "true")
        }
    }

    @Volatile
    var geometry = restoreDesktopWindow(decode(store.all().value), workAreas)
        private set

    /** EDT上で位置・サイズを採取する。最大化中のサイズで通常時の矩形を上書きしない。 */
    fun record(bounds: DesktopWindowBounds?, placement: WindowPlacement, minimized: Boolean) {
        if (minimized) return
        val next = when (placement) {
            WindowPlacement.Floating -> bounds?.takeIf { it.valid }?.let { DesktopWindowGeometry(it) } ?: return
            WindowPlacement.Maximized -> geometry.copy(maximized = true)
            WindowPlacement.Fullscreen -> return
        }
        if (next == geometry) return
        geometry = next
        store.update { writeGeometry(next) }
    }

    /** 終了時の最後の状態をバックグラウンド側から確定する。 */
    fun flush() {
        val latest = geometry
        store.updateDurably { writeGeometry(latest) }
    }

    private fun PrefStore.PrefUpdater.writeGeometry(value: DesktopWindowGeometry) {
        set("x", value.bounds.x.toString())
        set("y", value.bounds.y.toString())
        set("width", value.bounds.width.toString())
        set("height", value.bounds.height.toString())
        set("maximized", value.maximized.toString())
    }
}
