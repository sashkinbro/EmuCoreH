// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.view.Surface

/**
 * JNI surface over the bundled ECH-DC libretro frontend.
 *
 * The native side drives the core through the libretro API (video, audio,
 * input, environment); the frame loop and pad state stay on the Kotlin side.
 */
class NativeCoreBridge {
    companion object {
        init {
            System.loadLibrary("emucoreh_jni")
        }
    }

    external fun apiVersion(): Int

    // ---------------------------------------------------------------------
    // Lifecycle / configuration.
    // ---------------------------------------------------------------------
    external fun nativeInit(systemDir: String, saveDir: String, coreAssetsDir: String)
    /** Only switch after the previous session has fully stopped. 0 ECH-DC, 1 ECH-MD. */
    external fun nativeSelectCore(coreId: Int): Boolean
    /** Read-only CHD/CUE identification, independent of the active session. */
    external fun probeSegaDisc(path: String): Int
    /** Duplicates a borrowed SAF descriptor; the caller retains ownership. */
    external fun probeSegaDiscDescriptor(descriptor: Int): Int
    /** Read-only Saturn boot-header title and product code; supports CHD and borrowed FD paths. */
    external fun saturnDiscMetadata(path: String): String?
    /** Opt-in QA fingerprint; disabled during ordinary gameplay. */
    external fun resetModel3AudioFingerprint()
    external fun model3AudioFingerprint(): Long
    /** Opt-in Saturn QA counters, inactive during ordinary play. */
    external fun resetSaturnAudioFingerprint()
    external fun saturnAudioFingerprint(): Long
    external fun saturnAudioNonzeroSamples(): Long
    external fun createSession(): Long
    external fun destroySession(handle: Long)
    external fun nativeSetOption(key: String, value: String)
    /** Frontend post-processing effect derived from the selected shader preset. */
    external fun nativeSetShaderEffect(effect: Int)

    /** Applies to the next Vulkan instance; returns false while one is active. */
    external fun configureVulkanDriver(path: String?, hookDirectory: String, temporaryDirectory: String): Boolean
    /** system, pending, custom or fallback for the most recent Vulkan instance. */
    external fun vulkanDriverStatus(): String
    external fun vulkanDriverName(): String

    /** RetroArch (.slangp) shader chain executed through librashader. */
    external fun nativeSetShaderPreset(path: String, enabled: Boolean)

    /** The chosen preset could not be built or drawn, so the game is shown without it. */
    external fun nativeShaderPresetFailed(): Boolean

    // ---------------------------------------------------------------------
    // Content.
    // ---------------------------------------------------------------------
    /** Boots the core with no content into the Dreamcast BIOS. */
    external fun loadBiosOnly(handle: Long): Int
    external fun loadDisc(handle: Long, path: String): Int
    /** Replaces the GD-ROM through the core's tray callbacks without rebooting. */
    external fun changeDisc(handle: Long, path: String): Int

    /** Runs one guest frame; audio is pulled by the output stream callback. */
    external fun runFrame(handle: Long)
    /** Lets the calling thread run only on the CPUs whose bit is set in [mask]. */
    external fun setCurrentThreadCores(mask: Long): Boolean
    /** 0 normal, 1 fast forward. */
    external fun setTimeControl(mode: Int)
    /**
     * Creates/rebinds the hardware renderer context on the calling thread.
     * Must be invoked from the frame worker so GL state stays thread-affine.
     */
    external fun ensureHardwareContext(): Boolean

    /**
     * Shows the last frame again on a new surface; frame worker only.
     * 0 the surface is not ready yet, 1 there is no frame to show, 2 shown.
     */
    external fun repeatLastFrame(handle: Long): Int

    /**
     * True once hardware context setup failed for the current window. Lets the
     * frame loop tell a real renderer failure apart from the transient
     * "surface not attached yet" state.
     */
    external fun hardwareContextFailed(): Boolean
    external fun setSurface(handle: Long, surface: Surface?, renderer: Int): Int
    /** 0 stretch, 1 core aspect, 2 4:3, 3 16:9, 4 10:7. */
    external fun setDisplayAspectRatio(mode: Int)

