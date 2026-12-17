# Emote Asset Replacement Guide (Pets On Screen)

The Cinematic Emote Engine is fully data-driven and decoupled from final artwork. Every emote lives under:

```
app/src/main/assets/emotes/<emote_id>/
  ├── timeline.json
  ├── frames/
  │   └── (*.png / *.webp transparent animation frames)
  └── audio/ (optional .wav or .ogg overrides)
```

## 1. Replacing Placeholder Frames for "Billionaire's Command"

Current placeholder frames live in `app/src/main/assets/emotes/billionaires_command/frames/`.
All replacement images **must have transparent backgrounds (`RGBA` PNG or lossy/lossless alpha WebP)**.

| Sequence File Pattern | Timeline Window | Purpose | Recommended Dimensions |
| --- | --- | --- | --- |
| `sheru_command_01..04.png` | `0–3s` | Sheru Bhai raises his hand & signals helicopter | `256x256` (or `512x512`) |
| `sheru_idle_watch_01..02.png` | `3–13s` | Sheru Bhai standing & watching arrival | `256x256` |
| `sheru_receive_01..03.png` | `13–16s` | Sheru Bhai reaching/receiving ceremonial gift | `256x256` |
| `sheru_victory_01..04.webp` | `16–20s` | Royal victory pose (WebP transparent sequence) | `256x256` |
| `heli_body_01..02.png` | `2–20s` | Black-and-gold VIP helicopter fuselage | `512x270` |
| `heli_rotor_01..04.png` | `2–20s` | Spinning main rotor blur / blades | `512x108` |
| `panther_walk_01..04.png` | `8–13s` | Black panther assistant walking toward Sheru Bhai | `256x256` |
| `panther_present_01..03.png` | `13–19.5s` | Assistant bowing & presenting golden accessory | `256x256` |
| `gold_accessory_01..03.png` | `13–20s` | Golden ceremonial crown / trophy | `192x192` |

### Quick Drop-In Replacement (Zero Code Changes)
1. Export transparent PNG or WebP frames facing **RIGHT** (default `sideDir = +1` lands right of Sheru Bhai; engine flips automatically when mirrored near the right edge).
2. Overwrite the files in `app/src/main/assets/emotes/billionaires_command/frames/` keeping the filenames referenced in `timeline.json` (or update `assetSequence` and `frameFps` in `timeline.json` if you add more frames!).
3. Keep individual frame dimensions reasonable (`<= 512 px`) so `EmoteAssetCache` stays well within its bounded 6 MB sliding lookahead cache.

## 2. Customizing Timing, Motion, Particles & Audio in `timeline.json`

- **Device-Independent Coordinates:** Keyframes resolve `x = screenXWeight * W + petXWeight * petCenterX + sideDir * dxDp * density` and `y = screenYWeight * H + petYWeight * petGroundY + dyDp * density`.
- **Easing:** `LINEAR`, `EASE_IN`, `EASE_OUT`, `EASE_IN_OUT`, `OVERSHOOT`, `BOUNCE_OUT`.
- **Slow Motion:** Add objects to `timeSegments` (e.g., `16000..20000` at `timeScale: 0.45`).
- **Particles:** Configure `DUST`, `WIND`, `SMOKE`, `SPARK`, `GOLDEN_AURA`, `MONEY_RAIN`, or `GOLD_COIN` emitters with `zIndex`, spawn rates, velocity ranges, and gravity.
- **Audio Overrides:** To replace built-in synthesized WAV sound cues, place `.wav` or `.ogg` files under `audio/` and add `"assetPath": "audio/helicopter.ogg"` to the matching entry in `audioCues`.

## 3. Adding Future Emotes for Sheru Bhai

1. Create `app/src/main/assets/emotes/<new_emote_id>/timeline.json` with `"allowedPetIds": [8]`.
2. Add an `EmoteCatalogEntry` to `EmoteCatalog.entries` in `EmoteTimelineParser.kt`.
