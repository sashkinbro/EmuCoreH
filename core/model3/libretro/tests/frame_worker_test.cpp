// SPDX-License-Identifier: GPL-3.0-only
#include "Model3/FrameWorker.h"
#include <cassert>
#include <iostream>
#include <stdexcept>

int main()
{
  // T820: four A55, three A76, a faster A76. The slower fast cores count too.
  assert(FrameWorker::FastCores({298, 298, 298, 298, 869, 869, 869, 1024}, 0.5) == 0xF0);
  assert(FrameWorker::FastCores({1024, 1024, 1024, 1024}, 0.5) == 0xF);      // all the same
  assert(FrameWorker::FastCores({300, 300, 300, 1024}, 0.5) == 0x8);         // only one
  assert(FrameWorker::FastCores({300, 0, 1024}, 0.5) == 0);                  // a core that is switched off
  assert(FrameWorker::FastCores({}, 0.5) == 0);

  // The work of 32 frames decides: more than 8 ms are much, and it stays so down to 6.5 ms.
  FrameLoad load;
  const auto frames = [&](double busy, int count) { for (int i = 0; i < count; i++) load.Add(busy); };
  assert(!load.High());
  frames(0.004, 32); assert(!load.High());
  frames(0.012, 31); assert(!load.High());
  frames(0.012, 1); assert(load.High());
  frames(0.007, 64); assert(load.High());
  frames(0.004, 32); assert(!load.High());
  frames(0.007, 64); assert(!load.High());

  {
    FrameWorker unused;
  }
  FrameWorker worker;
  unsigned long long drawn = 0, sound = 0;
  std::thread::id first;
  for (int frame = 0; frame < 20000; ++frame)
  {
    worker.Start("test-worker", [&] {
      assert(std::this_thread::get_id() != std::thread::id());
      if (frame == 0) first = std::this_thread::get_id();
      assert(first == std::this_thread::get_id()); // the same thread for every frame
      sound += frame;
    });
    drawn += frame;
    worker.Finish();
    assert(sound == drawn); // the work of a frame is done when the frame ends
  }
  assert(first != std::this_thread::get_id());

  // A failure of the work reaches the caller, and the next frame works again.
  worker.Start("test-worker", [] { throw std::runtime_error("sound"); });
  bool failed = false;
  try { worker.Finish(); } catch (const std::runtime_error &) { failed = true; }
  assert(failed);
  worker.Start("test-worker", [&] { ++sound; });
  worker.Finish();
  assert(sound == drawn + 1);
  std::cout << "frame worker passed\n";
}
