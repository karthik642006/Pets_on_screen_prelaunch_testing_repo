package com.petsonscreen.app.emote

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

const val SHERU_BHAI_PET_ID = 8

enum class EasingType {
    LINEAR,
    EASE_IN,
    EASE_OUT,
    EASE_IN_OUT,
    OVERSHOOT,
    BOUNCE_OUT;

    fun transform(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> x
            EASE_IN -> x * x * x
            EASE_OUT -> {
                val inv = 1f - x
                1f - inv * inv * inv
            }
            EASE_IN_OUT -> {
                if (x < 0.5f) 4f * x * x * x
                else 1f - (-2f * x + 2f).pow(3) / 2f
            }
            OVERSHOOT -> {
                val c1 = 1.70158f
                val c3 = c1 + 1f
                val xm = x - 1f
                1f + c3 * xm * xm * xm + c1 * xm * xm
            }
            BOUNCE_OUT -> {
                val n1 = 7.5625f
                val d1 = 2.75f
                when {
                    x < 1f / d1 -> n1 * x * x
                    x < 2f / d1 -> {
                        val xm = x - 1.5f / d1
                        n1 * xm * xm + 0.75f
                    }
                    x < 2.5f / d1 -> {
                        val xm = x - 2.25f / d1
                        n1 * xm * xm + 0.9375f
                    }
                    else -> {
                        val xm = x - 2.625f / d1
                        n1 * xm * xm + 0.984375f
                    }
                }
            }
        }
    }

    companion object {
        fun fromString(raw: String?): EasingType {
            if (raw.isNullOrBlank()) return LINEAR
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: LINEAR
        }
    }
}

enum class EmoteLayerType {
    CHARACTER,
    VEHICLE,
    PROP,
    PET_POSE;

    companion object {
        fun fromString(raw: String?): EmoteLayerType {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: PROP
        }
    }
}

enum class EmoteParticleType {
    DUST,
    WIND,
    SMOKE,
    MONEY_RAIN,
    GOLD_COIN,
    SPARK,
    GOLDEN_AURA;

    companion object {
        fun fromString(raw: String?): EmoteParticleType {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: SPARK
        }
    }
}

enum class EmoteSoundType {
    COMMAND_WHISTLE,
    HELI_ROTOR,
    HELI_LAND_THUD,
    DOOR_CHIME,
    GIFT_SHIMMER,
    COIN_BURST,
    VICTORY_FANFARE;

    companion object {
        fun fromString(raw: String?): EmoteSoundType? {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
        }
    }
}

enum class FramePlaybackMode {
    LOOP_FPS,
    ONCE_HOLD_LAST,
    PING_PONG;

    companion object {
        fun fromString(raw: String?): FramePlaybackMode {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: LOOP_FPS
        }
    }
}

/**
 * Device-independent anchor keyframe.
 * Resolved position:
 *   x = screenXWeight * screenWidth + petXWeight * petCenterX + sideDir * dxDp * density
 *   y = screenYWeight * screenHeight + petYWeight * petGroundY + dyDp * density
 *
 * This lets an airplane/helicopter enter from screen top (`screenYWeight=0, petYWeight=0, dyDp=-140`)
 * and land beside Sheru Bhai (`screenYWeight=0, petYWeight=1, sideDir*dxDp=112, dyDp=-56`) cleanly
 * on any phone/tablet size or orientation.
 */
data class EmoteKeyframe(
    val atMs: Long,
    val screenXWeight: Float = 0f,
    val petXWeight: Float = 1f,
    val dxDp: Float = 0f,
    val screenYWeight: Float = 0f,
    val petYWeight: Float = 1f,
    val dyDp: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val easing: EasingType = EasingType.LINEAR
)

data class EmoteLayerSpec(
    val id: String,
    val type: EmoteLayerType,
    val zIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val widthDp: Float,
    val heightDp: Float,
    val assetSequence: List<String>,
    val frameFps: Float = 10f,
    val frameMode: FramePlaybackMode = FramePlaybackMode.LOOP_FPS,
    val flipWithSideDir: Boolean = true,
    val baseFlipX: Boolean = false,
    val continuousSpinDegPerSec: Float = 0f,
    val keyframes: List<EmoteKeyframe>
)

