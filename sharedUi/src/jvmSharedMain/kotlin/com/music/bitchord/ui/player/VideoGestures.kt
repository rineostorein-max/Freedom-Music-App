package com.music.bitchord.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class VideoHint(val text: String, val side: Int)

/** Two taps start seeking. Each further tap on that side adds another ten seconds. */
internal fun Modifier.videoGestures(videoId: String, single: (() -> Unit)? = null): Modifier =
    composed {
        val hint = remember(videoId) { mutableStateOf<VideoHint?>(null) }
        val measurer = rememberTextMeasurer()
        drawWithCache {
            val badge = hint.value
            if (badge == null) {
                onDrawWithContent { drawContent() }
            } else {
                val label = measurer.measure(
                    text = badge.text,
                    style = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                val box = Size(label.size.width + 30.dp.toPx(), label.size.height + 14.dp.toPx())
                val x = size.width * (0.5f + badge.side * 0.25f) - box.width / 2
                val y = if (badge.side == 0) 12.dp.toPx() else (size.height - box.height) / 2
                val origin = Offset(x.coerceIn(0f, (size.width - box.width).coerceAtLeast(0f)), y)
                val radius = CornerRadius(box.height / 2)
                val glass = Brush.verticalGradient(
                    listOf(Color(0xC844444A), Color(0xB0101015)),
                    startY = y, endY = y + box.height,
                )
                onDrawWithContent {
                    drawContent()
                    drawRoundRect(glass, origin, box, radius)
                    drawRoundRect(Color.White.copy(alpha = 0.42f), origin, box, radius,
                        style = Stroke(1.dp.toPx()))
                    drawText(label, topLeft = origin + Offset(15.dp.toPx(), 7.dp.toPx()))
                }
            }
        }.pointerInput(videoId) {
            coroutineScope {
                var hide: Job? = null
                var seconds = 0
                var pending: Job? = null
                var lastSide = 0
                var lastUp = 0L
                var seeking = false
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val side = if (down.position.x < size.width / 2f) -1 else 1
                    val interval = viewConfiguration.doubleTapTimeoutMillis
                    val repeat = side == lastSide && down.uptimeMillis - lastUp <=
                        (if (seeking) 650L else interval)
                    pending?.cancel()
                    lastSide = 0
                    down.consume()
                    var cancelled = false
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        waitForUpOrCancellation().also { cancelled = it == null }
                    }
                    if (cancelled) return@awaitEachGesture
                    if (up == null) {
                        hide?.cancel()
                        hint.value = VideoHint("2×", 0)
                        val restore = PlayerPlatform.host.holdVideoSpeed()
                        try {
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            hint.value = null
                            restore()
                        }
                    } else {
                        up.consume()
                        lastSide = side
                        lastUp = up.uptimeMillis
                        seeking = repeat
                        if (repeat) {
                            PlayerPlatform.host.skipVideo(side * 10_000L)
                            seconds += 10
                            hide?.cancel()
                            val sign = if (side < 0) "−" else "+"
                            hint.value = VideoHint("$sign$seconds s", side)
                            hide = launch {
                                delay(850L)
                                hint.value = null
                            }
                        } else {
                            seconds = 0
                            if (single == null) return@awaitEachGesture
                            pending = launch {
                                delay(interval)
                                single()
                            }
                        }
                    }
                }
            }
        }
    }