    // ---------------------------------------------------------------------
    // Input.
    // ---------------------------------------------------------------------
    external fun setPadButtons(handle: Long, port: Int, activeLowButtons: Int)
    external fun setPadAnalog(handle: Long, port: Int, lx: Int, ly: Int, rx: Int, ry: Int)
    external fun setPadTriggers(handle: Long, port: Int, left: Int, right: Int)
    external fun setPadAnalogMode(handle: Long, port: Int, enabled: Boolean)
    /** Called only by the frame worker. Device: 1 joypad, 4 light gun. */
    external fun setControllerDevice(handle: Long, port: Int, device: Int)
    external fun setLightGunState(handle: Long, port: Int, x: Float, y: Float, buttons: Int, offscreen: Boolean)
    external fun getArcadeInputMode(handle: Long): Int
    external fun setLightGunCursorEnabled(enabled: Boolean)
    /** Bit 16 analog mode, bits 8..15 large motor, bits 0..7 small motor. */
    external fun getPadState(handle: Long, port: Int): Int

    // ---------------------------------------------------------------------
    // Save states.
    // ---------------------------------------------------------------------
    /** Writes changed battery saves now. Call on the frame worker while no guest frame runs. */
    external fun flushSaves(handle: Long)
    external fun saveState(handle: Long, path: String): Int
    /** Last Sega software image, top-down [width, height, opaque ARGB pixels...]. No GL/window readback. */
    external fun captureSoftwareFrame(handle: Long): IntArray?
    external fun loadState(handle: Long, path: String): Int

    /** Takes a state from the core on the frame thread; 0 if it failed. Ends with [releaseCapturedState]. */
    external fun captureState(handle: Long): Long

    /** Any thread: [header] and the state, on the disk when this returns 0. */
    external fun writeCapturedState(captured: Long, header: ByteArray, path: String): Int
    external fun releaseCapturedState(captured: Long)

    /** Restores the state that starts at [offset] of [bytes]. */
    external fun loadStateBytes(handle: Long, bytes: ByteArray, offset: Int): Int

    // ---------------------------------------------------------------------
    // Diagnostics.
    // ---------------------------------------------------------------------
    external fun getSystemInfo(): String
    external fun getDiagnostics(): String
    external fun nativeLastBootError(): String?

    /**
     * Installs the native fatal-signal handler that appends a full report
     * (signal, fault address, thread, backtrace) to [logPath] when the
     * process dies from a native crash. Idempotent; writes nothing while
     * the app runs normally.
     */
    external fun nativeInstallCrashReporter(logPath: String)
    external fun getDisplayRect(handle: Long): IntArray?
    /**
     * Presenter destination rect in window pixels as
     * `{left, top, right, bottom}` (null until a window is attached).
     */
    external fun getPresentRect(): FloatArray?
    /** Emulated vertical refresh in Hz, used for audio-synced frame pacing. */
    external fun getFrameRate(handle: Long): Double

    /**
     * Product code the core read from the loaded disc, or null while no disc
     * bootstrap has been parsed yet.
     */
    external fun nativeGameSerial(): String?

    /** Human-readable core name/version used by statistics and the About screen. */
    fun coreName(): String? = getSystemInfo().substringBefore(' ').takeIf { it.isNotBlank() } ?: "ECH-DC"
    fun coreVersion(): String? = getSystemInfo().substringAfter(' ', "").trim()
        .takeUnless {
            it.isBlank() || it == "?" || it == "-" || it.equals("unknown", ignoreCase = true) ||
                it.startsWith("v0.0.0-0-g000000000")
        }

    // Compatibility surface used by the app layer. The libretro frontend owns
    // AAudio buffering; cheats go through retro_cheat_set in the native bridge.
    /** Loads active GameShark-style cheat codes staged for the core. */
    external fun loadCheats(path: String)
    external fun clearCheats()

    /**
     * Overrides the data root ECH-DC writes its save data to (null or blank
     * restores the core default). Replacement textures are resolved by the core
     * from its own system directory, not from this root.
     */
    external fun setDataRootOverride(path: String?)

