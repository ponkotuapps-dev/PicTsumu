package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.preview
import dev.ponkotuapps.picTsumu.common.resources.preview_reset_zoom
import dev.ponkotuapps.picTsumu.common.resources.preview_zoom_in
import dev.ponkotuapps.picTsumu.common.resources.preview_zoom_out
import dev.ponkotuapps.picTsumu.common.ui.icon.AddIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CropFreeIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.RemoveIcon
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private const val MAX_PREVIEW_ZOOM = 32f
private const val PREVIEW_ZOOM_STEP = 1.5f

internal data class PreviewTransform(
    val zoom: Float = 1f,
    val pan: Offset = Offset.Zero,
)

/** Keep the image within the viewport while scaling around the gesture centroid. */
internal fun PreviewTransform.adjust(
    viewport: IntSize,
    image: IntSize,
    centroid: Offset,
    zoomFactor: Float,
    movement: Offset,
): PreviewTransform {
    if (viewport.width <= 0 || viewport.height <= 0 || image.width <= 0 || image.height <= 0 ||
        !zoomFactor.isFinite() || zoomFactor <= 0f
    ) {
        return this
    }
    val nextZoom = (zoom * zoomFactor).coerceIn(1f, MAX_PREVIEW_ZOOM)
    val relative = centroid - Offset(viewport.width / 2f, viewport.height / 2f)
    val desired = relative - (relative - pan) * (nextZoom / zoom) + movement
    val fit = minOf(viewport.width.toFloat() / image.width, viewport.height.toFloat() / image.height)
    val maxX = ((image.width * fit * nextZoom - viewport.width) / 2f).coerceAtLeast(0f)
    val maxY = ((image.height * fit * nextZoom - viewport.height) / 2f).coerceAtLeast(0f)
    return PreviewTransform(
        nextZoom,
        Offset(
            if (maxX == 0f) 0f else desired.x.coerceIn(-maxX, maxX),
            if (maxY == 0f) 0f else desired.y.coerceIn(-maxY, maxY),
        ),
    )
}

/** 表示領域変更でも画像を再生成せず、ズーム率と可能な限り画像上の中心位置を維持する。 */
internal fun PreviewTransform.resize(oldViewport: IntSize, newViewport: IntSize, image: IntSize): PreviewTransform {
    if (newViewport.width <= 0 || newViewport.height <= 0 || image.width <= 0 || image.height <= 0) return this
    fun fit(viewport: IntSize) = minOf(viewport.width.toFloat() / image.width, viewport.height.toFloat() / image.height)
    val oldFit = fit(oldViewport)
    val scaled = if (oldFit > 0f) copy(pan = pan * (fit(newViewport) / oldFit)) else this
    return scaled.adjust(newViewport, image, Offset.Zero, 1f, Offset.Zero)
}

/** Convert a viewport tap to a normalized point of the actual rendered bitmap. */
internal fun PreviewTransform.imagePoint(viewport: IntSize, image: IntSize, tap: Offset): Offset? {
    if (viewport.width <= 0 || viewport.height <= 0 || image.width <= 0 || image.height <= 0) return null
    val fit = minOf(viewport.width.toFloat() / image.width, viewport.height.toFloat() / image.height)
    val center = Offset(viewport.width / 2f, viewport.height / 2f)
    val untransformed = center + (tap - center - pan) / zoom
    val fitted = IntSize((image.width * fit).roundToInt(), (image.height * fit).roundToInt())
    val origin = Alignment.Center.align(fitted, viewport, LayoutDirection.Ltr)
    val point = Offset(
        (untransformed.x - origin.x) / (image.width * fit),
        (untransformed.y - origin.y) / (image.height * fit),
    )
    return point.takeIf { it.x >= 0f && it.x < 1f && it.y >= 0f && it.y < 1f }
}

