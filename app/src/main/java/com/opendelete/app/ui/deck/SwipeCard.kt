package com.opendelete.app.ui.deck

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.opendelete.app.domain.model.MediaItem
import com.opendelete.app.ui.Format
import com.opendelete.app.ui.ImageRequests
import com.opendelete.app.ui.theme.OdColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

// Parâmetros de gesto (CLAUDE.md seção 6)
private const val SWIPE_THRESHOLD_FRACTION = 0.22f
private const val FLING_VELOCITY_DP = 1200f
private const val EXIT_MS = 110
private const val RETURN_MS = 90
private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val DOUBLE_TAP_MS = 300L
private const val HD_ZOOM_THRESHOLD = 1.5f
private const val MAX_ROTATION_DEG = 8f
private const val MAX_OVERLAY_ALPHA = 0.35f

/**
 * Card com swipe horizontal e pinch-to-zoom num único detector de gestos.
 * O deslocamento é lido só dentro de graphicsLayer/draw: nenhuma recomposição por quadro.
 * [onSwiped] recebe true para Manter (direita) e false para Apagar (esquerda).
 */
@Composable
fun SwipeCard(
    item: MediaItem,
    decodeWidth: Int,
    decodeHeight: Int,
    onSwiped: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    val currentOnSwiped by rememberUpdatedState(onSwiped)

    val offsetX = remember { Animatable(0f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var exiting by remember { mutableStateOf(false) }
    val flingPx = with(density) { FLING_VELOCITY_DP.dp.toPx() }

    val baseRequest = remember(item.id, decodeWidth, decodeHeight) {
        ImageRequests.deck(context, item.id, item.mimeType, decodeWidth, decodeHeight)
    }
    val hdRequest = remember(item.id, decodeWidth, decodeHeight) {
        ImageRequests.zoom(context, item.id, item.mimeType, decodeWidth, decodeHeight)
    }
    val zoomed = scale > HD_ZOOM_THRESHOLD

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (exiting) return@awaitEachGesture
                    val width = size.width.toFloat()
                    val threshold = width * SWIPE_THRESHOLD_FRACTION
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var dragX = 0f
                    var totalMove = 0f
                    var multiTouch = false
                    var beyond = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed == 0) break
                        if (pressed >= 2 || scale > 1.01f) {
                            // Zoom / pan: o swipe lateral fica desativado.
                            if (pressed >= 2) multiTouch = true
                            val zoom = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                            scale = newScale
                            pan = clampPan(pan + panChange, newScale, size)
                            totalMove += panChange.getDistance() + abs(zoom - 1f) * 100f
                            if (dragX != 0f) {
                                dragX = 0f
                                scope.launch { offsetX.snapTo(0f) }
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (!multiTouch) {
                            val change = event.changes.first { it.pressed }
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val delta = change.positionChange()
                            totalMove += delta.getDistance()
                            if (totalMove > touchSlop) {
                                dragX += delta.x
                                val target = dragX
                                scope.launch { offsetX.snapTo(target) }
                                change.consume()
                                val nowBeyond = abs(dragX) >= threshold
                                if (nowBeyond != beyond) {
                                    beyond = nowBeyond
                                    if (nowBeyond) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }
                        }
                    }

                    // 1) Toque simples / duplo toque (alterna zoom)
                    if (totalMove <= touchSlop && !multiTouch) {
                        if (down.uptimeMillis - lastTapAt < DOUBLE_TAP_MS) {
                            scale = if (scale > 1.01f) 1f else DOUBLE_TAP_ZOOM
                            pan = Offset.Zero
                            lastTapAt = 0L
                        } else {
                            lastTapAt = down.uptimeMillis
                        }
                        return@awaitEachGesture
                    }
                    // 2) Fim de zoom/pan
                    if (multiTouch || scale > 1.01f) {
                        if (scale < 1.05f) {
                            scale = 1f
                            pan = Offset.Zero
                        }
                        return@awaitEachGesture
                    }
                    // 3) Fim de swipe
                    val velocityX = tracker.calculateVelocity().x
                    val fling = abs(velocityX) > flingPx && sign(velocityX) == sign(dragX)
                    if (abs(dragX) >= threshold || fling) {
                        exiting = true
                        val toRight = dragX > 0f
                        scope.launch {
                            offsetX.animateTo(
                                targetValue = if (toRight) width * 1.3f else -width * 1.3f,
                                animationSpec = tween(EXIT_MS, easing = LinearEasing)
                            )
                            currentOnSwiped(toRight)
                        }
                    } else {
                        scope.launch { offsetX.animateTo(0f, tween(RETURN_MS)) }
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = offsetX.value + pan.x
                    translationY = pan.y
                    rotationZ = if (size.width > 0f) offsetX.value / size.width * MAX_ROTATION_DEG else 0f
                    scaleX = scale
                    scaleY = scale
                }
                .drawWithContent {
                    drawContent()
                    val w = size.width
                    if (w > 0f) {
                        val x = offsetX.value
                        val progress = (abs(x) / (w * SWIPE_THRESHOLD_FRACTION)).coerceIn(0f, 1f)
                        if (progress > 0f) {
                            val color = if (x < 0f) OdColors.Delete else OdColors.Keep
                            drawRect(color.copy(alpha = progress * MAX_OVERLAY_ALPHA))
                        }
                    }
                }
        ) {
            AsyncImage(
                model = baseRequest,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            if (zoomed) {
                // Camada de maior resolução só enquanto há zoom (inspeção de nitidez).
                AsyncImage(
                    model = hdRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        if (item.isVideo) {
            VideoBadge(item, Modifier.align(Alignment.TopStart).padding(12.dp))
        }
    }
}

/** Próximo item, estático por baixo do card atual (já decodificado pelo pre-fetch). */
@Composable
fun StaticCard(item: MediaItem, decodeWidth: Int, decodeHeight: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val request = remember(item.id, decodeWidth, decodeHeight) {
        ImageRequests.deck(context, item.id, item.mimeType, decodeWidth, decodeHeight)
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.fillMaxSize()
    )
}

@Composable
private fun VideoBadge(item: MediaItem, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xB3000000))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = "Vídeo", tint = Color.White, modifier = Modifier.size(16.dp))
        Text(Format.duration(item.durationMs), color = Color.White, fontSize = 12.sp)
    }
}

private fun clampPan(p: Offset, scale: Float, size: IntSize): Offset {
    val maxX = (scale - 1f) * size.width / 2f
    val maxY = (scale - 1f) * size.height / 2f
    return Offset(p.x.coerceIn(-maxX, maxX), p.y.coerceIn(-maxY, maxY))
}
