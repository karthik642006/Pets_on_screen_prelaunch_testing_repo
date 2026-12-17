package com.petsonscreen.app.emote

import android.content.Context
import android.graphics.Canvas
import android.os.Debug
import android.os.SystemClock
import android.view.Choreographer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

interface MonotonicClock {
    fun elapsedNanos(): Long

    object System : MonotonicClock {
        override fun elapsedNanos(): Long = SystemClock.elapsedRealtimeNanos()
    }
}

/**
 * Drives timeline evaluation, Choreographer frame pacing (30 FPS default or 60 FPS optional),
 * on-demand asset prefetching, particle simulation, synchronized audio cues,
 * telemetry tracking, and guaranteed cleanup on finish/cancel.
 */
class EmoteController(
    context: Context,
    private val clock: MonotonicClock = MonotonicClock.System,
    private val assetCache: EmoteAssetCache = EmoteAssetCache(),
    private val particleSystem: EmoteParticleSystem = EmoteParticleSystem(),
    private val enableAudio: Boolean = true,
    private val useChoreographer: Boolean = true
) {
    private val appContext = context.applicationContext
    private val renderer = EmoteCanvasRenderer(assetCache, particleSystem)
    private val audioPlayer = if (enableAudio) EmoteAudioPlayer(appContext) else null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var prepareJob: Job? = null
    private var activeDefinition: EmoteDefinition? = null
    private var anchorProvider: (() -> EmoteSceneAnchor)? = null
    private var onInvalidateHost: (() -> Unit)? = null
    private var onPlaybackEnded: ((completed: Boolean) -> Unit)? = null

    private var startNanos: Long = 0L
    private var lastFrameNanos: Long = 0L
    private var lastRenderedWallNanos: Long = 0L
    private var targetFpsOverride: Int? = null
    private var isMutedState: Boolean = false

    private var renderedFrames: Long = 0L
    private var droppedFrames: Long = 0L
    private var frameWorkSumMs: Float = 0f
    private var fpsWindowStartNanos: Long = 0L
    private var fpsWindowCount: Int = 0
    private var rollingFps: Float = 0f
    private var currentElapsedMs: Long = 0L

    private val _telemetry = MutableStateFlow(EmoteTelemetrySnapshot())
    val telemetry: StateFlow<EmoteTelemetrySnapshot> = _telemetry.asStateFlow()

    val isActive: Boolean
        get() = _telemetry.value.state == EmotePlaybackState.PREPARING ||
            _telemetry.value.state == EmotePlaybackState.PLAYING

    val currentDefinitionValue: EmoteDefinition?
        get() = activeDefinition

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (_telemetry.value.state != EmotePlaybackState.PLAYING) return

            val nowNanos = clock.elapsedNanos()
            val def = activeDefinition ?: return
            val fpsTarget = (targetFpsOverride ?: def.targetFps).coerceIn(15, 60)
            val minFrameIntervalNs = 1_000_000_000L / fpsTarget

            if (lastRenderedWallNanos != 0L && (nowNanos - lastRenderedWallNanos) < (minFrameIntervalNs * 0.88).toLong()) {
                Choreographer.getInstance().postFrameCallback(this)
                return
            }

            val workStart = clock.elapsedNanos()
            val dtWallMs = if (lastFrameNanos == 0L) (1000f / fpsTarget) else ((nowNanos - lastFrameNanos) / 1_000_000f)
            if (lastFrameNanos != 0L && dtWallMs > (1000f / fpsTarget) * 1.85f) {
                droppedFrames++
            }
            lastFrameNanos = nowNanos
            lastRenderedWallNanos = nowNanos

            val elapsedMs = ((nowNanos - startNanos) / 1_000_000L).coerceAtLeast(0L)
            currentElapsedMs = elapsedMs

            if (elapsedMs >= def.durationMs) {
                finishInternal(completed = true)
                return
            }

            stepSimulation(def, elapsedMs, dtWallMs)
            onInvalidateHost?.invoke()

            val workMs = (clock.elapsedNanos() - workStart) / 1_000_000f
            updateTelemetry(def, elapsedMs, fpsTarget, workMs)

            if (_telemetry.value.state == EmotePlaybackState.PLAYING) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    /**
     * Starts an emote for [petId]. Refuses to start if another emote is already active
     * or if [petId] is not allowed in [definition].
     */
    fun start(
        petId: Int,
        definition: EmoteDefinition,
        anchorProvider: () -> EmoteSceneAnchor,
        onInvalidate: () -> Unit,
        onEnded: (completed: Boolean) -> Unit,
        targetFps: Int? = null
    ): Boolean {
        if (isActive) return false
        if (!definition.isAllowedForPet(petId)) return false

        this.activeDefinition = definition
        this.anchorProvider = anchorProvider
        this.onInvalidateHost = onInvalidate
        this.onPlaybackEnded = onEnded
        this.targetFpsOverride = targetFps

        particleSystem.reset()
        audioPlayer?.stopAndResetTimeline()
        renderedFrames = 0L
        droppedFrames = 0L
        frameWorkSumMs = 0f
        fpsWindowCount = 0
        rollingFps = 0f
        currentElapsedMs = 0L

        _telemetry.value = EmoteTelemetrySnapshot(
            emoteId = definition.id,
            state = EmotePlaybackState.PREPARING,
            elapsedMs = 0L,
            durationMs = definition.durationMs,
            targetFps = targetFps ?: definition.targetFps,
            isMuted = isMutedState
        )

        audioPlayer?.prepareAsync(definition.audioCues)

        prepareJob?.cancel()
        prepareJob = scope.launch {
            assetCache.warmInitialFrames(appContext, definition, initialWindowMs = 800L)
            if (_telemetry.value.state != EmotePlaybackState.PREPARING) return@launch

            val now = clock.elapsedNanos()
            startNanos = now
            lastFrameNanos = now
            lastRenderedWallNanos = 0L
            fpsWindowStartNanos = now

            _telemetry.value = _telemetry.value.copy(state = EmotePlaybackState.PLAYING)
            stepSimulation(definition, 0L, 16.6f)
            onInvalidateHost?.invoke()

            if (useChoreographer) {
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        }
        return true
    }

    /**
     * Deterministic frame advance hook useful for unit/Robolectric tests without waiting real wall time.
     */
    fun advanceForTest(elapsedMs: Long, deltaMs: Float = 33.3f) {
        val def = activeDefinition ?: return
        if (_telemetry.value.state == EmotePlaybackState.PREPARING) {
            _telemetry.value = _telemetry.value.copy(state = EmotePlaybackState.PLAYING)
        }
        if (_telemetry.value.state != EmotePlaybackState.PLAYING) return

        currentElapsedMs = elapsedMs.coerceAtLeast(0L)
        if (currentElapsedMs >= def.durationMs) {
            finishInternal(completed = true)
            return
        }
        stepSimulation(def, currentElapsedMs, deltaMs)
        updateTelemetry(def, currentElapsedMs, targetFpsOverride ?: def.targetFps, 1.5f)
    }

    private fun stepSimulation(def: EmoteDefinition, elapsedMs: Long, deltaMs: Float) {
        val anchor = anchorProvider?.invoke() ?: return
        val timeScale = def.timeScaleAt(elapsedMs)
        particleSystem.step(def.particleEmitters, elapsedMs, deltaMs, timeScale, anchor)
        audioPlayer?.updateTimeline(def.audioCues, elapsedMs)
        assetCache.prefetchLookaheadWindow(appContext, def, elapsedMs, windowMs = 1200L)
    }

    fun render(canvas: Canvas) {
        val def = activeDefinition ?: return
        if (_telemetry.value.state != EmotePlaybackState.PLAYING) return
        val anchor = anchorProvider?.invoke() ?: return
        renderer.render(appContext, canvas, def, currentElapsedMs, anchor)
    }

    fun toggleMute(): Boolean {
        isMutedState = !isMutedState
        audioPlayer?.setMuted(isMutedState)
        _telemetry.value = _telemetry.value.copy(isMuted = isMutedState)
        return isMutedState
    }

    fun setMuted(muted: Boolean) {
        isMutedState = muted
        audioPlayer?.setMuted(muted)
        _telemetry.value = _telemetry.value.copy(isMuted = muted)
    }

    fun setTargetFps(fps: Int) {
        val clamped = fps.coerceIn(15, 60)
        targetFpsOverride = clamped
        _telemetry.value = _telemetry.value.copy(targetFps = clamped)
    }

    fun cancel() {
        if (!isActive && _telemetry.value.state == EmotePlaybackState.IDLE) return
        finishInternal(completed = false)
    }

    fun releaseAll() {
        cancel()
        audioPlayer?.release()
        assetCache.releaseTemporaryAssets()
        particleSystem.reset()
    }

    private fun finishInternal(completed: Boolean) {
        prepareJob?.cancel()
        prepareJob = null
        if (useChoreographer) {
            runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
        }
        audioPlayer?.stopAndResetTimeline()
        particleSystem.reset()
        assetCache.releaseTemporaryAssets()

        val endedId = activeDefinition?.id ?: ""
        val endedDuration = activeDefinition?.durationMs ?: 0L
        activeDefinition = null

        _telemetry.value = _telemetry.value.copy(
            emoteId = endedId,
            state = if (completed) EmotePlaybackState.COMPLETED else EmotePlaybackState.CANCELLED,
            elapsedMs = if (completed) endedDuration else currentElapsedMs,
            activeParticles = 0,
            cacheKb = assetCache.currentSizeKb()
        )
        val callback = onPlaybackEnded
        onPlaybackEnded = null
        onInvalidateHost = null
        anchorProvider = null
        callback?.invoke(completed)
    }

    private fun updateTelemetry(
        def: EmoteDefinition,
        elapsedMs: Long,
        fpsTarget: Int,
        workMs: Float
    ) {
        renderedFrames++
        fpsWindowCount++
        frameWorkSumMs += workMs

        val nowNanos = clock.elapsedNanos()
        val windowNs = nowNanos - fpsWindowStartNanos
        if (windowNs >= 500_000_000L) {
            rollingFps = (fpsWindowCount * 1_000_000_000f / windowNs).coerceAtLeast(0f)
            fpsWindowStartNanos = nowNanos
            fpsWindowCount = 0
        }

        val nativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f)
        val avgWork = if (renderedFrames > 0L) frameWorkSumMs / renderedFrames else workMs
        _telemetry.value = EmoteTelemetrySnapshot(
            emoteId = def.id,
            state = EmotePlaybackState.PLAYING,
            elapsedMs = elapsedMs,
            durationMs = def.durationMs,
            targetFps = fpsTarget,
            actualFps = if (rollingFps > 0f) (rollingFps * 10f).roundToInt() / 10f else fpsTarget.toFloat(),
            renderedFrames = renderedFrames,
            droppedFrames = droppedFrames,
            activeParticles = particleSystem.activeCount,
            cacheKb = assetCache.currentSizeKb(),
            nativeHeapMb = (nativeHeapMb * 10f).roundToInt() / 10f,
            avgFrameWorkMs = (avgWork * 100f).roundToInt() / 100f,
            isMuted = isMutedState
        )
    }

    companion object {
        fun computeBestSceneAnchor(
            screenWidthPx: Float,
            screenHeightPx: Float,
            density: Float,
            petX: Float,
            petY: Float,
            petSizePx: Float
        ): EmoteSceneAnchor {
            val minCenterX = 72f * density
            val maxCenterX = (screenWidthPx - 72f * density).coerceAtLeast(minCenterX)
            val petCenterX = (petX + petSizePx * 0.5f).coerceIn(minCenterX, maxCenterX)

            val minGroundY = (screenHeightPx * 0.34f).coerceAtLeast(180f * density)
            val maxGroundY = (screenHeightPx - 12f * density).coerceAtLeast(minGroundY)
            val petGroundY = (petY + petSizePx).coerceIn(minGroundY, maxGroundY)

            // Spawn helicopter & panther on whichever side of Sheru Bhai has more room!
            val sideDir = if (petCenterX <= screenWidthPx * 0.52f) 1f else -1f

            return EmoteSceneAnchor(
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx,
                density = density,
                petCenterX = petCenterX,
                petGroundY = petGroundY,
                petSizePx = petSizePx,
                sideDir = sideDir
            )
        }
    }
}
