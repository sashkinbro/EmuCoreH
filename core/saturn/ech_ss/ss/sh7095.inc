/******************************************************************************/
/* Mednafen Sega Saturn Emulation Module                                      */
/******************************************************************************/
/* sh7095.inc - Hitachi SH7095 Emulation
**  Copyright (C) 2015-2019 Mednafen Team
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

/*
   Instruction cache emulation shouldn't be enabled globally for all games until we resolve timestamp vs mem_timestamp issues
   in regards to bus contention and time sharing, or else emulated dual-CPU programs may run slower
   than they should and probably glitch out(and also until 5GHz desktop CPUs are the norm ;)).
*/

/*
 Emulation implementation notes/deficiencies:
	Cache multiple-way tag collisions (ostensibly an illegal condition) during reads/writes are not handled accurately.

	Overall timing is extremely approximate.

	DMA timing is very rough.  DMA burst mode probably isn't handled totally correctly, especially in
	relation to the other CPU and the SCU(is DMA burst mode even legal on the Saturn?).

	DMA channel bus priority handling is not correct(at least not for non-burst mode transfers).

	Misaligned memory accesses(that cause address errors) aren't emulated correctly(for
	future reference, there's a difference between how cache versus external bus is accessed
	for misaligned addresses, and perhaps a difference between 32-bit and 16-bit spaces as
	defined by the BSC too; and then there's misaligned OPM register access semantics...).

	Address errors occur one instruction too soon.

	SLEEP instruction, standby mode, and DMA burst stalls are handled by thoroughly (ab)using the 
	IF/ID pipeline emulation and opcode dispatch mechanism.

	Individual module clocking disabling functionality of SBYCR isn't handled.

	Interrupts are typically delayed by one instruction, but when the interrupt is handled,
	the current interrupt state is used instead of the previous interrupt state.
	This can result in the exception-handling pseudo-op code being called when there's
	no "current" exception to process, which is a quasi-error condition; there's code to log
	this condition and recover from it.  An SH-2 code sequence that can cause this condition
	if there's currently a pending/unacked interrupt:
		<interrupt-enabling instruction>
		<interrupt-acknowledging instruction>
	This cooouuuld turn out to be a problem, and if it does, it can be fixed by having two interrupt-pending variables,
	with one being copied to the other in DoIDIF().

	Instruction fetches don't go through the cache emulation, for performance reasons(getting the instruction fetches timed right
	versus the instruction data read/write would be critical, to avoid causing inaccurate cache miss patterns which could cause code
	to run slower than on the real thing, which is arguably worse than having it run faster).

	SCI, UBC, and BSC are mostly unemulated.
*/

// Address error exception order, sleep versus exceptions.

/*
 TODO: PC-relative addressing, uses instruction or data fetches?
*/

/*
 TODO: Make sure RecalcPendingIntPEX() is called in all places it needs to be called(which is arguably too many...).
*/

/*
 TODO: Penalize slave CPU external bus access if we ever figure out a solution to the timestamp vs mem_timestamp problem that doesn't murder
       performance.
*/

#ifdef MSB_FIRST
 #define NE32ASU8_IDX_ADJ(T, idx) (idx)
#else
 #define NE32ASU8_IDX_ADJ(T, idx) ( ((idx) & ~(sizeof(T) - 1)) ^ (4 - (sizeof(T))) )
#endif

SH7095::SH7095(const char* const name_arg, const unsigned event_id_dma_arg, uint8 (*exivecfn_arg)(void)) : event_id_dma(event_id_dma_arg), cpu_name(name_arg), ExIVecFetch(exivecfn_arg)
{
 Init(false);
}


template<unsigned which, typename T, unsigned region, bool CacheEnabled, bool TwoWayMode, bool IsInstr, bool CacheBypassHack>
static NO_INLINE ECH_FASTCALL T C_MemReadRT(uint32 A);

template<unsigned which, typename T, unsigned region, bool CacheEnabled>
static NO_INLINE ECH_FASTCALL void C_MemWriteRT(uint32 A, T V);

void SH7095::Init(const bool cbh)
{
 IdleReset();
 CBH_Setting = cbh;
 //
 #define MAHL_P(w, region) {									\
		  MRFP8[region]  = C_MemReadRT<w, uint8,  region, false, false, false, false>;	\
		  MRFP16[region] = C_MemReadRT<w, uint16, region, false, false, false, false>;	\
		  MRFP32[region] = C_MemReadRT<w, uint32, region, false, false, false, false>;	\
		  MRFPI[region]  = C_MemReadRT<w, uint32, region, false, false, true, false>;	\
		  MWFP8[region]  = C_MemWriteRT<w, uint8,  region, false>;	\
		  MWFP16[region] = C_MemWriteRT<w, uint16, region, false>;	\
		  MWFP32[region] = C_MemWriteRT<w, uint32, region, false>;	\
		  }

 #define MAHL(region)			\
		  if(this == &CPU[0])	\
		  { MAHL_P(0, region) }	\
		  else			\
		  { MAHL_P(1, region) }

 MAHL(1)
 MAHL(2)
 MAHL(3)
 MAHL(4)
 MAHL(5)
 MAHL(6)
 MAHL(7)

 #undef MAHL
 #undef MAHL_P
 //
 //
 //

 //
 // Initialize variables that won't be initialized elsewhere since they reflect the overall emulator timing state, or are cache variables
 // for signal inputs.
 //
 timestamp = 0;
 write_finish_timestamp = 0;
 divide_finish_timestamp = 0;
 FRT.lastts = 0;
 dma_lastts = 0;

 FRT.FTI = false;
 FRT.FTCI = false;
 IRL = 0;
 NMILevel = false;
 BSC.BCR1 &= 0x7FFF; //MD5Level = false;
 ExtHalt = false;

 TruePowerOn();
}

SH7095::~SH7095()
{

}

void SH7095::AdjustTS(int32 delta, bool force_set)
{
 if(IdleVirtual)
  IdleMaterialize();
 if(AheadOn)
  AheadBack();
 JitSync();
 IdleReset();

 if(force_set)
 {
  timestamp = delta;

  MA_until = delta;
  MM_until = delta;

  write_finish_timestamp = delta;
  divide_finish_timestamp = delta;

  FRT.lastts = delta;
  dma_lastts = delta;
 }
 else
 {
  if(!(timestamp & 0x40000000))
   timestamp += delta;

  if(!(MA_until & 0x40000000))
   MA_until += delta;

  if(!(MM_until & 0x40000000))
   MM_until += delta;

  if(!(write_finish_timestamp & 0x40000000))
   write_finish_timestamp += delta;

  if(!(divide_finish_timestamp & 0x40000000))
   divide_finish_timestamp += delta;

  FRT.lastts += delta;
  dma_lastts += delta;
 }

 FRT_WDT_ClockDivider &= 0x00FFFFFF;
 FRT_WDT_Recalc_NET();
}

//
// Initialize everything for determinism, especially state left "undefined" by reset/power exception handling.
//
void SH7095::TruePowerOn(void)
{
 if(IdleVirtual)
  IdleMaterialize();
 IdleReset();

 for(unsigned i = 0; i < 16; i++)
  R[i] = 0;

 PC = 0;

 SR = 0;
 GBR = 0;
 VBR = 0;

 MACH = 0;
 MACL = 0;
 PR = 0;

 EPending = 0;
 Pipe_ID = 0;
 Pipe_IF = 0;

 PC_IF = PC_ID = 0;

 memset(Cache, 0, sizeof(Cache));
 CCR = 0;

 MA_until = 0;
 MM_until = 0;
 //
 //
 //
 IPRA = 0;
 IPRB = 0;
 VCRWDT = 0;
 VCRA = 0;
 VCRB = 0;
 VCRC = 0;
 VCRD = 0;
 ICR = 0;

 //
 //
 //
 FRT.FRC = 0;
 FRT.OCR[0] = FRT.OCR[1] = 0;
 FRT.FICR = 0;
 FRT.TIER = 0;
 FRT.FTCSR = 0;
 FRT.FTCSRM = 0;
 FRT.TCR = 0;
 FRT.TOCR = 0;
 FRT.RW_Temp = 0;

 FRT_WDT_ClockDivider = 0;

 WDT.WTCSR = 0;
 WDT.WTCSRM = 0;
 WDT.WTCNT = 0;
 WDT.RSTCSR = 0;
 WDT.RSTCSRM = 0;

 FRT_WDT_Recalc_NET();
 //
 //
 //
 DMA_ClockCounter = 0;
 DMA_SGCounter = 0;
 DMA_RoundRobinRockinBoppin = 0;
 DMA_PenaltyKludgeAmount = 0;
 DMA_PenaltyKludgeAccum = 0;
 memset(DMACH, 0, sizeof(DMACH));
 DMAOR = 0;
 DMAORM = 0;
 DMA_RecalcRunning();
 //
 //
 //
 DVSR = 0;
 DVDNT = 0;
 DVDNTH = 0;
 DVDNTL = 0;
 DVDNTH_Shadow = 0;
 DVDNTL_Shadow = 0;
 VCRDIV = 0;
 DVCR = 0;
 //
 //
 //
}





// de=1, dme=1, te=0, nmif=0, ae=0
INLINE bool SH7095::DMA_RunCond(unsigned ch)
{
 return ((DMAOR & 0x07) == 0x01) && ((DMACH[ch].CHCR & 0x03) == 0x01);
}

bool SH7095::DMA_InBurst(void)
{
 if((DMAOR & 0x08) && DMA_RunCond(0) && DMA_RunCond(1))
  return ((DMACH[0].CHCR | DMACH[1].CHCR) & 0x10);

 if(DMA_RunCond(0))
  return (DMACH[0].CHCR & 0x10);
 else if(DMA_RunCond(1))
  return (DMACH[1].CHCR & 0x10);

 return false;
}

void SH7095::DMA_CheckEnterBurstHack(void)
{
 if(DMA_InBurst())
  SetPEX(PEX_PSEUDO_DMABURST);
}


// RecalcPendingIntPEX() will be called higher up, at the end of DMA_Update()
//
// Call SH7095_Bus* directly instead of through ExtBusRead, at least until we can work
// out all this disparate timestamp nonsense properly(maybe around the time we add proper bus controller emulation? ;)).
//
INLINE void SH7095::DMA_DoTransfer(unsigned ch)
{
 static const int8 ainc[3][4] = 
 {
  { 0, 1, -1, -1 },
  { 0, 2, -2, -2 },
  { 0, 4, -4, -4 },
 };
 const unsigned ts = (DMACH[ch].CHCR >> 10) & 3;
 const unsigned sm = (DMACH[ch].CHCR >> 12) & 3;
 const unsigned dm = (DMACH[ch].CHCR >> 14) & 3;
 uint32 sar = DMACH[ch].SAR;
 uint32 dar = DMACH[ch].DAR;
 uint32 tcr = DMACH[ch].TCR;

 switch(ts)
 {
  case 0x00:	// 8-bit
	{
	 uint8 buffer;

	 buffer = SH7095_BusRead<uint8>(sar & 0x07FFFFFF, false, &DMA_ClockCounter);
	 SH7095_BusWrite<uint8>(dar & 0x07FFFFFF, buffer, false, &DMA_ClockCounter);

	 sar += ainc[0][sm];
 	 dar += ainc[0][dm];
	 tcr = (tcr - 1) & 0xFFFFFF;
	}
	break;

  case 0x01:	// 16-bit
	{
	 uint16 buffer;

	 buffer = SH7095_BusRead<uint16>(sar & 0x07FFFFFE, false, &DMA_ClockCounter);
	 SH7095_BusWrite<uint16>(dar & 0x07FFFFFE, buffer, false, &DMA_ClockCounter);

	 if(ECH_UNLIKELY((sar | dar) & 0x1))
	 {
	  DMAOR |= 4;
	  DMAORM |= 4;
	  DMA_RecalcRunning();
	  SetPEX(PEX_DMAADDR);
	 }

	 sar += ainc[1][sm];
 	 dar += ainc[1][dm];
	 tcr = (tcr - 1) & 0xFFFFFF;
	}
	break;

  case 0x02:	// 32-bit
	{
	 uint32 buffer;

	 buffer = SH7095_BusRead<uint32>(sar & 0x07FFFFFC, false, &DMA_ClockCounter);
	 SH7095_BusWrite<uint32>(dar & 0x07FFFFFC, buffer, false, &DMA_ClockCounter);

	 if(ECH_UNLIKELY((sar | dar) & 0x3))
	 {
	  DMAOR |= 4;
	  DMAORM |= 4;
          DMA_RecalcRunning();
	  SetPEX(PEX_DMAADDR);
	 }

	 sar += ainc[2][sm];
 	 dar += ainc[2][dm];
	 tcr = (tcr - 1) & 0xFFFFFF;
	}
	break;

  case 0x03:	// 4 * 32-bit, a mess...
	{
	 uint32 buffer[4];

	 if(ECH_UNLIKELY((sar | dar) & 0x3))
	 {
	  DMAOR |= 4;
	  DMAORM |= 4;
	  DMA_RecalcRunning();
	  SetPEX(PEX_DMAADDR);
	 }

	 for(unsigned i = 0; i < 4; i++)
	 {
	  buffer[i] = SH7095_BusRead<uint32>((sar + (i << 2)) & 0x07FFFFFC, (bool)i, &DMA_ClockCounter);
	 }

	 sar += 0x10;

	 for(unsigned i = 0; i < 4; i++)
	 {
	  SH7095_BusWrite<uint32>(dar & 0x07FFFFFC, buffer[i], false, &DMA_ClockCounter);
	  dar += ainc[2][dm];
	  tcr = (tcr - 1) & 0xFFFFFF;
	  if(ECH_UNLIKELY(!tcr))
	   break;
	 }
	}
	break;
 }

 if(!tcr)
 {
  DMACH[ch].CHCR |= 2;
  DMACH[ch].CHCRM |= 2;
  DMA_RecalcRunning();
 }

 DMACH[ch].SAR = sar;
 DMACH[ch].DAR = dar;
 DMACH[ch].TCR = tcr;
}

sscpu_timestamp_t SH7095::DMA_Update(sscpu_timestamp_t et)
{
 //
 // Virtualized idle loop and no transfer to do: the update below only advances the DMA
 // counters and would leave the pending-interrupt state as it is, so do just that.
 //
 // The same for a slave that is ahead of its time.
 //
 if((IdleVirtual | AheadOn) && (ExtHalt || (!DMA_RunCond(0) && !DMA_RunCond(1) && (IdleVirtual ? IdleIntUnchanged() : AheadIntUnchanged()))))
 {
  if(ExtHalt)
  {
   dma_lastts = et;
   return dma_lastts + 128;
  }

  const uint32 clocks = et - dma_lastts;
  dma_lastts = et;
  DMA_ClockCounter += clocks;
  DMA_SGCounter += clocks;
  DMA_ClockCounter = std::min<int32>(DMA_ClockCounter, 128);
  DMA_SGCounter = std::min<int32>(DMA_SGCounter, 0);

  return dma_lastts + ((DMA_SGCounter < 0) ? 32 : 128);
 }

 // With nothing to transfer, all it can change for a waiting master is EPending, which IdleSkip() compares.
 struct TaintKeeper
 {
  SH7095* const cpu;
  const bool clean;

  ~TaintKeeper() { if(clean) cpu->IdleTaint = false; }
 } keeper = { this, this == &CPU[0] && !IdleTaint && !ExtHalt && !DMA_RunCond(0) && !DMA_RunCond(1) };

 IdleExtGuard ig(this);

 if(ECH_UNLIKELY(ExtHalt))
 {
  dma_lastts = et;
  return dma_lastts + 128;
 }
 else
 {
  uint32 clocks = et - dma_lastts;
  dma_lastts = et;

  //
  //
  //
  bool rr = DMA_RoundRobinRockinBoppin;

  DMA_ClockCounter += clocks;
  DMA_SGCounter += clocks;

  if(DMAOR & 0x08) 	// Round robin
  {
   while(DMA_RunCond(0) || DMA_RunCond(1))
   {
    if(DMA_RunCond(rr))
    {
     if(DMA_ClockCounter <= 0)
      goto TimeOver;

     DMA_DoTransfer(rr);
    }
    rr = !rr;
   }
  }
  else	// ch 0 > ch1
  {
   while(DMA_RunCond(0))
   {
    if(DMA_ClockCounter <= 0)
     goto TimeOver;

    DMA_DoTransfer(0);
   }

   while(DMA_RunCond(1))
   {
    if(DMA_ClockCounter <= 0)
     goto TimeOver;

    DMA_DoTransfer(1);
   }
  }
  //
  //
  //
  TimeOver:;

  DMA_RoundRobinRockinBoppin = rr;
  DMA_ClockCounter = std::min<int32>(DMA_ClockCounter, 128);
  DMA_SGCounter = std::min<int32>(DMA_SGCounter, 0);

  DMA_CheckEnterBurstHack();
  RecalcPendingIntPEX();	// TODO: conditionalize(or make RecalcPendingIntPEX() less expensive).
 }

 return dma_lastts + ((DMA_SGCounter < 0) ? 32 : 128);
}

// DMA_StartSG() must be paired with a DMA_Update(SH7095_mem_timestamp) somewhere before.
void SH7095::DMA_StartSG(void)
{
 DMA_SGCounter = DMA_ClockCounter - 128;
 SS_SetEventNT(&events[event_id_dma], SH7095_mem_timestamp + 32);	// fixed + 32, don't evaluate DMA_SGCounter here.

 DMA_CheckEnterBurstHack();
}

// Must be called after DMACH[0].CHCR or DMACH[1].CHCR or DMAOR changes.
INLINE void SH7095::DMA_RecalcRunning(void)
{
 DMA_PenaltyKludgeAmount = 0;

 if(DMA_RunCond(0) || DMA_RunCond(1))
  DMA_PenaltyKludgeAmount = 18;

 JitNoStore = DMA_PenaltyKludgeAmount;
}

INLINE void SH7095::DMA_BusTimingKludge(void)
{
 timestamp += DMA_PenaltyKludgeAccum;
 DMA_PenaltyKludgeAccum = 0;
}


//
//
//
void NO_INLINE SH7095::FRT_Reset(void)
{
 FRT.FRC = 0x00;
 FRT.OCR[0] = FRT.OCR[1] = 0x00;
 FRT.FICR = 0x00;
 FRT.TIER = 0x00;
 FRT.FTCSR = 0x00;
 FRT.FTCSRM = 0x00;
 FRT.TCR = 0x00;
 FRT.TOCR = 0x00;
 FRT.RW_Temp = 0x00;	// Reset or not?

 FRT_WDT_Recalc_NET();
 RecalcPendingIntPEX();
}

INLINE void SH7095::FRT_CheckOCR(void)
{
 if(FRT.FRC == FRT.OCR[0]) // OCRA
 {
  if(FRT.FTCSR & 0x0001)
   FRT.FRC = 0;

  if(!(FRT.FTCSR & 0x08))
  {
   FRT.FTCSR |= 0x08;
   FRT.FTCSRM |= 0x08;
   RecalcPendingIntPEX();
  }
 }

 if(FRT.FRC == FRT.OCR[1]) // OCRB
 {
  if(!(FRT.FTCSR & 0x04))
  {
   FRT.FTCSR |= 0x04;
   FRT.FTCSRM |= 0x04;
   RecalcPendingIntPEX();
  }
 }
}

INLINE void SH7095::FRT_ClockFRC(void)
{
 FRT.FRC++;
 if(!FRT.FRC)
 {
  if(!(FRT.FTCSR & 0x02))
  {
   FRT.FTCSR |= 0x02;	// OVF
   FRT.FTCSRM |= 0x02;
   RecalcPendingIntPEX();
  }
 }
 //
 //
 //
 FRT_CheckOCR();
}


static const uint8 wdt_cstab[8] = { 1, /**/ 6, 7, 8, 9, 10, /**/ 12, 13 };

//
// Call after:
//	WDT.WTCSR, WDT.WTCNT, FRT.TCR, FRT.OCR[0], FRT.OCR[1] changes due to register write or similar.
//	timestamp >= FRT_WDT_NextTS (after call to FRT_WDT_Update())
//
void SH7095::FRT_WDT_Recalc_NET(void)
{
 int32 rt = 1000;

 if((FRT.TCR & 0x3) != 0x3)	// when == 3, count on rising edge of external clock(not handled here).
 {
  const uint32 frt_clockshift = 3 + ((FRT.TCR & 0x3) << 1);	// /8, /32, /128, count at falling edge
  int32 next_frc = 0x10000;

  if(FRT.OCR[0] > FRT.FRC)
   next_frc = FRT.OCR[0];

  if(FRT.OCR[1] > FRT.FRC)
   next_frc = FRT.OCR[1];

  rt = ((next_frc - FRT.FRC) << frt_clockshift) - (FRT_WDT_ClockDivider & ((1 << frt_clockshift) - 1));
 }

 if(WDT.WTCSR & 0x28)	// TME(0x20) and internal use standby NMI recover bit(0x08)
 {
  const unsigned wdt_clockshift = wdt_cstab[WDT.WTCSR & 0x7];
  int32 wdt_rt;

  wdt_rt = ((0x100 - WDT.WTCNT) << wdt_clockshift) - (FRT_WDT_ClockDivider & ((1 << wdt_clockshift) - 1));
  rt = std::min<int32>(rt, wdt_rt);
 }

 assert(rt > 0);

 FRT_WDT_NextTS = (uint32)timestamp + rt;	// The time of a CPU that is off is 0x7FFFFFFF.
}

void SH7095::FRT_WDT_Update(void)
{
 assert(timestamp >= FRT.lastts);

 uint32 clocks = timestamp - FRT.lastts;

 FRT.lastts = timestamp;

 //
 // 
 //
 const uint32 PreAddCD = FRT_WDT_ClockDivider;
 FRT_WDT_ClockDivider += clocks;

 if((FRT.TCR & 0x3) != 0x3)	// when == 3, count on rising edge of external clock(not handled here).
 {
  const uint32 frt_clockshift = 3 + ((FRT.TCR & 0x3) << 1);	// /8, /32, /128, count at falling edge
  uint32 divided_clocks = (FRT_WDT_ClockDivider >> frt_clockshift) - (PreAddCD >> frt_clockshift);

  //
  // Clock FRC in bulk: only the ticks that make FRC wrap to 0 or reach OCRA/OCRB have side
  // effects (FRT_ClockFRC() does nothing else), so skip straight to the next such tick.
  //
  while(divided_clocks > 0)
  {
   const uint32 frc = FRT.FRC;
   uint32 d = ((0x0000 - frc - 1) & 0xFFFF) + 1;
   d = std::min<uint32>(d, ((FRT.OCR[0] - frc - 1) & 0xFFFF) + 1);
   d = std::min<uint32>(d, ((FRT.OCR[1] - frc - 1) & 0xFFFF) + 1);

   if(d > divided_clocks)
   {
    FRT.FRC = frc + divided_clocks;
    break;
   }
   FRT.FRC = frc + d - 1;
   FRT_ClockFRC();
   divided_clocks -= d;
  }
 }

 // WDT:
 if(WDT.WTCSR & 0x28)	// TME(0x20) and internal use standby NMI recover bit(0x08)
 {
  const unsigned wdt_clockshift = wdt_cstab[WDT.WTCSR & 0x7];
  uint32 divided_clocks = (FRT_WDT_ClockDivider >> wdt_clockshift) - (PreAddCD >> wdt_clockshift);
  uint32 tmp_counter = WDT.WTCNT;

  tmp_counter += divided_clocks;
  WDT.WTCNT = tmp_counter;
  //
  //
  if(ECH_UNLIKELY(tmp_counter >= 0x100))
  {
   if(ECH_UNLIKELY(WDT.WTCSR & 0x08))
   {
    Standby = false;
    WDT.WTCNT = 0x00;
    WDT.WTCSR &= ~0x08;
   }
   else if(ECH_UNLIKELY(WDT.WTCSR & 0x40))	// Watchdog timer mode
   {
    WDT.RSTCSR |= 0x80;

    WDT.WTCNT = 0;
    WDT.WTCSR = 0;

    if(WDT.RSTCSR & 0x40)	// RSTE
     Reset(!(WDT.RSTCSR & 0x20), true);
   }
   else
   {
    if(!(WDT.WTCSR & 0x80))
    {
     WDT.WTCSR |= 0x80;
     WDT.WTCSRM |= 0x80;
     RecalcPendingIntPEX();
    }
   }
  }
 }
}

