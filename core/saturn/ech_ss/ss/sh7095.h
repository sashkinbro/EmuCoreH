/******************************************************************************/
/* Mednafen Sega Saturn Emulation Module                                      */
/******************************************************************************/
/* sh7095.h:
**  Copyright (C) 2015-2017 Mednafen Team
**
** This program is free software; you can redistribute it and/or
** modify it under the terms of the GNU General Public License
** as published by the Free Software Foundation; either version 2
** of the License, or (at your option) any later version.
**
** This program is distributed in the hope that it will be useful,
** but WITHOUT ANY WARRANTY; without even the implied warranty of
** MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
** GNU General Public License for more details.
**
** You should have received a copy of the GNU General Public License
** along with this program; if not, write to the Free Software Foundation, Inc.,
** 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
*/

#ifndef __ECH_SH7095_H
#define __ECH_SH7095_H

class SH7095 final
{
 public:

 SH7095(const char* const name_arg, const unsigned dma_event_id_arg, uint8 (*exivecfn_arg)(void)) ECH_COLD;
 ~SH7095() ECH_COLD;

 void Init(const bool CacheBypassHack) ECH_COLD;

 void StateAction(StateMem* sm, const unsigned load, const bool data_only, const char* sname) ECH_COLD;

 void ForceInternalEventUpdates(void);
 void AdjustTS(int32 delta, bool force_set = false);

 void TruePowerOn(void) ECH_COLD;
 void Reset(bool power_on_reset, bool from_internal_wdt = false) ECH_COLD;
 void SetNMI(bool level);
 void SetIRL(unsigned level);
 void SetMD5(bool level);

 void SetFTI(bool state);
 void SetFTCI(bool state);

 INLINE void SetExtHalt(bool state)
 {
  IdleExtGuard ig(this);

  ExtHalt = state;

  if(ExtHalt)
   SetPEX(PEX_PSEUDO_EXTHALT);	// Only SetPEX() here, ClearPEX() is called in the pseudo exception handling code as necessary.
 }

 template<unsigned which, bool EmulateICache, bool DebugMode>
 void Step(void);


 //private:
 uint32 R[16];
 uint32 PC;

 // Control registers
 union
 {
  struct
  {
   uint32 SR;
   uint32 GBR;
   uint32 VBR;
  };
  uint32 CtrlRegs[3];
 };

 sscpu_timestamp_t timestamp;
 sscpu_timestamp_t MA_until;
 sscpu_timestamp_t MM_until;
 sscpu_timestamp_t write_finish_timestamp;

 INLINE void SetT(bool new_value) { SR &= ~1; SR |= new_value; }
 INLINE bool GetT(void) { return SR & 1; }

 INLINE bool GetS(void) { return (bool)(SR & 0x002); }
 INLINE bool GetQ(void) { return (bool)(SR & 0x100); }
 INLINE bool GetM(void) { return (bool)(SR & 0x200); }
 INLINE void SetQ(bool new_q) { SR = (SR &~ 0x100) | (new_q << 8); }
 INLINE void SetM(bool new_m) { SR = (SR &~ 0x200) | (new_m << 9); }

 // System registers
 union
 {
  struct
  {
   uint32 MACH;
   uint32 MACL;
   uint32 PR;
  };
  uint32 SysRegs[3];
 };

 INLINE uint64 GetMAC64(void) { return MACL | ((uint64)MACH << 32); }
 INLINE void SetMAC64(uint64 nv) { MACL = nv; MACH = nv >> 32; }

 enum // must be in range of 0 ... 7
 {
  PEX_POWERON = 0,
  PEX_RESET   = 1,
  PEX_CPUADDR = 2,
  PEX_DMAADDR = 3,
  PEX_INT     = 4,
  PEX_NMI     = 5,
  PEX_PSEUDO_DMABURST = 6,
  PEX_PSEUDO_EXTHALT = 7
 };
 enum { EPENDING_PEXBITS_SHIFT = 16 };
 enum { EPENDING_OP_OR = 0xFF000000 };

 uint32 EPending;

