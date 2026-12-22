#undef NDEBUG
#include "../../main/cpp/audio_resampler.h"
#include "../../main/cpp/audio_ring.h"
#include <cassert>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <vector>

using emucoreh::AudioResampler;
using emucoreh::AudioRing;

constexpr double kPi = 3.14159265358979323846;

// Two minutes of frames against callbacks of a device whose clock is off by drift.
static void TestClockDrift(double drift, double playbackRate = 1.0, double deviceRate = 44100.0, size_t callback = 1024, size_t target = 2500) {
    AudioRing ring;
    AudioResampler resampler;
    std::vector<int16_t> frame(2048 * 2), out(callback * 2);
    for (size_t i = 0; i < frame.size(); i += 2) { frame[i] = 12000; frame[i + 1] = -12000; }
    double nextFrame = 0, nextCallback = 0, carry = 0;
    uint32_t lowest = AudioRing::kCapacity, highest = 0;
    while (nextCallback < 120) {
        if (nextFrame <= nextCallback) {
            carry += 44100.0 / 59.94;
            const size_t count = static_cast<size_t>(carry);
            carry -= count;
            ring.Write(frame.data(), count);
            nextFrame += 1.0 / (59.94 * playbackRate);
        } else {
            bool discarded;
            uint32_t read = ring.ReadPosition(discarded);
            const auto count = resampler.Read(ring.Samples(), AudioRing::kMask, read, ring.WritePosition(), target, 736,
                out.data(), callback, playbackRate * 44100.0 / deviceRate);
            ring.Release(read);
            if (nextCallback > 1.0 && count != callback) {
                std::fprintf(stderr, "underrun at %.2f s: drift %.4f rate %.3f device %.0f\n", nextCallback, drift, playbackRate, deviceRate);
                std::abort();
            }
            for (size_t i = 0; i < count; ++i) assert(out[i * 2] == 12000 && out[i * 2 + 1] == -12000);
            if (nextCallback > 60.0) { lowest = std::min(lowest, ring.Queued()); highest = std::max(highest, ring.Queued()); }
            nextCallback += callback / (deviceRate * (1.0 + drift));
        }
    }
    std::printf("drift %+.4f rate %.3f device %.0f: queue %u..%u of %zu\n", drift, playbackRate, deviceRate, lowest, highest, target);
}

// Error of a sine converted from 44.1 to 48 kHz, in dB below the sine.
static double SineError(double frequency) {
    AudioRing ring;
    AudioResampler resampler;
    std::vector<int16_t> in(40000 * 2), out(20000 * 2);
    for (size_t i = 0; i < in.size() / 2; ++i)
        in[i * 2] = in[i * 2 + 1] = static_cast<int16_t>(std::lrint(16000 * std::sin(2 * kPi * frequency * i / 44100)));
    ring.Write(in.data(), in.size() / 2);
    uint32_t read = 0;
    // The queue is exactly at its target, so the ratio is exact during this one call.
    assert(resampler.Read(ring.Samples(), AudioRing::kMask, read, ring.WritePosition(), 40000, 736, out.data(), 20000, 44100.0 / 48000.0) == 20000);
    double error = 0;
    for (size_t i = 0; i < 20000; ++i) {
        const double expected = 16000 * std::sin(2 * kPi * frequency * (i * 44100.0 / 48000.0 + 1) / 44100);
        error += (out[i * 2] - expected) * (out[i * 2] - expected);
    }
    return 10 * std::log10(error / 20000 / (16000.0 * 16000.0 / 2));
}

static void TestUnderrun() {
    AudioRing ring;
    AudioResampler resampler;
    std::vector<int16_t> data(4096 * 2, 100), out(4096 * 2);
    bool discarded;
    const auto read = [&](size_t frames) {
        uint32_t position = ring.ReadPosition(discarded);
        const size_t count = resampler.Read(ring.Samples(), AudioRing::kMask, position, ring.WritePosition(), 1500, 878, out.data(), frames);
        ring.Release(position);
        return count;
    };
    ring.Write(data.data(), 981);
    assert(read(100) == 0);       // Still filling.
    ring.Write(data.data(), 1);
    assert(read(100) == 100);     // This callback and one video frame are enough.
    assert(read(1000) < 1000);    // Runs dry.
    assert(ring.Queued() < 4);
    assert(read(100) == 0);
    ring.Write(data.data(), 1500);
    assert(read(100) == 100);
}