void SH7095::SetFTI(bool state)
{
 IdleExtGuard ig(this);

 FRT_WDT_Update();
 //
 //
 bool prev = FRT.FTI;
 FRT.FTI = state;

 if((prev ^ state) & (prev ^ (FRT.TCR >> 7)))
 {

  FRT.FICR = FRT.FRC;
  if(!(FRT.FTCSR & 0x80))
  {
   FRT.FTCSR |= 0x80;
   FRT.FTCSRM |= 0x80;
  }
  RecalcPendingIntPEX();
 }
}

void SH7095::SetFTCI(bool state)
{
 IdleExtGuard ig(this);

 bool prev = FRT.FTCI;
 FRT.FTCI = state;

 if((FRT.TCR & 0x3) == 0x3)
 {
  if(!prev && state)
   FRT_ClockFRC();
 }
}

void NO_INLINE SH7095::WDT_Reset(bool from_internal_wdt)
{
 WDT.WTCSR = 0x00;
 WDT.WTCSRM = 0x00;

 WDT.WTCNT = 0x00;

 if(!from_internal_wdt)
 {
  WDT.RSTCSR = 0x00;
  WDT.RSTCSRM = 0x00;
 }

 FRT_WDT_Recalc_NET();
 RecalcPendingIntPEX();
}

void NO_INLINE SH7095::WDT_StandbyReset(void)
{
 WDT.WTCSR &= 0x1F;
 WDT.WTCSRM &= 0x1F;

 WDT.RSTCSR = 0x00;
 WDT.RSTCSRM = 0x00;

 FRT_WDT_Recalc_NET();
 RecalcPendingIntPEX();
}

//
//
//
//
//

static INLINE uint64 DIVU64_Partial(uint64 dividend, uint32 divisor)
{
 bool M, Q;

 Q = dividend >> 63;
 M = divisor >> 31;

 for(unsigned x = 0; x < 3; x++)
 {
	if(!(Q ^ M))
	 dividend -= (uint64)divisor << 32;
	else
	 dividend += (uint64)divisor << 32;

	Q = dividend >> 63;
        dividend <<= 1;
	dividend |= Q ^ 1 ^ M;
 }

 return dividend;
}

INLINE void SH7095::DIVU_S32_S32(void)
{
 if(!DVSR)
 {
  divide_finish_timestamp = MA_until + 2 + 6;

  DVCR |= 1;
  RecalcPendingIntPEX();

  DVDNTH = (int32)DVDNT >> 29;

  if(!(DVCR & 2))
   DVDNT = DVDNTL = 0x7FFFFFFFU + ((int32)DVDNT < 0);
  else
   DVDNT = DVDNTL = (DVDNT << 3) | (((int32)~DVDNT >> 31) & 7);
 }
 else
 {
  divide_finish_timestamp = MA_until + 1 + 39;

  if(DVSR == 0xFFFFFFFF && DVDNTL == 0x80000000)
  {
   DVDNT = DVDNTL = 0x80000000;
   DVDNTH = 0;
  }
  else
  {
   DVDNTH = (int32)DVDNTL % (int32)DVSR;
   DVDNT = DVDNTL = (int32)DVDNTL / (int32)DVSR;
  }
 }
 DVDNTH_Shadow = DVDNTH;
 DVDNTL_Shadow = DVDNTL;
}

INLINE void SH7095::DIVU_S64_S32(void)
{
 const int32 divisor = DVSR;
 const int64 dividend = ((int64)DVDNTH << 32) | DVDNTL;
 int64 quotient;

 if(!divisor)
  goto Overflow;

 if((uint64)dividend == (1ULL << 63) && (uint32)divisor == ~(uint32)0)
  goto Overflow;

 quotient = dividend / divisor;

 if(quotient == 2147483648LL && divisor < 0 && (dividend % divisor) == 0)	// Ugh, maybe we should just implement it properly the long way...
  goto SkipOVCheck;

 if(quotient < -2147483647LL || quotient > 2147483647LL)
 {
  Overflow:
  divide_finish_timestamp = timestamp + 6;
  DVCR |= 1;
  RecalcPendingIntPEX();
  //
  uint64 tmp = DIVU64_Partial(dividend, divisor);
  DVDNTH = tmp >> 32;

  if(DVCR & 2)
   DVDNT = DVDNTL = tmp;
  else
   DVDNT = DVDNTL = 0x7FFFFFFFU + ((int32)((dividend >> 32) ^ divisor) < 0);	// Unsigned: 0x80000000 is one of the two results.
 }
 else
 {
  SkipOVCheck:
  divide_finish_timestamp = timestamp + 39;
  DVDNTH = dividend % divisor;
  DVDNT = DVDNTL = quotient;
 }
 DVDNTH_Shadow = DVDNTH;
 DVDNTL_Shadow = DVDNTL;
}

//
//
// Begin SCI
//
//
void SH7095::SCI_Reset(void)
{
 SCI.SMR = 0x00;
 SCI.BRR = 0xFF;
 SCI.SCR = 0x00;
 SCI.TDR = 0xFF;
 SCI.SSR = 0x84;
 SCI.SSRM = 0x00;
 SCI.RDR = 0x00;
 //
 SCI.RSR = 0x00;
 SCI.TSR = 0x00;

 RecalcPendingIntPEX();
}


//
//
// End SCI
//
//

//
// Misaligned/wrong-sized accesses aren't handled correctly, it's a mess, but probably doesn't matter.
//
template<typename T>
NO_INLINE void SH7095::OnChipRegWrite(uint32 A, uint32 V)
{
 IdleTaint = true;

 //SS_DBG(SS_DBG_SH2_REGW, "[%s] %zu-byte write to on-chip register area; address=0x%08x value=0x%08x\n", cpu_name, sizeof(T), A, V);

 if(A & 0x100)
 {
  if(sizeof(T) == 2)
   A &= 0xFE;
  else
   A &= 0xFC;

  if(sizeof(T) == 1)
  {
   SetPEX(PEX_CPUADDR);
   V |= (uint8)V << 8;
  }

  switch(A)
  {
   default:
	break;

   //
   // Division Unit registers
   // 
   case 0x20:
   case 0x00:
	DVSR = V;
	break;

   case 0x24:
   case 0x04:
	DVDNT = V;
	DVDNTL = V;
	DVDNTH = (int32)V >> 31;
	DIVU_S32_S32();
	break;

   case 0x28:
   case 0x08:
	DVCR = V & 0x3;
	break;

   case 0x2C:
   case 0x0C:
	VCRDIV = V;
	break;

   case 0x30:
   case 0x10:
	DVDNTH = V;
	break;

   case 0x34:
   case 0x14:
	DVDNTL = V;
	DIVU_S64_S32();
	break;

   // ?
   case 0x38:
   case 0x18:
	DVDNTH_Shadow = V;
	break;

   case 0x3C:
   case 0x1C:
	DVDNTL_Shadow = V;
	break;
   //
   //
   //

   //
   // DMA registers
   //
   case 0x80:
   case 0x90:
	DMACH[(A >> 4) & 1].SAR = V;
	break;

   case 0x84:
   case 0x94:
	DMACH[(A >> 4) & 1].DAR = V;
	break;

   case 0x88:
   case 0x98:
	DMACH[(A >> 4) & 1].TCR = V & 0xFFFFFF;
	break;

   case 0x8C:
   case 0x9C:
	DMA_Update(SH7095_mem_timestamp);
	{
	 const unsigned ch = (A >> 4) & 1;

	 DMACH[ch].CHCR = (V & ~2) | (DMACH[ch].CHCR & (V | DMACH[ch].CHCRM) & 2);
	}
	DMA_RecalcRunning();
	DMA_StartSG();
	RecalcPendingIntPEX();
	break;

   case 0xA0:
   case 0xA8:
	DMACH[(A >> 3) & 1].VCR = V;
	break;

   case 0xB0:
	DMA_Update(SH7095_mem_timestamp);
	DMAOR = (V & 0x9) | (DMAOR & (V | DMAORM) & 0x6);
	DMA_RecalcRunning();
	DMA_StartSG();
	break;

   //
   // BSC registers
   //
   case 0xE0:	// BCR1
	if(sizeof(T) == 4 && (V & 0xFFFF0000) == 0xA55A0000)
	{
 	 BSC.BCR1 = (BSC.BCR1 & 0x8000) | (V & 0x1FF7);

	}
	break;

   case 0xE4:	// BCR2
	if(sizeof(T) == 4 && (V & 0xFFFF0000) == 0xA55A0000)
	{
 	 BSC.BCR2 = V & 0xFC;

	}
	break;

   case 0xE8:	// WCR
	if(sizeof(T) == 4 && (V & 0xFFFF0000) == 0xA55A0000)
	{
 	 BSC.WCR = V & 0xFFFF;

	}
	break;

   case 0xEC:	// MCR
	if(sizeof(T) == 4 && (V & 0xFFFF0000) == 0xA55A0000)
	{
 	 BSC.MCR = V & 0xFEFC;

	}
	break;

   case 0xF0:	// RTCSR
	if(sizeof(T) == 4 && (V & 0xFFFF0000) == 0xA55A0000)
	{
 	 BSC.RTCSR = (V & 0x78) | (BSC.RTCSR & 0x80 & (V | ~BSC.RTCSRM));

	}
	break;

   case 0xF4:	// RTCNT
	if(sizeof(T) == 4 && (V & 0xFFFF0000) == 0xA55A0000)
	{
 	 BSC.RTCNT = V & 0xFF;

	}
	break;

   case 0xF8: // RTCOR
	if(sizeof(T) == 4 && (V & 0xFFFF0000) == 0xA55A0000)
	{
 	 BSC.RTCOR = V & 0xFF;

	}
	break;
  }
 }
 else
 {
  unsigned mask = 0xFFFF;
  unsigned shift = 0;

  if(sizeof(T) != 2)
  {
   shift = ((A & 1) ^ 1) << 3;
   mask = 0xFF << shift;

   if(sizeof(T) == 4)
    shift ^= 8;
  }

  if(sizeof(T) == 4)
   SetPEX(PEX_CPUADDR);

  switch(A & 0xFF)
  {
   default:
	break;

   //
   // Free-running timer registers.
   //
   //
   // TIER
   case 0x10:
	FRT_WDT_Update();
	//
	FRT.TIER = V;
	RecalcPendingIntPEX();
	break;

   // FTCSR
   case 0x11:
	FRT_WDT_Update();
	//
	FRT.FTCSR = (FRT.FTCSR & (FRT.FTCSRM | V) & 0x8E) | (V & 0x01);
	RecalcPendingIntPEX();
	FRT_CheckOCR();
	break;

   // FRCH
   case 0x12:
	FRT.RW_Temp = V;
	break;

   // FRCL
   case 0x13:
	FRT_WDT_Update();
	//
	FRT.FRC = (FRT.RW_Temp << 8) | (V & 0xFF);
	FRT_CheckOCR();
	FRT_WDT_Recalc_NET();
	break;

   // OCRA/B H
   case 0x14:
	FRT.RW_Temp = V;
	break;

   // OCRA/B L
   case 0x15:
	FRT_WDT_Update();
	//
	FRT.OCR[(FRT.TOCR >> 4) & 1] = (FRT.RW_Temp << 8) | V;
	FRT_CheckOCR();
	FRT_WDT_Recalc_NET();
	break;

   // TCR
   case 0x16:
	{
	 FRT_WDT_Update();
	 //
	 //const uint8 old_TCR = FRT.TCR;
 	 FRT.TCR = V;
	 //
	 //
	 //
	 FRT_WDT_Recalc_NET();
	}
	break;

   // TOCR
   case 0x17:
	FRT.TOCR = V & 0x1F;
	break;

   //
   //
   //
   case 0x71:
   case 0x72:
	DMACH[(A & 1) ^ 1].DRCR = V & 0x3;
	break;


   //
   // WDT registers
   //
   case 0x80:
   case 0x88:
	FRT_WDT_Update();
	if(sizeof(T) == 2)
	{
	 if((V & 0xFF00) == 0x5A00)
	 {
	  if(WDT.WTCSR & 0x20)
	   WDT.WTCNT = V;
	 }
	 else if((V & 0xFF00) == 0xA500)
	 {
	  WDT.WTCSR = (WDT.WTCSR & (WDT.WTCSRM | V) & 0x80) | (V & 0x67);

	  if(WDT.WTCSR & 0x20)
	   SBYCR &= 0x7F;
	  else
	  {
	   WDT.WTCSR &= ~0x80;	// Seemingly undocumented...
	   WDT.WTCNT = 0;
	  }
	 }
	}
	WDT.RSTCSRM = 0;
	FRT_WDT_Recalc_NET();
	RecalcPendingIntPEX();
	break;

   case 0x82:
   case 0x8A:
	FRT_WDT_Update();
	if(sizeof(T) == 2)
	{
	 if(V == 0xA500)
	 {
	  // Clear OVF bit
	  WDT.RSTCSR &= ~WDT.RSTCSRM;
	 }
	 else if((V & 0xFF00) == 0x5A00)
	 {
	  // Write RSTE and RSTS bits
	  WDT.RSTCSR = (WDT.RSTCSR & 0x80) | (V & 0x60);
	 }
	}
	WDT.RSTCSRM = 0;
	break;

   case 0x81:
   case 0x83:
   case 0x84:
   case 0x85:
   case 0x86:
   case 0x87:
   case 0x89:
   case 0x8B:
   case 0x8C:
   case 0x8D:
   case 0x8E:
   case 0x8F:
	WDT.RSTCSRM = 0;
	break;

   //
   //
   //
   case 0x91:
	SBYCR = V;

	if(WDT.WTCSR & 0x20)
	 SBYCR &= 0x7F;

	break;

   case 0x92: case 0x93: case 0x94: case 0x95:
   case 0x96: case 0x97: case 0x98: case 0x99:
   case 0x9A: case 0x9B: case 0x9C: case 0x9D:
   case 0x9E:
	SetCCR(V);
	break;


   //
   //
   //
   case 0x60:
   case 0x61:
	IPRB = (IPRB &~ mask) | ((V << shift) & mask & 0xFF00);
	RecalcPendingIntPEX();
	break;

   case 0x62:
   case 0x63:
	VCRA = (VCRA &~ mask) | ((V << shift) & mask & 0x7F7F);
	break;

   case 0x64:
   case 0x65:
	VCRB = (VCRB &~ mask) | ((V << shift) & mask & 0x7F7F);
	break;

   case 0x66:
   case 0x67:
	VCRC = (VCRC &~ mask) | ((V << shift) & mask & 0x7F7F);
	break;

   case 0x68:
   case 0x69:
	VCRD = (VCRD &~ mask) | ((V << shift) & mask & 0x7F00);
	break;

   case 0xE0:
   case 0xE1:
	ICR = (ICR &~ mask) | ((V << shift) & mask & 0x0101);
	RecalcPendingIntPEX();
	break;

   case 0xE2:
   case 0xE3:
	IPRA = (IPRA &~ mask) | ((V << shift) & mask & 0xFFF0);
	RecalcPendingIntPEX();
	break;

   case 0xE4:
   case 0xE5:
	VCRWDT = (VCRWDT &~ mask) | ((V << shift) & mask & 0x7F7F);
	break;
  }
 }
}

template<typename T>
INLINE T SH7095::OnChipRegRead(uint32 A)
{
 // FTCSR is the only register an idle loop may poll (its flags change only at FRT events and in SetFTI()).
 if(!(sizeof(T) == 1 && (A & 0x1FF) == 0x011))
  IdleTaint = true;

 IdleOnChip = true;

 if(A & 0x100)
 {
  uint32 ret = 0;

  MA_until++;

  if(sizeof(T) == 2)
   A &= 0xFE;
  else
   A &= 0xFC;

  if(sizeof(T) == 1)
   SetPEX(PEX_CPUADDR);

  switch(A)
  {
   default:
	break;

   //
   // Division Unit registers
   // 
   case 0x20:
   case 0x22:
   case 0x00:
   case 0x02:
	MA_until = std::max<sscpu_timestamp_t>(MA_until, divide_finish_timestamp);
	ret = DVSR;
	break;

   case 0x24:
   case 0x26:
   case 0x04:
   case 0x06:
	MA_until = std::max<sscpu_timestamp_t>(MA_until, divide_finish_timestamp);
	ret = DVDNT;
	break;

   case 0x28:
   case 0x2A:
   case 0x08:
   case 0x0A:
	MA_until = std::max<sscpu_timestamp_t>(MA_until, divide_finish_timestamp);
	ret = DVCR;
	break;

   case 0x2C:
   case 0x2E:
   case 0x0C:
   case 0x0E:
	MA_until = std::max<sscpu_timestamp_t>(MA_until, divide_finish_timestamp);
	ret = VCRDIV;
	break;

   case 0x30:
   case 0x32:
   case 0x10:
   case 0x12:
	MA_until = std::max<sscpu_timestamp_t>(MA_until, divide_finish_timestamp);
	ret = DVDNTH;
	break;

   case 0x34:
   case 0x36:
   case 0x14:
   case 0x16:
	MA_until = std::max<sscpu_timestamp_t>(MA_until, divide_finish_timestamp);
	ret = DVDNTL;
	break;

   // ?
   case 0x38:
   case 0x3A:
   case 0x18:
   case 0x1A:
	MA_until = std::max<sscpu_timestamp_t>(MA_until, divide_finish_timestamp);
	ret = DVDNTH_Shadow;
	break;

   case 0x3C:
   case 0x3E:
   case 0x1C:
   case 0x1E:
	MA_until = std::max<sscpu_timestamp_t>(MA_until, divide_finish_timestamp);
	ret = DVDNTL_Shadow;
	break;
   //
   //
   //

   //
   // DMA registers
   //
   case 0x80:
   case 0x90:
	ret = DMACH[(A >> 4) & 1].SAR;
	break;

   case 0x84:
   case 0x94:
	ret = DMACH[(A >> 4) & 1].DAR;
	break;

   case 0x88:
   case 0x98:
	ret = DMACH[(A >> 4) & 1].TCR;
	break;

   case 0x8C:
   case 0x9C:
	{
	 const unsigned ch = (A >> 4) & 1;

	 ret = DMACH[ch].CHCR;
	 DMACH[ch].CHCRM = 0;
	}
	break;

   case 0xA0:
   case 0xA8:
	ret = DMACH[(A >> 3) & 1].VCR;
	break;

   case 0xB0:
	ret = DMAOR;
	DMAORM = 0;
	break;

   //
   // BSC registers
   //
   case 0xE0:	// BCR1
   case 0xE2:
	ret = BSC.BCR1;
	break;

   case 0xE4:	// BCR2
   case 0xE6:
	ret = BSC.BCR2;
	break;

   case 0xE8:	// WCR
   case 0xEA:
	ret = BSC.WCR;
	break;

   case 0xEC:	// MCR
   case 0xEE:
	ret = BSC.MCR;
	break;

   case 0xF0:	// RTCSR
   case 0xF2:
	ret = BSC.RTCSR;
	BSC.RTCSRM = BSC.RTCSR & 0x80;

	break;

   case 0xF4:	// RTCNT
   case 0xF6:
	ret = BSC.RTCNT;

	break;

   case 0xF8:	// RTCOR
   case 0xFA:
	ret = BSC.RTCOR;
	break;
  }

  if(sizeof(T) == 1)
   ret >>= ((A & 1) ^ 1) << 3;

  return ret;
 }
 else
 {
  const unsigned Am = (uint8)A;
  const unsigned shift = ((sizeof(T) != 2) ? (((A & 1) ^ 1) << 3) : 0);
  uint16 ret = 0;

  if(Am < 0x20)
   MA_until = (MA_until + 11) &~ 1; // FIXME: not quite right. //3;
  else if((Am >= 0x60 && Am < 0xA0) || Am >= 0xE0)
   MA_until += 3;
  else
   MA_until += 1;

  if(sizeof(T) == 4)
   SetPEX(PEX_CPUADDR);

  else switch(Am)
  {
   default:
	break;

   //
   // FRT registers.  Some weirdness with 16-bit reads duplicating the lower 8 bits in the upper 8-bits, but the upper 8-bits are masked
   // with the last data written to the FRT area or something...not emulated here.
   //
   case 0x10:
	ret = FRT.TIER | 1;
	break;

   case 0x11:
	FRT_WDT_Update();
	//
	ret = FRT.FTCSR;
	FRT.FTCSRM = 0x00;
	break;

   case 0x12:
	FRT_WDT_Update();
	//
	FRT.RW_Temp = FRT.FRC;
	ret = FRT.FRC >> 8;
	break;

   case 0x13:
	ret = FRT.RW_Temp;
	break;

   case 0x14:
	ret = FRT.OCR[(FRT.TOCR >> 4) & 1] >> 8;
	break;

   case 0x15:
	ret = FRT.OCR[(FRT.TOCR >> 4) & 1] & 0xFF;
	break;

   case 0x16:
	ret = FRT.TCR;
	break;

   case 0x17:
	ret = FRT.TOCR | 0xE0;
	break;

   case 0x18:
	FRT.RW_Temp = FRT.FICR;
	ret = FRT.FICR >> 8;
	break;

   case 0x19:
	ret = FRT.RW_Temp;
	break;

   //
   //
   //
   case 0x71:
   case 0x72:
	ret = DMACH[(A & 1) ^ 1].DRCR;
	break;


   //
   // WDT registers
   //
   case 0x80:
   case 0x88:
	FRT_WDT_Update();
	ret = WDT.WTCSR | 0x18;
	WDT.WTCSRM = 0x00;
	break;

   case 0x81:
   case 0x89:
	FRT_WDT_Update();
	ret = WDT.WTCNT;
	break;

   case 0x82:
   case 0x85:
   case 0x86:
   case 0x87:
   case 0x8A:
   case 0x8D:
   case 0x8E:
   case 0x8F:
	ret = 0xFF;
	break;

   case 0x83:
   case 0x8B:
	FRT_WDT_Update();
	ret = WDT.RSTCSR | 0x1F;
	WDT.RSTCSRM = (WDT.RSTCSR & 0x80);
	break;

   // FIXME: WDT open bus of a sort.
   // case 0x84:
   // case 0x8C:

   //
   //
   //

   case 0x91:
	ret = SBYCR;
	break;

   case 0x92: case 0x93: case 0x94: case 0x95:
   case 0x96: case 0x97: case 0x98: case 0x99:
   case 0x9A: case 0x9B: case 0x9C: case 0x9D:
   case 0x9E:
	ret = CCR | (CCR << 8);
	break;
   //
   //
   //
   case 0x60:
   case 0x61:
	ret = IPRB >> shift;
	break;

   case 0x62:
   case 0x63:
	ret = VCRA >> shift;
	break;

   case 0x64:
   case 0x65:
	ret = VCRB >> shift;
	break;

   case 0x66:
   case 0x67:
	ret = VCRC >> shift;
	break;

   case 0x68:
   case 0x69:
	ret = VCRD >> shift;
	break;

   case 0x6A: case 0x6B: case 0x6C: case 0x6D: case 0x6E: case 0x6F:
	ret = 0xFFFF >> shift;
	break;

   case 0xE0:
   case 0xE1:
	ret = (ICR | (NMILevel << 15)) >> shift;
	break;

   case 0xE2:
   case 0xE3:
	ret = IPRA >> shift;
	break;

   case 0xE4:
   case 0xE5:
	ret = VCRWDT >> shift;
	break;

   case 0xE6: case 0xE7:
   case 0xE8: case 0xE9: case 0xEA: case 0xEB: case 0xEC: case 0xED: case 0xEE: case 0xEF:
   case 0xF0: case 0xF1: case 0xF2: case 0xF3: case 0xF4: case 0xF5: case 0xF6: case 0xF7:
   case 0xF8: case 0xF9: case 0xFA: case 0xFB: case 0xFC: case 0xFD: case 0xFE: case 0xFF:
	ret = 0xFFFF >> shift;
	break;
  }

  return ret;
 }
}

