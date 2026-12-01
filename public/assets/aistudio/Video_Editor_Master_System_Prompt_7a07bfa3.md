# Advanced Video Editing Engine — Master Development Prompt

Upgrade my existing video editing app by implementing a complete professional Text & Subtitle Engine, Transition Engine, Color Grading Engine, Visual Effects Engine, Motion & Keyframe Animation Engine, Motion Tracking Engine, and AI Video Processing systems.

Do not create fake UI, static demos, placeholder buttons, or visual-only tools. Every implemented tool must have actual processing logic, state management, timeline behavior, preview rendering, project serialization, undo/redo and export integration.

## Core requirements
- Inspect the existing codebase, platform, timeline, preview renderer, export engine and project data before modifying it.
- Extend existing architecture; do not unnecessarily rewrite or remove working features.
- Modular engines: Text/Subtitles, Transitions, Color, VFX, Motion/Keyframes, Tracking, AI Processing, Preview, Export, Presets, Project History.
- Non-destructive edits, editable parameters, reset, copy/paste, undo/redo, validation, error handling and project save/load.
- Preview and export must reproduce the same editing parameters as closely as supported.

## Text & subtitle engine
Implement editable text layers: add/edit/duplicate/delete, move, resize, rotate, opacity, alignment, font/font import, weight, size, color, position, duration, timing, keyframes, style copy/paste and custom templates.

### Background box
Color or gradient, opacity, padding, corner radius, dimensions, position, border/thickness/color, shadow and blur. Dynamically resize with text. Render in preview and export.

### Gradient text
Linear and supported radial gradients, multiple stops, stop positions, angle, opacity, intensity and presets.

### Text mask
Video/image/gradient source inside text; source position, scale, rotation, opacity, feather and inversion where supported. Animate and export the composite; do not fake a mask.

### Typography
Letter spacing/tracking, word spacing where supported, line spacing, alignment, wrapping, width, padding and scaling. Prevent clipping.

### Text curve
Arc/circle/reverse curve, radius, direction, angle, character spacing, position and alignment. Render characters correctly along the path.

### Text animations
Editable presets: fade, slide, zoom, bounce, shake, typewriter, blur reveal, glitch, rotate, pop, elastic, scale, mask reveal, wipe and flip where supported. Controls include duration, delay, intensity, direction, easing, repeat/loop, entry and exit.

Typewriter: characters/words mode, speed, delay, cursor and blinking, reverse, pauses and timeline synchronization.

Shake: intensity, axes, rotation, frequency, duration, randomness and direction.

Bounce: height, speed, count, scale, rotation, elasticity, easing and duration.

Reveal: directional, center outward/inward, mask, blur and scale; controls for duration, direction, feather, easing and shape.

### Text templates
Categories: Minimal, Cinematic, Gaming, Social, Subtitle, News, Intro, Outro, Typography, Neon, Vintage and Modern. Preview/apply/edit/favorite/save/delete. Keep templates editable, not flattened.

### Subtitle formats
- SRT import/export: parse timing/text/multiline, validate, convert to project time, create timeline clips, split/merge, global timing offset, styling and export/render.
- ASS/SSA: read events, timing, styles, basic positioning/formatting; preserve supported styles and report unsupported features instead of silently dropping them.
- TXT import: split lines/sentences/paragraphs, distribute timing automatically, then permit manual timing edits.
- Workflow: select file, validate, preview/count/warnings, confirm, create timeline clips, edit and export.

## Transition engine
Implement real clip-to-clip transitions: Fade, Dissolve, Zoom, Spin, Blur, Glitch, Swipe, Push, Wipe, Mask, Flash, Shake, RGB, Whip Pan, Motion and 3D where supported.

Transitions connect adjacent clips, handle clip boundaries/overlap, render both clips, have editable progress/duration, preview/export and remain removable/editable. Duration slider/numeric entry, frame/time units, valid overlap strategy and boundary validation.

Curves: Linear, Ease In, Ease Out, Ease In-Out, Smooth, custom Bezier. Curves affect actual progress interpolation.

Presets: Basic, Cinematic, Motion, Glitch, Blur, 3D, Light, Social and Creative. Preview, favorite, save, apply to selected cuts/all valid cuts.

Preview player: clip A, progress, clip B, play/pause/restart, duration and intensity. Implement transitions as real blending, masking, compositing or transforms, not decorative overlays.

## Color grading
Non-destructive controls: Exposure, Brightness, Contrast, Highlights, Shadows, Whites, Blacks, Saturation, Vibrance, Temperature, Tint. Sliders, numerical values, reset, optional keyframes and preview/export.

