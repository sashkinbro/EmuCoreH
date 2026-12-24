/******************************************************************************/
/* scsp_dsp_jit.inc - Recompiler for the DSP of the SCSP (ARM64)
**  Copyright (C) 2026 SBRO (EmuCoreH)
**
** This program is free software; you can redistribute it and/or
** modify it under the terms of the GNU General Public License
** as published by the Free Software Foundation; either version 2
** of the License, or (at your option) any later version.
*/

/*
 The effect program of up to 128 steps runs once per sample.  Here it becomes one piece of straight code that leaves
 exactly the state SS_SCSP::RunDSP() leaves, including the registers that live on into the next sample.

 Whether a memory access is pending between two steps is known while translating, except at the very start: a program
 is translated for the pending accesses it was entered with, and entered with others it is interpreted.
*/

#include <cstddef>
#include <sys/mman.h>

namespace SCSP_DSP_JIT
{

enum : size_t { CODE_BYTES = 64 * 1024 };	// 128 steps of at most 90 instructions
enum : int { STABLE_SAMPLES = 32 };		// a program must rest this long before it is translated

typedef void (*Program)(void* dsp, uint16* ram, const uint16* exts, uint32 mask, uint32 base);

#define DOFS(field) ((uint32)offsetof(DSPS, field))

template<typename DSPS>
class Compiler
{
 public:

 explicit Compiler(uint32* at) : start(at), p(at) { }

 size_t Compile(const DSPS& dsp)
 {
  const int steps = dsp.ExecSteps;
  const auto* ds = dsp.Decoded;
  bool sft_used[128], raw_live[128];

  for(int s = steps - 1; s >= 0; s--)
  {
   const bool last = (s == steps - 1);
   const auto* n = last ? nullptr : &ds[s + 1];

   sft_used[s] = last || NeedsOutput(*n) || (sft_used[s + 1] && (n->flags & (DSPS::DSP_F_BSEL | DSPS::DSP_F_ZERO)) == DSPS::DSP_F_BSEL);
   raw_live[s] = last || UsesInputs(ds[s], sft_used[s]) || (!LoadsInputs(*n) && raw_live[s + 1]);
  }

  I(0xA9BE53F3);						// stp x19,x20,[sp,#-32]!
  I(0xA9015BF5);						// stp x21,x22,[sp,#16]
  MovImm(MAX, 0x007FFFFF);
  MovImm(MIN, 0xFF800000);
  Ldrh(MDEC, DOFS(MDEC_CT));
  Ldr(RAW, DOFS(INPUTS));
  Ldr(SFT, DOFS(SFT_REG));
  Ldrh(FRC, DOFS(FRC_REG));
  Ldr(YREG, DOFS(Y_REG));
  Ldrh(ADRS, DOFS(ADRS_REG));
  Ldr(RWADDR, DOFS(RWAddr));
  Ldr(RVAL, DOFS(ReadValue));
  Ldrh(WVAL, DOFS(WriteValue));

  in_valid = false;
  rp = dsp.ReadPending;
  wp = dsp.WritePending;
  for(int s = 0; s < steps; s++)
   Step(ds[s], sft_used[s], raw_live[s], s == steps - 1);

  Str(RAW, DOFS(INPUTS));
  Ubfx(SFT, SFT, 0, 26);
  Str(SFT, DOFS(SFT_REG));
  Strh(FRC, DOFS(FRC_REG));
  Str(YREG, DOFS(Y_REG));
  Strh(ADRS, DOFS(ADRS_REG));
  Str(RWADDR, DOFS(RWAddr));
  Str(RVAL, DOFS(ReadValue));
  Strh(WVAL, DOFS(WriteValue));
  MovImm(T0, rp);
  Strb(T0, DOFS(ReadPending));
  MovImm(T0, wp);
  Strb(T0, DOFS(WritePending));
  I(0x11000400 | MASK << 5 | T0);				// add t0,mask,#1
  CmpImm(MDEC, 0);
  Csel(MDEC, T0, MDEC, EQ);
  I(0x51000400 | MDEC << 5 | MDEC);				// sub mdec,mdec,#1
  Strh(MDEC, DOFS(MDEC_CT));
  I(0xA9415BF5);						// ldp x21,x22,[sp,#16]
  I(0xA8C253F3);						// ldp x19,x20,[sp],#32
  I(0xD65F03C0);						// ret

  return p - start;
 }

 private:

 // x18 belongs to the system.
 enum { DSPREG = 0, RAMREG = 1, EXTSREG = 2, MASK = 3, BASE = 4, MDEC = 5, T0 = 6, T1 = 7, T2 = 8, T3 = 9, OUT = 10, RAW = 11, IN = 12, SFT = 13,
	FRC = 14, YREG = 15, ADRS = 16, RWADDR = 17, RVAL = 19, WVAL = 20, MAX = 21, MIN = 22 };
 enum { EQ = 0, LO = 3, LT = 11, GT = 12 };