 INLINE void SetPEX(const unsigned which)
 {
  EPending |= (1U << (which + EPENDING_PEXBITS_SHIFT));
  EPending |= EPENDING_OP_OR;
 }

 INLINE void ClearPEX(const unsigned which)
 {
  EPending &= ~(1U << (which + EPENDING_PEXBITS_SHIFT));

  if(!(EPending & (0xFF << EPENDING_PEXBITS_SHIFT)))
   EPending = 0;
 }

 uint32 Pipe_ID;
 uint32 Pipe_IF;

 enum
 {
  EXCEPTION_POWERON = 0,// Power-on
  EXCEPTION_RESET,	// "Manual" reset
  EXCEPTION_ILLINSTR,	// General illegal instruction
  EXCEPTION_ILLSLOT,	// Slot illegal instruction
  EXCEPTION_CPUADDR,	// CPU address error
  EXCEPTION_DMAADDR,	// DMA Address error
  EXCEPTION_NMI,	// NMI
  EXCEPTION_BREAK,	// User break
  EXCEPTION_TRAP,	// Trap instruction
  EXCEPTION_INT,	// Interrupt
 };

 enum
 {
  VECNUM_POWERON   =  0,	// Power-on
  VECNUM_RESET     =  2,	// "Manual" reset
  VECNUM_ILLINSTR  =  4,	// General illegal instruction
  VECNUM_ILLSLOT   =  6,	// Slot illegal instruction
  VECNUM_CPUADDR   =  9,	// CPU address error
  VECNUM_DMAADDR   = 10,	// DMA Address error
  VECNUM_NMI	   = 11,	// NMI
  VECNUM_BREAK     = 12,	// User break

  VECNUM_TRAP_BASE = 32,	// Trap instruction
  VECNUM_INT_BASE  = 64,	// Interrupt
 };

 enum
 {
  EPENDING_IVECNUM_SHIFT = 8,	// 8 bits
  EPENDING_E_SHIFT = 16,	// 8 bits
  EPENDING_IPRIOLEV_SHIFT = 28	// 4 bits
 };

 template<bool DebugMode>
 uint32 Exception(const unsigned exnum, const unsigned vecnum);

 //
 //
 //
 uint32 IBuffer;
 uint32 JitDummy;		// Takes what the recompiled code stores for registers that hold nothing. Has to follow the others.

 uint32 (ECH_FASTCALL *MRFPI[8])(uint32 A);

 uint8 (ECH_FASTCALL *MRFP8[8])(uint32 A);
 uint16 (ECH_FASTCALL *MRFP16[8])(uint32 A);
 uint32 (ECH_FASTCALL *MRFP32[8])(uint32 A);

 void (ECH_FASTCALL *MWFP8[8])(uint32 A, uint8);
 void (ECH_FASTCALL *MWFP16[8])(uint32 A, uint16);
 void (ECH_FASTCALL *MWFP32[8])(uint32 A, uint32);

 //
 //
 // Cache:
 //
 //
 // Up here for the recompiled code, which reaches the first 4 or 16 KiB of this; what they are is explained further below.
 bool IdleTaint;		// Set by anything a replayed loop must not do (bus access, writes, exceptions, external calls, ...).
 alignas(2) bool IdleVirtual;	// These two are looked at together.
 bool IdleRecording;
 uint32 IdlePC;
 uint32 IdleCountdown;
 sscpu_timestamp_t IdleSyncTS;	// virtual mode: caught up to the first step boundary at or after this
 sscpu_timestamp_t IdleLimit;	// first timestamp at which a replayed step could observe an FRT/WDT event
 sscpu_timestamp_t FRT_WDT_NextTS;
 uint32 DMA_PenaltyKludgeAccum;
 uint32 JitTarget;
 // Where the recompiled code can go on in the middle of a block, or null. Cleared by everybody who changes the registers.
 const uint32* JitResume;
 // Interrupted in the middle of a block, with everything still as the code had it in the registers of the host: the fields above
 // are only right again after JitSync(). where: null if it is not so.
 struct alignas(16) JitRaw
 {
  uint32 regs[8];
  int32 ts, ma;
  const uint32* where;
 };
 JitRaw JitState;
 const uint32* JitLater;	// The same place after that. Cleared together with JitResume.
 INLINE void JitForget(void) { JitResume = nullptr; JitLater = nullptr; JitState.where = nullptr; }
 void JitSettle(void);
 template<unsigned which>
 void StepOne(void);	// One instruction, by the interpreter
 INLINE void JitSync(void)
 {
  if(ECH_UNLIKELY(JitState.where != nullptr))
   JitSettle();
 }