static void TestRing() {
    AudioRing ring;
    std::vector<int16_t> data(AudioRing::kCapacity * 2 + 20);
    for (size_t i = 0; i < data.size(); ++i) data[i] = static_cast<int16_t>(i);
    ring.Write(data.data(), AudioRing::kCapacity + 10);  // The last ten do not fit.
    assert(ring.Queued() == AudioRing::kCapacity);
    bool discarded;
    assert(ring.ReadPosition(discarded) == 0 && !discarded);
    ring.Release(100);
    ring.Write(data.data(), 50);
    assert(ring.Queued() == AudioRing::kCapacity - 50);
    assert(ring.Samples()[2] == 2 && ring.Samples()[99] == 99);
    ring.Discard();
    assert(ring.Queued() == 0);
    ring.Write(data.data(), 5);
    assert(ring.Queued() == 5);
    assert(ring.ReadPosition(discarded) == AudioRing::kCapacity + 50 && discarded);
    ring.Release(AudioRing::kCapacity + 50);
    assert(ring.ReadPosition(discarded) == AudioRing::kCapacity + 50 && !discarded);
    assert(ring.Queued() == 5);
}

// Fast forward: a sine with whole blocks left out must not jump at the joins.
static void TestSkippedBlocks() {
    AudioRing ring;
    emucoreh::AudioBlockSkipper skipper;
    std::vector<int16_t> block(735 * 2);
    uint32_t phase = 0, read = 0;
    int previous = 0, jump = 0, written = 0;
    for (int push = 0; push < 600; ++push) {
        for (int i = 0; i < 735; ++i, ++phase)
            block[i * 2] = block[i * 2 + 1] = static_cast<int16_t>(12000 * std::sin(2 * kPi * 220 * phase / 44100));
        skipper.Write(ring, block.data(), 735, 2000);
        assert(ring.Queued() <= 2735);
        if (push % 3 != 2) continue;
        for (const uint32_t end = std::min(ring.WritePosition(), read + 735); read != end; ++read, ++written) {
            const int value = ring.Samples()[(read & AudioRing::kMask) * 2];
            jump = std::max(jump, std::abs(value - previous));
            previous = value;
        }
        ring.Release(read);
    }
    std::printf("fast forward: largest step %d (a clean sine has 376)\n", jump);
    assert(written > 180 * 735 && jump < 900);
}

// A producer and a consumer on two threads: every frame arrives once and in order.
static void TestThreads() {
    AudioRing ring;
    constexpr uint32_t total = 3'000'000;
    std::thread producer([&] {
        std::vector<int16_t> block(735 * 2);
        for (uint32_t sent = 0; sent < total;) {
            while (ring.Queued() > 40000) { const uint32_t index = ring.ReadIndex(); if (ring.Queued() > 40000) ring.WaitForRead(index, std::chrono::microseconds(5000)); }
            const uint32_t count = std::min<uint32_t>(735, total - sent);
            for (uint32_t i = 0; i < count; ++i) {
                block[i * 2] = static_cast<int16_t>(sent + i);
                block[i * 2 + 1] = static_cast<int16_t>((sent + i) >> 16);
            }
            ring.Write(block.data(), count);
            sent += count;
        }
    });
    uint32_t read = 0;
    while (read < total) {
        const uint32_t write = ring.WritePosition();
        for (; read != write; ++read) {
            const int16_t* frame = ring.Samples() + static_cast<size_t>(read & AudioRing::kMask) * 2;
            assert(static_cast<uint16_t>(frame[0]) == (read & 0xFFFF) && frame[1] == static_cast<int16_t>(read >> 16));
        }
        ring.Release(read);
    }
    producer.join();
}

int main() {
    for (double drift : {-0.004, 0.0, 0.004}) TestClockDrift(drift);
    TestClockDrift(-0.008);
    TestClockDrift(0.008);
    TestClockDrift(0.004, 50.0 / 59.94);
    TestClockDrift(-0.004, 2.0);
    TestClockDrift(0, 120.0 / 50.0, 44100.0, 1024, 4000);
    TestClockDrift(0.001, 1.0, 48000.0, 192, 1323);
    TestClockDrift(0, 1.0, 96000.0);
    TestUnderrun();
    TestRing();
    TestSkippedBlocks();
    TestThreads();
    for (double frequency : {440.0, 2000.0, 5000.0, 10000.0}) std::printf("%.0f Hz: error %.1f dB\n", frequency, SineError(frequency));
    assert(SineError(440) < -70 && SineError(5000) < -28);
    std::puts("Audio ring and resampler: passed");
}
