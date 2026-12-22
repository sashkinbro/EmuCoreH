#pragma once

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <thread>
#include <vector>

#ifdef __linux__
#include <linux/futex.h>
#include <sys/syscall.h>
#include <unistd.h>
#endif

namespace emucoreh {

// Interleaved stereo frames from the emulation thread to the audio callback.
// One producer, one consumer and no lock, so a preempted emulation thread can
// never hold up the callback. Positions count frames and wrap at 2^32.
class AudioRing {
public:
    static constexpr uint32_t kCapacity = 1u << 16;  // ~1.5 s at 44.1 kHz.
    static constexpr uint32_t kMask = kCapacity - 1;

    AudioRing() : samples_(static_cast<size_t>(kCapacity) * 2) {}

    // Producer. Frames that do not fit are dropped.
    void Write(const int16_t* data, size_t frames) {
        const uint32_t write = write_.load(std::memory_order_relaxed);
        const uint32_t space = kCapacity - (write - read_.load(std::memory_order_acquire));
        const uint32_t count = static_cast<uint32_t>(std::min<size_t>(frames, space));
        const uint32_t first = std::min(count, kCapacity - (write & kMask));
        std::memcpy(&samples_[static_cast<size_t>(write & kMask) * 2], data, first * 2 * sizeof(int16_t));
        std::memcpy(samples_.data(), data + static_cast<size_t>(first) * 2, (count - first) * 2 * sizeof(int16_t));
        write_.store(write + count, std::memory_order_release);
    }

    // Any thread. The consumer skips everything written so far.
    void Discard() {
        discard_to_.store(write_.load(std::memory_order_acquire), std::memory_order_relaxed);
        generation_.fetch_add(1, std::memory_order_release);
    }

    // Any thread.
    uint32_t Queued() const {
        const uint32_t read = read_.load(std::memory_order_acquire);
        const uint32_t discard = discard_to_.load(std::memory_order_relaxed);
        const uint32_t start = static_cast<int32_t>(discard - read) > 0 ? discard : read;
        const int32_t queued = static_cast<int32_t>(write_.load(std::memory_order_acquire) - start);
        return queued > 0 ? static_cast<uint32_t>(queued) : 0;
    }

    // Consumer. Returns the position to read from; discarded tells that it skipped frames.
    uint32_t ReadPosition(bool& discarded) {
        const uint32_t generation = generation_.load(std::memory_order_acquire);
        discarded = generation != seen_generation_;
        uint32_t read = read_.load(std::memory_order_relaxed);
        if (discarded) {
            seen_generation_ = generation;
            const uint32_t discard = discard_to_.load(std::memory_order_relaxed);
            if (static_cast<int32_t>(discard - read) > 0) read = discard;
        }
        return read;
    }

    uint32_t WritePosition() const { return write_.load(std::memory_order_acquire); }
    const int16_t* Samples() const { return samples_.data(); }

    // Consumer. Frees the frames before the position and wakes a waiting producer.
    void Release(uint32_t read) {
        read_.store(read, std::memory_order_seq_cst);
        if (waiting_.load(std::memory_order_seq_cst) != 0) Wake();
    }

    // Producer. The value for WaitForRead; take it before checking the queue.
    uint32_t ReadIndex() const { return read_.load(std::memory_order_acquire); }

    // Producer. Waits until the consumer has moved on from read or the time is up.
    void WaitForRead([[maybe_unused]] uint32_t read, std::chrono::microseconds timeout) {
#ifdef __linux__
        waiting_.store(1, std::memory_order_seq_cst);
        timespec time{static_cast<time_t>(timeout.count() / 1'000'000), static_cast<long>(timeout.count() % 1'000'000 * 1000)};
        // Returns at once when the position has already moved.
        syscall(__NR_futex, reinterpret_cast<uint32_t*>(&read_), FUTEX_WAIT_PRIVATE, read, &time, nullptr, 0);
        waiting_.store(0, std::memory_order_relaxed);
#else
        std::this_thread::sleep_for(std::min(timeout, std::chrono::microseconds(1000)));
#endif
    }

private:
    void Wake() {
#ifdef __linux__
        syscall(__NR_futex, reinterpret_cast<uint32_t*>(&read_), FUTEX_WAKE_PRIVATE, 1, nullptr, nullptr, 0);
#endif
    }

    static_assert(sizeof(std::atomic<uint32_t>) == sizeof(uint32_t));

    std::vector<int16_t> samples_;
    alignas(64) std::atomic<uint32_t> write_{0};
    alignas(64) std::atomic<uint32_t> read_{0};
    alignas(64) std::atomic<uint32_t> waiting_{0};
    std::atomic<uint32_t> discard_to_{0};
    std::atomic<uint32_t> generation_{0};
    uint32_t seen_generation_ = 0;  // Consumer only.
};

// Producer side of fast forward: blocks that do not fit the limit are left out whole, and the
// next one fades in over the start of the first one left out, so the joins do not click.
class AudioBlockSkipper {
public:
    void Write(AudioRing& ring, const int16_t* data, size_t frames, uint32_t limit) {
        const size_t join = std::min(frames, kJoinFrames);
        if (ring.Queued() > limit) {
            if (!skipped_) {
                skipped_ = true;
                joined_ = join;
                std::memcpy(join_, data, join * 2 * sizeof(int16_t));
            }
            return;
        }
        if (!skipped_) {
            ring.Write(data, frames);
            return;
        }
        skipped_ = false;
        const int count = static_cast<int>(std::min(join, joined_));
        for (int i = 0; i < count * 2; ++i)
            join_[i] = static_cast<int16_t>((join_[i] * (count - i / 2) + data[i] * (i / 2)) / count);
        ring.Write(join_, count);
        ring.Write(data + count * 2, frames - count);
    }

    void Reset() { skipped_ = false; }

private:
    static constexpr size_t kJoinFrames = 64;

    int16_t join_[kJoinFrames * 2]{};
    size_t joined_ = 0;
    bool skipped_ = false;
};

}  // namespace emucoreh