 // The slave ahead of its time; see below. Here, because the recompiled code can only reach so far.
 enum { AHEAD_MAX_CYCLES = 128 };
 alignas(2) bool AheadOn;	// The bus is out of bounds.
 uint8 JitNoStore;		// Writes have to go the slow way. (These two are looked at together, as well.)
 uint8 AheadLRUCount;
 alignas(8) uint32 AheadState[32];		// R ... IBuffer, and one that does not matter
 struct { uint8 set, LRU; } AheadLRU[AHEAD_MAX_CYCLES + 8];	// what the cache had there before
 JitRaw JitAhead;		// goes with AheadState

 struct alignas(128) CacheEntry
 {
  // Rather than have separate validity bits, we're putting an INvalidity bit(invalid when =1)
  // in the upper bit of the Tag variables.
  uint32 Tag[4];
  uint8 LRU;
  alignas(4) uint8 Data[4][16];
  uint8 Pad[128 - 84];	// The recompiled code reaches an entry with a shift.
 } Cache[64];

 uint8 CCR;
 uint32 CacheReadEnd;	// Set by SetCCR(): addresses below it may be read from the cache without a call.

 void SetCCR(uint8 V);
 enum { CCR_CE = 0x01 };	// Cache Enable
 enum { CCR_ID = 0x02 };	// Instruction Replacement Disable
 enum { CCR_OD = 0x04 };	// Data Replacement Disable
 enum { CCR_TW = 0x08 };	// Two-Way Mode
 enum { CCR_CP = 0x10 };	// Cache Purge
 enum { CCR_W0 = 0x40 };	//
 enum { CCR_W1 = 0x80 };	//
 void AssocPurge(const uint32 A);

 template<typename T>
 void Write_UpdateCache(uint32 A, T V);
 //
 // End cache stuff
 //

 //
 //
 // Interrupt controller registers and related state
 //
 // 
 void INTC_Reset(void) ECH_COLD;

 bool NMILevel;
 uint8 IRL;

 uint16 IPRA;
 uint16 IPRB;
 uint16 VCRWDT;
 uint16 VCRA;
 uint16 VCRB;
 uint16 VCRC;
 uint16 VCRD;
 uint16 ICR;

 //
 //
 //
 struct
 {
  uint16 BCR1;
  uint8 BCR2;
  uint16 WCR;
  uint16 MCR;

  uint8 RTCSR;
  uint8 RTCSRM;
  uint8 RTCNT;
  uint8 RTCOR;
 } BSC;

 //
 //
 //
 uint8 SBYCR;
 bool Standby;

 //
 //
 // Free-running timer registers and related state
 //
 //
 struct
 {
  sscpu_timestamp_t lastts;	// Internal timestamp related.

  bool FTI;
  bool FTCI;

  uint16 FRC;
  uint16 OCR[2];
  uint16 FICR;
  uint8 TIER;
  uint8 FTCSR;
  uint8 FTCSRM;	// Bits set to 1 like FTCSR, but unconditionally reset all bits to 0 on FTCSR read.
  uint8 TCR;
  uint8 TOCR;
  uint8 RW_Temp;
 } FRT;

 void FRT_Reset(void) ECH_COLD;

 void FRT_CheckOCR(void);
 void FRT_ClockFRC(void);

 void FRT_WDT_Update(void);
 void FRT_WDT_Recalc_NET(void);
 uint32 FRT_WDT_ClockDivider;

 //
 //
 // Watchdog timer registers and related state.
 //
 //
 struct
 {
  uint8 WTCSR;	// We don't let a CPU program set bit3 to 1, but we do set bit3 to 1 as part of the standby NMI recovery process(for internal use).
  uint8 WTCSRM;
  uint8 WTCNT;
  uint8 RSTCSR;
  uint8 RSTCSRM;
 } WDT;

