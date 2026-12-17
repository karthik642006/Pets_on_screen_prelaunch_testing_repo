package com.petsonscreen.app

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.petsonscreen.app.emote.EmoteAssetCache
import com.petsonscreen.app.emote.EmoteCatalog
import com.petsonscreen.app.emote.EmoteController
import com.petsonscreen.app.emote.EmotePlaybackState
import com.petsonscreen.app.emote.EmoteSceneAnchor
import com.petsonscreen.app.emote.EmoteTimelineParser
import com.petsonscreen.app.emote.SHERU_BHAI_PET_ID
import com.petsonscreen.app.ui.components.EmoteSelectionPopup
import com.petsonscreen.app.ui.components.PetQuickMenuPopup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EmoteOverlayIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `billionaires command timeline and placeholder PNG plus WebP frames decode from assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = EmoteCatalog.emotesForPet(SHERU_BHAI_PET_ID).first()
        val def = EmoteTimelineParser.parseFromAssets(context, entry.timelineAssetPath).getOrThrow()

        assertEquals(20_000L, def.durationMs)
        assertTrue(def.layers.size >= 8)
        assertTrue(def.particleEmitters.size >= 6)
        assertTrue(def.audioCues.size >= 6)
        assertEquals(0.45f, def.timeScaleAt(17_500L), 0.01f)
        assertEquals(1.0f, def.timeScaleAt(5_000L), 0.01f)

        val uniqueFrames = def.layers.flatMap { it.assetSequence }.distinct()
        assertTrue(uniqueFrames.any { it.endsWith(".png") })
        assertTrue(uniqueFrames.any { it.endsWith(".webp") })

        uniqueFrames.forEach { path ->
            context.assets.open(path).use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                assertNotNull("Failed to decode emote asset $path", bmp)
                assertTrue("Asset $path must have alpha channel", bmp!!.hasAlpha())
            }
        }
    }

    @Test
    fun `emote controller enforces Sheru Bhai restriction prevents conflicts and cleans cache on finish or cancel`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = EmoteCatalog.emotesForPet(SHERU_BHAI_PET_ID).first()
        val def = EmoteTimelineParser.parseFromAssets(context, entry.timelineAssetPath).getOrThrow()
        val cache = EmoteAssetCache()
        val controller = EmoteController(
            context = context,
            assetCache = cache,
            enableAudio = false,
            useChoreographer = false
        )

        val anchor = EmoteSceneAnchor(1080f, 2400f, 3f, 280f, 2100f, 210f, 1f)
        var endedFlag: Boolean? = null

        // Non-Sheru pet cannot trigger Sheru Bhai emote
        assertFalse(
            controller.start(
                petId = 1,
                definition = def,
                anchorProvider = { anchor },
                onInvalidate = {},
                onEnded = {}
            )
        )

        val started = controller.start(
            petId = SHERU_BHAI_PET_ID,
            definition = def,
            anchorProvider = { anchor },
            onInvalidate = {},
            onEnded = { completed -> endedFlag = completed }
        )
        assertTrue(started)

        // Second concurrent start is rejected to avoid conflicting emotes
        assertFalse(
            controller.start(
                petId = SHERU_BHAI_PET_ID,
                definition = def,
                anchorProvider = { anchor },
                onInvalidate = {},
                onEnded = {}
            )
        )

        // Step across key timeline beats
        controller.advanceForTest(1500L)
        controller.advanceForTest(7000L)
        assertTrue(controller.telemetry.value.activeParticles > 0)
        controller.advanceForTest(17500L)
        assertEquals(EmotePlaybackState.PLAYING, controller.telemetry.value.state)

        // Complete at 20s and assert temporary assets are released
        controller.advanceForTest(20000L)
        assertEquals(true, endedFlag)
        assertEquals(EmotePlaybackState.COMPLETED, controller.telemetry.value.state)
        assertEquals(0, cache.currentSizeKb())
        assertEquals(0, controller.telemetry.value.activeParticles)

        // Start again and cancel mid-flight
        endedFlag = null
        assertTrue(
            controller.start(
                petId = SHERU_BHAI_PET_ID,
                definition = def,
                anchorProvider = { anchor },
                onInvalidate = {},
                onEnded = { completed -> endedFlag = completed }
            )
        )
        controller.advanceForTest(8500L)
        controller.cancel()
        assertEquals(false, endedFlag)
        assertEquals(EmotePlaybackState.CANCELLED, controller.telemetry.value.state)
        assertEquals(0, cache.currentSizeKb())
    }

    @Test
    fun `clicking Sheru Bhai quick menu Emote opens Billionaire Command selection popup`() {
        var openedPopup = false
        var selectedEmoteId: String? = null

        composeRule.setContent {
            if (!openedPopup) {
                PetQuickMenuPopup(
                    visible = true,
                    showEmote = true,
                    onEmoteClick = { openedPopup = true },
                    onNavigateHome = {},
                    onNavigateSettings = {}
                )
            } else {
                EmoteSelectionPopup(
                    emotes = EmoteCatalog.emotesForPet(SHERU_BHAI_PET_ID),
                    selectedFps = 30,
                    onToggleFps = {},
                    onSelectEmote = { selectedEmoteId = it.id },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("quick_menu_emote").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("emote_selection_popup").assertIsDisplayed()
        composeRule.onNodeWithText("Billionaire's Command").assertIsDisplayed()
        composeRule.onNodeWithTag("emote_option_billionaires_command").performClick()
        assertEquals("billionaires_command", selectedEmoteId)
    }

    @Test
    fun `other pets hide the Emote action in quick menu`() {
        composeRule.setContent {
            PetQuickMenuPopup(
                visible = true,
                showEmote = EmoteCatalog.hasEmotes(1),
                onNavigateHome = {},
                onNavigateSettings = {}
            )
        }
        composeRule.onNodeWithTag("quick_menu_home").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_menu_emote").assertDoesNotExist()
    }
}
