# Pets On Screen — Complete Architecture, Character & Animation Guide

**App Name:** Pets On Screen  
**Package ID:** `com.petsonscreen.app`  
**Platform:** Android (Kotlin + Jetpack Compose, Min SDK 26 / Target SDK 36)

---

## 1. Big-Picture Overview: How the App Works

**Pets On Screen** is an interactive Android Shimeji (desktop companion) app. It brings animated characters to life in **two synchronized ways**:

1. **In-App Playground Mode (`LivePetPlaygroundStage` / `InAppPetOverlay`):**  
   Runs directly inside the Jetpack Compose UI (on the Intro Carousel, the Pet Detail preview stage, and across the app whenever the system overlay permission is not yet granted).
2. **Floating System Overlay Mode (`PetOverlayService`):**  
   Once the user grants **Display over other apps** (`SYSTEM_ALERT_WINDOW`), a foreground Android service draws the same companions inside floating `WindowManager` windows so they walk, climb, jump, and react **on top of every other app and the home screen**.

Both modes share the **exact same physics engine** (`MascotInstance`), **same sprite loader** (`PetSpriteCache`), and **same live state repository** (`PetPreferencesRepository`).

---

## 2. How Characters Are Created & Loaded

### A. The 46-Frame Shimeji Sprite Format
Every character in **Pets On Screen** is built from a **46-frame PNG sprite pack** (`shime1.png` through `shime46.png`):

- **Dimensions:** `128 × 128 px` transparent PNGs.
- **Default Orientation:** All sprites are drawn **facing left** by default. When a character walks, jumps, or is dragged to the right, the renderer flips the image horizontally (`scaleX = -1f`) instead of storing duplicate right-facing images—cutting asset size in half.
- **Built-In Storage Location:** `app/src/main/assets/pets/<petId>/shime1.png ... shime46.png`.

### B. Built-In Companion Roster (`BuiltInPets`)
The app ships with **7 built-in characters**, organized by category:

| Pet ID | Name | Category | Default Roster Slot |
| :---: | :--- | :--- | :---: |
| `1` | **Mochi** | Cats | Slot 01 |
| `2` | **Smokey** | Cats | — |
| `3` | **Bun** | Bunnies | Slot 02 |
| `4` | **Biscuit** | Dogs | — |
| `5` | **Bao** | Bears | Slot 03 |
| `6` | **Kero** | Frogs | — |
| `7` | **Foxy** | Foxes | — |

### C. Importing Custom Characters (`.zip` Packs)
Users can also import custom Shimeji `.zip` packs (`PetPreferencesRepository.importShimejiZip`):
1. The app assigns a new ID starting at `1001+` and derives the pet's display name from the ZIP filename.
2. It scans the ZIP entries for PNG files matching `shime1.png`–`shime46.png` (ignoring spaces/underscores and folder nesting).
3. Frames are written into app-private storage at `filesDir/pets/data_<id>/shime1.png ... shime46.png`.
4. If a custom pack is missing some frames, the importer automatically fills missing slots using `shime1.png` (or the first valid PNG found) so animations never crash.

### D. Caching & Vector Fallback (`PetSpriteCache`)
Loading PNG files from disk 33 times per second would lag, so `PetSpriteCache` maintains two thread-safe `ConcurrentHashMap` caches keyed by `"${petId}_${frameIndex}"`:
- **`bitmapCache` (`android.graphics.Bitmap`):** Used by the native `Canvas` in `PetOverlayService`.
- **`composeCache` (`androidx.compose.ui.graphics.ImageBitmap`):** Used by Compose `Canvas` in `PetSpriteFrame`.

If a frame fails to decode, `PetSpriteCache` falls back to `shime1.png`, and if that is unavailable, `renderFallbackBitmap()` procedurally draws a clean vector mascot (ears, head, body, collar, and eyes with frame-based vertical bobbing) tinted to the pet's palette.

---

## 3. How Movements & Physics Work (`MascotPhysics.kt`)

All movement, gravity, wall climbing, and touch reactions live inside `MascotInstance` in `MascotPhysics.kt`.

### A. The 30 ms Game Loop
- Both the Compose stage and `PetOverlayService` tick every **`30 ms` (`TICK_MS = 30L`, ~33.3 FPS)**.
- On each tick, `MascotInstance.tick(playgroundWidth, playgroundHeight, spriteSize, speed)` calculates movement using:
  - `speedMultiplier = speed + 0.9f` (controlled by the **Movement Speed** slider from `1.0×` to `5.0×`).
  - `dirSign = if (facingRight) +1f else -1f` so horizontal deltas automatically match the direction the pet is facing.

