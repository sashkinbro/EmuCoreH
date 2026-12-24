// SPDX-License-Identifier: GPL-3.0-only
#pragma once

#include <condition_variable>
#include <cstdint>
#include <exception>
#include <functional>
#include <mutex>
#include <thread>
#include <utility>
#include <vector>
#if defined(__linux__)
#include <cstdio>
#include <pthread.h>
#include <sched.h>
#include <unistd.h>
#endif

// Tells whether there is so much work in a frame that a second thread is worth it. With little work it is
// worse than none: the system then sees two light threads, lowers the clock and picks slow cores, and
// frames become several times longer than in turn. So this counts all the work, no matter who does it.
class FrameLoad
{
public:
  // Seconds of work in a frame, waiting left out
  void Add(double work)
  {
    m_work += work;
    if (++m_frames < FRAMES)
      return;
    m_high = m_work / FRAMES > (m_high ? 0.0065 : 0.008);
    m_work = 0;
    m_frames = 0;
  }

  bool High() const { return m_high; }

  static constexpr int FRAMES = 32;

private:
  double m_work = 0;
  int m_frames = 0;
  bool m_high = false;
};

// One thread that does a part of a frame while the caller does another. Start gives it work, Finish
// waits for that work, so nothing runs between frames and a frame ends with everything done.
//
// A short piece of work looks small to the scheduler, which then puts it on a slow core, and the frame
// waits for it longer than it would have taken in turn. So the thread stays on the fast cores.
class FrameWorker
{
public:
  // The cores that reach a share of the fastest one, as a mask. 0 when a core has no reading.
  static uint64_t FastCores(const std::vector<unsigned> &speed, double share)
  {
    unsigned best = 0;
    for (const unsigned s : speed)
    {
      if (s == 0)
        return 0;
      best = s > best ? s : best;
    }
    uint64_t mask = 0;
    for (size_t i = 0; i < speed.size() && i < 64; i++)
      if (speed[i] >= best * share)
        mask |= uint64_t(1) << i;
    return mask;
  }

  FrameWorker() = default;
  FrameWorker(const FrameWorker &) = delete;
  FrameWorker &operator=(const FrameWorker &) = delete;
  ~FrameWorker()
  {
    if (!m_thread.joinable())
      return;
    {
      std::lock_guard<std::mutex> lock(m_mutex);
      m_stop = true;
    }
    m_wake.notify_one();
    m_thread.join();
  }

  // The thread is created by the first call and takes over the priority of the caller. The work is
  // done right here when there is no thread to be had.
  void Start(const char *name, std::function<void()> work)
  {
    if (!m_thread.joinable())
    {
      if (!m_placed)
      {
        m_fastCores = ReadFastCores();
        m_placed = true;
      }
      // A single fast core belongs to the caller
      if (m_fastCores != 0 && (m_fastCores & (m_fastCores - 1)) == 0)
      {
        work();
        return;
      }
      try
      {
        m_thread = std::thread([this] { Run(); });
      }
      catch (const std::exception &)
      {
        work();
        return;
      }
#if defined(__linux__)
      pthread_setname_np(m_thread.native_handle(), name);
#else
      (void)name;
#endif
    }
    {
      std::lock_guard<std::mutex> lock(m_mutex);
      m_work = std::move(work);
      m_busy = true;
    }
    m_wake.notify_one();
  }

  // An exception of the work comes out here, in the thread that asked for it.
  void Finish()
  {
    std::exception_ptr error;
    {
      std::unique_lock<std::mutex> lock(m_mutex);
      m_done.wait(lock, [this] { return !m_busy; });
      error = std::exchange(m_error, nullptr);
    }
    if (error)
      std::rethrow_exception(error);
  }

private:
  static uint64_t ReadFastCores()
  {
#if defined(__linux__)
    const long count = sysconf(_SC_NPROCESSORS_CONF);
    const auto read = [count](const char *format) {
      std::vector<unsigned> speed;
      for (long i = 0; i < count; i++)
      {
        char path[96];
        std::snprintf(path, sizeof(path), format, i);
        unsigned value = 0;
        if (FILE *file = std::fopen(path, "r"))
        {
          if (std::fscanf(file, "%u", &value) != 1)
            value = 0;
          std::fclose(file);
        }
        speed.push_back(value);
      }
      return speed;
    };
    // The capacity compares cores of different kinds, the clock is only the next best thing
    if (const uint64_t mask = FastCores(read("/sys/devices/system/cpu/cpu%ld/cpu_capacity"), 0.5))
      return mask;
    return FastCores(read("/sys/devices/system/cpu/cpu%ld/cpufreq/cpuinfo_max_freq"), 0.75);
#else
    return 0;
#endif
  }

  void Run()
  {
#if defined(__linux__)
    if (m_fastCores != 0)
    {
      cpu_set_t cores;
      CPU_ZERO(&cores);
      for (int i = 0; i < 64; i++)
        if ((m_fastCores >> i) & 1)
          CPU_SET(i, &cores);
      sched_setaffinity(0, sizeof(cores), &cores); // the scheduler decides where it is refused
    }
#endif
    std::unique_lock<std::mutex> lock(m_mutex);
    for (;;)
    {
      m_wake.wait(lock, [this] { return m_busy || m_stop; });
      if (!m_busy)
        return;
      lock.unlock();
      std::exception_ptr error;
      try
      {
        m_work();
      }
      catch (...)
      {
        error = std::current_exception();
      }
      lock.lock();
      m_error = error;
      m_busy = false;
      m_done.notify_one();
    }
  }

  std::mutex m_mutex;
  std::condition_variable m_wake, m_done;
  std::function<void()> m_work;
  std::exception_ptr m_error;
  bool m_busy = false;
  bool m_stop = false;
  bool m_placed = false;
  uint64_t m_fastCores = 0; // 0 when unknown
  std::thread m_thread;
};
