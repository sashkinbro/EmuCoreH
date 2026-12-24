# ECH-DC

The Dreamcast, Naomi, Naomi 2, Atomiswave and System SP core of EmuCoreH, for Android.

It started from [Flycast](https://github.com/flyinghead/flycast), which is derived from
[reicast](https://github.com/skmp/reicast-emulator). See [UPSTREAM.txt](UPSTREAM.txt) and [LICENSE](LICENSE) (GPL-2.0).

- The app builds the libretro target (`-DLIBRETRO=ON`) through the `core/android/dreamcast` Gradle module.
- `-DENABLE_CTEST=ON` builds the unit tests in `tests/` on a desktop host.
