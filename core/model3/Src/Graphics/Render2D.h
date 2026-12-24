/**
 ** Supermodel
 ** A Sega Model 3 Arcade Emulator.
 ** Copyright 2011-2012 Bart Trzynadlowski, Nik Henson 
 **
 ** This file is part of Supermodel.
 **
 ** Supermodel is free software: you can redistribute it and/or modify it under
 ** the terms of the GNU General Public License as published by the Free 
 ** Software Foundation, either version 3 of the License, or (at your option)
 ** any later version.
 **
 ** Supermodel is distributed in the hope that it will be useful, but WITHOUT
 ** ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 ** FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
 ** more details.
 **
 ** You should have received a copy of the GNU General Public License along
 ** with Supermodel.  If not, see <http://www.gnu.org/licenses/>.
 **/
 
/*
 * Render2D.h
 * 
 * Header file defining the CRender2D class: OpenGL tile generator graphics.
 */

#ifndef INCLUDED_RENDER2D_H
#define INCLUDED_RENDER2D_H

#include <cstdint>
#include <utility>
#include <vector>
namespace Util { namespace Config { class Node; } }

// Android software renderer: captures tile scanlines into ARGB8888 surfaces.
class CRender2D
{
public:
  using AndroidTileBlitFn = void (*)(const uint32_t* pixelsARGB, int width, int height, bool alphaBlend);

  explicit CRender2D(const Util::Config::Node &config);
  ~CRender2D() = default;

  static void SetAndroidTileBlit(AndroidTileBlitFn fn);
  static bool HasAndroidTileBlit();

  // Capture live tile memory before executing each visible scanline's CPU work.
  void BeginScanlineFrame();
  void DrawScanline(unsigned y);

  void BeginFrame(void);
  void PreRenderFrame(void);
  void RenderFrameBottom(void);
  void RenderFrameTop(void);
  void EndFrame(void);
  void AttachVRAM(const uint8_t *vramPtr);
  void AttachPalette(const uint32_t *palPtr[2]);
  void AttachRegisters(const uint32_t *regPtr);
  bool Init(unsigned xOffset, unsigned yOffset, unsigned xRes, unsigned yRes, unsigned totalXRes, unsigned totalYRes);

  const uint32_t* GetFrameBufferARGB() const { return m_frame.data(); }
  const uint32_t* GetTopSurfaceARGB() const { return m_topSurface.data(); }
  unsigned GetFrameWidth() const { return m_xPixels; }
  unsigned GetFrameHeight() const { return m_yPixels; }
  bool HasFrame() const { return !m_frame.empty(); }
  bool HasTopSurface() const { return m_surfacesPresent.first; }

private:
  std::pair<bool, bool> DrawTilemapLine(uint32_t *pixelsBottom, uint32_t *pixelsTop, unsigned y);
  void CompositeTopOntoFrame();

  const Util::Config::Node &m_config;
  const uint32_t *m_vram = nullptr;
  const uint32_t *m_palette[2] = { nullptr, nullptr };
  const uint32_t *m_regs = nullptr;

  unsigned m_xPixels = 496;
  unsigned m_yPixels = 384;

  std::vector<uint32_t> m_topSurface;
  std::vector<uint32_t> m_bottomSurface;
  std::vector<uint32_t> m_frame;
  std::pair<bool, bool> m_surfacesPresent{false, false}; // top, bottom
  bool m_scanlineCapture = false;
};


#endif  // INCLUDED_RENDER2D_H
