package com.music.bitchord.playback

/** A slow but advancing buffer is healthy. A lookup can include a slower fallback. */
internal class BufferProgress(now: Long, position: Long, buffered: Long) {
    private var since = now
    private var lastPosition = position
    private var highWater = buffered

    fun stalled(now: Long, position: Long, buffered: Long, resolving: Boolean, offline: Boolean): Boolean {
        if (offline || position != lastPosition || buffered > highWater) {
            since = now
            lastPosition = position
            highWater = buffered
        }
        return now - since >= (if (resolving) 125_000L else 45_000L)
    }
}
