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
| Effects & Transform | 16 VFX effects with intensity controls, Position/Scale/Rotation/Opacity sliders, Blend modes |
| Transitions | 18 transitions (Fade, Dissolve, Crossfade, Zoom, Slide, Spin, Whip Pan, Warp, etc.) with duration control |
| Keyframes | Timeline keyframe interpolation engine (`KeyframeEngine`) supporting Linear, Ease In, Ease Out, Ease In-Out, and Cubic Bezier curves + Copy/Paste |
| Text & Captions | Styled text overlays, color swatches, text animations, SRT/VTT subtitle import & SRT export |
| Audio | Waveform extraction (`MediaCodec`), Volume & Fade In/Out sliders, Extract Audio to `A1`, Voiceover mic recorder, built-in offline WAV SFX generator (`Pop`, `Whoosh`, `Chime`, `Riser`, `Click`) |
| Timeline | Multi-track (`VIDEO`, `OVERLAY`, `TEXT`, `SUBTITLE`, `AUDIO`, `SFX`, `VOICEOVER`), pinch-to-zoom, edge/playhead/marker snapping with visual guide lines, track Mute/Lock/Hide |
| AI Studio | Planned roadmap tools marked **Coming Soon** (no cloud/model backend connected yet) |
| Export UI | MP4/MOV/WebM, H.264/H.265/AV1, 480p–4K, 24–120 fps settings + social presets (uses simulated export progress; full Media3 Transformer composition on roadmap) |

## Architecture

```
app/src/main/java/com/auriscut/app/
├── data/
│   ├── model/         Models.kt (Project, Track, Clip, ColorGrade, Keyframe, ExportSettings…)
│   └── repository/    ProjectRepository.kt (JSON), SettingsRepository.kt (DataStore)
├── engine/
│   ├── KeyframeEngine.kt   Keyframe timeline interpolation & easing curves
│   ├── MediaManager.kt     Media import, MediaMetadataRetriever probe, freeze frames, MediaCodec waveforms, WAV SFX synthesis
│   └── SubtitleParser.kt   SRT & WebVTT subtitle parser/serializer
├── navigation/
│   └── AURISNavGraph.kt    Compose Navigation routes
└── ui/
    ├── theme/              AURIScutTheme.kt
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
            ├── preview/    VideoPreviewView.kt (ExoPlayer + live overlays + safe zones)
            ├── timeline/   TimelineView.kt (multi-track Canvas timeline)
            └── panels/     ToolPanelContent.kt (Color, Effects, Text, Audio, Transform, Keyframes…)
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
git tag v1.9.0
git push origin v1.9.0
```
