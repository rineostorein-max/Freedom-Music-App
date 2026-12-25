/*
 * Player options adapted from YumaPlayer (MuwMix, GPL-3.0), b86b686c9a50
 * SettingsMenuContent, FullPlayerOptionsMenu and CustomizationMenuContent.
 * Uses the host's audio session, local playlists and persisted preferences.
 */
package com.music.bitchord.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.screens.EqualizerScreen
import com.music.bitchord.ui.screens.EqualizerPresetPage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun YumaPlayerSheet(song: Song?, haze: HazeState, dismiss: () -> Unit, body: @Composable (Song) -> Unit) {
    val glass by AppSettings.liquidGlass.collectAsState()
    val reduced by AppSettings.reduceDynamicBlur.collectAsState()
    val close by rememberUpdatedState(dismiss)
    AnimatedVisibility(visible = song != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
        var last by remember { mutableStateOf(song) }
        if (song != null) SideEffect { last = song }
        val item = song ?: last ?: return@AnimatedVisibility
        BackHandler { close() }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.34f))
            .clickable(remember { MutableInteractionSource() }, indication = null) { close() }
            .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.BottomCenter) {
            val shape = RoundedCornerShape(32.dp)
            val frost = if (!glass || reduced) Modifier.background(Color(0xFF202023))
                else Modifier.optimizedHazeEffect(state = haze, style = HazeMaterials.thin(Color(0xFF242329)))
                    .background(Color.Black.copy(alpha = 0.38f))
            Column(Modifier.animateEnterExit(enter = slideInVertically(tween(280)) { it },
                exit = slideOutVertically(tween(180)) { it })
                .widthIn(max = 480.dp).fillMaxWidth().fillMaxHeight(0.84f)
                .clip(shape).then(frost)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.09f), Color.Transparent)))
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = 12.dp)) {
                Box(Modifier.fillMaxWidth().height(36.dp).pointerInput(Unit) {
                    var drag = 0f
                    detectVerticalDragGestures(onDragStart = { drag = 0f },
                        onDragEnd = { if (drag > 36.dp.toPx()) close() }) { change, dy ->
                        change.consume()
                        drag += dy
                    }
                }.clickable { close() }, contentAlignment = Alignment.Center) {
                    Spacer(Modifier.size(42.dp, 4.dp).background(Color.White.copy(alpha = 0.42f), RoundedCornerShape(4.dp)))
                }
                // The player glass stays dark even when the surrounding app is light.
                MaterialTheme(colorScheme = darkColorScheme(
                    background = Color(0xFF202023), surface = Color(0xFF202023),
                    onBackground = Color.White, onSurface = Color.White,
                    primary = Color.White, onPrimary = Color.Black,
                )) {
                    CompositionLocalProvider(LocalContentColor provides Color.White,
                        LocalPlayerGlassMenu provides true) {
                        key(item.videoId) { body(item) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerShortcut(
    label: String, icon: ImageVector, modifier: Modifier = Modifier,
    tint: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit,
) {
    Row(modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.12f))
        .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, lineHeight = 16.sp, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun YumaPlayerOptions(song: Song, pitch: Float, setPitch: (Float) -> Unit,
    sleep: () -> Unit, share: () -> Unit, shortcuts: @Composable () -> Unit) {
    var page by remember(song.videoId) { mutableStateOf("") }
    val speed by AppSettings.playbackSpeed.collectAsState()
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayerShortcut("Share", SfIcons.Share, Modifier.weight(1f), onClick = share)
        PlayerShortcut("Sleep Timer", SfIcons.SleepTimer, Modifier.weight(1f), onClick = sleep)
    }
    shortcuts()
    ActionRow(SfIcons.GraphicEq, "Equalizer", description = "Audio effects and presets") { page = "Equalizer" }
    ActionRow(SfIcons.MusicNote, "Playback Speed", value = "%.2f×".format(speed), description = "Tempo and pitch") { page = "Playback Speed" }
    if (page.isNotEmpty()) {
        val back = { page = if (page == "Presets") "Equalizer" else "" }
        androidx.compose.ui.window.Dialog(onDismissRequest = back,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(modifier = Modifier.padding(14.dp).widthIn(max = 480.dp).fillMaxWidth().heightIn(max = 650.dp),
                shape = RoundedCornerShape(28.dp), color = Color(0xF5202025),
                contentColor = Color.White, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.19f))) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = back) { Icon(SfIcons.ArrowBack, "Back") }
                        Text(page, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    }
                    when (page) {
                        "Equalizer" -> EqualizerScreen(contentPadding = PaddingValues(0.dp), onOpenPresets = { page = "Presets" })
                        "Presets" -> EqualizerPresetPage(onChosen = back, contentPadding = PaddingValues(0.dp))
                        "Playback Speed" -> Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                            Text("Tempo   %.2f×".format(speed))
                            Slider(value = speed.coerceIn(0.5f, 2f), onValueChange = { AppSettings.setPlaybackSpeed(it) },
                                valueRange = 0.5f..2f, steps = 29)
                            Text("Pitch   %.2f×".format(pitch))
                            Slider(value = pitch.coerceIn(0.5f, 2f), onValueChange = setPitch,
                                valueRange = 0.5f..2f, steps = 29)
                            TextButton(onClick = { AppSettings.setPlaybackSpeed(1f); setPitch(1f) }) { Text("Reset") }
                        }
                    }
                }
            }
        }
    }
}