 void WDT_Reset(bool from_internal_wdt) ECH_COLD;	// Reset-reset only, NOT standby reset!
 void WDT_StandbyReset(void) ECH_COLD;

 //
 // DMA unit registers and related state
 //
 bool DMA_RunCond(unsigned ch);
 bool DMA_InBurst(void);
 void DMA_CheckEnterBurstHack(void);
 void DMA_DoTransfer(unsigned ch);
 sscpu_timestamp_t DMA_Update(sscpu_timestamp_t);	// Takes/return external timestamp
 void DMA_StartSG(void);

 void DMA_RecalcRunning(void);
 void DMA_BusTimingKludge(void);

 const unsigned event_id_dma;
 sscpu_timestamp_t dma_lastts;	// External SH7095_mem_timestamp related.

 int32 DMA_ClockCounter;
 int32 DMA_SGCounter;	// When negative, smaller granularity scheduling for DMA_Update()
 bool DMA_RoundRobinRockinBoppin;

 uint32 DMA_PenaltyKludgeAmount;

 struct
 {
  uint32 SAR;
  uint32 DAR;
  uint32 TCR;	// 24-bit, value of 0 = 2^24 tranfers
  uint16 CHCR;
  uint16 CHCRM;
  uint8 VCR;
  uint8 DRCR;
 } DMACH[2];

 uint8 DMAOR;
 uint8 DMAORM;


 //
 //
 // Division unit registers and related state
 //
 //
 void DIVU_S32_S32(void);
 void DIVU_S64_S32(void);

 sscpu_timestamp_t divide_finish_timestamp;
 uint32 DVSR;
 uint32 DVDNT;
 uint32 DVDNTH;
 uint32 DVDNTL;
 uint32 DVDNTH_Shadow;
 uint32 DVDNTL_Shadow;
 uint16 VCRDIV;
 uint8 DVCR;

 struct
 {
  uint8 SMR;	// Mode
  uint8 BRR;	// Bit rate
  uint8 SCR;	// Control
  uint8 TDR;	// Transmit data
  uint8 SSR, SSRM;	// Status
  uint8 RDR;	// Receive data

  uint8 RSR;	// Receive shift register
  uint8 TSR;	// Transmit shift register
 } SCI;

 void SCI_Reset(void) ECH_COLD;

 const char* const cpu_name;

 //
 //
 //
 bool ExtHalt;

 uint8 (*const ExIVecFetch)(void);
 uint8 GetPendingInt(uint8*);
 void RecalcPendingIntPEX(void);

 template<bool EmulateICache, bool DebugMode>
 INLINE void FetchIF(bool ForceIBufferFill);

 template<bool EmulateICache, bool DebugMode, bool DelaySlot, bool IntPreventNext, bool SkipFetchIF>
 void DoIDIF_Real(void);

 template<typename T, bool BurstHax>
 T ExtBusRead(uint32 A);

 template<typename T>
 void ExtBusWrite(uint32 A, T V);

 template<typename T>
 void OnChipRegWrite(uint32 A, uint32 V);

 template<typename T>
 T OnChipRegRead(uint32 A);

 template<typename T, unsigned region, bool CacheEnabled, bool TwoWayMode, bool IsInstr, bool CacheBypassHack>
 T MemReadRT(uint32 A);

 template<typename T>
 T MemRead(uint32 A);

 template<typename T, unsigned region, bool CacheEnabled>
 void MemWriteRT(uint32 A, T V);

 template<typename T>
 void MemWrite(uint32 A, T V);


 template<unsigned which, bool EmulateICache, int DebugMode, bool delayed>
 INLINE void Branch(uint32 target);

 template<unsigned which, bool EmulateICache, int DebugMode, bool delayed>
 INLINE void CondRelBranch(bool cond, uint32 disp);


 template<unsigned which, bool EmulateICache, int DebugMode>
 INLINE void UCDelayBranch(uint32 target);

