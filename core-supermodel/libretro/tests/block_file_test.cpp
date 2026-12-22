// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: GPL-3.0-or-later
// A block file in memory must have the bytes of one on disk and read back the same way.
#include "BlockFile.h"
#include "Supermodel.h"
#undef NDEBUG
#include <cassert>
#include <cstdio>
#include <vector>
namespace {
void fill(CBlockFile& file) {
  const uint32_t words[3]={1,0x80000000u,77};
  file.Write(words,sizeof(words));
  file.NewBlock("Second","a comment");
  file.Write(true);file.Write(std::string("text"));
  file.NewBlock("Empty","");
  file.NewBlock("Last","x");
  std::vector<uint8_t> big(300000);for(size_t i=0;i<big.size();i++)big[i]=static_cast<uint8_t>(i*7);
  file.Write(big.data(),static_cast<uint32_t>(big.size()));
}
void check(CBlockFile& file) {
  assert(file.FindBlock("Missing")==FAIL);
  assert(file.FindBlock("Last")==OKAY);
  std::vector<uint8_t> big(300001);
  assert(file.Read(big.data(),300001)==300000 && big[299999]==static_cast<uint8_t>(299999*7));
  assert(file.FindBlock("Second")==OKAY);
  bool flag=false;char text[5]{};
  assert(file.Read(&flag)==1 && flag && file.Read(text,5)==5 && std::string(text)=="text");
  assert(file.FindBlock("Header")==OKAY);
  uint32_t words[3]{};assert(file.Read(words,12)==12 && words[1]==0x80000000u);
  file.Write(words,12); // ignored while reading
}
}
int main(int argc,char** argv) {
  assert(argc==2);
  {CBlockFile file;assert(file.Create(argv[1],"Header","comment")==OKAY);fill(file);}
  std::vector<uint8_t> disk;
  {FILE* f=std::fopen(argv[1],"rb");assert(f);int c;while((c=std::fgetc(f))!=EOF)disk.push_back(static_cast<uint8_t>(c));std::fclose(f);}
  std::vector<uint8_t> memory{9,8,7,6}; // appended after what is there
  {CBlockFile file;file.CreateInMemory(&memory,"Header","comment");fill(file);file.Close();}
  assert(memory.size()==disk.size()+4 && memory[0]==9 && std::equal(disk.begin(),disk.end(),memory.begin()+4));
  {CBlockFile file;assert(file.Load(argv[1])==OKAY);check(file);}
  {CBlockFile file;file.LoadFromMemory(memory.data()+4,memory.size()-4);check(file);}
  std::remove(argv[1]);
  std::puts("block file OK");
}
