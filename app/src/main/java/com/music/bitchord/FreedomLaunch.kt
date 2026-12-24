package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.LocalLiquidGlassEnabled
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.liquidGlass
import com.music.bitchord.ui.components.topBarHeight
import kotlinx.coroutines.delay

internal val LocalFreedomReady = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun FreedomLaunch(show: Boolean, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(show) }
    var ready by remember { mutableStateOf(!show) }
    val loaded = remember { kotlinx.coroutines.CompletableDeferred<Unit>() }
    val report = remember { { loaded.complete(Unit); Unit } }
    LaunchedEffect(Unit) {
        if (!AppSettings.onboardingComplete.value) AppSettings.setOnboardingComplete()
        if (show) {
            withFrameNanos { }
            ready = true
            // Allow a failed connection or a deep link to leave the splash too.
            delay(650)
            kotlinx.coroutines.withTimeoutOrNull(15_000L) { loaded.await() }
            withFrameNanos { }
            visible = false
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (ready) CompositionLocalProvider(LocalFreedomReady provides report) { content() }
        if (visible) {
            Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                awaitEachGesture {
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }, contentAlignment = Alignment.Center) {
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(),
                    contentAlignment = Alignment.Center) {
                    val logoSize = minOf(104.dp, maxHeight * 0.32f)
                    val gap = minOf(160.dp, maxHeight * 0.22f)
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(bottom = 40.dp)) {
                        // The vector includes the transparent Android splash safe area.
                        Box(Modifier.size(logoSize), contentAlignment = Alignment.Center) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.freedom_lockup),
                                contentDescription = null,
                                modifier = Modifier.requiredSize(logoSize * (288f / 103.04f)),
                            )
                        }
                        Spacer(Modifier.height(gap))
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(R.drawable.freedom_wordmark),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier.size(130.dp, 18.dp),
                        )
                    }
                    Text("Please wait", color = Color.White.copy(alpha = 0.68f),
                        fontSize = 14.sp, letterSpacing = 0.6.sp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp))
                }
            }
        }
    }
}

@Composable
internal fun FreedomHomeBar(onInfo: () -> Unit) {
    val glass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
    val tint = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxWidth().height(topBarHeight()).then(
        if (glass) Modifier.liquidGlass(shape, surfaceTint = tint.copy(alpha = 0.52f))
        else Modifier.background(tint, shape)
    ), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 60.dp),
            contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold,
                fontSize = 21.sp, letterSpacing = (-0.45).sp, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        IconButton(onClick = onInfo, modifier = Modifier.align(Alignment.BottomEnd)
            .padding(end = 12.dp, bottom = 2.dp).semantics { contentDescription = "About Freedom Music" }) {
            Box(Modifier.size(26.dp).border(1.5.dp, MaterialTheme.colorScheme.onSurface,
                androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Text("?", color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp,
                    lineHeight = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun FreedomInfo(dismiss: () -> Unit) {
    BackHandler(onBack = dismiss)
    val ctx = LocalContext.current
    val version = remember(ctx) { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f))
        .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            onClickLabel = "Close", onClick = dismiss), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(24.dp).widthIn(max = 340.dp).fillMaxWidth()
            .libraryGlass(30, true).background(Color(0x88101928)).padding(horizontal = 18.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Developer by Abdul Samad", color = Color.White, fontSize = 19.sp,
                fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("v$version", color = Color(0xFFBDD6FF), fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Home replaces the standard top bar, so draw its pull indicator below the glass. */
@Composable
internal fun BoxScope.FreedomRefresh(refreshing: Boolean, pull: () -> Float) {
    val fraction = pull().coerceIn(0f, 1f)
    if (!refreshing && fraction <= 0f) return
    val amount = if (refreshing) 1f else fraction
    val shape = androidx.compose.foundation.shape.CircleShape
    Box(Modifier.align(Alignment.TopCenter).padding(top = topBarHeight() + 12.dp)
        .graphicsLayer {
            alpha = amount
            scaleX = 0.65f + amount * 0.35f
            scaleY = scaleX
            translationY = (amount - 1f) * 32.dp.toPx()
        }
        .size(44.dp).clip(shape)
        .background(Color(0xED202531)).border(1.dp, Color(0x55FFFFFF), shape)
        .semantics { contentDescription = if (refreshing) "Refreshing" else "Pull to refresh" },
        contentAlignment = Alignment.Center) {
        if (refreshing) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(24.dp), color = Color(0xFFCEE1FF), strokeWidth = 2.75.dp)
        } else {
            androidx.compose.material3.CircularProgressIndicator(progress = { fraction },
                modifier = Modifier.size(24.dp), color = Color(0xFFCEE1FF), strokeWidth = 2.75.dp)
        }
    }
}
