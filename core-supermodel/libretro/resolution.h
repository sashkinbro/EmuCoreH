// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include "libretro.h"
#include <cstdlib>
#include <cstring>
namespace model3retro {
// Guest TileGen surfaces and input coordinates always remain at hardware resolution.
class Resolution {
public:
  static constexpr unsigned native_width=496,native_height=384,max_scale=10;
  explicit Resolution(const char* value=nullptr):scale_(Parse(value)){}
  unsigned Scale()const{return scale_;}
  retro_game_geometry Geometry()const{return GeometryFor(scale_);}
  template<class Publish> bool Update(const char* value,Publish publish){
    const unsigned requested=Parse(value);
    if(requested==scale_||!publish(GeometryFor(requested)))return false;
    scale_=requested;
    // The caller must skip this frame: frontends may allocate their new FBO only
    // between retro_run calls. Recreate host GL resources before the next draw.
    return true;
  }
private:
  static unsigned Parse(const char* value){
    if(!value)return 1;
    char* end=nullptr;const long scale=std::strtol(value,&end,10);
    return end!=value&&!std::strcmp(end,"x")&&scale>=1&&scale<=static_cast<long>(max_scale)?static_cast<unsigned>(scale):1;
  }
  // The maximum is the size in use: the frontend makes its framebuffer that big, and one for the
  // highest scale would take 150 MB in every game.
  static retro_game_geometry GeometryFor(unsigned scale){return {native_width*scale,native_height*scale,native_width*scale,native_height*scale,4.f/3.f};}
  unsigned scale_;
};
}
