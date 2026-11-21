package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.*
import org.jetbrains.compose.resources.stringResource

internal data class PreviewTransform(val zoom: Float = 1f, val pan: Offset = Offset.Zero)

/** Keep the image within the viewport while scaling around the gesture centroid. */
internal fun PreviewTransform.adjust(
    viewport: IntSize, image: IntSize, centroid: Offset, zoomFactor: Float, movement: Offset,
): PreviewTransform {
    if (viewport.width <= 0 || viewport.height <= 0 || image.width <= 0 || image.height <= 0 ||
        !zoomFactor.isFinite() || zoomFactor <= 0f) return this
    val nextZoom = (zoom * zoomFactor).coerceIn(1f, 5f)
    val relative = centroid - Offset(viewport.width / 2f, viewport.height / 2f)
    val desired = relative - (relative - pan) * (nextZoom / zoom) + movement
    val fit = minOf(viewport.width.toFloat() / image.width, viewport.height.toFloat() / image.height)
    val maxX = ((image.width * fit * nextZoom - viewport.width) / 2f).coerceAtLeast(0f)
    val maxY = ((image.height * fit * nextZoom - viewport.height) / 2f).coerceAtLeast(0f)
    return PreviewTransform(nextZoom, Offset(
        if (maxX == 0f) 0f else desired.x.coerceIn(-maxX, maxX),
        if (maxY == 0f) 0f else desired.y.coerceIn(-maxY, maxY),
    ))
}

@Composable
internal fun PreviewViewport(image: ImageBitmap) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var transform by remember(image) { mutableStateOf(PreviewTransform()) }
    val sourceSize = IntSize(image.width, image.height)
    val imageLabel = stringResource(Res.string.preview)
    val zoomIn = stringResource(Res.string.preview_zoom_in)
    val zoomOut = stringResource(Res.string.preview_zoom_out)
    val reset = stringResource(Res.string.preview_reset_zoom)
    fun zoomBy(factor: Float) {
        transform = transform.adjust(viewport, sourceSize, Offset(viewport.width / 2f, viewport.height / 2f), factor, Offset.Zero)
    }
    Box(Modifier.fillMaxSize().clipToBounds().drawBehind {
        val edge = 12.dp.toPx()
        drawRect(Color(0xffeeeeee))
        val columns = kotlin.math.ceil(size.width / edge).toInt()
        val rows = kotlin.math.ceil(size.height / edge).toInt()
        for (row in 0 until rows) for (column in 0 until columns) {
            if ((row + column) % 2 == 0) drawRect(Color(0xffaaaaaa),
                topLeft = Offset(column * edge, row * edge), size = Size(edge, edge))
        }
    }.onSizeChanged { viewport = it }
        .pointerInput(image, viewport) {
            detectTransformGestures { centroid, pan, zoom, _ ->
                transform = transform.adjust(viewport, sourceSize, centroid, zoom, pan)
            }
        }, contentAlignment = Alignment.Center) {
        Image(image, contentDescription = imageLabel, modifier = Modifier.fillMaxSize().graphicsLayer {
            scaleX = transform.zoom; scaleY = transform.zoom
            translationX = transform.pan.x; translationY = transform.pan.y
        }, contentScale = ContentScale.Fit)
        Surface(modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp), shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface.copy(alpha = .92f)) {
            Row {
                IconButton(onClick = { zoomBy(1f / 1.5f) }, enabled = transform.zoom > 1f,
                    modifier = Modifier.semantics { contentDescription = zoomOut }) { Text("−") }
                IconButton(onClick = { transform = PreviewTransform() }, enabled = transform.zoom > 1f,
                    modifier = Modifier.semantics { contentDescription = reset }) { Text(stringResource(Res.string.preview_fit), style = MaterialTheme.typography.labelSmall) }
                IconButton(onClick = { zoomBy(1.5f) }, enabled = transform.zoom < 5f,
                    modifier = Modifier.semantics { contentDescription = zoomIn }) { Text("＋") }
            }
        }
    }
}
