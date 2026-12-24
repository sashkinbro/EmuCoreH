// SPDX-License-Identifier: GPL-2.0-or-later
// Runs random programs of the sound DSP with the interpreter and with the ARM64 recompiler and compares everything they
// leave behind after every sample. Usage: scsp_dsp_jit_test [programs] [first seed]. ARM64 only.

#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <memory>
#define private public
#include "ss/ss.h"
#include "state.h"
#include "ss/scsp.h"
#undef private

static void SCSP_SoundIntChanged(unsigned) { }
static void SCSP_MainIntChanged(bool) { }
int ECHSS_StateAction(void*, int, bool, SFORMAT*, const char*, bool) { return 1; }

#include "ss/scsp.inc"

namespace
{

struct Random
{
 uint64_t s;
 uint32_t operator()() { s ^= s << 13; s ^= s >> 7; s ^= s << 17; return (uint32_t)(s >> 16); }
 uint32_t below(uint32_t n) { return (*this)() % n; }
 bool chance(uint32_t percent) { return below(100) < percent; }
};

std::unique_ptr<SS_SCSP> chip[2];
constexpr size_t COMPARED = offsetof(SS_SCSP::DSPS, MPROG_Dirty);

void Program(Random& rnd, SS_SCSP::DSPS& d)
{
 const uint32_t steps = rnd.chance(40) ? 128 : 1 + rnd.below(128), density = rnd.below(101), memory = rnd.below(101);
 memset(d.MPROG, 0, sizeof(d.MPROG));
 for(uint32_t i = 0; i < steps; i++)
 {
  if(!rnd.chance(density))
   continue;
  uint64_t v = ((uint64_t)rnd() << 32) | rnd();
  if(!rnd.chance(memory))
   v &= ~(3ULL << 29);
  if(rnd.chance(50))			// mostly inputs that exist
   v &= ~(1ULL << 43);
  d.MPROG[i] = v;
 }
 d.MPROG_Dirty = true;
}

void Fill(Random& rnd, SS_SCSP& c)
{
 auto& d = c.DSP;
 memset(&d, 0, sizeof(d));
 c.RBL = rnd.below(4);
 c.RBP = rnd.below(128);
 for(auto& v : d.TEMP) v = rnd() & 0xFFFFFF;
 for(auto& v : d.MEMS) v = rnd() & 0xFFFFFF;
 for(auto& v : d.COEF) v = rnd() & 0x1FFF;
 for(auto& v : d.MADRS) v = rnd();
 for(auto& v : d.EFREG) v = rnd();
 for(int i = 0; i < 2; i++) c.EXTS[i] = rnd();
 d.INPUTS = rnd() & 0xFFFFFF;
 d.SFT_REG = rnd() & 0x3FFFFFF;
 d.FRC_REG = rnd() & 0x1FFF;
 d.Y_REG = rnd() & 0xFFFFFF;
 d.ADRS_REG = rnd() & 0xFFF;
 d.MDEC_CT = rnd.chance(50) ? rnd.below(40) : rnd.below(0x2000 << c.RBL);
 d.RWAddr = rnd() & 0x7FFFF;
 d.WritePending = rnd.chance(50);
 d.WriteValue = rnd();
 d.ReadPending = rnd.below(3);
 d.ReadValue = rnd() & 0xFFFFFF;
 Program(rnd, d);
}

int Compare(uint64_t seed, unsigned& translated)
{
 Random rnd{ seed * 0x9E3779B97F4A7C15ULL + 1 };
 SS_SCSP& a = *chip[0];
 SS_SCSP& b = *chip[1];

 Fill(rnd, a);
 for(int i = 0; i < 4096; i++)
  a.RAM[rnd.below(0x40000)] = rnd();
 memcpy(b.RAM, a.RAM, sizeof(a.RAM));
 b.DSP = a.DSP;
 b.RBL = a.RBL;
 b.RBP = a.RBP;
 memcpy(b.EXTS, a.EXTS, sizeof(a.EXTS));

 for(int sample = 0; sample < 40; sample++)
 {
  if(rnd.chance(10))			// the 68000 changes parameters while the program runs
  {
   a.DSP.COEF[5] = b.DSP.COEF[5] = rnd() & 0x1FFF;
   a.DSP.MADRS[3] = b.DSP.MADRS[3] = rnd();
   a.RBP = b.RBP = rnd.below(128);
   a.EXTS[1] = b.EXTS[1] = rnd();
  }
  for(int i = 0; i < 16; i++)
   a.DSP.MIXS[i] = b.DSP.MIXS[i] = rnd.chance(50) ? 0 : rnd() & 0xFFFFF;
  if(rnd.chance(3))			// a loaded state can hold anything
  {
   a.DSP.ReadPending = b.DSP.ReadPending = rnd.below(3);
   a.DSP.WritePending = b.DSP.WritePending = rnd.chance(50);
  }

  SCSP_DSP_JIT::Enabled = false;
  a.RunDSP();
  SCSP_DSP_JIT::Enabled = true;
  if(sample < 2)
   SCSP_DSP_JIT::Rest = SCSP_DSP_JIT::STABLE_SAMPLES;
  b.DSP.MPROG_Dirty = false;
  if(SCSP_DSP_JIT::Rest < SCSP_DSP_JIT::STABLE_SAMPLES - 3)
   SCSP_DSP_JIT::Rest = SCSP_DSP_JIT::STABLE_SAMPLES - 3;
  if(!sample)				// decoded by the interpreter's turn
  {
   memcpy(b.DSP.Decoded, a.DSP.Decoded, sizeof(a.DSP.Decoded));
   b.DSP.ExecSteps = a.DSP.ExecSteps;
  }
  b.RunDSP();
  translated += SCSP_DSP_JIT::Valid && b.DSP.ReadPending <= 2;

  if(memcmp(&a.DSP, &b.DSP, COMPARED))
  {
   for(size_t n = 0; n < COMPARED; n++)
    if(((uint8_t*)&a.DSP)[n] != ((uint8_t*)&b.DSP)[n])
    {
     #define O(f) #f, offsetof(SS_SCSP::DSPS, f)
     printf("seed %llu sample %d: byte %zu (%s %zu %s %zu %s %zu %s %zu %s %zu %s %zu %s %zu %s %zu %s %zu)\n", (unsigned long long)seed, sample, n,
	O(TEMP), O(MEMS), O(EFREG), O(INPUTS), O(SFT_REG), O(FRC_REG), O(ADRS_REG), O(RWAddr), O(ReadValue));
     return 1;
    }
  }
 }
 if(memcmp(a.RAM, b.RAM, sizeof(a.RAM)))
 {
  printf("seed %llu: sound RAM differs\n", (unsigned long long)seed);
  return 1;
 }
 return 0;
}

double Time(bool jit)
{
 Random rnd{ 12345 };
 SS_SCSP& c = *chip[1];
 Fill(rnd, c);
 for(int i = 0; i < 128; i++)
  c.DSP.MPROG[i] = ((((uint64_t)rnd() << 32) | rnd()) & ~(1ULL << 43)) | 1;
 c.DSP.MPROG_Dirty = true;
 SCSP_DSP_JIT::Enabled = jit;
 const auto t = std::chrono::steady_clock::now();
 for(int i = 0; i < 200000; i++)
  c.RunDSP();
 return std::chrono::duration<double>(std::chrono::steady_clock::now() - t).count() * 1e9 / 200000;
}

}

int main(int argc, char** argv)
{
 const int programs = argc > 1 ? atoi(argv[1]) : 20000;
 const uint64_t first = argc > 2 ? strtoull(argv[2], nullptr, 10) : 1;
 unsigned translated = 0;
 int failed = 0;

 setvbuf(stdout, nullptr, _IOLBF, 0);
 for(auto& c : chip)
  c.reset(new SS_SCSP());
 for(int i = 0; i < programs && failed < 5; i++)
  failed += Compare(first + i, translated);
 const double slow = Time(false), fast = Time(true);
 printf("%s: %d programs, %u samples translated; one sample of a full program: interpreter %.0f ns, recompiler %.0f ns\n", failed ? "FAILED" : "OK",
	programs, translated, slow, fast);
 return failed != 0;
}
