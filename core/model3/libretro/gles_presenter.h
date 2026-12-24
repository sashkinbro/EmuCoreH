// SPDX-License-Identifier: GPL-3.0-only
// Derived from izzy2lost/Super3 c410f82; Android GLES changes retained.
#pragma once

#include <cstdint>
#include <vector>

// Minimal OpenGL ES presenter:
// - Uploads an ARGB8888 (0xAARRGGBB) framebuffer as a texture
// - Renders it with aspect-correct letterboxing
class GlesPresenter
{
public:
  bool Init();
  void Shutdown();

  void Resize(int outputW, int outputH);
  void SetStretch(bool stretch) { m_stretch = stretch; }

  // pixelsARGB: 0xAARRGGBB packed.
  // The bottom and the top 2D layer have a texture each: writing one that the GPU still reads for
  // this frame makes the driver wait or copy.
  // Only the changed rows are uploaded; without any the texture of the last frame is shown again.
  void UpdateFrameARGB(const uint32_t* pixelsARGB, int width, int height, bool top, int firstRow, int rowCount);
  void UpdateFrameARGB(const uint32_t* pixelsARGB, int width, int height) { UpdateFrameARGB(pixelsARGB, width, height, false, 0, height); }
  void Render(bool alphaBlend);
  void RenderCrosshair(float xNorm, float yNorm, float r, float g, float b, float aspect, int viewX, int viewY, int viewW, int viewH);

private:
  bool CreateProgram();
  bool CreateGeometry();
  bool CreateCrosshairProgram();
  bool CreateCrosshairGeometry();
  void UpdateQuadVerts();

  int m_outputW = 0;
  int m_outputH = 0;
  int m_srcW = 0;
  int m_srcH = 0;
  bool m_stretch = false;

  unsigned m_program = 0;
  unsigned m_vao = 0;
  unsigned m_vbo = 0;
  unsigned m_texLayers[2] = {0, 0};
  bool m_texFilled[2] = {false, false};
  unsigned m_tex = 0;  // the layer uploaded last
  int m_uTex = -1;

  unsigned m_crossProgram = 0;
  unsigned m_crossVao = 0;
  unsigned m_crossVbo = 0;
  int m_uCrossColor = -1;

  // Interleaved: pos.xy, uv.xy (4 verts)
  float m_verts[16]{};

  // EmuCoreH: ARGB words are BGRA bytes in memory; upload them directly when the
  // driver exposes GL_EXT_texture_format_BGRA8888 instead of swizzling on the CPU.
  bool m_bgraUpload = false;

  // Converted upload buffer in RGBA8.
  std::vector<uint8_t> m_uploadRGBA;
};

