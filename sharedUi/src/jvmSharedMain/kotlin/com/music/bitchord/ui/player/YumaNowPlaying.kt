/*
 * YumaPlayer (2026) | Original work by MuwMix / GPL-3.0 License
 * Freedom Music adaptation of PlayerTransportControls, PlayerGradientBackdrop
 * and QueueItem from rineostorein-max/YumaPlayer at b86b686c9a50.
 */
package com.music.bitchord.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.Song
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun YumaBackdrop(palette: MeshPalette, panel: Boolean, video: Boolean, glowEnabled: Boolean, immersive: Boolean, glass: Boolean) {
    val seed = palette.colors.firstOrNull() ?: Color(0xFF464451)
    val bg by animateColorAsState(lerp(seed, Color(0xFF101016), 0.37f), tween(620), label = "albumTone")
    val glow by animateColorAsState(palette.colors.getOrNull(1) ?: seed, tween(620), label = "coverGlow")
    val breath = if (glowEnabled && immersive && !video && !panel) {
        rememberInfiniteTransition(label = "Live background").animateFloat(
            initialValue = 0.58f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(6200), RepeatMode.Reverse), label = "Artwork light")
    } else null
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val charcoal = lerp(Color(0xFF080808), bg, 0.05f)
        val mid = lerp(bg, Color(0xFF101010), 0.50f)
        val deep = lerp(bg, Color(0xFF060606), 0.90f)
        val shade = Brush.verticalGradient(
            0f to bg.copy(alpha = if (video) 0.12f else 0.58f),
            0.35f to bg.copy(alpha = if (video) 0f else 0.24f),
            0.7f to mid.copy(alpha = 0.78f),
            1f to deep.copy(alpha = 0.98f))
        val aura = Brush.radialGradient(
            colors = listOf(glow.copy(alpha = 0.42f), Color.Transparent),
            center = Offset(size.width * 0.46f, size.height * 0.31f),
            radius = size.width.coerceAtLeast(1f) * 0.74f)
        onDrawBehind {
            if (immersive && glass) {
                drawRect(Color.Black.copy(alpha = if (video) 0.08f else 0.35f))
                drawRect(shade, alpha = 0.32f)
            } else drawRect(shade)
            if (!video && !panel && glowEnabled) drawRect(aura, alpha = breath?.value ?: 1f)
            if (panel) drawRect(charcoal.copy(alpha = 0.44f))
        }
    })
}

@Composable
private fun YumaKey(icon: ImageVector, label: String, enabled: Boolean, active: Boolean?,
                    modifier: Modifier, onClick: () -> Unit) {
    val feedback = rememberHaptics()
    Box(modifier.clip(CircleShape)
        .semantics { if (active != null) selected = active }
        .clickable(enabled = enabled) { feedback.play(Haptic.Tap); onClick() },
        contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = Color.White.copy(
            alpha = when { !enabled -> 0.26f; active == false -> 0.65f; else -> 1f }),
            modifier = Modifier.size(if (active == null) 42.dp else 25.dp))
        if (active == true) Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
            .size(4.dp).background(Color.White, CircleShape))
    }
}