template<typename T, bool BurstHax>
INLINE T SH7095::ExtBusRead(uint32 A)
{
 T ret;

 A &= (1U << 27) - 1;

 // Work RAM, or the HIRQ register of the CD block
 if(!BurstHax && this == &CPU[0] && (A >= 0x06000000 || (A & 0x07E00000) == 0x00200000 || (A & 0x07F0703C) == 0x05800008))
 {
  if(ECH_UNLIKELY(IdleRecording))
   IdleNoteRead(A);
 }
 else
  IdleTaint = true;

 if(timestamp > SH7095_mem_timestamp)
  SH7095_mem_timestamp = timestamp;

 //
 if(!BurstHax)
 {
  DMA_PenaltyKludgeAccum += DMA_PenaltyKludgeAmount;
 }
 //

 ret = SH7095_BusRead<T>(A, BurstHax, NULL);

 return ret;
}

template<typename T>
INLINE void SH7095::ExtBusWrite(uint32 A, T V)
{
 IdleTaint = true;

 A &= (1U << 27) - 1;

 if(timestamp > SH7095_mem_timestamp)
  SH7095_mem_timestamp = timestamp;

 //
 {
  DMA_PenaltyKludgeAccum += DMA_PenaltyKludgeAmount;
 }
 //

 SH7095_BusWrite<T>(A, V, false, NULL);

 write_finish_timestamp = SH7095_mem_timestamp;
}


//
//
//
static const struct
{
 uint8 AND;
 uint8 OR;
} LRU_Update_Tab[4] =
{
 { (1 << 2) | (1 << 1) | (1 << 0), /**/ (0 << 5) | (0 << 4) | (0 << 3) },	// Way 0
 { (1 << 4) | (1 << 3) | (1 << 0), /**/ (1 << 5) | (0 << 2) | (0 << 1) },	// Way 1
 { (1 << 5) | (1 << 3) | (1 << 1), /**/ (1 << 4) | (1 << 2) | (0 << 0) },	// Way 2
 { (1 << 5) | (1 << 4) | (1 << 2), /**/ (1 << 3) | (1 << 1) | (1 << 0) },	// Way 3
};

static const int8 LRU_Replace_Tab[0x40] =
{
 /* 0x00 */ 0x03, 0x02,   -1, 0x02, 0x03,   -1, 0x01, 0x01,   -1, 0x02,   -1, 0x02,   -1,   -1, 0x01, 0x01,
 /* 0x10 */ 0x03,   -1,   -1,   -1, 0x03,   -1, 0x01, 0x01,   -1,   -1,   -1,   -1,   -1,   -1, 0x01, 0x01,
 /* 0x20 */ 0x03, 0x02,   -1, 0x02, 0x03,   -1,   -1,   -1,   -1, 0x02,   -1, 0x02,   -1,   -1,   -1,   -1,
 /* 0x30 */ 0x03,   -1,   -1,   -1, 0x03,   -1,   -1,   -1, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
};

static INLINE uint32 cmov_eq_thing(const uint32 reg_compval, const uint32 mem_compval, uint32 var, const uint32 repl_var)
{
 #ifdef ARCH_X86
 asm(	"cmpl %1, %2\n\t"
	"cmove %3,%0\n\t"
	: "+r"(var)
	: "r"(reg_compval), "g"(mem_compval), "r"(repl_var)
	: "cc");
 #else
  #ifdef __GNUC__
   #warning "Conditional move inline assembly not being used."
  #endif
 var = ((reg_compval == mem_compval) ? repl_var : var);
 #endif

 return var;
}

INLINE void SH7095::AssocPurge(const uint32 A)
{
 IdleTaint = true;

 const uint32 ATM = A & (0x7FFFF << 10);
 auto* cent = &Cache[(A >> 4) & 0x3F];

 // Ignore two-way-mode bit in CCR here.
 if(ATM == cent->Tag[0]) cent->Tag[0] |= 1U << 31;	// Set invalid bit to 1.
 if(ATM == cent->Tag[1]) cent->Tag[1] |= 1U << 31;
 if(ATM == cent->Tag[2]) cent->Tag[2] |= 1U << 31;
 if(ATM == cent->Tag[3]) cent->Tag[3] |= 1U << 31;
}

template<typename T, unsigned region, bool CacheEnabled, bool TwoWayMode, bool IsInstr, bool CacheBypassHack>
INLINE T SH7095::MemReadRT(uint32 A)
{
 static_assert(region < 0x8, "Wrong region argument.");
 const uint32 unmasked_A = A;

 if(!IsInstr)
 {
  if(ECH_UNLIKELY(A & (sizeof(T) - 1)))
  {
   A &= ~(sizeof(T) - 1);
   SetPEX(PEX_CPUADDR);
  }
 }

 if(!IsInstr)
  MA_until = std::max<sscpu_timestamp_t>(MA_until, timestamp + 1);
 else
  timestamp = std::max<sscpu_timestamp_t>(MA_until, timestamp);

  //
  // WARNING: Template arguments CacheEnabled and TwoWayMode are only valid for region==0.  In addition, TwoWayMode is only valid for CacheEnabled==true.
  //
  switch(region)	// A >> 29
  {
	  case 0:
		  if(CacheEnabled)
		  {
			  const uint32 ATM = A & (0x7FFFF << 10);
			  auto* cent = &Cache[(A >> 4) & 0x3F];
			  int way_match = -1;

			  way_match = cmov_eq_thing(ATM, cent->Tag[0], way_match, 0);
			  way_match = cmov_eq_thing(ATM, cent->Tag[1], way_match, 1);
			  way_match = cmov_eq_thing(ATM, cent->Tag[2], way_match, 2);
			  way_match = cmov_eq_thing(ATM, cent->Tag[3], way_match, 3);

			  if(ECH_UNLIKELY(way_match < 0)) // Cache miss!
			  {
				  if(IsInstr)
				  {
					  if(ECH_UNLIKELY(CCR & CCR_ID))
						  goto EBRCase;
				  }
				  else
				  {
					  if(ECH_UNLIKELY(CCR & CCR_OD))
						  goto EBRCase;
				  }

				  if(TwoWayMode)
					  way_match = 3 ^ (cent->LRU & 0x1);
				  else
					  way_match = LRU_Replace_Tab[cent->LRU];

				  if(ECH_UNLIKELY(way_match < 0))
					  goto EBRCase;

				  //
				  // Load cache line.
				  //
	  IdleTaint = true;
	  cent->Tag[way_match] = ATM;

	  {
	   unsigned di = (A + 4 + 0) & 0xC; ECH_ennsb<uint32, true>(&cent->Data[way_match][di], ExtBusRead<uint32, false>((A &~ 0xF) + di));
	  }
	  for(unsigned i = 4; i < 16; i += 4)
	  {
	   unsigned di = (A + 4 + i) & 0xC; ECH_ennsb<uint32, true>(&cent->Data[way_match][di], ExtBusRead<uint32,  true>((A &~ 0xF) + di));
	  }
	  if(!IsInstr)
	   MA_until = std::max<sscpu_timestamp_t>(MA_until, SH7095_mem_timestamp + 1);
	  else
	   timestamp = SH7095_mem_timestamp;
	 }

	 if((SH7095_FastMap[A >> SH7095_EXT_MAP_GRAN_BITS] + (A & ~((1U << SH7095_EXT_MAP_GRAN_BITS) - 1))) == (uintptr_t)fmap_dummy)
	  SS_DBG(SS_DBG_WARNING | SS_DBG_SH2_CACHE, "[%s] Cacheable %zu-byte read from non-RAM address 0x%08x!\n", cpu_name, sizeof(T), A);
	 else if(ne16_rbo_be<T>(SH7095_FastMap[A >> SH7095_EXT_MAP_GRAN_BITS], A) != ECH_densb<T, true>(&cent->Data[way_match][NE32ASU8_IDX_ADJ(T, A & 0x0F)]))
	  SS_DBG(SS_DBG_WARNING | SS_DBG_SH2_CACHE, "[%s] Cache incoherency for %zu-byte read from address 0x%08x!\n", cpu_name, sizeof(T), A);

	 cent->LRU = (cent->LRU & LRU_Update_Tab[way_match].AND) | LRU_Update_Tab[way_match].OR;

	 // Ugggghhhh....
	 if(CacheBypassHack && FMIsWriteable[A >> SH7095_EXT_MAP_GRAN_BITS])
	 {
	  IdleTaint = true;
	  return ne16_rbo_be<T>(SH7095_FastMap[A >> SH7095_EXT_MAP_GRAN_BITS], A);
	 }

  	 return ECH_densb<T, true>(&cent->Data[way_match][NE32ASU8_IDX_ADJ(T, A & 0x0F)]);
	}
	// Fall-through, no break here
  case 1:
	EBRCase:
	{
	 T ret = ExtBusRead<T, false>(A);

	 if(!IsInstr)
	  MA_until = std::max<sscpu_timestamp_t>(MA_until, SH7095_mem_timestamp + 1);
	 else
	  timestamp = SH7095_mem_timestamp;

	 return ret;
	}

  case 2:
  case 5:
	//
	// Associative purge(apparently returns open bus of some sort)
	//
	//SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] %zu-byte read from associative purge area; address=0x%08x\n", cpu_name, sizeof(T), A);
	AssocPurge(A);
	return ~0;

  case 3:
	//
	// Direct cache address/tag access
	//
	// Note: bits 0, 1, 3, 29, 30, 31 are some sort of open-bus(unemulated).
	//
	// SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] %zu-byte read from cache address array area; address=0x%08x\n", cpu_name, sizeof(T), A);
	{
	 const unsigned way = (CCR >> 6) & 0x3;
	 const unsigned ena = (A >> 4) & 0x3F;

	 return (Cache[ena].Tag[way] & (0x7FFFF << 10)) | (((int32)~Cache[ena].Tag[way] >> 31) & 0x4) | (Cache[ena].LRU << 4);
	}

  case 4:
  case 6:
	//
	// Direct cache data access
	//
	//SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] %zu-byte read from cache data array area; address=0x%08x\n", cpu_name, sizeof(T), A);
	{
	 const unsigned way = (A >> 10) & 0x3;
	 const unsigned ena = (A >> 4) & 0x3F;

	 return ECH_densb<T, true>(&Cache[ena].Data[way][NE32ASU8_IDX_ADJ(T, A & 0x0F)]);
	}

  case 7:
	return OnChipRegRead<T>(unmasked_A);
 }
}

template<typename T>
INLINE T SH7095::MemRead(uint32 A)
{
 if(sizeof(T) == 1)
  return MRFP8[A >> 29](A);
 else if(sizeof(T) == 2)
  return MRFP16[A >> 29](A);
 else
  return MRFP32[A >> 29](A);
}

template<typename T>
INLINE void SH7095::Write_UpdateCache(uint32 A, T V)
{
 const uint32 ATM = A & (0x7FFFF << 10);
 auto* cent = &Cache[(A >> 4) & 0x3F];
 int way_match = -1;

 way_match = cmov_eq_thing(ATM, cent->Tag[0], way_match, 0);
 way_match = cmov_eq_thing(ATM, cent->Tag[1], way_match, 1);
 way_match = cmov_eq_thing(ATM, cent->Tag[2], way_match, 2);
 way_match = cmov_eq_thing(ATM, cent->Tag[3], way_match, 3);

 if(ECH_LIKELY(way_match >= 0)) // Cache hit!
 {
  cent->LRU = (cent->LRU & LRU_Update_Tab[way_match].AND) | LRU_Update_Tab[way_match].OR;
  ECH_ennsb<T, true>(&cent->Data[way_match][NE32ASU8_IDX_ADJ(T, A & 0x0F)], V);	// Ignore CCR OD bit here.
 }
}

//
// The usual case of MemReadRT() for data: the address is in the cache. The bus is not involved and nobody
// but this processor can tell that it happened. False: nothing was done.
//
template<typename T, bool ahead>
INLINE bool SH7095::CacheRead(const uint32 A, T* const V)
{
 if(ECH_UNLIKELY(A >= CacheReadEnd) || ECH_UNLIKELY(A & (sizeof(T) - 1)))
  return false;

 const uint32 ATM = A & (0x7FFFF << 10);
 auto* cent = &Cache[(A >> 4) & 0x3F];
 int way_match = -1;

 way_match = cmov_eq_thing(ATM, cent->Tag[0], way_match, 0);
 way_match = cmov_eq_thing(ATM, cent->Tag[1], way_match, 1);
 way_match = cmov_eq_thing(ATM, cent->Tag[2], way_match, 2);
 way_match = cmov_eq_thing(ATM, cent->Tag[3], way_match, 3);

 if(ECH_UNLIKELY(way_match < 0))
  return false;

 MA_until = std::max<sscpu_timestamp_t>(MA_until, timestamp + 1);

 if(ahead && AheadOn)
 {
  AheadLRU[AheadLRUCount].set = (A >> 4) & 0x3F;
  AheadLRU[AheadLRUCount++].LRU = cent->LRU;
 }
 cent->LRU = (cent->LRU & LRU_Update_Tab[way_match].AND) | LRU_Update_Tab[way_match].OR;
 *V = ECH_densb<T, true>(&cent->Data[way_match][NE32ASU8_IDX_ADJ(T, A & 0x0F)]);

 return true;
}

template<typename T, unsigned region, bool CacheEnabled>
INLINE void SH7095::MemWriteRT(uint32 A, T V)
{
 IdleTaint = true;
 static_assert(region < 0x8, "Wrong region argument.");
 const uint32 unmasked_A = A;

 if(ECH_UNLIKELY(A & (sizeof(T) - 1)))
 {
  SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] Misaligned %zu-byte write of 0x%08x to 0x%08x\n", cpu_name, sizeof(T), V, A);
  A &= ~(sizeof(T) - 1);
  SetPEX(PEX_CPUADDR);
 }

 MA_until = std::max<sscpu_timestamp_t>(MA_until, timestamp + 1);

 //
 // WARNING: Template argument CacheEnabled is only valid for region==0.
 //
 switch(region)	// A >> 29
 {
  case 0:
	if(CacheEnabled)
	 Write_UpdateCache<T>(A, V);
	// Fall-through, no break
  case 1:
  	MA_until = std::max<sscpu_timestamp_t>(MA_until, write_finish_timestamp + 1);

	ExtBusWrite<T>(A, V);
	return;

  case 2:
  case 5:
	//
	// Associative purge.
	//
	//SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] %zu-byte write to associative purge area; address=0x%08x value=0x%x\n", cpu_name, sizeof(T), A, V);
	AssocPurge(A);
	return;

  case 3:
	//
	// Direct cache address/tag access
	//
	// TODO: Check non-32 bit access
	//SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] %zu-byte write to cache address array area; address=0x%08x value=0x%x\n", cpu_name, sizeof(T), A, V);
	timestamp++;
	MA_until = std::max<sscpu_timestamp_t>(MA_until, timestamp + 1);
	{
	 const unsigned way = (CCR >> 6) & 0x3;
	 const unsigned ena = (A >> 4) & 0x3F;

	 Cache[ena].Tag[way] = (A & (0x7FFFF << 10)) | ((!(A & 0x4)) << 31);
	 Cache[ena].LRU = (V >> 4) & 0x3F;
	}
	return;

  case 4:
  case 6:
	//
	// Direct cache data access
	//
	//SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] %zu-byte write to cache data array area; address=0x%08x value=0x%x\n", cpu_name, sizeof(T), A, V);
	{
	 const unsigned way = (A >> 10) & 0x3;
	 const unsigned ena = (A >> 4) & 0x3F;

	 ECH_ennsb<T, true>(&Cache[ena].Data[way][NE32ASU8_IDX_ADJ(T, A & 0x0F)], V);
	}
	return;

  case 7:
	OnChipRegWrite<T>(unmasked_A, V);
	return;
 }
}

template<typename T>
INLINE void SH7095::MemWrite(uint32 A, T V)
{
 if(sizeof(T) == 1)
  MWFP8[A >> 29](A, V);
 else if(sizeof(T) == 2)
  MWFP16[A >> 29](A, V);
 else
  MWFP32[A >> 29](A, V);
}


//
// MemWrite() with the usual case, the cached high work RAM, in place.
//
template<typename T>
INLINE void SH7095::MemWriteInline(uint32 A, T V)
{
 if(ECH_LIKELY(A < CacheReadEnd) && ECH_LIKELY((A & (0x06000000 | (sizeof(T) - 1))) == 0x06000000))
  MemWriteRT<T, 0, true>(A, V);
 else
  MemWrite<T>(A, V);
}


template<unsigned which, typename T, unsigned region, bool CacheEnabled, bool TwoWayMode, bool IsInstr, bool CacheBypassHack>
static NO_INLINE ECH_FASTCALL T C_MemReadRT(uint32 A)
{
 return CPU[which].MemReadRT<T, region, CacheEnabled, TwoWayMode, IsInstr, CacheBypassHack>(A);
}

template<unsigned which, typename T, unsigned region, bool CacheEnabled>
static NO_INLINE ECH_FASTCALL void C_MemWriteRT(uint32 A, T V)
{
 CPU[which].MemWriteRT<T, region, CacheEnabled>(A, V);
}


INLINE void SH7095::SetCCR(uint8 V)
{
 if(CCR != V)
  SS_DBG(SS_DBG_SH2_CACHE, "[%s] CCR changed: 0x%02x->0x%02x%s\n", cpu_name, CCR, V, (V & CCR_CP) ? " (CACHE PURGE!)" : "");

 if(V & CCR_CP)
 {
  for(unsigned entry = 0; entry < 64; entry++)
  {
   Cache[entry].LRU = 0;
   for(unsigned way = 0; way < 4; way++)
    Cache[entry].Tag[way] |= 1U << 31;	// Set invalid bit to 1.
  }
  V &= ~CCR_CP;
 }
 CCR = V;
 CacheReadEnd = ((CCR & CCR_CE) && !CBH_Setting) ? 0x20000000 : 0;

 #define MAHL(bs,w,cbh)										\
		 if(CCR & CCR_CE)								\
		 {										\
		  if(CCR & CCR_TW)								\
		  {										\
		   MRFP##bs[0] = C_MemReadRT <w, uint##bs, 0x0, true, true, false, cbh>;	\
		   MRFPI[0]    = C_MemReadRT <w, uint32,   0x0, true, true, true, cbh>;		\
		  }										\
		  else										\
		  {										\
		   MRFP##bs[0] = C_MemReadRT <w, uint##bs, 0x0, true, false, false, cbh>;	\
		   MRFPI[0]    = C_MemReadRT <w, uint32,   0x0, true, false, true, cbh>;	\
		  }										\
		  MWFP##bs[0] = C_MemWriteRT<w, uint##bs, 0x0, true>;				\
		 }										\
		 else										\
		 {										\
		  MRFP##bs[0] =  C_MemReadRT <w, uint##bs, 0x0, false, false, false, cbh>;	\
		  MRFPI[0]    =  C_MemReadRT <w, uint32,   0x0, false, false, true, cbh>;	\
		  MWFP##bs[0] =  C_MemWriteRT<w, uint##bs, 0x0, false>;				\
		 }
 if(this == &CPU[0])
 {
  if(CBH_Setting)
  {
   MAHL( 8, 0, true)
   MAHL(16, 0, true)
   MAHL(32, 0, true)
  }
  else
  {
   MAHL( 8, 0, false)
   MAHL(16, 0, false)
   MAHL(32, 0, false)
  }
 }
 else
 {
  if(CBH_Setting)
  {
   MAHL( 8, 1, true)
   MAHL(16, 1, true)
   MAHL(32, 1, true)
  }
  else
  {
   MAHL( 8, 1, false)
   MAHL(16, 1, false)
   MAHL(32, 1, false)
  }
 }
 #undef MAHL
}




/*


*/
void NO_INLINE SH7095::Reset(bool power_on_reset, bool from_internal_wdt)
{
 JitSync();
 if(IdleVirtual)
  IdleMaterialize();
 if(AheadOn)
  AheadBack();
 IdleReset();

 VBR = 0;
 SR |= 0xF << 4;
 SetCCR(0);
 //
 if(power_on_reset)
 {
  BSC.BCR1 = (BSC.BCR1 & 0x8000) | 0x03F0;
  BSC.BCR2 = 0xFC;
  BSC.WCR = 0xAAFF;
  BSC.MCR = 0x0000;

  BSC.RTCSR = 0x00;
  BSC.RTCSRM = 0x00;
  BSC.RTCNT = 0x00;
  BSC.RTCOR = 0x00;
 }
 //
 for(unsigned ch = 0; ch < 2; ch++)
 {
  DMACH[ch].CHCR = 0x00;
  DMACH[ch].CHCRM = 0x00;
  DMACH[ch].DRCR = 0x00;
 }
 DMAOR = 0x00;
 DMA_RecalcRunning();
 RecalcPendingIntPEX();
 //
 INTC_Reset();
 //
 DVCR = 0;
 RecalcPendingIntPEX();
 //
 FRT_Reset();
 WDT_Reset(from_internal_wdt);
 //
 SCI_Reset();
 //
 SBYCR = 0;
 Standby = false;
 //
 //
 //
 EPending = 0;
 SetPEX(power_on_reset ? PEX_POWERON : PEX_RESET);
 Pipe_ID = EPending;
}

void NO_INLINE SH7095::INTC_Reset(void)
{
 IPRA = 0;
 IPRB = 0;
 VCRA = 0;
 VCRB = 0;
 VCRC = 0;
 VCRD = 0;
 VCRWDT = 0;
 ICR = 0;

 RecalcPendingIntPEX();
}

void SH7095::SetNMI(bool level)
{
 IdleExtGuard ig(this);

 if(NMILevel != level && level == (bool)(ICR & 0x100))
 {
  SetPEX(PEX_NMI);

  if(Standby)
  {
   WDT.WTCSR |= 0x08;
   FRT_WDT_Recalc_NET();
  }
  else
  {
   DMAOR |= 0x02;	// TODO: NMIF; set always, or only when DMA was active?
   DMA_RecalcRunning();
  }
 }
 NMILevel = level;
}

void SH7095::SetMD5(bool level)
{
 IdleExtGuard ig(this);

 BSC.BCR1 = (BSC.BCR1 & 0x7FFF) | (level << 15);
}

void SH7095::SetIRL(unsigned level)
{
 if(IdleVirtual | AheadOn)
 {
  const uint8 old_IRL = IRL;

  IRL = level;

  if(IdleVirtual ? IdleIntUnchanged() : AheadIntUnchanged())
   return;

  IRL = old_IRL;
 }

 IdleExtGuard ig(this);

 assert(level < 16);

 IRL = level;
 RecalcPendingIntPEX();
}

void SH7095::ForceInternalEventUpdates(void)
{
 if(IdleVirtual)
  IdleMaterialize();
 if(AheadOn)
  AheadBack();
 IdleReset();

 FRT_WDT_Update();
 FRT_WDT_Recalc_NET();
}