 template<unsigned which, bool EmulateICache, int DebugMode>
 INLINE void UCRelDelayBranch(uint32 disp);

 //
 // Idle-loop virtualization (not saved in states; see IdleHit() in sh7095.inc).
 //
 // A CPU that keeps repeating an instruction sequence that touches nothing outside of its
 // registers, its cache and the FTCSR register (e.g. the slave polling FTCSR.ICF while it
 // waits for the master) has a state that is periodic in time: after P steps everything
 // except the time fields equals the state P steps earlier, and the live time fields moved
 // by exactly Delta cycles.  Such a loop is recorded once; afterwards the CPU is only told
 // how far it has to catch up (IdleSyncTS), and the real register state is rebuilt from
 // the recording when something outside the CPU looks at it, when the loop code is
 // written, or before the next FRT/WDT event.
 //
 struct IdleRec
 {
  uint32 R[16];
  uint32 PC, SR, GBR, VBR, MACH, MACL, PR;
  uint32 EPending, Pipe_ID, Pipe_IF, IBuffer;
  sscpu_timestamp_t TS[5];	// timestamp, MA_until, MM_until, write_finish_timestamp, divide_finish_timestamp
  uint8 FTCSR, FTCSRM;
  uint8 LRU[64];
 };
 enum { IDLE_MAX_STEPS = 48 };

 bool IdleHaveRec;
 bool IdleUniformInt;	// SR interrupt mask and EPending are the same at every recorded step
 bool IdleSnapValid;
 uint8 IdleMisses;
 uint8 IdleMoving;		// bit i set: TS[i] advances by IdleDelta every period
 uint32 IdleBackoff;
 sscpu_timestamp_t IdleLastHit;
 unsigned IdleSteps;		// steps recorded so far / period length in steps
 int32 IdleDelta;		// period length in cycles
 int32 IdleQ;			// materialized position: IdleQ periods + IdleR steps after IdleRecs[0]
 unsigned IdleR;

 IdleRec IdleSnap;
 IdleRec IdleRecs[IDLE_MAX_STEPS + 1];

 void IdleCapture(IdleRec* r) const;
 bool IdleSamePeriodic(const IdleRec& a, const IdleRec& b, int32* delta, uint8* moving) const;
 bool IdleMatches(const IdleRec& rec, int32 shift) const;
 void IdleReset(void);
 void IdleHit(void);
 void IdleRecord(void);
 void IdleMaterialize(void);
 void IdleTryResume(void);
 void IdleCodeWritten(void);
 sscpu_timestamp_t IdleEventLimit(void) const;
 bool IdleIntUnchanged(void);

 //
 // The master moves the bus time, so it is never virtual. A wait of its own is skipped instead: once
 // a loop is known to repeat exactly, whole periods are added to the time fields, up to the next
 // event. The loop may also read work RAM over the bus; as long as the slave does not run either,
 // only an event can change what it finds there. See IdleSkip() in sh7095.inc.
 //
 enum { IDLE_MAX_READS = 8 };

 struct IdleRead
 {
  const void* p;
  uint32 v;
  uint32 len;
 };

 IdleRead IdleReads[IDLE_MAX_READS];
 struct { const uint8* p; uint64 v; } IdleOps[IDLE_MAX_STEPS];	// the instruction words around every step, as they were fetched while recording
 uint16 IdleInstrs[IDLE_MAX_STEPS + 1];	// The instruction that was next at every step boundary while recording
 unsigned IdleReadCount;
 uint32 IdleCounters;		// bit n set: the loop only adds a constant to R[n], and nothing in it depends on R[n]
 uint32 IdleCounterStep[16];	// what a period adds to it
 uint32 IdleBusDB;		// SH7095_DB at the head of the loop
 uint32 IdleDBs[IDLE_MAX_STEPS + 1];	// and at every step boundary
 bool IdleFixedLRU;		// The loop leaves the LRU bits of the cache as they are.
 int32 IdleBusAhead;		// SH7095_mem_timestamp - timestamp there
 int32 IdleSnapDelta;
 bool IdleOnChip;		// The loop reads on-chip registers, which takes a different time at odd and even times.
 sscpu_timestamp_t IdleEffBase;
 uint8 IdleStepAt[128];		// the first of them at this time or later
 int32 IdleEffOffs[IDLE_MAX_STEPS + 1];	// effective time of every step boundary of the period