    // ---------------------------------------------------------------------
    // RetroAchievements (rcheevos). The client lives in native code; Kotlin
    // polls JSON state/events and persists the account token.
    // ---------------------------------------------------------------------
    external fun achievementsSetEnabled(enabled: Boolean)
    external fun achievementsSetHardcore(enabled: Boolean)
    external fun achievementsSetUnofficial(enabled: Boolean)
    external fun achievementsSetOverlayOptions(
        leaderboardPopups: Boolean,
        indicators: Boolean,
        trackers: Boolean,
        soundEffects: Boolean
    )
    external fun achievementsSetEncore(enabled: Boolean)
    external fun achievementsLoginWithPassword(user: String, password: String): String?
    external fun achievementsLoginWithToken(user: String, token: String): String?
    external fun achievementsLogout()
    external fun achievementsLoadGame(path: String)
    external fun achievementsUnloadGame()
    external fun achievementsHardcoreGame(): Boolean
    external fun achievementsSetSessionRestarts(restarts: Boolean)
    external fun achievementsPump()
    external fun achievementsStateJson(): String
    external fun achievementsAchievementsJson(): String
    external fun achievementsPollEventsJson(): String

    /** True when the running session has a disc image mounted. */
    external fun hasDiscMedia(handle: Long): Boolean

    // ---------------------------------------------------------------------
    // AAudio output tuning (applied when the next stream is opened).
    // ---------------------------------------------------------------------
    external fun setAudioOutputLatencyMs(milliseconds: Int)
    external fun setAudioLowLatency(enabled: Boolean)
    /** Announces how often the game shows a new picture, so the display can match it; 0 takes it back. */
    external fun setDisplayFrameRate(rate: Float)

    /**
     * About the frame that runs next, in [System.nanoTime]: when it was due to start, when it should appear
     * (0 for at once), and how long before that the display wants it finished.
     */
    external fun setFrameTiming(dueNanos: Long, presentNanos: Long, leadNanos: Long)

    /** How long after its due time the GPU finished a recent frame; -1 if nothing is new, -2 if it cannot tell. */
    external fun takeFrameSpan(): Long
    /** Display crop in source pixels, applied before aspect-ratio scaling. */
    external fun setDisplayCrop(left: Int, top: Int, right: Int, bottom: Int)

    // ---------------------------------------------------------------------
    // AAudio output (owned by NativeAudioOutput).
    // ---------------------------------------------------------------------
    external fun createAudioOutput(): Long
    external fun destroyAudioOutput(handle: Long)
    external fun startAudioOutput(handle: Long): Int
    external fun pauseAudioOutput(handle: Long): Int
    external fun flushAudioOutput(handle: Long): Int
    /** Empties the shared ring so a new session cannot replay old frames. */
    external fun resetAudioQueue()
    /** Linear gain in 0..1 applied on the output callback thread. */
    external fun setAudioGain(gain: Float)
    external fun setAudioPlaybackRate(rate: Double)
    /** Keep the console paced by its frame clock while system audio is muted. */
    external fun setSystemAudioMuted(muted: Boolean)
    /** Frames queued for the output; negative when the stream needs recovery. */
    external fun audioOutputBufferedFrames(handle: Long): Int
    /** Queue level the frame loop keeps the output at for audio-synced pacing. */
    external fun audioOutputPacingHighWaterFrames(handle: Long): Int
    /** state, error, device Hz, burst, queued, source frames, callback frames,
     * silence frames, source Hz, new video frames. Source/video totals are monotonic. */
    external fun audioOutputStats(handle: Long): LongArray?

    // ---------------------------------------------------------------------
    // Disc metadata and offline box art read straight from the image through
    // the core's own disc drivers (GDI, CUE, ISO, CDI and CHD). The library
    // layer falls back to filename-derived titles when this returns null.
    // ---------------------------------------------------------------------
    external fun getDiscMetadata(path: String): String?

    /**
     * Scrapes a disc image without booting the emulator, exactly like
     * ECH-DC's offline scraper: reads the IP.BIN metadata and extracts the
     * 0GDTEX.PVR cover to [pngPath].
     *
     * Returns "searchName\nuniqueId\ncoverWritten" or null when the image
     * cannot be opened.
     */
    external fun scrapeDisc(path: String, pngPath: String?): String?

    external fun getDiscMetadataFd(fd: Int, offset: Long, size: Long): String?
}
