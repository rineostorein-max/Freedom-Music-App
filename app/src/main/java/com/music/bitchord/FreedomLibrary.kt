package com.music.bitchord

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.music.bitchord.ui.components.floatingtabbar.*
import com.music.bitchord.ui.components.freedomLens
import com.music.bitchord.ui.components.LocalAppBackdrop
import com.music.bitchord.ui.components.LocalLiquidGlassEnabled
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.liquidGlass
import com.music.bitchord.ui.components.topBarHeight
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.blur
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.OfflinePlaylist
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.model.*
import com.music.bitchord.data.spotify.LocalPlaylist
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.RecentPlays
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.music.bitchord.data.YtMusicRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import com.music.bitchord.download.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val libraryLight: Boolean
    @Composable get() = MaterialTheme.colorScheme.surface.luminance() > 0.5f
private val ice: Color
    @Composable get() = if (libraryLight) Color.Black else Color.White
private val libraryBase: Color
    @Composable get() = if (libraryLight) Color.White else Color.Black

@Composable
internal fun rememberFreedomNetwork(): Boolean {
    val context = LocalContext.current.applicationContext
    val cm = remember(context) { context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }
    fun usable(caps: NetworkCapabilities?) = caps != null &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    fun online() = usable(cm.getNetworkCapabilities(cm.activeNetwork))
    var connected by remember(cm) { mutableStateOf(online()) }
    val scope = rememberCoroutineScope()
    DisposableEffect(cm) {
        val observer = object : ConnectivityManager.NetworkCallback() {
            private var active: Network? = cm.activeNetwork
            override fun onAvailable(network: Network) { active = network }
            override fun onLost(network: Network) {
                if (active == null || active == network) {
                    active = null
                    scope.launch { connected = false }
                }
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (active == network) scope.launch { connected = usable(caps) }
            }
        }
        cm.registerDefaultNetworkCallback(observer)
        onDispose { cm.unregisterNetworkCallback(observer) }
    }
    // Reconcile missed or delayed callbacks while the activity is visible.
    val foreground = com.music.bitchord.ui.rememberIsForeground()
    LaunchedEffect(cm, foreground) {
        if (foreground) {
            while (true) {
                connected = online()
                kotlinx.coroutines.delay(1500L)
            }
        }
    }
    return connected
}

// Publish the songs, filters and ranked suggestions in one snapshot.
internal data class FreedomFeed(
    val state: UiState<List<HomeShelf>>,
    val chips: List<HomeChip> = emptyList(),
    val suggestions: List<ShelfItem> = emptyList(),
    val refreshing: Boolean = false,
)

// Adapted from YumaPlayer's HomeSimilarRecommendationsUseCase. Each source
// is bounded independently so one slow artist cannot discard the other results.
private class DiscoveryCache {
    private val results = android.util.LruCache<String, List<Song>>(24)

    private suspend fun fetch(key: String, load: suspend () -> List<Song>): List<Song> {
        results.get(key)?.let { return it }
        val songs = try {
            withTimeoutOrNull(3500L) { load() }.orEmpty()
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            emptyList()
        }
        if (songs.isNotEmpty()) results.put(key, songs)
        return songs
    }

    fun clear() = results.evictAll()