 bool IdleSameShifted(const IdleRec& a, const IdleRec& b, int32* delta, uint8* moving) const;
 bool IdleCheckCounters(const IdleRec& a, const IdleRec& b);
 void IdleNoteRead(uint32 A);
 bool IdleRecordStep(sscpu_timestamp_t eff_ts);
 bool IdlePollEmpty(void);

 // Will DMA_Update() only count, and want to be called again 128 cycles later, for as long as only simple instructions run?
 bool DMAQuiet(void);
 // It has, up to then.
 INLINE void DMAPassed(sscpu_timestamp_t et)
 {
  if(!ExtHalt)
   DMA_ClockCounter = std::min<int32>(DMA_ClockCounter + (uint32)(et - dma_lastts), 128);
  dma_lastts = et;
 }
 bool IdleQuietPolls(sscpu_timestamp_t eff_ts, sscpu_timestamp_t until, sscpu_timestamp_t target) const;
 sscpu_timestamp_t IdleBoundary(sscpu_timestamp_t eff_ts, sscpu_timestamp_t ts, int32* period = nullptr, unsigned* step = nullptr) const;
 void IdlePlace(const IdleRec& head, int32 period, unsigned step);
 bool IdleUntouched(const IdleRec& head, int32 period, unsigned step) const;
 bool IdleSameMemory(void) const;
 bool IdleReplayable(const IdleRec& cur) const;
 bool IdleSameBus(void) const;
 void IdleSearch(const IdleRec& cur, sscpu_timestamp_t eff_ts);
 void IdleMiss(void);
 sscpu_timestamp_t IdleSkip(sscpu_timestamp_t eff_ts);

 //
 // The slave does not stop where the master stands (not saved in states). It goes on with instructions
 // that only work on its registers and its cache, which nobody can see from outside, and waits before the
 // first one that does more until its turn comes. The two then change places far less often. Whoever looks
 // at its state or changes it meanwhile (IdleExtGuard) first gets it back to where it would have been:
 // the state at the start is restored, and the instructions up to that time are executed again.
 //

 void AheadStart(void);
 void AheadBack(void);
 bool AheadIntUnchanged(void);

 // Any instruction of a loop will do as its head. In the middle of a recompiled block it is the first one of that block (its
 // address is kept in front of the place to go on), so that the block does not have to end in between.
 uint32 IdleHead(void) const;

 // Called after every event: takes the current PC as the head of a possible loop now and then.
 INLINE void IdleArm(void)
 {
  if(ECH_LIKELY(--IdleCountdown))
   return;

  IdleCountdown = IdleBackoff;

  if(IdleRecording || (IdlePC != ~0U && (timestamp - IdleLastHit) < 2048))
   return;

  IdlePC = IdleHead();
  IdleSnapValid = false;
  IdleHaveRec = false;
  IdleMisses = 0;
  IdleLastHit = timestamp;
 }

 INLINE void IdleTick(void)
 {
  if(ECH_UNLIKELY(!--IdleCountdown))
  {
   IdleCountdown = IdleBackoff;

   if(IdleRecording || (IdlePC != ~0U && (timestamp - IdleLastHit) < 2048))
    return;

   IdlePC = IdleHead();
   IdleSnapValid = false;
   IdleMisses = 0;
   IdleLastHit = timestamp;
  }
 }

 template<unsigned which>
 INLINE sscpu_timestamp_t StepNext(sscpu_timestamp_t ts);

 template<unsigned which>
 INLINE void StepSync(sscpu_timestamp_t ts);

 template<unsigned which>
 INLINE sscpu_timestamp_t StepFirst(void);

 template<typename T, bool ahead = false>
 INLINE bool CacheRead(uint32 A, T* V);

 template<typename T>
 INLINE void MemWriteInline(uint32 A, T V);

