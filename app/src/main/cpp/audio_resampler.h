#pragma once

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>

namespace emucoreh {

// Converts the ring to the device rate and follows small clock differences
// without changing emulation speed. Used only by the audio callback.
class AudioResampler {
public:
    // The lowest queue level that covers one callback and the wait for the core's next run.
    static size_t Needed(size_t frames, size_t runFrames, double ratio) {
        return static_cast<size_t>(frames * ratio) + runFrames + kWindow;
    }

    void Reset() {
        fraction_ = 0.0;
        correction_ = 0.0;
        buffering_ = true;
    }

    // ring holds mask + 1 interleaved stereo frames; read and write count frames and wrap at 2^32.
    // target is the queue level to keep, runFrames what the core adds at a time.
    // Returns the number of frames produced.
    size_t Read(const int16_t* ring, uint32_t mask, uint32_t& read, uint32_t write, size_t target,
                size_t runFrames, int16_t* out, size_t frames, double baseRatio = 1.0) {
        size_t available = write - read;
        baseRatio = std::clamp(baseRatio, 0.1, 8.0);
        const size_t needed = Needed(frames, runFrames, baseRatio);
        target = std::max(target, needed);
        if (buffering_) {
            // Go on before the target is reached, so a short stall stays a short gap.
            if (available < std::max(target / 2, needed)) return 0;
            buffering_ = false;
        }
        // Near the target the pitch moves by 0.5 % at most, which is not audible. Only a queue
        // well off the target may move it by up to 2 %.
        const double error = (static_cast<double>(available) - target) / target;
        const double excess = std::max(std::abs(error) - 0.25, 0.0) * 0.06;
        const double desired = std::copysign(std::min(std::min(std::abs(error) * 0.02, 0.005) + excess, 0.02), error);
        correction_ += (desired - correction_) * 0.05;
        const double ratio = baseRatio * (1.0 + correction_);

        size_t produced = 0;
        while (produced < frames && available >= std::max(kWindow, static_cast<size_t>(fraction_ + ratio))) {
            const float t = static_cast<float>(fraction_);
            for (size_t channel = 0; channel < 2; ++channel) {
                const float a = ring[(read & mask) * size_t{2} + channel];
                const float b = ring[((read + 1) & mask) * size_t{2} + channel];
                const float c = ring[((read + 2) & mask) * size_t{2} + channel];
                const float d = ring[((read + 3) & mask) * size_t{2} + channel];
                // Catmull-Rom between b and c.
                const float value = b + 0.5f * t * (c - a + t * (2.0f * a - 5.0f * b + 4.0f * c - d
                    + t * (3.0f * (b - c) + d - a)));
                out[produced * 2 + channel] = static_cast<int16_t>(std::lrintf(std::clamp(value, -32768.0f, 32767.0f)));
            }
            fraction_ += ratio;
            const uint32_t consumed = static_cast<uint32_t>(fraction_);
            fraction_ -= consumed;
            read += consumed;
            available -= consumed;
            ++produced;
        }
        if (produced < frames) Reset();
        return produced;
    }

private:
    static constexpr size_t kWindow = 4;

    double fraction_ = 0.0;
    double correction_ = 0.0;
    bool buffering_ = true;
};

}  // namespace emucoreh
