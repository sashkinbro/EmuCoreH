// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
//
// EmuCoreH libretro frontend for the vendored ECH-DC core.
//
// The core (libemucore_dreamcast.so, built by the :core/android/dreamcast module
// from /core) is loaded with dlopen and driven through the libretro C API.
// This file owns:
//   * environment negotiation (directories, options, logging, AV info),
//   * the OpenGL ES hardware render context and framebuffer presentation,
//   * PCM capture from retro_audio_sample_batch + AAudio output,
//   * controller state forwarding into retro_input_state,
//   * save-state (retro_serialize) file IO.
#include <jni.h>
#include "audio_resampler.h"
#include "audio_ring.h"
#include "core_thread_name.h"
#include "crash_reporter.h"
#include "disc_control.h"
#include "light_gun_input.h"
#include "model3_trigger_input.h"
#include "native_frame_boundary.h"
#include "storage_vfs.h"

#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <aaudio/AAudio.h>
#include <dlfcn.h>
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <fcntl.h>
#include <GLES3/gl3.h>
#include <sched.h>
#include <unistd.h>

#ifndef GL_BGRA_EXT
#define GL_BGRA_EXT 0x80E1
#endif

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cerrno>
#include <chrono>
#include <cmath>
#include <cstdarg>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <exception>
#include <filesystem>
#include <fstream>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>

#include "libretro.h"
#include "shader_chain.h"
#include "shader_chain_present.h"
#include "shader_effect.h"
#include "frame_trace.h"
#include "vulkan_frontend.h"

namespace vulkan = emucoreh::vulkan;

extern "C" void EmuCoreHAchievementsSetJavaVm(JavaVM* vm);
extern "C" void EmuCoreHAchievementsInitializeJava(JNIEnv* env);
extern "C" void EmuCoreHAchievementsOnFrame();
extern "C" void EmuCoreHAchievementsOnSessionEnd();
extern "C" void EmuCoreHAchievementsOnSessionStart();
extern "C" bool EmuCoreHAchievementsAllowHelp();
extern "C" void EmuCoreHAchievementsOnHelp();
extern "C" void EmuCoreHAchievementsOnStateLoaded();
extern "C" void EmuCoreHAchievementsShutdown();

#define LOG_TAG "EmuCoreH"
#define CORE_LOG_TAG "EmuCoreH-Core"
#include "release_logging.h"
#define LOGI(...) EMUCOREH_LOG_INFO(LOG_TAG, __VA_ARGS__)
#define LOGW(...) EMUCOREH_LOG_WARN(LOG_TAG, __VA_ARGS__)
#define LOGE(...) EMUCOREH_LOG_ERROR(LOG_TAG, __VA_ARGS__)

namespace core_renderer {
constexpr int kVulkan = 1;
constexpr int kOpenGl = 2;
}  // namespace core_renderer

namespace {

constexpr int32_t kAudioSourceRate = 44100;
constexpr int32_t kAudioMarginStep = kAudioSourceRate / 200;  // 5 ms.
constexpr int32_t kAudioMarginMax = kAudioSourceRate / 25;    // 40 ms.
constexpr int32_t kAudioDeclickFrames = 48;
// Safety valve: never hold the emulation on the audio ring for longer than this.
constexpr int32_t kAudioBackPressureTimeoutMs = 250;

// ---------------------------------------------------------------------------
// Core loader.
// ---------------------------------------------------------------------------
struct CoreApi {
    void* handle = nullptr;
    void (*set_environment)(retro_environment_t) = nullptr;
    void (*set_video_refresh)(retro_video_refresh_t) = nullptr;
    void (*set_audio_sample)(retro_audio_sample_t) = nullptr;
    void (*set_audio_sample_batch)(retro_audio_sample_batch_t) = nullptr;
    void (*set_input_poll)(retro_input_poll_t) = nullptr;
    void (*set_input_state)(retro_input_state_t) = nullptr;
    void (*init)() = nullptr;
    void (*deinit)() = nullptr;
    unsigned (*api_version)() = nullptr;
    void (*get_system_info)(retro_system_info*) = nullptr;
    void (*get_system_av_info)(retro_system_av_info*) = nullptr;
    double (*get_refresh_rate)() = nullptr;
    int (*get_input_mode)() = nullptr;
    void (*set_lightgun_cursor_visible)(bool) = nullptr;
    void (*set_cabinet_buttons)(unsigned, unsigned) = nullptr;
    void* (*get_memory_data)(unsigned) = nullptr;
    size_t (*get_memory_size)(unsigned) = nullptr;
    void (*set_controller_port_device)(unsigned, unsigned) = nullptr;
    void (*run)() = nullptr;
    // Optional: hands pending battery saves to the core's writer without closing the game.
    void (*flush_saves)() = nullptr;
    size_t (*serialize_size)() = nullptr;
    bool (*serialize)(void*, size_t) = nullptr;
    // Optional: size and content in one stop of the core.
    bool (*save_state)(void* (*allocate)(void*, size_t), void*) = nullptr;
    bool (*unserialize)(const void*, size_t) = nullptr;
    void (*cheat_reset)() = nullptr;
    void (*cheat_set)(unsigned, bool, const char*) = nullptr;
    bool (*load_game)(const retro_game_info*) = nullptr;
    void (*unload_game)() = nullptr;
    const char* (*boot_error)() = nullptr;
    int (*scrape_disc)(const char*, const char*, char*, int, char*, int) = nullptr;
};

CoreApi g_core;
std::atomic<int> g_core_id{0};
std::mutex g_core_load_mutex;

// Core code can register pthread/TLS destructors on scanner and coroutine workers.
// retro_deinit ends emulation, but those workers can exit much later. Keep one
// process-lifetime loader reference per DSO so their destructor addresses stay valid.
// This also bounds loader references when the library is used only for disc probes.
std::mutex g_core_library_mutex;
void* g_core_libraries[4]{};

const char* CoreLibraryName(int core_id) {
    // Every core ships under the EmuCore name; the lib prefix is required for
    // Android to unpack the library from the APK on install.
    return core_id == 3 ? "libemucore_saturn.so" : core_id == 2 ? "libemucore_model3.so" : core_id == 1 ? "libemucore_sega.so" : "libemucore_dreamcast.so";
}

const char* CoreDisplayName() {
    return g_core_id.load() == 3 ? "EmuCore Saturn" : g_core_id.load() == 2 ? "EmuCore Model 3" : g_core_id.load() == 1 ? "EmuCore Sega" : "EmuCore Dreamcast";
}

void* RetainCoreLibrary(int core_id) {
    if (core_id < 0 || core_id > 3) return nullptr;
    std::lock_guard<std::mutex> lock(g_core_library_mutex);
    void*& handle = g_core_libraries[core_id];
    if (handle == nullptr) {
        handle = dlopen(CoreLibraryName(core_id), RTLD_NOW | RTLD_LOCAL | RTLD_NODELETE);
    }
    // Deliberately no dlclose: even a failed symbol lookup may have run DSO
    // constructors, and later thread cleanup must not jump into unmapped code.
    return handle;
}

// Disc product code reported by the core once the bootstrap has been parsed,
// for example "MK-51035". Read by the frontend to fill library serials that
// the content scanner cannot read from container formats such as CHD.
std::mutex g_game_serial_mutex;
std::string g_game_serial;

// ---------------------------------------------------------------------------
// Frontend state. The libretro core is a process singleton, so this state is
// global and only accessed from the emulation thread plus short JNI calls.
// ---------------------------------------------------------------------------
struct CoreOption {
    std::string default_value;
    std::vector<std::string> values;
};

struct FrontendState {
    std::mutex mutex;
    // Serialises retro_init/retro_deinit/retro_load_game. Never taken by the
    // environment callback, so core-initiated environment queries cannot
    // deadlock against a caller that owns [mutex].
    std::mutex core_mutex;

    std::string system_dir;
    std::string save_dir;
    // Save directory used when no data root override is configured.
    std::string default_save_dir;
    std::string core_assets_dir;

    // Presentation surface.
    // Of the frame that runs next, for the frame thread alone (CLOCK_MONOTONIC).
    vulkan::FrameTiming frame_timing;
    float display_frame_rate = 0.0f;  // Announced for every new window; guarded by mutex.
    ANativeWindow* window = nullptr;
    int requested_renderer = core_renderer::kOpenGl;
    uint32_t window_generation = 0;

    // Core option overrides plus the defaults registered by the core.
    std::unordered_map<std::string, std::string> options;
    std::unordered_map<std::string, CoreOption> registered_options;
    // Values handed to the core by GET_VARIABLE. The app may change an option while the core still
    // reads the previous value, so these strings are never modified or freed (there are few).
    std::unordered_set<std::string> option_values;
    std::atomic<bool> options_dirty{false};
    std::atomic<bool> options_display_dirty{false};  // update_display_callback is due on the frame thread
    retro_core_options_update_display_callback update_display_callback{};
    // Negotiated during environment setup; snapshot before invoking core callbacks.
    retro_disk_control_ext_callback disk_control{};

    // Last frame geometry reported by the core.
    unsigned frame_width = 0;
    unsigned frame_height = 0;
    // Independent of EGL buffer retention/SurfaceView visibility while a menu pauses emulation.
    std::mutex software_frame_mutex;
    std::vector<jint> software_frame;
    unsigned software_frame_width = 0;
    unsigned software_frame_height = 0;
    bool software_frame_flipped = false; // rows from the bottom up
    // Aspect ratio reported by the core (widescreen setting, video mode, ...).
    // It drives the Auto display mode on every renderer.
    std::atomic<double> aspect_ratio{16.0 / 9.0};
    std::atomic<bool> av_info_refresh_pending{true};
    // 0 = normal, 1 = fast forward, 2 = rewind.
    std::atomic<int> time_control{0};
    std::atomic<int> display_aspect_mode{1};

    int pixel_format = RETRO_PIXEL_FORMAT_XRGB8888;

    // Audio ring buffer (interleaved stereo int16 frames).
    emucoreh::AudioRing audio_ring;
    emucoreh::AudioBlockSkipper audio_skipper;  // Emulation thread only.
    std::atomic<double> audio_playback_rate{1.0};
    // Audio frames of one retro_run (a slow peak): a 30 or 20 FPS scene brings several
    // refreshes of sound at once and needs a longer queue.
    std::atomic<int32_t> audio_run_frames{kAudioSourceRate / 50};
    // The lowest queue level that covers the output's callback and the core's next run.
    std::atomic<int32_t> audio_needed_frames{0};

    // AAudio output configuration, applied when the next stream is opened.
    std::atomic<int> audio_output_latency_ms{30};
    std::atomic<bool> audio_low_latency{false};
    std::atomic<float> audio_gain{1.0f};
    // Audio push back pressure: while the ring holds more frames than this
    // the core's audio push blocks. It is well above the level the output
    // keeps, so in normal play only the frame timer paces the game. Zero
    // disables the limiter (output closed, paused or unavailable).
    std::atomic<int32_t> audio_pacing_high_water{0};
    std::atomic<bool> system_audio_muted{false};
    std::atomic<int64_t> audio_source_frames{0};
    std::atomic<int64_t> video_frames{0};


#ifndef NDEBUG
    // Saturn QA audio fingerprint, mirroring the former native helper. It hashes
    // the interleaved signed 16-bit PCM bytes exactly as they reach the frontend.
    std::mutex saturn_audio_mutex;
    uint64_t saturn_audio_hash = 14695981039346656037ull;
    uint64_t saturn_audio_samples = 0;
    uint64_t saturn_audio_nonzero = 0;
    bool saturn_audio_fingerprint_enabled = false;
#endif

    std::atomic<int> crop_left{0};
    std::atomic<int> crop_top{0};
    std::atomic<int> crop_right{0};
    std::atomic<int> crop_bottom{0};

    // Input: active-high bitmask per port plus analog axes.
    std::atomic<uint16_t> pad_buttons[2]{{0xFFFF}, {0xFFFF}};
    std::atomic<int16_t> pad_analog[2][4]{};
    std::atomic<uint16_t> model3_triggers[2]{};
    std::atomic<bool> pad_analog_mode[2]{{false}, {false}};
    emucoreh::LightGunState lightgun[2]; // Accessed on the core frame thread only.

    std::atomic<bool> core_initialized{false};
    std::atomic<bool> game_loaded{false};
    std::atomic<bool> shutdown_requested{false};

    std::atomic<uint8_t> rumble_strong[2]{{0}, {0}};
    std::atomic<uint8_t> rumble_weak[2]{{0}, {0}};
};

FrontendState g_frontend;

void ClearSoftwareFrameSnapshot() {
    std::lock_guard<std::mutex> lock(g_frontend.software_frame_mutex);
    g_frontend.software_frame.clear();
    g_frontend.software_frame_width = 0;
    g_frontend.software_frame_height = 0;
}

// ---------------------------------------------------------------------------
// OpenGL ES hardware renderer state. Created and used exclusively on the frame
// worker thread, because EGL contexts are thread-affine.
// ---------------------------------------------------------------------------
struct GlRenderState {
    EGLDisplay display = EGL_NO_DISPLAY;
    EGLConfig config = nullptr;
    EGLContext context = EGL_NO_CONTEXT;
    EGLSurface surface = EGL_NO_SURFACE;
    bool traces_frames = false;
    FrameTrace trace;
    retro_hw_render_callback hw{};
    bool hw_registered = false;
    bool ready = false;
    bool failed = false;
    uint32_t window_generation = 0;

