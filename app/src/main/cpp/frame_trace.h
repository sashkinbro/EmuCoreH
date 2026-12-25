// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
#pragma once

#include <cstdint>

// Frames that were handed to the display and whose finish by the GPU is not known yet.
class FrameTrace {
public:
    static constexpr int64_t kNoFrame = -1;      // Nothing new is known.
    static constexpr int64_t kUnsupported = -2;  // The driver does not tell.

    struct Frame {
        uint64_t id;
        int64_t due;  // When the frame was due to start (CLOCK_MONOTONIC).
    };

    void Clear() { first_ = count_ = 0; }
    int Count() const { return count_; }
    bool Full() const { return count_ == kSize; }
    const Frame& Oldest() const { return frames_[first_]; }

    void Push(uint64_t id, int64_t due) {
        if (Full()) Pop();
        frames_[(first_ + count_++) % kSize] = {id, due};
    }

    void Pop() {
        if (count_ == 0) return;
        first_ = (first_ + 1) % kSize;
        --count_;
    }

private:
    static constexpr int kSize = 8;
    Frame frames_[kSize]{};
    int first_ = 0;
    int count_ = 0;
};