 uint32* const start;
 uint32* p;
 bool in_valid;		// IN is RAW sign-extended
 unsigned rp;		// DSP.ReadPending and DSP.WritePending at this point of the program
 bool wp;

 void I(uint32 v) { *p++ = v; }
 void MovImm(int d, uint32 v) { I(0x52800000 | (v & 0xFFFF) << 5 | d); if(v >> 16) I(0x72A00000 | (v >> 16) << 5 | d); }
 void Mov(int d, int m) { I(0x2A0003E0 | m << 16 | d); }
 void Ldr(int t, uint32 ofs, int n = DSPREG) { I(0xB9400000 | (ofs / 4) << 10 | n << 5 | t); }
 void Str(int t, uint32 ofs, int n = DSPREG) { I(0xB9000000 | (ofs / 4) << 10 | n << 5 | t); }
 void Ldrh(int t, uint32 ofs, int n = DSPREG) { I(0x79400000 | (ofs / 2) << 10 | n << 5 | t); }
 void Strh(int t, uint32 ofs, int n = DSPREG) { I(0x79000000 | (ofs / 2) << 10 | n << 5 | t); }
 void Strb(int t, uint32 ofs, int n = DSPREG) { I(0x39000000 | ofs << 10 | n << 5 | t); }
 void Add(int d, int n, int m) { I(0x0B000000 | m << 16 | n << 5 | d); }
 void Sub(int d, int n, int m) { I(0x4B000000 | m << 16 | n << 5 | d); }
 void Eor(int d, int n, int m) { I(0x4A000000 | m << 16 | n << 5 | d); }
 void And(int d, int n, int m) { I(0x0A000000 | m << 16 | n << 5 | d); }
 void OrrLsl(int d, int n, int m, int s) { I(0x2A000000 | m << 16 | s << 10 | n << 5 | d); }
 void Lsl(int d, int n, int s) { I(0x53000000 | (32 - s) << 16 | (31 - s) << 10 | n << 5 | d); }
 void Lsr(int d, int n, int s) { I(0x53007C00 | s << 16 | n << 5 | d); }
 void Asr(int d, int n, int s) { I(0x13007C00 | s << 16 | n << 5 | d); }
 void Asrv(int d, int n, int m) { I(0x1AC02800 | m << 16 | n << 5 | d); }
 void Ubfx(int d, int n, int lsb, int w) { I(0x53000000 | lsb << 16 | (lsb + w - 1) << 10 | n << 5 | d); }
 void Sbfx(int d, int n, int lsb, int w) { I(0x13000000 | lsb << 16 | (lsb + w - 1) << 10 | n << 5 | d); }
 void Ubfiz(int d, int n, int lsb, int w) { I(0x53000000 | (32 - lsb) << 16 | (w - 1) << 10 | n << 5 | d); }
 void Cmp(int n, int m) { I(0x6B00001F | m << 16 | n << 5); }
 void CmpImm(int n, uint32 v) { I(0x7100001F | v << 10 | n << 5); }
 void Csel(int d, int n, int m, int cond) { I(0x1A800000 | m << 16 | cond << 12 | n << 5 | d); }

 template<typename S>
 static bool Unshifted(const S& ds) { return (ds.flags & DSPS::DSP_F_SHFT0) && (ds.flags & DSPS::DSP_F_SHFT1); }

 template<typename S>
 static bool NeedsOutput(const S& ds)
 {
  return (ds.flags & (DSPS::DSP_F_FRCL | DSPS::DSP_F_EWT | DSPS::DSP_F_TWT | DSPS::DSP_F_MWT)) || ((ds.flags & DSPS::DSP_F_ADRL) && Unshifted(ds));
 }

 template<typename S>
 static bool LoadsInputs(const S& ds) { return (ds.ira & 0x30) != 0x30 || !(ds.ira & 0xE); }

 template<typename S>
 static bool UsesInputs(const S& ds, bool sft_used)
 {
  return (ds.flags & DSPS::DSP_F_YRL) || ((ds.flags & DSPS::DSP_F_XSEL) && sft_used) || ((ds.flags & DSPS::DSP_F_ADRL) && !Unshifted(ds));
 }

 void SignedInputs(void)
 {
  if(!in_valid)
   Sbfx(IN, RAW, 0, 24);
  in_valid = true;
 }

