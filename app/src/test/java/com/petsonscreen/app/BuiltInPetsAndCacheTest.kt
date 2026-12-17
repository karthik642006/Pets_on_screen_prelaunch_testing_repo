package com.petsonscreen.app

import com.petsonscreen.app.model.BuiltInPets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class BuiltInPetsAndCacheTest {

    @Test
    fun `built-in roster includes 7 classic and 50 new characters`() {
        assertEquals(57, BuiltInPets.list.size)
        assertEquals((1..57).toList(), BuiltInPets.list.map { it.id })
        assertEquals(57, BuiltInPets.list.map { it.name }.distinct().size)

        val expectedCategories = setOf(
            "Royal Bosses",
            "Street Gangs",
            "Elite Crew",
            "Work & Special",
            "Youth Kingz"
        )
        expectedCategories.forEach { cat ->
            assertEquals(10, BuiltInPets.list.count { it.category == cat })
            assertTrue(cat in BuiltInPets.categories)
        }
    }

    @Test
    fun `all 57 built-in characters have full 46-frame 128x128 PNG animations`() {
        val assetsRoot = listOf(
            File("src/main/assets/pets"),
            File("app/src/main/assets/pets")
        ).firstOrNull { it.exists() }
            ?: error("Could not locate assets/pets directory from ${File(".").absolutePath}")

        for (petId in 1..BuiltInPets.MAX_BUILT_IN_ID) {
            for (frameNum in 1..46) {
                val spriteFile = File(assetsRoot, "$petId/shime$frameNum.png")
                assertTrue("Missing frame $frameNum for pet $petId at ${spriteFile.path}", spriteFile.exists())
                val bytes = spriteFile.readBytes()
                assertTrue("Sprite for pet $petId frame $frameNum is empty", bytes.size > 24)
                // Verify PNG signature & IHDR dimensions (128x128)
                assertEquals(0x89.toByte(), bytes[0])
                assertEquals('P'.code.toByte(), bytes[1])
                assertEquals('N'.code.toByte(), bytes[2])
                assertEquals('G'.code.toByte(), bytes[3])
                val width = ByteBuffer.wrap(bytes, 16, 4).int
                val height = ByteBuffer.wrap(bytes, 20, 4).int
                assertEquals("Pet $petId frame $frameNum width", 128, width)
                assertEquals("Pet $petId frame $frameNum height", 128, height)
            }
        }
    }
}
