# Flycast

[![Android CI](https://github.com/flyinghead/flycast/actions/workflows/android.yml/badge.svg)](https://github.com/flyinghead/flycast/actions/workflows/android.yml)
[![Nintendo Switch CI](https://github.com/flyinghead/flycast/actions/workflows/switch.yml/badge.svg)](https://github.com/flyinghead/flycast/actions/workflows/switch.yml)

**Flycast** is a multi-platform Sega Dreamcast, Naomi, Naomi 2, and Atomiswave emulator derived from [**reicast**](https://github.com/skmp/reicast-emulator).

Information about configuration and supported features can be found on [**TheArcadeStriker's flycast wiki**](https://github.com/TheArcadeStriker/flycast-wiki/wiki).

Join us on our [**Discord server**](https://discord.gg/X8YWP8w) for a chat.

## This copy

This is the Flycast fork vendored by EmuCoreH, which is Android-only. The upstream Windows, UWP, macOS, iOS and
desktop Linux frontends, their packaging and their desktop-only dependencies (Spout, Syphon, discord-rpc, LuaBridge)
have been removed. For desktop builds use [**upstream Flycast**](https://github.com/flyinghead/flycast).

- The Android app builds the libretro target (`-DLIBRETRO=ON`) through the `core/android/dreamcast` Gradle module.
- `-DENABLE_CTEST=ON` still builds the unit tests in `tests/` on a desktop host.
