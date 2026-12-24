package com.music.bitchord.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** Scale the picture alone. Controls and gesture feedback stay at screen size. */
internal class VideoZoom {
    private val scale = mutableFloatStateOf(1f)

    fun picture(): Modifier = Modifier.clipToBounds().graphicsLayer {
        scaleX = scale.floatValue
        scaleY = scale.floatValue
    }

    fun input(fitted: Boolean): Modifier = Modifier.pointerInput(this, fitted) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val start = scale.floatValue
            var factor = 1f
            var pinching = false
            val frame = size.width.toFloat() / size.height.coerceAtLeast(1)
            val video = PlayerPlatform.host.musicVideoAspect.value.coerceAtLeast(0.01f)
            val fill = if (fitted) maxOf(frame / video, video / frame).coerceIn(1f, 4f) else 1f
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val count = event.changes.count { it.pressed }
                if (count >= 2) {
                    pinching = true
                    factor *= event.calculateZoom()
                    scale.floatValue = (start * factor).coerceIn(1f, 4f)
                }
                // Consume through the last finger lift so a pinch never becomes a tap.
                if (pinching) event.changes.forEach { it.consume() }
            } while (count > 0)
            if (pinching) {
                scale.floatValue = when {
                    factor > 1.035f -> maxOf(scale.floatValue, fill)
                    factor < 0.965f && scale.floatValue <= fill * 1.05f -> 1f
                    else -> scale.floatValue
                }
            }
        }
    }
}

@Composable
internal fun rememberVideoZoom(id: String): VideoZoom = remember(id) { VideoZoom() }

internal fun Modifier.inlineVideoZoom(id: String, fitted: Boolean): Modifier = composed {
    val zoom = rememberVideoZoom(id)
    this.then(zoom.input(fitted)).then(zoom.picture())
}