@Composable
internal fun YumaTransport(
    isPlaying: Boolean, isLoading: Boolean, previousEnabled: Boolean, nextEnabled: Boolean,
    onPrevious: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit,
    shuffleEnabled: Boolean, repeatMode: Int, onToggleShuffle: () -> Unit, onCycleRepeat: () -> Unit,
    locked: Boolean, palette: MeshPalette, compact: Boolean = false, lyrics: Boolean = false, glass: Boolean = true,
) {
    val accent by animateColorAsState(lerp(palette.colors.firstOrNull() ?: Color.White, Color.White, 0.76f),
        tween(500), label = "transportAccent")
    val feedback = rememberHaptics()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxWidth().height(if (compact) 76.dp else 92.dp), contentAlignment = Alignment.Center) {
            Row(Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                if (!lyrics) YumaKey(BitChordIcons.QueueShuffle, stringResource(Res.string.queue_shuffle), !locked,
                    shuffleEnabled, Modifier.size(46.dp), onToggleShuffle)
                Spacer(Modifier.width(6.dp))
                Row(Modifier.weight(1f).height(if (compact) 68.dp else 84.dp)
                    .clip(CircleShape).background(if (glass) Color.White.copy(alpha = 0.13f) else Color(0xFF29292E))
                    .border(0.5.dp, Brush.verticalGradient(listOf(accent.copy(alpha = 0.34f),
                        accent.copy(alpha = 0.10f))), CircleShape).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    YumaKey(Icons.Rounded.SkipPrevious, stringResource(Res.string.widget_previous), previousEnabled,
                        null, Modifier.weight(1f).height(56.dp), onPrevious)
                    Box(Modifier.weight(1.22f), contentAlignment = Alignment.Center) {
                        Box(Modifier.sizeIn(maxWidth = 68.dp, maxHeight = if (compact) 56.dp else 68.dp)
                            .aspectRatio(1f).clip(CircleShape).background(if (glass) Color.White else accent)
                            .clickable(enabled = !isLoading && !locked) {
                                feedback.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                                onPlayPause()
                            }, contentAlignment = Alignment.Center) {
                            if (isLoading) CircularProgressIndicator(Modifier.size(30.dp),
                                color = Color(0xFF121212), strokeWidth = 3.dp)
                            else Crossfade(targetState = isPlaying, animationSpec = tween(160), label = "Playback") { playing ->
                                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                                modifier = Modifier.size(46.dp), tint = Color(0xFF121212))
                            }
                        }
                    }
                    YumaKey(Icons.Rounded.SkipNext, stringResource(Res.string.widget_next), nextEnabled,
                        null, Modifier.weight(1f).height(56.dp), onNext)
                }
                Spacer(Modifier.width(6.dp))
                if (!lyrics) YumaKey(if (repeatMode == RepeatModes.ONE) BitChordIcons.QueueRepeatOne else BitChordIcons.QueueRepeat,
                    stringResource(when (repeatMode) {
                        RepeatModes.ONE -> Res.string.repeat_one
                        RepeatModes.ALL -> Res.string.repeat_all
                        else -> Res.string.repeat_off
                    }), !locked, repeatMode != RepeatModes.OFF, Modifier.size(46.dp), onCycleRepeat)
            }
        }
    }
}

@Composable
internal fun YumaCurrentTrack(song: Song, menu: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(shape)
        .background(Color.White.copy(alpha = 0.11f))
        .border(0.5.dp, Color.White.copy(alpha = 0.18f), shape)
        .semantics { selected = true }.clickable(onClick = menu).padding(9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(10.dp))) {
            AsyncImage(model = rememberRemoteArtworkUrl(song), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("•••", color = Color.White, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
internal fun YumaToolbar(song: Song, panel: Boolean, lyrics: Boolean, glass: Boolean, showStatus: Boolean,
    dismiss: () -> Unit, menu: () -> Unit, origin: () -> Unit) {
    val shape = RoundedCornerShape(32.dp)
    val shade = if (!glass) Color(0xFF212123) else Color.Black.copy(alpha = if (panel) 0.84f else 0.18f)
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(54.dp)
        .then(if (panel) Modifier.clip(shape).background(shade)
            .border(0.6.dp, Color.White.copy(alpha = 0.15f), shape) else Modifier),
        verticalAlignment = Alignment.CenterVertically) {
        val key = Modifier.size(44.dp).clip(CircleShape)
            .background(if (panel) Color.Transparent else shade)
        Box(key.clickable(onClick = dismiss), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.KeyboardArrowDown, "Collapse", tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp).clickable(onClick = origin),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (lyrics) "Lyrics" else if (panel) "Up Next" else "Now Playing", color = Color.White, fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showStatus && !panel) Text(song.albumName?.takeIf { it.isNotBlank() } ?: "Music ♫",
                color = Color.White.copy(alpha = 0.82f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(key.clickable(onClick = menu), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MoreVert, stringResource(Res.string.more), tint = Color.White)
        }
    }
}

@Composable
internal fun YumaVideoAction(video: Boolean, missing: Boolean, loading: Boolean, request: () -> Unit) {
    val label = when {
        missing -> "No Video ×"
        video -> "Cancel Video"
        else -> "Video On"
    }
    Box(Modifier.widthIn(min = if (video) 98.dp else 66.dp, max = 116.dp)
        .heightIn(min = 44.dp).clip(CircleShape)
        .clickable(enabled = video || missing || !loading, role = androidx.compose.ui.semantics.Role.Button, onClick = request)
        .padding(vertical = 4.dp).background(if (missing) Color(0xCC373737) else Color.Black.copy(alpha = 0.32f), CircleShape)
        .glassRim(CircleShape).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        if (loading && !missing && !video) CircularProgressIndicator(modifier = Modifier.size(18.dp),
            color = Color.White, strokeWidth = 2.dp)
        else Text(label, color = if (missing) Color(0xFFB5B5B5) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