@Composable
internal fun PreviewViewport(image: ImageBitmap, onImageTap: (Offset) -> Unit) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var transform by remember(image) { mutableStateOf(PreviewTransform()) }
    val sourceSize = IntSize(image.width, image.height)
    val currentTap by rememberUpdatedState(onImageTap)
    fun tapImage(position: Offset) {
        transform.imagePoint(viewport, sourceSize, position)?.let(currentTap)
    }
    val dispatcher = remember { NestedScrollDispatcher() }
    val connection = remember { object : NestedScrollConnection {} }

    // 画像自身が移動できる量を先に消費し、残りだけを親のスクロールへ渡す。
    fun panImage(movement: Offset) {
        val previous = transform
        transform = previous.adjust(viewport, sourceSize, Offset.Zero, 1f, movement)
        val consumed = transform.pan - previous.pan
        dispatcher.dispatchPostScroll(consumed, movement - consumed, NestedScrollSource.UserInput)
    }

    val imageLabel = stringResource(Res.string.preview)
    fun zoomBy(factor: Float) {
        transform = transform.adjust(
            viewport,
            sourceSize,
            Offset(viewport.width / 2f, viewport.height / 2f),
            factor,
            Offset.Zero,
        )
    }

    val colors = appColors()
    Box(
        Modifier.fillMaxSize().clipToBounds().drawBehind {
            val edge = 12.dp.toPx()
            drawRect(colors.bgPreviewTile1)
            val columns = kotlin.math.ceil(size.width / edge).toInt()
            val rows = kotlin.math.ceil(size.height / edge).toInt()
            for (row in 0 until rows) for (column in 0 until columns) {
                if ((row + column) % 2 == 0) {
                    drawRect(
                        colors.bgPreviewTile2,
                        topLeft = Offset(column * edge, row * edge),
                        size = Size(edge, edge),
                    )
                }
            }
        }.onSizeChanged {
            transform = transform.resize(viewport, it, sourceSize)
            viewport = it
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxSize()
                .nestedScroll(connection, dispatcher)
                .pointerInput(image, viewport, dispatcher) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val tapAllowed = !down.isConsumed
                        if (down.type == PointerType.Mouse) {
                            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                            val started = awaitTouchSlopOrCancellation(down.id) { change, beyond ->
                                panImage(beyond)
                                change.consume()
                            }
                            if (started != null) {
                                drag(started.id) { change ->
                                    panImage(change.positionChange())
                                    change.consume()
                                }
                            } else if (tapAllowed && currentEvent.changes.singleOrNull()?.changedToUp() == true) {
                                tapImage(currentEvent.changes.single().position)
                            }
                            return@awaitEachGesture
                        }
                        var pastSlop = false
                        var hadMultiple = false
                        var accumulatedPan = Offset.Zero
                        var accumulatedZoom = 1f
                        // 複数指の操作はプレビュー内で完結させる。単指ではパンの残量を伝達する。
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) break
                            val multiple = event.changes.count { it.pressed } > 1
                            hadMultiple = hadMultiple || multiple
                            val movement = event.calculatePan()
                            val zoom = event.calculateZoom()
                            if (!pastSlop) {
                                accumulatedPan += movement
                                accumulatedZoom *= zoom
                                val zoomMotion = kotlin.math.abs(1f - accumulatedZoom) *
                                    event.calculateCentroidSize(useCurrent = false)
                                pastSlop =
                                    accumulatedPan.getDistance() > viewConfiguration.touchSlop ||
                                    zoomMotion > viewConfiguration.touchSlop
                            }
                            if (pastSlop) {
                                if (multiple) {
                                    transform = transform.adjust(
                                        viewport,
                                        sourceSize,
                                        event.calculateCentroid(useCurrent = false),
                                        zoom,
                                        movement,
                                    )
                                } else {
                                    panImage(movement)
                                }
                            }
                            if (pastSlop || multiple) event.changes.forEach { if (it.positionChanged()) it.consume() }
                            if (tapAllowed && !pastSlop && !hadMultiple &&
                                event.changes.singleOrNull()?.changedToUp() == true
                            ) {
                                tapImage(event.changes.single().position)
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                image,
                contentDescription = imageLabel,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = transform.zoom
                    scaleY = transform.zoom
                    translationX = transform.pan.x
                    translationY = transform.pan.y
                },
                contentScale = ContentScale.Fit,
            )
        }
        PreviewZoomControls(
            zoom = transform.zoom,
            onZoom = ::zoomBy,
            onReset = { transform = PreviewTransform() },
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
        )
    }
}

/** Floating controls do not participate in the preview gesture handling. */
@Composable
private fun PreviewZoomControls(
    zoom: Float,
    onZoom: (Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier,
) {
    val zoomIn = stringResource(Res.string.preview_zoom_in)
    val zoomOut = stringResource(Res.string.preview_zoom_out)
    val reset = stringResource(Res.string.preview_reset_zoom)
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = appColors().bgMain.copy(alpha = .92f),
    ) {
        Row {
            IconButton(
                onClick = onReset,
                enabled = zoom > 1f,
                modifier = Modifier.semantics { contentDescription = reset },
            ) {
                Icon(CropFreeIcon, contentDescription = null)
            }
            IconButton(
                onClick = { onZoom(1f / PREVIEW_ZOOM_STEP) },
                enabled = zoom > 1f,
                modifier = Modifier.semantics { contentDescription = zoomOut },
            ) { Icon(RemoveIcon, contentDescription = null) }
            IconButton(
                onClick = { onZoom(PREVIEW_ZOOM_STEP) },
                enabled = zoom < MAX_PREVIEW_ZOOM,
                modifier = Modifier.semantics { contentDescription = zoomIn },
            ) { Icon(AddIcon, contentDescription = null) }
        }
    }
}