 void TempAddress(unsigned index)		// x6 + DOFS(TEMP) = &TEMP[(index + MDEC_CT) & 0x7F]
 {
  I(0x11000000 | index << 10 | MDEC << 5 | T0);			// add t0,mdec,#index
  I(0x12001800 | T0 << 5 | T0);					// and t0,t0,#0x7F
  I(0x8B204800 | T0 << 16 | DSPREG << 5 | T0);			// add x6,x0,t0,uxtw #2
 }

 template<typename S>
 void Step(const S& ds, const bool sft_used, const bool raw_live, const bool last)
 {
  const uint32 flags = ds.flags;
  const bool both = Unshifted(ds), shft0 = flags & DSPS::DSP_F_SHFT0, shft1 = flags & DSPS::DSP_F_SHFT1;

  if(LoadsInputs(ds))
  {
   if(raw_live)
   {
    if(!(ds.ira & 0x20))
     Ldr(RAW, DOFS(MEMS) + 4 * (ds.ira & 0x1F));
    else if(!(ds.ira & 0x10))
    {
     Ldr(RAW, DOFS(MIXS) + 4 * (ds.ira & 0xF));
     Lsl(RAW, RAW, 4);
    }
    else
    {
     Ldrh(RAW, 2 * (ds.ira & 1), EXTSREG);
     Lsl(RAW, RAW, 8);
    }
   }
   in_valid = false;
  }

  // The shifter works on the sum of the step before.
  if(NeedsOutput(ds))
  {
   Sbfx(OUT, SFT, 0, 26);
   if(shft0 != shft1)
    Lsl(OUT, OUT, 1);
   if(!shft1)
   {
    Cmp(OUT, MAX);
    Csel(OUT, MAX, OUT, GT);
    Cmp(OUT, MIN);
    Csel(OUT, MIN, OUT, LT);
   }
   Ubfx(OUT, OUT, 0, 24);
  }

  // The new sum, from FRC_REG, Y_REG and TEMP as they were before this step
  if(sft_used)
  {
   const bool zero = flags & DSPS::DSP_F_ZERO, bsel = flags & DSPS::DSP_F_BSEL, xsel = flags & DSPS::DSP_F_XSEL;
   int x = T2, b = bsel ? SFT : T2;

   if(!xsel || (!zero && !bsel))
   {
    TempAddress(ds.tra);
    Ldr(T2, DOFS(TEMP), T0);
    Sbfx(T2, T2, 0, 24);
   }
   if(xsel)
   {
    SignedInputs();
    x = IN;
   }
   switch(ds.ysel)
   {
    case 0: Sbfx(T1, FRC, 0, 13); break;
    case 1: Ldrh(T1, DOFS(COEF) + 2 * ds.cra); Sbfx(T1, T1, 0, 13); break;
    case 2: Sbfx(T1, YREG, 11, 13); break;
    case 3: Ubfx(T1, YREG, 4, 12); break;
   }
   I(0x9B207C00 | x << 16 | T1 << 5 | T1);			// smull t1,t1,x
   I(0xD34CFC00 | T1 << 5 | T1);				// lsr t1,t1,#12
   if(zero)
    Mov(SFT, T1);
   else if(flags & DSPS::DSP_F_NEGB)
    Sub(SFT, T1, b);
   else
    Add(SFT, T1, b);
  }

  if(flags & DSPS::DSP_F_YRL)
   Ubfx(YREG, RAW, 0, 24);

  if(flags & DSPS::DSP_F_FRCL)
  {
   if(both)
    Ubfx(FRC, OUT, 0, 12);
   else
    Ubfx(FRC, OUT, 11, 13);
  }

  if(flags & DSPS::DSP_F_EWT)
  {
   Lsr(T0, OUT, 8);
   Strh(T0, DOFS(EFREG) + 2 * ds.ewa);
  }

  if(flags & DSPS::DSP_F_TWT)
  {
   TempAddress(ds.twa);
   Str(OUT, DOFS(TEMP), T0);
  }

  if(flags & DSPS::DSP_F_IWT)
   Str(RVAL, DOFS(MEMS) + 4 * ds.iwa);

  // One access of an earlier step
  if(rp)
  {
   I(0x78605800 | RWADDR << 16 | RAMREG << 5 | T0);		// ldrh t0,[ram,rwaddr,uxtw #1]
   if(rp == 2)
    Lsl(RVAL, T0, 8);
   else
    FloatToInt();
   rp = 0;
  }
  else if(wp)
  {
   I(0x37000000 | 18 << 19 | 2 << 5 | RWADDR);			// tbnz rwaddr,#18,over the store
   I(0x78205800 | RWADDR << 16 | RAMREG << 5 | WVAL);		// strh wval,[ram,rwaddr,uxtw #1]
   wp = false;
  }

  if(flags & DSPS::DSP_F_MRT)
   rp = (flags & DSPS::DSP_F_NOFL) ? 2 : 1;
  if(flags & DSPS::DSP_F_MWT)
  {
   wp = true;
   if(flags & DSPS::DSP_F_NOFL)
    Lsr(WVAL, OUT, 8);
   else
    IntToFloat();
  }

  if(rp || wp || last)
   Address(ds);

  if(flags & DSPS::DSP_F_ADRL)
  {
   if(both)
    Ubfx(ADRS, OUT, 12, 12);
   else
   {
    SignedInputs();
    Ubfx(ADRS, IN, 16, 12);
   }
  }
 }