    suspend fun related(taste: com.music.bitchord.data.stats.ReplaySummary): List<Song> = coroutineScope {
        val tracks = taste.songs.map { it.song }.filter { it.videoId.matches(Regex("[A-Za-z0-9_-]{11}")) }
            .distinctBy { it.videoId }.take(10)
        val artists = (taste.artists.take(10).mapNotNull { it.browseId } + tracks.mapNotNull { it.artistId })
            .filter { it.startsWith("UC") }.distinct().take(3)
        val radios = tracks.take(2).map { song ->
            async {
                fetch("song:" + song.videoId) {
                    YtMusicRepository.radio(song.videoId).getOrNull().orEmpty()
                        .filterNot { it.videoId == song.videoId }.take(8)
                }
            }
        }
        val pages = artists.map { id ->
            async { fetch("artist:" + id) { YtMusicRepository.artistPage(id).getOrNull()?.songs.orEmpty().take(8) } }
        }
        val fallback = if (artists.isEmpty()) taste.artists.take(2).map { artist ->
            async {
                fetch("name:" + artist.title) {
                    YtMusicRepository.searchPage(artist.title, SearchFilter.SONGS, anonymous = false)
                        .getOrNull()?.rows.orEmpty().mapNotNull { row ->
                            when (row) {
                                is SearchResult.TopTrack -> row.song
                                is SearchResult.Track -> row.song
                                else -> null
                            }
                        }.filter { it.artist.contains(artist.title, true) }.take(8)
                }
            }
        } else emptyList()
        val groups = (radios + pages + fallback).map { it.await() }
        (0 until 8).flatMap { n -> groups.mapNotNull { it.getOrNull(n) } }.distinctBy { it.videoId }
    }
}

