// SPDX-License-Identifier: GPL-3.0-or-later
// Real3D texel formats and mip layout, matching Texture.cpp's GLES decoder.
#pragma once
#include "Types.h"
#include <array>
#include <cstddef>
namespace New3D {
inline std::array<UINT8,4> DecodeTexel(UINT16 texel,int format) {
  UINT8 c=0,a=255;
  switch(format) {
    case 0:return {UINT8(((texel>>10)&31)*255/31),UINT8(((texel>>5)&31)*255/31),UINT8((texel&31)*255/31),UINT8((texel&0x8000)?0:255)};
    case 1:c=(texel&15)*17;a=((texel>>4)&15)*17;break;
    case 2:c=((texel>>4)&15)*17;a=(texel&15)*17;break;
    case 3:c=((texel>>8)&15)*17;a=((texel>>12)&15)*17;break;
    case 4:c=((texel>>12)&15)*17;a=((texel>>8)&15)*17;break;
    case 5:c=texel&255;a=c==255?0:255;break;
    case 6:c=texel>>8;a=c==255?0:255;break;
    case 7:return {UINT8(((texel>>12)&15)*17),UINT8(((texel>>8)&15)*17),UINT8(((texel>>4)&15)*17),UINT8((texel&15)*17)};
    case 8:c=(texel&15)*17;a=c==255?0:255;break;
    case 9:c=((texel>>4)&15)*17;a=c==255?0:255;break;
    case 10:c=((texel>>8)&15)*17;a=c==255?0:255;break;
    case 11:c=((texel>>12)&15)*17;a=c==255?0:255;break;
    default:return {255,0,0,255};
  }
  return {c,c,c,a};
}
/** DecodeTexel() for a run of texels, as RGBA8 in memory. Plain loops of 32-bit steps, which the compiler turns into SIMD. */
inline void DecodeTexels(const UINT16* src,size_t count,int format,UINT32* out) {
  const auto grey=[=](auto luminance,auto alpha){
    for(size_t i=0;i<count;++i){const UINT32 t=src[i];out[i]=luminance(t)*0x010101u|alpha(t,luminance(t))<<24;}
  };
  const auto nibble=[](int shift){return [=](UINT32 t){return ((t>>shift)&15)*17;};};
  const auto nibble_alpha=[](int shift){return [=](UINT32 t,UINT32){return ((t>>shift)&15)*17;};};
  const auto contour=[](UINT32,UINT32 c){return c==255?0u:255u;};
  switch(format) {
    case 0:for(size_t i=0;i<count;++i){
      const UINT32 t=src[i];
      // x*1053>>7 is x*255/31 for every five-bit x
      out[i]=((t>>10)&31)*1053>>7|(((t>>5)&31)*1053>>7)<<8|((t&31)*1053>>7)<<16|((t&0x8000)?0u:0xff000000u);
    }break;
    case 1:grey(nibble(0),nibble_alpha(4));break;
    case 2:grey(nibble(4),nibble_alpha(0));break;
    case 3:grey(nibble(8),nibble_alpha(12));break;
    case 4:grey(nibble(12),nibble_alpha(8));break;
    case 5:grey([](UINT32 t){return t&255;},contour);break;
    case 6:grey([](UINT32 t){return t>>8;},contour);break;
    case 7:for(size_t i=0;i<count;++i){
      const UINT32 t=src[i];
      out[i]=(t>>12|(t&0xf00)|(t&0xf0)<<12|(t&15)<<24)*17;
    }break;
    case 8:grey(nibble(0),contour);break;
    case 9:grey(nibble(4),contour);break;
    case 10:grey(nibble(8),contour);break;
    case 11:grey(nibble(12),contour);break;
    default:for(size_t i=0;i<count;++i)out[i]=0xff0000ffu;
  }
}
struct MipOrigin {int x,y;};
inline MipOrigin TextureMipOrigin(int x,int y,unsigned level) {
  static constexpr int xs[]={0,1024,1536,1792,1920,1984,2016,2032,2040,2044,2046};
  static constexpr int ys[]={0,512,768,896,960,992,1008,1016,1020,1022,1023};
  if(level>10)return {2047,2047};
  return {xs[level]+(x>>level),ys[level]+((y&1023)>>level)+(y/1024)*1024};
}
}