//
// Default priority(for same ipr value), highest to lowest: 
//  NMI
//  User break
//  IRL15
//  [...]
//  IRL1
//  DIVU
//  DMAC0
//  DMAC1
//  WDT
//  REF
//  SCI-ERI
//  SCI-RXI
//  SCI-TXI
//  SCI-TEI
//  FRT-ICI
//  FRT-OCI
//  FRT-OVI
//
//
uint8 INLINE SH7095::GetPendingInt(uint8* vecnum_out)
{
 unsigned ipr;
 unsigned vecnum;
 unsigned tmp_ipr;

 ipr = IRL;
 vecnum = (IRL >> 1) + VECNUM_INT_BASE;

 if(vecnum_out && (ICR & 0x1) && IRL > 0) // External vec fetch has side effects, make sure to only do it if vecnum_out is non-NULL and ICR & 0x1, and if this is the interrupt being serviced.
  vecnum = ~0U;

 //
 //
 //

 if((DVCR & 0x3) == 0x3 && (tmp_ipr = ((IPRA >> 12) & 0xF)) > ipr)
 {
  ipr = tmp_ipr;
  vecnum = (VCRDIV & 0x7F);
 }

 for(unsigned ch = 0; ch < 2; ch++)
 {
  if((DMACH[ch].CHCR & 0x6) == 0x6 && (tmp_ipr = ((IPRA >> 8) & 0xF)) > ipr)
  {
   ipr = tmp_ipr;
   vecnum = (DMACH[ch].VCR & 0x7F);
  }
 }

 if((WDT.WTCSR & 0x80) && (tmp_ipr = ((IPRA >> 4) & 0xF)) > ipr)
 {
  ipr = tmp_ipr;
  vecnum = (VCRWDT >> 8) & 0x7F;
 }

 const uint32 frt_ip_tmp = (FRT.FTCSR & FRT.TIER & 0x8E);
 if(frt_ip_tmp && (tmp_ipr = ((IPRB >> 8) & 0xF)) > ipr)
 {
  ipr = tmp_ipr;

  if(frt_ip_tmp & 0x80)	// ICI
   vecnum = (VCRC >> 8) & 0x7F;
  else if(frt_ip_tmp & 0x0C)	// OCIA+OCIB
   vecnum = (VCRC >> 0) & 0x7F;
  else 			// OVI
   vecnum = (VCRD >> 8) & 0x7F;
 }

 if(vecnum_out)
 {
  if(vecnum == ~0U)
   vecnum = ExIVecFetch();

  *vecnum_out = vecnum;
 }

 return ipr;
}

//
// Call after changes to:
//	IRL
//	SR
//
//	IPRA
//	IPRB
//
//	DMACH[*].CHCR
//
//	DVCR
//
//	FRT.FTCSR
//	FRT.TIER
//
void NO_INLINE SH7095::RecalcPendingIntPEX(void)
{
 if(GetPendingInt(NULL) > ((SR >> 4) & 0xF))
  SetPEX(PEX_INT);
 else
  ClearPEX(PEX_INT);
}

static const uint8 InstrDecodeTab[65536] =
{
 #include "sh7095_idecodetab.inc"
};

template<bool EmulateICache, bool DebugMode>
INLINE void SH7095::FetchIF(bool ForceIBufferFill)
{
 if(DebugMode)
  PC_IF = PC;

 if(EmulateICache)
 {
  if(ForceIBufferFill)
  {
   IBuffer = MRFPI[PC >> 29](PC &~ 2);
   Pipe_IF = (uint16)(IBuffer >> (((PC & 2) ^ 2) << 3));
  }
  else
  {
   Pipe_IF = (uint16)IBuffer;
   if(!(PC & 0x2))
   {
    IBuffer = MRFPI[PC >> 29](PC);
    Pipe_IF = IBuffer >> 16;
   }
  }
 }
 else
 {
  if(timestamp < (MA_until - (ForceIBufferFill ? 0 : ((int32)(PC & 0x2) << 28))))
   timestamp = MA_until;

  if(ECH_UNLIKELY((int32)PC < 0))	// Mr. Boooones
  {
   Pipe_IF = MRFP16[PC >> 29](PC);
   timestamp++;
   return;
  }

  Pipe_IF = *(uint16*)(SH7095_FastMap[PC >> SH7095_EXT_MAP_GRAN_BITS] + PC);
 }
 timestamp++;
}

//
// TODO: Stop reading from memory when an exception is pending?
//
template<bool EmulateICache, bool DebugMode, bool DelaySlot, bool IntPreventNext, bool SkipFetchIF>
INLINE void SH7095::DoIDIF_Real(void)
{
 if(DelaySlot)
 {
  //
  // Redecode the opcode from the 16-bit instruction to makes sure exceptions won't be taken in the delay slot(due
  // to op field being forced to 0xFF in the previous call to DoIDIF()), and forces usage of the second half of the opcode
  // table so we can generate illegal slot instruction exceptions as appropriate.
  //
  // Oh, and this effectively discards the previously-fetched instruction in Pipe_IF.  Poor, poor instruction.
  //
  Pipe_ID = (uint16)Pipe_ID;
  Pipe_ID |= (InstrDecodeTab[Pipe_ID] | 0x80) << 24;
 }
 else
 {
  uint32 op = InstrDecodeTab[Pipe_IF];
  uint32 epo = EPending;

  if(IntPreventNext)
  {
   epo &= ~(1U << (PEX_INT + EPENDING_PEXBITS_SHIFT));
   if(!(epo & (0xFF << EPENDING_PEXBITS_SHIFT)))
    epo = 0;
  }

  if(DebugMode)
   PC_ID = PC_IF;

  Pipe_ID = Pipe_IF | (op << 24) | epo;
 }

 if(!SkipFetchIF)
  FetchIF<EmulateICache, DebugMode>(false);
}

// Let the compiler inline the hot pipeline transition into instruction dispatch.
template<unsigned which, bool EmulateICache, bool DebugMode, bool DelaySlot, bool IntPreventNext, bool SkipFetchIF>
static INLINE void DoIDIF(void)
{
 CPU[which].DoIDIF_Real<EmulateICache, DebugMode, DelaySlot, IntPreventNext, SkipFetchIF>();
}

template<unsigned which, bool EmulateICache, int DebugMode, bool delayed>
INLINE void SH7095::Branch(uint32 target)
{
 PC = target;

 //
 // Not totally correct, but simplifies things...probably :p
 //
 if(delayed)
 {
  if(ECH_UNLIKELY(PC & 1))
  {
   DoIDIF<which, EmulateICache, (bool)DebugMode, true, true, true>();
   SetPEX(PEX_CPUADDR);	// Pending for the instruction after the delay slot instruction.
  }
  else
  {
   if(EmulateICache)
   {
    if(PC & 0x2)
     IBuffer = MRFPI[PC >> 29](PC &~ 2);
   }

   DoIDIF<which, EmulateICache, (bool)DebugMode, true, false, false>();
  }
 }
 else
 {
  if(ECH_UNLIKELY(PC & 1))
  {
   SetPEX(PEX_CPUADDR);
   DoIDIF<which, EmulateICache, (bool)DebugMode, false, false, true>();
  }
  else
  {
   if(EmulateICache)
   {
    if(PC & 0x2)
     IBuffer = MRFPI[PC >> 29](PC &~ 2);
   }

   DoIDIF<which, EmulateICache, (bool)DebugMode, false, false, false>();
   PC += 2;
   DoIDIF<which, EmulateICache, (bool)DebugMode, false, false, false>();
  }
 }
}

// Remember to use BEGIN_OP_DLYIDIF instead of BEGIN_OP
template<unsigned which, bool EmulateICache, int DebugMode>
INLINE void SH7095::UCDelayBranch(uint32 target)
{
 PC = target;

 if(DebugMode)
  PC_ID = PC_IF;

 Pipe_ID = Pipe_IF | ((InstrDecodeTab[Pipe_IF] | 0x80) << 24);

 timestamp++;

 if(ECH_UNLIKELY(PC & 1))
 {
  DoIDIF<which, EmulateICache, (bool)DebugMode, true, true, true>();
  SetPEX(PEX_CPUADDR);	// Pending for the instruction after the delay slot instruction.
 }
 else
 {
  FetchIF<EmulateICache, DebugMode>(true);
 }
}

template<unsigned which, bool EmulateICache, int DebugMode>
INLINE void SH7095::UCRelDelayBranch(uint32 disp)
{
 UCDelayBranch<which, EmulateICache, DebugMode>(PC + disp);
}


template<unsigned which, bool EmulateICache, int DebugMode, bool delayed>
INLINE void SH7095::CondRelBranch(bool cond, uint32 disp)
{
 if(cond)
  Branch<which, EmulateICache, DebugMode, delayed>(PC + disp);
}

template<bool DebugMode>
uint32 NO_INLINE SH7095::Exception(const unsigned exnum, const unsigned vecnum)
{
 IdleTaint = true;

 uint32 new_PC;

 timestamp += 2;

 if(exnum == EXCEPTION_RESET || exnum == EXCEPTION_POWERON)
 {
  new_PC = MemRead<uint32>((vecnum + 0) << 2);
  R[15] = MemRead<uint32>((vecnum + 1) << 2);
 }
 else
 {
  // Save SR to stack
  // Save PC to stack
  // Read exception vector table
  R[15] -= 4;
  MemWrite<uint32>(R[15], SR);
  timestamp++;
  R[15] -= 4;
  MemWrite<uint32>(R[15], PC);
  timestamp++;
  timestamp++;
  new_PC = MemRead<uint32>(VBR + (vecnum << 2));
  timestamp++;
 }

 return new_PC;
}


/*
 PC == 0
 instr = [?]
 ID = [?]
 IF = [0]

 PC == 2
 instr = [?]
 ID = [0]
 IF = [2]

 PC == 4
 instr = [0]
 ID = [2]
 IF = [4]

*/

//
// The work of RunLoop() between two instructions when nothing special happened. STEP_LEAVE: RunLoop()
// does the rest; every check here may be repeated there without any effect. Otherwise Step() goes on with
// the next instruction of the same processor at once, and the result is the last time for which the answer
// stays the same as long as the instructions only work on registers.
//
static const sscpu_timestamp_t STEP_LEAVE = -0x7FFFFFFF - 1;

template<unsigned which>
INLINE sscpu_timestamp_t SH7095::StepNext(const sscpu_timestamp_t ts)
{
 if(which)
 {
  const sscpu_timestamp_t until = CPU[0].timestamp - 1;

  if((PC == IdlePC) | IdleRecording | AheadOn)
   return STEP_LEAVE;

  if(ts <= until)
   return until;

  if(ECH_UNLIKELY(ts >= FRT_WDT_NextTS) || ECH_UNLIKELY((int32)PC < 0))
   return STEP_LEAVE;

  AheadStart();

  return ts + AHEAD_MAX_CYCLES;
 }

 if(ECH_UNLIKELY(DMA_PenaltyKludgeAccum) || ECH_UNLIKELY((PC == IdlePC) | IdleRecording))
  return STEP_LEAVE;

 sscpu_timestamp_t until;

 if(CPU[1].IdleVirtual)
 {
  until = CPU[1].IdleLimit;

  if(ECH_UNLIKELY(ts > until))
   return STEP_LEAVE;
 }
 else
 {
  until = CPU[1].timestamp;

  if(ts > until)
   return STEP_LEAVE;

  CPU[1].IdleTick();
 }

 const sscpu_timestamp_t eff_ts = std::max<sscpu_timestamp_t>(ts, SH7095_mem_timestamp);

 if(ECH_LIKELY(eff_ts < next_event_ts))
  return std::min<sscpu_timestamp_t>(until, next_event_ts - 1);

 // Most events are checks for transfers that find nothing to do.
 StepSync<which>(ts);

 return RunEmptyPolls(eff_ts) ? ts : STEP_LEAVE;
}

//
// Before an instruction that may reach the bus or the other processor: tell them the time. Between
// instructions that only work on registers, nobody can see that this was not done.
//
// The PC oracle can turn the recompiler off to compare it with the interpreter.
#ifdef ECH_SH2_JIT_SIM
extern "C" { int sh2_nojit; }
#define SH2_JIT_RUN (!sh2_nojit)
#else
#define SH2_JIT_RUN SH2_JIT_ON
#endif

template<unsigned which>
INLINE void SH7095::StepSync(const sscpu_timestamp_t ts)
{
 if(which)
  return;

 SH7095_mem_timestamp = std::max<sscpu_timestamp_t>(ts, SH7095_mem_timestamp);
 CPU[1].IdleSyncTS = ts;	// Only has a meaning while it is virtual or ahead.
}

#if defined(__aarch64__) || defined(ECH_SH2_JIT_SIM)
 #define SH2_JIT_ON 1
 #include "sh7095_jit.inc"
#else
 #define SH2_JIT_ON 0
#endif

void NO_INLINE SH7095::JitSettle(void)
{
 #if SH2_JIT_ON
 SH2_JIT::Settle(R, JitState);
 JitLater = JitState.where;
 JitState.where = nullptr;
 #endif
}

uint32 SH7095::IdleHead(void) const
{
 #if SH2_JIT_ON
 if(JitResume || JitLater || JitState.where)
  return SH2_JIT::HeadOf(this);
 #endif
 return PC;
}


// The time up to which StepNext() would let the processor go on from here, without any of its effects.
template<unsigned which>
INLINE sscpu_timestamp_t SH7095::StepFirst(void)
{
 if((PC == IdlePC) | IdleRecording)
  return STEP_LEAVE;

 if(which)
  return CPU[0].timestamp - 1;

 const sscpu_timestamp_t until = CPU[1].IdleVirtual ? CPU[1].IdleLimit : CPU[1].timestamp;

 if(DMA_PenaltyKludgeAccum || timestamp > until || std::max<sscpu_timestamp_t>(timestamp, SH7095_mem_timestamp) >= next_event_ts)
  return STEP_LEAVE;

 return std::min<sscpu_timestamp_t>(until, next_event_ts - 1);
}

