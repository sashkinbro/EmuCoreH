// SPDX-License-Identifier: GPL-3.0-only
#include "Graphics/Render2D.h"
#include "Util/NewConfig.h"
#include <algorithm>
#include <cassert>
#include <cstdint>
#include <iostream>
#include <random>
#include <vector>

// Random writes with a renderer that draws only what has changed and one that draws everything
static void CheckChangedLines()
{
  Util::Config::Node config("tile-test");
  CRender2D changed(config), full(config);
  assert(changed.Init(0, 0, 496, 384, 496, 384) && full.Init(0, 0, 496, 384, 496, 384));
  std::vector<uint32_t> vram(0x120000 / 4), pal[2] = {std::vector<uint32_t>(32768), std::vector<uint32_t>(32768)};
  uint32_t regs[64] = {};
  const uint32_t *palettes[2] = {pal[0].data(), pal[1].data()};
  TileChanges changes;
  std::mt19937 random(7);
  for (uint32_t &word : vram) word = random();
  for (auto &colors : pal) for (uint32_t &color : colors) color = random() | ((random() & 1) ? 0xFF000000u : 0);
  for (CRender2D *renderer : {&changed, &full})
  {
    renderer->AttachVRAM(reinterpret_cast<const uint8_t *>(vram.data()));
    renderer->AttachPalette(palettes);
    renderer->AttachRegisters(regs);
  }
  changed.AttachChanges(&changes);
  const auto writeTile = [&](unsigned addr, uint32_t data) {
    changes.patterns |= uint64_t(1) << (addr >> 14);
    if (addr >= 0xF8000)
      changes.names[(addr - 0xF8000) >> 13] |= uint64_t(1) << ((addr >> 7) & 63);
    vram[addr / 4] = data;
  };
  std::vector<uint32_t> shown[2] = {std::vector<uint32_t>(496 * 384), std::vector<uint32_t>(496 * 384)};
  for (int frame = 0; frame < 200; ++frame)
  {
    changed.BeginScanlineFrame();
    full.BeginScanlineFrame();
    for (unsigned y = 0; y < 384; ++y)
    {
      if (frame % 4 < 2 && random() % 64 == 0)
      {
        switch (random() % 6)
        {
        case 0: regs[0x60 / 4 + random() % 4] = random(); break;
        case 1: regs[0x20 / 4] = random(); break;
        case 2: writeTile(0xF6000 + (random() % 0x800) * 4, random()); break;  // line scroll and masks
        case 3: writeTile(0xF8000 + (random() % 0x2000) * 4, random()); break; // name tables
        case 4: writeTile((random() % 0x3D800) * 4, random()); break;          // patterns
        default:
          const unsigned layers = random() % 2, color = random() % 32768;
          changes.palette |= uint64_t(1) << (layers * 32 + (color >> 10));
          pal[layers][color] = random() | 0xFF000000u;
        }
      }
      changed.DrawScanline(y);
      full.DrawScanline(y);
    }
    for (CRender2D *renderer : {&changed, &full})
    {
      renderer->PreRenderFrame();
      renderer->RenderFrameBottom();
    }
    assert(changed.HasTopSurface() == full.HasTopSurface());
    assert(std::equal(full.GetFrameBufferARGB(), full.GetFrameBufferARGB() + 496 * 384, changed.GetFrameBufferARGB()));
    assert(std::equal(full.GetTopSurfaceARGB(), full.GetTopSurfaceARGB() + 496 * 384, changed.GetTopSurfaceARGB()));
    // A texture that takes over only the changed rows shows the same
    int first = 0, count = 0;
    const bool any = changed.TakeChangedRows(true, first, count);
    assert(frame % 4 != 3 || !any); // the frame before still had writes made after a line was drawn
    if (any)
      std::copy_n(changed.GetTopSurfaceARGB() + first * 496, count * 496, shown[1].begin() + first * 496);
    assert(std::equal(shown[1].begin(), shown[1].end(), full.GetTopSurfaceARGB()));
    changed.EndFrame();
    full.EndFrame();
  }
}