Vibrance: selectively enhance less-saturated colors. Temperature/tint: valid white balance adjustments.

HSL color ranges (Red, Orange, Yellow, Green, Cyan, Blue, Purple, Magenta): hue, saturation and lightness.

Color curves: master and individual RGB curves, editable points, interpolation, reset and presets. RGB channel control for shadows/midtones/highlights.

Color wheels: shadows, midtones, highlights, global where supported; balance, intensity, luminance and reset.

LUTs: import/validate/parse `.cube`, preview, intensity, apply/remove, save presets. LUT categories: Cinematic, Warm, Cool, Vintage, Film, Neutral, Gaming, Nature, Portrait.

Before/after: toggle, split and hold-to-compare at identical frame/crop.

Color match: reference/target clip selection, analysis, supported adjustment calculation, preview, intensity, apply/cancel. Do not fake matching with a preset.

Skin-tone protection: supported detection/range, intensity, preview/reset.

Selective color: range, hue, saturation, brightness, boundaries and feather.

HDR: only claim HDR if pipeline supports HDR color spaces and output. Include compatibility validation and warnings; never label SDR as HDR.

Presets: apply, preview, intensity, save, rename, delete, favorite, copy settings to other clips.

## Visual effects engine
Real-time, editable, stackable where supported. Implement Warp, Ripple, Wave, Pixelation, Mosaic, Cartoon, Sketch, Film Burn, Dust, Rain, Snow, Fog, Particles, Lens Distortion and Color Shift.

Controls:
- Warp: strength, direction, frequency, position, scale and animation.
- Ripple: strength, frequency, speed, radius, center and direction.
- Wave: amplitude, frequency, speed, direction, phase and intensity.
- Pixelation: pixel size and intensity.
- Mosaic: block size, mask, position, feather and tracking where available.
- Cartoon: edge strength, color simplification, intensity, detail and contrast.
- Sketch: edge strength, pencil intensity, detail, contrast and brightness.
- Film Burn: intensity, duration, position, color, blend and animation.
- Dust: density, size, speed, opacity, direction and seed.
- Rain: density, drop size, speed, wind and intensity.
- Snow: density, particle size, speed, direction, wind and supported depth.
- Fog: intensity, density, position, color and movement.
- Particles: density, size, velocity, direction, lifetime, opacity, color and animation.
- Lens distortion: intensity, radius, center, barrel/pincushion/fisheye where supported.
- Color shift: hue/RGB shift, intensity and keyframes.

Effects stack: add/reorder/disable/enable/adjust/delete/duplicate/copy/paste/save stacks. Define a predictable processing order. Each effect has real processing logic and export integration.

## Motion & keyframes
Animatable properties: position X/Y, scale X/Y, rotation, opacity, anchor, volume, color, effect intensity, text/mask and supported motion properties.

Workflow: select layer, property, position playhead, add keyframe, change value, add later keyframe, preview interpolated motion. Store real data, not just markers.

Timeline: keyframe markers, selected markers, playhead, property tracks, navigation, delete, move, copy/paste.

Graph editor: Linear, Ease In, Ease Out, Ease In-Out, custom Bezier; select keyframes, edit handles, interpolation, preview and reset.

Motion presets: Shake, Zoom, Bounce, Slide and Spin. Presets create editable data; adjust duration, intensity, direction, speed, start/end, easing and repeat.

Custom easing: valid interpolation functions, including cubic Bezier.

Velocity editor: velocity points, speed, acceleration/deceleration, smooth/custom curves and reset. Graph changes affect actual motion or speed.

Motion tracking: select clip/target, tracking region, analyze frames, review track, manual corrections, apply to text/stickers/overlays/effects, preview/export. Persist actual tracking data.

Auto tracking: faces, objects or selected regions; start/end/direction/confidence/manual correction/reanalysis. Manual keyframe fallback if unavailable.

Camera simulation: pan, zoom, shake, dolly via real transforms and keyframes.

3D transform where supported: perspective, X/Y/Z rotation, depth, position, scale. If only 2D exists, label a 2D perspective fallback honestly.

Keyframe copy/paste: selected properties, other layers, relative timing where applicable, ranges.

Keyframe presets: save/rename/delete/apply/preview/intensity/categories.

Motion blur: actual motion vectors or temporal sampling where supported; shutter/intensity/samples/direction/keyframes. Label limitations honestly.

Motion path: custom path drawing, points, position keyframes, interpolation, smoothing, speed, direction and preview.

