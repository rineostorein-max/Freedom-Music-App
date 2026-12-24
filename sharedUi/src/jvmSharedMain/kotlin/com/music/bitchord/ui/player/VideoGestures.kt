package com.music.bitchord.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Two taps start seeking. Each further tap on that side adds another ten seconds. */
internal fun Modifier.videoGestures(videoId: String, single: (() -> Unit)? = null): Modifier =
    pointerInput(videoId) {
        coroutineScope {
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
                    val restore = PlayerPlatform.host.holdVideoSpeed()
                    try {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        restore()
                    }
                } else {
                    up.consume()
                    lastSide = side
                    lastUp = up.uptimeMillis
                    seeking = repeat
                    if (repeat) {
                        PlayerPlatform.host.skipVideo(side * 10_000L)
                    } else if (single != null) {
                        pending = launch {
                            delay(interval)
                            single()
                        }
                    }
                }
            }
        }
    }
