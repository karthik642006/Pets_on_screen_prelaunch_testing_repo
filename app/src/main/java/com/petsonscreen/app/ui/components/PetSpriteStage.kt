package com.petsonscreen.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.petsonscreen.app.emote.EmoteCatalog
import com.petsonscreen.app.emote.EmoteCatalogEntry
import com.petsonscreen.app.emote.EmoteController
import com.petsonscreen.app.emote.EmotePlaybackState
import com.petsonscreen.app.emote.EmoteTelemetrySnapshot
import com.petsonscreen.app.emote.EmoteTimelineParser
import com.petsonscreen.app.engine.MascotInstance
import com.petsonscreen.app.engine.TICK_MS
import com.petsonscreen.app.model.CommandEvent
import com.petsonscreen.app.sprites.PetSpriteCache
import com.petsonscreen.app.ui.theme.CleanSansFamily
import com.petsonscreen.app.ui.theme.PetColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun PetSpriteFrame(
    petId: Int,
    frameIndex: Int,
    facingRight: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageBitmap = remember(petId, frameIndex) {
        PetSpriteCache.getComposeFrame(context, petId, frameIndex)
    }
    Canvas(modifier = modifier) {
        val dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
        if (facingRight) {
            scale(scaleX = -1f, scaleY = 1f) {
                drawImage(
                    image = imageBitmap,
                    dstSize = dstSize
                )
            }
        } else {
            drawImage(
                image = imageBitmap,
                dstSize = dstSize
            )
        }
    }
}