Loops: repeat, loop, ping-pong, duration/count/range.

Beat animation: analyze audio, detect beats where supported, create editable markers, manual correction, apply animation, intensity/interval/style. Clearly distinguish analyzed beats from manually created markers.

## AI features
AI captions: speech recognition, transcription, timestamps, subtitle creation/editing/styling/language/export. Workflow: select clip, language, process with status, edit, add timeline captions, export/render.

Audio denoise: analyze noise, reduction, preview, intensity, voice preservation and reset. Use actual processing.

AI motion tracking: target selection, detection, tracking, confidence, corrections and persistence; manual keyframe fallback.

AI video enhancement: genuine upscaling, denoise, sharpening, supported deblur/interpolation, detail enhancement, preview, progress, cancellation and quality settings. Clearly distinguish AI enhancement from ordinary scaling/sharpening.

## Cloud collaboration — later
Future architecture for project storage, backup, version history, sharing, permissions, collaborative editing, media sync, conflict detection and restore. Do not simulate cloud functionality; disable or label unavailable without a backend.

## Marketplace — later
Future asset marketplace for templates, transitions, effects, LUTs, motion presets and sound effects. Preview, download, install, update, delete, favorites, metadata and compatibility. Do not fake purchasing.

## Mobile UI
Clean, mobile-first, avoid overcrowding.

Top bar: Back, project name, undo, redo, settings and export.
Preview: video canvas, fit, zoom and fullscreen.
Playback: previous frame, play/pause, next frame and timecode.
Timeline: video, text, subtitle, audio, overlay/effect tracks, keyframes, transitions and playhead.
Bottom toolbar: Edit, Text, Audio, Effects, Motion, Color, Layers.

Interaction: tap select, double tap edit where suitable, long-press context menu, drag, pinch timeline zoom, swipe panels, frame scrubbing and context-sensitive panels. Tool panel includes name, preview, controls, advanced controls, reset, apply and cancel.

Desktop: keyboard shortcuts, mouse drag/wheel zoom, multiselect, context menu, floating panels where useful, larger workspace and precision controls.

## Project data
Persist project settings, tracks, text/subtitles, effects, transitions, keyframes, motion paths, tracking, grading, LUT references, assets, timings, transforms and presets.

Implement autosave, save/load, recovery, undo/redo, backup and versioning where appropriate. Avoid edit loss.

## Performance & rendering
Preview resolution scaling, full-resolution export, frame/render caching, acceleration where supported, CPU fallback, memory management, cancellation, progress and error recovery. Keep UI responsive; process in manageable units, handle large media, resource constraints and overheating, provide preview-quality options.

## Export
Every enabled effect must export: backgrounds, gradients, masks, text animations, subtitles, transitions, color/LUT, VFX, motion, keyframes, paths, blur, tracking, audio and enhancement.

Export should match preview as closely as possible. Warn about unsupported export features.

## Testing
Test text backgrounds/gradients/masks/spacing/curves/animations/subtitle parsing and timing; transitions duration/boundaries/blending/curves/export; color adjustments/curves/wheels/LUT/matching; keyframe interpolation/curves/velocity/tracking/paths/loops/beat sync; effect stacking/order/intensity/export; project save/load/recovery/undo/redo; export duration/FPS/resolution/audio/rendering.

## Implementation phases
1. Text/subtitle engine, backgrounds, gradients, masks, typography, curves, animations and SRT/ASS/SSA/TXT.
2. Transition engine, preview, duration, curves and presets.
3. Color grading, HSL, curves, wheels, LUT, match and selective color.
4. VFX suite and stacking.
5. Keyframes, graph/velocity, presets, paths, copy/paste, loops, motion blur.
6. Tracking, auto tracking, camera simulation and supported 3D.
7. AI captions, denoise, tracking and enhancement.
8. Cloud collaboration and marketplace architecture.

At each stage implement actual functionality, UI, timeline, preview, project persistence, undo/redo, export and tests. Fix bugs before moving on. Do not implement everything in one unstructured file. Do not remove existing features or add placeholder buttons.

Inspect the codebase and available libraries, models, APIs, backend, GPU and platform capabilities first. Clearly document dependencies and limitations. If a feature cannot work in the current environment, label it unavailable and provide a valid fallback.

FINAL GOAL: Build a real, professional mobile-first video editing app with advanced typography, subtitles, transitions, grading, effects, motion graphics, keyframes, tracking and AI processing. Prioritize reliability, performance, rendering correctness, clean UX and editable projects over feature count.
