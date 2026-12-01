# AURIScut

> **A complete Android multitrack video editor** — built with Kotlin, Jetpack Compose, and Media3.

![Android](https://img.shields.io/badge/Android-8.0%2B-green?logo=android)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-blue?logo=kotlin)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-purple?logo=jetpack-compose)

---

## Features

| Category | Tools |
|---|---|
| Video Editing | Trim edges, Split at playhead, Duplicate, Delete & Ripple Delete, Close Gaps, Freeze Frame, Replace Media, Speed (`0.25x`–`4x`), Reverse flag, Rotate 90°, Flip H/V |
| Color Grading | 8 Presets (Vivid, Cinema, Golden, Arctic, Vintage, Mono, Moody, Crisp), Auto Color, Reset, Hold-to-Compare, Brightness, Contrast, Saturation, Exposure, Temp, Tint, Highlights, Shadows, Sharpen, Fade, Vignette, Grain |
| Effects & Motion Blur | CapCut-Pro Motion Blur Studio (1-tap toolbar button, Strength/Direction/Shutter/Smoothness/Zoom/Blend tabs, Before/After split & Hold-to-Compare, keyframeable Blur Strength/Angle/Zoom, Speed Sensitivity, Copy/Paste between clips, `MB` timeline badge, OpenGL ES 2.0 `MotionBlurGlEffect` export shader) + 23 categorized VFX (`Motion`, `Cinema`, `Glitch`, `Retro`) |
| Transitions | 18 transitions (Fade, Dissolve, Crossfade, Zoom, Slide, Spin, Whip Pan, Warp, etc.) with duration control |
| Keyframes | Timeline keyframe interpolation engine (`KeyframeEngine`) supporting Linear, Ease In, Ease Out, Ease In-Out, and Cubic Bezier curves + Copy/Paste |
| Text & Captions | 200 font styles + `.ttf`/`.otf` font import, styled captions with active-word highlight & saved presets, SRT/VTT import & export |
| Audio | High-density vertical waveforms, Song Search & YouTube audio import, Volume & Fade In/Out sliders, Extract Audio to `A1`, Voiceover mic recorder, built-in offline WAV SFX generator |
| Themes & UI | 5 clean Studio Themes (`Midnight`, `Daylight`, `Ember`, `Forest`, `Nordic`), timeline-capped bottom sheets, and hold-to-open Project Actions Bottom Sheet |
| Timeline | Multi-track (`VIDEO`, `OVERLAY`, `TEXT`, `SUBTITLE`, `AUDIO`, `SFX`, `VOICEOVER`), pinch-to-zoom, edge/playhead/marker snapping with visual guide lines, track Mute/Lock/Hide |
| Export & Share | Media3 Transformer MP4/MOV/WebM export (480p–4K, 24–120 fps), Background Foreground Service notification with progress & Cancel, and CapCut-style Export Completion screen with embedded ExoPlayer preview, Save to Device (`Movies/AURIScut`), Save As, Quick Share, Compress, Convert, and Edit Again |

## Architecture

```
app/src/main/java/com/auriscut/app/
├── data/
│   ├── model/         Models.kt (Project, Track, Clip, ColorGrade, Keyframe, ExportSettings…)
│   └── repository/    ProjectRepository.kt (JSON), SettingsRepository.kt (DataStore), AudioSearchRepository.kt
├── engine/
│   ├── KeyframeEngine.kt   Keyframe timeline interpolation & easing curves
│   ├── MediaExportEngine.kt Media3 Transformer video/audio/VFX/motion-blur export
│   ├── MediaManager.kt     Media import, MediaMetadataRetriever probe, freeze frames, MediaCodec waveforms, WAV SFX synthesis
│   └── SubtitleParser.kt   SRT & WebVTT subtitle parser/serializer
├── service/
│   └── BackgroundExportService.kt Foreground service with live progress notification & cancel action
├── navigation/
│   └── AURISNavGraph.kt    Compose Navigation routes
└── ui/
    ├── theme/              AURIScutTheme.kt (5 studio themes)
    ├── components/         StudioBottomSheet.kt (timeline-capped bottom sheet system)
    └── screens/
        ├── home/           HomeScreen + HomeViewModel
        ├── projects/       ProjectsScreen (All / Drafts / Archived / Trash)
        ├── media/          MediaLibraryScreen
        ├── templates/      TemplatesScreen
        ├── ai/             AIStudioScreen
        ├── settings/       SettingsScreen
        ├── export/         ExportScreen
        └── editor/
            ├── EditorScreen.kt + EditorViewModel.kt (40-step undo/redo, autosave)
            ├── preview/    VideoPreviewView.kt (ExoPlayer + live VFX/motion blur + safe zones)
            ├── timeline/   TimelineView.kt (multi-track Canvas timeline & crisp audio waveforms)
            ├── sheets/     EditorSheets.kt (Export, Project Settings, Captions, Song Search, Pickers)
            └── panels/     ToolPanelContent.kt (Motion Blur Studio, Effects, Color, Text, Audio, Transform, Keyframes…)
```

## Build & Release

```bash
# Debug APK
./gradlew assembleDebug

# Release APK (unsigned)
./gradlew assembleRelease
```

Pushing commits to `main` or pushing a `v*` tag triggers [`.github/workflows/release.yml`](.github/workflows/release.yml) to build both APKs and publish a GitHub Release on `v*` tags:

```bash
git tag v2.0.1
git push origin v2.0.1
```