    GLuint fbo = 0;
    GLuint fbo_texture = 0;
    GLuint fbo_depth = 0;
    GLsizei fbo_width = 0;
    GLsizei fbo_height = 0;
    // The framebuffer holds a finished frame of this context.
    bool has_frame = false;
};

GlRenderState g_gl;

#ifndef NDEBUG
std::atomic<int> g_present_diag_count{0};
#endif

std::string ToString(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string out = chars != nullptr ? chars : "";
    if (chars != nullptr) env->ReleaseStringUTFChars(value, chars);
    return out;
}

bool EnvironmentCallback(unsigned cmd, void* data);

bool LoadCoreLocked() {
    if (g_core.handle != nullptr) return true;
    std::lock_guard<std::mutex> load_lock(g_core_load_mutex);
    if (g_core.handle != nullptr) return true;

    const int core_id = g_core_id.load();
    [[maybe_unused]] const char* library = CoreLibraryName(core_id);
    void* handle = RetainCoreLibrary(core_id);
    if (handle == nullptr) {
        LOGE("Unable to load %s: %s", library, dlerror());
        return false;
    }

    auto resolve = [handle](const char* name) { return dlsym(handle, name); };
    g_core.set_environment = reinterpret_cast<void (*)(retro_environment_t)>(resolve("retro_set_environment"));
    g_core.set_video_refresh = reinterpret_cast<void (*)(retro_video_refresh_t)>(resolve("retro_set_video_refresh"));
    g_core.set_audio_sample = reinterpret_cast<void (*)(retro_audio_sample_t)>(resolve("retro_set_audio_sample"));
    g_core.set_audio_sample_batch = reinterpret_cast<void (*)(retro_audio_sample_batch_t)>(resolve("retro_set_audio_sample_batch"));
    g_core.set_input_poll = reinterpret_cast<void (*)(retro_input_poll_t)>(resolve("retro_set_input_poll"));
    g_core.set_input_state = reinterpret_cast<void (*)(retro_input_state_t)>(resolve("retro_set_input_state"));
    g_core.init = reinterpret_cast<void (*)()>(resolve("retro_init"));
    g_core.deinit = reinterpret_cast<void (*)()>(resolve("retro_deinit"));
    g_core.api_version = reinterpret_cast<unsigned (*)()>(resolve("retro_api_version"));
    g_core.get_system_info = reinterpret_cast<void (*)(retro_system_info*)>(resolve("retro_get_system_info"));
    g_core.get_system_av_info = reinterpret_cast<void (*)(retro_system_av_info*)>(resolve("retro_get_system_av_info"));
    g_core.get_refresh_rate = reinterpret_cast<double (*)()>(resolve("ech_dc_get_refresh_rate"));
    g_core.get_input_mode = reinterpret_cast<int (*)()>(resolve("ech_dc_get_input_mode"));
    g_core.set_lightgun_cursor_visible = reinterpret_cast<void (*)(bool)>(resolve("ech_dc_set_lightgun_cursor_visible"));
    g_core.set_cabinet_buttons = reinterpret_cast<void (*)(unsigned, unsigned)>(resolve("ech_dc_set_cabinet_buttons"));
    g_core.get_memory_data = reinterpret_cast<void* (*)(unsigned)>(resolve("retro_get_memory_data"));
    g_core.boot_error = reinterpret_cast<const char* (*)()>(resolve(core_id == 3 ? "saturn_boot_error" : core_id == 2 ? "ech_m3_boot_error" : core_id == 1 ? "ech_md_boot_error" : "ech_dc_boot_error"));
    g_core.scrape_disc = reinterpret_cast<int (*)(const char*, const char*, char*, int, char*, int)>(
        resolve("emucoreh_scrape_disc"));
    g_core.get_memory_size = reinterpret_cast<size_t (*)(unsigned)>(resolve("retro_get_memory_size"));
    g_core.set_controller_port_device = reinterpret_cast<void (*)(unsigned, unsigned)>(resolve("retro_set_controller_port_device"));
    g_core.run = reinterpret_cast<void (*)()>(resolve("retro_run"));
    g_core.flush_saves = reinterpret_cast<void (*)()>(resolve("emucoreh_flush_saves"));
    g_core.serialize_size = reinterpret_cast<size_t (*)()>(resolve("retro_serialize_size"));
    g_core.serialize = reinterpret_cast<bool (*)(void*, size_t)>(resolve("retro_serialize"));
    g_core.save_state = reinterpret_cast<bool (*)(void* (*)(void*, size_t), void*)>(resolve("ech_dc_save_state"));
    g_core.unserialize = reinterpret_cast<bool (*)(const void*, size_t)>(resolve("retro_unserialize"));
    g_core.cheat_reset = reinterpret_cast<void (*)()>(resolve("retro_cheat_reset"));
    g_core.cheat_set = reinterpret_cast<void (*)(unsigned, bool, const char*)>(resolve("retro_cheat_set"));
    g_core.load_game = reinterpret_cast<bool (*)(const retro_game_info*)>(resolve("retro_load_game"));
    g_core.unload_game = reinterpret_cast<void (*)()>(resolve("retro_unload_game"));

    if (g_core.set_environment == nullptr || g_core.init == nullptr || g_core.load_game == nullptr ||
        g_core.run == nullptr || g_core.get_system_info == nullptr) {
        LOGE("%s is missing required symbols", library);
        g_core = {};
        return false;
    }

    g_core.handle = handle;
    if (auto set_opener = reinterpret_cast<void (*)(int (*)(const char*))>(resolve("ech_md_set_content_opener"))) {
        set_opener(OpenContentDescriptor);
    }
    g_core.set_environment(EnvironmentCallback);
    LOGI("%s loaded", library);
    return true;
}

void AudioRingEnsureCapacity(size_t additional_frames);
void RetroLogCallback(enum retro_log_level level, const char* fmt, ...);
bool EnvironmentCallback(unsigned cmd, void* data);
void RetroVideoRefresh(const void* data, unsigned width, unsigned height, size_t pitch);
size_t RetroAudioSampleBatchWrapper(const int16_t* data, size_t frames);
void RetroAudioSample(int16_t left, int16_t right);
void RetroInputPoll();
int16_t RetroInputState(unsigned port, unsigned device, unsigned index, unsigned id);
bool RetroSetRumbleState(unsigned port, retro_rumble_effect effect, uint16_t strength);
bool EnsureHardwareContext();
void DestroyHardwareRendererContext();

// ---------------------------------------------------------------------------
// Environment callback.
// ---------------------------------------------------------------------------
bool HandleHardwareRender(retro_hw_render_callback* callback) {
    if (callback == nullptr) return false;
    if (callback->context_type == RETRO_HW_CONTEXT_VULKAN) {
        return vulkan::AcceptHardwareRender(callback);
    }
    if (callback->context_type != RETRO_HW_CONTEXT_OPENGLES2 &&
        callback->context_type != RETRO_HW_CONTEXT_OPENGLES3 &&
        callback->context_type != RETRO_HW_CONTEXT_OPENGLES_VERSION &&
        callback->context_type != RETRO_HW_CONTEXT_OPENGL) {
        LOGW("Rejecting hardware render context type %d", static_cast<int>(callback->context_type));
        return false;
    }
    if (callback->context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION &&
        (callback->version_major != 3 || callback->version_minor > 2)) {
        LOGW("Unsupported GLES request %u.%u", callback->version_major, callback->version_minor);
        return false;
    }

    callback->get_proc_address = [](const char* sym) -> retro_proc_address_t {
        return reinterpret_cast<retro_proc_address_t>(eglGetProcAddress(sym));
    };
    callback->get_current_framebuffer = []() -> uintptr_t {
        return static_cast<uintptr_t>(g_gl.fbo);
    };

    std::lock_guard<std::mutex> lock(g_frontend.mutex);
    g_gl.hw = *callback;
    g_gl.hw_registered = true;
    g_gl.hw.context_type = callback->context_type;
    g_gl.ready = false;
    g_gl.failed = false;
    LOGI("Hardware render accepted (context type %d)", static_cast<int>(callback->context_type));
    return true;
}

void RegisterCoreOptionsV2(const retro_core_options_v2* v2) {
    if (v2 == nullptr || v2->definitions == nullptr) return;
    std::lock_guard<std::mutex> lock(g_frontend.mutex);
    for (unsigned i = 0; v2->definitions[i].key != nullptr; i++) {
        const retro_core_option_v2_definition& definition = v2->definitions[i];
        CoreOption option;
        option.default_value = definition.default_value != nullptr ? definition.default_value : "";
        for (unsigned v = 0; definition.values[v].value != nullptr; v++) {
            option.values.emplace_back(definition.values[v].value);
        }
        g_frontend.registered_options[definition.key] = std::move(option);
    }
    LOGI("Registered %zu core options", g_frontend.registered_options.size());
}

// The older way to announce options: "Description; default|other|other".
void RegisterVariables(const retro_variable* variable) {
    if (variable == nullptr) return;
    std::lock_guard<std::mutex> lock(g_frontend.mutex);
    for (; variable->key != nullptr && variable->value != nullptr; variable++) {
        const std::string_view text(variable->value);
        const size_t separator = text.find("; ");
        if (separator == std::string_view::npos) continue;
        CoreOption option;
        for (size_t from = separator + 2; from <= text.size();) {
            const size_t to = std::min(text.find('|', from), text.size());
            option.values.emplace_back(text.substr(from, to - from));
            from = to + 1;
        }
        option.default_value = option.values.empty() ? "" : option.values.front();
        g_frontend.registered_options[variable->key] = std::move(option);
    }
    LOGI("Registered %zu core options", g_frontend.registered_options.size());
}

bool EnvironmentCallback(unsigned cmd, void* data) {
    switch (cmd) {
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: {
            auto format = static_cast<const retro_pixel_format*>(data);
            if (format == nullptr) return false;
            if (*format != RETRO_PIXEL_FORMAT_XRGB8888) return false;
            g_frontend.pixel_format = *format;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_VARIABLE: {
            auto variable = static_cast<retro_variable*>(data);
            if (variable == nullptr || variable->key == nullptr) return false;
            std::lock_guard<std::mutex> lock(g_frontend.mutex);
            auto override_it = g_frontend.options.find(variable->key);
            if (override_it != g_frontend.options.end()) {
                variable->value = g_frontend.option_values.insert(override_it->second).first->c_str();
                return true;
            }
            auto default_it = g_frontend.registered_options.find(variable->key);
            if (default_it != g_frontend.registered_options.end()) {
                variable->value = g_frontend.option_values.insert(default_it->second.default_value).first->c_str();
                return true;
            }
            return false;
        }
        case RETRO_ENVIRONMENT_SET_VARIABLE: {
            auto variable = static_cast<const retro_variable*>(data);
            if (variable == nullptr || variable->key == nullptr || variable->value == nullptr) return false;
            {
                std::lock_guard<std::mutex> lock(g_frontend.mutex);
                g_frontend.options[variable->key] = variable->value;
            }
            g_frontend.options_dirty.store(true);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: {
            auto updated = static_cast<bool*>(data);
            if (updated == nullptr) return false;
            *updated = g_frontend.options_dirty.exchange(false);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: {
            auto version = static_cast<unsigned*>(data);
            if (version == nullptr) return false;
            *version = 2;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_DISK_CONTROL_INTERFACE_VERSION: {
            auto version = static_cast<unsigned*>(data);
            if (version == nullptr) return false;
            *version = 1;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_INTERFACE: {
            auto callback = static_cast<const retro_disk_control_callback*>(data);
            if (callback == nullptr) return false;
            std::lock_guard<std::mutex> lock(g_frontend.mutex);
            g_frontend.disk_control = {
                callback->set_eject_state, callback->get_eject_state,
                callback->get_image_index, callback->set_image_index,
                callback->get_num_images, callback->replace_image_index,
                callback->add_image_index, nullptr, nullptr, nullptr
            };
            return true;
        }
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_EXT_INTERFACE: {
            auto callback = static_cast<const retro_disk_control_ext_callback*>(data);
            if (callback == nullptr) return false;
            std::lock_guard<std::mutex> lock(g_frontend.mutex);
            g_frontend.disk_control = *callback;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_VARIABLES:
            RegisterVariables(static_cast<const retro_variable*>(data));
            return true;
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2: {
            RegisterCoreOptionsV2(static_cast<const retro_core_options_v2*>(data));
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL: {
            auto intl = static_cast<const retro_core_options_v2_intl*>(data);
            if (intl == nullptr) return false;
            RegisterCoreOptionsV2(intl->us);
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_UPDATE_DISPLAY_CALLBACK: {
            auto callback = static_cast<const retro_core_options_update_display_callback*>(data);
            std::lock_guard<std::mutex> lock(g_frontend.mutex);
            g_frontend.update_display_callback = callback != nullptr ? *callback
                                                                     : retro_core_options_update_display_callback{};
            return true;
        }
        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: {
            auto directory = static_cast<const char**>(data);
            if (directory == nullptr) return false;
            std::lock_guard<std::mutex> lock(g_frontend.mutex);
            *directory = g_frontend.system_dir.c_str();
            return true;
        }
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY: {
            auto directory = static_cast<const char**>(data);
            if (directory == nullptr) return false;
            std::lock_guard<std::mutex> lock(g_frontend.mutex);
            *directory = g_frontend.save_dir.c_str();
            return true;
        }
        case RETRO_ENVIRONMENT_GET_CORE_ASSETS_DIRECTORY: {
            auto directory = static_cast<const char**>(data);
            if (directory == nullptr) return false;
            std::lock_guard<std::mutex> lock(g_frontend.mutex);
            *directory = g_frontend.core_assets_dir.c_str();
            return true;
        }
        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE: {
            auto callback = static_cast<retro_log_callback*>(data);
            if (callback == nullptr) return false;
            callback->log = RetroLogCallback;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS:
            return true;
        case RETRO_ENVIRONMENT_GET_RUMBLE_INTERFACE: {
            auto* rumble = static_cast<retro_rumble_interface*>(data);
            if (rumble == nullptr) return false;
            rumble->set_rumble_state = RetroSetRumbleState;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_MESSAGE_INTERFACE_VERSION: {
            auto version = static_cast<unsigned*>(data);
            if (version == nullptr) return false;
            *version = 1;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_LANGUAGE: {
            auto language = static_cast<retro_language*>(data);
            if (language == nullptr) return false;
            *language = RETRO_LANGUAGE_ENGLISH;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_USERNAME: {
            auto username = static_cast<const char**>(data);
            if (username == nullptr) return false;
            *username = "EmuCoreH";
            return true;
        }
        case RETRO_ENVIRONMENT_GET_FASTFORWARDING: {
            auto fast_forwarding = static_cast<bool*>(data);
            if (fast_forwarding == nullptr) return false;
            *fast_forwarding = g_frontend.time_control.load() == 1;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_JIT_CAPABLE: {
            auto jit_capable = static_cast<bool*>(data);
            if (jit_capable == nullptr) return false;
            *jit_capable = true;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_PREFERRED_HW_RENDER: {
            auto preferred = static_cast<retro_hw_context_type*>(data);
            if (preferred == nullptr) return false;
            std::lock_guard<std::mutex> lock(g_frontend.mutex);
            *preferred = g_frontend.requested_renderer == core_renderer::kVulkan
                ? RETRO_HW_CONTEXT_VULKAN : RETRO_HW_CONTEXT_OPENGLES3;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE:
            return data != nullptr && vulkan::AcceptNegotiationInterface(
                static_cast<const retro_hw_render_context_negotiation_interface*>(data));
        case RETRO_ENVIRONMENT_GET_HW_RENDER_INTERFACE:
            return data != nullptr && vulkan::FillHardwareRenderInterface(
                reinterpret_cast<retro_hw_render_interface**>(data));
        case RETRO_ENVIRONMENT_GET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_SUPPORT: {
            if (data == nullptr) return false;
            auto* negotiation = static_cast<retro_hw_render_context_negotiation_interface*>(data);
            negotiation->interface_version =
                negotiation->interface_type == RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN
                    ? RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN_VERSION : 0;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_HW_RENDER:
            return HandleHardwareRender(static_cast<retro_hw_render_callback*>(data));
        case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO:
        case RETRO_ENVIRONMENT_SET_GEOMETRY: {
            g_frontend.av_info_refresh_pending.store(true);
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO:
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY:
        case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL:
            return true;
        case RETRO_ENVIRONMENT_SET_MESSAGE:
        case RETRO_ENVIRONMENT_SET_MESSAGE_EXT: {
            if (cmd == RETRO_ENVIRONMENT_SET_MESSAGE) {
                auto message = static_cast<const retro_message*>(data);
                if (message != nullptr && message->msg != nullptr) LOGI("Core message: %s", message->msg);
            } else {
                auto message = static_cast<const retro_message_ext*>(data);
                if (message != nullptr && message->msg != nullptr) LOGI("Core message: %s", message->msg);
            }
            return true;
        }
        case RETRO_ENVIRONMENT_SHUTDOWN:
            LOGW("Core requested shutdown");
            g_frontend.shutdown_requested.store(true);
            return true;
        case RETRO_ENVIRONMENT_GET_VFS_INTERFACE:
            return GetStorageVfs(static_cast<retro_vfs_interface_info *>(data));
        case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME:
        default:
            return false;
    }
}

void RetroLogCallback(enum retro_log_level level, const char* fmt, ...) {
    if (fmt == nullptr) return;
#ifdef NDEBUG
    // INFO carries functional game IDs. Warnings and errors remain visible.
    if (level == RETRO_LOG_DEBUG) return;
#endif
    char message[1024];
    va_list args;
    va_start(args, fmt);
    vsnprintf(message, sizeof(message), fmt, args);
    va_end(args);

    // The core reports the disc product code as "Game ID is [MK-51035]" once
    // the bootstrap is parsed, and arcade game IDs as "NAOMI GAME ID [ikaruga]"
    // (optionally followed by region/players/vertical info). Keep either for
    // the library's learned IDs and cheat/texture catalog lookups.
    static constexpr char kGameIdMarker[] = "Game ID is [";
    static constexpr char kNaomiGameIdMarker[] = "NAOMI GAME ID [";
    const char* marker = strstr(message, kGameIdMarker);
    if (marker != nullptr) {
        marker += sizeof(kGameIdMarker) - 1;
    } else {
        marker = strstr(message, kNaomiGameIdMarker);
        if (marker != nullptr) marker += sizeof(kNaomiGameIdMarker) - 1;
    }
    if (marker != nullptr) {
        const char* end = strchr(marker, ']');
        if (end != nullptr && end > marker) {
            std::lock_guard<std::mutex> lock(g_game_serial_mutex);
            g_game_serial.assign(marker, static_cast<size_t>(end - marker));
        }
    }

#ifdef NDEBUG
    if (level == RETRO_LOG_DEBUG || level == RETRO_LOG_INFO) return;
#else
    // ECH-DC runs its LogManager at debug verbosity and traces every MMIO
    // access and dynarec bookkeeping entry. Forwarding that to logcat floods
    // the ring buffer and evicts the frontend's own logs, so debug output
    // stays out of logcat and only notices, warnings and errors are kept.
    if (level == RETRO_LOG_DEBUG) return;
#endif
    int priority = ANDROID_LOG_INFO;
    switch (level) {
        case RETRO_LOG_WARN: priority = ANDROID_LOG_WARN; break;
        case RETRO_LOG_ERROR: priority = ANDROID_LOG_ERROR; break;
        default: break;
    }
    __android_log_write(priority, CORE_LOG_TAG, message);
}

}  // namespace

// ---------------------------------------------------------------------------
// Audio ring + AAudio output.
// ---------------------------------------------------------------------------
namespace {

struct AudioOutput {
    AAudioStream* stream = nullptr;
    int32_t sample_rate = kAudioSourceRate;
    int32_t burst_frames = 0;
    int32_t target_frames = 0;
    int32_t pacing_high_water_frames = 0;
    // Callback only once the stream runs.
    emucoreh::AudioResampler resampler;
    int32_t device_buffer_frames = 0;
    int32_t declick_frames = 0;
    int32_t underruns = 0;
    // On top of the bare need, for callbacks and frames that are not quite regular.
    int32_t margin_frames = kAudioMarginStep;
    int32_t gap_frames = kAudioSourceRate;
    std::atomic<bool> started{false};
    std::atomic<int> state{0};
    std::atomic<int> last_error{0};
    std::atomic<int64_t> callback_frames{0};
    std::atomic<int64_t> silence_frames{0};
    std::mutex mutex;
};

// The level at which the core's audio push waits.
uint32_t AudioBlockLevel(int32_t high_water) {
    return static_cast<uint32_t>(std::max(high_water, g_frontend.audio_needed_frames.load() * 2));
}

// Standalone ECH-DC blocks inside AudioBackend::push() while the output ring
// is full. Here the frame timer paces the game and the resampler follows the
// sound card's clock, so this only catches a queue that grows regardless. The
// bound keeps a stalled output from freezing the emulation.
void BlockOnAudioRingHighWater() {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(kAudioBackPressureTimeoutMs);
    for (;;) {
        // Rewind and fast forward must run unthrottled.
        const int32_t high_water = g_frontend.audio_pacing_high_water.load();
        if (high_water <= 0 || g_frontend.time_control.load() != 0) return;
        const uint32_t read = g_frontend.audio_ring.ReadIndex();
        if (g_frontend.audio_ring.Queued() <= AudioBlockLevel(high_water)) return;
        if (std::chrono::steady_clock::now() >= deadline) return;
        g_frontend.audio_ring.WaitForRead(read, std::chrono::milliseconds(5));
    }
}

void RetroAudioSampleBatch(const int16_t* data, size_t frames) {
    if (data == nullptr || frames == 0) return;
    const int time_control = g_frontend.time_control.load();
    if (time_control == 2) return;
    g_frontend.audio_source_frames.fetch_add(static_cast<int64_t>(frames));
    if (time_control == 1) {
        g_frontend.audio_skipper.Write(g_frontend.audio_ring, data, frames,
            AudioBlockLevel(g_frontend.audio_pacing_high_water.load()));
        return;
    }
    g_frontend.audio_skipper.Reset();
    // Some Android devices advance a muted output stream slower than real
    // time. Keep feeding it (e.g. for recording), but never let it throttle
    // emulation while the system media stream is silent.
    if (!g_frontend.system_audio_muted.load()) BlockOnAudioRingHighWater();
    g_frontend.audio_ring.Write(data, frames);
}

size_t RetroAudioSampleBatchWrapper(const int16_t* data, size_t frames) {
#ifndef NDEBUG
    if (g_core_id.load() == 3 && data != nullptr && frames > 0) {
        std::lock_guard<std::mutex> lock(g_frontend.saturn_audio_mutex);
        if (g_frontend.saturn_audio_fingerprint_enabled) {
            uint64_t hash = g_frontend.saturn_audio_hash;
            uint64_t nonzero = g_frontend.saturn_audio_nonzero;
            for (size_t i = 0; i < frames * 2; i++) {
                const uint16_t sample = static_cast<uint16_t>(data[i]);
                hash ^= static_cast<uint8_t>(sample & 0xFF);
                hash *= 1099511628211ull;
                hash ^= static_cast<uint8_t>((sample >> 8) & 0xFF);
                hash *= 1099511628211ull;
                if (sample != 0) nonzero++;
            }
            g_frontend.saturn_audio_hash = hash;
            g_frontend.saturn_audio_nonzero = nonzero;
            g_frontend.saturn_audio_samples += frames * 2;
        }
    }
#endif
    RetroAudioSampleBatch(data, frames);
    return frames;
}

void RetroAudioSample(int16_t left, int16_t right) {
    const int16_t frame[2] = {left, right};
    RetroAudioSampleBatch(frame, 1);
}

void AudioDeclickTail(int16_t* samples, size_t frames) {
    const size_t ramp = frames < static_cast<size_t>(kAudioDeclickFrames) ? frames : kAudioDeclickFrames;
    for (size_t i = 0; i < ramp; i++) {
        const float gain = 1.0f - static_cast<float>(i + 1) / static_cast<float>(ramp);
        samples[(frames - 1 - i) * 2 + 0] = static_cast<int16_t>(samples[(frames - 1 - i) * 2 + 0] * gain);
        samples[(frames - 1 - i) * 2 + 1] = static_cast<int16_t>(samples[(frames - 1 - i) * 2 + 1] * gain);
    }
}

aaudio_data_callback_result_t AudioDataCallback(AAudioStream* stream, void* user_data, void* audio_data, int32_t num_frames) {
    auto* output = static_cast<AudioOutput*>(user_data);
    auto* out = static_cast<int16_t*>(audio_data);
    if (output == nullptr || out == nullptr) return AAUDIO_CALLBACK_RESULT_CONTINUE;

    // A buffer of two bursts is too short for some devices: add a burst after each underrun.
    const int32_t underruns = AAudioStream_getXRunCount(stream);
    if (underruns > output->underruns) {
        output->underruns = underruns;
        const int32_t size = AAudioStream_setBufferSizeInFrames(stream, output->device_buffer_frames + output->burst_frames);
        if (size > 0) output->device_buffer_frames = size;
    }

    auto& ring = g_frontend.audio_ring;
    const size_t wanted = static_cast<size_t>(num_frames);
    const double ratio = g_frontend.audio_playback_rate.load() * kAudioSourceRate / output->sample_rate;
    const size_t run_frames = static_cast<size_t>(g_frontend.audio_run_frames.load());
    const size_t needed = emucoreh::AudioResampler::Needed(wanted, run_frames, ratio);
    const size_t target = std::max(static_cast<size_t>(output->target_frames),
                                   needed + static_cast<size_t>(output->margin_frames));
    g_frontend.audio_needed_frames.store(static_cast<int32_t>(needed), std::memory_order_relaxed);

    bool discarded = false;
    uint32_t read = ring.ReadPosition(discarded);
    const uint32_t write = ring.WritePosition();
    if (discarded) {
        output->resampler.Reset();
        output->gap_frames = kAudioSourceRate;
    }
    // Far too much is queued (the output was away or muted): go straight to the current sound.
    if (write - read > AudioBlockLevel(output->pacing_high_water_frames) + kAudioSourceRate / 10) {
        read = write - static_cast<uint32_t>(target);
        output->resampler.Reset();
        output->declick_frames = kAudioDeclickFrames;
    }
    const size_t to_read = output->resampler.Read(ring.Samples(), emucoreh::AudioRing::kMask,
        read, write, target, run_frames, out, wanted, ratio);
    ring.Release(read);

    const float gain = g_frontend.audio_gain.load();
    int32_t declick = output->declick_frames;
    if (gain != 1.0f || declick > 0) {
        for (size_t i = 0; i < to_read; i++) {
            float frame_gain = gain;
            if (declick > 0) {
                frame_gain *= 1.0f - static_cast<float>(declick) / static_cast<float>(kAudioDeclickFrames);
                declick--;
            }
            out[i * 2 + 0] = static_cast<int16_t>(out[i * 2 + 0] * frame_gain);
            out[i * 2 + 1] = static_cast<int16_t>(out[i * 2 + 1] * frame_gain);
        }
    }
    if (to_read < wanted) {
        if (to_read > 0) AudioDeclickTail(out, to_read);
        std::memset(out + to_read * 2, 0, (wanted - to_read) * 2 * sizeof(int16_t));
        output->silence_frames.fetch_add(num_frames - static_cast<int64_t>(to_read));
        output->gap_frames = std::min(output->gap_frames + num_frames, output->sample_rate);
        declick = kAudioDeclickFrames;
    } else if (output->gap_frames > 0) {
        // A short gap means that this device needs more margin. A long one is a game that
        // stopped making sound, for example to load, and no margin would have covered it.
        if (output->gap_frames < output->sample_rate * 6 / 100)
            output->margin_frames = std::min(output->margin_frames + kAudioMarginStep, kAudioMarginMax);
        output->gap_frames = 0;
    }
    output->declick_frames = declick;

    output->callback_frames.fetch_add(num_frames);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void AudioErrorCallback(AAudioStream*, void* user_data, aaudio_result_t error) {
    auto* output = static_cast<AudioOutput*>(user_data);
    if (output == nullptr) return;
    output->last_error.store(static_cast<int>(error));
    output->started.store(false);
    output->state.store(0);
    // No callback will drain the ring any more, so the core must not wait for one.
    g_frontend.audio_pacing_high_water.store(0);
    LOGE("AAudio stream error %d", static_cast<int>(error));
}

// ---------------------------------------------------------------------------
// OpenGL ES context and presentation.
// ---------------------------------------------------------------------------
struct RectF {
    float left = 0;
    float top = 0;
    float right = 0;
    float bottom = 0;
};

RectF FitDisplayRect(int win_width, int win_height, double aspect) {
    if (aspect <= 0.0) aspect = 16.0 / 9.0;
    const double window_aspect = static_cast<double>(win_width) / static_cast<double>(win_height);
    int width = 0;
    int height = 0;
    if (window_aspect > aspect) {
        height = win_height;
        width = static_cast<int>(std::lround(win_height * aspect));
    } else {
        width = win_width;
        height = static_cast<int>(std::lround(win_width / aspect));
    }
    const int left = (win_width - width) / 2;
    const int top = (win_height - height) / 2;
    return {static_cast<float>(left), static_cast<float>(top), static_cast<float>(left + width),
            static_cast<float>(top + height)};
}

double DisplayAspectForMode(int mode, double core_aspect) {
    switch (mode) {
        case 2: return 4.0 / 3.0;
        case 3: return 16.0 / 9.0;
        case 4: return 10.0 / 7.0;
        default: return core_aspect;
    }
}

RectF DisplayRectForMode(int win_width, int win_height, double core_aspect) {
    const int mode = g_frontend.display_aspect_mode.load();
    if (mode == 0) return {0.0f, 0.0f, static_cast<float>(win_width), static_cast<float>(win_height)};
    return FitDisplayRect(win_width, win_height, DisplayAspectForMode(mode, core_aspect));
}

// The cores draw into the framebuffer of the frontend, so the window itself needs neither depth nor
// alpha. eglChooseConfig puts deeper colors first, hence the search for exactly 8 bits.
EGLConfig ChooseOpaqueConfig(EGLDisplay display) {
    const EGLint attributes[] = {
        EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR,
        EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
        EGL_RED_SIZE, 8,
        EGL_GREEN_SIZE, 8,
        EGL_BLUE_SIZE, 8,
        EGL_NONE,
    };
    EGLConfig configs[128];
    EGLint count = 0;
    if (!eglChooseConfig(display, attributes, configs, 128, &count)) return nullptr;
    const auto value = [display](EGLConfig config, EGLint name) {
        EGLint result = -1;
        eglGetConfigAttrib(display, config, name, &result);
        return result;
    };
    for (EGLint i = 0; i < count; ++i) {
        const EGLConfig config = configs[i];
        if (value(config, EGL_RED_SIZE) == 8 && value(config, EGL_GREEN_SIZE) == 8 &&
            value(config, EGL_BLUE_SIZE) == 8 && value(config, EGL_ALPHA_SIZE) == 0 &&
            value(config, EGL_DEPTH_SIZE) == 0 && value(config, EGL_STENCIL_SIZE) == 0 &&
            value(config, EGL_SAMPLES) <= 0) {
            return config;
        }
    }
    return nullptr;
}

struct EglTiming {
    PFNEGLPRESENTATIONTIMEANDROIDPROC set_time = Load<PFNEGLPRESENTATIONTIMEANDROIDPROC>("eglPresentationTimeANDROID");
    PFNEGLGETNEXTFRAMEIDANDROIDPROC next_id = Load<PFNEGLGETNEXTFRAMEIDANDROIDPROC>("eglGetNextFrameIdANDROID");
    PFNEGLGETFRAMETIMESTAMPSANDROIDPROC timestamps =
        Load<PFNEGLGETFRAMETIMESTAMPSANDROIDPROC>("eglGetFrameTimestampsANDROID");

    template <typename T>
    static T Load(const char* name) {
        return reinterpret_cast<T>(eglGetProcAddress(name));
    }
};

const EglTiming& EglTimingFunctions() {
    static const EglTiming functions;
    return functions;
}

// Has the driver note when each frame of the new window is finished.
bool TraceFrames() {
    const EglTiming& egl = EglTimingFunctions();
    const auto supported = EglTiming::Load<PFNEGLGETFRAMETIMESTAMPSUPPORTEDANDROIDPROC>(
        "eglGetFrameTimestampSupportedANDROID");
    return egl.next_id != nullptr && egl.timestamps != nullptr && supported != nullptr &&
           supported(g_gl.display, g_gl.surface, EGL_RENDERING_COMPLETE_TIME_ANDROID) &&
           eglSurfaceAttrib(g_gl.display, g_gl.surface, EGL_TIMESTAMPS_ANDROID, EGL_TRUE);
}

bool CreateEglContext(ANativeWindow* window) {
    if (g_gl.display == EGL_NO_DISPLAY) {
        g_gl.display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        if (g_gl.display == EGL_NO_DISPLAY || !eglInitialize(g_gl.display, nullptr, nullptr)) {
            LOGE("eglInitialize failed");
            g_gl.display = EGL_NO_DISPLAY;
            return false;
        }
    }

    if (g_gl.config == nullptr) {
        g_gl.config = ChooseOpaqueConfig(g_gl.display);
    }
    if (g_gl.config == nullptr) {
        const EGLint config_attributes[] = {
            EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
            EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
            EGL_RED_SIZE, 8,
            EGL_GREEN_SIZE, 8,
            EGL_BLUE_SIZE, 8,
            EGL_ALPHA_SIZE, 8,
            EGL_DEPTH_SIZE, 24,
            EGL_NONE,
        };
        EGLint config_count = 0;
        if (!eglChooseConfig(g_gl.display, config_attributes, &g_gl.config, 1, &config_count) ||
            config_count == 0) {
            LOGE("eglChooseConfig failed");
            return false;
        }
    }

    if (g_gl.context == EGL_NO_CONTEXT) {
        const EGLint minor = g_gl.hw_registered && g_gl.hw.context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION
            ? static_cast<EGLint>(g_gl.hw.version_minor) : 0;
        const EGLint versioned_attributes[] = {EGL_CONTEXT_MAJOR_VERSION_KHR, 3,
                                               EGL_CONTEXT_MINOR_VERSION_KHR, minor, EGL_NONE};
        const EGLint legacy_attributes[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
        const bool explicit_version = g_gl.hw_registered && g_gl.hw.context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION;
        g_gl.context = eglCreateContext(g_gl.display, g_gl.config, EGL_NO_CONTEXT,
                                       explicit_version ? versioned_attributes : legacy_attributes);
        if (g_gl.context == EGL_NO_CONTEXT) {
            LOGE("eglCreateContext failed");
            return false;
        }
    }

    if (g_gl.surface != EGL_NO_SURFACE) {
        eglMakeCurrent(g_gl.display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        eglDestroySurface(g_gl.display, g_gl.surface);
        g_gl.surface = EGL_NO_SURFACE;
    }
    g_gl.surface = eglCreateWindowSurface(g_gl.display, g_gl.config, window, nullptr);
    if (g_gl.surface == EGL_NO_SURFACE) {
        LOGE("eglCreateWindowSurface failed");
        return false;
    }
    if (!eglMakeCurrent(g_gl.display, g_gl.surface, g_gl.surface, g_gl.context)) {
        LOGE("eglMakeCurrent failed");
        eglDestroySurface(g_gl.display, g_gl.surface);
        g_gl.surface = EGL_NO_SURFACE;
        return false;
    }
    // Never let eglSwapBuffers stall the emulation worker on the display's
    // vsync. The compositor still presents at the panel rate, while a missed
    // deadline no longer drags the guest below 100% speed. The in-app frame
    // limiter in CoreRuntime owns pacing.
    eglSwapInterval(g_gl.display, 0);
    g_gl.trace.Clear();
    g_gl.traces_frames = TraceFrames();
    if (g_gl.hw_registered && g_gl.hw.context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION) {
        GLint major = 0, minor = 0;
        glGetIntegerv(GL_MAJOR_VERSION, &major);
        glGetIntegerv(GL_MINOR_VERSION, &minor);
        if (major < static_cast<GLint>(g_gl.hw.version_major) ||
            (major == static_cast<GLint>(g_gl.hw.version_major) && minor < static_cast<GLint>(g_gl.hw.version_minor))) {
            LOGE("GLES %u.%u required; context is %d.%d", g_gl.hw.version_major, g_gl.hw.version_minor, major, minor);
            return false;
        }
    }
    return true;
}

void DestroyFramebuffer() {
    if (g_gl.fbo != 0) glDeleteFramebuffers(1, &g_gl.fbo);
    if (g_gl.fbo_texture != 0) glDeleteTextures(1, &g_gl.fbo_texture);
    if (g_gl.fbo_depth != 0) glDeleteRenderbuffers(1, &g_gl.fbo_depth);
    g_gl.fbo = 0;
    g_gl.fbo_texture = 0;
    g_gl.fbo_depth = 0;
    g_gl.fbo_width = 0;
    g_gl.fbo_height = 0;
    g_gl.has_frame = false;
}

bool BgraTextureUploadSupported();

bool CreatePresentFramebuffer() {
    retro_system_av_info info{};
    if (g_core.get_system_av_info != nullptr) g_core.get_system_av_info(&info);
    GLsizei width = info.geometry.max_width > 0 ? static_cast<GLsizei>(info.geometry.max_width) : 1024;
    GLsizei height = info.geometry.max_height > 0 ? static_cast<GLsizei>(info.geometry.max_height) : 512;
    if (width < 64) width = 64;
    if (height < 64) height = 64;
    // Only ECH-M3 draws 3D into this framebuffer. ECH-DC copies a finished picture to it and
    // the software cores upload one.
    const bool needs_depth = g_core_id.load() == 2;
    if (g_gl.fbo != 0 && g_gl.fbo_width == width && g_gl.fbo_height == height &&
        needs_depth == (g_gl.fbo_depth != 0)) {
        return true;
    }

    DestroyFramebuffer();
    glGenTextures(1, &g_gl.fbo_texture);
    glBindTexture(GL_TEXTURE_2D, g_gl.fbo_texture);
    // EXT_texture_format_BGRA8888 uploads require matching BGRA storage on
    // GLES. Uploading BGRA into RGBA8 is rejected by drivers such as Mali.
    // Saturn and ECH-MD are software-only cores, so their frame texture uses
    // the same format as PresentSoftwareFrame's direct upload path.
    const int core_id = g_core_id.load();
    const bool software_bgra = (core_id == 1 || core_id == 3) && BgraTextureUploadSupported();
    glTexImage2D(GL_TEXTURE_2D, 0, software_bgra ? GL_BGRA_EXT : GL_RGBA8,
                 width, height, 0, software_bgra ? GL_BGRA_EXT : GL_RGBA,
                 GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

    // The high byte of a libretro XRGB8888 pixel is unused and Saturn leaves zero there.
    if (software_bgra) glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_SWIZZLE_A, GL_ONE);

    if (needs_depth) {
        glGenRenderbuffers(1, &g_gl.fbo_depth);
        glBindRenderbuffer(GL_RENDERBUFFER, g_gl.fbo_depth);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, width, height);
    }

    glGenFramebuffers(1, &g_gl.fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, g_gl.fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, g_gl.fbo_texture, 0);
    if (needs_depth) {
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, g_gl.fbo_depth);
    }
    const GLenum status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    if (status != GL_FRAMEBUFFER_COMPLETE) {
        LOGE("Present framebuffer incomplete: 0x%x", status);
        DestroyFramebuffer();
        return false;
    }
    g_gl.fbo_width = width;
    g_gl.fbo_height = height;
    LOGI("Present framebuffer %dx%d", width, height);
    return true;
}

bool WindowIsCurrent(uint32_t generation) {
    std::lock_guard<std::mutex> lock(g_frontend.mutex);
    return g_frontend.window != nullptr && g_frontend.window_generation == generation;
}

bool EnsureHardwareContextLocked() {
    if (g_gl.failed) return false;
    if (g_gl.ready && g_gl.window_generation == g_frontend.window_generation && g_gl.surface != EGL_NO_SURFACE) {
        return true;
    }

    ANativeWindow* window = nullptr;
    uint32_t generation = 0;
    {
        std::lock_guard<std::mutex> lock(g_frontend.mutex);
        window = g_frontend.window;
        generation = g_frontend.window_generation;
        if (window != nullptr) ANativeWindow_acquire(window);
    }
    if (window == nullptr) return false;

    const EGLContext previous_context = g_gl.context;
    const bool was_ready = g_gl.ready;
    const bool created = CreateEglContext(window) && CreatePresentFramebuffer();
    ANativeWindow_release(window);
    if (!created) {
        // A window that disappeared meanwhile says nothing about the renderer.
        g_gl.failed = WindowIsCurrent(generation);
        return false;
    }
    g_gl.window_generation = generation;
    g_gl.ready = true;

    // Only the window surface is new after a return from the background: textures, shaders and the
    // framebuffer live in the context, and a reset would make the core build all of them again.
    const bool same_context = was_ready && previous_context != EGL_NO_CONTEXT && previous_context == g_gl.context;
    if (!same_context) g_gl.has_frame = false;
    if (!same_context && g_gl.hw_registered && g_gl.hw.context_reset != nullptr) {
        g_gl.hw.context_reset();
        LOGI("Core context_reset completed");
    }
    return true;
}

bool EnsureHardwareContext() {
    // Backstop: this runs on a JVM frame thread, so even a stray exception
    // from the renderer setup must be converted into a plain failure instead
    // of unwinding into ART (which aborts the whole process).
    try {
        if (vulkan::IsRequested()) {
            ANativeWindow* window = nullptr;
            uint32_t generation = 0;
            {
                std::lock_guard<std::mutex> lock(g_frontend.mutex);
                window = g_frontend.window;
                generation = g_frontend.window_generation;
                if (window != nullptr) ANativeWindow_acquire(window);
            }
            if (window == nullptr) return false;
            const bool ready = vulkan::EnsureContext(window, generation);
            ANativeWindow_release(window);
            return ready;
        }
        return EnsureHardwareContextLocked();
    } catch (const std::exception& error) {
#ifndef NDEBUG
        emucoreh::crash::LogNativeError((std::string("Hardware context setup failed: ") + error.what()).c_str());
#endif
        LOGE("Hardware context setup threw: %s", error.what());
    } catch (...) {
#ifndef NDEBUG
        emucoreh::crash::LogNativeError("Hardware context setup failed with an unknown exception");
#endif
        LOGE("Hardware context setup threw an unknown exception");
    }
    return false;
}

bool HardwareContextFailed() {
    {
        // Without a window nothing can be created; that is no reason to give up on the renderer.
        std::lock_guard<std::mutex> lock(g_frontend.mutex);
        if (g_frontend.window == nullptr) return false;
    }
    if (vulkan::IsRequested()) return vulkan::HasFailed();
    return g_gl.failed;
}

void PresentHardwareFrame(GLsizei src_width, GLsizei src_height) {
    ANativeWindow* window = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_frontend.mutex);
        window = g_frontend.window;
        if (window != nullptr) ANativeWindow_acquire(window);
    }
    if (window == nullptr || !g_gl.ready || g_gl.fbo == 0) {
        if (window != nullptr) ANativeWindow_release(window);
        return;
    }

    const int win_width = ANativeWindow_getWidth(window);
    const int win_height = ANativeWindow_getHeight(window);
    if (win_width <= 0 || win_height <= 0) {
        ANativeWindow_release(window);
        return;
    }

    int src_x0 = std::max(0, g_frontend.crop_left.load());
    int src_y0 = std::max(0, g_frontend.crop_bottom.load());
    int src_x1 = static_cast<int>(src_width) - std::max(0, g_frontend.crop_right.load());
    int src_y1 = static_cast<int>(src_height) - std::max(0, g_frontend.crop_top.load());
    src_x1 = std::min(src_x1, g_gl.fbo_width);
    src_y1 = std::min(src_y1, g_gl.fbo_height);
    if (src_x1 <= src_x0 || src_y1 <= src_y0) {
        src_x0 = 0;
        src_y0 = 0;
        src_x1 = g_gl.fbo_width;
        src_y1 = g_gl.fbo_height;
    }

    // The core reports the aspect ratio it wants presented (widescreen setting,
    // active video mode). Use it for every display mode so the picture looks
    // identical whichever renderer is active.
    const double core_aspect = g_frontend.aspect_ratio.load();
    const double aspect = core_aspect > 0.01 ? core_aspect
                                             : (src_height > 0
                                                ? static_cast<double>(src_width) / src_height
                                                : 16.0 / 9.0);
    const RectF dst = DisplayRectForMode(win_width, win_height, aspect);

    #ifndef NDEBUG
    if (g_present_diag_count.fetch_add(1) < 3) {
        LOGI("Present %ux%u into %dx%d window, dst=(%.0f,%.0f,%.0f,%.0f)", src_width, src_height,
             win_width, win_height, dst.left, dst.top, dst.right, dst.bottom);
    }
    #endif

    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
    glViewport(0, 0, win_width, win_height);
    glDisable(GL_SCISSOR_TEST);
    glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
    glClear(GL_COLOR_BUFFER_BIT);

    if (emucoreh::shader_chain_present::Present(
            g_gl.fbo, src_x0, src_y0, src_x1 - src_x0, src_y1 - src_y0,
            win_width, win_height,
            static_cast<int>(dst.left), static_cast<int>(dst.top),
            static_cast<int>(dst.right - dst.left), static_cast<int>(dst.bottom - dst.top)) ||
        emucoreh::shader_effect::Present(
            g_gl.fbo_texture, g_gl.fbo_width, g_gl.fbo_height,
            src_x0, src_y0, src_x1 - src_x0, src_y1 - src_y0,
            win_height,
            static_cast<int>(dst.left), static_cast<int>(dst.top),
            static_cast<int>(dst.right - dst.left), static_cast<int>(dst.bottom - dst.top))) {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        ANativeWindow_release(window);
        return;
    }

    glBindFramebuffer(GL_READ_FRAMEBUFFER, g_gl.fbo);
    glBlitFramebuffer(src_x0, src_y0, src_x1, src_y1,
                      static_cast<int>(dst.left), win_height - static_cast<int>(dst.bottom),
                      static_cast<int>(dst.right), win_height - static_cast<int>(dst.top),
                      GL_COLOR_BUFFER_BIT, GL_LINEAR);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    ANativeWindow_release(window);
}

bool BgraTextureUploadSupported() {
    static const bool supported = [] {
        const auto* extensions = reinterpret_cast<const char*>(glGetString(GL_EXTENSIONS));
        return extensions != nullptr &&
               std::strstr(extensions, "GL_EXT_texture_format_BGRA8888") != nullptr;
    }();
    return supported;
}

// The software frame occupies the bottom-left corner of the larger FBO texture and
// PresentHardwareFrame scales it with linear filtering, which also samples the
// texel row/column just outside the frame. Replicate the frame's edge pixels
// there so the top and right edges never blend with stale texture contents
// (a darker, partly transparent line along the top of ECH-MD frames).
void PadSoftwareFrameEdges(const uint8_t* flipped, unsigned width, unsigned height, GLenum format) {
    const size_t row_bytes = static_cast<size_t>(width) * 4;
    const bool pad_row = height < static_cast<unsigned>(g_gl.fbo_height);
    const bool pad_column = width < static_cast<unsigned>(g_gl.fbo_width);
    if (pad_row) {
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, static_cast<GLint>(height), static_cast<GLsizei>(width), 1,
                        format, GL_UNSIGNED_BYTE, flipped + static_cast<size_t>(height - 1) * row_bytes);
    }
    if (pad_column) {
        static thread_local std::vector<uint8_t> column;
        const unsigned rows = height + (pad_row ? 1u : 0u);
        column.resize(static_cast<size_t>(rows) * 4);
        for (unsigned y = 0; y < rows; ++y) {
            const unsigned source_row = std::min(y, height - 1);
            std::memcpy(column.data() + static_cast<size_t>(y) * 4,
                        flipped + static_cast<size_t>(source_row) * row_bytes + row_bytes - 4, 4);
        }
        glTexSubImage2D(GL_TEXTURE_2D, 0, static_cast<GLint>(width), 0, 1, static_cast<GLsizei>(rows),
                        format, GL_UNSIGNED_BYTE, column.data());
    }
}

void PresentSoftwareFrame(const void* data, unsigned width, unsigned height, size_t pitch) {
    if (data == nullptr || width == 0 || height == 0) return;
    const size_t row_bytes = static_cast<size_t>(width) * sizeof(uint32_t);
    if (pitch < row_bytes) return;
    const auto* source = static_cast<const uint8_t*>(data);

    // Save-state thumbnails read the last frame at arbitrary later times (also
    // while paused). ECH-MD emits opaque 0xFFRRGGBB pixels, so the rows flipped
    // for a direct upload below serve as that snapshot; the other paths need a copy.
    const bool direct = g_gl.ready && g_gl.fbo_texture != 0 &&
        width <= static_cast<unsigned>(g_gl.fbo_width) && height <= static_cast<unsigned>(g_gl.fbo_height) &&
        BgraTextureUploadSupported();
    if (!direct && g_core_id.load() == 1 && width <= 4096 && height <= 4096) {
        std::lock_guard<std::mutex> lock(g_frontend.software_frame_mutex);
        g_frontend.software_frame.resize(static_cast<size_t>(width) * height);
        if (pitch == row_bytes) {
            std::memcpy(g_frontend.software_frame.data(), source, row_bytes * height);
        } else {
            for (unsigned y = 0; y < height; ++y) {
                std::memcpy(&g_frontend.software_frame[static_cast<size_t>(y) * width],
                            source + static_cast<size_t>(y) * pitch, row_bytes);
            }
        }
        g_frontend.software_frame_width = width;
        g_frontend.software_frame_height = height;
        g_frontend.software_frame_flipped = false;
    }

    if (!g_gl.ready || g_gl.fbo_texture == 0 ||
        width > static_cast<unsigned>(g_gl.fbo_width) ||
        height > static_cast<unsigned>(g_gl.fbo_height)) {
        return;
    }

    // Upload the XRGB8888 bytes directly as BGRA when the driver supports it.
    // Only the row order is flipped for GL's bottom-left texture origin; no
    // per-pixel channel swizzle is needed on the emulation thread.
    if (direct) {
        // Only this thread writes the buffer, so reading it after the unlock is safe.
        auto& flipped = g_frontend.software_frame;
        {
            std::lock_guard<std::mutex> lock(g_frontend.software_frame_mutex);
            flipped.resize(static_cast<size_t>(width) * height);
            for (unsigned y = 0; y < height; ++y) {
                std::memcpy(flipped.data() + static_cast<size_t>(height - 1 - y) * width,
                            source + static_cast<size_t>(y) * pitch, row_bytes);
            }
            const bool opaque = g_core_id.load() == 1;
            g_frontend.software_frame_width = opaque ? width : 0;
            g_frontend.software_frame_height = opaque ? height : 0;
            g_frontend.software_frame_flipped = true;
        }
        const auto* bgra = reinterpret_cast<const uint8_t*>(flipped.data());
        glBindTexture(GL_TEXTURE_2D, g_gl.fbo_texture);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, static_cast<GLsizei>(width),
                        static_cast<GLsizei>(height), GL_BGRA_EXT, GL_UNSIGNED_BYTE, bgra);
        PadSoftwareFrameEdges(bgra, width, height, GL_BGRA_EXT);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        // Libretro XRGB8888's high byte is unused, not transparency. Saturn
        // writes zero there. Direct BGRA upload otherwise makes its entire
        // surface transparent on Android, unlike the RGBA conversion fallback.
        // Fix alpha on the GPU so the software rasterizer needs no extra
        // per-pixel CPU conversion. A window without alpha does not need it, and shaders read
        // alpha through the texture swizzle.
        EGLint window_alpha = 8;
        eglGetConfigAttrib(g_gl.display, g_gl.config, EGL_ALPHA_SIZE, &window_alpha);
        if (window_alpha > 0 && g_core_id.load() != 1) {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, g_gl.fbo);
            glDisable(GL_SCISSOR_TEST);
            glColorMask(GL_FALSE, GL_FALSE, GL_FALSE, GL_TRUE);
            glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
            glClear(GL_COLOR_BUFFER_BIT);
            glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
        }
        PresentHardwareFrame(static_cast<GLsizei>(width), static_cast<GLsizei>(height));
        return;
    }

    // Portable fallback for drivers without BGRA upload support.
    static thread_local std::vector<uint8_t> rgba;
    rgba.resize(static_cast<size_t>(width) * height * 4);
    for (unsigned y = 0; y < height; ++y) {
        const auto* row = source + static_cast<size_t>(y) * pitch;
        auto* target = rgba.data() + static_cast<size_t>(height - 1 - y) * width * 4;
        for (unsigned x = 0; x < width; ++x) {
            uint32_t pixel;
            std::memcpy(&pixel, row + static_cast<size_t>(x) * 4, sizeof(pixel));
            target[x * 4 + 0] = static_cast<uint8_t>(pixel >> 16);
            target[x * 4 + 1] = static_cast<uint8_t>(pixel >> 8);
            target[x * 4 + 2] = static_cast<uint8_t>(pixel);
            target[x * 4 + 3] = 255;
        }
    }
    glBindTexture(GL_TEXTURE_2D, g_gl.fbo_texture);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, static_cast<GLsizei>(width),
                    static_cast<GLsizei>(height), GL_RGBA, GL_UNSIGNED_BYTE, rgba.data());
    PadSoftwareFrameEdges(rgba.data(), width, height, GL_RGBA);
    PresentHardwareFrame(static_cast<GLsizei>(width), static_cast<GLsizei>(height));
}

void DestroyHardwareRendererContext() {
    if (vulkan::IsRequested()) {
        vulkan::NotifyContextDestroy();
        return;
    }
    if (g_gl.ready && g_gl.hw_registered && g_gl.hw.context_destroy != nullptr) {
        g_gl.hw.context_destroy();
    }
    g_gl.ready = false;
}

void DestroyHardwareContext() {
    vulkan::Destroy();
    if (g_gl.display == EGL_NO_DISPLAY) return;
    // Framebuffer objects belong to the EGL context. Delete them while that
    // context is still current; an unbound glDelete* is undefined on Android.
    emucoreh::shader_chain_present::Destroy();
    emucoreh::shader_effect::Destroy();
    DestroyFramebuffer();
    if (g_gl.context != EGL_NO_CONTEXT) {
        eglMakeCurrent(g_gl.display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    }
    if (g_gl.surface != EGL_NO_SURFACE) {
        eglDestroySurface(g_gl.display, g_gl.surface);
        g_gl.surface = EGL_NO_SURFACE;
    }
    if (g_gl.context != EGL_NO_CONTEXT) {
        eglDestroyContext(g_gl.display, g_gl.context);
        g_gl.context = EGL_NO_CONTEXT;
    }
    if (g_gl.display != EGL_NO_DISPLAY) {
        eglTerminate(g_gl.display);
        g_gl.display = EGL_NO_DISPLAY;
    }
    g_gl.config = nullptr;
    g_gl.ready = false;
    g_gl.failed = false;
    g_gl.hw_registered = false;
    g_gl.hw = retro_hw_render_callback{};
}

// The timing given for a frame counts for that frame only.
void SwapWindow() {
    const EglTiming& egl = EglTimingFunctions();
    const vulkan::FrameTiming timing = std::exchange(g_frontend.frame_timing, {});
    EGLuint64KHR id = 0;
    const bool traced = g_gl.traces_frames && timing.due > 0 && egl.next_id(g_gl.display, g_gl.surface, &id);
    if (timing.present > 0 && egl.set_time != nullptr) egl.set_time(g_gl.display, g_gl.surface, timing.present);
    eglSwapBuffers(g_gl.display, g_gl.surface);
    if (traced) g_gl.trace.Push(id, timing.due);
}

// How long after its due time the GPU finished a recent frame. Every frame is told once.
int64_t TakeFrameSpan() {
    if (vulkan::IsActive()) return vulkan::TakeFrameSpan();
    if (!g_gl.traces_frames || g_gl.surface == EGL_NO_SURFACE) return FrameTrace::kUnsupported;
    // The newest ones are still being drawn; asking for them would only cost time.
    while (g_gl.trace.Count() > 2) {
        const FrameTrace::Frame frame = g_gl.trace.Oldest();
        const EGLint name = EGL_RENDERING_COMPLETE_TIME_ANDROID;
        EGLnsecsANDROID done = EGL_TIMESTAMP_INVALID_ANDROID;
        const bool known = EglTimingFunctions().timestamps(g_gl.display, g_gl.surface, frame.id, 1, &name, &done);
        if (known && done == EGL_TIMESTAMP_PENDING_ANDROID && !g_gl.trace.Full()) return FrameTrace::kNoFrame;
        g_gl.trace.Pop();
        if (known && done > frame.due) return done - frame.due;
    }
    return FrameTrace::kNoFrame;
}

void RetroVideoRefresh(const void* data, unsigned width, unsigned height, size_t pitch) {
    (void)pitch;
    // Null callbacks repeat an old image; they are not new game frames.
    if (data != nullptr) g_frontend.video_frames.fetch_add(1);
    if (data == RETRO_HW_FRAME_BUFFER_VALID) {
        g_frontend.frame_width = width;
        g_frontend.frame_height = height;
        if (vulkan::IsActive()) {
            const int mode = g_frontend.display_aspect_mode.load();
            const double aspect = DisplayAspectForMode(mode, g_frontend.aspect_ratio.load());
            vulkan::SetFrameTiming(std::exchange(g_frontend.frame_timing, {}));
            vulkan::Present(width, height, aspect, mode == 0, mode == 1);
            return;
        }
        PresentHardwareFrame(static_cast<GLsizei>(width), static_cast<GLsizei>(height));
        g_gl.has_frame = g_gl.fbo != 0;
        if (g_gl.surface != EGL_NO_SURFACE) SwapWindow();
        return;
    }

    // The display keeps showing the last frame. Swapping here would show a back buffer
    // nothing was drawn to, which is an older frame or garbage.
    if (data == nullptr) return;

    g_frontend.frame_width = width;
    g_frontend.frame_height = height;
    if (vulkan::IsActive()) {
        const int mode = g_frontend.display_aspect_mode.load();
        const double aspect = DisplayAspectForMode(mode, g_frontend.aspect_ratio.load());
        vulkan::SetFrameTiming(std::exchange(g_frontend.frame_timing, {}));
        vulkan::PresentSoftware(data, width, height, pitch, aspect, mode == 0, mode == 1);
        return;
    }
    PresentSoftwareFrame(data, width, height, pitch);
    g_gl.has_frame = g_gl.fbo != 0;
    if (g_gl.surface != EGL_NO_SURFACE) SwapWindow();
}

// A new surface is black until something is drawn, and a paused core draws nothing.
// False if there is no finished frame to show.
bool RepeatLastFrame() {
    g_frontend.frame_timing = {};
    const unsigned width = g_frontend.frame_width;
    const unsigned height = g_frontend.frame_height;
    if (width == 0 || height == 0) return false;
    if (vulkan::IsRequested()) {
        const int mode = g_frontend.display_aspect_mode.load();
        const double aspect = DisplayAspectForMode(mode, g_frontend.aspect_ratio.load());
        return vulkan::PresentAgain(width, height, aspect, mode == 0, mode == 1);
    }
    if (!g_gl.has_frame || g_gl.surface == EGL_NO_SURFACE) return false;
    PresentHardwareFrame(static_cast<GLsizei>(width), static_cast<GLsizei>(height));
    return eglSwapBuffers(g_gl.display, g_gl.surface) == EGL_TRUE;
}

// ---------------------------------------------------------------------------
// Input.
// ---------------------------------------------------------------------------
// The Kotlin layer keeps the EmuCoreH active-low pad bitmask convention:
//   0 Select, 3 Start, 4 Up, 5 Right, 6 Down, 7 Left,
//   10 L1, 11 R1, 12 Triangle, 13 Circle, 14 Cross, 15 Square.
int16_t RetroInputState(unsigned port, unsigned device, unsigned index, unsigned id) {
    if (port > 1) return 0;
    if (device == RETRO_DEVICE_LIGHTGUN) {
        auto gun = g_frontend.lightgun[port];
        const auto aim = emucoreh::MapVisibleGunAim(gun.x, gun.y,
            g_frontend.frame_width, g_frontend.frame_height,
            g_frontend.crop_left.load(), g_frontend.crop_top.load(),
            g_frontend.crop_right.load(), g_frontend.crop_bottom.load());
        gun.x = aim.first;
        gun.y = aim.second;
        return emucoreh::ReadLightGun(gun, g_frontend.pad_buttons[port].load(), id);
    }
    auto pressed = [port](int bit) { return (g_frontend.pad_buttons[port].load() & (1u << bit)) == 0; };

    if (device == RETRO_DEVICE_JOYPAD) {
        uint16_t active = 0;
        if (pressed(4)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_UP;
        if (pressed(6)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_DOWN;
        if (pressed(7)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_LEFT;
        if (pressed(5)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_RIGHT;
        if (pressed(12)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_X;  // Triangle
        const bool saturn = g_core_id.load() == 3;
        if (pressed(13)) active |= 1u << (saturn ? RETRO_DEVICE_ID_JOYPAD_R : RETRO_DEVICE_ID_JOYPAD_A);  // C / Circle
        if (pressed(14)) active |= 1u << (saturn ? RETRO_DEVICE_ID_JOYPAD_A : RETRO_DEVICE_ID_JOYPAD_B);  // B / Cross
        if (pressed(15)) active |= 1u << (saturn ? RETRO_DEVICE_ID_JOYPAD_B : RETRO_DEVICE_ID_JOYPAD_Y);  // A / Square
        if (pressed(10)) active |= 1u << (saturn ? RETRO_DEVICE_ID_JOYPAD_Y : RETRO_DEVICE_ID_JOYPAD_L);  // X / L1
        if (pressed(11)) active |= 1u << (saturn ? RETRO_DEVICE_ID_JOYPAD_L : RETRO_DEVICE_ID_JOYPAD_R);  // Z / R1
        // The Dreamcast pad's analog L/R triggers are read from the libretro
        // L2/R2 ids by the core (get_analog_trigger), with the digital mask as
        // fallback.
        if (pressed(8)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_L2;
        if (pressed(9)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_R2;
        // Arcade (Naomi/Atomiswave) service switches: the core maps L3 to Test
        // and R3 to Service, SELECT to Coin and L to Insert Card.
        if (pressed(1)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_L3;
        if (pressed(2)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_R3;
        if (pressed(3)) active |= 1u << RETRO_DEVICE_ID_JOYPAD_START;
        if (pressed(0) || (g_frontend.lightgun[port].buttons & 8) != 0) active |= 1u << RETRO_DEVICE_ID_JOYPAD_SELECT;
        if (id == RETRO_DEVICE_ID_JOYPAD_MASK) return static_cast<int16_t>(active);
        if (id < 16) return (active & (1u << id)) != 0 ? 1 : 0;
        return 0;
    }

    if (device == RETRO_DEVICE_ANALOG) {
        if (g_core_id.load() == 2 && index == RETRO_DEVICE_INDEX_ANALOG_BUTTON)
            return emucoreh::ReadModel3Trigger(2, g_frontend.model3_triggers[port].load(), id);
        const int axis_offset = index == RETRO_DEVICE_INDEX_ANALOG_RIGHT ? 2 : 0;
        if (id == RETRO_DEVICE_ID_ANALOG_X) return g_frontend.pad_analog[port][axis_offset + 0].load();
        if (id == RETRO_DEVICE_ID_ANALOG_Y) return g_frontend.pad_analog[port][axis_offset + 1].load();
        return 0;
    }

    return 0;
}

bool RetroSetRumbleState(unsigned port, retro_rumble_effect effect, uint16_t strength) {
    if (port >= 2) return false;
    const uint8_t intensity = static_cast<uint8_t>((static_cast<uint32_t>(strength) + 128U) / 257U);
    switch (effect) {
        case RETRO_RUMBLE_STRONG:
            g_frontend.rumble_strong[port].store(intensity);
            return true;
        case RETRO_RUMBLE_WEAK:
            g_frontend.rumble_weak[port].store(intensity);
            return true;
        default:
            return false;
    }
}

void RetroInputPoll() {}

}  // namespace

// ---------------------------------------------------------------------------
// JNI surface. All functions are instance methods of
// com.sbro.emucoreh.core.NativeCoreBridge.
// ---------------------------------------------------------------------------
extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_configureVulkanDriver(
    JNIEnv* env, jobject, jstring path, jstring hook_directory, jstring) {
    return emucoreh::vulkan::ConfigureDriver(ToString(env, path), ToString(env, hook_directory))
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_vulkanDriverStatus(JNIEnv* env, jobject) {
    return env->NewStringUTF(emucoreh::vulkan::DriverStatus());
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_vulkanDriverName(JNIEnv* env, jobject) {
    return env->NewStringUTF(emucoreh::vulkan::DriverName().c_str());
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    EmuCoreHAchievementsSetJavaVm(vm);
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_OK) {
        EmuCoreHAchievementsInitializeJava(env);
        if (!InitializeStorageVfs(vm, env)) return JNI_ERR;
    }
    LOGI("emucoreh_jni loaded");
    return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM*, void*) {
    EmuCoreHAchievementsShutdown();
}

// A function of the Dreamcast core that is not part of the libretro interface.
void* EmuCoreHEchDcSymbol(const char* name) {
    void* handle = RetainCoreLibrary(0);
    return handle != nullptr ? dlsym(handle, name) : nullptr;
}

void* EmuCoreHRunningCoreSymbol(const char* name) {
    void* handle = RetainCoreLibrary(g_core_id.load());
    return handle != nullptr ? dlsym(handle, name) : nullptr;
}

int EmuCoreHRunningCoreId() {
    return g_core_id.load();
}

void* EmuCoreHGetMemoryData(unsigned id) {
    return g_core.get_memory_data != nullptr ? g_core.get_memory_data(id) : nullptr;
}

size_t EmuCoreHGetMemorySize(unsigned id) {
    return g_core.get_memory_size != nullptr ? g_core.get_memory_size(id) : 0;
}

JNIEXPORT jboolean JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeSelectCore(JNIEnv*, jobject, jint core_id) {
    if (core_id < 0 || core_id > 3) return JNI_FALSE;
    std::lock_guard<std::mutex> core_lock(g_frontend.core_mutex);
    if (g_core_id.load() == core_id) return LoadCoreLocked() ? JNI_TRUE : JNI_FALSE;
    // Kotlin joins the worker and destroys its session before reaching this boundary.
    if (g_frontend.core_initialized.load() || g_frontend.game_loaded.load()) return JNI_FALSE;
    std::lock_guard<std::mutex> load_lock(g_core_load_mutex);
    // Reset the active API without unmapping a library used by surviving TLS owners.
    // destroySession still calls retro_unload_game/retro_deinit before this boundary.
    g_core = {};
    g_core_id.store(core_id);
    ClearSoftwareFrameSnapshot();
    for (auto& triggers : g_frontend.model3_triggers) triggers.store(0);
    for (auto& analog_mode : g_frontend.pad_analog_mode) analog_mode.store(false);
    g_frontend.aspect_ratio.store(0.0);
    {
        std::lock_guard<std::mutex> state_lock(g_frontend.mutex);
        g_frontend.options.clear();
        g_frontend.registered_options.clear();
        g_frontend.update_display_callback = {};
        g_frontend.disk_control = {};
        g_frontend.options_dirty.store(false);
        g_frontend.frame_width = 0;
        g_frontend.frame_height = 0;
        g_frontend.pixel_format = RETRO_PIXEL_FORMAT_XRGB8888;
        g_frontend.av_info_refresh_pending.store(true);
        g_frontend.shutdown_requested.store(false);
    }
    {
        std::lock_guard<std::mutex> serial_lock(g_game_serial_mutex);
        g_game_serial.clear();
    }
    // LoadCoreLocked takes the loader mutex itself, so defer loading to createSession.
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_probeSegaDiscDescriptor(JNIEnv*, jobject, jint descriptor) {
    if (descriptor < 0) return 0;
    void* handle = RetainCoreLibrary(1);
    auto probe = handle ? reinterpret_cast<int (*)(int)>(dlsym(handle, "ech_md_probe_disc_fd")) : nullptr;
    const int result = probe != nullptr ? probe(descriptor) : 0;
    if (result != 0) return result;
    handle = RetainCoreLibrary(3);
    probe = handle ? reinterpret_cast<int (*)(int)>(dlsym(handle, "saturn_probe_disc_fd")) : nullptr;
    return probe != nullptr ? probe(descriptor) : 0;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_probeSegaDisc(JNIEnv* env, jobject, jstring path) {
    const std::string file = ToString(env, path);
    if (file.empty()) return 0;
    // Probe without touching the running core; its DSO remains mapped when this
    // coroutine/scanner thread later runs native thread-local destructors.
    void* handle = RetainCoreLibrary(1);
    auto probe = handle ? reinterpret_cast<int (*)(const char*)>(dlsym(handle, "ech_md_probe_disc")) : nullptr;
    const int result = probe != nullptr ? probe(file.c_str()) : 0;
    if (result != 0) return result;
    handle = RetainCoreLibrary(3);
    probe = handle ? reinterpret_cast<int (*)(const char*)>(dlsym(handle, "saturn_probe_disc")) : nullptr;
    return probe != nullptr ? probe(file.c_str()) : 0;
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_saturnDiscMetadata(JNIEnv* env, jobject, jstring path) {
    const std::string file = ToString(env, path);
    if (file.empty()) return nullptr;
    void* handle = RetainCoreLibrary(3);
    using Metadata = int (*)(const char*, char*, size_t, char*, size_t);
    auto metadata = handle ? reinterpret_cast<Metadata>(dlsym(handle, "saturn_disc_metadata")) : nullptr;
    char title[113]{}, serial[11]{};
    if (!metadata || metadata(file.c_str(), title, sizeof(title), serial, sizeof(serial)) != 2) return nullptr;
    return env->NewStringUTF((std::string(title) + '\n' + serial).c_str());
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeInit(JNIEnv* env, jobject, jstring system_dir,
                                                        jstring save_dir, jstring core_assets_dir) {
    std::lock_guard<std::mutex> lock(g_frontend.mutex);
    g_frontend.system_dir = ToString(env, system_dir);
    g_frontend.save_dir = ToString(env, save_dir);
    g_frontend.default_save_dir = g_frontend.save_dir;
    g_frontend.core_assets_dir = ToString(env, core_assets_dir);
    LOGI("nativeInit system=%s save=%s", g_frontend.system_dir.c_str(), g_frontend.save_dir.c_str());
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeInstallCrashReporter(JNIEnv* env, jobject,
                                                                        jstring log_path) {
#ifndef NDEBUG
    emucoreh::crash::InstallCrashReporter(ToString(env, log_path).c_str());
#endif
}

JNIEXPORT jlong JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_createSession(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_frontend.core_mutex);
    if (!LoadCoreLocked()) return 0;
    if (!g_frontend.core_initialized.load()) {
        for (auto& triggers : g_frontend.model3_triggers) triggers.store(0);
        ClearSoftwareFrameSnapshot();
        {
            std::lock_guard<std::mutex> state_lock(g_frontend.mutex);
            g_frontend.disk_control = {};
        }
        g_core.set_environment(EnvironmentCallback);
        g_core.set_video_refresh(RetroVideoRefresh);
        g_core.set_audio_sample(RetroAudioSample);
        g_core.set_audio_sample_batch(RetroAudioSampleBatchWrapper);
        g_core.set_input_poll(RetroInputPoll);
        g_core.set_input_state(RetroInputState);
        {
            emucoreh::CoreThreadNameScope core_threads;
            g_core.init();
        }
        g_frontend.core_initialized.store(true);
        LOGI("retro_init complete");
    }
    g_frontend.shutdown_requested.store(false);
    return reinterpret_cast<jlong>(&g_frontend);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_destroySession(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return;
    std::lock_guard<std::mutex> lock(g_frontend.core_mutex);
    ClearSoftwareFrameSnapshot();
    g_frontend.time_control.store(0);
#ifndef NDEBUG
    {
        std::lock_guard<std::mutex> lock(g_frontend.saturn_audio_mutex);
        g_frontend.saturn_audio_fingerprint_enabled = false;
    }
#endif
    for (auto& triggers : g_frontend.model3_triggers) triggers.store(0);
    for (int port = 0; port < 2; ++port) {
        g_frontend.rumble_strong[port].store(0);
        g_frontend.rumble_weak[port].store(0);
    }
    EmuCoreHAchievementsOnSessionEnd();
    // The frame worker has already joined. Rebind its EGL context on this
    // teardown thread before ECH-DC releases GPU resources in context_destroy
    // and retro_unload_game. Otherwise repeated game exits can corrupt GL
    // state and crash the following launch.
    if (g_gl.display != EGL_NO_DISPLAY && g_gl.surface != EGL_NO_SURFACE &&
        g_gl.context != EGL_NO_CONTEXT &&
        !eglMakeCurrent(g_gl.display, g_gl.surface, g_gl.surface, g_gl.context)) {
        LOGE("Unable to bind EGL context for session teardown: 0x%x", eglGetError());
    }
    DestroyHardwareRendererContext();
    if (g_frontend.game_loaded.load()) {
        if (g_core.unload_game != nullptr) g_core.unload_game();
        g_frontend.game_loaded.store(false);
    }
    // A full core teardown is required between sessions: ECH-DC builds its
    // renderer during retro_init/retro_load_game and releases it in
    // retro_deinit, which is what makes a renderer change take effect on the
    // next boot. Emulator::init() in the core is re-armed for the Terminated
    // state so repeated init/deinit cycles in one process stay safe.
    if (g_frontend.core_initialized.load()) {
        if (g_core.deinit != nullptr) g_core.deinit();
        g_frontend.core_initialized.store(false);
    }
    {
        std::lock_guard<std::mutex> state_lock(g_frontend.mutex);
        g_frontend.disk_control = {};
    }
    DestroyHardwareContext();
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_runFrame(JNIEnv* env, jobject, jlong handle) {
    emucoreh::RunNativeFrame([&] {
        if (g_frontend.shutdown_requested.load()) {
            const char* detail = g_core.boot_error ? g_core.boot_error() : nullptr;
            env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),
                          detail && *detail ? detail : "ECH-DC requested shutdown");
            return;
        }
        if (handle == 0 || !g_frontend.core_initialized.load()) return;
        if (!EnsureHardwareContext()) return;
        // ECH-DC updates its AV geometry when internal resolution changes. The
        // render target must grow before the next retro_run(), otherwise 4x and
        // higher frames are clipped to the old (for example 3x) framebuffer.
        if (g_frontend.av_info_refresh_pending.exchange(false)) {
            if (g_core.get_system_av_info != nullptr) {
                retro_system_av_info info{};
                g_core.get_system_av_info(&info);
                if (info.geometry.aspect_ratio > 0.01) {
                    g_frontend.aspect_ratio.store(info.geometry.aspect_ratio);
                }
            }
            if (!vulkan::IsRequested() && !CreatePresentFramebuffer()) {
                g_frontend.av_info_refresh_pending.store(true);
                return;
            }
        }
        if (g_frontend.options_display_dirty.exchange(false)) {
            // Queries options through the environment interface, so not under the options lock, and
            // writes core globals that retro_run uses, so on this thread.
            retro_core_options_update_display_callback_t update_display = nullptr;
            {
                std::lock_guard<std::mutex> lock(g_frontend.mutex);
                update_display = g_frontend.update_display_callback.callback;
            }
            if (update_display != nullptr) update_display();
        }
        const int64_t audio_before = g_frontend.audio_source_frames.load();
        if (g_core.run != nullptr) g_core.run();
        const int32_t audio_run = static_cast<int32_t>(
            std::min<int64_t>(g_frontend.audio_source_frames.load() - audio_before, kAudioSourceRate / 10));
        const int32_t audio_peak = g_frontend.audio_run_frames.load();
        g_frontend.audio_run_frames.store(std::max(audio_run, audio_peak - audio_peak / 128));
        if (g_frontend.shutdown_requested.load()) {
            const char* detail = g_core.boot_error ? g_core.boot_error() : nullptr;
            env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),
                          detail && *detail ? detail : "ECH-DC requested shutdown");
            return;
        }
        EmuCoreHAchievementsOnFrame();
    }, [&](const char* message) {
        // Stop further frames after a native renderer failure; the Kotlin
        // run loop handles the pending Java exception and reports the error.
        g_frontend.shutdown_requested.store(true);
        LOGE("Native frame failed: %s", message);
        if (!env->ExceptionCheck()) {
            jclass exceptionClass = env->FindClass("java/lang/IllegalStateException");
            if (exceptionClass != nullptr) env->ThrowNew(exceptionClass, message);
        }
    });
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setTimeControl(JNIEnv*, jobject, jint mode) {
    const int safe_mode = mode >= 0 && mode <= 1 ? mode : 0;
    g_frontend.time_control.store(safe_mode);
    LOGI("Time control mode=%d", safe_mode);
}

JNIEXPORT jboolean JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_ensureHardwareContext(JNIEnv*, jobject) {
    return EnsureHardwareContext() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_repeatLastFrame(JNIEnv*, jobject, jlong handle) {
    if (handle == 0 || !g_frontend.core_initialized.load() || g_frontend.shutdown_requested.load()) return 1;
    if (!EnsureHardwareContext()) return 0;
    bool shown = false;
    emucoreh::RunNativeFrame([&] { shown = RepeatLastFrame(); },
                             [](const char* message) { LOGW("Last frame not repeated: %s", message); });
    return shown ? 2 : 1;
}

JNIEXPORT jboolean JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_hardwareContextFailed(JNIEnv*, jobject) {
    return HardwareContextFailed() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setDisplayAspectRatio(JNIEnv*, jobject, jint mode) {
    g_frontend.display_aspect_mode.store(mode >= 0 && mode <= 4 ? mode : 1);
}

// Tells the display how often the game shows a new picture; 0 takes it back. Only a switch
// without a visible interruption is asked for where Android can tell the difference (API 31).
static void AnnounceFrameRate(ANativeWindow* window, float rate) {
    using SetWithStrategy = int32_t (*)(ANativeWindow*, float, int8_t, int8_t);
    using SetRate = int32_t (*)(ANativeWindow*, float, int8_t);
    static void* const library = dlopen("libnativewindow.so", RTLD_NOW);
    if (library == nullptr) {
        LOGW("No display frame rate: libnativewindow.so did not open");
        return;
    }
    static const auto set_with_strategy = reinterpret_cast<SetWithStrategy>(
        dlsym(library, "ANativeWindow_setFrameRateWithChangeStrategy"));
    static const auto set_rate = reinterpret_cast<SetRate>(dlsym(library, "ANativeWindow_setFrameRate"));
    constexpr int8_t kFixedSource = 1;
    constexpr int8_t kOnlyIfSeamless = 0;
    int32_t result = -1;
    if (set_with_strategy != nullptr) result = set_with_strategy(window, rate, kFixedSource, kOnlyIfSeamless);
    else if (set_rate != nullptr) result = set_rate(window, rate, kFixedSource);
    LOGI("Display frame rate %.2f: %d", rate, result);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setDisplayFrameRate(JNIEnv*, jobject, jfloat rate) {
    std::lock_guard<std::mutex> lock(g_frontend.mutex);
    if (g_frontend.display_frame_rate == rate) return;
    g_frontend.display_frame_rate = rate;
    if (g_frontend.window != nullptr) AnnounceFrameRate(g_frontend.window, rate);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setFrameTiming(JNIEnv*, jobject, jlong due, jlong present, jlong lead) {
    g_frontend.frame_timing = {due, present, lead};
}

JNIEXPORT jlong JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_takeFrameSpan(JNIEnv*, jobject) {
    return TakeFrameSpan();
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setSurface(JNIEnv* env, jobject, jlong handle,
                                                        jobject surface, jint renderer) {
    if (handle == 0) return -1;
    ANativeWindow* window = nullptr;
    if (surface != nullptr) {
        window = ANativeWindow_fromSurface(env, surface);
    }

    uint32_t generation = 0;
    {
        std::lock_guard<std::mutex> lock(g_frontend.mutex);
        if (g_frontend.window != nullptr) ANativeWindow_release(g_frontend.window);
        g_frontend.window = window;
        if (window != nullptr && g_frontend.display_frame_rate > 0.0f)
            AnnounceFrameRate(window, g_frontend.display_frame_rate);
        g_frontend.requested_renderer = renderer;
        generation = ++g_frontend.window_generation;
    }
    return window != nullptr && renderer == core_renderer::kVulkan &&
           !vulkan::Prepare(window, generation) ? -2 : 0;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeSetOption(JNIEnv* env, jobject, jstring key,
                                                             jstring value) {
    if (key == nullptr || value == nullptr) return;
    {
        std::lock_guard<std::mutex> lock(g_frontend.mutex);
        auto [option, added] = g_frontend.options.try_emplace(ToString(env, key));
        std::string new_value = ToString(env, value);
        // Setting the same value again must not make the core read all of its options.
        if (!added && option->second == new_value) return;
        option->second = std::move(new_value);
    }
    g_frontend.options_dirty.store(true);
    g_frontend.options_display_dirty.store(true);
    g_frontend.av_info_refresh_pending.store(true);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeSetShaderEffect(JNIEnv*, jobject, jint effect) {
    emucoreh::shader_effect::Set(effect);
    vulkan::SetShaderEffect(effect);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeSetShaderPreset(JNIEnv* env, jobject,
                                                                     jstring path, jboolean enabled) {
    emucoreh::shader_chain::SetPreset(ToString(env, path), enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeShaderPresetFailed(JNIEnv*, jobject) {
    return emucoreh::shader_chain::HasFailed() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_loadBiosOnly(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return -1;

    {
        std::lock_guard<std::mutex> serial_lock(g_game_serial_mutex);
        g_game_serial.clear();
    }
    std::lock_guard<std::mutex> lock(g_frontend.core_mutex);
    if (!LoadCoreLocked() || !g_frontend.core_initialized.load()) return -2;
    if (g_frontend.game_loaded.load()) {
        if (g_core.unload_game != nullptr) g_core.unload_game();
        g_frontend.game_loaded.store(false);
    }

    // An empty content path makes the core boot its BIOS without a disc.
    retro_game_info info{};
    info.path = "";
    bool loaded = false;
    {
        // Unnamed worker threads started here are named for the ADPF session.
        // Saturn frames wait for the VDP2 renderer and the disc reader that are started here.
        emucoreh::CoreThreadNameScope core_threads(g_core_id.load() == 3);
        loaded = g_core.load_game(&info);
    }
    if (!loaded) {
        LOGE("retro_load_game failed for BIOS-only boot");
        return -3;
    }
    if (g_core.set_controller_port_device != nullptr) {
        for (unsigned port = 0; port < 4; ++port) {
            g_core.set_controller_port_device(port, RETRO_DEVICE_JOYPAD);
        }
    }
    g_frontend.game_loaded.store(true);
    g_frontend.shutdown_requested.store(false);
    g_frontend.av_info_refresh_pending.store(true);
    LOGI("Loaded BIOS without content");
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_loadDisc(JNIEnv* env, jobject, jlong handle, jstring path) {
    if (handle == 0 || path == nullptr) return -1;
    const std::string path_string = ToString(env, path);
    if (path_string.empty()) return -1;

    {
        std::lock_guard<std::mutex> serial_lock(g_game_serial_mutex);
        g_game_serial.clear();
    }
    std::lock_guard<std::mutex> lock(g_frontend.core_mutex);
    ClearSoftwareFrameSnapshot();
    if (!LoadCoreLocked() || !g_frontend.core_initialized.load()) return -2;
    if (g_frontend.game_loaded.load()) {
        if (g_core.unload_game != nullptr) g_core.unload_game();
        g_frontend.game_loaded.store(false);
    }

    retro_game_info info{};
    info.path = path_string.c_str();
    bool loaded = false;
    {
        // Unnamed worker threads started here are named for the ADPF session.
        // Saturn frames wait for the VDP2 renderer and the disc reader that are started here.
        emucoreh::CoreThreadNameScope core_threads(g_core_id.load() == 3);
        loaded = g_core.load_game(&info);
    }
    if (!loaded) {
        LOGE("retro_load_game failed for %s", path_string.c_str());
        return -3;
    }
    // Frontends announce the attached pads after loading. ECH-DC builds its
    // Maple devices (controller + VMU in each expansion slot) from this call.
    if (g_core.set_controller_port_device != nullptr) {
        for (unsigned port = 0; port < 4; ++port) {
            g_core.set_controller_port_device(port, RETRO_DEVICE_JOYPAD);
        }
    }
    g_frontend.game_loaded.store(true);
    g_frontend.shutdown_requested.store(false);
    g_frontend.av_info_refresh_pending.store(true);
    EmuCoreHAchievementsOnSessionStart();
    LOGI("Loaded content: %s", path_string.c_str());
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_changeDisc(JNIEnv* env, jobject, jlong handle, jstring path) {
    if (handle == 0 || path == nullptr) return emucoreh::kDiscInvalidPath;
    const std::string path_string = ToString(env, path);
    if (path_string.empty()) return emucoreh::kDiscInvalidPath;

    // The frontend dispatches this on the frame thread; the lifecycle lock also
    // prevents session teardown from invalidating a negotiated callback table.
    std::lock_guard<std::mutex> lock(g_frontend.core_mutex);
    if (handle != reinterpret_cast<jlong>(&g_frontend) || g_core.handle == nullptr ||
        !g_frontend.core_initialized.load() || !g_frontend.game_loaded.load()) return -2;
    if (g_core.get_input_mode != nullptr && g_core.get_input_mode() > 0) return -3;

    retro_disk_control_ext_callback callbacks{};
    {
        std::lock_guard<std::mutex> state_lock(g_frontend.mutex);
        callbacks = g_frontend.disk_control;
    }
    int result = emucoreh::kDiscInvalidPath;
    {
        // Saturn frames wait for the VDP2 renderer and the disc reader that are started here.
        emucoreh::CoreThreadNameScope core_threads(g_core_id.load() == 3);
        result = emucoreh::ChangeDisc(callbacks, path_string);
    }
    if (result == emucoreh::kDiscChanged) LOGI("Changed disc: %s", path_string.c_str());
    else LOGW("Disc change failed: %d", result);
    return result;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setPadButtons(JNIEnv*, jobject, jlong handle,
                                                           jint port, jint buttons) {
    if (handle == 0 || port < 0 || port > 1) return;
    g_frontend.pad_buttons[port].store(static_cast<uint16_t>(buttons & 0xFFFF));
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setPadAnalog(JNIEnv*, jobject, jlong handle, jint port,
                                                          jint lx, jint ly, jint rx, jint ry) {
    if (handle == 0 || port < 0 || port > 1) return;
    auto scale = [](jint value) -> int16_t {
        const int scaled = (value - 128) * 256;
        return static_cast<int16_t>(std::clamp(scaled, -32768, 32767));
    };
    g_frontend.pad_analog[port][0].store(scale(lx));
    g_frontend.pad_analog[port][1].store(scale(ly));
    g_frontend.pad_analog[port][2].store(scale(rx));
    g_frontend.pad_analog[port][3].store(scale(ry));
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setPadTriggers(JNIEnv*, jobject, jlong handle,
                                                          jint port, jint left, jint right) {
    if (handle == 0 || port < 0 || port > 1 || g_core_id.load() != 2) return;
    g_frontend.model3_triggers[port].store(emucoreh::PackModel3Triggers(left, right));
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setPadAnalogMode(JNIEnv*, jobject, jlong handle, jint port,
                                                              jboolean enabled) {
    if (handle == 0 || port < 0 || port > 1) return;
    g_frontend.pad_analog_mode[port].store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setControllerDevice(JNIEnv*, jobject, jlong handle,
                                                               jint port, jint device) {
    if (handle == 0 || port < 0 || port > 1 || g_core.set_controller_port_device == nullptr) return;
    g_core.set_controller_port_device(port, device == RETRO_DEVICE_LIGHTGUN ? RETRO_DEVICE_LIGHTGUN : RETRO_DEVICE_JOYPAD);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setLightGunState(JNIEnv*, jobject, jlong handle,
    jint port, jfloat x, jfloat y, jint buttons, jboolean offscreen) {
    if (handle == 0 || port < 0 || port > 1) return;
    g_frontend.lightgun[port] = {x, y, static_cast<unsigned>(buttons & 63), offscreen == JNI_TRUE};
    if (g_core.set_cabinet_buttons != nullptr) g_core.set_cabinet_buttons(port, (buttons >> 4) & 3);
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getArcadeInputMode(JNIEnv*, jobject, jlong handle) {
    return handle != 0 && g_core.get_input_mode != nullptr ? g_core.get_input_mode() : -1;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setLightGunCursorEnabled(JNIEnv*, jobject, jboolean enabled) {
    if (g_core.set_lightgun_cursor_visible != nullptr) g_core.set_lightgun_cursor_visible(enabled == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getPadState(JNIEnv*, jobject, jlong handle, jint port) {
    if (handle == 0 || port < 0 || port > 1) return -1;
    const int analog = g_frontend.pad_analog_mode[port].load() ? 1 : 0;
    const int strong = g_frontend.rumble_strong[port].load();
    const int weak = g_frontend.rumble_weak[port].load();
    return (analog << 16) | (strong << 8) | weak;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_flushSaves(JNIEnv*, jobject, jlong handle) {
    if (handle != 0 && g_core.flush_saves != nullptr) g_core.flush_saves();
}

// A state taken from the core, kept outside of it until a thread that may wait writes it down.
struct CapturedState {
    // calloc: a core may fill less than it asked for, and the rest of the file must be zeros.
    std::unique_ptr<uint8_t, decltype(&std::free)> data{nullptr, &std::free};
    size_t size = 0;
};

static void* AllocateState(void* context, size_t size) {
    auto* state = static_cast<CapturedState*>(context);
    state->size = size;
    state->data.reset(size != 0 ? static_cast<uint8_t*>(std::calloc(size, 1)) : nullptr);
    return state->data.get();
}

static int CaptureState(CapturedState& state) {
    if (g_core.save_state != nullptr) {
        if (g_core.save_state(AllocateState, &state)) return 0;
        return state.data ? -3 : -2;
    }
    if (g_core.serialize == nullptr) return -1;
    if (AllocateState(&state, g_core.serialize_size != nullptr ? g_core.serialize_size() : 0) == nullptr) return -2;
    return g_core.serialize(state.data.get(), state.size) ? 0 : -3;
}

static bool WriteFully(int fd, const uint8_t* data, size_t size) {
    while (size > 0) {
        const ssize_t written = TEMP_FAILURE_RETRY(write(fd, data, size));
        if (written <= 0) return false;
        data += written;
        size -= static_cast<size_t>(written);
    }
    return true;
}

static int WriteStateFile(const CapturedState& state, const uint8_t* header, size_t header_size,
                          const std::string& path, bool durable) {
    const int fd = TEMP_FAILURE_RETRY(open(path.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0660));
    if (fd < 0) return -4;
    // A file renamed before its data is on the disk may be empty after a power loss.
    const bool written = WriteFully(fd, header, header_size) &&
                         WriteFully(fd, state.data.get(), state.size) && (!durable || fsync(fd) == 0);
    return close(fd) == 0 && written ? 0 : -5;
}

static jint RestoreState(const uint8_t* data, size_t size) {
    emucoreh::CoreThreadNameScope core_threads;
    if (!EmuCoreHAchievementsAllowHelp()) return -6;
    if (!g_core.unserialize(data, size)) return -3;
    EmuCoreHAchievementsOnStateLoaded();
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_saveState(JNIEnv* env, jobject, jlong handle, jstring path) {
    if (handle == 0 || path == nullptr) return -1;
    const std::string path_string = ToString(env, path);
    if (path_string.empty()) return -2;
    CapturedState state;
    const int captured = CaptureState(state);
    return captured == 0 ? WriteStateFile(state, nullptr, 0, path_string, false) : captured;
}

JNIEXPORT jlong JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_captureState(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return 0;
    auto state = std::make_unique<CapturedState>();
    return CaptureState(*state) == 0 ? reinterpret_cast<jlong>(state.release()) : 0;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_writeCapturedState(JNIEnv* env, jobject, jlong captured,
                                                                jbyteArray header, jstring path) {
    const auto* state = reinterpret_cast<const CapturedState*>(captured);
    if (state == nullptr || header == nullptr || path == nullptr) return -1;
    std::vector<uint8_t> header_bytes(static_cast<size_t>(env->GetArrayLength(header)));
    env->GetByteArrayRegion(header, 0, static_cast<jsize>(header_bytes.size()),
                            reinterpret_cast<jbyte*>(header_bytes.data()));
    return WriteStateFile(*state, header_bytes.data(), header_bytes.size(), ToString(env, path), true);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_releaseCapturedState(JNIEnv*, jobject, jlong captured) {
    delete reinterpret_cast<CapturedState*>(captured);
}

JNIEXPORT jintArray JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_captureSoftwareFrame(JNIEnv* env, jobject, jlong handle) {
    if (handle != reinterpret_cast<jlong>(&g_frontend) || g_core_id.load() != 1 ||
        !g_frontend.game_loaded.load()) return nullptr;
    std::lock_guard<std::mutex> lock(g_frontend.software_frame_mutex);
    const size_t pixels = static_cast<size_t>(g_frontend.software_frame_width) * g_frontend.software_frame_height;
    if (pixels == 0 || pixels != g_frontend.software_frame.size()) return nullptr;
    jintArray result = env->NewIntArray(static_cast<jsize>(pixels + 2));
    if (result == nullptr) return nullptr;
    const jint dimensions[] = {static_cast<jint>(g_frontend.software_frame_width),
                               static_cast<jint>(g_frontend.software_frame_height)};
    env->SetIntArrayRegion(result, 0, 2, dimensions);
    const auto width = static_cast<jsize>(g_frontend.software_frame_width);
    const auto height = static_cast<jsize>(g_frontend.software_frame_height);
    for (jsize y = 0; y < height; ++y) {
        const jsize row = g_frontend.software_frame_flipped ? height - 1 - y : y;
        env->SetIntArrayRegion(result, 2 + y * width, width,
                               g_frontend.software_frame.data() + static_cast<size_t>(row) * width);
    }
    return result;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_loadState(JNIEnv* env, jobject, jlong handle, jstring path) {
    if (handle == 0 || path == nullptr || g_core.unserialize == nullptr) return -1;
    const std::string path_string = ToString(env, path);
    if (path_string.empty()) return -2;

    std::ifstream in(path_string, std::ios::binary | std::ios::ate);
    if (!in.is_open()) return -2;
    const std::streamsize size = in.tellg();
    if (size <= 0) return -2;
    in.seekg(0, std::ios::beg);
    std::vector<uint8_t> buffer(static_cast<size_t>(size));
    if (!in.read(reinterpret_cast<char*>(buffer.data()), size)) return -3;
    return RestoreState(buffer.data(), buffer.size());
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_loadStateBytes(JNIEnv* env, jobject, jlong handle,
                                                            jbyteArray bytes, jint offset) {
    if (handle == 0 || bytes == nullptr || g_core.unserialize == nullptr) return -1;
    const jsize size = env->GetArrayLength(bytes);
    if (offset < 0 || offset >= size) return -2;
    jbyte* data = env->GetByteArrayElements(bytes, nullptr);
    if (data == nullptr) return -2;
    const jint result = RestoreState(reinterpret_cast<const uint8_t*>(data) + offset,
                                     static_cast<size_t>(size - offset));
    env->ReleaseByteArrayElements(bytes, data, JNI_ABORT);
    return result;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setDataRootOverride(JNIEnv* env, jobject,
                                                                  jstring path) {
    const std::string data_root = ToString(env, path);
    std::lock_guard<std::mutex> lock(g_frontend.mutex);
    g_frontend.save_dir = data_root.empty() ? g_frontend.default_save_dir : data_root;
}

// Turns one "ADDRESS VALUE" line into the eight-hex-digit groups the core's
// cheat parser expects, dropping the decoration some converters keep.
std::string NormalizeCheatCodeLine(const std::string& raw) {
    std::string result;
    size_t start = 0;
    while (start < raw.size()) {
        size_t end = raw.find_first_of(" \t", start);
        if (end == std::string::npos) end = raw.size();
        std::string token = raw.substr(start, end - start);
        start = end + 1;
        token.erase(std::remove_if(token.begin(), token.end(), [](unsigned char c) {
            return !std::isxdigit(c);
        }), token.end());
        if (token.empty()) continue;
        // The address group is always eight digits; a shorter trailing value is
        // the code's payload and is left-padded instead of rejected.
        if (token.size() < 8) token.insert(0, 8 - token.size(), '0');
        if (!result.empty()) result += ' ';
        result += token;
    }
    return result;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_loadCheats(JNIEnv* env, jobject, jstring source_path) {
    if (g_core.cheat_reset != nullptr) g_core.cheat_reset();
    if (source_path == nullptr || !g_frontend.game_loaded.load() || g_core.cheat_set == nullptr) {
        return;
    }
    const std::string path = ToString(env, source_path);
    std::ifstream input(path, std::ios::binary);
    if (!input) return;
    // The cheat manager stages one "// <label>" section per selected block,
    // followed by address/value code lines. Every section is handed to the
    // core as one libretro cheat entry.
    std::string codes;
    unsigned index = 0;
    std::string line;
    const auto set_cheat = [&] {
        if (!EmuCoreHAchievementsAllowHelp()) return false;
        g_core.cheat_set(index++, true, codes.c_str());
        EmuCoreHAchievementsOnHelp();
        return true;
    };
    while (std::getline(input, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        const size_t start = line.find_first_not_of(" \t");
        if (start == std::string::npos) continue;
        const std::string trimmed = line.substr(start);
        if (trimmed.rfind("//", 0) == 0 || trimmed.rfind("#", 0) == 0) {
            if (!codes.empty()) {
                if (!set_cheat()) return;
                codes.clear();
            }
            continue;
        }
        if (trimmed.rfind("Author", 0) == 0 && trimmed.find('=') != std::string::npos) continue;
        // Sega device codes contain meaningful hyphens, colons and non-hex letters.
        const std::string normalized = g_core_id.load() == 1
            ? trimmed.substr(0, trimmed.find("//"))
            : NormalizeCheatCodeLine(trimmed);
        if (normalized.empty()) continue;
        if (!codes.empty()) codes += g_core_id.load() == 1 ? '+' : ' ';
        codes += normalized;
    }
    if (!codes.empty()) set_cheat();
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_clearCheats(JNIEnv*, jobject) {
    if (g_core.cheat_reset != nullptr) g_core.cheat_reset();
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getSystemInfo(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_frontend.core_mutex);
    if (!LoadCoreLocked() || g_core.get_system_info == nullptr) {
        return env->NewStringUTF(CoreDisplayName());
    }
    retro_system_info info{};
    g_core.get_system_info(&info);
    std::string name = info.library_name != nullptr ? info.library_name : CoreDisplayName();
    std::string version = info.library_version != nullptr ? info.library_version : "";
    std::string result = version.empty() ? name : name + " " + version;
    return env->NewStringUTF(result.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeLastBootError(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_frontend.core_mutex);
    const char* detail = g_core.boot_error != nullptr ? g_core.boot_error() : nullptr;
    return detail != nullptr && *detail != '\0' ? env->NewStringUTF(detail) : nullptr;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_resetModel3AudioFingerprint(JNIEnv*, jobject) {
#ifndef NDEBUG
    if (g_core_id.load() != 2) return;
    void* handle = RetainCoreLibrary(2);
    auto reset = handle ? reinterpret_cast<void (*)()>(dlsym(handle, "ech_m3_reset_audio_fingerprint")) : nullptr;
    if (reset) reset();
#else
#endif
}

JNIEXPORT jlong JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_model3AudioFingerprint(JNIEnv*, jobject) {
#ifndef NDEBUG
    if (g_core_id.load() != 2) return 0;
    void* handle = RetainCoreLibrary(2);
    auto fingerprint = handle ? reinterpret_cast<uint64_t (*)()>(dlsym(handle, "ech_m3_audio_fingerprint")) : nullptr;
    return fingerprint ? static_cast<jlong>(fingerprint()) : 0;
#else
    return 0;
#endif
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_resetSaturnAudioFingerprint(JNIEnv*, jobject) {
#ifndef NDEBUG
    if (g_core_id.load() != 3) return;
    std::lock_guard<std::mutex> lock(g_frontend.saturn_audio_mutex);
    g_frontend.saturn_audio_hash = 14695981039346656037ull;
    g_frontend.saturn_audio_samples = 0;
    g_frontend.saturn_audio_nonzero = 0;
    g_frontend.saturn_audio_fingerprint_enabled = true;
#endif
}

JNIEXPORT jlong JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_saturnAudioFingerprint(JNIEnv*, jobject) {
#ifndef NDEBUG
    if (g_core_id.load() != 3) return 0;
    std::lock_guard<std::mutex> lock(g_frontend.saturn_audio_mutex);
    return static_cast<jlong>(g_frontend.saturn_audio_hash);
#else
    return 0;
#endif
}

JNIEXPORT jlong JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_saturnAudioNonzeroSamples(JNIEnv*, jobject) {
#ifndef NDEBUG
    if (g_core_id.load() != 3) return 0;
    std::lock_guard<std::mutex> lock(g_frontend.saturn_audio_mutex);
    return static_cast<jlong>(g_frontend.saturn_audio_nonzero);
#else
    return 0;
#endif
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getDiagnostics(JNIEnv* env, jobject) {
#ifdef NDEBUG
    return env->NewStringUTF("{}");
#else
    char buffer[256];
    std::snprintf(buffer, sizeof(buffer),
                  "{\"core\":\"%s\",\"initialized\":%d,\"game\":%d,\"renderer\":%d,\"w\":%u,\"h\":%u}",
                  CoreDisplayName(),
                  g_frontend.core_initialized.load() ? 1 : 0, g_frontend.game_loaded.load() ? 1 : 0,
                  g_frontend.requested_renderer, g_frontend.frame_width, g_frontend.frame_height);
    return env->NewStringUTF(buffer);
#endif
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_apiVersion(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_frontend.core_mutex);
    if (!LoadCoreLocked()) {
        jclass exception_class = env->FindClass("java/lang/IllegalStateException");
        if (exception_class != nullptr) {
            env->ThrowNew(exception_class, "ECH-DC libretro core could not be loaded");
        }
        return 0;
    }
    return static_cast<jint>(g_core.api_version != nullptr ? g_core.api_version() : RETRO_API_VERSION);
}

JNIEXPORT jintArray JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getDisplayRect(JNIEnv* env, jobject, jlong handle) {
    if (handle == 0) return nullptr;
    unsigned width = g_frontend.frame_width;
    unsigned height = g_frontend.frame_height;
    if (width == 0 || height == 0) {
        retro_system_av_info info{};
        if (LoadCoreLocked() && g_core.get_system_av_info != nullptr) {
            g_core.get_system_av_info(&info);
            width = info.geometry.base_width;
            height = info.geometry.base_height;
        }
    }
    jint values[4] = {0, 0, static_cast<jint>(width), static_cast<jint>(height)};
    jintArray result = env->NewIntArray(4);
    if (result != nullptr) env->SetIntArrayRegion(result, 0, 4, values);
    return result;
}

JNIEXPORT jfloatArray JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getPresentRect(JNIEnv* env, jobject) {
    float values[4] = {0, 0, 0, 0};
    ANativeWindow* window = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_frontend.mutex);
        window = g_frontend.window;
        if (window != nullptr) {
            const int win_width = ANativeWindow_getWidth(window);
            const int win_height = ANativeWindow_getHeight(window);
            const double aspect = g_frontend.frame_height > 0
                                      ? static_cast<double>(g_frontend.frame_width) / g_frontend.frame_height
                                      : g_frontend.aspect_ratio.load();
            const RectF rect = DisplayRectForMode(win_width, win_height, aspect);
            values[0] = rect.left;
            values[1] = rect.top;
            values[2] = rect.right;
            values[3] = rect.bottom;
        }
    }
    jfloatArray result = env->NewFloatArray(4);
    if (result != nullptr) env->SetFloatArrayRegion(result, 0, 4, values);
    return result;
}

JNIEXPORT jdouble JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getFrameRate(JNIEnv*, jobject, jlong handle) {
    if (handle == 0 || !LoadCoreLocked() || g_core.get_system_av_info == nullptr) return 60.0;
    if (g_core.get_refresh_rate != nullptr) return g_core.get_refresh_rate();
    retro_system_av_info info{};
    g_core.get_system_av_info(&info);
    return info.timing.fps > 0.0 ? info.timing.fps : 60.0;
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_nativeGameSerial(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_game_serial_mutex);
    if (g_game_serial.empty()) return nullptr;
    return env->NewStringUTF(g_game_serial.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_hasDiscMedia(JNIEnv*, jobject, jlong handle) {
    if (g_core_id.load() == 2) return JNI_FALSE;
    if (g_core_id.load() == 1 || g_core_id.load() == 3) {
        std::lock_guard<std::mutex> lock(g_frontend.mutex);
        return handle != 0 && g_frontend.game_loaded.load() &&
            g_frontend.disk_control.get_num_images != nullptr &&
            g_frontend.disk_control.get_num_images() > 0 ? JNI_TRUE : JNI_FALSE;
    }
    return (handle != 0 && g_frontend.game_loaded.load()) ? JNI_TRUE : JNI_FALSE;
}

// Shared offline scraper call: opens the disc image through the core
// (GDI, CUE, ISO, CDI and CHD) and returns "searchName\nuniqueId" plus the
// core's result bit mask. False when the disc cannot be opened at all.
static bool ScrapeDisc(JNIEnv* env, jstring jPath, jstring jPngPath, std::string& metadata, int& result) {
    // Metadata scanning may run while a Sega session owns the frontend. Resolve a
    // dedicated ECH-DC scraper reference without switching the active emulator.
    static std::mutex scrape_mutex;
    std::lock_guard<std::mutex> scrape_lock(scrape_mutex);
    static void* scraper_handle = RetainCoreLibrary(0);
    using Scraper = int (*)(const char*, const char*, char*, int, char*, int);
    static Scraper scrape = scraper_handle != nullptr
        ? reinterpret_cast<Scraper>(dlsym(scraper_handle, "emucoreh_scrape_disc")) : nullptr;
    if (scrape == nullptr) return false;
    const std::string path = ToString(env, jPath);
    if (path.empty()) return false;
    std::string pngPath;
    if (jPngPath != nullptr) pngPath = ToString(env, jPngPath);
    char searchName[128] = {};
    char uniqueId[16] = {};
    result = scrape(path.c_str(), pngPath.empty() ? nullptr : pngPath.c_str(),
        searchName, sizeof(searchName), uniqueId, sizeof(uniqueId));
    if (result == 0) return false;
    metadata = searchName;
    metadata += '\n';
    metadata += uniqueId;
    return true;
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getDiscMetadata(JNIEnv* env, jobject, jstring jPath) {
    std::string metadata;
    int result = 0;
    if (!ScrapeDisc(env, jPath, nullptr, metadata, result) || (result & 1) == 0) return nullptr;
    return env->NewStringUTF(metadata.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_scrapeDisc(JNIEnv* env, jobject, jstring jPath, jstring jPngPath) {
    std::string metadata;
    int result = 0;
    if (!ScrapeDisc(env, jPath, jPngPath, metadata, result)) return nullptr;
    metadata += '\n';
    metadata += (result & 2) != 0 ? "1" : "0";
    return env->NewStringUTF(metadata.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_getDiscMetadataFd(JNIEnv*, jobject, jint, jlong, jlong) {
    return nullptr;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setAudioOutputLatencyMs(JNIEnv*, jobject, jint milliseconds) {
    g_frontend.audio_output_latency_ms.store(std::clamp(static_cast<int>(milliseconds), 1, 500));
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setAudioLowLatency(JNIEnv*, jobject, jboolean enabled) {
    g_frontend.audio_low_latency.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setDisplayCrop(JNIEnv*, jobject, jint left, jint top,
                                                            jint right, jint bottom) {
    const int l = std::clamp(static_cast<int>(left), 0, 64);
    const int t = std::clamp(static_cast<int>(top), 0, 64);
    const int r = std::clamp(static_cast<int>(right), 0, 64);
    const int b = std::clamp(static_cast<int>(bottom), 0, 64);
    g_frontend.crop_left.store(l);
    g_frontend.crop_top.store(t);
    g_frontend.crop_right.store(r);
    g_frontend.crop_bottom.store(b);
    vulkan::SetDisplayCrop(l, t, r, b);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setAudioGain(JNIEnv*, jobject, jfloat gain) {
    float value = static_cast<float>(gain);
    if (std::isnan(value)) value = 0.0f;
    g_frontend.audio_gain.store(std::clamp(value, 0.0f, 1.0f));
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setAudioPlaybackRate(JNIEnv*, jobject, jdouble rate) {
    if (std::isfinite(rate)) g_frontend.audio_playback_rate.store(std::clamp(rate, 0.25, 2.0));
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_resetAudioQueue(JNIEnv*, jobject) {
    g_frontend.audio_ring.Discard();
}

JNIEXPORT jboolean JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setCurrentThreadCores(JNIEnv*, jobject, jlong mask) {
    cpu_set_t cores;
    CPU_ZERO(&cores);
    for (int cpu = 0; cpu < 64; ++cpu)
        if ((static_cast<uint64_t>(mask) >> cpu) & 1u) CPU_SET(cpu, &cores);
    if (sched_setaffinity(0, sizeof(cores), &cores) == 0) return JNI_TRUE;
    EMUCOREH_LOG_WARN("EmuCoreH", "Frame thread stays on every CPU: %s", std::strerror(errno));
    return JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_createAudioOutput(JNIEnv*, jobject) {
    auto* output = new AudioOutput();

    AAudioStreamBuilder* builder = nullptr;
    if (AAudio_createStreamBuilder(&builder) != AAUDIO_OK || builder == nullptr) {
        delete output;
        return 0;
    }
    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_I16);
    AAudioStreamBuilder_setChannelCount(builder, 2);
    // The rate stays unset: at the device's own rate Android neither resamples a second
    // time nor keeps the stream off its fast path. Without MMAP that path needs a capacity of
    // 4096, while an ordinary stream asks for half of its capacity in each callback.
    const bool want_low_latency = g_frontend.audio_low_latency.load();
    AAudioStreamBuilder_setBufferCapacityInFrames(builder, want_low_latency ? 4096 : 1920);
    // API 28; plain game audio is the default before it.
    using SetAttribute = void (*)(AAudioStreamBuilder*, int32_t);
    if (auto set_usage = reinterpret_cast<SetAttribute>(dlsym(RTLD_DEFAULT, "AAudioStreamBuilder_setUsage")))
        set_usage(builder, AAUDIO_USAGE_GAME);
    if (auto set_content = reinterpret_cast<SetAttribute>(dlsym(RTLD_DEFAULT, "AAudioStreamBuilder_setContentType")))
        set_content(builder, AAUDIO_CONTENT_TYPE_MUSIC);
    AAudioStreamBuilder_setPerformanceMode(builder,
        want_low_latency ? AAUDIO_PERFORMANCE_MODE_LOW_LATENCY : AAUDIO_PERFORMANCE_MODE_NONE);
    AAudioStreamBuilder_setDataCallback(builder, AudioDataCallback, output);
    AAudioStreamBuilder_setErrorCallback(builder, AudioErrorCallback, output);

    aaudio_result_t result = AAudioStreamBuilder_openStream(builder, &output->stream);
    if (result != AAUDIO_OK && want_low_latency) {
        AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_NONE);
        result = AAudioStreamBuilder_openStream(builder, &output->stream);
    } else if (result == AAUDIO_OK && !want_low_latency &&
               AAudioStream_getFramesPerBurst(output->stream) > AAudioStream_getSampleRate(output->stream) / 40) {
        // Some devices ignore the small capacity and take 40 ms at once. Two such bursts use up the
        // whole latency, and the ring runs dry at the first late frame. Their fast path takes 10 ms.
        AAudioStream* fast = nullptr;
        AAudioStreamBuilder_setBufferCapacityInFrames(builder, 4096);
        AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
        if (AAudioStreamBuilder_openStream(builder, &fast) == AAUDIO_OK && fast != nullptr) {
            if (AAudioStream_getFramesPerBurst(fast) < AAudioStream_getFramesPerBurst(output->stream))
                std::swap(fast, output->stream);
            AAudioStream_close(fast);
        }
    }
    AAudioStreamBuilder_delete(builder);
    if (result != AAUDIO_OK || output->stream == nullptr) {
        LOGE("AAudio open failed: %d", static_cast<int>(result));
        delete output;
        return 0;
    }

    output->sample_rate = AAudioStream_getSampleRate(output->stream);
    const int32_t burst = AAudioStream_getFramesPerBurst(output->stream);
    const bool low_latency = AAudioStream_getPerformanceMode(output->stream) == AAUDIO_PERFORMANCE_MODE_LOW_LATENCY;
    // The callback makes the buffer longer if it turns out to be too short.
    const int32_t device_buffer = AAudioStream_setBufferSizeInFrames(output->stream,
        low_latency ? burst * 2 : std::max(burst * 2, 512));
    output->burst_frames = burst;
    output->device_buffer_frames = device_buffer > 0 ? device_buffer : AAudioStream_getBufferSizeInFrames(output->stream);
    // The chosen latency covers the ring and the device buffer. The ring never aims below
    // what the callback and the core's next run need.
    const int32_t source_buffer = static_cast<int32_t>(
        static_cast<int64_t>(output->device_buffer_frames) * kAudioSourceRate / output->sample_rate);
    output->target_frames = std::max(
        g_frontend.audio_output_latency_ms.load() * kAudioSourceRate / 1000 - source_buffer, 0);
    output->pacing_high_water_frames = std::max(output->target_frames, kAudioSourceRate / 50) * 3 / 2;
    LOGI("AAudio output created: %d Hz, burst %d, buffer %d, low latency %d, target %d, high water %d",
         output->sample_rate, burst, output->device_buffer_frames, low_latency ? 1 : 0,
         output->target_frames, output->pacing_high_water_frames);
    g_frontend.audio_pacing_high_water.store(output->pacing_high_water_frames);
    return reinterpret_cast<jlong>(output);
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_destroyAudioOutput(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return;
    g_frontend.audio_pacing_high_water.store(0);
    auto* output = reinterpret_cast<AudioOutput*>(handle);
    std::unique_lock<std::mutex> lock(output->mutex);
    if (output->stream != nullptr) {
        AAudioStream_requestStop(output->stream);
        AAudioStream_close(output->stream);
        output->stream = nullptr;
    }
    lock.unlock();
    delete output;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_startAudioOutput(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return -1;
    auto* output = reinterpret_cast<AudioOutput*>(handle);
    if (output->stream == nullptr) return -2;
    const aaudio_result_t result = AAudioStream_requestStart(output->stream);
    if (result != AAUDIO_OK) {
        output->last_error.store(static_cast<int>(result));
        return -2;
    }
    output->started.store(true);
    output->state.store(1);
    g_frontend.audio_pacing_high_water.store(output->pacing_high_water_frames);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_pauseAudioOutput(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return -1;
    auto* output = reinterpret_cast<AudioOutput*>(handle);
    if (output->stream == nullptr) return -2;
    const aaudio_result_t result = AAudioStream_requestPause(output->stream);
    if (result != AAUDIO_OK && result != AAUDIO_ERROR_INVALID_STATE) {
        output->last_error.store(static_cast<int>(result));
        return -2;
    }
    output->started.store(false);
    output->state.store(2);
    g_frontend.audio_pacing_high_water.store(0);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_flushAudioOutput(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return -1;
    auto* output = reinterpret_cast<AudioOutput*>(handle);
    aaudio_result_t result = AAUDIO_OK;
    if (output->stream != nullptr) {
        result = AAudioStream_requestFlush(output->stream);
        if (result != AAUDIO_OK && result != AAUDIO_ERROR_INVALID_STATE) {
            output->last_error.store(static_cast<int>(result));
            return -2;
        }
    }
    g_frontend.audio_ring.Discard();
    return 0;
}

JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_setSystemAudioMuted(JNIEnv*, jobject, jboolean muted) {
    const bool value = muted == JNI_TRUE;
    if (g_frontend.system_audio_muted.exchange(value) == value) return;
    // Do not replay accumulated audio when the device is unmuted.
    g_frontend.audio_ring.Discard();
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_audioOutputBufferedFrames(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return -1;
    auto* output = reinterpret_cast<AudioOutput*>(handle);
    if (output->stream == nullptr || !output->started.load() || output->last_error.load() != 0) return -1;
    return static_cast<jint>(g_frontend.audio_ring.Queued());
}

JNIEXPORT jint JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_audioOutputPacingHighWaterFrames(JNIEnv*, jobject, jlong handle) {
    if (handle == 0) return -1;
    auto* output = reinterpret_cast<AudioOutput*>(handle);
    return output->pacing_high_water_frames;
}

JNIEXPORT jlongArray JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_audioOutputStats(JNIEnv* env, jobject, jlong handle) {
    jlong values[10] = {};
    values[5] = g_frontend.audio_source_frames.load();
    values[8] = kAudioSourceRate; // The cores' rate, independent of the AAudio rate.
    values[9] = g_frontend.video_frames.load();
    if (handle != 0) {
        auto* output = reinterpret_cast<AudioOutput*>(handle);
        values[0] = output->state.load();
        values[1] = output->last_error.load();
        values[2] = output->sample_rate;
        values[3] = AAudioStream_getFramesPerBurst(output->stream);
        values[4] = g_frontend.audio_ring.Queued();
        values[6] = output->callback_frames.load();
        values[7] = output->silence_frames.load();
    }
    jlongArray result = env->NewLongArray(10);
    if (result != nullptr) env->SetLongArrayRegion(result, 0, 10, values);
    return result;
}

}  // extern "C"