@Composable
internal fun rememberFreedomFeed(
    feed: UiState<List<HomeShelf>>, chips: List<HomeChip>,
    pending: Boolean, refreshing: Boolean, active: Boolean, hideVideos: Boolean
): FreedomFeed {
    var shown by remember { mutableStateOf(FreedomFeed(UiState.Loading)) }
    val cache = remember { DiscoveryCache() }
    LaunchedEffect(feed, chips, pending, refreshing, active, hideVideos) {
        if (!active) return@LaunchedEffect
        if (refreshing) {
            cache.clear()
            shown = shown.copy(refreshing = true)
            return@LaunchedEffect
        }
        if (pending || feed is UiState.Loading) {
            if (shown.state is UiState.Success) shown = shown.copy(refreshing = true)
            return@LaunchedEffect
        }
        if (feed !is UiState.Success) {
            shown = if (shown.state is UiState.Success) shown.copy(refreshing = false) else FreedomFeed(feed)
            return@LaunchedEffect
        }
        val suggestions = withContext(Dispatchers.Default) {
            try {
                val taste = ListeningStats.discoverySummary()
                if (taste.songs.isEmpty()) emptyList() else {
                    val related = cache.related(taste).filterNot { hideVideos && it.isVideo }
                        .filter { it.videoId.isNotBlank() }
                        .map { ShelfItem(it.title, it.artist, it.thumbnailUrl, it.videoId, null, it.isVideo) }
                    rankHome(feed.data, taste, related)
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                emptyList()
            }
        }
        shown = FreedomFeed(feed, chips, suggestions)
    }
    return shown
}

private fun rankHome(shelves: List<HomeShelf>, taste: com.music.bitchord.data.stats.ReplaySummary,
                     related: List<ShelfItem>): List<ShelfItem> {
            val positions = related.mapIndexed { index, item -> item.videoId to index }.toMap()
            val played = taste.songs.associate { it.song.videoId to
                (it.plays * 3.0 + (it.ms / 60000.0).coerceAtMost(it.plays * 5.0)) }
            val performers = taste.artists.sortedByDescending { it.plays }.take(25)
                .map { it.title.lowercase() }.filter { it.length > 1 }
            val genres = taste.genres.sortedByDescending { it.plays }.take(10)
                .map { it.title.lowercase() }.filter { it.isNotBlank() }
            fun tags(artist: String) = com.music.bitchord.data.stats.ArtistFacts.genresFor(artist).joinToString(" ")
            val categories = listOf("malayalam","tamil","hindi","telugu","kannada","punjabi","k-pop","rap","hip hop","classical","rock","pop","lofi","devotional","romantic","folk","jazz","dance","acoustic","indie","മലയാളം","remix","melody","love","sad","chill","party","workout","sufi","ghazal","instrumental","electronic")
            val bySong = shelves.flatMap { shelf -> shelf.items.mapNotNull { song ->
                song.videoId?.let { it to shelf.title.lowercase() }
            } }.groupBy({ it.first }, { it.second })
            fun categoryText(text: String) = buildString {
                append(text.lowercase())
                if (text.any { it.code in 0x0D00..0x0D7F }) append(" malayalam")
                if (text.any { it.code in 0x0B80..0x0BFF }) append(" tamil")
                if (text.any { it.code in 0x0C00..0x0C7F }) append(" telugu")
                if (text.any { it.code in 0x0C80..0x0CFF }) append(" kannada")
            }
            val labels = taste.songs.map { entry ->
                val song = entry.song
                categoryText(listOf(song.title, song.albumName.orEmpty(), song.artist, tags(song.artist),
                    bySong[song.videoId].orEmpty().joinToString(" ")).joinToString(" ")) to
                    (played[song.videoId] ?: 0.0)
            }
            val affinity = (categories + genres).distinct().associateWith { tag ->
                labels.sumOf { (label, weight) -> if (label.contains(tag)) weight else 0.0 }
            }.filterValues { it > 0.0 }.entries.sortedByDescending { it.value }.take(5)
            val maximum = affinity.firstOrNull()?.value ?: 1.0
            return (shelves + HomeShelf("Suggestions", related)).flatMap { shelf ->
                val caption = (shelf.title + " " + shelf.subtitle).lowercase()
                val overlap = shelf.items.sumOf { it.videoId?.let { id -> played[id] } ?: 0.0 }
                shelf.items.mapNotNull { item ->
                    val id = item.videoId ?: return@mapNotNull null
                    if (id.isBlank()) return@mapNotNull null
                    val artistName = item.subtitle.substringBefore('•').trim()
                    val label = categoryText(caption + " " + item.title + " " + item.subtitle + " " + tags(artistName))
                    val genre = genres.indexOfFirst { label.contains(it) }
                    val artist = performers.indexOfFirst { item.subtitle.contains(it, true) }
                    val category = affinity.firstOrNull { label.contains(it.key) }
                    val relevance = positions[id]?.let { 95.0 - it * 1.25 } ?: 0.0
                    val score = relevance + (category?.let { 150.0 * it.value / maximum } ?: 0.0) +
                        overlap.coerceAtMost(15.0) + (if (genre >= 0) 42 - genre * 3 else 0) +
                        (if (artist >= 0) 34 - artist else 0) + (played[id] ?: 0.0).coerceAtMost(18.0)
                    if (score <= 0) null else item to (score * if (id in played) 0.85 else 1.0)
                }
            }.sortedByDescending { it.second }.distinctBy { it.first.videoId }.take(32).map { it.first }
}

internal fun isFreedomLiked(song: Song, lists: List<LocalPlaylist>, offline: List<OfflinePlaylist>): Boolean =
    lists.firstOrNull { it.id == LocalPlaylistStore.LIKES }?.songs?.any { it.videoId == song.videoId } == true ||
        offline.firstOrNull { it.isLiked }?.songs?.any { it.videoId == song.videoId || (it.localUri != null && it.localUri == song.localUri) } == true

internal fun toggleFreedomLike(song: Song) {
    val file = OfflinePlaylists.playlists.value.firstOrNull { it.isLiked }?.songs?.firstOrNull {
        it.videoId == song.videoId || (it.localUri != null && it.localUri == song.localUri)
    }
    val saved = LocalPlaylistStore.playlists.value.any { p -> p.id == LocalPlaylistStore.LIKES && p.songs.any { it.videoId == song.videoId } }
    if (file != null) OfflinePlaylists.toggleLike(file)
    if (saved || (file == null && song.localUri == null)) LocalPlaylistStore.toggleFavourite(song)
    else if (file == null) OfflinePlaylists.toggleLike(song)
}

private data class LibraryRow(val id: String, val title: String, val first: String?, val size: Int)
@Composable
private fun userLists(includeFiles: Boolean = true): List<LibraryRow> {
    val local by LocalPlaylistStore.playlists.collectAsState()
    val offline by OfflinePlaylists.playlists.collectAsState()
    return local.filterNot { it.id == LocalPlaylistStore.LIKES }.map {
        LibraryRow(it.browseId, it.title, it.songs.firstOrNull()?.thumbnailUrl, it.songs.size)
    } + offline.filter { includeFiles && !it.isLiked }.map {
        LibraryRow(it.browseId, it.title, it.songs.firstOrNull()?.thumbnailUrl, it.songs.size)
    }
}

private val playlistBlue: Color
    @Composable get() = if (libraryLight) Color(0xFF084EA5) else Color(0xFF87BBFF)

@Composable
private fun PlaylistGlassCard(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = close) {
        // A dialog owns a separate window. Give its lens a local backdrop.
        val backdrop = rememberLayerBackdrop()
        val shape = RoundedCornerShape(30.dp)
        Box(Modifier.fillMaxWidth().clip(shape)) {
            Box(Modifier.matchParentSize().layerBackdrop(backdrop).background(libraryWash()))
            CompositionLocalProvider(LocalAppBackdrop provides backdrop, LocalContentColor provides ice) {
                Column(Modifier.fillMaxWidth().libraryGlass(30, bright = true)
                    .padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(title, color = ice, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp))
                    body()
                }
            }
        }
    }
}