data class ParticleEmitterSpec(
    val id: String,
    val type: EmoteParticleType,
    val zIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val ratePerSec: Float,
    val burstCount: Int = 0,
    val screenXWeight: Float = 0f,
    val petXWeight: Float = 1f,
    val dxDp: Float = 0f,
    val screenYWeight: Float = 0f,
    val petYWeight: Float = 1f,
    val dyDp: Float = 0f,
    val spreadXDp: Float = 40f,
    val spreadYDp: Float = 16f,
    val minVelXDp: Float = -30f,
    val maxVelXDp: Float = 30f,
    val minVelYDp: Float = -60f,
    val maxVelYDp: Float = -10f,
    val gravityDp: Float = 180f,
    val drag: Float = 0.98f,
    val minSizeDp: Float = 10f,
    val maxSizeDp: Float = 24f,
    val minLifeMs: Long = 800L,
    val maxLifeMs: Long = 1800L,
    val alphaStart: Float = 0.95f,
    val alphaEnd: Float = 0f,
    val spinDegPerSec: Float = 90f,
    val respectSlowMotion: Boolean = true
)

data class AudioCueSpec(
    val id: String,
    val atMs: Long,
    val endMs: Long? = null,
    val soundType: EmoteSoundType,
    val assetPath: String? = null,
    val volume: Float = 0.85f,
    val loop: Boolean = false
)

data class TimeScaleSegment(
    val startMs: Long,
    val endMs: Long,
    val timeScale: Float
)

data class EmoteDefinition(
    val id: String,
    val name: String,
    val subtitle: String,
    val badgeText: String,
    val allowedPetIds: List<Int>,
    val durationMs: Long,
    val targetFps: Int = 30,
    val allowSlowMotion: Boolean = true,
    val basePath: String,
    val layers: List<EmoteLayerSpec>,
    val particleEmitters: List<ParticleEmitterSpec>,
    val audioCues: List<AudioCueSpec>,
    val timeSegments: List<TimeScaleSegment> = emptyList()
) {
    fun timeScaleAt(elapsedMs: Long): Float {
        if (!allowSlowMotion) return 1f
        val seg = timeSegments.firstOrNull { elapsedMs in it.startMs..it.endMs }
        return seg?.timeScale?.coerceIn(0.15f, 3.0f) ?: 1f
    }

    fun isAllowedForPet(petId: Int): Boolean = petId in allowedPetIds
}

data class EmoteCatalogEntry(
    val id: String,
    val name: String,
    val subtitle: String,
    val badgeText: String,
    val allowedPetIds: List<Int>,
    val timelineAssetPath: String
)

data class EvaluatedLayerState(
    val spec: EmoteLayerSpec,
    val assetPath: String,
    val centerX: Float,
    val centerY: Float,
    val widthPx: Float,
    val heightPx: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotationDeg: Float,
    val opacity: Float,
    val flipX: Boolean
)

data class EmoteSceneAnchor(
    val screenWidthPx: Float,
    val screenHeightPx: Float,
    val density: Float,
    val petCenterX: Float,
    val petGroundY: Float,
    val petSizePx: Float,
    val sideDir: Float // +1f when landing right of pet, -1f when landing left of pet
) {
    fun resolveX(screenWeight: Float, petWeight: Float, dxDp: Float): Float {
        return screenWeight * screenWidthPx + petWeight * petCenterX + sideDir * dxDp * density
    }

    fun resolveY(screenWeight: Float, petWeight: Float, dyDp: Float): Float {
        return screenWeight * screenHeightPx + petWeight * petGroundY + dyDp * density
    }
}

enum class EmotePlaybackState {
    IDLE,
    PREPARING,
    PLAYING,
    COMPLETED,
    CANCELLED
}

data class EmoteTelemetrySnapshot(
    val emoteId: String = "",
    val state: EmotePlaybackState = EmotePlaybackState.IDLE,
    val elapsedMs: Long = 0L,
    val durationMs: Long = 0L,
    val targetFps: Int = 30,
    val actualFps: Float = 0f,
    val renderedFrames: Long = 0L,
    val droppedFrames: Long = 0L,
    val activeParticles: Int = 0,
    val cacheKb: Int = 0,
    val nativeHeapMb: Float = 0f,
    val avgFrameWorkMs: Float = 0f,
    val isMuted: Boolean = false
) {
    val estimatedBatteryImpactLabel: String
        get() = when {
            avgFrameWorkMs <= 4.5f -> "Low"
            avgFrameWorkMs <= 10f -> "Moderate"
            else -> "Elevated"
        }
}