 template<typename S>
 void Address(const S& ds)
 {
  Ldrh(T0, DOFS(MADRS) + 2 * ds.masa);
  if(ds.flags & DSPS::DSP_F_NXADDR)
   I(0x11000400 | T0 << 5 | T0);				// add t0,t0,#1
  if(ds.flags & DSPS::DSP_F_ADRGB)
  {
   Sbfx(T1, ADRS, 0, 12);
   Add(T0, T0, T1);
  }
  if(ds.flags & DSPS::DSP_F_TABLE)
   Ubfx(T0, T0, 0, 16);
  else
  {
   Add(T0, T0, MDEC);
   And(T0, T0, MASK);						// never above 0xFFFF
  }
  Add(T0, T0, BASE);
  Ubfx(RWADDR, T0, 0, 19);
 }

 void FloatToInt(void)			// RVAL = dspfloat_to_int(T0)
 {
  Ubfx(T1, T0, 11, 4);
  Ubfiz(T2, T0, 19, 11);
  I(0x32020000 | T2 << 5 | T3);					// orr t3,t2,#0x40000000
  CmpImm(T1, 12);
  Csel(T2, T3, T2, LO);
  Sbfx(T3, T0, 15, 1);
  Lsl(T3, T3, 30);
  Eor(T2, T2, T3);
  MovImm(T3, 11);
  Csel(T1, T1, T3, LO);						// min(exponent, 11)
  I(0x11002000 | T1 << 5 | T1);					// add t1,t1,#8
  Asrv(T2, T2, T1);
  Ubfx(RVAL, T2, 0, 24);
 }

 void IntToFloat(void)			// WVAL = int_to_dspfloat(OUT)
 {
  Lsl(T0, OUT, 8);
  Asr(T1, T0, 31);
  Eor(T1, T0, T1);
  Lsl(T1, T1, 1);
  I(0x320D0000 | T1 << 5 | T1);					// orr t1,t1,#0x80000
  I(0x5AC01000 | T1 << 5 | T1);					// clz t1,t1: the exponent, at most 12
  CmpImm(T1, 12);
  I(0x1A9F17E0 | T2);						// cset t2,eq
  Sub(T2, T1, T2);
  MovImm(T3, 19);
  Sub(T3, T3, T2);
  Asrv(T0, T0, T3);
  Ubfx(T2, T0, 0, 11);
  Ubfx(T0, T0, 15, 1);
  OrrLsl(T2, T2, T0, 15);
  OrrLsl(WVAL, T2, T1, 11);
 }
};

#undef DOFS

static uint32* Code;
static bool CodeRequested;
static bool Enabled = true;		// The test compares with the interpreter.
static bool Valid;
static int Rest;			// Samples since the program changed, or was entered in another way
static unsigned EntryRP;
static bool EntryWP;

static INLINE void Invalidate(void)
{
 Valid = false;
 Rest = 0;
}

// Returns whether the sample is done.
template<typename DSPS>
static INLINE bool Run(DSPS& dsp, uint16* ram, const uint16* exts, unsigned rbl, unsigned rbp)
{
 if(ECH_UNLIKELY(!Valid || dsp.ReadPending != EntryRP || dsp.WritePending != EntryWP))
 {
  if(!Enabled || ++Rest < STABLE_SAMPLES)
   return false;

  if(!CodeRequested)
  {
   void* m = mmap(nullptr, CODE_BYTES, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
   Code = (m == MAP_FAILED) ? nullptr : (uint32*)m;
   CodeRequested = true;
  }
  if(!Code)
   return false;

  const size_t words = Compiler<DSPS>(Code).Compile(dsp);
  __builtin___clear_cache((char*)Code, (char*)(Code + words));
  EntryRP = dsp.ReadPending;
  EntryWP = dsp.WritePending;
  Valid = true;
  Rest = 0;
 }

 if(ECH_UNLIKELY(!Enabled))
  return false;

 ((Program)Code)(&dsp, ram, exts, (0x2000U << rbl) - 1, rbp << 12);

 return true;
}

}