 INLINE void IdleVirtualSync(sscpu_timestamp_t until)
 {
  IdleSyncTS = until;

  if(ECH_UNLIKELY(until > IdleLimit))
   IdleMaterialize();
 }

 // Wraps external accesses to the CPU state. What the recompiled code has left in JitState stays there: nobody from outside looks
 // at the registers or at PC, only at the mask in SR, which this code never changes by itself.
 struct IdleExtGuard
 {
  SH7095* const cpu;
  const bool was_virtual;

  INLINE IdleExtGuard(SH7095* c) : cpu(c), was_virtual(c->IdleVirtual)
  {
   QuietNow();
   if(ECH_UNLIKELY(was_virtual))
    cpu->IdleMaterialize();
   else if(cpu->AheadOn)
    cpu->AheadBack();
  }

  INLINE ~IdleExtGuard()
  {
   cpu->IdleTaint = true;

   if(ECH_UNLIKELY(was_virtual))
    cpu->IdleTryResume();
  }
 };


 //
 //
 //
 //
 //
 //
 public:

 enum
 {
  // GSREG_PC_ID and GSREG_PC_IF are only valid when Step<true>() was called most recently(but they may be invalid
  // for a while after <false>, too...).
  GSREG_PC_ID = 0,
  GSREG_PC_IF,

  GSREG_PID,
  GSREG_PIF,

  GSREG_EP,

  GSREG_RPC,

  GSREG_R0,  GSREG_R1,  GSREG_R2,  GSREG_R3,  GSREG_R4,  GSREG_R5,  GSREG_R6,  GSREG_R7,
  GSREG_R8,  GSREG_R9,  GSREG_R10, GSREG_R11, GSREG_R12, GSREG_R13, GSREG_R14, GSREG_R15,

  GSREG_SR,
  GSREG_GBR,
  GSREG_VBR,

  GSREG_MACH,
  GSREG_MACL,
  GSREG_PR,
  //
  //
  //
  GSREG_NMIL,
  GSREG_IRL,
  GSREG_IPRA,
  GSREG_IPRB,
  GSREG_VCRWDT,
  GSREG_VCRA,
  GSREG_VCRB,
  GSREG_VCRC,
  GSREG_VCRD,
  GSREG_ICR,
  //
  //
  //
  GSREG_DVSR,
  GSREG_DVDNT,
  GSREG_DVDNTH,
  GSREG_DVDNTL,
  GSREG_DVDNTHS,
  GSREG_DVDNTLS,
  GSREG_VCRDIV,
  GSREG_DVCR,

  //
  //
  //
  GSREG_WTCSR,
  GSREG_WTCSRM,
  GSREG_WTCNT,
  GSREG_RSTCSR,
  GSREG_RSTCSRM,
  //
  //
  //
  GSREG_DMAOR,
  GSREG_DMAORM,

  GSREG_DMA0_SAR,
  GSREG_DMA0_DAR,
  GSREG_DMA0_TCR,
  GSREG_DMA0_CHCR,
  GSREG_DMA0_CHCRM,
  GSREG_DMA0_VCR,
  GSREG_DMA0_DRCR,

  GSREG_DMA1_SAR,
  GSREG_DMA1_DAR,
  GSREG_DMA1_TCR,
  GSREG_DMA1_CHCR,
  GSREG_DMA1_CHCRM,
  GSREG_DMA1_VCR,
  GSREG_DMA1_DRCR,

  GSREG_FRC,
  GSREG_OCR0,
  GSREG_OCR1,
  GSREG_FICR,
  GSREG_TIER,
  GSREG_FTCSR,
  GSREG_FTCSRM,
  GSREG_TCR,
  GSREG_TOCR,
  GSREG_RWT,
 };

 uint32 GetRegister(const unsigned id);
 void SetRegister(const unsigned id, const uint32 value) ECH_COLD;

 void CheckRWBreakpoints(void (*MRead)(unsigned len, uint32 addr), void (*MWrite)(unsigned len, uint32 addr)) const;
 private:
 bool CBH_Setting;
 uint32 PC_IF, PC_ID;	// Debug-related variables.
};

#endif
