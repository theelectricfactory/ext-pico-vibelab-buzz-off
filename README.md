# Buzz Off

## Overview

Buzz Off is a mixed-reality arcade game for PICO headsets. Mosquitoes, flies and wasps fly around the player's real room, and the player squashes them by clapping their hands, while sparing the butterflies and ladybugs. Power-ups such as a citronella candle, a fan, a honey jar, a lavender pot and a bug spray turn the swarm in the player's favour. The interface is available in English and Simplified Chinese.

Buzz Off is made to be published on **PICO VibeLab**.

Progress is saved on the device between sessions:

- **Ranks and missions:** there are ten ranks. Completing a rank's three missions in a single round unlocks the next one.
- **Badges:** there are 24 to win. Some have bronze, silver and gold levels, and others are won once for special feats.
- **Records:** the best score and time.

A short tutorial plays in the first round. The player can reset their progress from the settings.

## Tech Stack

### Platform

- **PICO OS 6**, full-space app.
- **Container:** a Stage (the app's only container), in **Mixed** style: the virtual content is drawn over the passthrough view of the real room.
- **Panels:** 2D panels placed in the room as attachment panels (intro prompt, HUD, missions, player card, tutorial tips, power-up prompt, badge won, round results, settings, confirm, game over, floating points and word callouts).
- **Permissions:** on first launch the app asks the player for hand tracking (`com.picovr.permission.HAND_TRACKING`) and spatial data (`com.picovr.permission.SPATIAL_DATA`).

### Language and SDK

- **Kotlin** 2.0.0, with **Jetpack Compose** for the panels (through PICO SpatialUI).
- **PICO Spatial SDK** 6.2.8 (BOM `com.pico.spatial:bom`), with these modules:

  | Module | Used for |
  |---|---|
  | `com.pico.spatial.core:core` | The 3D scene: entities, ECS systems, physics, materials and spatial audio. |
  | `com.pico.spatial.ui:platform` | The launch activity and the Stage container. |
  | `com.pico.spatial.ui:foundation` | The Stage's root view and the attachment panels that place 2D UI in the room. |
  | `com.pico.spatial.ui:design` | The PICO theme and typography for the panels. |
  | `com.pico.spatial.tracking:tracking` | Hand tracking (the clap, dodging hands, touching power-ups) and head pose. |
  | `com.pico.spatial.sense:sense` | The room's spatial mesh, so squashed insects land on real furniture. |

- **3D models** in `.glb` format, loaded directly from the app's assets.

### Build

| | |
|---|---|
| Gradle | 8.13 (wrapper included) |
| Android Gradle Plugin | 8.13.2 |
| Java | 11 (source and target compatibility) |
| compileSdk / minSdk / targetSdk | 35 / 35 / 35 |
| ABI | `arm64-v8a` |

### Content creation tools

ElevenLabs, Tripo AI, Figma Make, Weavy, Blender, OpenAI.

## AI Model

Claude Opus 5.5 (Anthropic).

## Requirements and Setup

- JDK 17 or newer, to run the Android Gradle Plugin 8.x. The app's code targets Java 11.
- Android SDK with API level 35.
- A PICO headset running PICO OS 6, or the PICO emulator.
- Recommended: the PICO CLI (`npm install -g @picoxr/pico-cli`), to run the PICO emulator and install the app on a headset or emulator.

Create a `local.properties` file in the project root with the path to the Android SDK:

```properties
sdk.dir=/path/to/Android/sdk
```

On macOS this is usually `~/Library/Android/sdk`. The PICO Spatial SDK is downloaded by Gradle, so it does not need to be installed separately.

## Build

To test the app on a headset or emulator, build the debug version:

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

To check the release version, which is the one PICO VibeLab builds from this repository:

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release-unsigned.apk`. It is unsigned, so it cannot be installed as is: PICO builds and signs the published version.

## Project Structure

```
app/                          The application module
  src/main/java/…/vibelab/    Kotlin sources: platform (activity, application), theme, content (game)
  src/main/assets/            Audio and 3D models (.glb)
  src/main/res/               Strings (English and Chinese), fonts, drawables, launcher icon
gradle/                       Version catalog and Gradle wrapper
```
