package com.petsonscreen.app.model

data class PetItem(
    val id: Int,
    val name: String,
    val category: String,
    val isBuiltIn: Boolean = true
)

data class ConversationTurn(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val timestamp: Long
)

enum class PetCommandAction {
    WALK,
    JUMP,
    SIT
}

data class CommandEvent(
    val seq: Long,
    val action: PetCommandAction
)

data class PetAppPreferences(
    val onboarded: Boolean = false,
    val enabled: Boolean = false,
    val petsHidden: Boolean = false,
    val numberOnScreen: Int = 1,
    val size: Float = 1.6f,
    val speed: Float = 1.5f,
    val timeChange: Int = 5,
    val slots: List<Int?> = listOf(1, 3, 5, null, null, null, null, null, null),
    val imported: List<PetItem> = emptyList(),
    val conversation: List<ConversationTurn> = emptyList(),
    val surveyAnswer: String? = null
) {
    val allPets: List<PetItem>
        get() = BuiltInPets.list + imported

    fun findPet(petId: Int?): PetItem? {
        if (petId == null) return null
        return allPets.firstOrNull { it.id == petId }
    }

    val filledSlotsCount: Int
        get() = slots.count { it != null }

    fun activeDisplayCount(): Int {
        val filled = slots.filterNotNull()
        if (filled.isEmpty()) return 0
        return minOf(numberOnScreen, filled.size)
    }
}

object BuiltInPets {
    const val MAX_BUILT_IN_ID = 57

    val list: List<PetItem> = listOf(
        // Classic Companions (1–7)
        PetItem(id = 1, name = "Mochi", category = "Cats", isBuiltIn = true),
        PetItem(id = 2, name = "Smokey", category = "Cats", isBuiltIn = true),
        PetItem(id = 3, name = "Bun", category = "Bunnies", isBuiltIn = true),
        PetItem(id = 4, name = "Biscuit", category = "Dogs", isBuiltIn = true),
        PetItem(id = 5, name = "Bao", category = "Bears", isBuiltIn = true),
        PetItem(id = 6, name = "Kero", category = "Frogs", isBuiltIn = true),
        PetItem(id = 7, name = "Foxy", category = "Foxes", isBuiltIn = true),

        // Character Set 01: Royal Bosses (8–17)
        PetItem(id = 8, name = "Sheru Bhai", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 9, name = "Kala Don", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 10, name = "Tiger Raja", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 11, name = "Black Panther", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 12, name = "Gajraj", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 13, name = "Wolf Veer", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 14, name = "Bhalu Khan", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 15, name = "Bull Baasha", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 16, name = "Leopard Dev", category = "Royal Bosses", isBuiltIn = true),
        PetItem(id = 17, name = "Rhino Raja", category = "Royal Bosses", isBuiltIn = true),

        // Character Set 02: Street Gangs (18–27)
        PetItem(id = 18, name = "Sheru Rowdy", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 19, name = "Puli Muthu", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 20, name = "Raksh", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 21, name = "Kuruvi", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 22, name = "Kedi", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 23, name = "Vaalu", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 24, name = "Komban", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 25, name = "Singa", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 26, name = "Nari", category = "Street Gangs", isBuiltIn = true),
        PetItem(id = 27, name = "Maran", category = "Street Gangs", isBuiltIn = true),

        // Character Set 03: Elite Crew (28–37)
        PetItem(id = 28, name = "Atlas", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 29, name = "Vikram", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 30, name = "Simha", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 31, name = "Arjun", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 32, name = "Rudra", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 33, name = "Karthan", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 34, name = "Dagan", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 35, name = "Garuda", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 36, name = "Kalan", category = "Elite Crew", isBuiltIn = true),
        PetItem(id = 37, name = "Sultan", category = "Elite Crew", isBuiltIn = true),

        // Character Set 04: Work & Special Roles (38–47)
        PetItem(id = 38, name = "Ranger", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 39, name = "Mechanic", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 40, name = "Driver", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 41, name = "Chef", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 42, name = "Trainer", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 43, name = "Guard", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 44, name = "Doctor", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 45, name = "Engineer", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 46, name = "Pilot", category = "Work & Special", isBuiltIn = true),
        PetItem(id = 47, name = "Explorer", category = "Work & Special", isBuiltIn = true),

        // Character Set 05: Youth Kingz (48–57)
        PetItem(id = 48, name = "Neo", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 49, name = "Rex", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 50, name = "Zoro", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 51, name = "Ace", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 52, name = "Blade", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 53, name = "Drako", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 54, name = "Phoenix", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 55, name = "Scout", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 56, name = "Ronin", category = "Youth Kingz", isBuiltIn = true),
        PetItem(id = 57, name = "Shadow", category = "Youth Kingz", isBuiltIn = true)
    )

    val categories: List<String> = listOf(
        "All",
        "Royal Bosses",
        "Street Gangs",
        "Elite Crew",
        "Work & Special",
        "Youth Kingz",
        "Cats",
        "Bunnies",
        "Dogs",
        "Bears",
        "Frogs",
        "Foxes"
    )
}
