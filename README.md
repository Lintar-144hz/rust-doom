# DOOM Port — Native Android & Rust Engine Architecture

A native Android port of the classic id Software DOOM engine, licensed under the **GNU General Public License v2.0** (`LICENSE.TXT`).

## Architecture Overview

### Android Application (`app/`)
- **UI & Navigation**: Kotlin + Jetpack Compose + Material 3 (`MainActivity`, `DoomScreens`, `DoomViewModel`) locked to immersive landscape gameplay with edge-to-edge safe-area insets.
- **Engine Runtime (`app/src/main/java/com/example/doomport/`)**:
  - `wad/`: Binary `IWAD`/`PWAD` parser, `PLAYPAL`/`COLORMAP`, `PNAMES`/`TEXTURE1`/`TEXTURE2`, `patch_t` column posts, 64x64 flats, `DS*` DMX audio lumps, and `SyntheticIwadBuilder` + `BspBuilder` providing a built-in Freedoom-compatible demo IWAD (`E1M1`–`E1M3`).
  - `engine/`: 16.16 fixed-point arithmetic (`FixedMath`), 32-bit Binary Angle Measurement (`AngleTables`), and DOOM's 256-entry `DoomRng`.
  - `world/`, `physics/`, `ai/`, `game/`: BSP `pointInSubsector` traversal, door/light thinkers, 2D+Z collision & wall sliding, hitscan & line-of-sight checks, enemy AI state machine, 9 weapons, pickups, keys, demo `TicCmd` recording/playback, and 35 Hz simulation.
  - `render/`: 320x200 BSP software column/span/sprite renderer presented via OpenGL ES 3.0 (`GlDoomRenderer`) with 4:3 aspect ratio correction and optional scanline shader, plus `GraphicsBackendManager` for OpenGL ES 3.0 / Vulkan hardware capability detection and automatic fallback.
  - `audio/`: Multi-channel `AudioTrack` PCM mixer for DMX `DS*` SFX and synthesized music with `AudioManager` audio focus and pause/resume lifecycle handling.
  - `input/` & `save/`: Low-latency multitouch landscape virtual joystick & customizable action buttons (position, size, opacity, sensitivity, toggle, defaults) persisted in DataStore, plus 6 persistent save slots and SAF `.wad` file import.

### Rust Engine Crate (`Cargo.toml`, `src/`)
- Clean-room Rust module layout (`src/engine/`, `src/wad/`, `src/resource/`, `src/world/`, `src/physics/`, `src/ai/`, `src/game/`, `src/render/`, `src/render/opengl/`, `src/render/vulkan/`, `src/audio/`, `src/input/`, `src/save/`, `src/platform/android/`, `src/ui/`) with JNI ABI exports and unit tests.
- Automated ARM64 build pipeline in `.github/workflows/android-arm64.yml` (`cargo test`, `cargo-ndk` targeting `arm64-v8a`, Gradle unit tests, APK build & validation, and `doom-rust-android-arm64` artifact upload).

## WAD Data & Licensing
- No copyrighted commercial WAD files are bundled.
- Use the **WAD Manager** in-app to import your own legally obtained `DOOM.WAD`, `DOOM2.WAD`, `freedoom1.wad`, `freedoom2.wad`, or PWADs via Android's Storage Access Framework, or play the built-in Freedoom-compatible demo IWAD immediately.
- Licensed under GPL v2.0 (see `LICENSE.TXT`).
