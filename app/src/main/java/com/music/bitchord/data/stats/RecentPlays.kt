package com.music.bitchord.data.stats

import android.content.Context
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class RecentPlay(
    val at: Long, val id: String, val title: String, val artist: String,
    val art: String?, val artistId: String?, val albumId: String?, val album: String?,
    val localUri: String? = null, val video: Boolean = false, val duration: String? = null,
) {
    fun song() = Song(id, title, artist, art, durationText = duration, artistId = artistId,
        albumId = albumId, albumName = album, localUri = localUri, isVideo = video)
}

internal object RecentPlays {
    private val state = MutableStateFlow<List<RecentPlay>?>(null)
    private val requested = CompletableDeferred<Unit>()
    private val stream = state.asStateFlow()
    val entries get() = stream.also { requested.complete(Unit) }
    // One ordered writer prevents a queued play from reappearing after Clear All.
    private val edits = Channel<List<RecentPlay>>(Channel.UNLIMITED)

    fun init(context: Context) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            requested.await()
            val prefs = context.getSharedPreferences("freedom_recent", Context.MODE_PRIVATE)
            val saved = prefs.getString("plays", null)
            // An explicit empty array must never trigger another import from Replay.
            var rows: List<RecentPlay> = if (saved == null) {
                runCatching { ListeningStats.legacyRecentPlays() }.getOrDefault(emptyList())
            } else {
                runCatching { Json.decodeFromString<List<RecentPlay>>(saved) }.getOrDefault(emptyList())
            }
            state.value = rows
            for (edit in edits) {
                rows = if (edit.isEmpty()) emptyList() else (edit + rows).take(150)
                prefs.edit().putString("plays", Json.encodeToString(rows)).apply()
                state.value = rows
            }
        }
    }

    fun add(song: Song) {
        if (song.videoId.isBlank()) return
        requested.complete(Unit)
        edits.trySend(listOf(RecentPlay(System.currentTimeMillis(), song.videoId, song.title,
            song.artist, song.thumbnailUrl, song.artistId, song.albumId, song.albumName,
            song.localUri, song.isVideo, song.durationText)))
    }

    fun clear() { edits.trySend(emptyList()) }
}