// Each processor advances one instruction at a time in the scheduler loop.
template<unsigned which, bool EmulateICache, bool DebugMode>
__attribute__((always_inline)) inline void SH7095::Step(void)
{
 //
 // Ideally, we would place SPEPRecover: after the FRT event check, but doing
 // so causes gcc(multiple versions) to produce inconceivably awful code under certain conditions
 // (such as disabling all the SS_DBG stuff at compile-time) because it thinks it's an important loop
 // or something?(even with all our branch hinting!)
 //
 // From one instruction to the next, the time and PC go through these two in registers: a wait for
 // the value just stored in memory would be the longest part of a short instruction. Storing them
 // again before the switch is what tells the compiler that they are equal.
 sscpu_timestamp_t cur_ts = timestamp;
 uint32 cur_pc = PC;
 // Up to this time, an instruction that only works on registers goes to the next one without StepNext().
 sscpu_timestamp_t light_until = STEP_LEAVE;
 bool ahead = false;	// The slave is past the time of the master: only light instructions, see AheadStart().

 if(which)
  AheadOn = false;

 // Blocks of the recompiler are looked for wherever the interpreter comes from somewhere else.
 bool jit = SH2_JIT_RUN && !EmulateICache && !DebugMode;

 if(jit)
  light_until = StepFirst<which>();

 SPEPRecover:;

 if(ECH_UNLIKELY(cur_ts >= FRT_WDT_NextTS))
 {
  FRT_WDT_Update();
  FRT_WDT_Recalc_NET();
  cur_ts = timestamp;
  cur_pc = PC;
 }

 light_until = std::min<sscpu_timestamp_t>(light_until, FRT_WDT_NextTS - 1);

 // Code outside of the cached areas is fetched through the bus.
 if(ECH_UNLIKELY((int32)cur_pc < 0))
 {
  StepSync<which>(cur_ts);
  light_until = STEP_LEAVE;
 }

 LightNext:;

 timestamp = cur_ts;
 PC = cur_pc;

 #if SH2_JIT_ON
 if(const unsigned went = (jit && cur_ts <= light_until) ? SH2_JIT::Run<which>(this, light_until) : 0)
 {
  if(went == 3)	// The other one is on now.
   return;

  cur_ts = timestamp;
  cur_pc = PC;
  if(which) ahead = AheadOn;

  if(went == 2 || cur_ts > light_until || cur_pc == IdlePC)
  {
   light_until = StepNext<which>(cur_ts);
   if(which) ahead = AheadOn;
   if(ECH_LIKELY(light_until != STEP_LEAVE))
    goto SPEPRecover;
   return;
  }
 }
 #endif

 JitForget();

 const uint32 prev_pipe[3] = { Pipe_ID, Pipe_IF, IBuffer };
 const uint32 instr = (uint16)Pipe_ID;
 const unsigned instr_nyb1 = (instr >> 4) & 0xF;
 const unsigned instr_nyb2 = (instr >> 8) & 0xF;
// asm volatile("":: "a"(instr_nyb1), "d"(instr_nyb2));
 switch(Pipe_ID >> 24)
 {
 #include "sh7095_opdefs.inc"

 #define PART_OP_NORMIDIF DoIDIF<which, EmulateICache, DebugMode, false, false, false>();

 // Too early for the slave: it stays before this instruction, as Step() has stored it.
 #define AHEAD_WAIT if(which && ahead) return;

 #define BEGIN_OP(x) 	     OP_##x { AHEAD_WAIT StepSync<which>(cur_ts); PART_OP_NORMIDIF
 #define BEGIN_OP_DLYIDIF(x) OP_##x { AHEAD_WAIT StepSync<which>(cur_ts);

 // The same for instructions that only work on the registers of this processor and, if they jump, go to a
 // place near their own address.
 #define BEGIN_LIGHT_OP(x)         OP_##x { PART_OP_NORMIDIF
 #define BEGIN_LIGHT_OP_DLYIDIF(x) OP_##x {

 // Reading memory is as light as that if the cache has the data.
 // Otherwise a slave that is ahead has to wait here as well, with everything as it was before the instruction.
 #define LIGHT_READ_UNDO(type, v, ea, undo) type v;	\
	if(ECH_UNLIKELY((!CacheRead<type, which>(ea, &v))))	\
	{	\
	 if(which && ahead)	\
	 {	\
	  undo;	\
	  Pipe_ID = prev_pipe[0];	\
	  Pipe_IF = prev_pipe[1];	\
	  IBuffer = prev_pipe[2];	\
	  timestamp = cur_ts;	\
	  return;	\
	 }	\
	 StepSync<which>(cur_ts);	\
	 light_until = STEP_LEAVE;	\
	 \
	 v = MemRead<type>(ea);	\
	}
 #define LIGHT_READ(type, v, ea) LIGHT_READ_UNDO(type, v, ea, (void)0)

 // For the second read of an instruction: takes back what the first one, a hit, did to the cache.
 #define LIGHT_UNREAD { const auto& l = AheadLRU[--AheadLRUCount]; Cache[l.set].LRU = l.LRU; MA_until = prev_MA_until; }

 // A jump to an address in a register is light as long as the code there is not fetched through the bus.
 #define LIGHT_JUMP(target) { if(ECH_UNLIKELY((int32)(target) < 0)) { AHEAD_WAIT StepSync<which>(cur_ts); light_until = STEP_LEAVE; } }

 // "Interrupt-disabled" instruction(blocks interrupt from being taken for next instruction).
 // Use with BEGIN_OP_DLYIDIF()
 #define PART_OP_INTDIS DoIDIF<which, EmulateICache, DebugMode, false, true, false>();

 // The number keeps the compiler from merging the copies of StepNext(), one for each instruction.
 #define END_OP if(!EmulateICache && !DebugMode) { PC += 2; cur_ts = timestamp; cur_pc = PC; sscpu_timestamp_t ts = cur_ts; asm("" : "+r"(ts) : "i"(__COUNTER__)); light_until = StepNext<which>(ts); if(which) ahead = AheadOn; if(ECH_LIKELY(light_until != STEP_LEAVE)) goto SPEPRecover; return; } } break;

 #define END_LIGHT_OP if(!EmulateICache && !DebugMode) { PC += 2; cur_ts = timestamp; jit = SH2_JIT_RUN; cur_pc = PC; if(ECH_LIKELY(cur_ts <= light_until) && ECH_LIKELY(cur_pc != IdlePC)) goto LightNext; light_until = StepNext<which>(cur_ts); if(which) ahead = AheadOn; if(ECH_LIKELY(light_until != STEP_LEAVE)) goto SPEPRecover; return; } } break;

 #define WB_EX_CHECK(r) { }
 #define WB_WRITE(r, v) { R[(r)] = (v); }
 //
 //
 //
 //
 // MOV #imm,Rn
 //
 BEGIN_LIGHT_OP(MOV_IMM_REG)
	const unsigned n = instr_nyb2;
	const uint32 imm = (int8)instr;

	WB_EX_CHECK(n)

	R[n] = imm;
 END_LIGHT_OP


 //
 // MOV.W @(disp,PC),Rn
 //
 BEGIN_LIGHT_OP(MOV_W_PCREL_REG)
	const unsigned n = instr_nyb2;
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = PC + (d << 1);

	LIGHT_READ(uint16, v, ea)
	WB_WRITE(n, (int16)v);
 END_LIGHT_OP


 //
 // MOV.L @(disp,PC),Rn
 //
 BEGIN_LIGHT_OP(MOV_L_PCREL_REG)
	const unsigned n = instr_nyb2;
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = (PC &~ 0x3) + (d << 2);

	LIGHT_READ(uint32, v, ea)
	WB_WRITE(n, v);
 END_LIGHT_OP


 //
 // MOV Rm,Rn
 //
 BEGIN_LIGHT_OP(MOV_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = R[m];
 END_LIGHT_OP


 //
 // MOV.B Rm,@Rn
 //
 BEGIN_OP(MOV_B_REG_REGINDIR)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 val = R[m];
	const uint32 ea = R[n];

	MemWriteInline<uint8>(ea, val);
 END_OP


 //
 // MOV.W Rm,@Rn
 //
 BEGIN_OP(MOV_W_REG_REGINDIR)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 val = R[m];
	const uint32 ea = R[n];

	MemWriteInline<uint16>(ea, val);
 END_OP


 //
 // MOV.L Rm,@Rn
 //
 BEGIN_OP(MOV_L_REG_REGINDIR)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 val = R[m];
	const uint32 ea = R[n];

	MemWriteInline<uint32>(ea, val);
 END_OP


 //
 // MOV.B @Rm,Rn
 //
 BEGIN_LIGHT_OP(MOV_B_REGINDIR_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	LIGHT_READ(uint8, v, ea)
	WB_WRITE(n, (int8)v);
 END_LIGHT_OP


 //
 // MOV.W @Rm,Rn
 //
 BEGIN_LIGHT_OP(MOV_W_REGINDIR_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	LIGHT_READ(uint16, v, ea)
	WB_WRITE(n, (int16)v);
 END_LIGHT_OP


 //
 // MOV.L @Rm,Rn
 //
 BEGIN_LIGHT_OP(MOV_L_REGINDIR_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	LIGHT_READ(uint32, v, ea)
	WB_WRITE(n, v);
 END_LIGHT_OP


 //
 // MOV.B Rm,@-Rn
 //
 BEGIN_OP(MOV_B_REG_REGINDIRPD)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 val = R[m];
	uint32 ea;

	R[n] -= 1;
	ea = R[n];

	MemWriteInline<uint8>(ea, val);
 END_OP


 //
 // MOV.W Rm,@-Rn
 //
 BEGIN_OP(MOV_W_REG_REGINDIRPD)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 val = R[m];
	uint32 ea;

	R[n] -= 2;
	ea = R[n];

	MemWriteInline<uint16>(ea, val);
 END_OP


 //
 // MOV.L Rm,@-Rn
 //
 BEGIN_OP(MOV_L_REG_REGINDIRPD)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 val = R[m];
	uint32 ea;

	R[n] -= 4;
	ea = R[n];

	MemWriteInline<uint32>(ea, val);
 END_OP


 //
 // MOV.B @Rm+,Rn
 //
 BEGIN_LIGHT_OP(MOV_B_REGINDIRPI_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	uint32 ea;

	ea = R[m];
	R[m] += 1;

	LIGHT_READ_UNDO(uint8, v, ea, R[m] = ea)
	WB_WRITE(n, (int8)v);
 END_LIGHT_OP


 //
 // MOV.W @Rm+,Rn
 //
 BEGIN_LIGHT_OP(MOV_W_REGINDIRPI_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	uint32 ea;

	ea = R[m];
	R[m] += 2;

	LIGHT_READ_UNDO(uint16, v, ea, R[m] = ea)
	WB_WRITE(n, (int16)v);
 END_LIGHT_OP


 //
 // MOV.L @Rm+,Rn
 //
 BEGIN_LIGHT_OP(MOV_L_REGINDIRPI_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	uint32 ea;

	ea = R[m];
	R[m] += 4;

	LIGHT_READ_UNDO(uint32, v, ea, R[m] = ea)
	WB_WRITE(n, v);
 END_LIGHT_OP


 //
 // MOV.B R0,@(disp,Rn)
 //
 BEGIN_OP(MOV_B_REG0_REGINDIRDISP)
	const unsigned n = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[n] + (d << 0);

	MemWriteInline<uint8>(ea, R[0]);
 END_OP


 //
 // MOV.W R0,@(disp,Rn)
 //
 BEGIN_OP(MOV_W_REG0_REGINDIRDISP)
	const unsigned n = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[n] + (d << 1);

	MemWriteInline<uint16>(ea, R[0]);
 END_OP


 //
 // MOV.L Rm,@(disp,Rn)
 //
 BEGIN_OP(MOV_L_REG_REGINDIRDISP)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[n] + (d << 2);

	MemWriteInline<uint32>(ea, R[m]);
 END_OP


 //
 // MOV.B @(disp,Rm),R0
 //
 BEGIN_LIGHT_OP(MOV_B_REGINDIRDISP_REG0)
	const unsigned m = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[m] + (d << 0);

	LIGHT_READ(uint8, v, ea)
	WB_WRITE(0, (int8)v);
 END_LIGHT_OP


 //
 // MOV.W @(disp,Rm),R0
 //
 BEGIN_LIGHT_OP(MOV_W_REGINDIRDISP_REG0)
	const unsigned m = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[m] + (d << 1);

	LIGHT_READ(uint16, v, ea)
	WB_WRITE(0, (int16)v);
 END_LIGHT_OP


 //
 // MOV.L @(disp,Rm),Rn
 //
 BEGIN_LIGHT_OP(MOV_L_REGINDIRDISP_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[m] + (d << 2);

	LIGHT_READ(uint32, v, ea)
	WB_WRITE(n, v);
 END_LIGHT_OP


 //
 // MOV.B Rm,@(R0,Rn)
 //
 BEGIN_OP(MOV_B_REG_IDXREGINDIR)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[n];

	MemWrite<uint8>(ea, R[m]);
 END_OP


 //
 // MOV.W Rm,@(R0,Rn)
 //
 BEGIN_OP(MOV_W_REG_IDXREGINDIR)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[n];

	MemWrite<uint16>(ea, R[m]);
 END_OP


 //
 // MOV.L Rm,@(R0,Rn)
 //
 BEGIN_OP(MOV_L_REG_IDXREGINDIR)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[n];

	MemWrite<uint32>(ea, R[m]);
 END_OP


 //
 // MOV.B @(R0,Rm),Rn
 //
 BEGIN_LIGHT_OP(MOV_B_IDXREGINDIR_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[m];

	LIGHT_READ(uint8, v, ea)
	WB_WRITE(n, (int8)v);
 END_LIGHT_OP


 //
 // MOV.W @(R0,Rm),Rn
 //
 BEGIN_LIGHT_OP(MOV_W_IDXREGINDIR_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[m];

	LIGHT_READ(uint16, v, ea)
	WB_WRITE(n, (int16)v);
 END_LIGHT_OP


 //
 // MOV.L @(R0,Rm),Rn
 //
 BEGIN_LIGHT_OP(MOV_L_IDXREGINDIR_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[m];

	LIGHT_READ(uint32, v, ea)
	WB_WRITE(n, v);
 END_LIGHT_OP


 //
 // MOV.B R0,@(disp,GBR)
 //
 BEGIN_OP(MOV_B_REG0_GBRINDIRDISP)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 0);

	MemWrite<uint8>(ea, R[0]);
 END_OP


 //
 // MOV.W R0,@(disp,GBR)
 //
 BEGIN_OP(MOV_W_REG0_GBRINDIRDISP)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 1);

	MemWrite<uint16>(ea, R[0]);
 END_OP


 //
 // MOV.L R0,@(disp,GBR)
 //
 BEGIN_OP(MOV_L_REG0_GBRINDIRDISP)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 2);

	MemWrite<uint32>(ea, R[0]);
 END_OP


 //
 // MOV.B @(disp,GBR),R0
 //
 BEGIN_LIGHT_OP(MOV_B_GBRINDIRDISP_REG0)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 0);

	LIGHT_READ(uint8, v, ea)
	WB_WRITE(0, (int8)v);
 END_LIGHT_OP


 //
 // MOV.W @(disp,GBR),R0
 //
 BEGIN_LIGHT_OP(MOV_W_GBRINDIRDISP_REG0)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 1);

	LIGHT_READ(uint16, v, ea)
	WB_WRITE(0, (int16)v);
 END_LIGHT_OP


 //
 // MOV.L @(disp,GBR),R0
 //
 BEGIN_LIGHT_OP(MOV_L_GBRINDIRDISP_REG0)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 2);

	LIGHT_READ(uint32, v, ea)
	WB_WRITE(0, v);
 END_LIGHT_OP


 //
 // MOVA @(disp,PC),R0
 //
 BEGIN_LIGHT_OP(MOVA_PCREL_REG0)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = (PC &~ 0x3) + (d << 2);

	WB_EX_CHECK(0)

	R[0] = ea;
 END_LIGHT_OP


 //
 // MOVT Rn
 //
 BEGIN_LIGHT_OP(MOVT_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	R[n] = GetT();
 END_LIGHT_OP


 //
 // SWAP.B Rm,Rn
 //
 BEGIN_LIGHT_OP(SWAP_B_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = (R[m] & 0xFFFF0000) | ((R[m] << 8) & 0xFF00) | ((R[m] >> 8) & 0x00FF);
 END_LIGHT_OP


 //
 // SWAP.W Rm,Rn
 //
 BEGIN_LIGHT_OP(SWAP_W_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = (R[m] << 16) | (R[m] >> 16);
 END_LIGHT_OP


 //
 // XTRCT Rm,Rn
 //
 BEGIN_LIGHT_OP(XTRCT_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = (R[n] >> 16) | (R[m] << 16);
 END_LIGHT_OP


 //
 // ADD Rm,Rn
 //
 BEGIN_LIGHT_OP(ADD_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = R[n] + R[m];
 END_LIGHT_OP


 //
 // ADD #imm,Rn
 //
 BEGIN_LIGHT_OP(ADD_IMM_REG)
	const unsigned n = instr_nyb2;
	const uint32 imm = (int8)instr;

	WB_EX_CHECK(n)

	R[n] = R[n] + imm;
 END_LIGHT_OP


 //
 // ADDC Rm,Rn
 //
 BEGIN_LIGHT_OP(ADDC_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint64 result = (uint64)R[n] + R[m] + GetT();

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = result;
	SetT((result >> 32) & 1);
 END_LIGHT_OP


 //
 // ADDV Rm,Rn
 //
 BEGIN_LIGHT_OP(ADDV_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 result = R[n] + R[m];

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetT(((~(R[n] ^ R[m])) & (R[n] ^ result)) >> 31);
	R[n] = result;
 END_LIGHT_OP


 //
 // CMP/EQ #imm,R0
 //
 BEGIN_LIGHT_OP(CMP_EQ_IMM_REG0)
	const uint32 imm = (int8)instr;

	WB_EX_CHECK(0)

	SetT(imm == R[0]);
 END_LIGHT_OP


 //
 // CMP/EQ Rm,Rn
 //
 BEGIN_LIGHT_OP(CMP_EQ_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetT(R[n] == R[m]);
 END_LIGHT_OP


 //
 // CMP/HS Rm,Rn
 //
 BEGIN_LIGHT_OP(CMP_HS_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetT(R[n] >= R[m]);
 END_LIGHT_OP


 //
 // CMP/GE Rm,Rn
 //
 BEGIN_LIGHT_OP(CMP_GE_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetT((int32)R[n] >= (int32)R[m]);
 END_LIGHT_OP


 //
 // CMP/HI Rm,Rn
 //
 BEGIN_LIGHT_OP(CMP_HI_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetT(R[n] > R[m]);
 END_LIGHT_OP


 //
 // CMP/GT Rm,Rn
 //
 BEGIN_LIGHT_OP(CMP_GT_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetT((int32)R[n] > (int32)R[m]);
 END_LIGHT_OP


 //
 // CMP/PZ Rn
 //
 BEGIN_LIGHT_OP(CMP_PZ_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	SetT((int32)R[n] >= 0);
 END_LIGHT_OP


 //
 // CMP/PL Rn
 //
 BEGIN_LIGHT_OP(CMP_PL_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	SetT((int32)R[n] > 0);
 END_LIGHT_OP


 //
 // CMP/STR Rm,Rn
 //
 BEGIN_LIGHT_OP(CMP_STR_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 tmp = R[n] ^ R[m];
	unsigned new_T = 0;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	if(!(tmp & 0x000000FF)) new_T = 1;
	if(!(tmp & 0x0000FF00)) new_T = 1;
	if(!(tmp & 0x00FF0000)) new_T = 1;
	if(!(tmp & 0xFF000000)) new_T = 1;

	SetT(new_T);
 END_LIGHT_OP


 //
 // DIV1 Rm,Rn
 //
 BEGIN_LIGHT_OP(DIV1_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	uint32 tmp;
	bool new_Q;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	new_Q = R[n] >> 31;
	R[n] <<= 1;
	R[n] |= GetT();

	tmp = R[n];
	new_Q ^= GetM();

	if(!(GetQ() ^ GetM()))
	{
	 R[n] -= R[m];
	 new_Q ^= (R[n] > tmp);
	}
	else
	{
	 R[n] += R[m];
	 new_Q ^= (R[n] < tmp);
	}

	SetQ(new_Q);
	SetT(new_Q == GetM());
 END_LIGHT_OP


 //
 // DIV0S Rm,Rn
 //
 BEGIN_LIGHT_OP(DIV0S_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const unsigned new_Q = R[n] >> 31;
	const unsigned new_M = R[m] >> 31;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetQ(new_Q);
	SetM(new_M);
	SetT(new_Q != new_M);
 END_LIGHT_OP


 //
 // DIV0U 
 //
 BEGIN_LIGHT_OP(DIV0U)
	SetQ(false);
	SetM(false);
	SetT(false);
 END_LIGHT_OP


 //
 // DT 
 //
 BEGIN_LIGHT_OP(DT)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	R[n]--;
	SetT(!R[n]);
 END_LIGHT_OP


 //
 // EXTS.B Rm,Rn
 //
 BEGIN_LIGHT_OP(EXTS_B_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = (int8)R[m];
 END_LIGHT_OP


 //
 // EXTS.W Rm,Rn
 //
 BEGIN_LIGHT_OP(EXTS_W_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = (int16)R[m];
 END_LIGHT_OP


 //
 // EXTU.B Rm,Rn
 //
 BEGIN_LIGHT_OP(EXTU_B_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = (uint8)R[m];
 END_LIGHT_OP


 //
 // EXTU.W Rm,Rn
 //
 BEGIN_LIGHT_OP(EXTU_W_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = (uint16)R[m];
 END_LIGHT_OP


 //
 // MAC.L @Rm+,@Rn+
 //
 //  Pipeline: page 188(not implemented right here)
 BEGIN_LIGHT_OP(MAC_L)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	uint64 a, b, sum;
	int32 m0, m1;

	// Order confirmed.
	const sscpu_timestamp_t prev_MA_until = MA_until;
	LIGHT_READ(uint32, v0, R[m])
	m0 = (int32)v0;
	R[m] += 4;
	LIGHT_READ_UNDO(uint32, v1, R[n], R[m] -= 4; LIGHT_UNREAD)
	m1 = (int32)v1;
	R[n] += 4;

	a = GetMAC64();
	b = (int64)m0 * m1;
	sum = a + b;

	if(GetS() && sum > 0x00007FFFFFFFFFFFULL && sum < 0xFFFF800000000000ULL)
	{
	 if((int32)(m0 ^ m1) < 0)
	  sum = 0xFFFF800000000000ULL;
	 else
	  sum = 0x00007FFFFFFFFFFFULL;
	}

	SetMAC64(sum);

	timestamp++;
 END_LIGHT_OP


 //
 // MAC.W @Rm+,@Rn+
 //
 //  Pipeline: page 180(not implemented right here)
 BEGIN_LIGHT_OP(MAC_W)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	int16 m0, m1;

	// Order confirmed.
	const sscpu_timestamp_t prev_MA_until = MA_until;
	LIGHT_READ(uint16, v0, R[m])
	m0 = (int16)v0;
	R[m] += 2;
	LIGHT_READ_UNDO(uint16, v1, R[n], R[m] -= 2; LIGHT_UNREAD)
	m1 = (int16)v1;
	R[n] += 2;

	if(GetS())
	{
	 int32 b = (int32)m0 * m1;
	 uint64 sum = (int64)(int32)MACL + b;

	 if(sum > 0x000000007FFFFFFFULL && sum < 0xFFFFFFFF80000000ULL)
	 {
	  MACH |= 1;

	  if(b < 0)
	   sum = 0x80000000ULL;
	  else
	   sum = 0x7FFFFFFFULL;
	 }

	 MACL = sum;
	}
	else
	 SetMAC64(GetMAC64() + (int64)m0 * m1);

	timestamp++;
 END_LIGHT_OP


 //
 // DMULS.L Rm,Rn
 //
 //  Pipeline: page 215 (not implemented here totally correctly)
 BEGIN_LIGHT_OP_DLYIDIF(DMULS_L_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint64 result = (int64)(int32)R[n] * (int32)R[m];

	timestamp++;

	MA_until = std::max<sscpu_timestamp_t>(std::max<sscpu_timestamp_t>(MA_until, MM_until), timestamp + 1);
	MM_until = MA_until + 4;
	PART_OP_NORMIDIF

	MACL = result >> 0;
	MACH = result >> 32;
 END_LIGHT_OP


 //
 // DMULU.L Rm,Rn
 //
 //  Pipeline: page 215 (not implemented here totally correctly)
 BEGIN_LIGHT_OP_DLYIDIF(DMULU_L_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint64 result = (uint64)R[n] * R[m];

	timestamp++;

	MA_until = std::max<sscpu_timestamp_t>(std::max<sscpu_timestamp_t>(MA_until, MM_until), timestamp + 1);
	MM_until = MA_until + 4;
	PART_OP_NORMIDIF

	MACL = result >> 0;
	MACH = result >> 32;
 END_LIGHT_OP


 //
 // MUL.L Rm,Rn
 //
 //  Pipeline: page 215 (not implemented here totally correctly)
 BEGIN_LIGHT_OP_DLYIDIF(MUL_L_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	timestamp++;

	MA_until = std::max<sscpu_timestamp_t>(std::max<sscpu_timestamp_t>(MA_until, MM_until), timestamp + 1);
	MM_until = MA_until + 4;
	PART_OP_NORMIDIF

	MACL = R[n] * R[m];
 END_LIGHT_OP


 //
 // MULS.W Rm,Rn
 //
 //  Pipeline: page 207
 BEGIN_LIGHT_OP(MULS_W_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	MA_until = std::max<sscpu_timestamp_t>(std::max<sscpu_timestamp_t>(MA_until, MM_until), timestamp + 1);
	MM_until = MA_until + 2;

	MACL = (int16)R[n] * (int16)R[m];
 END_LIGHT_OP


 //
 // MULU.W Rm,Rn
 //
 //  Pipeline: page 207
 BEGIN_LIGHT_OP(MULU_W_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	MA_until = std::max<sscpu_timestamp_t>(std::max<sscpu_timestamp_t>(MA_until, MM_until), timestamp + 1);
	MM_until = MA_until + 2;

	MACL = (uint32)(uint16)R[n] * (uint32)(uint16)R[m];
 END_LIGHT_OP


 //
 // NEG Rm,Rn
 //
 BEGIN_LIGHT_OP(NEG_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = -R[m];
 END_LIGHT_OP


 //
 // NEGC Rm,Rn
 //
 BEGIN_LIGHT_OP(NEGC_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint64 result = (uint64)0 - R[m] - GetT();

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = result;
	SetT((result >> 32) & 1);
 END_LIGHT_OP


 //
 // SUB Rm,Rn
 //
 BEGIN_LIGHT_OP(SUB_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = R[n] - R[m];
 END_LIGHT_OP


 //
 // SUBC Rm,Rn
 //
 BEGIN_LIGHT_OP(SUBC_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint64 result = (uint64)R[n] - R[m] - GetT();

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = result;
	SetT((result >> 32) & 1);
 END_LIGHT_OP


 //
 // SUBV Rm,Rn
 //
 BEGIN_LIGHT_OP(SUBV_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;
	const uint32 result = R[n] - R[m];

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetT((((R[n] ^ R[m])) & (R[n] ^ result)) >> 31);
	R[n] = result;
 END_LIGHT_OP


 //
 // AND Rm,Rn
 //
 BEGIN_LIGHT_OP(AND_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = R[n] & R[m];
 END_LIGHT_OP


 //
 // AND #imm,R0
 //
 BEGIN_LIGHT_OP(AND_IMM_REG0)
	const unsigned imm = (uint8)instr;

	WB_EX_CHECK(0)

	R[0] = R[0] & imm;
 END_LIGHT_OP


 //
 // AND.B #imm,@(R0,GBR)
 //
 BEGIN_OP(AND_B_IMM_IDXGBRINDIR)
	const unsigned imm = (uint8)instr;
	const uint32 ea = R[0] + GBR;
	uint32 tmp;

	tmp = MemRead<uint8>(ea);
	timestamp++;
	tmp &= imm;
	MemWrite<uint8>(ea, tmp);
	timestamp++;
 END_OP


 //
 // NOT Rm,Rn
 //
 BEGIN_LIGHT_OP(NOT_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = ~R[m];
 END_LIGHT_OP


 //
 // OR Rm,Rn
 //
 BEGIN_LIGHT_OP(OR_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] |= R[m];
 END_LIGHT_OP


 //
 // OR #imm,R0
 //
 BEGIN_LIGHT_OP(OR_IMM_REG0)
	const unsigned imm = (uint8)instr;

	WB_EX_CHECK(0)

	R[0] |= imm;
 END_LIGHT_OP


 //
 // OR.B #imm,@(R0,GBR)
 //
 BEGIN_OP(OR_B_IMM_IDXGBRINDIR)
	const unsigned imm = (uint8)instr;
	const uint32 ea = R[0] + GBR;
	uint32 tmp;

	tmp = MemRead<uint8>(ea);
	timestamp++;
	tmp |= imm;
	MemWrite<uint8>(ea, tmp);
	timestamp++;
 END_OP


 //
 // TAS.B @Rn
 //
 BEGIN_OP(TAS_B_REGINDIR)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n];
	uint8 tmp;

	SH7095_BusLock++;
	tmp = ExtBusRead<uint8, false>(ea);	// FIXME: Address error on invalid address(>= 0x40000000 ?).
	timestamp = SH7095_mem_timestamp;

	SetT(!tmp);

	tmp |= 0x80;

	MemWrite<uint8>(ea, tmp);
	SH7095_BusLock--;

	timestamp += 3;
 END_OP


 //
 // TST Rm,Rn
 //
 BEGIN_LIGHT_OP(TST_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	SetT(!(R[n] & R[m]));
 END_LIGHT_OP


 //
 // TST #imm,R0
 //
 BEGIN_LIGHT_OP(TST_IMM_REG0)
	const unsigned imm = (uint8)instr;

	WB_EX_CHECK(0)

	SetT(!(R[0] & imm));
 END_LIGHT_OP


 //
 // TST.B #imm,@(R0,GBR)
 //
 BEGIN_OP(TST_B_IMM_IDXGBRINDIR)
	const unsigned imm = (uint8)instr;
	const uint32 ea = R[0] + GBR;
	uint32 tmp;

	tmp = MemRead<uint8>(ea);
	timestamp++;
	SetT(!(tmp & imm));
	timestamp++;
 END_OP


 //
 // XOR Rm,Rn
 //
 BEGIN_LIGHT_OP(XOR_REG_REG)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	WB_EX_CHECK(n)
	WB_EX_CHECK(m)

	R[n] = R[n] ^ R[m];
 END_LIGHT_OP


 //
 // XOR #imm,R0
 //
 BEGIN_LIGHT_OP(XOR_IMM_REG0)
	const unsigned imm = (uint8)instr;

	WB_EX_CHECK(0)

	R[0] = R[0] ^ imm;
 END_LIGHT_OP


 //
 // XOR.B #imm,@(R0,GBR)
 //
 BEGIN_OP(XOR_B_IMM_IDXGBRINDIR)
	const unsigned imm = (uint8)instr;
	const uint32 ea = R[0] + GBR;
	uint32 tmp;

	tmp = MemRead<uint8>(ea);
	timestamp++;
	tmp ^= imm;
	MemWrite<uint8>(ea, tmp);
	timestamp++;
 END_OP


 //
 // ROTL Rn
 //
 BEGIN_LIGHT_OP(ROTL_REG)
	const unsigned n = instr_nyb2;
	const unsigned rotbit = R[n] >> 31;

	WB_EX_CHECK(n)

	R[n] = (R[n] << 1) | rotbit;
	SetT(rotbit);
 END_LIGHT_OP


 //
 // ROTR Rn
 //
 BEGIN_LIGHT_OP(ROTR_REG)
	const unsigned n = instr_nyb2;
	const unsigned rotbit = R[n] & 1;

	WB_EX_CHECK(n)

	R[n] = (R[n] >> 1) | (rotbit << 31);
	SetT(rotbit);
 END_LIGHT_OP


 //
 // ROTCL Rn
 //
 BEGIN_LIGHT_OP(ROTCL_REG)
	const unsigned n = instr_nyb2;
	const unsigned rotbit = R[n] >> 31;

	WB_EX_CHECK(n)

	R[n] = (R[n] << 1) | GetT();
	SetT(rotbit);
 END_LIGHT_OP


 //
 // ROTCR Rn
 //
 BEGIN_LIGHT_OP(ROTCR_REG)
	const unsigned n = instr_nyb2;
	const unsigned rotbit = R[n] & 1;

	WB_EX_CHECK(n)

	R[n] = (R[n] >> 1) | (GetT() << 31);
	SetT(rotbit);
 END_LIGHT_OP


 //
 // SHAR Rn
 //
 BEGIN_LIGHT_OP(SHAR_REG)
	const unsigned n = instr_nyb2;
	const unsigned shbit = R[n] & 1;

	WB_EX_CHECK(n)

	R[n] = (int32)R[n] >> 1;
	SetT(shbit);
 END_LIGHT_OP


 //
 // SHLL Rn
 //
 BEGIN_LIGHT_OP(SHLL_REG)
	const unsigned n = instr_nyb2;
	const unsigned shbit = R[n] >> 31;

	WB_EX_CHECK(n)

	R[n] <<= 1;
	SetT(shbit);
 END_LIGHT_OP


 //
 // SHLR Rn
 //
 BEGIN_LIGHT_OP(SHLR_REG)
	const unsigned n = instr_nyb2;
	const unsigned shbit = R[n] & 1;

	WB_EX_CHECK(n)

	R[n] >>= 1;
	SetT(shbit);
 END_LIGHT_OP


 //
 // SHLL2 Rn
 //
 BEGIN_LIGHT_OP(SHLL2_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	R[n] <<= 2;
 END_LIGHT_OP


 //
 // SHLR2 Rn
 //
 BEGIN_LIGHT_OP(SHLR2_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	R[n] >>= 2;
 END_LIGHT_OP


 //
 // SHLL8 Rn
 //
 BEGIN_LIGHT_OP(SHLL8_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	R[n] <<= 8;
 END_LIGHT_OP


 //
 // SHLR8 Rn
 //
 BEGIN_LIGHT_OP(SHLR8_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	R[n] >>= 8;
 END_LIGHT_OP


 //
 // SHLL16 Rn
 //
 BEGIN_LIGHT_OP(SHLL16_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	R[n] <<= 16;
 END_LIGHT_OP


 //
 // SHLR16 Rn
 //
 BEGIN_LIGHT_OP(SHLR16_REG)
	const unsigned n = instr_nyb2;

	WB_EX_CHECK(n)

	R[n] >>= 16;
 END_LIGHT_OP


 //
 // BF 
 //
 BEGIN_LIGHT_OP(BF)
	CondRelBranch<which, EmulateICache, DebugMode, false>(!GetT(), (uint32)(int8)instr << 1);
 END_LIGHT_OP


 //
 // BF/S 
 //
 BEGIN_LIGHT_OP(BF_S)
	CondRelBranch<which, EmulateICache, DebugMode, true>(!GetT(), (uint32)(int8)instr << 1);
 END_LIGHT_OP


 //
 // BT 
 //
 BEGIN_LIGHT_OP(BT)
	CondRelBranch<which, EmulateICache, DebugMode, false>(GetT(), (uint32)(int8)instr << 1);
 END_LIGHT_OP


 //
 // BT/S 
 //
 BEGIN_LIGHT_OP(BT_S)
	CondRelBranch<which, EmulateICache, DebugMode, true>(GetT(), (uint32)(int8)instr << 1);
 END_LIGHT_OP


 //
 // BRA 
 //
 BEGIN_LIGHT_OP_DLYIDIF(BRA)
	UCRelDelayBranch<which, EmulateICache, DebugMode>((uint32)sign_x_to_s32(12, instr) << 1);
 END_LIGHT_OP


 //
 // BRAF Rm
 //
 BEGIN_LIGHT_OP_DLYIDIF(BRAF_REG)
	const unsigned m = instr_nyb2;

	LIGHT_JUMP(PC + R[m])
	UCRelDelayBranch<which, EmulateICache, DebugMode>(R[m]);
 END_LIGHT_OP


 //
 // BSR 
 //
 BEGIN_LIGHT_OP_DLYIDIF(BSR)
	PR = PC;

	UCRelDelayBranch<which, EmulateICache, DebugMode>((uint32)sign_x_to_s32(12, instr) << 1);
 END_LIGHT_OP


 //
 // BSRF Rm
 //
 BEGIN_LIGHT_OP_DLYIDIF(BSRF_REG)
	const unsigned m = instr_nyb2;

	LIGHT_JUMP(PC + R[m])
	PR = PC;

	UCRelDelayBranch<which, EmulateICache, DebugMode>(R[m]);
 END_LIGHT_OP


 //
 // JMP @Rm
 //
 BEGIN_LIGHT_OP_DLYIDIF(JMP_REGINDIR)
	const unsigned m = instr_nyb2;

	LIGHT_JUMP(R[m])
	UCDelayBranch<which, EmulateICache, DebugMode>(R[m]);
 END_LIGHT_OP


 //
 // JSR @Rm
 //
 BEGIN_LIGHT_OP_DLYIDIF(JSR_REGINDIR)
	const unsigned m = instr_nyb2;

	LIGHT_JUMP(R[m])
	PR = PC;

	UCDelayBranch<which, EmulateICache, DebugMode>(R[m]);
 END_LIGHT_OP


 //
 // RTS 
 //
 BEGIN_LIGHT_OP_DLYIDIF(RTS)
	LIGHT_JUMP(PR)
	UCDelayBranch<which, EmulateICache, DebugMode>(PR);
 END_LIGHT_OP


 //
 // CLRT 
 //
 BEGIN_LIGHT_OP(CLRT)
	SetT(false);
 END_LIGHT_OP


 //
 // CLRMAC 
 //
 BEGIN_LIGHT_OP(CLRMAC)
	MACH = 0;
	MACL = 0;
 END_LIGHT_OP


 //
 // LDC 
 //
 BEGIN_OP_DLYIDIF(LDC)
	const unsigned m = instr_nyb2;
	const unsigned cri = (instr >> 4) & 0x3;

	CtrlRegs[cri] = R[m];
	if(cri == 0)
	{
	 SR &= 0x3F3;
	 RecalcPendingIntPEX();
	}
	PART_OP_INTDIS
 END_OP

 //
 // LDC.L 
 //
 // Pipeline: page 233
 //
 BEGIN_OP_DLYIDIF(LDC_L)
	const unsigned m = instr_nyb2;
	const unsigned cri = (instr >> 4) & 0x3;
	uint32 ea;

	ea = R[m];
	R[m] += 4;

	timestamp++;
	CtrlRegs[cri] = MemRead<uint32>(ea);
	if(cri == 0)
	{
	 SR &= 0x3F3;
	 RecalcPendingIntPEX();
	}

	timestamp++;
	PART_OP_INTDIS
 END_OP


 //
 // LDS 
 //
 BEGIN_LIGHT_OP_DLYIDIF(LDS)
	const unsigned m = instr_nyb2;
	const unsigned sri = (instr >> 4) & 0x3;

	SysRegs[sri] = R[m];
	PART_OP_INTDIS
 END_LIGHT_OP


 //
 // LDS.L 
 //
 BEGIN_LIGHT_OP_DLYIDIF(LDS_L)	// Pipeline same as ordinary load instruction
	const unsigned m = instr_nyb2;
	const unsigned sri = (instr >> 4) & 0x3;
	uint32 ea;

	ea = R[m];
	R[m] += 4;

	PART_OP_INTDIS

	LIGHT_READ_UNDO(uint32, v, ea, R[m] = ea)
	SysRegs[sri] = v;
 END_LIGHT_OP


 //
 // NOP 
 //
 BEGIN_LIGHT_OP(NOP)
 END_LIGHT_OP


 //
 // RTE 
 //
 // Pipeline: page 241
 //
 BEGIN_OP(RTE)
	uint32 new_PC;

	new_PC = MemRead<uint32>(R[15]);
	R[15] += 4;

	SR = MemRead<uint32>(R[15]);
	RecalcPendingIntPEX();
	R[15] += 4;

	timestamp++;

	Branch<which, EmulateICache, DebugMode, true>(new_PC);
 END_OP


 //
 // SETT 
 //
 BEGIN_LIGHT_OP(SETT)
	SetT(true);
 END_LIGHT_OP


 //
 // SLEEP 
 //
 BEGIN_OP_DLYIDIF(SLEEP)
	//
	// Standby mode time yay?
	//
	if(ECH_UNLIKELY(SBYCR & 0x80))
	{
	 IdleTaint = true;

	 for(unsigned ch = 0; ch < 2; ch++)
	 {
	  DMACH[ch].CHCR = 0x00;
	  DMACH[ch].CHCRM = 0x00;
	 }
	 DMAOR = 0x00;
	 DMA_RecalcRunning();
	 RecalcPendingIntPEX();
	 //
	 //
	 FRT_Reset();
	 //
	 //
	 WDT_StandbyReset();
	 //
	 //
	 SCI_Reset();
	 //
	 //

	 timestamp++;
	 Pipe_ID = (Pipe_ID & 0x00FFFFFF) | (0x7E << 24);

	 Standby = true;

	 return;
	}

	if(ECH_LIKELY(!EPending))
	{
	 timestamp += 3;
	 return;
	}
	else
	{
	 DoIDIF<which, EmulateICache, DebugMode, false, false, false>();
	}
 END_OP

 BEGIN_OP_DLYIDIF(PSEUDO_STANDBY)
	IdleTaint = true;
	if(ECH_LIKELY(Standby))
	{
	 timestamp += 7;
	 return;
	}
	else 
	{

	 FRT_Reset();	// Reset again(for the counter) because we didn't stop clocking it.

	 DoIDIF<which, EmulateICache, DebugMode, false, false, false>();
	}
 END_OP

 //
 // STC 
 //
 BEGIN_OP_DLYIDIF(STC)
	const unsigned n = instr_nyb2;
	const unsigned cri = (instr >> 4) & 0x3;

	R[n] = CtrlRegs[cri];
	PART_OP_INTDIS
 END_OP


 //
 // STC.L 
 //
 // pipeline: page 234
 BEGIN_OP_DLYIDIF(STC_L)
	const unsigned n = instr_nyb2;
	const unsigned cri = (instr >> 4) & 0x3;
	uint32 ea;

	R[n] -= 4;
	ea = R[n];

	MemWrite<uint32>(ea, CtrlRegs[cri]);
	timestamp++;
	PART_OP_INTDIS
 END_OP


 //
 // STS 
 //
 BEGIN_LIGHT_OP_DLYIDIF(STS)
	const unsigned n = instr_nyb2;
	const unsigned sri = (instr >> 4) & 0x3;

	R[n] = SysRegs[sri];
	PART_OP_INTDIS
 END_LIGHT_OP


 //
 // STS.L 
 //
 BEGIN_OP_DLYIDIF(STS_L)	// Pipeline same as ordinary store instruction
	const unsigned n = instr_nyb2;
	const unsigned sri = (instr >> 4) & 0x3;
	uint32 ea;

	R[n] -= 4;
	ea = R[n];

	MemWrite<uint32>(ea, SysRegs[sri]);

	PART_OP_INTDIS
 END_OP


 //
 // TRAPA #imm
 //
 // Saved PC is the address of the instruction after the TRAPA instruction
 //
 BEGIN_OP_DLYIDIF(TRAPA)
	const unsigned imm = (uint8)instr;

	PC -= 2;
	Branch<which, EmulateICache, -DebugMode, false>(Exception<DebugMode>(EXCEPTION_TRAP, imm));
 END_OP


 /*
 **
 **
 */
 //
 // Illegal Instruction
 //
 // Saved PC is the address of the illegal instruction.
 //
 BEGIN_OP_DLYIDIF(ILLEGAL)
	PC -= 4;
	Branch<which, EmulateICache, -DebugMode, false>(Exception<DebugMode>(EXCEPTION_ILLINSTR, VECNUM_ILLINSTR));
 END_OP

 //
 // Illegal Slot Instruction
 //
 // Saved PC is the effective target address of the jump.
 //
 BEGIN_OP_DLYIDIF(SLOT_ILLEGAL)
	PC -= 2;
	Branch<which, EmulateICache, -DebugMode, false>(Exception<DebugMode>(EXCEPTION_ILLSLOT, VECNUM_ILLSLOT));
 END_OP

 //
 // Pending exception(address error/interrupt)
 //
 BEGIN_OP_DLYIDIF(PSEUDO_EPENDING)
	IdleTaint = true;
	uint32 new_PC = 0;

	//
	// Priority here(listed highest to lowest):
	//  External halt
	//   Power
	//    Reset
	//     Pseudo DMA burst(hacky abusey thing to stall the CPU, should be above everything but reset/power and ext halt otherwise kaboom!).
	//      CPU address error
	//       DMA address error
	//        NMI
	//         Interrupt (final else, may be called quasi-spuriously)
	//
	#define TPP(x) (Pipe_ID & (1U << ((x) + EPENDING_PEXBITS_SHIFT)))
	//
	// Test against Pipe_ID, reset bits in EPending(if appropriate).
	//
	if(ECH_UNLIKELY(TPP(PEX_PSEUDO_EXTHALT)))
	{
	 //SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] Ext halt begin: Pipe_ID=0x%08x PC=0x%08x\n", cpu_name, Pipe_ID, PC);
	 Pipe_ID = (Pipe_ID & 0x00FFFFFF) | (0xFE << 24);
	 return;
	}
	else if(ECH_UNLIKELY(TPP(PEX_POWERON) || TPP(PEX_RESET)))
	{
         if(TPP(PEX_POWERON))
	 {
	  EPending = 0;
	  new_PC = Exception<DebugMode>(EXCEPTION_POWERON, VECNUM_POWERON);
	 }
	 else
	 {
	  EPending = 0;
	  new_PC = Exception<DebugMode>(EXCEPTION_RESET, VECNUM_RESET);
	 }
	}
	else if(ECH_UNLIKELY(TPP(PEX_PSEUDO_DMABURST)))
	{
	 //SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] Burst begin: Pipe_ID=0x%08x PC=0x%08x\n", cpu_name, Pipe_ID, PC);
	 Pipe_ID = (Pipe_ID & 0x00FFFFFF) | (0xFE << 24);
	 return;
	}
	else if(ECH_UNLIKELY(TPP(PEX_CPUADDR)))
	{
	 PC -= 4;
	 ClearPEX(PEX_CPUADDR);
	 new_PC = Exception<DebugMode>(EXCEPTION_CPUADDR, VECNUM_CPUADDR);
	 ClearPEX(PEX_CPUADDR);	// Infinite recursive address errors are not good(stack wraparound could clobber backup memory).
	}
	else if(ECH_UNLIKELY(TPP(PEX_DMAADDR)))
	{
	 PC -= 4;
	 ClearPEX(PEX_DMAADDR);
	 new_PC = Exception<DebugMode>(EXCEPTION_DMAADDR, VECNUM_DMAADDR);
	}
	else if(TPP(PEX_NMI))
	{
	 PC -= 4;
	 ClearPEX(PEX_NMI);
	 new_PC = Exception<DebugMode>(EXCEPTION_NMI, VECNUM_NMI);
	 //
	 //
	 //
	 SR |= 0xF << 4;
	 RecalcPendingIntPEX();
	}
	else	// Int
	{
	 uint8 ipr;

	 ipr = GetPendingInt(NULL);

	 if(ECH_LIKELY(ipr > ((SR >> 4) & 0xF)))
	 {
	  uint8 vecnum;

	  // Note: GetPendingInt() may call ExIVecFetch(), which may call SetIRL with a new value, so be
	  // careful to use the "old" value here.
	  GetPendingInt(&vecnum);

	  PC -= 4;
	  new_PC = Exception<DebugMode>(EXCEPTION_INT, vecnum);
	  //
	  //
	  //
	  SR &= ~(0xF << 4);
	  SR |= ipr << 4;
	  RecalcPendingIntPEX();
	 }
	 else
	 {
	  // 
	  // Can happen like so(note for future testing):
	  //
	  // (WDT interval timer IRQ pending here)
	  //
	  // WTCSR_R;
	  // asm volatile(
	  //	"ldc %0,SR\n\t"
	  //	"mov.w %2, @%1\n\t"
	  //	:
	  //	:"r"(0), "r"(0xFFFFFE88), "r"(0xA500 | 0x00)
	  // 	: "memory");
	  //

	  Pipe_ID = (uint16)Pipe_ID;
	  Pipe_ID |= InstrDecodeTab[Pipe_ID] << 24;
	  cur_ts = timestamp;
	  cur_pc = PC;
	  light_until = STEP_LEAVE;
	  goto SPEPRecover;
	 }
	}
	//
	//
	//
	Branch<which, EmulateICache, -DebugMode, false>(new_PC);
 END_OP

 BEGIN_OP_DLYIDIF(PSEUDO_DMABURST)
	IdleTaint = true;
	if(ECH_LIKELY(DMA_InBurst() || ExtHalt))
	{
	 timestamp += 7;
	 return;
	}
	else
	{
	 ClearPEX(PEX_PSEUDO_DMABURST);
	 ClearPEX(PEX_PSEUDO_EXTHALT);

	 //
	 // Recover Pipe_ID opcode field; only use Pipe_ID for this, not EPending, otherwise
	 // we may accidentally allow an interrupt to occur immediately after an interrupt-disabled instruction.
	 //
	 Pipe_ID &= 0x00FFFFFF;
	 Pipe_ID &= ~(1U << (PEX_PSEUDO_DMABURST + EPENDING_PEXBITS_SHIFT));
	 Pipe_ID &= ~(1U << (PEX_PSEUDO_EXTHALT + EPENDING_PEXBITS_SHIFT));
	 Pipe_ID |= InstrDecodeTab[(uint16)Pipe_ID] << 24;
	 if(Pipe_ID & (0xFF << EPENDING_PEXBITS_SHIFT))
	  Pipe_ID |= EPENDING_OP_OR;

	 //SS_DBG(SS_DBG_WARNING | SS_DBG_SH2, "[%s] Burst/External halt end: Pipe_ID=0x%08x PC=0x%08x\n", cpu_name, Pipe_ID, PC);
	 return;
	}
 END_OP


 #undef BEGIN_OP
 #undef BEGIN_OP_DLYIDIF
 #undef END_OP
 #undef BEGIN_LIGHT_OP
 #undef BEGIN_LIGHT_OP_DLYIDIF
 #undef END_LIGHT_OP
 #undef LIGHT_READ
 #undef LIGHT_READ_UNDO
 #undef LIGHT_UNREAD
 #undef LIGHT_JUMP
 #undef AHEAD_WAIT
 }

 PC += 2;
}


//
//
// Idle-loop virtualization; see the comment in sh7095.h.
//
// Exactness argument: while no taint source fires, a step's effect is a function of the
// state captured in IdleRec (plus the cache tags/data, which only change through tainting
// accesses, and the instruction words, which are watched) and is invariant under shifting
// every live time field by the same even amount.  (The only absolute-time dependencies are
// the "(MA_until + 11) & ~1" on-chip read timing, hence the even period requirement, and
// FRT/WDT counting, which FRT_WDT_Update() evaluates lazily from FRT.lastts and which
// telescopes exactly; IdleLimit keeps replayed steps strictly before the next tick that
// changes FRT/WDT flags and before FRT_WDT_NextTS, where Step() itself acts.)  Hence a
// recorded period repeats exactly until something external modifies the CPU or the code,
// and every external entry point materializes the state first (IdleExtGuard).
//
static const unsigned idle_ts_count = 5;

void SH7095::IdleCapture(IdleRec* r) const
{
 memcpy(r->R, R, sizeof(R));
 r->PC = PC;
 r->SR = SR;
 r->GBR = GBR;
 r->VBR = VBR;
 r->MACH = MACH;
 r->MACL = MACL;
 r->PR = PR;
 r->EPending = EPending;
 r->Pipe_ID = Pipe_ID;
 r->Pipe_IF = Pipe_IF;
 r->IBuffer = IBuffer;
 r->TS[0] = timestamp;
 r->TS[1] = MA_until;
 r->TS[2] = MM_until;
 r->TS[3] = write_finish_timestamp;
 r->TS[4] = divide_finish_timestamp;
 r->FTCSR = FRT.FTCSR;
 r->FTCSRM = FRT.FTCSRM;
 for(unsigned i = 0; i < 64; i++)
  r->LRU[i] = Cache[i].LRU;
}

static INLINE uint32 IdleChangedRegs(const SH7095::IdleRec& a, const SH7095::IdleRec& b)
{
 uint32 ret = 0;

 for(unsigned n = 0; n < 16; n++)
  ret |= (uint32)(a.R[n] != b.R[n]) << n;

 return ret;
}

static INLINE bool IdleSameNonTime(const SH7095::IdleRec& a, const SH7095::IdleRec& b, const uint32 free_regs = 0)
{
 return !(IdleChangedRegs(a, b) &~ free_regs) && a.PC == b.PC && a.SR == b.SR && a.GBR == b.GBR && a.VBR == b.VBR &&
	a.MACH == b.MACH && a.MACL == b.MACL && a.PR == b.PR && a.EPending == b.EPending && a.Pipe_ID == b.Pipe_ID &&
	a.Pipe_IF == b.Pipe_IF && a.IBuffer == b.IBuffer && a.FTCSR == b.FTCSR && a.FTCSRM == b.FTCSRM &&
	!memcmp(a.LRU, b.LRU, sizeof(a.LRU));
}

//
// Is b the same as a, one period later?  Live time fields must advance by the period, stale
// ones must stay put in the past (so they never win a max() against a live one).
//
bool SH7095::IdleSamePeriodic(const IdleRec& a, const IdleRec& b, int32* delta, uint8* moving) const
{
 const int32 d = b.TS[0] - a.TS[0];

 if(d <= 0 || (d & 1) || !IdleSameNonTime(a, b))
  return false;

 uint8 m = 1;

 for(unsigned i = 1; i < idle_ts_count; i++)
 {
  if(b.TS[i] - a.TS[i] == d)
   m |= 1U << i;
  else if(b.TS[i] != a.TS[i] || a.TS[i] > a.TS[0])
   return false;
 }

 *delta = d;
 *moving = m;
 return true;
}

bool SH7095::IdleMatches(const IdleRec& rec, int32 shift) const
{
 IdleRec cur;

 IdleCapture(&cur);

 if(!IdleSameNonTime(rec, cur))
  return false;

 for(unsigned i = 0; i < idle_ts_count; i++)
 {
  if(cur.TS[i] != rec.TS[i] + (((IdleMoving >> i) & 1) ? shift : 0))
   return false;
 }

 return true;
}

void SH7095::IdleReset(void)
{
 if(IdleWatchOwner == this)
 {
  IdleWatchOwner = NULL;
  IdleWatchLo = ~0U;
  IdleWatchLen = 0;
 }

 AheadOn = false;
 IdleTaint = true;
 IdleRecording = false;
 IdleVirtual = false;
 IdleHaveRec = false;
 IdleSnapValid = false;
 IdleMisses = 0;
 IdlePC = ~0U;
 IdleBackoff = 64;
 IdleCountdown = IdleBackoff;
 IdleLastHit = 0;
 IdleSteps = 0;
 IdleCounters = 0;
}

//
// First timestamp at which a step could see FRT/WDT state other than what lazy evaluation
// from FRT.lastts gives: the next tick that sets a flag (FRC wrap, OCRA/OCRB match, WDT
// overflow), or FRT_WDT_NextTS (where Step() itself updates and recalculates).
//
sscpu_timestamp_t SH7095::IdleEventLimit(void) const
{
 sscpu_timestamp_t ret = FRT_WDT_NextTS;

 if((FRT.TCR & 0x3) != 0x3)
 {
  const uint32 s = 3 + ((FRT.TCR & 0x3) << 1);
  const uint32 frc = FRT.FRC;
  uint32 d = ((0x0000 - frc - 1) & 0xFFFF) + 1;

  d = std::min<uint32>(d, ((FRT.OCR[0] - frc - 1) & 0xFFFF) + 1);
  d = std::min<uint32>(d, ((FRT.OCR[1] - frc - 1) & 0xFFFF) + 1);

  ret = std::min<sscpu_timestamp_t>(ret, FRT.lastts + (int32)((d << s) - (FRT_WDT_ClockDivider & ((1U << s) - 1))));
 }

 if(WDT.WTCSR & 0x28)
 {
  const unsigned s = wdt_cstab[WDT.WTCSR & 0x7];

  ret = std::min<sscpu_timestamp_t>(ret, FRT.lastts + (int32)(((0x100 - WDT.WTCNT) << s) - (FRT_WDT_ClockDivider & ((1U << s) - 1))));
 }

 return ret;
}

//
// The slave ahead of its time; see the comment in sh7095.h.
//
INLINE void SH7095::AheadStart(void)
{
 static_assert(offsetof(SH7095, IBuffer) + sizeof(IBuffer) - offsetof(SH7095, R) == 31 * sizeof(uint32), "registers are not in a row");

 memcpy(AheadState, R, 31 * sizeof(uint32));
 JitAhead.where = nullptr;
 AheadLRUCount = 0;
 AheadOn = true;
}

// Would RecalcPendingIntPEX() leave EPending as it is? Light instructions change neither that bit nor the mask in SR.
bool SH7095::AheadIntUnchanged(void)
{
 return (GetPendingInt(NULL) > ((SR >> 4) & 0xF)) == (bool)(EPending & (1U << (PEX_INT + EPENDING_PEXBITS_SHIFT)));
}

template<unsigned which>
void NO_INLINE SH7095::StepOne(void)
{
 // Step() returns after every instruction while recording.
 const bool recording = IdleRecording;

 IdleRecording = true;
 Step<which, false, false>();
 IdleRecording = recording;
}

// The first step boundary at or after IdleSyncTS is where the slave would be without this.
void NO_INLINE SH7095::AheadBack(void)
{
 AheadOn = false;
 JitSync();

 if(timestamp <= IdleSyncTS)
  return;

 while(AheadLRUCount)
 {
  AheadLRUCount--;
  Cache[AheadLRU[AheadLRUCount].set].LRU = AheadLRU[AheadLRUCount].LRU;
 }
 #if SH2_JIT_ON
 if(JitAhead.where)
  SH2_JIT::Settle(AheadState, JitAhead);
 #endif
 memcpy(R, AheadState, 31 * sizeof(uint32));
 JitForget();

 while(timestamp < IdleSyncTS)
  StepOne<1>();
}

//
// Called after a step that left PC == IdlePC (search mode).
//
void NO_INLINE SH7095::IdleHit(void)
{
 IdleLastHit = timestamp;

 if(IdleSnapValid && !IdleTaint)
 {
  IdleRec cur;
  int32 delta;
  uint8 moving;

  IdleCapture(&cur);

  if(IdleSamePeriodic(IdleSnap, cur, &delta, &moving))
  {
   // One clean period seen; record the next one step by step.
   IdleRecs[0] = cur;
   IdleSteps = 0;
   IdleRecording = true;
   IdleTaint = false;
   return;
  }
 }

 if(IdleSnapValid && ++IdleMisses >= 8)
 {
  // Not an idle loop; back off.
  IdlePC = ~0U;
  IdleSnapValid = false;
  IdleBackoff = std::min<uint32>(IdleBackoff * 2, 1U << 16);
  IdleCountdown = IdleBackoff;
  return;
 }

 IdleCapture(&IdleSnap);
 IdleSnapValid = true;
 IdleTaint = false;
}

//
// Called after every step while recording.
//
void NO_INLINE SH7095::IdleRecord(void)
{
 IdleLastHit = timestamp;

 if(IdleTaint || IdleSteps >= IDLE_MAX_STEPS)
 {
  IdleRecording = false;
  IdleSnapValid = false;
  return;
 }

 IdleSteps++;
 IdleCapture(&IdleRecs[IdleSteps]);

 if(PC != IdlePC)
  return;

 IdleRecording = false;
 IdleSnapValid = false;

 int32 delta;
 uint8 moving;

 if(!IdleSamePeriodic(IdleRecs[0], IdleRecs[IdleSteps], &delta, &moving))
  return;

 //
 // Instruction words are fetched from memory directly; the loop must live in the BIOS ROM
 // or in high work RAM, where writes to it are watched.
 //
 uint32 lo = ~0U, hi = 0;

 for(unsigned i = 0; i <= IdleSteps; i++)
 {
  lo = std::min<uint32>(lo, IdleRecs[i].PC);
  hi = std::max<uint32>(hi, IdleRecs[i].PC);
 }

 lo = (lo - 4) & 0x07FFFFFE;
 hi = (hi + 6) & 0x07FFFFFE;

 if(hi <= lo || (hi - lo) > 256)
  return;

 if(lo >= 0x06000000)
 {
  if((IdleWatchOwner != NULL && IdleWatchOwner != this) || ((lo & 0xFFFFF) + (hi - lo)) > 0x100000)
   return;

  IdleWatchOwner = this;
  IdleWatchLo = lo & 0xFFFFF;
  IdleWatchLen = hi - lo;
  #if SH2_JIT_ON
  SH2_JIT::MarkWatched();
  #endif
 }
 else if(hi > 0x00100000)
  return;

 IdleDelta = delta;
 IdleMoving = moving;
 IdleQ = 0;
 IdleR = IdleSteps;	// == current state
 IdleSyncTS = timestamp;
 IdleLimit = IdleEventLimit();
 IdleHaveRec = true;
 IdleUniformInt = true;
 for(unsigned i = 1; i <= IdleSteps; i++)
 {
  if(((IdleRecs[i].SR ^ IdleRecs[0].SR) & 0xF0) || IdleRecs[i].EPending != IdleRecs[0].EPending)
   IdleUniformInt = false;
 }

 if(timestamp >= IdleLimit)
  return;

 IdleMisses = 0;
 IdleBackoff = 64;
 IdleVirtual = true;
}

//
// Rebuild the real state at the first step boundary at or after min(IdleSyncTS, IdleLimit),
// which is where Step()ping while timestamp < IdleSyncTS would have got.
//
void NO_INLINE SH7095::IdleMaterialize(void)
{
 const sscpu_timestamp_t base = IdleRecs[0].TS[0];
 const sscpu_timestamp_t target = std::min<sscpu_timestamp_t>(IdleSyncTS, IdleLimit);
 const int32 cur = IdleRecs[IdleR].TS[0] + IdleQ * IdleDelta;

 if(target > cur)
 {
  int32 q = (target - base) / IdleDelta;
  const int32 rem = (target - base) - q * IdleDelta;
  unsigned r = 0;

  while((IdleRecs[r].TS[0] - base) < rem)
   r++;

  IdleQ = q;
  IdleR = r;
 }

 const IdleRec& r = IdleRecs[IdleR];
 const int32 shift = IdleQ * IdleDelta;

 JitForget();
 memcpy(R, r.R, sizeof(R));
 PC = r.PC;
 SR = r.SR;
 GBR = r.GBR;
 VBR = r.VBR;
 MACH = r.MACH;
 MACL = r.MACL;
 PR = r.PR;
 EPending = r.EPending;
 Pipe_ID = r.Pipe_ID;
 Pipe_IF = r.Pipe_IF;
 IBuffer = r.IBuffer;
 timestamp = r.TS[0] + shift;
 MA_until = r.TS[1] + (((IdleMoving >> 1) & 1) ? shift : 0);
 MM_until = r.TS[2] + (((IdleMoving >> 2) & 1) ? shift : 0);
 write_finish_timestamp = r.TS[3] + (((IdleMoving >> 3) & 1) ? shift : 0);
 divide_finish_timestamp = r.TS[4] + (((IdleMoving >> 4) & 1) ? shift : 0);
 FRT.FTCSR = r.FTCSR;
 FRT.FTCSRM = r.FTCSRM;
 for(unsigned i = 0; i < 64; i++)
  Cache[i].LRU = r.LRU[i];

 IdleVirtual = false;
}

//
// After an external access that materialized the state: keep replaying if it changed
// nothing the loop depends on.
//
void NO_INLINE SH7095::IdleTryResume(void)
{
 if(!IdleHaveRec || !IdleMatches(IdleRecs[IdleR], IdleQ * IdleDelta))
  return;

 IdleLimit = IdleEventLimit();

 if(timestamp >= IdleLimit)
  return;

 IdleSyncTS = timestamp;
 IdleVirtual = true;
}

//
// Virtual mode: would RecalcPendingIntPEX() leave EPending as it is at every recorded step?
// (GetPendingInt() reads no state the loop changes; FTCSR is constant over a period.)
//
bool SH7095::IdleIntUnchanged(void)
{
 if(!IdleUniformInt)
  return false;

 const bool pending = GetPendingInt(NULL) > ((IdleRecs[0].SR >> 4) & 0xF);
 const bool was_pending = (bool)(IdleRecs[0].EPending & (1U << (PEX_INT + EPENDING_PEXBITS_SHIFT)));

 return pending == was_pending;
}

//
//
// Skipping the waits of the master.
//
// The argument is the one above, with these differences:
//  - IdleSkip() runs between two instructions, with the loop at its head, and moves the processor on by
//    any number of steps, up to the next FRT/WDT event and as long as the slave would not run.
//  - An event is handled on the way, at the step boundary where RunLoop() would have come to it and with
//    the state of that step in place. If it leaves all of this as it was, the loop goes on; if not, the
//    processor stands exactly where it would have been, and RunLoop() takes over.
//  - The checks for DMA transfers come every 128 cycles for each processor and the SCU. While there is
//    nothing to transfer they are not a reason to stop: they are run on the way, each at the step
//    boundary where RunLoop() would have come to it.
//  - Work RAM may be read over the bus: the cost is constant and the time of the bus moves along.
//    Between events nobody writes there, and after one the values that were read are compared again.
//    The same holds for the HIRQ register of the CD block, which games poll for a sector.
//    And for the instruction words.
//  - A period with an odd length is fine as well: two in a row were seen to be alike, one for each
//    parity. With an even length only the parity that was seen counts. Loops that read on-chip
//    registers must have an even one, because their steps in between may differ.
//  - A register may count the periods: Daytona USA does that while it waits for the slave. If all the
//    loop does with it is adding constants, its value has no influence on anything, and it gets the sum
//    of what the skipped periods would have added.
//
static INLINE const uint8* IdleRAMPointer(const uint32 A)
{
 return (const uint8*)(SH7095_FastMap[A >> SH7095_EXT_MAP_GRAN_BITS] + A);
}

void NO_INLINE SH7095::IdleNoteRead(uint32 A)
{
 if(IdleReadCount >= IDLE_MAX_READS)
 {
  IdleTaint = true;
  return;
 }

 const bool cd = (A & 0x07E00000) != 0x00200000 && A < 0x06000000;
 IdleRead* const r = &IdleReads[IdleReadCount++];

 r->p = cd ? (const void*)CDB_GetHIRQPointer() : IdleRAMPointer(A &~ 3);
 r->len = cd ? sizeof(uint16) : sizeof(r->v);
 r->v = 0;
 memcpy(&r->v, r->p, r->len);
}

bool SH7095::IdleSameShifted(const IdleRec& a, const IdleRec& b, int32* delta, uint8* moving) const
{
 const int32 d = b.TS[0] - a.TS[0];

 if(d <= 0 || !IdleSameNonTime(a, b, IdleCounters))
  return false;

 uint8 m = 1;

 for(unsigned i = 1; i < idle_ts_count; i++)
 {
  if(b.TS[i] - a.TS[i] == d)
   m |= 1U << i;
  else if(b.TS[i] != a.TS[i] || a.TS[i] > a.TS[0])
   return false;
 }

 *delta = d;
 *moving = m;
 return true;
}

//
// a and b are the head of the loop before and after the recorded period. Is every register in IdleCounters
// left alone by the loop, but for ADD #imm,Rn? The two register fields are looked at in all instructions,
// whether they have them or not; R0 and R15 are used without being named and are never counters.
//
bool SH7095::IdleCheckCounters(const IdleRec& a, const IdleRec& b)
{
 for(unsigned n = 0; n < 16; n++)
 {
  if(!((IdleCounters >> n) & 1))
   continue;

  uint32 sum = 0;

  for(unsigned i = 0; i < IdleSteps; i++)
  {
   const uint32 instr = IdleInstrs[i];

   if((instr >> 8) == (0x70 | n))
    sum += (int8)instr;
   else if(((instr >> 8) & 0xF) == n || ((instr >> 4) & 0xF) == n)
    return false;
  }

  if(b.R[n] - a.R[n] != sum)
   return false;

  IdleCounterStep[n] = sum;
 }

 return true;
}

// Is the bus as it was at the head of the loop? A transfer may keep it busy past the master's time.
bool SH7095::IdleSameBus(void) const
{
 return SH7095_DB == IdleBusDB && SH7095_mem_timestamp - timestamp == IdleBusAhead;
}

void SH7095::IdleMiss(void)
{
 IdleRecording = false;
 IdleHaveRec = false;
 IdleSnapValid = false;

 if(++IdleMisses >= 8)
 {
  // Not a wait; look again later.
  IdlePC = ~0U;
  IdleBackoff = std::min<uint32>(IdleBackoff * 2, 256);
  IdleCountdown = IdleBackoff;
 }
}

// While recording, after every step. True: the loop is back at its head and the period can be skipped.
bool SH7095::IdleRecordStep(const sscpu_timestamp_t eff_ts)
{
 if(IdleTaint || IdleSteps >= IDLE_MAX_STEPS)
 {
  IdleMiss();
  return false;
 }

 const uint32 pc = PC & 0x07FFFFFE;

 if(!(pc >= 0x06000004 || (pc >= 0x00200004 && pc < 0x003FFFF8) || (pc >= 4 && pc < 0x000FFFF8)) || (((pc - 4) ^ (pc + 3)) >> SH7095_EXT_MAP_GRAN_BITS))
 {
  IdleMiss();
  return false;
 }

 auto* const op = &IdleOps[IdleSteps++];
 IdleRec& cur = IdleRecs[IdleSteps];

 IdleCapture(&cur);
 IdleDBs[IdleSteps] = SH7095_DB;

 op->p = IdleRAMPointer(pc - 4);
 memcpy(&op->v, op->p, sizeof(op->v));
 IdleInstrs[IdleSteps] = (uint16)Pipe_ID;
 IdleEffOffs[IdleSteps] = eff_ts - IdleEffBase;

 if(PC != IdlePC)
  return false;

 IdleRecording = false;
 IdleSnapValid = false;

 int32 delta;
 uint8 moving;

 if(!IdleSameShifted(IdleRecs[0], cur, &delta, &moving) || delta != IdleSnapDelta || delta != IdleEffOffs[IdleSteps] ||
	((delta & 1) && IdleOnChip) || !IdleSameBus() || !IdleCheckCounters(IdleRecs[0], cur))
 {
  IdleMiss();
  return false;
 }

 IdleFixedLRU = true;
 for(unsigned i = 1; i < IdleSteps; i++)
  IdleFixedLRU &= !memcmp(IdleRecs[i].LRU, IdleRecs[0].LRU, sizeof(IdleRecs[0].LRU));

 IdleDelta = delta;
 IdleMoving = moving;
 IdleHaveRec = true;
 IdleMisses = 0;
 IdleBackoff = 8;
 for(unsigned t = 0, i = 0; t < sizeof(IdleStepAt); t++)
 {
  while(i < IdleSteps && IdleEffOffs[i] < (int32)t)
   i++;
  IdleStepAt[t] = i;
 }

 return IdleReplayable(cur);
}

// Would the next period be the recorded one again?
bool SH7095::IdleReplayable(const IdleRec& cur) const
{
 const IdleRec& rec = IdleRecs[0];
 const int32 shift = cur.TS[0] - rec.TS[0];

 if(IdleTaint || (!(IdleDelta & 1) && (shift & 1)) || !IdleSameBus() || !IdleSameNonTime(rec, cur, IdleCounters))
  return false;

 for(unsigned i = 1; i < idle_ts_count; i++)
 {
  if(cur.TS[i] != rec.TS[i] + (((IdleMoving >> i) & 1) ? shift : 0))
   return false;
 }

 return IdleSameMemory();
}

// Are the values that the loop reads and its instructions as they were?
bool SH7095::IdleSameMemory(void) const
{
 for(unsigned i = 0; i < IdleReadCount; i++)
 {
  if(memcmp(IdleReads[i].p, &IdleReads[i].v, IdleReads[i].len))
   return false;
 }

 for(unsigned i = 0; i < IdleSteps; i++)
 {
  if(memcmp(IdleOps[i].p, &IdleOps[i].v, sizeof(IdleOps[i].v)))
   return false;
 }

 return true;
}

// At the head of a loop that is not known.
void SH7095::IdleSearch(const IdleRec& cur, const sscpu_timestamp_t eff_ts)
{
 uint8 moving;

 if(IdleSnapValid)
 {
  IdleCounters = IdleChangedRegs(IdleSnap, cur) & 0x7FFE;

  if(!IdleTaint && IdleSameBus() && IdleSameShifted(IdleSnap, cur, &IdleSnapDelta, &moving))
  {
   IdleRecs[0] = cur;
   IdleSteps = 0;
   IdleReadCount = 0;
   IdleOnChip = false;
   IdleRecording = true;
   IdleInstrs[0] = (uint16)cur.Pipe_ID;
   IdleDBs[0] = SH7095_DB;
   IdleEffBase = eff_ts;
   IdleEffOffs[0] = 0;
   return;
  }

  IdleMiss();
 }

 IdleSnap = cur;
 IdleSnapValid = true;
 IdleBusDB = SH7095_DB;
 IdleBusAhead = SH7095_mem_timestamp - timestamp;
 IdleTaint = false;
}

// Would DMA_Update() only move its counters now?
bool SH7095::IdlePollEmpty(void)
{
 if(DMA_RunCond(0) || DMA_RunCond(1))
  return false;

 if(this == &CPU[0])
  return !ExtHalt && AheadIntUnchanged();

 return ExtHalt || (IdleVirtual ? IdleIntUnchanged() : (!AheadOn || AheadIntUnchanged()));
}

bool SH7095::DMAQuiet(void)
{
 if(ExtHalt)
  return this != &CPU[0];

 return !DMA_RunCond(0) && !DMA_RunCond(1) && DMA_SGCounter >= 0 && (IdleVirtual ? IdleIntUnchanged() : AheadIntUnchanged());
}

// The first step boundary at or after ts, with the loop at its head at eff_ts.
sscpu_timestamp_t SH7095::IdleBoundary(const sscpu_timestamp_t eff_ts, const sscpu_timestamp_t ts, int32* const period, unsigned* const step) const
{
 if(ts <= eff_ts)
  return eff_ts;

 // While the bus is ahead, the last steps of a period may already have the time of the next head.
 const int32 periods = (ts - eff_ts - 1) / IdleDelta;
 const int32 rem = (ts - eff_ts) - periods * IdleDelta;
 unsigned i = 0;

 if(ECH_LIKELY((uint32)rem < sizeof(IdleStepAt)))
  i = IdleStepAt[rem];
 else
 {
  while(IdleEffOffs[i] < rem)
   i++;
 }

 if(period)
 {
  *period = periods;
  *step = i;
 }

 return eff_ts + periods * IdleDelta + IdleEffOffs[i];
}

// With the loop at its head as in head: the state after that many periods and steps.
void SH7095::IdlePlace(const IdleRec& head, const int32 period, const unsigned step)
{
 const IdleRec& r = IdleRecs[step];
 const int32 shift = head.TS[0] - IdleRecs[0].TS[0] + period * IdleDelta;

 memcpy(R, r.R, sizeof(R));
 for(uint32 c = IdleCounters; c; c &= c - 1)
 {
  const unsigned n = __builtin_ctz(c);

  R[n] = r.R[n] - IdleRecs[0].R[n] + head.R[n] + IdleCounterStep[n] * period;
 }

 PC = r.PC;
 SR = r.SR;
 GBR = r.GBR;
 VBR = r.VBR;
 MACH = r.MACH;
 MACL = r.MACL;
 PR = r.PR;
 EPending = r.EPending;
 Pipe_ID = r.Pipe_ID;
 Pipe_IF = r.Pipe_IF;
 IBuffer = r.IBuffer;
 timestamp = r.TS[0] + shift;
 if(IdleMoving & 0x02) MA_until = r.TS[1] + shift;
 if(IdleMoving & 0x04) MM_until = r.TS[2] + shift;
 if(IdleMoving & 0x08) write_finish_timestamp = r.TS[3] + shift;
 if(IdleMoving & 0x10) divide_finish_timestamp = r.TS[4] + shift;
 FRT.FTCSR = r.FTCSR;
 FRT.FTCSRM = r.FTCSRM;

 if(!IdleFixedLRU)
 {
  for(unsigned i = 0; i < 64; i++)
   Cache[i].LRU = r.LRU[i];
 }

 SH7095_DB = IdleDBs[step];
}

// Is the state still the one that IdlePlace() has set, for all that the loop can tell?
bool SH7095::IdleUntouched(const IdleRec& head, const int32 period, const unsigned step) const
{
 const IdleRec& r = IdleRecs[step];

 if(ExtHalt || EPending != r.EPending || SH7095_DB != IdleDBs[step] || DMA_PenaltyKludgeAccum || DMA_PenaltyKludgeAmount)
  return false;

 if(IdleTaint)
 {
  const int32 shift = head.TS[0] - IdleRecs[0].TS[0] + period * IdleDelta;
  IdleRec cur;

  IdleCapture(&cur);

  if(!IdleSameNonTime(r, cur, IdleCounters))
   return false;

  for(unsigned i = 0; i < idle_ts_count; i++)
  {
   if(cur.TS[i] != r.TS[i] + (((IdleMoving >> i) & 1) ? shift : 0))
    return false;
  }
 }

 return IdleSameMemory();
}

//
// Called by RunLoop() at the end of its turn, before it looks for events, while recording or with
// the master at IdlePC. Returns the new effective time.
//
// The checks for transfers that come before "until", at the step boundaries before "target", if they only count. False: nothing has
// been done.
INLINE bool SH7095::IdleQuietPolls(const sscpu_timestamp_t eff_ts, const sscpu_timestamp_t until, const sscpu_timestamp_t target) const
{
 QuietPolls q;

 QuietBegin(q);
 if(until > q.hard)
  return false;

 for(int32 next; (next = QuietNext(q)) < until; )
 {
  const sscpu_timestamp_t b = IdleBoundary(eff_ts, next);

  if(b >= target)
   break;
  SH7095_mem_timestamp = b;
  QuietPoll(q, b);
 }
 // As DMA_Update() does it
 if(q.some && !(CPU[1].IdleVirtual | CPU[1].AheadOn))
  CPU[1].IdleTaint = true;
 QuietEnd(q);

 return true;
}

sscpu_timestamp_t NO_INLINE SH7095::IdleSkip(sscpu_timestamp_t eff_ts)
{
 JitForget();
 const int32 slave_room = (CPU[1].IdleVirtual ? CPU[1].IdleLimit : CPU[1].timestamp) - timestamp;

 IdleLastHit = timestamp;

 // A slave at work may answer any moment, and it uses the bus.
 if(!CPU[1].IdleVirtual && slave_room < 512)
 {
  IdleRecording = false;
  IdleSnapValid = false;

  if(++IdleMisses >= 16)
  {
   IdleHaveRec = false;
   IdlePC = ~0U;
   IdleCountdown = IdleBackoff;
  }
  return eff_ts;
 }

 IdleRec head;

 if(IdleRecording)
 {
  if(!IdleRecordStep(eff_ts))
   return eff_ts;

  head = IdleRecs[IdleSteps];
 }
 else
 {
  IdleCapture(&head);

  if(!IdleHaveRec || !IdleReplayable(head))
  {
   IdleHaveRec = false;
   IdleSearch(head, eff_ts);
   return eff_ts;
  }
 }

 if(DMA_PenaltyKludgeAccum || DMA_PenaltyKludgeAmount || SH7095_mem_timestamp != eff_ts || !SCU_DMAIdle())
  return eff_ts;

 const bool slave_virtual = CPU[1].IdleVirtual;
 sscpu_timestamp_t at = eff_ts;

 for(;;)
 {
  //
  // How far may the time go, from the head? In the processor's own time, which the bus may be ahead of.
  //
  const int32 room = std::min<sscpu_timestamp_t>(IdleEventLimit() - 1, slave_virtual ? CPU[1].IdleLimit : CPU[1].timestamp) - head.TS[0];
  const sscpu_timestamp_t horizon = IdleHorizon();

  if(horizon <= at)
   break;

  int32 period = 0;
  unsigned step = 0;
  const sscpu_timestamp_t target = IdleBoundary(eff_ts, horizon, &period, &step);

  if(period * IdleDelta + (IdleRecs[step].TS[0] - IdleRecs[0].TS[0]) > room)
  {
   // The rest is left to RunLoop(), from the head of the last period that fits.
   const int32 last = std::min<int32>(room, horizon - eff_ts - 1);

   if(last < IdleDelta || eff_ts + last / IdleDelta * IdleDelta <= at)
    break;

   period = last / IdleDelta;
   at = eff_ts + period * IdleDelta;

   IdleQuietPolls(eff_ts, at + 1, at + 1);
   while(next_event_ts <= at)
   {
    SH7095_mem_timestamp = IdleBoundary(eff_ts, next_event_ts);
    IdleRunPoll();
   }
   SH7095_mem_timestamp = at;
   IdlePlace(head, period, 0);
   break;
  }

  // The checks for transfers on the way find nothing to do, but they do move their own counters.
  if(next_event_ts < horizon)
   IdleQuietPolls(eff_ts, horizon, target);
  while(next_event_ts < horizon && IdleBoundary(eff_ts, next_event_ts) < target)
  {
   SH7095_mem_timestamp = IdleBoundary(eff_ts, next_event_ts);
   IdleRunPoll();
  }

  at = target;
  SH7095_mem_timestamp = at;
  IdlePlace(head, period, step);

  CPU[1].IdleSyncTS = timestamp;

  if(!IdleRunEvents(at) || SH7095_mem_timestamp != at)
  {
   IdleTaint = true;
   break;
  }

  if(CPU[1].IdleVirtual != slave_virtual || SH7095_BusLock || !SCU_DMAIdle() || !IdleUntouched(head, period, step))
   break;

  IdleTaint = false;
 }

 if(at != eff_ts)
  IdleMisses = 0;

 IdleLastHit = timestamp;

 CPU[1].IdleSyncTS = timestamp;

 return at;
}

//
// Something wrote to the instruction words of the recorded loop.
//
void NO_INLINE SH7095::IdleCodeWritten(void)
{
 if(IdleVirtual)
  IdleMaterialize();
 if(AheadOn)
  AheadBack();

 IdleReset();
}

static NO_INLINE void IdleWatchHit(void)
{
 IdleWatchOwner->IdleCodeWritten();
}

void SH7095::StateAction(StateMem* sm, const unsigned load, const bool data_only, const char* sname)
{
 JitForget();
 if(IdleVirtual)
  IdleMaterialize();
 if(AheadOn)
  AheadBack();
 IdleReset();

 SFORMAT StateRegs[] =
 {
  SFVAR(R),
  SFVAR(PC),
  SFVAR(CtrlRegs),

  SFVAR(timestamp),
  SFVAR(MA_until),
  SFVAR(MM_until),
  SFVAR(write_finish_timestamp),
  SFVAR(SysRegs),

  SFVAR(EPending),
  SFVAR(Pipe_ID),
  SFVAR(Pipe_IF),

  SFVAR(IBuffer),

  SFPTR32(Cache->Tag, 4, 64, sizeof(*Cache), Cache),
  SFVAR(Cache->LRU, 64, sizeof(*Cache), Cache),
  SFPTR32((uint32*)Cache->Data, 16, 64, sizeof(*Cache), Cache),	// Cast because it's stored as native-endian 32-bit.

  SFVAR(CCR),

  SFVAR(NMILevel),
  SFVAR(IRL),

  SFVAR(IPRA),
  SFVAR(IPRB),
  SFVAR(VCRWDT),
  SFVAR(VCRA),
  SFVAR(VCRB),
  SFVAR(VCRC),
  SFVAR(VCRD),
  SFVAR(ICR),

 //
 //
 //
  SFVAR(BSC.BCR1),
  SFVAR(BSC.BCR2),
  SFVAR(BSC.WCR),
  SFVAR(BSC.MCR),
  SFVAR(BSC.RTCSR),
  SFVAR(BSC.RTCSRM),
  SFVAR(BSC.RTCNT),
  SFVAR(BSC.RTCOR),

  SFVAR(SBYCR),
  SFVAR(Standby),

  SFVAR(FRT.lastts),
  SFVAR(FRT.FTI),
  SFVAR(FRT.FTCI),
  SFVAR(FRT.FRC),
  SFVAR(FRT.OCR),
  SFVAR(FRT.FICR),
  SFVAR(FRT.TIER),
  SFVAR(FRT.FTCSR),
  SFVAR(FRT.FTCSRM),
  SFVAR(FRT.TCR),
  SFVAR(FRT.TOCR),
  SFVAR(FRT.RW_Temp),

  SFVAR(FRT_WDT_ClockDivider),

  SFVAR(FRT_WDT_NextTS),

  SFVAR(WDT.WTCSR),
  SFVAR(WDT.WTCSRM),
  SFVAR(WDT.WTCNT),
  SFVAR(WDT.RSTCSR),
  SFVAR(WDT.RSTCSRM),

  SFVAR(dma_lastts),

  SFVAR(DMA_ClockCounter),
  SFVAR(DMA_SGCounter),
  SFVAR(DMA_RoundRobinRockinBoppin),

  SFVAR(DMA_PenaltyKludgeAmount),
  SFVAR(DMA_PenaltyKludgeAccum),

  SFVAR(DMACH->SAR, 2, sizeof(*DMACH), DMACH),
  SFVAR(DMACH->DAR, 2, sizeof(*DMACH), DMACH),
  SFVAR(DMACH->TCR, 2, sizeof(*DMACH), DMACH),
  SFVAR(DMACH->CHCR, 2, sizeof(*DMACH), DMACH),
  SFVAR(DMACH->CHCRM, 2, sizeof(*DMACH), DMACH),
  SFVAR(DMACH->VCR, 2, sizeof(*DMACH), DMACH),
  SFVAR(DMACH->DRCR, 2, sizeof(*DMACH), DMACH),

  SFVAR(DMAOR),
  SFVAR(DMAORM),

  SFVAR(divide_finish_timestamp),
  SFVAR(DVSR),
  SFVAR(DVDNT),
  SFVAR(DVDNTH),
  SFVAR(DVDNTL),
  SFVAR(DVDNTH_Shadow),
  SFVAR(DVDNTL_Shadow),
  SFVAR(VCRDIV),
  SFVAR(DVCR),

  SFVAR(SCI.SMR),
  SFVAR(SCI.BRR),
  SFVAR(SCI.SCR),
  SFVAR(SCI.TDR),
  SFVAR(SCI.SSR),
  SFVAR(SCI.SSRM),
  SFVAR(SCI.RDR),

  SFVAR(SCI.RSR),
  SFVAR(SCI.TSR),

  SFVAR(ExtHalt),

  SFVAR(PC_IF),
  SFVAR(PC_ID),

  SFEND
 };

 ECHSS_StateAction(sm, load, data_only, StateRegs, sname, false);

 if(load)
 {
  SetCCR(CCR);
 }
}

//
//
//
//
//
//
//
//

INLINE uint32 SH7095::GetRegister(const unsigned id)
{
 IdleExtGuard ig(this);
 JitSync();

 uint32 ret = 0xDEADBEEF;

 switch(id)
 {
  case GSREG_PC_ID:
	ret = PC_ID;
	break;

  case GSREG_PC_IF:
	ret = PC_IF;
	break;

  case GSREG_PID:
	ret = Pipe_ID;
	break;

  case GSREG_PIF:
	ret = Pipe_IF;
	break;

  case GSREG_EP:
	ret = EPending;
	break;

  case GSREG_RPC:
	ret = PC;
	break;

  case GSREG_R0: case GSREG_R1: case GSREG_R2: case GSREG_R3: case GSREG_R4: case GSREG_R5: case GSREG_R6: case GSREG_R7:
  case GSREG_R8: case GSREG_R9: case GSREG_R10: case GSREG_R11: case GSREG_R12: case GSREG_R13: case GSREG_R14: case GSREG_R15:
	ret = R[id - GSREG_R0];
	break;

  case GSREG_SR:
	ret = SR;
	break;

  case GSREG_GBR:
	ret = GBR;
	break;

  case GSREG_VBR:
	ret = VBR;
	break;

  case GSREG_MACH:
	ret = MACH;
	break;

  case GSREG_MACL:
	ret = MACL;
	break;

  case GSREG_PR:
	ret = PR;
	break;

  //
  //
  //
  case GSREG_NMIL:
	ret = NMILevel;
	break;

  case GSREG_IRL:
	ret = IRL;
	break;

  case GSREG_IPRA:
	ret = IPRA;
	break;

  case GSREG_IPRB:
	ret = IPRB;
	break;

  case GSREG_VCRWDT:
	ret = VCRWDT;
	break;

  case GSREG_VCRA:
	ret = VCRA;
	break;

  case GSREG_VCRB:
	ret = VCRB;
	break;

  case GSREG_VCRC:
	ret = VCRC;
	break;

  case GSREG_VCRD:
	ret = VCRD;
	break;

  case GSREG_ICR:
	ret = ICR;
	break;
  //
  //
  //
  case GSREG_DVSR:
	ret = DVSR;
	break;

  case GSREG_DVDNT:
	ret = DVDNT;
	break;

  case GSREG_DVDNTH:
	ret = DVDNTH;
	break;

  case GSREG_DVDNTL:
	ret = DVDNTL;
	break;

  case GSREG_DVDNTHS:
	ret = DVDNTH_Shadow;
	break;

  case GSREG_DVDNTLS:
	ret = DVDNTL_Shadow;
	break;

  case GSREG_VCRDIV:
	ret = VCRDIV;
	break;

  case GSREG_DVCR:
	ret = DVCR;
	break;
  //
  //
  //
  case GSREG_WTCSR:
	ret = WDT.WTCSR;
	break;

  case GSREG_WTCSRM:
	ret = WDT.WTCSRM;
	break;

  case GSREG_WTCNT:
	ret = WDT.WTCNT;
	break;

  case GSREG_RSTCSR:
	ret = WDT.RSTCSR;
	break;

  case GSREG_RSTCSRM:
	ret = WDT.RSTCSRM;
	break;
  //
  //
  //
  case GSREG_DMAOR:
	ret = DMAOR;
	break;

  case GSREG_DMAORM:
	ret = DMAORM;
	break;

  case GSREG_DMA0_SAR:
  case GSREG_DMA1_SAR:
	ret = DMACH[id == GSREG_DMA1_SAR].SAR;
	break;

  case GSREG_DMA0_DAR:
  case GSREG_DMA1_DAR:
	ret = DMACH[id == GSREG_DMA1_DAR].DAR;
	break;

  case GSREG_DMA0_TCR:
  case GSREG_DMA1_TCR:
	ret = DMACH[id == GSREG_DMA1_TCR].TCR;
	break;

  case GSREG_DMA0_CHCR:
  case GSREG_DMA1_CHCR:
	ret = DMACH[id == GSREG_DMA1_CHCR].CHCR;
	break;

  case GSREG_DMA0_CHCRM:
  case GSREG_DMA1_CHCRM:
	ret = DMACH[id == GSREG_DMA1_CHCRM].CHCRM;
	break;

  case GSREG_DMA0_VCR:
  case GSREG_DMA1_VCR:
	ret = DMACH[id == GSREG_DMA1_VCR].VCR;
	break;

  case GSREG_DMA0_DRCR:
  case GSREG_DMA1_DRCR:
	ret = DMACH[id == GSREG_DMA1_DRCR].DRCR;
	break;
  //
  //
  //
  case GSREG_FRC:
	ret = FRT.FRC;
	break;

  case GSREG_OCR0:
	ret = FRT.OCR[0];
	break;

  case GSREG_OCR1:
	ret = FRT.OCR[1];
	break;

  case GSREG_FICR:
	ret = FRT.FICR;
	break;

  case GSREG_TIER:
	ret = FRT.TIER;
	break;

  case GSREG_FTCSR:
	ret = FRT.FTCSR;
	break;

  case GSREG_FTCSRM:
	ret = FRT.FTCSRM;
	break;

  case GSREG_TCR:
	ret = FRT.TCR;
	break;

  case GSREG_TOCR:
	ret = FRT.TOCR;
	break;

  case GSREG_RWT:
	ret = FRT.RW_Temp;
	break;
 }

 return ret;
}

void SH7095::SetRegister(const unsigned id, const uint32 value)
{
 JitForget();
 IdleExtGuard ig(this);

 switch(id)
 {
  //case GSREG_PC: break;

  case GSREG_PID:
	Pipe_ID = value;
	break;

  case GSREG_PIF:
	Pipe_IF = value;
	break;

  //case GSREG_EP:
  //	EPending = value;
  //	break;

  case GSREG_RPC:
	PC = value;
	break;

  case GSREG_R0: case GSREG_R1: case GSREG_R2: case GSREG_R3: case GSREG_R4: case GSREG_R5: case GSREG_R6: case GSREG_R7:
  case GSREG_R8: case GSREG_R9: case GSREG_R10: case GSREG_R11: case GSREG_R12: case GSREG_R13: case GSREG_R14: case GSREG_R15:
	R[id - GSREG_R0] = value;
	break;

  case GSREG_SR:
	SR = value & 0x3F3;
	RecalcPendingIntPEX();
	break;

  case GSREG_GBR:
	GBR = value;
	break;

  case GSREG_VBR:
	VBR = value;
	break;

  case GSREG_MACH:
	MACH = value;
	break;

  case GSREG_MACL:
	MACL = value;
	break;

  case GSREG_PR:
	PR = value;
	break;

  //
  //
  //
  case GSREG_FTCSR:	
	FRT.FTCSR = value & 0x8F;
	RecalcPendingIntPEX();
	FRT_CheckOCR();
	break;

  case GSREG_FTCSRM:	
	FRT.FTCSRM = value & 0x8F;
	break;
 }
}

//
//
//
//
//
//
//

//
//
//
//
INLINE void SH7095::CheckRWBreakpoints(void (*MRead)(unsigned len, uint32 addr), void (*MWrite)(unsigned len, uint32 addr)) const
{
 uint32 lpid = Pipe_ID;
 //
 //
 //
 //SPEPRecover:;
 const uint32 instr = (uint16)lpid;
 const unsigned instr_nyb1 = (instr >> 4) & 0xF;
 const unsigned instr_nyb2 = (instr >> 8) & 0xF;

 switch(lpid >> 24)
 {
 #include "sh7095_opdefs.inc"
 #define BEGIN_BP_OP(x) OP_##x { 
 #define END_BP_OP } break;

 //
 // MOV.W @(disp,PC),Rn
 //
 BEGIN_BP_OP(MOV_W_PCREL_REG)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = PC + (d << 1);

	MRead(2, ea);
 END_BP_OP


 //
 // MOV.L @(disp,PC),Rn
 //
 BEGIN_BP_OP(MOV_L_PCREL_REG)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = (PC &~ 0x3) + (d << 2);

	MRead(4, ea);
 END_BP_OP


 //
 // MOV.B Rm,@Rn
 //
 BEGIN_BP_OP(MOV_B_REG_REGINDIR)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n];

	MWrite(1, ea);
 END_BP_OP


 //
 // MOV.W Rm,@Rn
 //
 BEGIN_BP_OP(MOV_W_REG_REGINDIR)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n];

	MWrite(2, ea);
 END_BP_OP


 //
 // MOV.L Rm,@Rn
 //
 BEGIN_BP_OP(MOV_L_REG_REGINDIR)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n];

	MWrite(4, ea);
 END_BP_OP


 //
 // MOV.B @Rm,Rn
 //
 BEGIN_BP_OP(MOV_B_REGINDIR_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	MRead(1, ea);
 END_BP_OP


 //
 // MOV.W @Rm,Rn
 //
 BEGIN_BP_OP(MOV_W_REGINDIR_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	MRead(2, ea);
 END_BP_OP


 //
 // MOV.L @Rm,Rn
 //
 BEGIN_BP_OP(MOV_L_REGINDIR_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	MRead(4, ea);
 END_BP_OP


 //
 // MOV.B Rm,@-Rn
 //
 BEGIN_BP_OP(MOV_B_REG_REGINDIRPD)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n] - 1;

	MWrite(1, ea);
 END_BP_OP


 //
 // MOV.W Rm,@-Rn
 //
 BEGIN_BP_OP(MOV_W_REG_REGINDIRPD)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n] - 2;

	MWrite(2, ea);
 END_BP_OP


 //
 // MOV.L Rm,@-Rn
 //
 BEGIN_BP_OP(MOV_L_REG_REGINDIRPD)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n] - 4;

	MWrite(4, ea);
 END_BP_OP


 //
 // MOV.B @Rm+,Rn
 //
 BEGIN_BP_OP(MOV_B_REGINDIRPI_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	MRead(1, ea);
 END_BP_OP


 //
 // MOV.W @Rm+,Rn
 //
 BEGIN_BP_OP(MOV_W_REGINDIRPI_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	MRead(2, ea);
 END_BP_OP


 //
 // MOV.L @Rm+,Rn
 //
 BEGIN_BP_OP(MOV_L_REGINDIRPI_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[m];

	MRead(4, ea);
 END_BP_OP


 //
 // MOV.B R0,@(disp,Rn)
 //
 BEGIN_BP_OP(MOV_B_REG0_REGINDIRDISP)
	const unsigned n = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[n] + (d << 0);

	MWrite(1, ea);
 END_BP_OP


 //
 // MOV.W R0,@(disp,Rn)
 //
 BEGIN_BP_OP(MOV_W_REG0_REGINDIRDISP)
	const unsigned n = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[n] + (d << 1);

	MWrite(2, ea);
 END_BP_OP


 //
 // MOV.L Rm,@(disp,Rn)
 //
 BEGIN_BP_OP(MOV_L_REG_REGINDIRDISP)
	const unsigned n = instr_nyb2;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[n] + (d << 2);

	MWrite(4, ea);
 END_BP_OP


 //
 // MOV.B @(disp,Rm),R0
 //
 BEGIN_BP_OP(MOV_B_REGINDIRDISP_REG0)
	const unsigned m = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[m] + (d << 0);

	MRead(1, ea);
 END_BP_OP


 //
 // MOV.W @(disp,Rm),R0
 //
 BEGIN_BP_OP(MOV_W_REGINDIRDISP_REG0)
	const unsigned m = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[m] + (d << 1);

	MRead(2, ea);
 END_BP_OP


 //
 // MOV.L @(disp,Rm),Rn
 //
 BEGIN_BP_OP(MOV_L_REGINDIRDISP_REG)
	const unsigned m = instr_nyb1;
	const unsigned d = (instr >> 0) & 0xf;
	const uint32 ea = R[m] + (d << 2);

	MRead(4, ea);
 END_BP_OP


 //
 // MOV.B Rm,@(R0,Rn)
 //
 BEGIN_BP_OP(MOV_B_REG_IDXREGINDIR)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[0] + R[n];

	MWrite(1, ea);
 END_BP_OP


 //
 // MOV.W Rm,@(R0,Rn)
 //
 BEGIN_BP_OP(MOV_W_REG_IDXREGINDIR)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[0] + R[n];

	MWrite(2, ea);
 END_BP_OP


 //
 // MOV.L Rm,@(R0,Rn)
 //
 BEGIN_BP_OP(MOV_L_REG_IDXREGINDIR)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[0] + R[n];

	MWrite(4, ea);
 END_BP_OP


 //
 // MOV.B @(R0,Rm),Rn
 //
 BEGIN_BP_OP(MOV_B_IDXREGINDIR_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[m];

	MRead(1, ea);
 END_BP_OP


 //
 // MOV.W @(R0,Rm),Rn
 //
 BEGIN_BP_OP(MOV_W_IDXREGINDIR_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[m];

	MRead(2, ea);
 END_BP_OP


 //
 // MOV.L @(R0,Rm),Rn
 //
 BEGIN_BP_OP(MOV_L_IDXREGINDIR_REG)
	const unsigned m = instr_nyb1;
	const uint32 ea = R[0] + R[m];

	MRead(4, ea);
 END_BP_OP


 //
 // MOV.B R0,@(disp,GBR)
 //
 BEGIN_BP_OP(MOV_B_REG0_GBRINDIRDISP)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 0);

	MWrite(1, ea);
 END_BP_OP


 //
 // MOV.W R0,@(disp,GBR)
 //
 BEGIN_BP_OP(MOV_W_REG0_GBRINDIRDISP)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 1);

	MWrite(2, ea);
 END_BP_OP


 //
 // MOV.L R0,@(disp,GBR)
 //
 BEGIN_BP_OP(MOV_L_REG0_GBRINDIRDISP)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 2);

	MWrite(4, ea);
 END_BP_OP


 //
 // MOV.B @(disp,GBR),R0
 //
 BEGIN_BP_OP(MOV_B_GBRINDIRDISP_REG0)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 0);

	MRead(1, ea);
 END_BP_OP


 //
 // MOV.W @(disp,GBR),R0
 //
 BEGIN_BP_OP(MOV_W_GBRINDIRDISP_REG0)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 1);

	MRead(2, ea);
 END_BP_OP


 //
 // MOV.L @(disp,GBR),R0
 //
 BEGIN_BP_OP(MOV_L_GBRINDIRDISP_REG0)
	const unsigned d = (instr >> 0) & 0xff;
	const uint32 ea = GBR + (d << 2);

	MRead(4, ea);
 END_BP_OP


 //
 // MAC.L @Rm+,@Rn+
 //
 BEGIN_BP_OP(MAC_L)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	MRead(4, R[m]);
        MRead(4, R[n] + ((m == n) << 2));
 END_BP_OP


 //
 // MAC.W @Rm+,@Rn+
 //
 BEGIN_BP_OP(MAC_W)
	const unsigned n = instr_nyb2;
	const unsigned m = instr_nyb1;

	MRead(2, R[m]);
        MRead(2, R[n] + ((m == n) << 1));
 END_BP_OP


 //
 // AND.B #imm,@(R0,GBR)
 //
 BEGIN_BP_OP(AND_B_IMM_IDXGBRINDIR)
	const uint32 ea = R[0] + GBR;

	MRead(1, ea);
	MWrite(1, ea);
 END_BP_OP

 //
 // OR.B #imm,@(R0,GBR)
 //
 BEGIN_BP_OP(OR_B_IMM_IDXGBRINDIR)
	const uint32 ea = R[0] + GBR;

	MRead(1, ea);
	MWrite(1, ea);
 END_BP_OP


 //
 // TAS.B @Rn
 //
 BEGIN_BP_OP(TAS_B_REGINDIR)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n];

	MRead(1, ea);
	MWrite(1, ea);
 END_BP_OP


 //
 // TST.B #imm,@(R0,GBR)
 //
 BEGIN_BP_OP(TST_B_IMM_IDXGBRINDIR)
	const uint32 ea = R[0] + GBR;

	MRead(1, ea);
 END_BP_OP


 //
 // XOR.B #imm,@(R0,GBR)
 //
 BEGIN_BP_OP(XOR_B_IMM_IDXGBRINDIR)
	const uint32 ea = R[0] + GBR;

	MRead(1, ea);
	MWrite(1, ea);
 END_BP_OP


 //
 // LDC.L 
 //
 BEGIN_BP_OP(LDC_L)
	const unsigned m = instr_nyb2;
	const uint32 ea = R[m];

	MRead(4, ea);
 END_BP_OP


 //
 // LDS.L 
 //
 BEGIN_BP_OP(LDS_L)
	const unsigned m = instr_nyb2;
	const uint32 ea = R[m];

	MRead(4, ea);
 END_BP_OP


 //
 // RTE 
 //
 BEGIN_BP_OP(RTE)
	MRead(4, R[15]);
	MRead(4, 4 + R[15]);
 END_BP_OP

 //
 // STC.L 
 //
 BEGIN_BP_OP(STC_L)
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n] - 4;

	MWrite(4, ea);
 END_BP_OP

 //
 // STS.L 
 //
 BEGIN_BP_OP(STS_L)	// Pipeline same as ordinary store instruction
	const unsigned n = instr_nyb2;
	const uint32 ea = R[n] - 4;

	MWrite(4, ea);
 END_BP_OP

 #undef BEGIN_BP_OP
 #undef END_BP_OP
 }
}
