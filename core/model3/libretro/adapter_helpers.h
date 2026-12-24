// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include <algorithm>
#include <cstdint>
#include <cstddef>
#include <cstring>
#include <string>
namespace model3retro {
constexpr size_t state_header_size=80, max_state_size=64u*1024u*1024u;
inline uint16_t axis_byte(int16_t v,bool invert=false) {
  if(v==0)return 128;
  auto n=static_cast<uint16_t>((static_cast<int>(v)+32768)*255/65535);
  return invert?255-n:n;
}
inline uint16_t gun_coord(int16_t v,unsigned low,unsigned high) {
  return static_cast<uint16_t>(low+(static_cast<int>(v)+32768)*static_cast<int>(high-low)/65535);
}
inline uint16_t pedal_byte(int16_t v) { return static_cast<uint16_t>(std::max(0,static_cast<int>(v))*255/32767); }
inline int16_t mix_channel(int16_t front,int16_t rear) { return static_cast<int16_t>((static_cast<int>(front)+rear)/2); }
inline uint32_t read32(const unsigned char* p) { return uint32_t(p[0])|(uint32_t(p[1])<<8)|(uint32_t(p[2])<<16)|(uint32_t(p[3])<<24); }
inline void write32(unsigned char* p,uint32_t n) { for(unsigned i=0;i<4;i++)p[i]=static_cast<unsigned char>(n>>(i*8)); }
inline uint32_t checksum(const unsigned char* data,size_t n) {
  uint32_t h=2166136261u; for(size_t i=0;i<n;i++)h=(h^data[i])*16777619u; return h;
}
// Eight bytes at a time in four independent lanes: a state is 28 MB and is checked on every save and load.
// Each step can be undone, so one changed word always changes its lane.
inline uint32_t state_checksum(const unsigned char* data,size_t n) {
  constexpr uint64_t prime=0x9E3779B185EBCA87ull; uint64_t lane[4]={1,2,3,4},h=n; size_t i=0;
  auto mix=[](uint64_t a,uint64_t word){return (((a<<31)|(a>>33))^word)*prime;};
  for(;n-i>=32;i+=32)for(unsigned k=0;k<4;k++){uint64_t word;std::memcpy(&word,data+i+k*8,8);lane[k]=mix(lane[k],word);}
  for(auto a:lane)h=mix(h,a);
  for(;i<n;i++)h=mix(h,data[i]);
  return static_cast<uint32_t>(h^(h>>32));
}
inline bool pack_state(void* data,size_t size,const std::string& game,const unsigned char* payload,size_t length) {
  if(!data||!payload||size>max_state_size||game.size()>59||length>max_state_size-state_header_size||size<state_header_size+length)return false;
  auto p=static_cast<unsigned char*>(data); std::memset(p,0,state_header_size);
  std::memset(p+state_header_size+length,0,size-state_header_size-length);
  std::memcpy(p,"M3RETRO1",8);write32(p+8,2);write32(p+12,static_cast<uint32_t>(length));write32(p+16,state_checksum(payload,length));
  std::memcpy(p+20,game.c_str(),game.size()+1);std::memcpy(p+state_header_size,payload,length);return true;
}
inline bool unpack_state(const void* data,size_t size,const std::string& game,const unsigned char*& payload,size_t& length) {
  if(!data||size<state_header_size||size>max_state_size||game.size()>59)return false;
  auto p=static_cast<const unsigned char*>(data);
  const auto version=read32(p+8); // 1: states of older versions of the app, with the bytewise checksum
  if(std::memcmp(p,"M3RETRO1",8)||version<1||version>2||std::memcmp(p+20,game.c_str(),game.size()+1))return false;
  length=read32(p+12);if(length>size-state_header_size)return false;
  payload=p+state_header_size;return (version==1?checksum(payload,length):state_checksum(payload,length))==read32(p+16);
}
// Legacy CBlockFile readers assume valid length fields; validate every block first.
inline bool valid_blocks(const unsigned char* data,size_t size) {
  if(!data||size==0)return false;
  size_t offset=0;while(offset<size) {
    if(size-offset<12)return false;
    const auto block=read32(data+offset),name=read32(data+offset+4),comment=read32(data+offset+8);
    if(block<12||block>size-offset||name<1||name>1025||comment<1||comment>1025||uint64_t(12)+name+comment>block)return false;
    if(data[offset+12+name-1]||data[offset+12+name+comment-1])return false;
    offset+=block;
  }return offset==size;
}
// The name of every block and the size of its data, without the 28 MB of data. The comment is left out: it holds the
// path of the source file, so a state would stop loading after an update that moved the sources.
inline std::string block_layout(const unsigned char* data,size_t size) {
  std::string layout;if(!valid_blocks(data,size))return layout;
  for(size_t offset=0;offset<size;offset+=read32(data+offset))
  {
    const auto name=read32(data+offset+4);unsigned char size_bytes[4];
    write32(size_bytes,read32(data+offset)-12u-name-read32(data+offset+8));
    layout.append(reinterpret_cast<const char*>(size_bytes),4).append(reinterpret_cast<const char*>(data+offset+12),name);
  }
  return layout;
}
inline bool same_block_layout(const unsigned char* a,size_t a_size,const unsigned char* b,size_t b_size) {
  const auto layout=block_layout(a,a_size);
  return !layout.empty()&&layout==block_layout(b,b_size);
}
}