### B. Screen Bounds & Edge Overhang
`MascotInstance.computeBounds()` calculates a playground bounding box with natural Shimeji overhang:
- **Left edge (`minX`):** `-spriteSize / 3` (lets 1/3 of the sprite peek off the left edge).
- **Right edge (`maxX`):** `playgroundWidth - spriteSize + (spriteSize / 3)`.
- **Top edge (`minY`):** `-spriteSize / 3` (ceiling overhang).
- **Floor (`maxY`):** `playgroundHeight - spriteSize` (keeps feet resting cleanly on the bottom edge).

### C. Dragging, Flinging & Gravity
1. **Touch Down (`startDrag`):** Clears fling velocity and enters `DRAGGING` state.
2. **Touch Move (`dragBy`):** Moves the pet directly by `(dx, dy)` clamped inside bounds and flips `facingRight` whenever horizontal drag exceeds `1.5 px`.
3. **Touch Release (`endDrag`):** Measures release velocity via Android `VelocityTracker`:
   - **Tap (`< 6 dp` movement and `< 400 ms`):** Cancels drag and opens the floating **Quick Menu (`Home | Settings`)** directly above the pet (auto-dismisses after 5 seconds).
   - **Normal Drop (`<= 600 px/s`):** Enters `FALLING` state until the pet lands on the floor and bounces.
   - **Fast Fling (`> 600 px/s`, `FLING_THRESHOLD_PX_PER_SEC`):** Enters `FLINGING` state (velocity capped at `±4500 px/s`) with:
     - Exponential air drag: `0.08f.pow(dt)`
     - Gravity pull: `+900f * dt` downward acceleration
     - **Smart Edge Catching:** Hitting the left/right wall transitions to `CLIMB`; hitting the ceiling transitions to `CLIMB_CEILING`; hitting the floor transitions to `BOUNCE`; slowing below `120 px/s` mid-air transitions to `FALLING`.

---

## 4. How Frame-by-Frame Animations Work

Animations are defined as lists of **`SpriteStep(frameIndex, dx, dy, durationTicks)`** objects:
- `frameIndex`: 0-based sprite index (`0..45`, corresponding to `shime1.png`–`shime46.png`).
- `dx`, `dy`: Base pixel displacement per tick while that frame is displayed.
- `durationTicks`: Number of 30 ms ticks to hold that frame before advancing to the next step.

### Complete State & Sprite Mapping (19 States)

| State | Behavior & Transitions | Sprite Frames Used (0-based) |
| :--- | :--- | :--- |
| `STAND` | Stands idle for 150 ticks, then walks | `0` |
| `WALK` | Walks left/right for 10–70 ticks; at walls randomly climbs or turns around; transitions to random idle | `0, 1, 0, 2` |
| `FALLING` | Falls (`dy = +15`) until hitting the floor, then transitions to `BOUNCE` | `3` |
| `BOUNCE` | Brief squash/landing recovery (16 ticks total), then walks | `17, 18` |
| `CLIMB` | Climbs up left or right screen edge (50–350 ticks); reaches ceiling → `CLIMB_CEILING`, or jumps off wall | `13, 11, 12` |
| `CLIMB_CEILING` | Crawls across the top edge (30–200 ticks); descends walls or drops (`FALLING`) | `24, 22, 23` |
| `DESCEND` | Climbs down left or right edge; at floor either climbs again or walks | `13, 11, 12` |
| `JUMP` | Diagonal leap (`dx = 10, dy = -1`) for 24–48 ticks; latches onto walls/ceiling if hit | `21` |
| `CREEP` | Low sneaky crawl along the floor (60–140 ticks) | `19, 20` |
| `TRIPPING` | Stumbles forward along the floor before recovering | `18, 17, 19` |
| `SIT` | Classic seated rest pose | `10` |
| `SIT_WITH_LEGS_DOWN` | Seated with legs down | `30` |
| `SIT_AND_LOOK_UP` | Seated looking upward | `25` |
| `SIT_AND_DANGLE_LEGS` | Alternates sitting and dangling legs (`5×` loop) | `30, 31` |
| `WINK` | Cute blink/wink sequence | `14, 16, 14` |
| `SPECIAL` / `SPECIAL2` | Expressive multi-frame signature idle animations | `0, 37–40` / `41–45` |
| `DRAGGING` | Wiggling suspended pose while user drags the pet | `6, 4, 5, 7, 5, 4` |
| `FLINGING` | Mid-air tumbling pose during high-speed throw | `7` |

---

## 5. How the App Works End-to-End

