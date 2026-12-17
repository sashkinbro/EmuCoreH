// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
#pragma once

#include <sys/prctl.h>

namespace emucoreh {

// Kernel name of the worker threads a core starts without naming them (Beetle
// Saturn's VDP2 line renderer and CD reader, for example). The frame loop's
// ADPF hint session looks threads up by this name under /proc/self/task;
// keep in sync with FRAME_HINT_CORE_THREAD_NAME in FramePerformanceHint.kt.
inline constexpr char kCoreWorkerThreadName[] = "EmuCoreH-Core";

// A thread inherits its creator's kernel name. While this scope is alive the
// calling thread carries kCoreWorkerThreadName, so every unnamed thread the
// core starts inside a call (retro_init, retro_load_game, ...) can be found
// by name later; threads the core names itself keep their own name. The
// caller's name is restored on exit. Never fails: without prctl it does
// nothing.
class CoreThreadNameScope {
public:
    CoreThreadNameScope() {
        if (prctl(PR_GET_NAME, reinterpret_cast<unsigned long>(saved_), 0, 0, 0) == 0) {
            saved_[sizeof(saved_) - 1] = '\0';
            active_ = prctl(PR_SET_NAME, reinterpret_cast<unsigned long>(kCoreWorkerThreadName), 0, 0, 0) == 0;
        }
    }
    ~CoreThreadNameScope() {
        if (active_) prctl(PR_SET_NAME, reinterpret_cast<unsigned long>(saved_), 0, 0, 0);
    }
    CoreThreadNameScope(const CoreThreadNameScope&) = delete;
    CoreThreadNameScope& operator=(const CoreThreadNameScope&) = delete;

private:
    char saved_[17] = {};  // PR_GET_NAME writes up to 16 bytes
    bool active_ = false;
};

}  // namespace emucoreh
