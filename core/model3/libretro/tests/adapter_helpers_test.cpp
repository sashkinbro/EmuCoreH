// SPDX-License-Identifier: GPL-3.0-or-later
#include "adapter_helpers.h"
#include <cassert>
#include <array>
int main() {
  using namespace model3retro;
  assert(axis_byte(-32768)==0 && axis_byte(0)==128 && axis_byte(32767)==255);
  assert(axis_byte(-32768,true)==255 && axis_byte(32767,true)==0);
  assert(axis_byte(0,true)==128);
  assert(gun_coord(-32768,150,651)==150 && gun_coord(32767,150,651)==651);
  assert(pedal_byte(-100)==0 && pedal_byte(32767)==255);
  assert(mix_channel(32767,32767)==32767 && mix_channel(-32768,-32768)==-32768);
  assert(mix_channel(30000,-30000)==0);
  std::array<unsigned char,128> buf{};
  unsigned char payload[] = {1,2,3,4};
  assert(pack_state(buf.data(),buf.size(),"daytona2",payload,4));
  const unsigned char* content=nullptr; size_t length=0;
  assert(unpack_state(buf.data(),buf.size(),"daytona2",content,length));
  assert(length==4 && content[2]==3);
  assert(!unpack_state(buf.data(),buf.size(),"vf3",content,length));
  assert(!unpack_state(buf.data(),12,"daytona2",content,length));
  // A state of an older version of the app still loads.
  write32(buf.data()+8,1);assert(!unpack_state(buf.data(),buf.size(),"daytona2",content,length));
  write32(buf.data()+16,checksum(payload,4));assert(unpack_state(buf.data(),buf.size(),"daytona2",content,length)&&length==4);
  write32(buf.data()+8,3);assert(!unpack_state(buf.data(),buf.size(),"daytona2",content,length));
  write32(buf.data()+8,1);
  // Any changed byte changes the checksum, in the lanes and in the rest after them.
  std::array<unsigned char,109> bytes{};for(size_t i=0;i<bytes.size();i++)bytes[i]=static_cast<unsigned char>(i*37);
  const auto whole=state_checksum(bytes.data(),bytes.size());
  for(size_t i=0;i<bytes.size();i++)for(unsigned bit=0;bit<8;bit++){bytes[i]^=1u<<bit;assert(state_checksum(bytes.data(),bytes.size())!=whole);bytes[i]^=1u<<bit;}
  assert(state_checksum(bytes.data(),bytes.size()-1)!=whole&&state_checksum(bytes.data(),bytes.size())==whole);
  buf[80]^=1; // payload corruption is rejected before passing data to legacy loaders.
  assert(!unpack_state(buf.data(),buf.size(),"daytona2",content,length));
  assert(!pack_state(buf.data(),80,"daytona2",payload,4));
  assert(!pack_state(buf.data(),max_state_size+1,"daytona2",payload,4));
  std::array<unsigned char,14> block{};
  write32(block.data(),14);write32(block.data()+4,1);write32(block.data()+8,1);
  assert(valid_blocks(block.data(),block.size()));
  assert(same_block_layout(block.data(),block.size(),block.data(),block.size()));
  auto other=block;other[12]=1;
  assert(!same_block_layout(block.data(),block.size(),other.data(),other.size()));
  assert(block_layout(block.data(),block.size()).size()==5 && block_layout(block.data(),13).empty());
  // A state from before the sources moved still loads; one with another amount of data in a block does not.
  auto make=[](const std::string& name,const std::string& comment,size_t bytes){
    std::string s(12,'\0');auto p=reinterpret_cast<unsigned char*>(s.data());
    write32(p,static_cast<uint32_t>(12+name.size()+1+comment.size()+1+bytes));write32(p+4,static_cast<uint32_t>(name.size()+1));write32(p+8,static_cast<uint32_t>(comment.size()+1));
    s.append(name.c_str(),name.size()+1).append(comment.c_str(),comment.size()+1).append(bytes,'x');return s;
  };
  auto same=[](const std::string& a,const std::string& b){
    return same_block_layout(reinterpret_cast<const unsigned char*>(a.data()),a.size(),reinterpret_cast<const unsigned char*>(b.data()),b.size());
  };
  const auto today=make("Z80","Src/CPU/Z80/Z80.cpp",40)+make("PowerPC","ppc.cpp",8);
  assert(same(today,make("Z80","P:/older/place/Src/CPU/Z80/Z80.cpp",40)+make("PowerPC","older/ppc.cpp",8)));
  assert(!same(today,make("Z80","Src/CPU/Z80/Z80.cpp",41)+make("PowerPC","ppc.cpp",8)));
  assert(!same(today,make("Z80","Src/CPU/Z80/Z80.cpp",40)+make("PowerPX","ppc.cpp",8)));
  assert(!same(today,make("Z80","Src/CPU/Z80/Z80.cpp",40)));
  write32(block.data(),0);assert(!valid_blocks(block.data(),block.size()));
  write32(block.data(),15);assert(!valid_blocks(block.data(),block.size()));
  write32(block.data(),14);block[12]=1;assert(!valid_blocks(block.data(),block.size()));
  assert(!valid_blocks(block.data(),4));
}