### A. State & Persistence (`PetPreferencesRepository` & `MainViewModel`)
- `PetPreferencesRepository` is a singleton backed by `SharedPreferences` (`pets_on_screen_prefs`) and exposes reactive `StateFlow<PetAppPreferences>` and `StateFlow<CommandEvent?>`.
- Because it registers an `OnSharedPreferenceChangeListener`, changes made in the UI (`MainViewModel`) are immediately reflected in the background `PetOverlayService` (and vice versa, such as when the user taps **Hide/Show** or **Stop** from the notification).
- Persisted fields:
  - `onboarded`, `enabled`, `petsHidden`
  - `numberOnScreen` (`1..6` simultaneous pets)
  - `size` (`1.0×..2.6×`, base size `76 dp` in overlay / `68 dp` in-app)
  - `speed` (`1.0×..5.0×`)
  - `timeChange` (`1..60 min` automatic companion rotation timer)
  - `slots` (9-slot Companion Roster array, defaulted to `[1, 3, 5, null, ... ]`)
  - `imported` custom pet list & `conversation` (last 20 command turns)

### B. User Journey & Screens
1. **Splash (`SplashScreen`):** Shows the custom logo, serif title, and animated progress bar (`1.2s`), routing either to Intro (first launch) or directly to Home.
2. **Intro (`IntroCarouselScreen`):** 3-page `HorizontalPager` with live non-interactive pet previews. Tapping **Start** or **Skip** marks onboarding complete, requests `POST_NOTIFICATIONS` (Android 13+), and prompts to enable **Display over other apps** if not yet granted.
3. **Home (`HomeScreen`):**
   - **Master Switch Card:** Turns companions on/off and displays live mode (*Floating over all apps*, *Roaming inside app*, *Hidden*, or *Resting*).
   - **Active Companions Picker:** Selects how many companions (`1`–`6`) appear on screen at once from the filled roster slots.
   - **Hide/Show Toggle:** Temporarily hides active pets without disabling the service.
   - **3×3 Companion Roster Grid:** 9 numbered slots (`01`–`09`). Tapping an empty slot opens **Collection** in slot-picker mode; tapping a filled slot opens **Pet Detail**.
4. **Collection (`CollectionScreen`):** Filterable by category (`All`, `Cats`, `Bunnies`, `Dogs`, `Bears`, `Frogs`, `Foxes`, plus `My Pets` when custom packs exist) and paginated at 12 pets per page.
5. **Pet Detail (`PetDetailScreen`):** Hosts an interactive `380 dp` `LivePetPlaygroundStage` so users can drag, toss, and test a companion before adding/removing it from the Home roster.
6. **Settings (`SettingsScreen`):**
   - Sliders for **Movement Speed**, **Companion Scale**, and **Rotation Interval**.
   - **Companion Commands:** Users type or tap **Talk** (Android `SpeechRecognizer` using runtime `RECORD_AUDIO` permission) to command pets (`walk`, `jump`, `sit`, `hide`, `show`, `home`, `collection`, `settings`). Commands broadcast a `CommandEvent` to all active mascots and trigger a spoken `TextToSpeech` confirmation.

### C. Background Overlay Lifecycle (`PetOverlayService` & `BootReceiver`)
- **Foreground Service:** Declared with `android:foregroundServiceType="specialUse"` (`AndroidManifest.xml`), keeping companions alive across apps with a silent low-importance notification offering **Show/Hide** and **Stop** quick actions.
- **Screen-Off Optimization:** Listens to `ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON`, and `ACTION_USER_PRESENT` so the `30 ms` tick loop pauses automatically when the screen turns off to save battery.
- **Auto-Rotation:** A scheduled `reshuffleRunnable` swaps which pets from the 9-slot roster are currently active every `timeChange` minutes.
- **Boot & Update Restore:** `BootReceiver` listens for `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` and restarts `PetOverlayService` automatically if companions were left enabled.

---

## 6. Key Source File Map

| Component | File Path |
| :--- | :--- |
| App Entry, Navigation & TTS | `app/src/main/java/com/petsonscreen/app/MainActivity.kt` |
| State & Command Handling | `app/src/main/java/com/petsonscreen/app/viewmodel/MainViewModel.kt` |
| Persistence & ZIP Importer | `app/src/main/java/com/petsonscreen/app/data/PetPreferencesRepository.kt` |
| Models & Built-in Roster | `app/src/main/java/com/petsonscreen/app/model/PetModels.kt` |
| 19-State Physics & Steps | `app/src/main/java/com/petsonscreen/app/engine/MascotPhysics.kt` |
| Sprite Loader & Fallback | `app/src/main/java/com/petsonscreen/app/sprites/PetSpriteCache.kt` |
| Compose Interactive Stage | `app/src/main/java/com/petsonscreen/app/ui/components/PetSpriteStage.kt` |
| Floating Window Service | `app/src/main/java/com/petsonscreen/app/service/PetOverlayService.kt` |
| Boot / Update Receiver | `app/src/main/java/com/petsonscreen/app/service/BootReceiver.kt` |
| Screens | `app/src/main/java/com/petsonscreen/app/ui/screens/*.kt` |
| Theme & Local Fonts | `app/src/main/java/com/petsonscreen/app/ui/theme/Theme.kt` |