@Composable
private fun CreateAction(enabled: Boolean = true, create: () -> Unit) {
    TextButton(onClick = create, enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = playlistBlue,
            disabledContentColor = playlistBlue.copy(alpha = 0.65f))) {
        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Text("Create playlist", fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun FreedomPlaylistPicker(song: Song, close: () -> Unit) {
    val lists = userLists(song.localUri != null)
    var create by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    fun added(name: String) {
        Toast.makeText(ctx, "Saved to " + name, Toast.LENGTH_SHORT).show()
        close()
    }
    if (create) {
        PlaylistEditor(null, null, { create = false }) { name, _ ->
            LocalPlaylistStore.savePlaylist(name, listOf(song))
            added(name)
        }
    } else PlaylistGlassCard("Add to Playlist", close) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            CreateAction { create = true }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 400.dp)) {
            if (lists.isEmpty()) item {
                Text("No playlists yet", color = ice.copy(alpha = 0.7f), modifier = Modifier.padding(14.dp))
            }
            items(lists, key = { it.id }) { list ->
                val outline = RoundedCornerShape(16.dp)
                Text(list.title, color = ice, fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        .clip(outline).background(ice.copy(alpha = 0.08f))
                        .border(1.dp, ice.copy(alpha = 0.38f), outline)
                        .clickable {
                            if (OfflinePlaylists.isOfflinePlaylist(list.id))
                                OfflinePlaylists.add(listOf(list.id.removePrefix(OfflinePlaylists.PREFIX)), listOf(song))
                            else LocalPlaylistStore.addSong(list.id, song)
                            added(list.title)
                        }.padding(horizontal = 16.dp, vertical = 15.dp))
            }
        }
        TextButton(onClick = close, modifier = Modifier.align(Alignment.End)) { Text("Cancel", color = ice) }
    }
}

@Composable
private fun PlaylistEditor(row: LibraryRow?, initial: String?, cancel: () -> Unit, save: (String, String?) -> Unit) {
    val ctx = LocalContext.current
    var name by rememberSaveable { mutableStateOf(row?.title.orEmpty()) }
    var image by rememberSaveable { mutableStateOf(initial) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            image = uri.toString()
        }.onFailure { Toast.makeText(ctx, "Choose a local image", Toast.LENGTH_SHORT).show() }
    }
    if (row == null) {
        PlaylistGlassCard("Create playlist", cancel) {
            OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                shape = RoundedCornerShape(16.dp),
                textStyle = LocalTextStyle.current.copy(color = ice),
                label = { Text("Playlist name", color = ice.copy(alpha = 0.8f)) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = cancel) { Text("Cancel", color = ice) }
                CreateAction(name.isNotBlank()) { save(name.trim(), null) }
            }
        }
        return
    }
    PlaylistGlassCard("Edit Playlist", cancel) {
        OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            shape = RoundedCornerShape(16.dp),
            textStyle = LocalTextStyle.current.copy(color = ice),
            label = { Text("Playlist name", color = ice.copy(alpha = 0.8f)) })
        Row(verticalAlignment = Alignment.CenterVertically) {
            LibraryArt(image ?: row.first)
            TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text("Change thumbnail", color = ice) }
        }
        if (image != null) TextButton(onClick = { image = null }) { Text("Use first song", color = ice) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = cancel) { Text("Cancel", color = ice) }
            TextButton(enabled = name.isNotBlank(), onClick = { save(name.trim(), image) }) {
                Text("Save", color = ice.copy(alpha = if (name.isBlank()) 0.38f else 1f))
            }
        }
    }
}

