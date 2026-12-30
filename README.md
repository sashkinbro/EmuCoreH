# EmuCoreH

[![Get EmuCoreH on Google Play](https://img.shields.io/badge/Google%20Play-Get%20EmuCoreH-3DDC84?logo=googleplay&logoColor=white)](https://play.google.com/store/apps/details?id=com.sbro.emucoreh)
[![Support EmuCoreH on Patreon](https://img.shields.io/badge/Patreon-Support%20EmuCoreH-ff424d?logo=patreon&logoColor=white)](https://www.patreon.com/c/emucore/membership)
[![Join the EmuCoreH Discord](https://img.shields.io/badge/Discord-Join%20the%20server-5865F2?logo=discord&logoColor=white)](https://discord.com/invite/c5EBeNRpz2)

EmuCoreH is a Sega game library, launcher, and emulator for Android. Four ECH cores are built with the app, so no separate core download is required:

- **ECH-DC** for Dreamcast, Naomi, Naomi 2, Atomiswave and System SP
- **ECH-MD** for Mega Drive / Genesis, Sega CD, Sega 32X, Master System, Game Gear and SG-1000
- **ECH-M3** for Sega Model 3
- **ECH-SS** for Saturn

Website: [emucoreh.web.app](https://emucoreh.web.app/)

Google Play: [EmuCoreH on Google Play](https://play.google.com/store/apps/details?id=com.sbro.emucoreh)

![Status](https://img.shields.io/badge/Status-Active%20Development-blue)

The project is under active development. Use your own legally obtained games. Dreamcast requires an imported user-owned BIOS.

## Highlights

- Four bundled emulation cores for ARM64 Android devices
- Dreamcast and arcade rendering through Vulkan, OpenGL ES, or software; Mega Drive family video presented through OpenGL ES; Model 3 OpenGL ES 3 and Saturn software video presented through OpenGL ES
- Platform-aware game library, catalog, cover art, search, filters, and per-game settings
- Home hub with shelves, recently played titles, and quick resume
- In-game overlay with rendering, speed, and save state controls, opened with the Back gesture
- System-specific touch controls and independent Sega gamepad profiles, including six-button Mega Drive controls
- Shared touch layout editor with platform-specific buttons, independent system layouts, and per-game overrides
- Save states with core/platform validation, Sega battery saves, Saturn backup RAM, Model 3 NVRAM, and Dreamcast VMU management
- Local and optional Drive backups, including Sega battery saves, Saturn backup RAM, and Model 3 NVRAM
- Dreamcast cheats and texture replacements for compatible games
- RetroAchievements for Dreamcast, Saturn, Mega Drive, Sega CD, 32X, Master System, Game Gear, and SG-1000
- Sega Game Genie / Action Replay cheats with platform- and revision-specific catalog packs
- Unsupported options are hidden for Sega games; optional Discord integration
- Localized interface in 18 languages for phones, tablets, and Android TV

## What This Repository Contains

This repository contains the Android application, Kotlin UI, C++ JNI frontend, the sources of the four ECH cores in `core/`, and their Android build modules. Games, user save data, account credentials, and BIOS dumps are not included. 32X startup firmware is not distributed; see the [ECH-MD notes](core/megadrive/README-ANDROID.md). Saturn requires an imported user-owned BIOS; source provenance, build instructions, and the local save-state dialect are documented in the [ECH-SS notes](core/saturn/README-ANDROID.md).

## Tech Stack

- Kotlin + Jetpack Compose
- Android DataStore and Room
- JNI bridge to native C++ built with CMake and the Android NDK
- Four independently loaded ECH libraries (C++ and Rust) with ARM64 recompilers, driven by the app's frontend
- Vulkan and OpenGL ES rendering paths with a shader chain runtime
- RetroAchievements integration through rcheevos
- Optional Discord Social SDK integration

## Current App Scope

EmuCoreH is available on [Google Play](https://play.google.com/store/apps/details?id=com.sbro.emucoreh). The current source tree uses:

- `minSdk 26` (Android 8.0)
- `targetSdk 37`
- package id `com.sbro.emucoreh`
- source version `0.1.9` (version code `48`)
- ARM64 devices only

## Building Locally

### Requirements

- Android Studio with Android SDK and NDK configured
- JDK 17
- Android SDK 37 and Android NDK `29.0.14206865`
- CMake `3.30.5`
- Rust `1.98.1` and the `aarch64-linux-android` target
- On Windows, the Rust GNU toolchain and MSYS2 UCRT64 GCC (default path `C:/msys64/ucrt64/bin`)
- Your own Firebase configuration in `app/google-services.json` for account, cloud and community features. A debug APK also builds without it; a release build requires it

### Rust Setup

On Windows:

```powershell
rustup toolchain install 1.98.1-x86_64-pc-windows-gnu
rustup target add aarch64-linux-android --toolchain 1.98.1-x86_64-pc-windows-gnu
```

On Linux or macOS, install toolchain `1.98.1` and add `aarch64-linux-android` to it. Gradle builds the Rust core automatically. Override `ech.hostToolsDir` or `ech.rustToolchain` as Gradle properties when your toolchain is installed elsewhere.

### Debug Build

```powershell
.\gradlew :app:assembleDebug
```

### Release Build

```powershell
.\gradlew :app:assembleRelease
```

Install `app/build/outputs/apk/debug/app-debug.apk` on an ARM64 Android device.

### Optional Discord SDK

Discord support is built when a compatible Discord Social SDK directory is supplied through `emucorex.discord.sdkDir` in `local.properties`, a Gradle property with the same name, or `DISCORD_SDK_DIR`. The directory must contain `include/discordpp.h`, `arm64-v8a/libdiscord_partner_sdk.so`, and `discord_partner_sdk.aar`. The SDK is not included in this repository.

## Project Structure

- `app/` Android application, Kotlin UI, and JNI frontend sources
- `app/src/main/cpp` Native bridge and core integration
- `app/src/main/res` Android resources and translations
- `core/` All emulation cores
  - `core/dreamcast/` ECH-DC
  - `core/megadrive/` ECH-MD
  - `core/model3/` ECH-M3
  - `core/saturn/` ECH-SS
  - `core/android/` One Gradle module per core that builds and packages it
  - `core/pgo/` Shared profile-guided optimization support
- `app/src/main/assets/catalog/` Bundled platform-aware game catalog and cover indexes
- `tools/` Local release, catalog, and cover tooling (not part of the app build)

## Supported Content

| System | Core | Content |
|---|---|---|
| Dreamcast | ECH-DC | GDI, CHD, CDI, CUE/BIN, ISO, M3U |
| Naomi, Naomi 2, Atomiswave, System SP | ECH-DC | Compatible ROM sets: ZIP, 7Z, DAT, LST, supported raw dumps |
| Sega Model 3 | ECH-M3 | Recognized ZIP ROM sets matching the bundled Games.xml definitions; required parent ZIPs for clone sets |
| Sega Saturn | ECH-SS | CHD, CUE with referenced tracks, CCD, ISO, recognized BIN discs, TOC, M3U playlists |
| Mega Drive / Genesis | ECH-MD | MD, GEN, SMD, recognized BIN cartridges, single-ROM ZIP |
| Sega 32X | ECH-MD | 32X, recognized BIN cartridges, single-ROM ZIP |
| Sega CD | ECH-MD | CHD, CUE with every referenced track; M3U playlists |
| Master System | ECH-MD | SMS, recognized BIN cartridges, single-ROM ZIP |
| Game Gear | ECH-MD | GG, recognized BIN cartridges, single-ROM ZIP |
| SG-1000 | ECH-MD | SG, single-ROM ZIP |

Unknown disc/archive formats are opened by the Dreamcast core. GDI/CUE track files are grouped with their disc instead of appearing as separate games, and folder-per-game dumps take their title from the folder (for example `King of Fighters XI/disc.gdi`). Disc images kept in an `atomiswave`, `naomi`, `naomi2` or `systemsp` folder are grouped under that arcade platform; archives still use the bundled romset catalog. Sega CD 32X combined hardware is not advertised as a separate supported system.

### Sega Model 3

Keep each ROM set as its original ZIP with its recognized set filename, such as `srally2.zip`. Keep clone sets and their required parent ZIPs in the same selected game folder; do not extract or rename them. The app prepares only the selected set and its required parent chain when Android folder access requires a private copy. The bundled `Games.xml` supplies set metadata; games and firmware are not bundled.

Model 3 renders at native 496×384 with a 4:3 display aspect ratio through OpenGL ES 3. Save states and per-game NVRAM are supported, including NVRAM in local and optional Drive backups. Network cabinets, force feedback, cheats, and RetroAchievements are not currently supported for Model 3.

On an Anbernic RG556, Sega Rally 2, Daytona USA 2, and The Lost World have been checked with owner-supplied sets for rendered game scenes, nonzero audio, exact save-state restoration and subsequent 12-frame state/audio replay. Daytona USA 2 requires its original cabinet setting `TEST → GAME ASSIGNMENTS → LINK ID → SINGLE` when playing without linked cabinets. Invalid sets and graphics initialization failures have separate recovery checks. These checks cover three sets; the full catalog is not verified, and full-speed performance on the RG556 is not established.

### BIOS

Dreamcast requires an imported 2 MiB console boot ROM; BIOS emulation is disabled. Arcade ROM sets may require their matching firmware.

BIOS setup is required during onboarding. Firmware is identified by content, checksums and console headers rather than filenames. Renamed raw files, ZIP and 7z collections are routed to the matching console; Sega CD region follows its boot header, and Naomi/Naomi 2/Atomiswave ROMs are validated against the bundled core BIOS table and repacked into the correct sets. Invalid input cannot replace an installed BIOS.

All BIOS files are imported through one **BIOS Folder** card in onboarding or Settings → Library. Select any folder containing your files; every valid BIOS in that folder is installed together. Tap the card again to add BIOS files from another folder, and remove folders from the list without touching the installed copies. The app keeps multiple BIOS source folders for users whose dumps are split across different locations.

Sega CD dumps with descriptive filenames are recognized by their console boot header and region, including word-swapped dumps. Previously selected folders are migrated in the background once; normal startup shows the cached library without waiting for recursive BIOS scans. Sega CD discs are identified through the authorized SAF descriptor on devices that block direct filesystem access.

- Dreamcast: `dc_boot.bin` (2 MiB) or `dc_bios.bin`, plus the 128 KiB flash ROM (`dc_nvmem.bin`; the standalone `dc_flash.bin` name is accepted on import)
- Arcade: `naomi.zip`, `naomi2.zip`, `awbios.zip`, and other supported MAME BIOS sets
- Sega CD: `bios_CD_U.bin`, `bios_CD_E.bin`, or `bios_CD_J.bin` (128 KiB, regional aliases accepted)
- Sega 32X: `32X_G_BIOS.bin` (256 bytes), `32X_M_BIOS.bin` (2048 bytes), and `32X_S_BIOS.bin` (1024 bytes)
- Saturn: a validated 512 KiB Japan 1.00/1.01 or US/Europe BIOS, installed in separate `sega_101.bin` (Japan) and `mpr-17933.bin` (US/Europe) slots; legacy `saturn_bios.bin` remains accepted and descriptive source filenames are accepted

Sega CD and 32X firmware is validated before installation; 32X files must match their exact role size and CRC32. Missing or invalid firmware produces an actionable BIOS message and returns to the library instead of leaving the game on a black screen.

### Sega Controls and Settings

Mega Drive / Genesis, Sega CD, and 32X use A/B/C, X/Y/Z, Start, and Mode. Master System and Game Gear use two action buttons; Master System has Pause and Game Gear has Start. SG-1000 uses two action buttons without a Start/Pause button.

Model 3 uses Select/Coin, Start, L3/Service, R3/Test, and game-specific action buttons. Driving games use left-stick X or the D-pad to steer, R2 to accelerate, L2 to brake, and R1/L1 to shift up/down. Gun games have a left-stick aiming and action-button trigger/reload fallback; twin-stick games use both sticks. Controls can be remapped for the selected game.

Each Sega system has independent default touch and gamepad profiles. The shared controls editor supports the selected platform's buttons and saves global system layouts separately from per-game overrides. Global system options, per-game settings, and the in-game menu expose the options supported by the selected system. Sega saves and core settings are kept apart from Dreamcast data. Game Gear defaults to its original screen proportions in Auto aspect mode.

Saturn uses A/B/C, X/Y/Z, L/R and Start with its own touch/gamepad profile, firmware directory and save-state namespace. The core renders software frames that the app presents through its OpenGL ES surface. Internal backup RAM, RTC data and cartridge NV are included in local and Drive backups. Firmware and retail game compatibility require verification with user-supplied content; a successful build alone does not establish full-speed compatibility.

## Notes

- Game images, user save data, account credentials, and user-supplied Dreamcast, Sega CD, and 32X BIOS dumps are not distributed with this project.
- Compatibility, performance, and graphics behavior vary by game, device, renderer, and driver stack.

## Support

If you want to support ongoing development:

- Patreon: [https://www.patreon.com/c/emucore/membership](https://www.patreon.com/c/emucore/membership)
- Discord: [https://discord.com/invite/c5EBeNRpz2](https://discord.com/invite/c5EBeNRpz2)
- More apps by the author: [Google Play developer page](https://play.google.com/store/apps/dev?id=7136622298887775989)

## What we started from

The ECH cores are not written from scratch. Each one started from an open source emulator, and everything after that is our own work: processor recompilers for the 32X, Saturn and Model 3, speed, Android rendering, saves, discs, controls and fixes. The authors keep the credit for their code; every file keeps its original notices.

| Our core | Started from | License |
|---|---|---|
| ECH-DC | [Flycast](https://github.com/flyinghead/flycast), derived from [reicast](https://github.com/skmp/reicast-emulator) ([details](core/dreamcast/UPSTREAM.txt)) | [GPL-2.0](core/dreamcast/LICENSE) |
| ECH-MD | [jgenesis](https://github.com/jsgroth/jgenesis) v0.14.1 ([details](core/megadrive/UPSTREAM.txt)) | [GPL-3.0](core/megadrive/LICENSE) |
| ECH-M3 | [Supermodel](https://github.com/trzy/Supermodel) through the [Super3](https://github.com/izzy2lost/Super3/tree/c410f82f771b33094b8c1cdbf96ef7c74ec9cff1) Android port, commit c410f82 ([details](core/model3/UPSTREAM.txt), [notices](core/model3/THIRD-PARTY-NOTICES.txt)) | [GPL-3.0](core/model3/LICENSE) |
| ECH-SS | [Beetle Saturn](https://github.com/libretro-mirrors/beetle-saturn-libretro) (Mednafen), commit dd18f9c ([details](core/saturn/UPSTREAM.txt), [notices](core/saturn/THIRD-PARTY-NOTICES.txt)) | [GPL-2.0-or-later](core/saturn/COPYING), our changes GPL-3.0 |

The root [LICENSE](LICENSE) contains the GPL-2.0 text. The Android package includes the licenses and source notices of the cores.

Thanks to all contributors of these projects, the RetroAchievements team for rcheevos, and IGDB for game metadata.

EmuCoreH is independent of Sega, the projects above, IGDB, Discord, and RetroAchievements. System names and game artwork belong to their respective owners. No game or BIOS rights are granted by the emulator licenses.
