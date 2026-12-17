package com.petsonscreen.app

import com.petsonscreen.app.emote.EasingType
import com.petsonscreen.app.emote.EmoteCatalog
import com.petsonscreen.app.emote.EmoteKeyframe
import com.petsonscreen.app.emote.EmoteLayerSpec
import com.petsonscreen.app.emote.EmoteLayerType
import com.petsonscreen.app.emote.EmoteParticleSystem
import com.petsonscreen.app.emote.EmoteParticleType
import com.petsonscreen.app.emote.EmoteSceneAnchor
import com.petsonscreen.app.emote.EmoteTimelineParser
import com.petsonscreen.app.emote.FramePlaybackMode
import com.petsonscreen.app.emote.ParticleEmitterSpec
import com.petsonscreen.app.emote.SHERU_BHAI_PET_ID
import com.petsonscreen.app.engine.MascotInstance
import com.petsonscreen.app.engine.MascotState
import com.petsonscreen.app.model.BuiltInPets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EmoteEngineUnitTest {

    @Test
    fun `emote catalog restricts emotes strictly to Sheru Bhai`() {
        assertTrue(EmoteCatalog.hasEmotes(SHERU_BHAI_PET_ID))
        assertEquals(1, EmoteCatalog.emotesForPet(SHERU_BHAI_PET_ID).size)
        assertEquals("Billionaire's Command", EmoteCatalog.emotesForPet(SHERU_BHAI_PET_ID).first().name)

        for (pet in BuiltInPets.list) {
            if (pet.id == SHERU_BHAI_PET_ID) {
                assertTrue(EmoteCatalog.hasEmotes(pet.id))
            } else {
                assertFalse("Pet ${pet.id} should not expose emotes", EmoteCatalog.hasEmotes(pet.id))
                assertTrue(EmoteCatalog.emotesForPet(pet.id).isEmpty())
            }
        }
        assertFalse(EmoteCatalog.hasEmotes(1001))
    }

    @Test
    fun `easing functions produce monotonic expected bounds`() {
        EasingType.entries.forEach { easing ->
            assertEquals(0f, easing.transform(0f), 0.001f)
            assertEquals(1f, easing.transform(1f), 0.001f)
        }
        assertTrue(EasingType.OVERSHOOT.transform(0.75f) > 1.0f)
        assertTrue(EasingType.EASE_OUT.transform(0.5f) > 0.5f)
        assertTrue(EasingType.EASE_IN.transform(0.5f) < 0.5f)
    }

    @Test
    fun `timeline parser and device-independent anchor adapt across screen orientations`() {
        val layer = EmoteLayerSpec(
            id = "chopper",
            type = EmoteLayerType.VEHICLE,
            zIndex = 10,
            startMs = 2000L,
            endMs = 8000L,
            widthDp = 160f,
            heightDp = 90f,
            assetSequence = listOf("frames/heli_body_01.png", "frames/heli_body_02.png"),
            frameFps = 4f,
            frameMode = FramePlaybackMode.LOOP_FPS,
            flipWithSideDir = true,
            keyframes = listOf(
                EmoteKeyframe(atMs = 2000L, screenYWeight = 0f, petYWeight = 0f, dyDp = -100f, dxDp = 150f, opacity = 0f),
                EmoteKeyframe(atMs = 8000L, screenYWeight = 0f, petYWeight = 1f, dyDp = -44f, dxDp = 120f, opacity = 1f)
            )
        )

        val portraitLeftAnchor = EmoteSceneAnchor(
            screenWidthPx = 1080f,
            screenHeightPx = 2400f,
            density = 3f,
            petCenterX = 240f,
            petGroundY = 2200f,
            petSizePx = 240f,
            sideDir = 1f
        )
        val landscapeRightAnchor = EmoteSceneAnchor(
            screenWidthPx = 2400f,
            screenHeightPx = 1080f,
            density = 3f,
            petCenterX = 2100f,
            petGroundY = 980f,
            petSizePx = 240f,
            sideDir = -1f
        )

        val midPortrait = EmoteTimelineParser.evaluateLayer(layer, 5000L, portraitLeftAnchor)
        val landedLandscape = EmoteTimelineParser.evaluateLayer(layer, 8000L, landscapeRightAnchor)

        assertNotNull(midPortrait)
        assertNotNull(landedLandscape)
        // Landscape right side flips landing to left of pet so vehicle stays in viewport
        assertTrue(landedLandscape!!.centerX < landscapeRightAnchor.petCenterX)
        assertTrue(landedLandscape.flipX)
        assertFalse(midPortrait!!.flipX)
    }

    @Test
    fun `mascot pauses during emote and restores prior behavior cleanly`() {
        val mascot = MascotInstance("sheru_test", SHERU_BHAI_PET_ID, initialX = 320f, initialY = 1770f, random = Random(9))
        mascot.applyCommand(com.petsonscreen.app.model.PetCommandAction.WALK, 1080f, 1920f, 150f)
        assertEquals(MascotState.WALK, mascot.state)
        val savedX = mascot.x
        val savedY = mascot.y
        val savedFacing = mascot.facingRight

        mascot.pauseForEmote()
        assertTrue(mascot.isPausedForEmote)
        repeat(20) {
            mascot.tick(1080f, 1920f, 150f, speed = 2.0f)
        }
        assertEquals(savedX, mascot.x, 0.001f)
        assertEquals(savedY, mascot.y, 0.001f)

        mascot.resumeFromEmote()
        assertFalse(mascot.isPausedForEmote)
        assertEquals(MascotState.WALK, mascot.state)
        assertEquals(savedFacing, mascot.facingRight)
    }

    @Test
    fun `particle system reuses fixed pool and respects slow motion`() {
        val system = EmoteParticleSystem(capacity = 40, random = Random(42))
        val anchor = EmoteSceneAnchor(1080f, 1920f, 3f, 540f, 1800f, 200f, 1f)
        val emitter = ParticleEmitterSpec(
            id = "money",
            type = EmoteParticleType.MONEY_RAIN,
            zIndex = 35,
            startMs = 0L,
            endMs = 4000L,
            ratePerSec = 20f,
            burstCount = 15,
            minLifeMs = 1000L,
            maxLifeMs = 1000L
        )
        system.step(listOf(emitter), elapsedMs = 100L, deltaMs = 33.3f, timeScale = 0.45f, anchor = anchor)
        assertTrue(system.activeCount in 15..40)
        // Advance past lifetime so particles recycle cleanly
        system.step(emptyList(), elapsedMs = 5000L, deltaMs = 3000f, timeScale = 1.0f, anchor = anchor)
        assertEquals(0, system.activeCount)
    }

    @Test
    fun `billionaires command timeline json and PNG plus WebP placeholder frames are valid`() {
        val emoteDir = listOf(
            java.io.File("src/main/assets/emotes/billionaires_command"),
            java.io.File("app/src/main/assets/emotes/billionaires_command")
        ).firstOrNull { it.exists() }
            ?: error("Could not locate billionaires_command asset directory")

        val timelineFile = java.io.File(emoteDir, "timeline.json")
        assertTrue(timelineFile.exists())

        val def = EmoteTimelineParser.parseJson(timelineFile.readText(), "emotes/billionaires_command").getOrThrow()
        assertEquals("billionaires_command", def.id)
        assertEquals(20_000L, def.durationMs)
        assertEquals(listOf(SHERU_BHAI_PET_ID), def.allowedPetIds)
        assertEquals(0.45f, def.timeScaleAt(17_000L), 0.01f)
        assertTrue(def.particleEmitters.any { it.type == EmoteParticleType.DUST && it.startMs == 6000L })
        assertTrue(def.particleEmitters.any { it.type == EmoteParticleType.MONEY_RAIN && it.startMs == 16000L })
        assertTrue(def.particleEmitters.any { it.type == EmoteParticleType.GOLD_COIN && it.startMs == 16000L })

        val frameRelPaths = def.layers.flatMap { it.assetSequence }.map {
            it.removePrefix("emotes/billionaires_command/")
        }.distinct()
        assertTrue(frameRelPaths.any { it.endsWith(".png") })
        assertTrue(frameRelPaths.any { it.endsWith(".webp") })

        frameRelPaths.forEach { rel ->
            val f = java.io.File(emoteDir, rel)
            assertTrue("Missing emote frame ${f.path}", f.exists())
            val bytes = f.readBytes()
            assertTrue("Empty emote frame ${f.path}", bytes.size > 24)
            if (rel.endsWith(".png")) {
                assertEquals(0x89.toByte(), bytes[0])
                assertEquals('P'.code.toByte(), bytes[1])
            } else if (rel.endsWith(".webp")) {
                assertEquals('R'.code.toByte(), bytes[0])
                assertEquals('I'.code.toByte(), bytes[1])
                assertEquals('F'.code.toByte(), bytes[2])
                assertEquals('F'.code.toByte(), bytes[3])
            }
        }
    }
}