@Composable
internal fun Modifier.libraryGlass(radius: Int, bright: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    val surface = if (bright && LocalLiquidGlassEnabled.current && isGlassSupported())
        liquidGlass(shape, surfaceTint = if (libraryLight) Color(0xAAFFFFFF) else Color(0x44181818)) else this
    return surface.clip(shape).background(Brush.linearGradient(listOf(
        ice.copy(alpha = if (libraryLight) 0.045f else if (bright) 0.20f else 0.10f),
        ice.copy(alpha = if (bright) 0.09f else 0.04f),
        ice.copy(alpha = 0.025f))))
        .border(1.dp, Brush.linearGradient(listOf(ice.copy(alpha = if (bright) 0.46f else 0.18f),
            ice.copy(alpha = 0.06f), ice.copy(alpha = 0.22f))), shape)
}

@Composable
private fun LibraryArt(url: String?) {
    Box(Modifier.size(54.dp).clip(RoundedCornerShape(17.dp)).background(if (libraryLight) Color(0xFFEDEDED) else Color(0xFF282828)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.QueueMusic, null, tint = ice, modifier = Modifier.size(30.dp))
        if (!url.isNullOrEmpty()) AsyncImage(url, null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun libraryWash() = Brush.linearGradient(listOf(
    if (libraryLight) Color(0xFFF8F8F8) else Color(0xFF101010), libraryBase, libraryBase, libraryBase))

@Composable
private fun Modifier.enterLibraryGlass(): Modifier {
    if (!isGlassSupported() || !LocalLiquidGlassEnabled.current) return this
    val focus = remember { Animatable(6f) }
    LaunchedEffect(focus) { focus.animateTo(0f, tween(240)) }
    return if (focus.value > 0.1f) blur(focus.value.dp) else this
}

@Composable
private fun RowScope.LibraryButton(icon: ImageVector, title: String, action: () -> Unit) {
    val shape = RoundedCornerShape(percent = 50)
    val surface = if (LocalLiquidGlassEnabled.current && isGlassSupported())
        Modifier.freedomLens(shape, neutral = true)
    else Modifier.libraryGlass(32)
    Row(Modifier.weight(1f).heightIn(min = 56.dp).then(surface).clip(shape).clickable(onClick = action)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = ice, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(7.dp))
        Text(title, color = ice, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 2)
    }
}

@Composable
internal fun FreedomLibrary(state: LazyListState, padding: PaddingValues, open: (ShelfItem) -> Unit,
    play: (List<Song>, Int) -> Unit, menu: (Song) -> Unit) {
    val ctx = LocalContext.current
    val art = remember { ctx.getSharedPreferences("freedom_covers", 0) }
    var revision by remember { mutableIntStateOf(0) }
    val lists = userLists()
    var section by rememberSaveable { mutableStateOf("") }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf<LibraryRow?>(null) }
    val close = { section = "" }
    if (section.isNotEmpty()) {
        BackHandler(onBack = close)
        FreedomTracks(section, padding, close, play, menu)
        return
    }
    val libraryBackdrop = rememberLayerBackdrop()
    val headerBackdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(headerBackdrop)) {
            Box(Modifier.matchParentSize().layerBackdrop(libraryBackdrop).background(libraryWash()))
            CompositionLocalProvider(LocalAppBackdrop provides libraryBackdrop) {
                LazyColumn(state = state, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = topBarHeight() + 18.dp,
                        bottom = padding.calculateBottomPadding())) {
                    item {
                        Column(Modifier.padding(horizontal = 14.dp).enterLibraryGlass(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LibraryButton(Icons.Rounded.DownloadForOffline, "Offline songs") { section = "Offline songs" }
                                LibraryButton(Icons.Rounded.Favorite, "Liked songs") { section = "Liked songs" }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LibraryButton(Icons.Rounded.History, "Recently played") { section = "Recently played" }
                                LibraryButton(Icons.Rounded.PlaylistAdd, "Create playlist") { editor = "" }
                            }
                            Row(Modifier.padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.LibraryMusic, null, tint = ice)
                                Text("Library", modifier = Modifier.padding(start = 10.dp), fontSize = 20.sp, color = ice, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    items(lists, key = { it.id }) { row ->
                        var expanded by remember { mutableStateOf(false) }
                        val thumb = remember(row, revision) { art.getString(row.id, null) ?: row.first }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).libraryGlass(18, bright = true)
                            .clickable { open(ShelfItem(row.title, row.size.toString(), thumb, null, row.id)) }
                            .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            LibraryArt(thumb)
                            Text(row.title, color = ice, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                                fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Box {
                                IconButton(onClick = { expanded = true }) { Icon(Icons.Rounded.MoreVert, "Playlist menu", tint = ice) }
                                if (expanded) PlaylistGlassCard(row.title, { expanded = false }) {
                                    TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                                        expanded = false
                                        editor = row.id
                                    }) { Text("Edit Playlist", color = ice) }
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(ice.copy(alpha = 0.12f)))
                                    TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
                                        expanded = false
                                        remove = row
                                    }) { Text("Delete Playlist", color = if (libraryLight) Color(0xFFAD1530) else Color(0xFFFF687B)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        CompositionLocalProvider(LocalAppBackdrop provides headerBackdrop) {
            LibraryHeader("Library")
        }
    }
    editor?.let { id ->
        val row = lists.find { it.id == id }
        PlaylistEditor(row, art.getString(id, null), { editor = null }) { name, image ->
            if (id.isEmpty()) LocalPlaylistStore.savePlaylist(name, emptyList())
            else {
                if (OfflinePlaylists.isOfflinePlaylist(id)) OfflinePlaylists.rename(id, name)
                else LocalPlaylistStore.renamePlaylist(id, name)
                art.edit().putString(id, image).apply()
                revision++
            }
            editor = null
        }
    }
    remove?.let { row ->
        PlaylistGlassCard("Delete Playlist", { remove = null }) {
            Text("Delete “" + row.title + "”?", color = ice, modifier = Modifier.padding(vertical = 12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { remove = null }) { Text("Cancel", color = ice) }
                TextButton(onClick = {
                    if (OfflinePlaylists.isOfflinePlaylist(row.id)) OfflinePlaylists.delete(row.id)
                    else LocalPlaylistStore.deletePlaylist(row.id)
                    art.edit().remove(row.id).apply()
                    remove = null
                }) { Text("Delete", color = if (libraryLight) Color(0xFFAD1530) else Color(0xFFFF687B)) }
            }
        }
    }
}

@Composable
private fun LibraryHeader(title: String, back: (() -> Unit)? = null, inset: Boolean = true) {
    val shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
    val tint = libraryBase
    val surface = if (LocalLiquidGlassEnabled.current && isGlassSupported())
        Modifier.liquidGlass(shape, surfaceTint = tint.copy(alpha = 0.52f))
    else Modifier.background(tint, shape)
    Box(Modifier.fillMaxWidth().height(if (inset) topBarHeight() else 52.dp)
        .enterLibraryGlass().then(surface), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
            if (back != null) IconButton(onClick = back, modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp)) {
                Icon(Icons.Rounded.ArrowBack, "Back", tint = ice)
            }
            Text(title, color = ice, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = if (back == null) 8.dp else 48.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun FreedomTracks(section: String, padding: PaddingValues, back: (() -> Unit)?,
    play: (List<Song>, Int) -> Unit, menu: (Song) -> Unit) {
    val context = LocalContext.current.applicationContext
    val saved by Downloads.saved.collectAsState()
    val lists by LocalPlaylistStore.playlists.collectAsState()
    val device by OfflinePlaylists.playlists.collectAsState()
    val history = section == "Recently played"
    val recent = if (history) RecentPlays.entries.collectAsState().value else null
    val downloads by produceState<List<Song>?>(null, saved) {
        value = runCatching { Downloads.getDownloadedSongs(context) }.getOrDefault(emptyList())
    }
    val songs = remember(section, downloads, recent, lists, device) {
        val offline = downloads ?: return@remember null
        val lookup = offline.associateBy { it.videoId }
        when (section) {
            "Offline songs" -> offline
            "Recently played" -> recent?.map { lookup[it.id] ?: it.song() }
            else -> (lists.find { it.id == LocalPlaylistStore.LIKES }?.songs.orEmpty() +
                device.find { it.isLiked }?.songs.orEmpty()).distinctBy { it.videoId }.map { lookup[it.videoId] ?: it }
        }
    }
    val zone = ZoneId.systemDefault()
    val times = remember(recent, zone) {
        recent.orEmpty().map { Instant.ofEpochMilli(it.at).atZone(zone) }
    }
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val timeFormat = remember { android.text.format.DateFormat.getTimeFormat(context) }
    val tracks = songs.orEmpty()
    var removal by remember(section) { mutableStateOf<Song?>(null) }
    val scope = rememberCoroutineScope()
    removal?.let { target ->
        AlertDialog(
            onDismissRequest = { removal = null },
            title = { Text("Remove download?") },
            text = { Text("Permanently delete “" + target.title + "” from this device?") },
            dismissButton = { TextButton(onClick = { removal = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    removal = null
                    scope.launch {
                        val removed = saved[target.videoId] == target.localUri && target.localUri != null &&
                            Downloads.delete(context, target.videoId)
                        if (!removed) Toast.makeText(context, "Could not remove download", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Remove", color = if (libraryLight) Color(0xFFAD1530) else Color(0xFFFF687B)) }
            }
        )
    }
    val reportReady = LocalFreedomReady.current
    LaunchedEffect(back == null, songs != null) {
        if (back == null && songs != null) reportReady()
    }
    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)
        .then(if (back != null) Modifier.background(libraryWash()) else Modifier),
        contentPadding = if (back == null) padding else PaddingValues(
            top = topBarHeight() + 12.dp,
            bottom = padding.calculateBottomPadding())) {
        item {
            if (back == null) Text(section, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = ice,
                modifier = Modifier.padding(14.dp))
            if (history && tracks.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { RecentPlays.clear() }) {
                        Text("Clear All", fontWeight = FontWeight.SemiBold,
                            color = if (libraryLight) Color(0xFFB00020) else Color(0xFFFF687B))
                    }
                }
            }
            if (songs == null) CircularProgressIndicator(Modifier.padding(20.dp))
            else if (tracks.isEmpty()) Text("No songs yet", color = ice.copy(alpha = 0.72f), modifier = Modifier.padding(20.dp))
        }
        itemsIndexed(tracks) { i, song ->
            if (history) {
                val time = times[i]
                if (i == 0 || times[i - 1].toLocalDate() != time.toLocalDate()) {
                    Text(dateFormat.format(time), color = ice, fontWeight = FontWeight.Bold,
                        fontSize = 17.sp, modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 4.dp))
                }
                Text(timeFormat.format(java.util.Date.from(time.toInstant())),
                    color = ice.copy(alpha = 0.76f), fontSize = 13.sp,
                    modifier = Modifier.padding(start = 18.dp, top = 6.dp, bottom = 2.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).libraryGlass(16)
                .clickable { play(tracks, i) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                LibraryArt(song.thumbnailUrl)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(song.title, color = ice, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = ice.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (section == "Offline songs") {
                    var expanded by remember(song.videoId) { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { expanded = true }) {
                            Icon(Icons.Rounded.MoreVert, "Download menu", tint = ice)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(text = { Text("Remove") }, onClick = {
                                expanded = false
                                removal = song
                            })
                        }
                    }
                } else IconButton(onClick = { menu(song) }) { Icon(Icons.Rounded.MoreVert, "Song menu", tint = ice) }
            }
        }
    }
    if (back != null) CompositionLocalProvider(LocalAppBackdrop provides backdrop) {
        LibraryHeader(section, back)
    }
    }
}

@Composable
internal fun FreedomSearchSources(labels: List<String>, selected: Int, choose: (Int) -> Unit) {
    val shape = RoundedCornerShape(50)
    val backdrop = rememberLayerBackdrop()
    val reduced by com.music.bitchord.data.settings.AppSettings.reduceAnimation.collectAsState()
    val reduceBlur by com.music.bitchord.data.settings.AppSettings.reduceDynamicBlur.collectAsState()
    val glass = LocalLiquidGlassEnabled.current && isGlassSupported() && !reduceBlur
    val barGlass = rememberLayerBackdrop()
    val tabRow = rememberLayerBackdrop()
    val scope = rememberCoroutineScope()
    val pill = remember { GlassPillMotion(scope, selected) }
    pill.reduceMotion = reduced
    LaunchedEffect(selected) { pill.animateTo(selected) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentChoice by rememberUpdatedState(choose)
    val currentIndex by rememberUpdatedState(selected)
    val tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    Box(Modifier.fillMaxWidth().height(46.dp)) {
        // Separate captures keep the moving lens out of its own input.
        Box(Modifier.matchParentSize().clip(shape).layerBackdrop(backdrop)
            .background(MaterialTheme.colorScheme.background))
        CompositionLocalProvider(LocalAppBackdrop provides backdrop) {
            Box(Modifier.matchParentSize().layerBackdrop(barGlass).freedomLens(shape, neutral = true))
            BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {
                val step = constraints.maxWidth.toFloat() / labels.size
                val height = constraints.maxHeight.toFloat()
                pill.stepDp = maxWidth.value / labels.size
                val rest = Size(step, height)
                val lifted = Size(step * 1.09f, height * 1.28f)
                val lens = Modifier.matchParentSize().pillPlacement(
                    center = {
                        val position = if (rtl) labels.lastIndex - pill.position else pill.position
                        Offset(step * (position + 0.5f), height / 2f)
                    },
                    size = { pill.liveSize(rest, lifted) },
                )
                if (!glass || pill.isFlat) FlatSelectionPill(tint, lens)
                Row(Modifier.fillMaxSize().layerBackdrop(tabRow).pointerInput(labels.size, rtl, step) {
                    var target = currentIndex
                    fun move(x: Float) {
                        val pos = (x / step.coerceAtLeast(1f) - 0.5f).coerceIn(0f, labels.lastIndex.toFloat())
                        val logical = if (rtl) labels.lastIndex - pos else pos
                        target = (logical + 0.5f).toInt()
                        pill.dragTo(logical)
                    }
                    detectDragGesturesAfterLongPress(
                        onDragStart = { pill.startDrag(); move(it.x) },
                        onDrag = { change, _ -> change.consume(); move(change.position.x) },
                        onDragCancel = { pill.release(currentIndex) },
                        onDragEnd = {
                            pill.release(target)
                            if (target != currentIndex) currentChoice(target)
                        },
                    )
                }) {
                    labels.forEachIndexed { i, label ->
                        Box(Modifier.weight(1f).fillMaxHeight().clip(shape)
                            .selectable(selected == i, role = Role.Tab) { choose(i) },
                            contentAlignment = Alignment.Center) {
                            Text(label, color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (glass && !pill.isFlat) GlassSelectionPill(pill, tint, barGlass, tabRow, lens)
            }
        }
    }
}
