# AURIScut — Play Cut Loader & Native Android Video Editor

## Play Cut Loader (`PlayCutLoader.kt`) — Tweakable Constants Reference

All timings, dimensions, and colors for `PlayCutLoader` are defined as top-level constants at the top of [`app/src/main/java/com/auriscut/app/ui/components/PlayCutLoader.kt`](app/src/main/java/com/auriscut/app/ui/components/PlayCutLoader.kt):

### 1. Layout & Typography Constants
| Constant | Value | Purpose |
|---|---|---|
| `PLAY_CUT_DEFAULT_ICON_SIZE_DP` | `52f` (`52.dp`) | Canvas box size (unclipped so split halves overflow naturally) |
| `PLAY_CUT_ROW_GAP_DP` | `12f` (`12.dp`) | Horizontal spacing between the 52dp icon and text |
| `PLAY_CUT_TEXT_SIZE_SP` | `20f` (`20.sp`) | Roboto Bold label & animated dot font size |

### 2. Theme-Aware Color Constants
| Constant | Hex | Purpose |
|---|---|---|
| `PlayCutLightIconColor` | `#1C1503` | Default icon color in Light theme |
| `PlayCutLightTextColor` | `#8A8578` | Label & pulsing dots color in Light theme |
| `PlayCutLightScreenBg` | `#ECEBE7` | Cut-line & shine background color in Light theme |
| `PlayCutDarkIconColor` | `#F2F2F2` | Default icon color in Dark theme |
| `PlayCutDarkTextColor` | `#8C8C8C` | Label & pulsing dots color in Dark theme |
| `PlayCutDarkScreenBg` | `#141414` | Cut-line & shine background color in Dark theme |

### 3. Icon Geometry Constants (760×760 Design Space)
| Constant | Value | Purpose |
|---|---|---|
| `PLAY_CUT_DESIGN_SIZE` | `760f` | Square design space scaled to the `52dp` Canvas box |
| `PLAY_CUT_CENTROID_X`, `PLAY_CUT_CENTROID_Y` | `(540f, 551f)` | Exact centroid of the play triangle & center of the `760×760` box |
| `PLAY_CUT_P1_X/Y`, `P2_X/Y`, `P3_X/Y` | `(413, 313)`, `(794, 551)`, `(413, 789)` | Play triangle vertices |
| `PLAY_CUT_FILLED_STROKE_WIDTH` | `44f` | Round-join stroke width on filled triangle for soft corners |
| `PLAY_CUT_OUTLINE_STROKE_WIDTH` | `18f` | Stroke width for draw-on (`0.00–0.50s`) and draw-off (`3.05–3.55s`) |
| `PLAY_CUT_CUT_LINE_STROKE_WIDTH` | `16f` | Diagonal cut line width in design units |
| `PLAY_CUT_ANGLE_DEG` | `133.6f` | Diagonal split angle in degrees |
| `PLAY_CUT_ORIGIN_X`, `PLAY_CUT_ORIGIN_Y` | `(638.7f, 464.3f)` | Point through which the `133.6°` cut line passes |
| `PLAY_CUT_DIR_U_X`, `PLAY_CUT_DIR_U_Y` | `(-0.6894f, 0.7246f)` | Unit direction vector `u` along the `133.6°` diagonal cut |

### 4. Animation Timeline Constants (3.6s Loop)
| Stage | Constants | Values | Description |
|---|---|---|---|
| **Loop** | `PLAY_CUT_LOOP_DURATION_S` / `STATIC_REDUCED_MOTION_TIME_S` | `3.6f` / `2.7f` | Full loop duration & static reduced-motion frame |
| **1. Draw-on** | `PLAY_CUT_DRAW_ON_START_S` .. `END_S` | `0.00f` .. `0.50f` | Outline stroke draws from first vertex (`easeOutCubic`) |
| **2. Fill pop** | `PLAY_CUT_FILL_FADE_IN_START_S` .. `END_S`<br>`PLAY_CUT_POP_SCALE_START_S` .. `END_S` (`FROM`) | `0.40f` .. `0.70f`<br>`0.40f` .. `0.90f` (`0.86f -> 1.0f`) | Fill fades `0 -> 1`; icon scales `0.86 -> 1.0` with `backEase` |
| **3. Cut line** | `PLAY_CUT_LINE_DRAW_START_S` .. `END_S`<br>`PLAY_CUT_LINE_FADE_START_S` .. `END_S` | `1.00f` .. `1.30f`<br>`1.35f` .. `1.60f` | 16-unit background-colored line draws along diagonal (`easeInOutCubic`), clipped to triangle, then fades out |
| **4. Shear split** | `PLAY_CUT_SPLIT_START_S` .. `END_S`<br>`MAX_SLIDE` / `MAX_ROT_DEG` | `1.20f` .. `1.75f`<br>`130f` / `±9f°` | Halves A & B slide in opposite directions (`easeOutCubic`) up to `130` units and rotate `±9°` around centroid |
| **5. Snap back** | `PLAY_CUT_SNAP_START_S` .. `END_S`<br>`OVERSHOOT` / `MIN_CLAMP_OFFSET` | `1.85f` .. `2.25f`<br>`1.9f` / `-14f` | Halves return with strong `backEase(1.9)`, crossing up to `-14` units |
| **6. Impact pulse** | `PLAY_CUT_IMPACT_START_S` .. `END_S` (`BOOST`) | `2.15f` .. `2.50f` (`+0.06f`) | Whole icon scales `+6%` and back via half-sine |
| **7. Shine** | `PLAY_CUT_SHINE_START_S` .. `END_S`<br>`WIDTH` / `SKEW_DEG` / `PEAK_ALPHA` | `2.40f` .. `3.00f`<br>`120f` / `20f°` / `0.50f` | Skewed vertical band sweeps left-to-right (`easeInOutCubic`), `50%` surface background color |
| **8. Exit** | `PLAY_CUT_EXIT_FILL_START_S` .. `END_S`<br>`EXIT_SCALE_START_S` .. `END_S` (`TO`)<br>`DRAW_OFF_START_S` .. `END_S` | `3.00f` .. `3.30f`<br>`3.00f` .. `3.50f` (`0.90f`)<br>`3.05f` .. `3.55f` | Fill fades out, icon scales to `0.90`, outline draws away from start point (`easeInOutCubic`) to invisible |
| **5. Text dots** | `PLAY_CUT_DOT_CYCLE_S` / `PEAK_FRACTION`<br>`DOT_0/1/2_DELAY_S` | `1.4f` / `0.30f`<br>`0.0f`, `0.2f`, `0.4f` | Three dots pulse opacity `0.2 -> 1.0 -> 0.2` |

### Usage
```kotlin
PlayCutLoader(
    modifier = Modifier,
    text = "Searching YouTube",
    iconSize = 52.dp,
    accentColor = null // Optional override for iconColor
)
```

---

## Build Steps

```bash
# Build Debug APK
gradle assembleDebug

# Build Signed Release APK
gradle assembleRelease
```