int main()
{
  CheckChangedLines();
  Util::Config::Node config("tile-test");
  CRender2D renderer(config);
  assert(renderer.Init(0, 0, 496, 384, 496, 384));
  std::vector<uint32_t> vram(0x120000 / 4), palette(32768);
  uint32_t regs[64] = {};
  const uint32_t *palettes[2] = {palette.data(), palette.data()};
  renderer.AttachVRAM(reinterpret_cast<const uint8_t *>(vram.data()));
  renderer.AttachPalette(palettes);
  renderer.AttachRegisters(regs);
  regs[0x20 / 4] = 1 << 12; // layer A uses 4-bit tiles, below 3D
  regs[0x60 / 4] = 0x80000000;
  std::fill(vram.begin() + 16, vram.begin() + 24, 0x11111111); // solid tile 1
  std::fill(vram.begin() + 0xF8000 / 4, vram.begin() + 0xFA000 / 4, 0x00010001);
  std::fill(vram.begin() + 0xF7000 / 4, vram.begin() + 0xF7600 / 4, 0xFFFF0000);
  palette[1] = 0xFF0000FF; // hardware ABGR red
  const uint32_t *frame = renderer.GetFrameBufferARGB();
  renderer.BeginScanlineFrame();
  for (unsigned y = 0; y < 384; ++y)
  {
    if (y == 192) palette[1] = 0xFF00FF00;
    renderer.DrawScanline(y);
    // Daytona's IRQ2 handler clears the menu after the last visible line.
    if (y == 383)
    {
      std::fill(vram.begin() + 0xF8000 / 4, vram.begin() + 0xFA000 / 4, 0);
      palette[1] = 0;
    }
  }
  renderer.BeginFrame();
  renderer.PreRenderFrame();
  renderer.RenderFrameBottom();
  renderer.RenderFrameTop();
  assert(frame == renderer.GetFrameBufferARGB());
  assert(frame[100 * 496 + 100] == 0xFFFF0000); // completed line survives IRQ2
  assert(frame[300 * 496 + 100] == 0xFF00FF00); // palette sampled per line
  renderer.EndFrame();

  // A disabled layer must not retain pixels or surface flags from a prior frame.
  renderer.BeginScanlineFrame();
  regs[0x60 / 4] = 0;
  for (unsigned y = 0; y < 384; ++y) renderer.DrawScanline(y);
  renderer.DrawScanline(384); // reject invalid rows without writing outside buffers
  renderer.PreRenderFrame();
  renderer.RenderFrameBottom();
  renderer.RenderFrameTop();
  assert(!renderer.HasTopSurface());
  assert(std::all_of(frame, frame + 496 * 384, [](uint32_t p) { return p == 0xFF000000; }));
  renderer.EndFrame();

  // Sample 8-bit tiles, top/bottom priority and the line mask at display time.
  regs[0x60 / 4] = 0x80000000;
  regs[0x20 / 4] = 1 << 8; // layer A above 3D, 8-bit tiles
  std::fill(vram.begin() + 16, vram.begin() + 32, 0x01010101);
  std::fill(vram.begin() + 0xF8000 / 4, vram.begin() + 0xFA000 / 4, 0x00010001);
  palette[1] = 0xFFFF0000; // hardware ABGR blue
  renderer.BeginScanlineFrame();
  for (unsigned y = 0; y < 384; ++y)
  {
    if (y == 192)
    {
      regs[0x20 / 4] = 0; // subsequent rows move below 3D
      palette[1] = 0xFF00FF00;
    }
    if (y >= 300) vram[0xF7000 / 4 + y] = 0; // subsequent rows masked out
    renderer.DrawScanline(y);
  }
  renderer.PreRenderFrame();
  renderer.RenderFrameBottom();
  renderer.RenderFrameTop();
  assert(renderer.HasTopSurface());
  assert(frame[100 * 496 + 100] == 0xFF0000FF);
  assert(frame[250 * 496 + 100] == 0xFF00FF00);
  assert((frame[320 * 496 + 100] & 0x00FFFFFF) == 0);
  renderer.EndFrame();
  std::cout << "tile scanline capture passed\n";
}