@Composable
fun PetQuickMenuPopup(
    visible: Boolean,
    showEmote: Boolean = false,
    onEmoteClick: () -> Unit = {},
    onNavigateHome: () -> Unit,
    onNavigateSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .shadow(8.dp, RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .background(PetColors.ObsidianInk)
                .border(1.2.dp, PetColors.ChampagneGold, RoundedCornerShape(24.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (showEmote) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onEmoteClick)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("quick_menu_emote"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Emote",
                        color = Color(0xFFF5D77A),
                        fontFamily = CleanSansFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                VerticalDivider(
                    modifier = Modifier.height(18.dp),
                    thickness = 1.dp,
                    color = Color(0xFF353A47)
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onNavigateHome)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("quick_menu_home"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Home",
                    color = Color.White,
                    fontFamily = CleanSansFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
            VerticalDivider(
                modifier = Modifier.height(18.dp),
                thickness = 1.dp,
                color = Color(0xFF353A47)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onNavigateSettings)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("quick_menu_settings"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Settings",
                    color = Color.White,
                    fontFamily = CleanSansFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
fun EmoteSelectionPopup(
    emotes: List<EmoteCatalogEntry>,
    selectedFps: Int,
    onToggleFps: () -> Unit,
    onSelectEmote: (EmoteCatalogEntry) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .widthIn(min = 248.dp, max = 286.dp)
            .shadow(14.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF111318))
            .border(1.4.dp, Color(0xFFD4AF37), RoundedCornerShape(20.dp))
            .padding(12.dp)
            .testTag("emote_selection_popup"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Sheru Bhai · Emotes",
                color = Color(0xFFF5D77A),
                fontFamily = CleanSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E232E))
                        .border(1.dp, Color(0xFF474E5D), RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleFps)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("emote_fps_toggle")
                ) {
                    Text(
                        text = "${selectedFps}fps",
                        color = Color.White,
                        fontFamily = CleanSansFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("emote_popup_close")
                ) {
                    Text(
                        text = "Close",
                        color = Color(0xFFA5ACBA),
                        fontFamily = CleanSansFamily,
                        fontSize = 11.5.sp
                    )
                }
            }
        }

        emotes.forEach { emote ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF181C24))
                    .border(1.dp, Color(0xFFB68D40), RoundedCornerShape(14.dp))
                    .clickable { onSelectEmote(emote) }
                    .padding(10.dp)
                    .testTag("emote_option_${emote.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = emote.name,
                        color = Color.White,
                        fontFamily = CleanSansFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "${emote.badgeText} · ${emote.subtitle}",
                        color = Color(0xFFB0B7C4),
                        fontFamily = CleanSansFamily,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF0C35A))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Play",
                        color = Color(0xFF111318),
                        fontFamily = CleanSansFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun EmoteControlOverlayPill(
    emoteName: String,
    snapshot: EmoteTelemetrySnapshot,
    onToggleMute: () -> Unit,
    onToggleFps: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val remainSec = ((snapshot.durationMs - snapshot.elapsedMs).coerceAtLeast(0L) / 1000L)
    Row(
        modifier = modifier
            .shadow(12.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xE6111318))
            .border(1.2.dp, Color(0xFFD4AF37), RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("emote_control_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column {
            Text(
                text = emoteName,
                color = Color(0xFFF5D77A),
                fontFamily = CleanSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp
            )
            Text(
                text = "${remainSec}s · ${snapshot.actualFps.roundToInt()} FPS · ${snapshot.cacheKb}KB",
                color = Color(0xFFC2C7D1),
                fontFamily = CleanSansFamily,
                fontSize = 10.sp
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleMute)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("emote_mute_button")
        ) {
            Text(
                text = if (snapshot.isMuted) "Unmute" else "Mute",
                color = Color.White,
                fontFamily = CleanSansFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleFps)
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .testTag("emote_fps_switch")
        ) {
            Text(
                text = "${snapshot.targetFps}fps",
                color = Color(0xFFF0C35A),
                fontFamily = CleanSansFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onCancel)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("emote_cancel_button")
        ) {
            Text(
                text = "Cancel",
                color = Color(0xFFFF8A80),
                fontFamily = CleanSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp
            )
        }
    }
}

@Composable
fun LivePetPlaygroundStage(
    petIds: List<Int>,
    interactive: Boolean,
    speed: Float = 1.5f,
    scale: Float = 1.5f,
    commandEvent: CommandEvent? = null,
    onNavigateHome: () -> Unit = {},
    onNavigateSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val spriteSizeDp = (68f * scale).dp
    val spriteSizePx = with(density) { spriteSizeDp.toPx() }
    val tapSlopPx = with(density) { 6.dp.toPx() }.coerceAtLeast(6f)

    BoxWithConstraints(modifier = modifier) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(spriteSizePx + 1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(spriteSizePx + 1f)

        val mascots = remember(petIds) {
            mutableStateListOf<MascotInstance>().apply {
                petIds.forEachIndexed { index, id ->
                    val startX = ((widthPx - spriteSizePx) * ((index + 1f) / (petIds.size + 1f)))
                        .coerceAtLeast(0f)
                    val startY = (heightPx * 0.15f) + (index * 16f)
                    add(MascotInstance(instanceKey = "stage_${index}_$id", petId = id, initialX = startX, initialY = startY))
                }
            }
        }

        val context = LocalContext.current
        val emoteController = remember(context) { EmoteController(context) }
        val emoteTelemetry by emoteController.telemetry.collectAsStateWithLifecycle()

        DisposableEffect(emoteController) {
            onDispose { emoteController.releaseAll() }
        }

        var tickCounter by remember { mutableIntStateOf(0) }
        var emoteRenderPulse by remember { mutableIntStateOf(0) }
        var activeMenuKey by remember { mutableStateOf<String?>(null) }
        var activeEmotePopupKey by remember { mutableStateOf<String?>(null) }
        var activeEmoteHostKey by remember { mutableStateOf<String?>(null) }
        var activeEmoteName by remember { mutableStateOf("Billionaire's Command") }
        var preferredEmoteFps by remember { mutableIntStateOf(30) }

        LaunchedEffect(activeMenuKey) {
            if (activeMenuKey != null) {
                delay(5000L)
                activeMenuKey = null
            }
        }

        LaunchedEffect(activeEmotePopupKey) {
            if (activeEmotePopupKey != null) {
                delay(10_000L)
                activeEmotePopupKey = null
            }
        }

        LaunchedEffect(commandEvent?.seq) {
            val evt = commandEvent ?: return@LaunchedEffect
            mascots.forEach { m ->
                m.applyCommand(evt.action, widthPx, heightPx, spriteSizePx)
            }
        }

        LaunchedEffect(petIds, widthPx, heightPx, speed, spriteSizePx) {
            while (isActive) {
                mascots.forEach { mascot ->
                    mascot.tick(widthPx, heightPx, spriteSizePx, speed)
                }
                tickCounter++
                delay(TICK_MS)
            }
        }

        fun launchEmote(mascot: MascotInstance, entry: EmoteCatalogEntry) {
            if (emoteController.isActive) return
            val definition = EmoteTimelineParser.parseFromAssets(context, entry.timelineAssetPath).getOrNull()
                ?: return
            mascot.pauseForEmote()
            activeEmoteHostKey = mascot.instanceKey
            activeEmoteName = entry.name
            val started = emoteController.start(
                petId = mascot.petId,
                definition = definition,
                anchorProvider = {
                    EmoteController.computeBestSceneAnchor(
                        screenWidthPx = widthPx,
                        screenHeightPx = heightPx,
                        density = density.density,
                        petX = mascot.x,
                        petY = mascot.y,
                        petSizePx = spriteSizePx
                    )
                },
                onInvalidate = { emoteRenderPulse++ },
                onEnded = {
                    activeEmoteHostKey = null
                    mascot.resumeFromEmote()
                },
                targetFps = preferredEmoteFps
            )
            if (!started) {
                activeEmoteHostKey = null
                mascot.resumeFromEmote()
            }
        }

        // Read tickCounter so Canvas frames recompose cleanly at 30ms
        val currentTick = tickCounter
        if (currentTick >= 0) {
            mascots.forEach { mascot ->
                val isMenuOpen = activeMenuKey == mascot.instanceKey
                val isEmotePopupOpen = activeEmotePopupKey == mascot.instanceKey
                val isHostingEmote = activeEmoteHostKey == mascot.instanceKey &&
                    emoteTelemetry.state == EmotePlaybackState.PLAYING

                if (!isHostingEmote) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(mascot.x.roundToInt(), mascot.y.roundToInt()) }
                            .size(spriteSizeDp)
                            .testTag("pet_sprite_${mascot.petId}")
                            .then(
                                if (interactive) {
                                    Modifier.pointerInput(mascot.instanceKey, widthPx, heightPx, spriteSizePx) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val down = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: continue
                                                val downPos = down.position
                                                val downTime = down.uptimeMillis
                                                var maxDrag = 0f
                                                val tracker = VelocityTracker()
                                                tracker.addPosition(down.uptimeMillis, down.position)
                                                activeMenuKey = null
                                                activeEmotePopupKey = null
                                                mascot.startDrag()
                                                down.consume()

                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                    if (!change.pressed) {
                                                        tracker.addPosition(change.uptimeMillis, change.position)
                                                        val vel = tracker.calculateVelocity()
                                                        val elapsed = change.uptimeMillis - downTime
                                                        if (maxDrag < tapSlopPx && elapsed < 400L) {
                                                            mascot.endDrag(0f, 0f)
                                                            activeMenuKey = mascot.instanceKey
                                                        } else {
                                                            mascot.endDrag(vel.x, vel.y)
                                                        }
                                                        change.consume()
                                                        break
                                                    }
                                                    val delta = change.position - change.previousPosition
                                                    tracker.addPosition(change.uptimeMillis, change.position)
                                                    val dist = hypot(
                                                        (change.position.x - downPos.x),
                                                        (change.position.y - downPos.y)
                                                    )
                                                    if (dist > maxDrag) maxDrag = dist
                                                    mascot.dragBy(delta.x, delta.y, widthPx, heightPx, spriteSizePx)
                                                    change.consume()
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        PetSpriteFrame(
                            petId = mascot.petId,
                            frameIndex = mascot.currentFrameIndex,
                            facingRight = mascot.facingRight,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                if (interactive && isMenuOpen) {
                    val supportsEmote = EmoteCatalog.hasEmotes(mascot.petId)
                    val menuW = with(density) { (if (supportsEmote) 256.dp else 176.dp).toPx() }
                    val menuH = with(density) { 44.dp.toPx() }
                    val mx = (mascot.x + spriteSizePx * 0.5f - menuW * 0.5f)
                        .coerceIn(8f, (widthPx - menuW - 8f).coerceAtLeast(8f))
                    val my = (mascot.y - menuH - 8f)
                        .coerceIn(8f, (heightPx - menuH - 8f).coerceAtLeast(8f))
                    PetQuickMenuPopup(
                        visible = true,
                        showEmote = supportsEmote,
                        onEmoteClick = {
                            activeMenuKey = null
                            activeEmotePopupKey = mascot.instanceKey
                        },
                        onNavigateHome = {
                            activeMenuKey = null
                            onNavigateHome()
                        },
                        onNavigateSettings = {
                            activeMenuKey = null
                            onNavigateSettings()
                        },
                        modifier = Modifier.offset { IntOffset(mx.roundToInt(), my.roundToInt()) }
                    )
                }

                if (interactive && isEmotePopupOpen && EmoteCatalog.hasEmotes(mascot.petId)) {
                    val emotes = EmoteCatalog.emotesForPet(mascot.petId)
                    val popW = with(density) { 276.dp.toPx() }
                    val popH = with(density) { 140.dp.toPx() }
                    val px = (mascot.x + spriteSizePx * 0.5f - popW * 0.5f)
                        .coerceIn(8f, (widthPx - popW - 8f).coerceAtLeast(8f))
                    val py = (mascot.y - popH - 8f)
                        .coerceIn(8f, (heightPx - popH - 8f).coerceAtLeast(8f))
                    EmoteSelectionPopup(
                        emotes = emotes,
                        selectedFps = preferredEmoteFps,
                        onToggleFps = { preferredEmoteFps = if (preferredEmoteFps == 30) 60 else 30 },
                        onSelectEmote = { chosen ->
                            activeEmotePopupKey = null
                            launchEmote(mascot, chosen)
                        },
                        onDismiss = { activeEmotePopupKey = null },
                        modifier = Modifier.offset { IntOffset(px.roundToInt(), py.roundToInt()) }
                    )
                }
            }
        }

        // Transparent non-touch-intercepting cinematic Emote stage
        if (emoteTelemetry.state == EmotePlaybackState.PLAYING) {
            val pulse = emoteRenderPulse
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("emote_stage_canvas")
            ) {
                if (pulse >= 0) {
                    drawIntoCanvas { canvas ->
                        emoteController.render(canvas.nativeCanvas)
                    }
                }
            }
            EmoteControlOverlayPill(
                emoteName = activeEmoteName,
                snapshot = emoteTelemetry,
                onToggleMute = { emoteController.toggleMute() },
                onToggleFps = {
                    preferredEmoteFps = if (preferredEmoteFps == 30) 60 else 30
                    emoteController.setTargetFps(preferredEmoteFps)
                },
                onCancel = { emoteController.cancel() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            )
        }
    }
}

@Composable
fun InAppPetOverlay(
    petIds: List<Int>,
    speed: Float,
    scale: Float,
    commandEvent: CommandEvent?,
    onNavigateHome: () -> Unit,
    onNavigateSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (petIds.isEmpty()) return
    LivePetPlaygroundStage(
        petIds = petIds,
        interactive = true,
        speed = speed,
        scale = scale,
        commandEvent = commandEvent,
        onNavigateHome = onNavigateHome,
        onNavigateSettings = onNavigateSettings,
        modifier = modifier.fillMaxSize()
    )
}
