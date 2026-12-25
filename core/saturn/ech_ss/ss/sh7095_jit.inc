/******************************************************************************/
/* sh7095_jit.inc - Recompiler for the SH-2 processors (ARM64)
**  Copyright (C) 2026 SBRO (EmuCoreH)
**
** This program is free software; you can redistribute it and/or
** modify it under the terms of the GNU General Public License
** as published by the Free Software Foundation; either version 2
** of the License, or (at your option) any later version.
*/

/*
 Blocks of machine code for the instructions that Step() calls light: they work on the registers and the cache of
 their own processor. A block leaves every register, the cache, the pipeline and the time fields exactly as the
 interpreter would, and may be left before any instruction, so the two can take turns at every boundary.

 The code of a block:
  - knows whether the instruction words in memory are still the ones it was made from. Whoever writes to a place that a block
    was made from says so, and the block looks again at the words when it is used the next time;
  - knows the time of every instruction relative to its start, as how long an instruction waits for the ones before it
    is worked out while translating, and looks before each of them whether somebody else has to act first;
  - reads and writes memory itself. What is not in the cache or not plain memory is a call, and the block goes on after it;
  - goes on to the next block directly.

 The two processors take turns without leaving the generated code: the one that is interrupted keeps what the registers of the
 host hold (JitRaw), and goes on from there. Only if somebody looks at its registers, they are put where the interpreter has them.

 A block is identified by the value of PC while its first instruction is in the decode stage, which is the address of
 that instruction + 4.
*/

#include <cstddef>
#include <new>
#ifdef ECH_SH2_JIT_SIM
 #include "sh7095_jit_sim.h"
#else
 #include <sys/mman.h>
#endif

#include "sh7095_opdefs.inc"


namespace SH2_JIT
{

enum : size_t { CODE_WORDS = 8 * 1024 * 1024, BLOCK_WORDS = 8 * 1024 };	// the arena, and what the longest block may need
enum : unsigned { SLOT_BITS = 16, SLOT_FOLD = 15, HOT = 12, MAX_INSTRS = 32, MAX_RANGES = 6, MAX_STUBS = 24 * MAX_INSTRS };
enum { ACCESS_WRITE = 4, ACCESS_SR = 8, ACCESS_STEP = 9, ACCESS_KINDS = 10 };	// + log2 of the size. STEP: the whole instruction, by the interpreter

enum : uint32 { R_TIME = 0, R_OP = 1, R_START = 2, R_STALE = 3, R_LINK = 4, R_NEXT = 5, R_MASK = 0xF, F_MEMIF = 0x10, F_MEMID = 0x20,
		F_KEEP = 0x80,		// Nothing was stored: everything is as it was before the block.
		F_WHICH = 0x100,	// It is the slave that has stopped.
		F_TURN = 0x200,		// The two have taken turns, or could not. All is stored.
		F_HEAD = 0x400 };	// It stands at IdlePC.

struct Slot
{
 uint32 pc;		// 0: free
 uint32 id;		// Pipe_ID and Pipe_IF at the start
 uint32 iff;
 int32 hits;
 const uint32* code;
 uint32 stale;
 uint32 refused;		// how often IdlePC was inside
};
static_assert(sizeof(Slot) == 32, "the generated code knows the size");

struct Result { uint64 flags, aux; };
typedef Result (*Enter)(SH7095* cpu, const uint32* code, int32 until, int32 ts, int32 ma, void* cache, const uint8* lru);

static Slot Slots[2][1U << SLOT_BITS];

// The code of a game is spread over more than the slots cover, so the upper bits have a say as well.
static INLINE Slot* SlotOf(unsigned which, uint32 pc) { return &Slots[which][((pc ^ (pc >> SLOT_FOLD)) >> 1) & ((1U << SLOT_BITS) - 1)]; }

// All blocks in the arena, for those whose slot has been taken by another one: to make them again would take much longer.
struct Known { uint32 pc, id, iff; uint32 next; const uint32* code; };		// next: index + 1
enum : unsigned { KNOWN_BITS = 14, MAX_KNOWN = 1U << 15 };
static Known Knowns[MAX_KNOWN];
static uint32 KnownHeads[1U << KNOWN_BITS];
static unsigned NumKnown;

static Known* FindKnown(unsigned which, uint32 pc, uint32 id, uint32 iff, uint32** head)
{
 *head = &KnownHeads[((pc ^ (pc >> 13)) * 2 + which) & ((1U << KNOWN_BITS) - 1)];
 for(uint32 i = **head; i; i = Knowns[i - 1].next)
 {
  Known* const k = &Knowns[i - 1];

  if(k->pc == (pc | which) && k->id == id && k->iff == iff)
   return k;
 }
 return nullptr;
}

static void Remember(unsigned which, uint32 pc, uint32 id, uint32 iff, const uint32* code)
{
 uint32* head;
 Known* k = FindKnown(which, pc, id, iff, &head);

 if(!k)
 {
  if(NumKnown == MAX_KNOWN)
   return;
  k = &Knowns[NumKnown++];
  *k = { pc | which, id, iff, *head, code };
  *head = NumKnown;
 }
 k->code = code;
}

// What the generated code reaches through one register.
static struct
{
 uint8 lru[5 * 64];		// [LRU]: the way used last, or 4 for one there cannot be. [64 + way * 64 + LRU]: afterwards
 void* mem_ts;
 void* next_event;
 QuietPolls quiet;
 void* wramh;
 void* db;
 void* watch;
 void* access[2][ACCESS_KINDS];
 void* map;
 void* decode;
 void* generation;
 void* cpu[2];
 void* polls;
 void* timer;
 void* marks;		// of the high work RAM
 void* late;
 void* slots[2];
 const uint32* look;		// Before it goes on in the middle, the block has to look at itself.
 uint32 idle[2];
} Shared;

#ifdef ECH_SH2_JIT_SIM
struct SimCheck_ { unsigned which, n, nw; struct { uint32 lo, len; uint8 v[128]; } r[8]; struct { uint32 lo, len; } w[8]; SimCheck_() { }
 template<typename R> SimCheck_(unsigned a, unsigned b, unsigned c, const R* x, const R* y) : which(a), n(b), nw(c) { for(unsigned i = 0; i < b; i++) { r[i].lo = x[i].lo; r[i].len = x[i].len; memcpy(r[i].v, (const void*)(SH7095_FastMap[x[i].lo >> SH7095_EXT_MAP_GRAN_BITS] + x[i].lo), x[i].len); } for(unsigned i = 0; i < c; i++) { w[i].lo = y[i].lo; w[i].len = y[i].len; } } };
static std::unordered_map<const uint32*, SimCheck_> sim_checks;
#endif
static uint32* Code;			// The way in comes first.
static uint32* CodeEnd;
//
// The arena consists of segments, in which everything is in reach of a conditional branch. What runs all the time is at the
// front of a segment, close together. Behind it are the ways out that have been used, then all that hardly ever runs.
//
enum : unsigned { SEG_WORDS = 1U << 18, SEG_HOT = SEG_WORDS * 32 / 100, SEG_WARM = SEG_WORDS * 13 / 100, NUM_SEGS = CODE_WORDS / SEG_WORDS };
struct Part { uint32 *at, *end; size_t Room(void) const { return end - at; } };
static Part HotPart, WarmPart, ColdPart;
static unsigned Segment;

static void UseSegment(unsigned n)
{
 uint32* const base = Code + (size_t)n * SEG_WORDS;

 Segment = n;
 HotPart = { base, base + SEG_HOT };
 WarmPart = { base + SEG_HOT, base + SEG_HOT + SEG_WARM };
 ColdPart = { base + SEG_HOT + SEG_WARM, (n + 1 == NUM_SEGS) ? CodeEnd : base + SEG_WORDS };
}
static uint32* CommonExit;
static uint32* NextMaster;
static uint32* KeepExit;
static uint32* Turns[2];
static uint32* RecTurns[2][2];	// The same with a Rec in x1. 1: PC is in w7 already.
static uint32* Resumes[2];
static uint32* TurnTop;		// for the master, when all is stored
static uint32* Stores[3];
static uint32* Probes[3];
static uint32* Loads[2][3];
static uint32* LoadPairs[2][3];
static uint32* Accesses[2][ACCESS_KINDS];
static bool Requested;
static uint32 Generation = 1;	// of the arena

static void MarkWatched(void)
{
 for(uint32 i = IdleWatchLo >> 4; IdleWatchLen && i <= (IdleWatchLo + IdleWatchLen + 3) >> 4; i++)
  CodeMark[1][i & 0xFFFF] = 1;
}

//
// Which blocks have been made from 16 bytes of memory, and which of them go through an instruction. Only these have to look
// again at what they were made from after a write, or when somebody starts to wait at that instruction.
//
struct Member { uint32* seen; uint32 key, next; };		// next: index + 1
enum : unsigned { MEMBER_BITS = 14, MAX_MEMBERS = 1U << 20, BLOCK_MEMBERS = 256 };
static Member* Members;
static uint32 MemberHeads[1U << MEMBER_BITS];
static unsigned NumMembers;

static INLINE uint32 KeyOfPlace(unsigned bank, uint32 place) { return 0x80000000 | bank << 16 | place; }
static INLINE uint32* MembersOf(uint32 key) { return &MemberHeads[(key ^ (key >> 13)) & ((1U << MEMBER_BITS) - 1)]; }

static void Join(uint32* seen, uint32 key)
{
 uint32* const head = MembersOf(key);

 Members[NumMembers] = { seen, key, *head };
 *head = ++NumMembers;
}

static NO_INLINE void LookAgain(uint32 key)
{
 bool any = false;

 for(uint32 i = *MembersOf(key); i; i = Members[i - 1].next)
 {
  if(Members[i - 1].key == key)
  {
   *Members[i - 1].seen = 0;
   any = true;
  }
 }
 // Nobody goes on in the middle of a block without looking again.
 if(any)
 {
  for(SH7095& c : CPU)
   c.JitSync();
 }
}

static void Written(unsigned bank, uint32 place)
{
 LookAgain(KeyOfPlace(bank, place));
}

// IdlePC may have been moved.
static INLINE void LookAtIdle(void)
{
 if(ECH_UNLIKELY(CPU[0].IdlePC != Shared.idle[0]) || ECH_UNLIKELY(CPU[1].IdlePC != Shared.idle[1]))
 {
  for(unsigned w = 0; w < 2; w++)
  {
   if(CPU[w].IdlePC != Shared.idle[w])
    LookAgain((Shared.idle[w] = CPU[w].IdlePC) >> 1);
  }
 }
}

static bool Enabled = true;

#define COFS(field) ((uint32)offsetof(SH7095, field))

//
// The ways out of a block are many, and nearly none is ever used. So there is only one instruction of each at first, a call,
// and what has to be known to make the rest when somebody comes there for the first time.
//
struct Pipe
{
 uint32 pc;
 uint16 id;
 uint8 op;
 uint16 iff;
 bool open;		// In a delay slot: the word in Pipe_IF is only known to memory.
 bool dynamic;		// The same, and PC is G_TARGET + pc.
 bool linked;		// After it: both words are only known to memory.
};

// What an instruction wants from memory.
struct Want
{
 uint8 kind;			// size and direction
 int8 base, index, reg;	// reg: what is read into or written. base -1: disp is the address.
 int8 step;			// The base is moved on by this: afterwards for a read, before for a write.
 bool late;			// The next instruction is fetched after the access, "more" cycles later.
 uint8 more;
 uint32 disp;
};

enum : unsigned { NUM_GUEST = 27, MAX_LATES = 1U << 19, MAX_BLOCKS = MAX_KNOWN, TAIL_WORDS = 512, TAIL_RESERVE = 64 * 1024 };

// What the registers hold before and after an instruction that reads or writes memory, so that the slow way leads back into the
// block. Otherwise every such instruction would soon be followed by a block of its own.
struct Around
{
 uint32 start, after;		// from the start of the arena. after: 0 if there is no such place.
 int16 k, m;			// after
 bool known, passed;
 int8 start_host[NUM_GUEST], after_host[NUM_GUEST];
};
static Around* Arounds;
static unsigned NumArounds = 1;		// 0 is not used.

struct Late
{
 uint32 around;			// or 0
 uint32 site;			// where the call is, from the start of the arena. They are in this order.
 uint32 back;			// where to go on in the block, or 0
 uint32 hole;			// the branch in the block that leads here, or 0
 uint32 block;
 uint32 dirty;
 Pipe pipe;
 Want want;
 int16 k, m;
 bool known, passed;
 uint8 reason;
 int8 host[NUM_GUEST];
};

struct Block { uint32 start_pc; uint8 which; bool kept; const uint32 *seen, *look, *middle, *check; };

// What is the same for all places in which a block may be interrupted is done by common code. This is what it has to know, right
// in front of the code that is only for this place. JitResume points to it.
struct Rec
{
 uint32 start_pc;		// of the block. In front of where the pointer goes to, for IdleHead().
 uint32 pc, flags;		// as for Epilogue()
 uint32 id, iff;
 int32 seen;			// where the word is that tells whether the block is still as it should be, from "pc" on, in bytes
 int32 wait;			// MA_until has to be this much later than the time, or:
 uint32 unused;
};
enum : int32 { WAIT_ANY = (int32)0x80000000, WAIT_PAST = 0x7FFFFFFF };

// A place where a block may be interrupted while everything stays in the registers of the host: they go to JitState as they are
// and come back from there. Only if somebody wants to know what the registers of the processor hold, this is looked up.
struct Pause
{
 uint32 seen;			// Block::seen, from the start of the arena
 uint32 block;
 uint32 pc, id;			// as for Epilogue()
 uint16 iff;
 int16 k, m;			// The time is TS + k. MA_until is TS + m.
 uint8 how;
 uint8 guest[8];		// what the registers from POOL on hold: the distance from R[0], in words
};
enum : uint8 { HOW_KNOWN = 1, HOW_PASSED = 2 };	// MA_until is known. The time is known to be past it. Otherwise it is in MA.
enum : unsigned { MAX_PAUSES = 1U << 18, BLOCK_PAUSES = 256 };
static Pause* Pauses;
static unsigned NumPauses;
static uint32* OutOfTime[2][2];		// [1]: The time is in w7 already.
static uint32* Interrupt[2][2];
static uint32* Raws[2];			// Turns[] when all is in JitState. TS has to be the time.
static uint32* Enters;

#define REC(x) (uint32)(offsetof(Rec, x) - offsetof(Rec, pc))

static Late* Lates;
static unsigned NumLates;
static Block Blocks[MAX_BLOCKS];
static unsigned NumBlocks;
static bool Full;		// Start all over at the next opportunity.
static const uint32* LateEntry;

// Anything may be in the memory now.
static void AllWritten(void)
{
 for(unsigned i = 0; i < NumBlocks; i++)
  *const_cast<uint32*>(Blocks[i].seen) = 0;
}

class Compiler
{
 public:

 Compiler(uint32* at, uint32* cold, unsigned w) : p(at), q(cold), which(w) { }

 uint32* p;
 uint32* q;			// the other part: the cold one, or the hot one while the cold one is being written
 bool is_cold = false;
 void Cold(void) { assert(!is_cold); std::swap(p, q); is_cold = true; }
 void Hot(void) { assert(is_cold); std::swap(p, q); is_cold = false; }

 // What the blocks share.
 void Prologue(void)
 {
  I(0xA9BB7BFD);						// stp x29,x30,[sp,#-80]!
  I(0xA90153F3);						// stp x19,x20,[sp,#16]
  I(0xA9025BF5);						// stp x21,x22,[sp,#32]
  I(0xA90363F7);						// stp x23,x24,[sp,#48]
  I(0xF90023F9);						// str x25,[sp,#64]
  LoadNotes(T1);
  Mov64(T3, T0);
  I(0xD2800021);						// mov x1,#1
  I(0xD61F0000 | T3 << 5);					// br x9
 }
 void Mov64(int d, int m) { I(0xAA0003E0 | m << 16 | d); }

 void Epilogue(void)		// w9: flags, w7: PC, x8: Pipe_ID and Pipe_IF, x1: passed on
 {
  static_assert(offsetof(SH7095, Pipe_IF) == offsetof(SH7095, Pipe_ID) + 4 && !(offsetof(SH7095, Pipe_ID) & 7), "pipeline");
  static_assert(offsetof(SH7095, MA_until) == offsetof(SH7095, timestamp) + 4, "time");
  Str(T1, COFS(PC));
  I(0x29000000 | (COFS(timestamp) / 4) << 15 | MA << 10 | CPUREG << 5 | TS);	// stp ts,ma,[cpu,#]
  I(0xF9000000 | (COFS(Pipe_ID) / 8) << 10 | CPUREG << 5 | T2);			// str x8,[cpu,#]
  KeepExit = p;
  StoreNotes(T1);
  I(0xAA028120);						// orr x0,x9,x2,lsl #32
  I(0xA94153F3);						// ldp x19,x20,[sp,#16]
  I(0xA9425BF5);						// ldp x21,x22,[sp,#32]
  I(0xA94363F7);						// ldp x23,x24,[sp,#48]
  I(0xF94023F9);						// ldr x25,[sp,#64]
  I(0xA8C57BFD);						// ldp x29,x30,[sp],#80
  I(0xD65F03C0);						// ret
 }

 // StepNext() of the master, for the usual case. w7: the time. Returns w7: whether to go on, and the new limit.
 // Everything else is left to StepNext() itself.
 void Next(bool inside = false)	// inside: returns if it may go on, and goes on behind it otherwise
 {
  uint32* leave[5];
  unsigned n = 0;
  const uint32 other = sizeof(SH7095);

  Ldr(T2, COFS(DMA_PenaltyKludgeAccum));
  leave[n++] = Hole(0x35000000 | T2);				// cbnz

  // max(time, time of the bus) against the next event
  PairX(T0, T2, LRU, offsetof(decltype(Shared), mem_ts));
  static_assert(offsetof(decltype(Shared), next_event) == offsetof(decltype(Shared), mem_ts) + 8, "together");
  Ldr(T0, 0, T0);
  Ldr(T2, 0, T2);
  Cmp(T0, T1);
  Csel(T0, T0, T1, GT);
  Cmp(T0, T2);
  leave[n++] = Hole(0x54000000 | GE);
  // Its own timer, which Step() looks at.
  Ldr(T0, COFS(FRT_WDT_NextTS));
  Cmp(T1, T0);
  leave[n++] = Hole(0x54000000 | GE);
  Cmp(T0, T2);
  Csel(T2, T0, T2, LT);
  AddImm(T2, T2, -1);

  I(0x91400000 | (other >> 12) << 10 | CPUREG << 5 | T3);	// add x9,x0,#other & ~0xFFF
  Ldrb(T0, (other & 0xFFF) + COFS(IdleVirtual), T3);
  uint32* const is_virtual = Hole(0x35000000 | T0);
  Ldr(UNTIL, (other & 0xFFF) + COFS(timestamp), T3);
  Cmp(T1, UNTIL);
  leave[n++] = Hole(0x54000000 | GT);
  // IdleTick() of the slave
  Ldr(T0, (other & 0xFFF) + COFS(IdleCountdown), T3);
  I(0x71000400 | T0 << 5 | T0);					// subs t0,t0,#1
  leave[n++] = Hole(0x54000000 | EQ);
  Str(T0, (other & 0xFFF) + COFS(IdleCountdown), T3);
  uint32* const both = Hole(0x14000000);

  Fill(is_virtual, p);
  Ldr(UNTIL, (other & 0xFFF) + COFS(IdleLimit), T3);
  Cmp(T1, UNTIL);
  uint32* const late = Hole(0x54000000 | GT);

  Fill(both, p);
  Cmp(T2, UNTIL);
  Csel(UNTIL, T2, UNTIL, LT);
  if(!inside)
   MovImm(T1, 1);
  I(0xD65F03C0);

  for(unsigned i = 0; i < n; i++)
   Fill(leave[i], p);
  Fill(late, p);
  if(inside)
   return;
  MovImm(T1, 0);
  I(0xD65F03C0);
 }

 //
 // A write to the high work RAM through the cache, after everything that could be in its way has been looked at.
 // w7: the address, w8: the value, TS and MA: as they are. The flags tell how the time of the bus compares to the next event.
 //
 void Store(unsigned lg)
 {
  enum { A = 19, B, WAY, TWO };
  const uint32 size = 1U << lg;
  const uint32 ctx = offsetof(decltype(Shared), mem_ts);
  static const uint32 str_reg[3] = { 0x38206800, 0x78206800, 0xB8206800 };	// strb/strh/str wt,[xn,xm]


  Ubfx(T0, T1, 4, 6);
  I(0x8B001C00 | T0 << 16 | CACHE << 5 | T3);			// add x9,cache,x1,lsl #7
  AndImm(B, T1, 0x7FFFF << 10);
  Ldrb(T0, 16, T3);
  I(0x38604800 | T0 << 16 | LRU << 5 | WAY);			// ldrb way,[lru,w1,uxtw]
  I(0xB8607800 | WAY << 16 | T3 << 5 | A);			// ldr a,[x9,way,lsl #2]
  Cmp(A, B);
  uint32* const latest = Hole(0x54000000 | EQ);
  Pair(T0, A, T3, 0);
  I(0x12800000 | WAY);						// mov way,#-1
  Cmp(B, T0);
  Csel(WAY, ZR, WAY, EQ);
  Cmp(B, A);
  Csinc(WAY, WAY, ZR, NE);
  Pair(T0, A, T3, 8);
  MovImm(TWO, 2);
  Cmp(B, T0);
  Csel(WAY, TWO, WAY, EQ);
  Cmp(B, A);
  Csinc(WAY, WAY, TWO, NE);
  uint32* const miss = Hole(0x37F80000 | WAY);			// tbnz way,#31

  Ldrb(T0, 16, T3);
  Orr(T0, T0, WAY, 6);
  AddImm(T0, T0, 64);
  I(0x38604800 | T0 << 16 | LRU << 5 | T0);			// ldrb w1,[lru,w1,uxtw]
  Strb(T0, 16, T3);
  Fill(latest, p);
  I(0x8B205000 | WAY << 16 | T3 << 5 | T3);			// add x9,x9,way,uxtw #4
  AndImm(T0, T1, 0x10 - size, B);
  if(size < 4)
   EorImm(T0, T0, 4 - size, B);
  I(0x8B204000 | T0 << 16 | T3 << 5 | T3);			// add x9,x9,w1,uxtw
  I(lg << 30 | 0x39000000 | (DataOffset() >> lg) << 10 | T3 << 5 | T2);	// str w8,[x9,#]
  Fill(miss, p);

  // MA_until = max(MA_until, time + 1, write_finish_timestamp + 1)
  Ldr(T0, COFS(write_finish_timestamp));
  Cmp(T0, TS);
  Csel(T0, T0, TS, GT);
  AddImm(T0, T0, 1);
  Cmp(T0, MA);
  Csel(MA, T0, MA, GT);

  // The bus
  Ldrx(T3, ctx);
  Ldrx(A, offsetof(decltype(Shared), wramh));
  Ldr(T0, 0, T3);
  Cmp(T0, TS);
  Csel(T0, T0, TS, GT);
  AddImm(T0, T0, 4);
  AndImm(T0, T0, ~3U, B);
  Str(T0, 0, T3);
  Str(T0, COFS(write_finish_timestamp));

  Ubfx(B, T1, 0, 20);
  if(size == 4)
  {
   Extr(WAY, T2, T2, 16);
   I(str_reg[lg] | B << 16 | A << 5 | WAY);
  }
  else
  {
   if(size == 1)
    EorImm(B, B, 1);
   I(str_reg[lg] | B << 16 | A << 5 | T2);
  }

  Ldrx(T3, offsetof(decltype(Shared), db));
  Ldrx(A, offsetof(decltype(Shared), next_event));
  if(size == 4)
   Str(T2, 0, T3);
  else
  {
   AndImm(B, T1, 4 - size, WAY);
   EorImm(B, B, 4 - size, WAY);
   I(str_reg[lg] | B << 16 | T3 << 5 | T2);
  }

  MovImm(B, 1);
  Strb(B, COFS(IdleTaint));
  Ldr(A, 0, A);
  Cmp(T0, A);

  I(0xD65F03C0);						// ret
 }

 // May the next Store() go to the address in w7? NE: not here. Leaves the place in the RAM in w9.
 void Probe(unsigned lg)
 {
  static_assert(offsetof(SH7095, JitNoStore) == offsetof(SH7095, AheadOn) + 1 && !(offsetof(SH7095, AheadOn) & 1), "together");
  Ldrh(T0, COFS(AheadOn));
  uint32* const never = Hole(0x35000000 | T0);			// cbnz
  // The upper seven bits are 3, and it is aligned.
  if(lg)
   Extr(T0, T1, T1, lg);
  Lsr(T0, lg ? T0 : T1, 25 - lg);
  CmpImm(T0, 3);
  uint32* const other = Hole(0x54000000 | NE);
  Ubfx(T3, T1, 0, 20);
  // Has code been made from this place, or does somebody wait there? That is for the slow way.
  Ldrx(T2, offsetof(decltype(Shared), marks));
  Lsr(T0, T3, 4);
  I(0x38604800 | T0 << 16 | T2 << 5 | T0);			// ldrb w1,[x8,w1,uxtw]
  Fill(never, p);
  CmpImm(T0, 0);
  Fill(other, p);
  I(0xD65F03C0);						// ret
 }

 //
 // Reads through the cache. In: the address in w7. NE: it is not there, or it has to be done in another way, and nothing has
 // changed. Otherwise w8 is what has been read. The slave notes the order of the ways, as it may have to be taken back.
 //
 enum { ENTRY = 19, WAY, TWO, ENTRY2, WAY2, ADDR2, NOTES };	// x25: where the slave notes the next one

 // The entry and the way. If there are two of them, the last one counts. Returns the branch for: not there.
 uint32* Find(int ea, int entry, int way)
 {
  Ubfx(T0, ea, 4, 6);
  I(0x8B001C00 | T0 << 16 | CACHE << 5 | entry);		// add entry,cache,x1,lsl #7
  AndImm(T3, ea, 0x7FFFF << 10);
  Pair(T0, T2, entry, 0);
  I(0x12800000 | way);						// mov way,#-1
  Cmp(T3, T0);
  Csel(way, ZR, way, EQ);
  Cmp(T3, T2);
  Csinc(way, way, ZR, NE);
  Pair(T0, T2, entry, 8);
  MovImm(TWO, 2);
  Cmp(T3, T0);
  Csel(way, TWO, way, EQ);
  Cmp(T3, T2);
  Csinc(way, way, TWO, NE);
  return Hole(0x37F80000 | way);				// tbnz way,#31
 }
 // Is it in the way that has been used last? Then the order stays as it is. NE: no.
 void Latest(int ea, int entry, int way)
 {
  Ubfx(T0, ea, 4, 6);
  I(0x8B001C00 | T0 << 16 | CACHE << 5 | entry);		// add entry,cache,x1,lsl #7
  Ldrb(T0, 16, entry);
  I(0x38604800 | T0 << 16 | LRU << 5 | way);			// ldrb way,[lru,w1,uxtw]
  AndImm(T3, ea, 0x7FFFF << 10);
  I(0xB8607800 | way << 16 | entry << 5 | T0);			// ldr w1,[entry,way,lsl #2]
 }
 void Place(int ea, int entry, int way, unsigned size)
 {
  I(0x8B205000 | way << 16 | entry << 5 | entry);		// add entry,entry,way,uxtw #4
  AndImm(T0, ea, 0x10 - size, TWO);
  if(size < 4)
   EorImm(T0, T0, 4 - size, TWO);
  I(0x8B204000 | T0 << 16 | entry << 5 | entry);		// add entry,entry,w1,uxtw
 }
 // The order in which the ways were used, and the address of the data in entry
 void Touch(int ea, int entry, int way, unsigned size, int note)
 {
  Ldrb(T0, 16, entry);
  if(which)
  {
   Ubfx(note, ea, 4, 6);
   Orr(note, note, T0, 8);
  }
  Orr(T0, T0, way, 6);
  AddImm(T0, T0, 64);
  I(0x38604800 | T0 << 16 | LRU << 5 | T0);			// ldrb w1,[lru,w1,uxtw]
  Strb(T0, 16, entry);
  I(0x8B205000 | way << 16 | entry << 5 | entry);		// add entry,entry,way,uxtw #4
  AndImm(T0, ea, 0x10 - size, TWO);
  if(size < 4)
   EorImm(T0, T0, 4 - size, TWO);
  I(0x8B204000 | T0 << 16 | entry << 5 | entry);		// add entry,entry,w1,uxtw
 }
 void Get(int d, unsigned size, int entry)
 {
  const uint32 ofs = DataOffset();

  if(size == 4)
   I(0xB9400000 | (ofs / 4) << 10 | entry << 5 | d);
  else if(size == 2)
   I(0x79C00000 | (ofs / 2) << 10 | entry << 5 | d);		// ldrsh
  else
   I(0x39C00000 | ofs << 10 | entry << 5 | d);			// ldrsb
 }
 static uint32 AddressBits(unsigned size) { return 0xE0000000 | (size - 1); }

 void Note(void)
 {
  if(which)
   I(0x78002400 | NOTES << 5 | T3);				// strh w9,[notes],#2
 }
 // The number of the notes, from memory and back
 void LoadNotes(int t)
 {
  static_assert(COFS(AheadLRU) < 0x1000, "in reach");
  Ldrb(t, COFS(AheadLRUCount));
  I(0x8B000400 | t << 16 | CPUREG << 5 | NOTES);		// add notes,cpu,xt,lsl #1
  I(0x91000000 | COFS(AheadLRU) << 10 | NOTES << 5 | NOTES);
 }
 void StoreNotes(int t)
 {
  Sub(t, NOTES, CPUREG);
  AddImm(t, t, -(int)COFS(AheadLRU));
  Lsr(t, t, 1);
  Strb(t, COFS(AheadLRUCount));
 }

 void ReadOne(unsigned size)
 {
  TstImm(T1, AddressBits(size), T3);
  uint32* const other = Hole(0x54000000 | NE);
  Latest(T1, ENTRY, WAY);
  Cmp(T0, T3);
  uint32* const older = Hole(0x54000000 | NE);
  Place(T1, ENTRY, WAY, size);
  Get(T2, size, ENTRY);
  I(0xD65F03C0);						// ret
  Fill(older, p);
  uint32* const miss = Find(T1, ENTRY, WAY);
  Touch(T1, ENTRY, WAY, size, T3);
  Get(T2, size, ENTRY);
  Note();
  Cmp(ZR, ZR);
  I(0xD65F03C0);						// ret
  Fill(miss, p);
  Cmp(WAY, ZR);
  Fill(other, p);
  I(0xD65F03C0);
 }
 // Two of them, the first from w7 and the second from w8, to where the addresses were. Both have to be there.
 void ReadTwo(unsigned size)
 {
  Orr(T0, T1, T2);
  TstImm(T0, AddressBits(size), T3);
  uint32* const other = Hole(0x54000000 | NE);
  Mov(ADDR2, T2);
  Latest(T1, ENTRY, WAY);
  Cmp(T0, T3);
  uint32* const older = Hole(0x54000000 | NE);
  Latest(ADDR2, ENTRY2, WAY2);
  Cmp(T0, T3);
  uint32* const older2 = Hole(0x54000000 | NE);
  Place(T1, ENTRY, WAY, size);
  Place(ADDR2, ENTRY2, WAY2, size);
  Get(T1, size, ENTRY);
  Get(T2, size, ENTRY2);
  I(0xD65F03C0);
  Fill(older, p);
  Fill(older2, p);
  uint32* const miss = Find(T1, ENTRY, WAY);
  uint32* const miss2 = Find(ADDR2, ENTRY2, WAY2);
  Touch(T1, ENTRY, WAY, size, T3);
  Touch(ADDR2, ENTRY2, WAY2, size, T2);
  if(which)
   I(0x78002400 | NOTES << 5 | T3);				// strh w9,[notes],#2
  Mov(T3, T2);
  Note();
  Get(T1, size, ENTRY);
  Get(T2, size, ENTRY2);
  Cmp(ZR, ZR);
  I(0xD65F03C0);
  Fill(miss, p);
  Fill(miss2, p);
  MovImm(T0, 1);
  Cmp(T0, ZR);
  Fill(other, p);
  I(0xD65F03C0);
 }

 //
 // Anything else that memory and registers of the chips may need: a call. w7: the address, w8: the value. The registers of
 // the processor are in memory. Returns w7: whether to go on, w8: what has been read, the time and the new limit.
 //
 // Some of it needs no call. Goes on behind it if this is not the case. The registers from POOL on are free here.
 void Direct(const unsigned w, const unsigned kind)
 {
  enum { A = 10, B, C, D };
  uint32* no[12];
  unsigned n = 0;
  const auto unless = [&](uint32 v) { no[n++] = Hole(v); };
  const auto end = [&](void) { for(unsigned i = 0; i < n; i++) Fill(no[i], p); n = 0; };

  if(kind < ACCESS_WRITE)
  {
   // The high work RAM around the cache
   Lsr(T0, T1, 25);
   CmpImm(T0, 0x26000000 >> 25);
   unless(0x54000000 | NE);
   if(kind)
   {
    TstImm(T1, (1U << kind) - 1);
    unless(0x54000000 | NE);
   }
   Ldrh(T0, COFS(AheadOn));					// and JitNoStore
   unless(0x35000000 | T0);
   Ldrb(T0, COFS(IdleRecording));
   unless(0x35000000 | T0);
   Ldrx(A, offsetof(decltype(Shared), mem_ts));
   Ldrx(B, offsetof(decltype(Shared), wramh));
   Ubfx(C, T1, 2, 18);
   I(0xB8605800 | C << 16 | B << 5 | T2);			// ldr w8,[b,c,uxtw #2]
   Extr(T2, T2, T2, 16);
   Ldrx(D, offsetof(decltype(Shared), db));
   Str(T2, 0, D);
   Ldr(T0, 0, A);
   Cmp(T0, TS);
   Csel(T0, T0, TS, GT);
   AddImm(T0, T0, 7);
   Str(T0, 0, A);
   AddImm(B, T0, 1);
   Cmp(B, MA);
   Csel(MA, B, MA, GT);
   if(kind < 2)
   {
    EorImm(C, T1, 4 - (1U << kind));
    Lsl(C, C, 3);
    I(0x1AC02400 | C << 16 | T2 << 5 | T2);			// lsr w8,w8,c
    Sbfx(T2, T2, 0, 8 << kind);
   }
   if(w)
   {
    MovImm(T1, 1);
    Strb(T1, COFS(IdleTaint));
   }
   else
   {
    Ldrx(A, offsetof(decltype(Shared), next_event));
    Ldr(A, 0, A);
    Cmp(T0, A);
    Cset(T1, LT);
   }
   I(0xD65F03C0);						// ret
   end();
  }

  if(kind == 2 || kind == ACCESS_WRITE + 2)
  {
   // The division unit
   static_assert(COFS(DVDNT) == COFS(DVSR) + 4 && COFS(DVDNTH) == COFS(DVSR) + 8 && COFS(DVDNTL) == COFS(DVSR) + 12 && COFS(DVDNTH_Shadow) == COFS(DVSR) + 16 && COFS(DVDNTL_Shadow) == COFS(DVSR) + 20, "together");
   MovImm(A, 0xFFFFFF00);
   Sub(A, T1, A);						// 0 to 0x14
   CmpImm(A, 0x14);
   unless(0x54000000 | HI);
   TstImm(A, 3);
   unless(0x54000000 | NE);
   Ldrb(T0, COFS(AheadOn));
   unless(0x35000000 | T0);
   AddImm(B, TS, 1);
   if(kind == 2)
   {
    // DVSR, DVDNT, DVDNTH, DVDNTL
    CmpImm(A, 8);
    uint32* const low = Hole(0x54000000 | LO);
    CmpImm(A, 0x10);
    unless(0x54000000 | LO);
    AddImm(A, A, -8);
    Fill(low, p);
    Cmp(B, MA);
    Csel(MA, B, MA, GT);
    AddImm(MA, MA, 1);
    Ldr(B, COFS(divide_finish_timestamp));
    Cmp(B, MA);
    Csel(MA, B, MA, GT);
    I(0x91400000 | (COFS(DVSR) >> 12) << 10 | CPUREG << 5 | B);
    I(0x91000000 | (COFS(DVSR) & 0xFFF) << 10 | B << 5 | B);
    I(0xB8604800 | A << 16 | B << 5 | T2);			// ldr w8,[b,a,uxtw]
    MovImm(T1, 1);
    Strb(T1, COFS(IdleTaint));
    I(0x91400000 | (COFS(IdleOnChip) >> 12) << 10 | CPUREG << 5 | A);
    Strb(T1, COFS(IdleOnChip) & 0xFFF, A);
    I(0xD65F03C0);
   }
   else
   {
    CmpImm(A, 0);
    uint32* const other = Hole(0x54000000 | NE);
    Cmp(B, MA);
    Csel(MA, B, MA, GT);
    Str(T2, COFS(DVSR));
    uint32* const done = p;
    MovImm(T1, 1);
    Strb(T1, COFS(IdleTaint));
    I(0xD65F03C0);

    Fill(other, p);
    CmpImm(A, 0x10);
    uint32* const not_high = Hole(0x54000000 | NE);
    Cmp(B, MA);
    Csel(MA, B, MA, GT);
    Str(T2, COFS(DVDNTH));
    Fill(Hole(0x14000000), done);

    Fill(not_high, p);
    Ldr(C, COFS(DVSR));
    unless(0x34000000 | C);
    CmpImm(A, 4);
    uint32* const wide = Hole(0x54000000 | NE);
    // The one overflow gives the same as here.
    Cmp(B, MA);
    Csel(MA, B, MA, GT);
    I(0x1AC00C00 | C << 16 | T2 << 5 | A);			// sdiv a,w8,c
    I(0x1B008000 | C << 16 | T2 << 10 | A << 5 | D);		// msub d,a,c,w8
    AddImm(B, MA, 40);
    uint32* const store = p;
    Str(B, COFS(divide_finish_timestamp));
    Str(A, COFS(DVDNT));
    Str(D, COFS(DVDNTH));
    Str(A, COFS(DVDNTL));
    Str(D, COFS(DVDNTH_Shadow));
    Str(A, COFS(DVDNTL_Shadow));
    Fill(Hole(0x14000000), done);

    // 64 by 32 bits. What does not fit in 32 bits, or only just, has rules of its own.
    Fill(wide, p);
    CmpImm(A, 0x14);
    unless(0x54000000 | NE);
    Ldr(D, COFS(DVDNTH));
    I(0xAA008000 | D << 16 | T2 << 5 | T0);			// orr x1,x8,xd,lsl #32
    I(0x93407C00 | C << 5 | C);					// sxtw xc,wc
    I(0x9AC00C00 | C << 16 | T0 << 5 | A);			// sdiv xa,x1,xc
    I(0x93407C00 | A << 5 | D);					// sxtw xd,wa
    CmpX(D, A);
    unless(0x54000000 | NE);
    MovImm(D, 0x80000000);
    Cmp(A, D);
    unless(0x54000000 | EQ);
    I(0x9B008000 | C << 16 | T0 << 10 | A << 5 | D);		// msub xd,xa,xc,x1
    Cmp(B, MA);
    Csel(MA, B, MA, GT);
    AddImm(B, TS, 39);
    Fill(Hole(0x14000000), store);
   }
   end();
  }
 }
 void Access(unsigned w, unsigned kind)
 {
  if(kind <= 2 || kind == ACCESS_WRITE + 2)
   Direct(w, kind);

  const uint32 fn = offsetof(decltype(Shared), access) + (w * ACCESS_KINDS + kind) * 8;

  I(0x29000000 | (COFS(timestamp) / 4) << 15 | MA << 10 | CPUREG << 5 | TS);	// stp ts,ma,[cpu,#]
  I(0xA9BE1BFE);						// stp x30,x6,[sp,#-32]!
  I(0xA90117E0);						// stp x0,x5,[sp,#16]
  Mov(T0, T1);
  Mov(UNTIL, T2);
  Ldrx(T3, fn);
  CallHost();
  Mov(T1, 0);
  Mov(T2, T0);
  I(0xD360FC00 | UNTIL);					// lsr x2,x0,#32
  I(0xA94117E0);						// ldp x0,x5,[sp,#16]
  I(0xA8C21BFE);						// ldp x30,x6,[sp],#32
  Pair(TS, MA, CPUREG, COFS(timestamp));
  LoadNotes(T0);
  I(0xD65F03C0);						// ret
 }

 void LdrX(int t, uint32 ofs, int n = CPUREG) { assert(!(ofs & 7) && ofs < 0x8000); I(0xF9400000 | (ofs / 8) << 10 | n << 5 | t); }
 void StrX(int t, uint32 ofs, int n = CPUREG) { assert(!(ofs & 7) && ofs < 0x8000); I(0xF9000000 | (ofs / 8) << 10 | n << 5 | t); }
 void Ldrh(int t, uint32 ofs, int n = CPUREG) { assert(!(ofs & 1) && ofs < 0x2000); I(0x79400000 | (ofs / 2) << 10 | n << 5 | t); }
 void CmpX(int n, int m) { I(0xEB00001F | m << 16 | n << 5); }
 void Min(int d, int a, int b) { Cmp(a, b); Csel(d, a, b, LT); }

 // The instruction word at address a, through the map. Changes t.
 void FetchWord(int d, int a, int map, int t)
 {
  static_assert(SH7095_EXT_MAP_GRAN_BITS == 16, "map");
  Lsr(t, a, 16);
  I(0xF8607800 | t << 16 | map << 5 | t);			// ldr xt,[map,xt,lsl #3]
  I(0x78604800 | a << 16 | t << 5 | d);				// ldrh wd,[xt,wa,uxtw]
 }

 //
 // The processor w has come to the end of its time, or the slave to something that has to wait for the master. This is
 // what Step(), StepNext() and RunLoop() do between two instructions, as far as it is the usual case: the other one goes on
 // where it was, or this one. At everything else all is left as it is, for them. In: as for Epilogue().
 //
 void Turn(const unsigned w)
 {
  enum { A = 10, B, C, D, E, F, G, H };

  RecTurns[w][1] = p;
  Ldr(T3, REC(flags), T0);
  uint32* const have_pc = Hole(0x14000000);
  RecTurns[w][0] = p;
  Pair(T1, T3, T0, REC(pc));
  Fill(have_pc, p);
  LdrX(T2, REC(id), T0);
  Turns[w] = p;
  uint32* bail[24];
  unsigned n = 0;
  const auto leave = [&](uint32 v) { bail[n++] = Hole(v); };

  // Everything of this one goes to its place.
  uint32* const fetch = Hole(0x37000000 | 4 << 19 | T3);	// tbnz w9,#4: F_MEMIF
  uint32* const fetched = p;
  Str(T1, COFS(PC));
  I(0x29000000 | (COFS(timestamp) / 4) << 15 | MA << 10 | CPUREG << 5 | TS);
  StrX(T2, COFS(Pipe_ID));
  StrX(T0, COFS(JitResume));
  if(w)
   StoreNotes(A);

  if(!w)
   TurnTop = p;
  Ldr(A, COFS(IdlePC));
  Cmp(A, T1);
  uint32* const head = Hole(0x54000000 | EQ);
  Raws[w] = p;

  if(w)
  {
   LdrX(E, offsetof(decltype(Shared), cpu), LRU);		// the master
   Ldrb(A, COFS(AheadOn));
   uint32* const was_ahead = Hole(0x35000000 | A);
   AndImm(A, T3, R_MASK);
   CmpImm(A, R_OP);
   leave(0x54000000 | EQ);
   Ldr(A, COFS(EPending));
   leave(0x35000000 | A);
   Ldr(A, COFS(FRT_WDT_NextTS));
   Cmp(TS, A);
   leave(0x54000000 | GE);
   AddImm(C, A, -1);
   Ldr(B, COFS(timestamp), E);
   AddImm(UNTIL, B, -1);
   Strb(ZR, COFS(AheadLRUCount));
   Cmp(TS, UNTIL);
   uint32* const in_time = Hole(0x54000000 | LE);
   // AheadStart()
   static_assert(!(offsetof(SH7095, R) & 7) && !(offsetof(SH7095, AheadState) & 7) && sizeof(SH7095::AheadState) == 128, "copied in one go");
   I(0x91000000 | COFS(R) << 10 | CPUREG << 5 | A);
   I(0x91000000 | COFS(AheadState) << 10 | CPUREG << 5 | B);
   for(unsigned o = 0; o < 4; o++)
    I(0xAD400000 | (o * 2) << 15 | (o * 2 + 1) << 10 | A << 5 | (o * 2));	// ldp q,q,[a,#]
   for(unsigned o = 0; o < 4; o++)
    I(0xAD000000 | (o * 2) << 15 | (o * 2 + 1) << 10 | B << 5 | (o * 2));	// stp q,q,[b,#]
   StrX(ZR, COFS(JitAhead) + offsetof(SH7095::JitRaw, where));
   MovImm(A, 1);
   Strb(A, COFS(AheadOn));
   AddImm(UNTIL, TS, SH7095::AHEAD_MAX_CYCLES);
   Fill(in_time, p);
   Min(UNTIL, C, UNTIL);
   uint32* const again = Hole(0x14000000);

   // The turn of the master
   Fill(was_ahead, p);
   Ldr(A, COFS(IdleCountdown));
   I(0x71000400 | A << 5 | A);					// subs a,a,#1
   leave(0x54000000 | EQ);
   Ldrb(B, COFS(IdleRecording), E);
   leave(0x35000000 | B);
   Ldr(B, COFS(DMA_PenaltyKludgeAccum), E);
   leave(0x35000000 | B);
   Ldr(B, COFS(IdlePC), E);
   Ldr(C, COFS(PC), E);
   Cmp(B, C);
   leave(0x54000000 | EQ);
   Ldr(B, COFS(timestamp), E);
   Cmp(B, TS);
   leave(0x54000000 | GT);
   Ldr(F, COFS(FRT_WDT_NextTS), E);
   Cmp(B, F);
   uint32* const timers = Hole(0x54000000 | GE);
   Ldrx(G, offsetof(decltype(Shared), mem_ts));
   Ldr(C, 0, G);
   Ldrx(D, offsetof(decltype(Shared), next_event));
   Ldr(D, 0, D);
   Cmp(B, C);
   Csel(C, B, C, GT);
   Str(C, 0, G);
   Str(A, COFS(IdleCountdown));
   uint32* const look = p;
   Cmp(C, D);
   uint32* const due = Hole(0x54000000 | GE);
   Min(D, D, F);
   AddImm(D, D, -1);
   Min(UNTIL, D, TS);
   Mov64(CPUREG, E);
   GoOn(0);
   Fill(again, p);
   GoOn(1);

   Fill(due, p);
   Fill(QuietPoll(E, A, B, C, D), look);
   Poll();
   uint32* const other = Hole(0x34000000 | T1);
   MovImm(T3, R_NEXT);
   AfterPoll();
   Fill(timers, p);
   Mov64(CPUREG, E);
   MovImm(T3, R_NEXT);
   AfterPoll();
   // It has to be the one that was on.
   Fill(other, p);
   MovImm(T3, R_NEXT | F_TURN);
   Jump(KeepExit);
  }
  else
  {
   LdrX(E, offsetof(decltype(Shared), cpu) + 8, LRU);	// the slave
   Ldr(B, COFS(DMA_PenaltyKludgeAccum));
   leave(0x35000000 | B);
   Ldr(A, COFS(FRT_WDT_NextTS));
   uint32* const look = p;
   PairX(C, D, LRU, offsetof(decltype(Shared), mem_ts));
   Ldr(C, 0, C);
   Ldr(D, 0, D);
   Cmp(TS, C);
   Csel(C, TS, C, GT);
   Min(F, D, A);
   AddImm(F, F, -1);
   static_assert(offsetof(SH7095, IdleRecording) == offsetof(SH7095, IdleVirtual) + 1 && !(offsetof(SH7095, IdleVirtual) & 1), "together");
   Ldrh(B, COFS(IdleVirtual), E);
   uint32* const is_virtual = Hole(0x35000000 | B);
   Ldr(B, COFS(timestamp), E);
   Cmp(TS, B);
   uint32* const behind = Hole(0x54000000 | GT);
   Ldr(A, COFS(IdleCountdown), E);
   I(0x71000400 | A << 5 | A);
   leave(0x54000000 | EQ);
   Str(A, COFS(IdleCountdown), E);
   uint32* const both = Hole(0x14000000);
   Fill(is_virtual, p);
   leave(0x36000000 | B);					// tbz: it is recording
   Ldr(B, COFS(IdleLimit), E);
   Cmp(TS, B);
   leave(0x54000000 | GT);
   Fill(both, p);
   Cmp(C, D);
   uint32* const due = Hole(0x54000000 | GE);
   Cmp(TS, F);
   uint32* const timers = Hole(0x54000000 | GT);			// The events come first.
   Min(UNTIL, F, B);
   GoOn(0);

   Fill(timers, p);
   Poll(offsetof(decltype(Shared), timer));
   MovImm(T3, R_NEXT);
   AfterPoll();

   Fill(due, p);
   uint32* const done = QuietPoll(CPUREG, A, B, C, D);
   Poll();
   MovImm(T3, R_NEXT);
   uint32* const other = Hole(0x34000000 | T1);
   AfterPoll();
   Fill(other, p);
   leave(0x14000000);

   Fill(done, p);
   Ldrx(A, offsetof(decltype(Shared), mem_ts));
   Str(C, 0, A);
   // DMA_Update() of a slave that is neither waiting nor ahead
   Ldrb(A, COFS(IdleVirtual), E);
   Ldrb(B, COFS(AheadOn), E);
   Orr(A, A, B);
   MovImm(T3, 1);
   uint32* const alone = Hole(0x35000000 | A);
   Strb(T3, COFS(IdleTaint), E);
   Fill(alone, p);
   MovImm(T3, R_NEXT);
   Jump(look);

   Fill(behind, p);
   Ldr(B, COFS(IdlePC), E);
   Ldr(C, COFS(PC), E);
   Cmp(B, C);
   leave(0x54000000 | EQ);
   Ldr(B, COFS(timestamp), E);
   Ldr(F, COFS(FRT_WDT_NextTS), E);
   Cmp(B, F);
   leave(0x54000000 | GE);
   Str(TS, COFS(IdleSyncTS), E);
   Strb(ZR, COFS(AheadOn), E);
   Strb(ZR, COFS(AheadLRUCount), E);
   Min(UNTIL, TS, F);
   AddImm(UNTIL, UNTIL, -1);
   Mov64(CPUREG, E);
   GoOn(1);
  }

  Fill(fetch, p);
  AddImm(B, T1, -2);
  Ldrx(A, offsetof(decltype(Shared), map));
  FetchWord(E, B, A, C);
  Mov(F, T2);
  uint32* const have = Hole(0x36000000 | 5 << 19 | T3);		// tbz w9,#5: F_MEMID
  AddImm(B, T1, -4);
  FetchWord(F, B, A, C);
  Ldrx(G, offsetof(decltype(Shared), decode));
  I(0x38604800 | F << 16 | G << 5 | H);				// ldrb h,[g,f,uxtw]
  Orr(F, F, H, 24);
  Fill(have, p);
  I(0xAA008000 | E << 16 | F << 5 | T2);			// orr x8,xf,xe,lsl #32
  Jump(fetched);

  Fill(head, p);
  OrrImm(T3, T3, F_HEAD);
  for(unsigned i = 0; i < n; i++)
   Fill(bail[i], p);
  AndImm(T3, T3, R_MASK | F_HEAD);
  MovImm(A, F_TURN | (w ? F_WHICH : 0));
  Orr(T3, T3, A);
  Jump(KeepExit);
  assert(n <= sizeof(bail) / sizeof(bail[0]));
 }
 void AfterPoll(void)
 {
  Ldr(T1, COFS(PC));
  Pair(TS, MA, CPUREG, COFS(timestamp));
  LdrX(T0, COFS(JitState) + offsetof(SH7095::JitRaw, where));
  uint32* const raw = Hole(0xB5000000 | T0);			// cbnz x1
  Fill(raw, Raws[0]);
  Jump(TurnTop);
 }
 // Something is due at the time c. If it is no more than checks for transfers that find nothing to do, they are done here.
 // Returns where to go if not. d: the next event. Uses T0 to T3, a and b.
 uint32* QuietPoll(int master, int a, int b, int c, int d)
 {
  #define Q(field) ((uint32)(offsetof(decltype(Shared), quiet) + offsetof(QuietPolls, field)))
  uint32* no[2];

  Ldr(T3, Q(hard), LRU);
  Cmp(c, T3);
  no[0] = Hole(0x54000000 | GE);
  Ldr(a, COFS(IdleCountdown), master);
  I(0x71000400 | a << 5 | a);					// subs a,a,#1
  no[1] = Hole(0x54000000 | EQ);
  Str(a, COFS(IdleCountdown), master);
  Ldr(T0, Q(at[0]), LRU);
  Ldr(T1, Q(at[1]), LRU);

  // The order of the first two in the list, should they come at the same time from now on. Who is late is put back first.
  Ldr(a, Q(second), LRU);
  Cmp(T0, T1);
  Csel(a, ZR, a, LT);
  Csinc(a, a, ZR, LE);
  Csel(d, T0, T1, GT);
  Cmp(d, c);
  Cset(T2, EQ);
  Eor(a, a, T2);
  Str(a, Q(second), LRU);

  Ldr(T2, Q(at[2]), LRU);
  AddImm(b, c, 128);
  Cmp(c, T0);
  Csel(T0, b, T0, GE);
  Cmp(c, T1);
  Csel(T1, b, T1, GE);
  Str(T0, Q(at[0]), LRU);
  Str(T1, Q(at[1]), LRU);
  Min(d, T0, T1);
  Cmp(c, T2);
  uint32* const not_scu = Hole(0x54000000 | LT);
  Ldr(a, Q(until), LRU);
  Min(a, a, c);
  Str(a, Q(counter), LRU);
  AddImm(T2, c, DMA_UpdateTimingGran);
  Str(T2, Q(until), LRU);
  Str(T2, Q(at[2]), LRU);
  Fill(not_scu, p);
  Min(d, d, T2);
  Min(d, d, T3);

  // The sound: every 128 cycles, no matter how late
  Ldr(T0, Q(at[3]), LRU);
  Sub(T1, c, T0);
  AndImm(T1, T1, ~127U);
  AddImm(T1, T1, 128);
  Add(T1, T0, T1);
  Cmp(c, T0);
  Csel(T1, T1, T0, GE);
  Str(T1, Q(at[3]), LRU);
  Min(d, d, T1);
  MovImm(a, 1);
  Str(a, Q(some), LRU);
  Ldrx(b, offsetof(decltype(Shared), next_event));
  Str(d, 0, b);
  uint32* const done = Hole(0x14000000);
  Fill(no[0], p);
  Fill(no[1], p);

  return done;
  #undef Q
 }
 // Back at the top for the master if this was all.
 void Poll(uint32 fn = offsetof(decltype(Shared), polls))
 {
  Ldrx(T3, fn);
  CallHost();
  Mov64(T1, CPUREG);
  LoadPointer(LRU, &Shared);
  LdrX(CPUREG, offsetof(decltype(Shared), cpu), LRU);
  LoadNotes(T3);
 }
 void CallHost(void)
 {
 #ifdef ECH_SH2_JIT_SIM
  I(0x0000F000);						// The simulator makes this call.
 #else
  I(0xD63F0000 | T3 << 5);					// blr x9
 #endif
 }

 // Back into the middle of a block, some time later. The time of the memory access has to be the same one still. x9: JitResume
 void ResumeRec(const unsigned w)
 {
  enum { SEEN = 10, B };

  uint32* const top = p;
  I(0xB9800000 | (REC(seen) / 4) << 10 | T3 << 5 | SEEN);	// ldrsw seen,[x9,#]
  I(0x8B000000 | SEEN << 16 | T3 << 5 | SEEN);			// add seen,x9,seen
  Ldr(T1, 0, SEEN);
  uint32* const again = Hole(0x34000000 | T1);			// cbz
  #ifdef ECH_SH2_JIT_SIM
  I(0x0000F002);						// The simulator looks whether this is true, for the block in x10.
  #endif
  uint32* const fine = p;
  Ldr(T1, REC(wait), T3);
  Sub(T2, MA, TS);
  Cmp(T1, T2);
  uint32* const maybe = Hole(0x54000000 | NE);
  uint32* const good = p;
  StrX(ZR, COFS(JitResume));
  I(0x91000000 | (uint32)(sizeof(Rec) - offsetof(Rec, pc)) << 10 | T3 << 5 | T3);
  I(0xD61F0000 | T3 << 5);					// br x9

  Fill(maybe, p);
  MovImm(B, (uint32)WAIT_ANY);
  Cmp(T1, B);
  Fill(Hole(0x54000000 | EQ), good);
  MovImm(B, WAIT_PAST);
  Cmp(T1, B);
  uint32* const no = Hole(0x54000000 | NE);
  Cmp(T2, ZR);
  Fill(Hole(0x54000000 | LE), good);
  Fill(no, p);
  // It is over: from here on for the interpreter.
  I(0xB85FC000 | SEEN << 5 | T1);				// ldur w7,[seen,#-4]
  I(0x8B20C000 | T1 << 16 | SEEN << 5 | T1);			// add x7,seen,w7,sxtw
  I(0xD2800021);						// mov x1,#1: It comes from outside, whatever was in there.
  I(0xD61F0000 | T1 << 5);					// br x7

  Fill(again, p);
  I(0x10000081);						// adr x1,.+16
  I(0x91000000 | 8 << 10 | SEEN << 5 | SEEN);			// add seen,seen,#8: "look" of the block
  I(0xD61F0000 | SEEN << 5);					// br seen
  I(0xD503201F);						// nop
  LdrX(T3, COFS(JitResume));
  I(0xB9800000 | (REC(seen) / 4) << 10 | T3 << 5 | SEEN);
  I(0x8B000000 | SEEN << 16 | T3 << 5 | SEEN);
  Jump(fine);
  (void)top;
 }

 //
 // The block is interrupted. x30: where it goes on. Everything stays in the registers as it is.
 //
 void SaveRaw(uint32 ofs, int base)
 {
  I(0x91000000 | ofs << 10 | CPUREG << 5 | base);
  for(unsigned i = 0; i < 4; i++)
   I(0x29000000 | (i * 2) << 15 | (POOL + i * 2 + 1) << 10 | base << 5 | (POOL + i * 2));	// stp w,w,[base,#]
  I(0x29000000 | 8 << 15 | MA << 10 | base << 5 | TS);
  StrX(30, offsetof(SH7095::JitRaw, where), base);
 }
 void LoadRaw(int base)		// and there
 {
  static_assert(COFS(JitState) < 0x1000 && COFS(JitAhead) < 0x1000, "in reach");
  I(0x91000000 | COFS(JitState) << 10 | CPUREG << 5 | base);
  LdrX(T3, offsetof(SH7095::JitRaw, where), base);
  StrX(ZR, offsetof(SH7095::JitRaw, where), base);
  for(unsigned i = 0; i < 4; i++)
   Pair(POOL + i * 2, POOL + i * 2 + 1, base, i * 8);
  Pair(TS, MA, base, 32);
  I(0xD61F0000 | T3 << 5);					// br x9
 }
 void Pauses_(const unsigned w)
 {
  OutOfTime[w][0] = p;
  Mov(T1, TS);
  OutOfTime[w][1] = p;
  uint32* stop[3];
  unsigned n = 0;

  if(!w)
   Next(true);
  else
  {
   // The slave goes on alone for a while: AheadStart(), after what Step() and StepNext() look at.
   Ldrb(T0, COFS(AheadOn));
   stop[n++] = Hole(0x35000000 | T0);
   Ldr(T0, COFS(EPending));
   stop[n++] = Hole(0x35000000 | T0);
   Ldr(T2, COFS(FRT_WDT_NextTS));
   Cmp(T1, T2);
   stop[n++] = Hole(0x54000000 | GE);
   LdrX(T3, offsetof(decltype(Shared), cpu), LRU);		// the master
   Ldr(T0, COFS(timestamp), T3);
   AddImm(T2, T2, -1);
   AddImm(UNTIL, T0, -1);
   I(0x91000000 | COFS(AheadLRU) << 10 | CPUREG << 5 | NOTES);	// none
   Cmp(T1, UNTIL);
   uint32* const in_time = Hole(0x54000000 | LE);
   SaveRaw(COFS(JitAhead), T3);
   I(0x91000000 | COFS(R) << 10 | CPUREG << 5 | T0);
   I(0x91000000 | COFS(AheadState) << 10 | CPUREG << 5 | T3);
   for(unsigned o = 0; o < 4; o++)
    I(0xAD400000 | (o * 2) << 15 | (o * 2 + 1) << 10 | T0 << 5 | (o * 2));	// ldp q,q,[x1,#]
   for(unsigned o = 0; o < 4; o++)
    I(0xAD000000 | (o * 2) << 15 | (o * 2 + 1) << 10 | T3 << 5 | (o * 2));	// stp q,q,[x9,#]
   MovImm(T0, 1);
   Strb(T0, COFS(AheadOn));
   AddImm(UNTIL, T1, SH7095::AHEAD_MAX_CYCLES);
   Fill(in_time, p);
   Min(UNTIL, T2, UNTIL);
   I(0xD65F03C0);						// ret
  }
  for(unsigned i = 0; i < n; i++)
   Fill(stop[i], p);
  MovImm(T3, R_TIME | Whose());
  uint32* const time = Hole(0x14000000);

  Interrupt[w][0] = p;
  Mov(T1, TS);
  Interrupt[w][1] = p;
  MovImm(T3, (w ? R_OP : R_NEXT) | Whose());
  Fill(time, p);
  SaveRaw(COFS(JitState), T0);
  if(w)
   StoreNotes(T2);
  Str(T1, COFS(timestamp));
  Mov(TS, T1);
  Jump(Raws[w]);
 }
 // From outside, with Shared.look
 void EnterRaw(void)
 {
  Ldrx(T3, offsetof(decltype(Shared), look));
  uint32* const fine = Hole(0xB4000000 | T3);
  I(0x10000061);						// adr x1,.+12
  I(0xD61F0000 | T3 << 5);
  I(0xD503201F);
  Fill(fine, p);
  LoadRaw(T0);
 }

 // Into the processor in x0, up to UNTIL.
 void GoOn(const unsigned w)
 {
  enum { A = 10, B, C, D };
  uint32* bail[8];
  unsigned n = 0;

  LoadNotes(A);
  Ldr(A, COFS(EPending));
  bail[n++] = Hole(0x35000000 | A);
  static_assert(COFS(Cache) < 0x1000, "in reach");
  I(0x91000000 | COFS(Cache) << 10 | CPUREG << 5 | CACHE);
  LdrX(A, COFS(JitState) + offsetof(SH7095::JitRaw, where));
  uint32* const not_raw = Hole(0xB4000000 | A);
  LoadRaw(T0);

  Fill(not_raw, p);
  Pair(TS, MA, CPUREG, COFS(timestamp));
  Ldr(A, COFS(CacheReadEnd));
  bail[n++] = Hole(0x34000000 | A);
  LdrX(A, COFS(JitLater));
  bail[n++] = Hole(0xB5000000 | A);

  // In the middle of a block?
  LdrX(T3, COFS(JitResume));
  uint32* const start_of_one = Hole(0xB4000000 | T3);		// cbz x9
  ResumeRec(w);

  Fill(start_of_one, p);
  Ldr(T1, COFS(PC));
  LdrX(C, COFS(Pipe_ID));
  I(0x4A400000 | T1 << 16 | SLOT_FOLD << 10 | T1 << 5 | A);	// eor a,w7,w7,lsr #SLOT_FOLD
  Ubfx(A, A, 1, SLOT_BITS);
  LoadPointer(B, Slots[w]);
  I(0x8B001400 | A << 16 | B << 5 | B);				// add xb,xb,xa,lsl #5
  Ldr(A, 0, B);
  Cmp(A, T1);
  bail[n++] = Hole(0x54000000 | NE);
  I(0xF8404000 | B << 5 | A);					// ldur xa,[xb,#4]: id and iff
  CmpX(A, C);
  bail[n++] = Hole(0x54000000 | NE);
  LdrX(T3, offsetof(Slot, code), B);
  bail[n++] = Hole(0xB4000000 | T3);
  I(0xD2800021);						// mov x1,#1
  I(0x91001000 | T3 << 5 | T3);					// add x9,x9,#4
  I(0xD61F0000 | T3 << 5);

  for(unsigned i = 0; i < n; i++)
   Fill(bail[i], p);
  MovImm(T3, R_NEXT | F_TURN | (w ? F_WHICH : 0));
  Jump(KeepExit);
 }

 void Finish(void) { Literals(); }

 const uint32* seen;
 const uint32* entry;
 const uint32* check = nullptr;
 bool in_tail = false;
 bool kept = false;		// Somebody tells when the instructions are written to.
 Block* block = nullptr;

 // Has nothing been written since this block was looked at?
 uint32* Seen(void)
 {
  if(in_tail)
  {
   LoadPointer(T2, seen);
   Ldr(T2, 0, T2);
  }
  else
   I(0x18000000 | ((uint32)(seen - p) & 0x7FFFF) << 5 | T2);	// ldr w8,seen
  uint32* const h = Hole(0x34000000 | T2);			// cbz
 #ifdef ECH_SH2_JIT_SIM
  if(in_tail)
   sim_checks[p] = sim_checks.at(block->check);
  else
   sim_checks[p] = { this->which, nranges, nwent, ranges, went };
  check = p;
  if(!in_tail)
   sim_checks[seen] = sim_checks.at(p);
  I(0x0000F001);						// The simulator looks whether this is true.
 #endif
  return h;
 }

 static bool Mark(uint32 a, uint32 len)
 {
  a &= 0x1FFFFFFF;
  if(a + len <= 0x00100000)
   return true;							// BIOS
  if(!(a >= 0x00200000 && a + len <= 0x00400000) && !(a >= 0x06000000 && a + len <= 0x08000000))
   return false;
  for(uint32 i = (a & 0xFFFFF) >> 4; i <= ((a & 0xFFFFF) + len - 1) >> 4; i++)
   CodeMark[a >= 0x06000000][i & 0xFFFF] = 1;
  return true;
 }

 // stop: the block ends there.
 bool Compile(uint32 pc, uint16 idw, uint16 ifw, uint32 stop)
 {
  stop_pc = stop;
  nwent = 0;
  start = p;
  start_pc = pc;
  uint32* const cold_start = q;

  Pipe first;
  first.pc = pc;
  first.id = idw;
  first.op = InstrDecodeTab[idw];
  first.iff = ifw;

  if(!Supported(first))
   return false;

  // Without the code: what is read, and how long it takes.
  nranges = 0;
  Note(pc - 4);
  Note(pc - 2);

  Begin(first);
  dry = true;
  Trace();
  dry = false;
  p = start;
  q = cold_start;

  // From memory that nobody writes to without a word? Then it only has to be looked at again after that.
  kept = true;

  for(unsigned i = 0; i < nranges; i++)
   kept &= Mark(ranges[i].lo, ranges[i].len);

  uint32* const middle_at = p;
  I(0);								// where to go with x1 = 1 if it cannot go on, from "seen" on
  seen = p;
  I(0);								// not 0: Everything has been found as it should be, and nothing has been written since.
  entry = p;
  I(0xD2800001);						// mov x1,#0: from another block. Pipe_ID and Pipe_IF are not stored.
  look = p;							// 1: from outside, they are. More: go on there.
  uint32* const look_again = Seen();

  valid = p;
  block = &Blocks[NumBlocks];
  Begin(first);
  Trace();
  RunCopies();
  Stubs();
  Cold();

  uint32* idle[MAX_RANGES];
  uint32* told;
  uint32* stale;

  Fill(look_again, p);
  // Does it start to wait for something in here? At the start of the block, somebody who comes from outside has been told.
  Ldr(T1, COFS(IdlePC));
  for(unsigned i = 0; i < nwent; i++)
  {
   MovImm(T2, went[i].lo);
   Sub(T2, T1, T2);
   CmpImm(T2, went[i].len);
   idle[i] = Hole(0x54000000 | LO);
  }
  told = p;

  // Are the instructions still the same?
  bool chain = false;

  for(unsigned i = 0; i < nranges; i++)
  {
   const uint32 len = ranges[i].len;
   const uint8* const m = (const uint8*)(SH7095_FastMap[ranges[i].lo >> SH7095_EXT_MAP_GRAN_BITS] + ranges[i].lo);

   LoadPointer(T1, m);
   for(uint32 o = 0; o < len; )
   {
    uint32 at = o, size = 8;

    if(len < 8)
     size = (len - o >= 4) ? 4 : 2;
    else if(at + 8 > len)
     at = len - 8;

    uint64 v = 0;
    memcpy(&v, m + at, size);

    if(size == 8)
     I(0xF8400000 | at << 12 | T1 << 5 | T2);			// ldur x8,[x7,#at]
    else if(size == 4)
     I(0xB8400000 | at << 12 | T1 << 5 | T2);
    else
     I(0x78400000 | at << 12 | T1 << 5 | T2);
    Literal(T3, v);
    if(chain)
     I(0xFA400000 | T3 << 16 | EQ << 12 | T2 << 5);		// ccmp x8,x9,#0,eq
    else
     I(0xEB00001F | T3 << 16 | T2 << 5);			// cmp x8,x9
    chain = true;
    o = at + size;
   }
  }
  stale = Hole(0x54000000 | NE);

  if(kept)
  {
   // The marks may have been taken away by the write.
   const uint8* last = nullptr;
   MovImm(T3, 1);
   for(unsigned i = 0; i < nranges; i++)
   {
    const uint32 a = ranges[i].lo & 0x1FFFFFFF;

    if(a + ranges[i].len <= 0x00100000)
     continue;
    const uint8* const m = &CodeMark[a >= 0x06000000][((a & 0xFFFFF) >> 4) & 0xFFFF];
    const unsigned n = (((a & 0xF) + ranges[i].len - 1) >> 4) + 1;

    if(m != last)
     LoadPointer(T1, last = m);
    for(unsigned g = 0; g < n; g++)
     Strb(T3, g, T1);
   }
   Ldr(T1, COFS(IdlePC));
   MovImm(T2, start_pc);
   Cmp(T1, T2);
   uint32* const waits = Hole(0x54000000 | EQ);
   I(0x10000000 | ((uint32)(seen - p) & 0x7FFFF) << 5 | T2);	// adr x8,seen
   Str(T3, 0, T2);
   Fill(waits, p);
  }
  I(0xF100041F | T0 << 5);					// cmp x1,#1
  uint32* const fresh = Hole(0x54000000 | LS);
  I(0xD61F0000 | T0 << 5);					// br x1
  Fill(fresh, valid);

  for(unsigned i = 0; i < nwent; i++)
   Fill(idle[i], p);
  MovImm(T2, start_pc);
  Cmp(T1, T2);
  uint32* const middle = Hole(0x54000000 | NE);
  uint32* const from_link = Hole(0xB4000000 | T0);		// cbz x1
  Jump(told);
  Fill(middle, p);
  Fill(from_link, p);
  if(kept)
  {
   uint32* const mine = const_cast<uint32*>(seen);

   for(unsigned i = 0; i < nwent; i++)
   {
    for(uint32 o = 0; o < went[i].len; o += 2)
     Join(mine, (went[i].lo + o) >> 1);
   }
   for(unsigned i = 0; i < nranges; i++)
   {
    const uint32 a = ranges[i].lo & 0x1FFFFFFF;

    for(uint32 g = (a & 0xFFFFF) >> 4; a >= 0x00100000 && g <= ((a & 0xFFFFF) + ranges[i].len - 1) >> 4; g++)
     Join(mine, KeyOfPlace(a >= 0x06000000, g & 0xFFFF));
   }
  }
  *middle_at = (uint32)((p - seen) * 4);
  assert(look == seen + 2);
  *block = { start_pc, (uint8)which, kept, seen, look, p, check };
  NumBlocks++;
  for(unsigned i = 0; i < 2; i++)
  {
   const uint32 reason = i ? R_STALE : R_START;

   if(i)
    Fill(stale, p);
   uint32* const linked = Hole(0xB4000000 | T0);		// cbz x1
   MovImm(T3, reason | F_KEEP | Whose());
   Jump(KeepExit);
   Fill(linked, p);
   Leave(reason, start_pc);
  }
  Literals();
  Hot();

  return !failed;
 }

 static bool Supported(uint8 op)
 {
  if((op & 0x7F) >= 0x64 && (op & 0x7F) <= 0x6E && (op & 0x80))	// a jump in a delay slot
   return false;

  switch(op)
  {
   #define BEGIN_OP(x) OP_##x
   BEGIN_OP(MOV_IMM_REG) BEGIN_OP(MOV_W_PCREL_REG) BEGIN_OP(MOV_L_PCREL_REG) BEGIN_OP(MOV_REG_REG)
   BEGIN_OP(MOV_B_REGINDIR_REG) BEGIN_OP(MOV_W_REGINDIR_REG) BEGIN_OP(MOV_L_REGINDIR_REG)
   BEGIN_OP(MOV_B_REGINDIRPI_REG) BEGIN_OP(MOV_W_REGINDIRPI_REG) BEGIN_OP(MOV_L_REGINDIRPI_REG)
   BEGIN_OP(MOV_B_REGINDIRDISP_REG0) BEGIN_OP(MOV_W_REGINDIRDISP_REG0) BEGIN_OP(MOV_L_REGINDIRDISP_REG)
   BEGIN_OP(MOV_B_IDXREGINDIR_REG) BEGIN_OP(MOV_W_IDXREGINDIR_REG) BEGIN_OP(MOV_L_IDXREGINDIR_REG)
   BEGIN_OP(MOV_B_GBRINDIRDISP_REG0) BEGIN_OP(MOV_W_GBRINDIRDISP_REG0) BEGIN_OP(MOV_L_GBRINDIRDISP_REG0)
   BEGIN_OP(MOV_B_REG_REGINDIR)
   BEGIN_OP(MOV_W_REG_REGINDIR)
   BEGIN_OP(MOV_L_REG_REGINDIR)
   BEGIN_OP(MOV_B_REG_REGINDIRPD)
   BEGIN_OP(MOV_W_REG_REGINDIRPD)
   BEGIN_OP(MOV_L_REG_REGINDIRPD)
   BEGIN_OP(MOV_B_REG0_REGINDIRDISP)
   BEGIN_OP(MOV_W_REG0_REGINDIRDISP)
   BEGIN_OP(MOV_L_REG_REGINDIRDISP)
   BEGIN_OP(MOV_B_REG_IDXREGINDIR)
   BEGIN_OP(MOV_W_REG_IDXREGINDIR)
   BEGIN_OP(MOV_L_REG_IDXREGINDIR)
   BEGIN_OP(MOV_B_REG0_GBRINDIRDISP)
   BEGIN_OP(MOV_W_REG0_GBRINDIRDISP)
   BEGIN_OP(MOV_L_REG0_GBRINDIRDISP)
   BEGIN_OP(MOVA_PCREL_REG0) BEGIN_OP(MOVT_REG) BEGIN_OP(SWAP_B_REG_REG) BEGIN_OP(SWAP_W_REG_REG) BEGIN_OP(XTRCT_REG_REG)
   BEGIN_OP(ADD_REG_REG) BEGIN_OP(ADD_IMM_REG) BEGIN_OP(ADDC_REG_REG) BEGIN_OP(ADDV_REG_REG)
   BEGIN_OP(CMP_EQ_IMM_REG0) BEGIN_OP(CMP_EQ_REG_REG) BEGIN_OP(CMP_HS_REG_REG) BEGIN_OP(CMP_GE_REG_REG) BEGIN_OP(CMP_HI_REG_REG)
   BEGIN_OP(CMP_GT_REG_REG) BEGIN_OP(CMP_PZ_REG) BEGIN_OP(CMP_PL_REG) BEGIN_OP(CMP_STR_REG_REG)
   BEGIN_OP(DIV1_REG_REG) BEGIN_OP(DIV0S_REG_REG) BEGIN_OP(DIV0U) BEGIN_OP(DMULS_L_REG_REG) BEGIN_OP(DMULU_L_REG_REG) BEGIN_OP(DT)
   BEGIN_OP(EXTS_B_REG_REG) BEGIN_OP(EXTS_W_REG_REG) BEGIN_OP(EXTU_B_REG_REG) BEGIN_OP(EXTU_W_REG_REG)
   BEGIN_OP(MAC_L) BEGIN_OP(MAC_W) BEGIN_OP(MUL_L_REG_REG) BEGIN_OP(MULS_W_REG_REG) BEGIN_OP(MULU_W_REG_REG)
   BEGIN_OP(NEG_REG_REG) BEGIN_OP(NEGC_REG_REG) BEGIN_OP(SUB_REG_REG) BEGIN_OP(SUBC_REG_REG) BEGIN_OP(SUBV_REG_REG)
   BEGIN_OP(AND_REG_REG) BEGIN_OP(AND_IMM_REG0) BEGIN_OP(NOT_REG_REG) BEGIN_OP(OR_REG_REG) BEGIN_OP(OR_IMM_REG0)
   BEGIN_OP(TST_REG_REG) BEGIN_OP(TST_IMM_REG0) BEGIN_OP(XOR_REG_REG) BEGIN_OP(XOR_IMM_REG0)
   BEGIN_OP(ROTL_REG) BEGIN_OP(ROTR_REG) BEGIN_OP(ROTCL_REG) BEGIN_OP(ROTCR_REG) BEGIN_OP(SHAR_REG) BEGIN_OP(SHLL_REG) BEGIN_OP(SHLR_REG)
   BEGIN_OP(SHLL2_REG) BEGIN_OP(SHLR2_REG) BEGIN_OP(SHLL8_REG) BEGIN_OP(SHLR8_REG) BEGIN_OP(SHLL16_REG) BEGIN_OP(SHLR16_REG)
   BEGIN_OP(BF) BEGIN_OP(BF_S) BEGIN_OP(BT) BEGIN_OP(BT_S) BEGIN_OP(BRA) BEGIN_OP(BRAF_REG) BEGIN_OP(BSR) BEGIN_OP(BSRF_REG)
   BEGIN_OP(JMP_REGINDIR) BEGIN_OP(JSR_REGINDIR) BEGIN_OP(RTS)
   BEGIN_OP(CLRT) BEGIN_OP(CLRMAC) BEGIN_OP(LDS) BEGIN_OP(LDS_L) BEGIN_OP(NOP) BEGIN_OP(SETT) BEGIN_OP(STS)
   BEGIN_OP(STS_L) BEGIN_OP(STC_L) BEGIN_OP(STC) BEGIN_OP(LDC)
	return true;
   #undef BEGIN_OP
  }
  return false;
 }

 unsigned count = 0;
 unsigned nranges = 0;
 private:

 // x18 belongs to the system. Every register used here may be changed by a function.
 enum { CPUREG = 0, T0 = 1, UNTIL = 2, TS = 3, MA = 4, CACHE = 5, LRU = 6, T1 = 7, T2 = 8, T3 = 9, POOL = 10, POOL_END = 18, ZR = 31 };
 enum { EQ = 0, NE = 1, HS = 2, LO = 3, MI = 4, PL = 5, VS = 6, VC = 7, HI = 8, LS = 9, GE = 10, LT = 11, GT = 12, LE = 13 };
 enum { G_SR = 16, G_GBR, G_MACH, G_MACL, G_PR, G_VBR, G_TARGET, G_TMP0, G_TMP1, G_TMP2, G_FIRST, G_COUNT };	// after R0 ... R15
 static_assert(G_COUNT == NUM_GUEST, "");

 //
 // The time is TS + k. MA_until is TS + m, or in the register MA, in which case "passed" says that the time is known to
 // be past it.
 //
 struct Timing
 {
  int k, m;
  bool known, passed;
 };

 struct Regs
 {
  int8 host[G_COUNT];		// -1: in memory
  int8 guest[POOL_END];		// -1: free
  uint8 used[POOL_END];
  uint32 dirty;
 };

 struct Stub { uint32* hole; uint32* back; Pipe pipe; Timing time; Regs regs; uint32 reason; Want want; uint32 around; };
 struct Lit { uint32* at; uint64 v; };
 struct Range { uint32 lo, len; };

 uint32* start;
 uint32* valid;
 const uint32* look;
 uint32 start_pc, stop_pc;
 public:
 Range went[MAX_RANGES];		// PC between the instructions
 unsigned nwent = 0;
 private:
 const unsigned which;
 bool dry = false;
 bool stored;			// This instruction has written: is there something to do before the next one?
 unsigned pins;
 uint8 clock;

 Pipe pipe;
 Timing time;
 Regs regs;
 Stub stubs[MAX_STUBS];
 unsigned nstubs = 0;
 // More ways into a stub
 struct Also { uint32* hole; unsigned stub; };
 Also also[2 * MAX_STUBS];
 unsigned nalso = 0;
 uint32* bad[MAX_INSTRS * 3];
 unsigned nbad = 0;
 int refused_at = -1;		// the stub of this instruction
 bool failed = false;
 Lit lits[2 * MAX_STUBS + MAX_RANGES * 34];
 unsigned nlits = 0;
 Range ranges[MAX_RANGES];

 //
 // Instructions
 //
 void I(uint32 v) { *p++ = v; }
 uint32* Hole(uint32 v) { *p = v; return p++; }
 void Fill(uint32* at, const uint32* to)	// b, b.cond, cbz, cbnz, tbz, tbnz
 {
  const int32 d = to - at;

  if((*at & 0x7C000000) == 0x14000000)
   *at = (*at & 0xFC000000) | (d & 0x3FFFFFF);
  else if((*at & 0x7E000000) == 0x36000000)
  {
   failed |= d < -0x2000 || d > 0x1FFF;
   *at = (*at & ~(0x3FFFU << 5)) | (d & 0x3FFF) << 5;
  }
  else
   *at = (*at & ~(0x7FFFFU << 5)) | (d & 0x7FFFF) << 5;
 }

 void MovImm(int d, uint32 v)
 {
  if(!(v >> 16))
   I(0x52800000 | v << 5 | d);
  else if(!(~v >> 16))
   I(0x12800000 | (~v & 0xFFFF) << 5 | d);
  else
  {
   I(0x52800000 | (v & 0xFFFF) << 5 | d);
   I(0x72A00000 | (v >> 16) << 5 | d);
  }
 }
 void Mov(int d, int m) { if(d != m) I(0x2A0003E0 | m << 16 | d); }
 void Ldr(int t, uint32 ofs, int n = CPUREG) { assert(ofs < 0x4000 && !(ofs & 3)); I(0xB9400000 | (ofs / 4) << 10 | n << 5 | t); }
 void Str(int t, uint32 ofs, int n = CPUREG) { assert(ofs < 0x4000 && !(ofs & 3)); I(0xB9000000 | (ofs / 4) << 10 | n << 5 | t); }
 void Ldrb(int t, uint32 ofs, int n = CPUREG) { assert(ofs < 0x1000); I(0x39400000 | ofs << 10 | n << 5 | t); }
 void Strb(int t, uint32 ofs, int n = CPUREG) { assert(ofs < 0x1000); I(0x39000000 | ofs << 10 | n << 5 | t); }
 void Add(int d, int n, int m, int lsl = 0) { I(0x0B000000 | m << 16 | lsl << 10 | n << 5 | d); }
 void Sub(int d, int n, int m) { I(0x4B000000 | m << 16 | n << 5 | d); }
 void AddImm(int d, int n, int v)
 {
  assert(v > -0x1000 && v < 0x1000);
  if(!v)
   Mov(d, n);
  else if(v < 0)
   I(0x51000000 | (uint32)-v << 10 | n << 5 | d);
  else
   I(0x11000000 | (uint32)v << 10 | n << 5 | d);
 }
 void And(int d, int n, int m) { I(0x0A000000 | m << 16 | n << 5 | d); }
 void Orr(int d, int n, int m, int lsl = 0) { I(0x2A000000 | m << 16 | lsl << 10 | n << 5 | d); }
 void Eor(int d, int n, int m) { I(0x4A000000 | m << 16 | n << 5 | d); }
 void Lsl(int d, int n, int s) { I(0x53000000 | (32 - s) << 16 | (31 - s) << 10 | n << 5 | d); }
 void Lsr(int d, int n, int s) { I(0x53007C00 | s << 16 | n << 5 | d); }
 void Asr(int d, int n, int s) { I(0x13007C00 | s << 16 | n << 5 | d); }
 void Ubfx(int d, int n, int lsb, int w) { I(0x53000000 | lsb << 16 | (lsb + w - 1) << 10 | n << 5 | d); }
 void Sbfx(int d, int n, int lsb, int w) { I(0x13000000 | lsb << 16 | (lsb + w - 1) << 10 | n << 5 | d); }
 void Bfi(int d, int n, int lsb, int w) { I(0x33000000 | ((32 - lsb) & 31) << 16 | (w - 1) << 10 | n << 5 | d); }
 void Extr(int d, int n, int m, int lsb) { I(0x13800000 | m << 16 | lsb << 10 | n << 5 | d); }	// (n:m) >> lsb
 void Cmp(int n, int m) { I(0x6B00001F | m << 16 | n << 5); }
 void CmpImm(int n, uint32 v) { I(0x7100001F | v << 10 | n << 5); }
 void Csel(int d, int n, int m, int cond) { I(0x1A800000 | m << 16 | cond << 12 | n << 5 | d); }
 void Csinc(int d, int n, int m, int cond) { I(0x1A800400 | m << 16 | cond << 12 | n << 5 | d); }
 void Csneg(int d, int n, int m, int cond) { I(0x5A800400 | m << 16 | cond << 12 | n << 5 | d); }
 void Cset(int d, int cond) { Csinc(d, ZR, ZR, cond ^ 1); }

 static bool BitImm(uint32 v, uint32* enc)
 {
  if(!v || !~v)
   return false;

  for(unsigned size = 2; size <= 32; size *= 2)
  {
   const uint32 mask = (size == 32) ? ~0U : ((1U << size) - 1);
   const uint32 e = v & mask;
   bool same = true;

   for(unsigned i = size; i < 32; i += size)
    same &= ((v >> i) & mask) == e;
   if(!same)
    continue;

   const unsigned ones = __builtin_popcount(e);

   if(ones == size || !ones)
    return false;
   for(unsigned r = 0; r < size; r++)
   {
    // ones at the bottom, rotated right by r
    const uint32 base = (1U << ones) - 1;
    const uint32 rot = r ? (((base >> r) | (base << (size - r))) & mask) : base;

    if(rot == e)
    {
     *enc = r << 16 | (((~(size - 1) << 1) & 0x3F) | (ones - 1)) << 10;
     return true;
    }
   }
   return false;
  }
  return false;
 }
 void LogicImm(uint32 op, uint32 op_reg, int d, int n, uint32 v, int tmp)
 {
  uint32 enc;

  if(BitImm(v, &enc))
   I(op | enc | n << 5 | d);
  else
  {
   MovImm(tmp, v);
   I(op_reg | tmp << 16 | n << 5 | d);
  }
 }
 void AndImm(int d, int n, uint32 v, int tmp = T1) { LogicImm(0x12000000, 0x0A000000, d, n, v, tmp); }
 void OrrImm(int d, int n, uint32 v, int tmp = T1) { LogicImm(0x32000000, 0x2A000000, d, n, v, tmp); }
 void EorImm(int d, int n, uint32 v, int tmp = T1) { LogicImm(0x52000000, 0x4A000000, d, n, v, tmp); }
 void TstImm(int n, uint32 v, int tmp = T1) { LogicImm(0x72000000, 0x6A000000, ZR, n, v, tmp); }

 void Literal(int t, uint64 v)
 {
  if(!dry)
  {
   assert(nlits < sizeof(lits) / sizeof(lits[0]));
   lits[nlits++] = { p, v };
  }
  I(0x58000000 | t);
 }
 void LoadPointer(int t, const void* v) { Literal(t, (uint64)(uintptr_t)v); }
 void Literals(void)
 {
  if((uintptr_t)p & 4)
   I(0xD503201F);
  for(unsigned i = 0; i < nlits; i++)
  {
   *lits[i].at |= ((uint32)(p - lits[i].at) & 0x7FFFF) << 5;
   memcpy(p, &lits[i].v, 8);
   p += 2;
  }
  nlits = 0;
 }

 //
 // Registers of the processor, in registers of the host as long as the block lasts
 //
 static uint32 Offset(int g)
 {
  if(g < 16)
   return COFS(R) + g * 4;

  switch(g)
  {
   case G_SR: return COFS(SR);
   case G_GBR: return COFS(GBR);
   case G_MACH: return COFS(MACH);
   case G_MACL: return COFS(MACL);
   case G_VBR: return COFS(VBR);
   default: return COFS(PR);
  }
 }
 void Spill(int g)
 {
  const int h = regs.host[g];

  if(regs.dirty & (1U << g))
   Str(h, Offset(g));
  regs.dirty &= ~(1U << g);
  regs.host[g] = -1;
  regs.guest[h] = -1;
 }
 int Take(int g)
 {
  int best = -1;

  for(int h = POOL; h < POOL_END; h++)
  {
   if(regs.guest[h] < 0)
   {
    best = h;
    break;
   }
   if(!(pins & (1U << h)) && regs.guest[h] != G_TARGET && (best < 0 || (uint8)(clock - regs.used[h]) > (uint8)(clock - regs.used[best])))
    best = h;
  }
  assert(best >= 0);
  if(regs.guest[best] >= 0)
   Spill(regs.guest[best]);
  regs.guest[best] = g;
  regs.host[g] = best;

  return best;
 }
 int Pin(int h) { pins |= 1U << h; regs.used[h] = clock; return h; }
 int Scratch(int g) { return Pin(regs.host[g] >= 0 ? regs.host[g] : Take(g)); }
 int Use(int g)
 {
  int h = regs.host[g];

  if(h < 0)
  {
   h = Take(g);
   Ldr(h, Offset(g));
  }
  return Pin(h);
 }
 int Def(int g)			// all of it is about to be written
 {
  int h = regs.host[g];

  if(h < 0)
   h = Take(g);
  regs.dirty |= 1U << g;
  return Pin(h);
 }
 int Change(int g)
 {
  const int h = Use(g);

  regs.dirty |= 1U << g;
  return h;
 }
 void Flush(void)
 {
  for(int g = 0; g < G_TARGET; g++)
  {
   if(regs.dirty & (1U << g))
    Str(regs.host[g], Offset(g));
  }
  regs.dirty = 0;
 }

 void SetT(int cond) { const int sr = Change(G_SR); Cset(T1, cond); Bfi(sr, T1, 0, 1); }

 //
 // Time
 //
 void Rebase(void)		// TS = the time
 {
  if(time.k)
  {
   AddImm(TS, TS, time.k);
   if(time.known)
    time.m -= time.k;
   time.k = 0;
  }
 }
 void Wait(void)			// for the end of the memory access before this one
 {
  if(time.known)
  {
   if(time.m > time.k)
    time.k = time.m;
  }
  else if(!time.passed)
  {
   Rebase();
   Cmp(TS, MA);
   Csel(TS, TS, MA, GT);
   time.passed = true;
  }
 }
 void Pass(int n) { time.k += n; }
 void Access(void)		// MA_until = max(MA_until, time + 1)
 {
  if(time.known)
   time.m = std::max<int>(time.m, time.k + 1);
  else if(time.passed)
  {
   time.known = true;
   time.m = time.k + 1;
  }
  else
  {
   AddImm(T0, TS, time.k + 1);
   Cmp(MA, T0);
   Csel(MA, MA, T0, GT);
  }
 }
 void Multiply(int busy)		// MA_until = max(MA_until, MM_until, time + 1), MM_until = MA_until + busy
 {
  Access();
  Ldr(T0, COFS(MM_until));
  if(time.known)
   AddImm(MA, TS, time.m);
  Cmp(MA, T0);
  Csel(MA, MA, T0, GT);
  AddImm(T0, MA, busy);
  Str(T0, COFS(MM_until));
  time.known = time.passed = false;
 }
 void SettleTime(void)		// into the registers TS and MA
 {
  if(time.known)
   AddImm(MA, TS, time.m);
  AddImm(TS, TS, time.k);
  time.known = false;
  time.passed = false;
  time.k = 0;
 }

 //
 // The pipeline, as DoIDIF() and FetchIF() move it
 //
 static uint16 Word(uint32 a) { return *(const uint16*)(SH7095_FastMap[a >> SH7095_EXT_MAP_GRAN_BITS] + a); }

 // Whether the instruction words from here may be part of the block.
 bool CanNote(uint32 a)
 {
  if((int32)a < 0)
   return false;
  for(unsigned i = 0; i < nranges; i++)
  {
   if(a - ranges[i].lo < ranges[i].len)
    return true;
   if(a == ranges[i].lo + ranges[i].len && (a & 0xFFFF))
    return true;
  }
  return nranges < MAX_RANGES;
 }
 uint16 Note(uint32 a)
 {
  for(unsigned i = 0; i < nranges; i++)
  {
   if(a - ranges[i].lo < ranges[i].len)
    return Word(a);
  }
  for(unsigned i = 0; i < nranges; i++)
  {
   if(a == ranges[i].lo + ranges[i].len && (a & 0xFFFF))
   {
    ranges[i].len += 2;
    return Word(a);
   }
  }
  ranges[nranges++] = { a, 2 };
  return Word(a);
 }
 void Fetch(uint32 a, bool wait)
 {
  if(wait || !(a & 2))
   Wait();
  Pass(1);
  pipe.iff = Note(a);
 }
 void Advance(void)		// DoIDIF() for an instruction that is followed by the next one
 {
  if(pipe.open)
  {
   if(!pipe.dynamic)
   {
    if(!(pipe.pc & 2))
     Wait();
   }
   else if(!time.known && !time.passed)	// A multiplication has set MA_until: only now does the address matter.
   {
    Rebase();
    Cmp(TS, MA);
    Csel(T0, TS, MA, GT);
    TstImm(regs.host[G_TARGET], 2);
    Csel(TS, T0, TS, NE);
   }
   else
    assert(!time.known || time.m <= time.k);
   Pass(1);
   return;
  }
  pipe.id = pipe.iff;
  pipe.op = InstrDecodeTab[pipe.id];
  Fetch(pipe.pc, false);
 }

 //
 // Leaving
 //
 void AddStub(uint32* hole, uint32 reason, const Pipe& at, const Timing& t, uint32* back = nullptr)
 {
  if(!dry)
  {
   assert(nstubs < MAX_STUBS);
   Stub& s = stubs[nstubs++];
   s.hole = hole;
   s.back = back;
   s.pipe = at;
   s.time = t;
   s.regs = regs;
   s.reason = reason;
   s.want = want;
   s.around = 0;
  }
 }
 uint32 Whose(void) const { return which ? F_WHICH : 0; }
 void Leave(uint32 flags, uint32 pc)
 {
  MovImm(T1, pc);
  MovImm(T3, flags | F_MEMIF | F_MEMID | Whose());	// Another block may have come here directly.
  Jump(CommonExit);
 }
 void Jump(const uint32* to) { uint32* const h = Hole(0x14000000); Fill(h, to); }
 void Stubs(void)
 {
  Cold();
  for(unsigned i = 0; i < nstubs; i++)
  {
   const Stub& s = stubs[i];

   Fill(s.hole, p);
   for(unsigned n = 0; n < nalso; n++)
   {
    if(also[n].stub == i)
     Fill(also[n].hole, p);
   }
   if(s.back && kept && !s.pipe.open && !s.pipe.linked && !s.around && s.reason != R_ACCESS)
   {
    if(s.reason != R_TIME && s.time.k)
     AddImm(T1, TS, s.time.k);
    Stop(s.pipe, s.time, s.regs.host, (s.reason == R_TIME ? OutOfTime : Interrupt)[which][s.time.k != 0], s.back);
    continue;
   }
   if(s.back && kept && s.around && s.reason == R_OP && which)
   {
    // The slave waits in front of the whole instruction, with the registers as they were there.
    const int8* const host = Arounds[s.around].start_host;

    for(int g = 0; g < G_TARGET; g++)
    {
     if((s.regs.dirty & (1U << g)) && host[g] != s.regs.host[g])
      Str(s.regs.host[g], Offset(g));
    }
    for(int g = 0; g < G_TARGET; g++)
    {
     if(host[g] >= 0 && host[g] != s.regs.host[g])
      Ldr(host[g], Offset(g));
    }
    if(s.time.k)
     AddImm(T1, TS, s.time.k);
    Stop(s.pipe, s.time, host, Interrupt[1][s.time.k != 0], s.back);
    continue;
   }
   if(s.reason == R_TIME && !which)
   {
    // The time in w7
    if(!s.time.k)
     Mov(T1, TS);
    Call(NextMaster);
    uint32* const go = Hole(0x35000000 | T1);
    Fill(go, s.back);
   }

   assert(NumLates < MAX_LATES && block);
   Late& l = Lates[NumLates++];
   l.site = p - Code;
   l.back = s.back ? s.back - Code : 0;
   l.hole = (s.back && s.reason == R_TIME) ? s.hole - Code : 0;
   l.block = block - Blocks;
   l.around = s.around;
   l.dirty = s.regs.dirty;
   l.pipe = s.pipe;
   l.want = s.want;
   l.k = s.time.k;
   l.m = s.time.m;
   l.known = s.time.known;
   l.passed = s.time.passed;
   l.reason = s.reason;
   memcpy(l.host, s.regs.host, sizeof(l.host));
   Call(LateEntry);
  }
  nstubs = nalso = 0;
  Hot();
 }


 // The call that interrupts the block here, and goes on at "back". Behind them is the number of the record: see PauseAt().
 void Stop(const Pipe& at, const Timing& t0, const int8* host, const uint32* to, const uint32* back)
 {
  assert(NumPauses < MAX_PAUSES && !((uint32)at.op >> 7));
  Pause& t = Pauses[NumPauses];

  Call(to);
  Jump(back);
  I(NumPauses++);
  t.seen = seen - Code;
  t.block = block - Blocks;
  t.pc = at.pc;
  t.id = at.id | at.op << 24;
  t.iff = at.iff;
  t.k = t0.k;
  t.m = t0.m;
  t.how = t0.known ? HOW_KNOWN : t0.passed ? HOW_PASSED : 0;
  static_assert(POOL_END - POOL == 8 && COFS(JitDummy) - COFS(R) == 31 * 4, "31 words are copied");
  memset(t.guest, 31, sizeof(t.guest));
  for(int g = 0; g < G_TARGET; g++)
  {
   if(host[g] >= 0)
    t.guest[host[g] - POOL] = (Offset(g) - COFS(R)) / 4;
  }
 }

 public:

 // Whoever comes to the call of such a way out. All registers but x30 are as the block has left them.
 void MakeEntry(void)
 {
  I(0xA9B607E0);						// stp x0,x1,[sp,#-160]!
  for(unsigned i = 1; i < 9; i++)
   I(0xA9000000 | (i * 2) << 15 | (i * 2 + 1) << 10 | 31 << 5 | (i * 2));	// stp x2i,x2i+1,[sp,#16i]
  I(0xAA0003E0 | 30 << 16 | T0 - 1);				// mov x0,x30
  Ldrx(T3, offsetof(decltype(Shared), late));
  CallHost();
  I(0xAA0003E0 | 0 << 16 | 30);					// mov x30,x0
  for(unsigned i = 1; i < 9; i++)
   I(0xA9400000 | (i * 2) << 15 | (i * 2 + 1) << 10 | 31 << 5 | (i * 2));
  I(0xA8CA07E0);						// ldp x0,x1,[sp],#160
  I(0xD61F0000 | 30 << 5);					// br x30
 }

 // The rest of it. simple: there is no room left, and it must do without anything that lasts.
 // Returns where the call goes to from now on.
 uint32* Tail(const Late& l, bool simple)
 {
  Stub s;

  in_tail = true;
  start = p;
  block = &Blocks[l.block];
  start_pc = block->start_pc;
  seen = block->seen;
  entry = seen + 1;
  look = block->look;
  kept = block->kept;
  clock = 0;
  pins = 0;
  stored = false;

  s.hole = nullptr;
  s.back = (l.back && !simple) ? Code + l.back : nullptr;
  s.pipe = l.pipe;
  s.want = l.want;
  s.time.k = l.k;
  s.time.m = l.m;
  s.time.known = l.known;
  s.time.passed = l.passed;
  s.reason = l.reason;
  s.regs.dirty = l.dirty;
  memcpy(s.regs.host, l.host, sizeof(l.host));
  memset(s.regs.guest, -1, sizeof(s.regs.guest));
  memset(s.regs.used, 0, sizeof(s.regs.used));
  for(int g = 0; g < G_COUNT; g++)
  {
   if(l.host[g] >= 0)
    s.regs.guest[l.host[g]] = g;
  }

  time = s.time;
  regs = s.regs;
  pipe = s.pipe;
  if(s.reason == R_ACCESS && !simple)
  {
   Slow(s.want, l.around ? &Arounds[l.around] : nullptr);
   Stubs();
   Literals();
   return start;
  }
  if(s.reason == R_ACCESS)
   s.reason = R_OP;

  if(l.hole && s.back && p - (Code + l.hole) < (int)(SEG_WORDS - TAIL_WORDS))
  {
   direct = Code + l.hole;
   if(!which)
   {
    if(!s.time.k)
     Mov(T1, TS);
    Call(NextMaster);
    uint32* const go = Hole(0x35000000 | T1);
    Fill(go, s.back);
   }
  }
  uint32* const at = p;
  const uint32 flags = s.reason | (s.pipe.linked ? F_MEMIF | F_MEMID : s.pipe.open ? F_MEMIF : 0) | Whose();

  Flush();
  SettleTime();
  if(s.pipe.dynamic)
   AddImm(T1, regs.host[G_TARGET], s.pipe.pc);

  if(s.back)
  {
   I(0x10000061);						// adr x1,.+12
   Jump(RecTurns[which][s.pipe.dynamic]);
   Rec* const rec = (Rec*)p;
   p += sizeof(Rec) / 4;
   rec->start_pc = start_pc;
   rec->pc = s.pipe.pc;
   rec->flags = flags;
   rec->id = s.pipe.id | s.pipe.op << 24;
   rec->iff = s.pipe.iff;
   rec->seen = (const uint8*)seen - (const uint8*)&rec->pc;
   rec->wait = s.time.known ? s.time.m - s.time.k : s.time.passed ? WAIT_PAST : WAIT_ANY;
   rec->unused = 0;
   if(s.reason == R_OP)
    memcpy(s.regs.host, Arounds[l.around].start_host, sizeof(s.regs.host));
   Resume(s);
  }
  else
  {
   if(!s.pipe.dynamic)
    MovImm(T1, s.pipe.pc);
   if(!s.pipe.linked)
    Literal(T2, (uint32)(s.pipe.id | s.pipe.op << 24) | (s.pipe.open ? 0 : (uint64)s.pipe.iff << 32));
   MovImm(T3, flags);
   I(0xD2800001);						// mov x1,#0
   Jump((s.reason != R_OP || which) ? Turns[which] : CommonExit);
  }
  Literals();

  return at;
 }
 uint32* direct = nullptr;	// This branch can go to the start of it.

 private:

 // The registers and the time as the code expects them there
 void Load(const int8* host, int k)
 {
  AddImm(TS, TS, -k);
  for(int g = 0; g < G_TARGET; g++)
  {
   if(host[g] >= 0)
    Ldr(host[g], Offset(g));
  }
 }

 // What ResumeRec() leaves to do
 void Resume(const Stub& s)
 {
  if(s.pipe.open)	// The word after the delay slot is taken from memory later.
  {
   Ldrx(T2, offsetof(decltype(Shared), map));
   Ldr(T3, COFS(PC));
   AddImm(T3, T3, -2);
   FetchWord(T2, T3, T2, T1);
   Ldr(T1, COFS(Pipe_IF));
   Cmp(T1, T2);
   uint32* const same = Hole(0x54000000 | EQ);
   MovImm(T0, 1);						// It comes from outside, whatever was in there.
   Jump(block->middle);
   Fill(same, p);
  }
  Load(s.regs.host, s.time.k);
  if(s.pipe.dynamic)
  {
   Ldr(T1, COFS(PC));
   AddImm(s.regs.host[G_TARGET], T1, -(int)s.pipe.pc);
  }
  Jump(s.back);
 }

 // The instruction again, with a call. The block is over after it.
 void Slow(const Want w, const Around* const around)
 {
  want.kind = NO_ACCESS;
  before = pipe;
  before_time = time;
  refused_at = -1;
  clock++;
  pins = 0;

  if(which)
  {
   Ldrb(T0, COFS(AheadOn));
   Refuse(Hole(0x35000000 | T0));				// cbnz
   if(around)		// The whole instruction again, when it is its turn.
   {
    stubs[nstubs - 1].back = Code + around->start;
    stubs[nstubs - 1].around = around - Arounds;
   }
  }

  if(w.kind == ACCESS_STEP)
  {
   if(!which)
    TellTime();
   SettleTime();
   Flush();
   MovImm(T1, pipe.pc);
   Str(T1, COFS(PC));
   Literal(T2, (uint32)(pipe.id | pipe.op << 24) | (uint64)pipe.iff << 32);
   StrX(T2, COFS(Pipe_ID));
   time.known = true;		// The time comes from there as well.
   time.m = 0;
   Advance();
   time.k = time.m = 0;
   time.known = time.passed = false;
  }
  else if(w.kind == ACCESS_SR)
   Mov(T1, Use(w.base));
  else if(w.base < 0)
   MovImm(T1, w.disp);
  else if(w.index >= 0)
   Add(T1, Use(w.base), Use(w.index));
  else
   AddImm(T1, Use(w.base), (int)w.disp);
  if(w.kind & ACCESS_WRITE)
   Mov(T2, Use(w.reg));
  if(w.step)
   AddImm(Change(w.base), Use(w.base), w.step);

  if(w.kind != ACCESS_STEP)
  {
   if(!which)
    TellTime();
   if(!w.late)
    Advance();
   SettleTime();
  }
  if(pipe.dynamic)
   Str(regs.host[G_TARGET], COFS(JitTarget));
  Flush();
  memset(regs.host, -1, sizeof(regs.host));
  memset(regs.guest, -1, sizeof(regs.guest));
  pins = 0;
  Call(Accesses[which][w.kind]);
  if(pipe.dynamic)
   Ldr(Scratch(G_TARGET), COFS(JitTarget));
  if(w.kind < ACCESS_WRITE)
   Str(T2, Offset(w.reg));
  if(w.late)
  {
   Pass(w.more);
   Advance();
  }

  pipe.pc += 2;
  pipe.linked = pipe.open;
  uint32* const next = Hole(0x34000000 | T1);			// cbz w7
  if(!around || !kept)
   AddStub(next, R_NEXT, pipe, time);
  const Timing t0 = time;
  for(unsigned last = kept ? 2 : 1, i = 0; around && i < last; i++)
  {
   // i = 1: somebody else is next, or the slave goes ahead.
   uint32* no[3];
   unsigned n = 0;

   if(i)
   {
    Cold();
    Fill(next, p);
    time = t0;
   }
   SettleTime();
   no[n++] = Seen();
   if(i)
   {
    Ldr(T1, COFS(CacheReadEnd));
    no[n++] = Hole(0x34000000 | T1);
   }
   if(around->known || around->passed)
   {
    Sub(T1, MA, TS);
    const int d = around->known ? around->m - around->k : 0;

    if(d < 0)
     I(0x3100001F | (uint32)-d << 10 | T1 << 5);		// cmn
    else
     CmpImm(T1, d);
    no[n++] = Hole(0x54000000 | (around->known ? NE : GT));
   }
   Load(around->after_host, around->k);
   if(i)
   {
    Timing t = time;

    t.k = around->k;
    t.m = around->m;
    t.known = around->known;
    t.passed = around->passed;
    if(t.k)
     AddImm(T1, TS, t.k);
    Stop(pipe, t, around->after_host, (which ? OutOfTime : Interrupt)[which][t.k != 0], Code + around->after);
   }
   else
    Jump(Code + around->after);
   if(i)
   {
    Hot();
    for(unsigned f = 0; f < n; f++)
     AddStub(no[f], R_NEXT, pipe, time);
   }
   else
   {
    for(unsigned f = 0; f < n; f++)
     Fill(no[f], p);
   }
  }
  if(pipe.dynamic)
   LinkTarget();
  else
   Link(pipe.pc);
 }
 void Call(const uint32* to)
 {
  uint32* const h = Hole(0x94000000);				// bl
  *h |= (uint32)(to - h) & 0x3FFFFFF;
 }
 void TellTime(void)		// StepSync()
 {
  const uint32 ofs = sizeof(SH7095) + COFS(IdleSyncTS);	// of the other one

  AddImm(T0, TS, time.k);
  I(0x91400000 | (ofs >> 12) << 10 | CPUREG << 5 | T3);
  Str(T0, ofs & 0xFFF, T3);
 }

 // To the block whose first instruction is at this address, with the pipeline filled from memory.
 void Link(uint32 pc)
 {
  Flush();
  SettleTime();
  if(pc == start_pc)
  {
   Jump(entry);
   return;
  }
  uint32* const site = p;
  uint32* const h = Hole(0x14000000);				// b to the block once it exists
  Cold();
  Fill(h, p);
  I(0x10000001 | ((uint32)(site - p) & 0x7FFFF) << 5);		// adr x1,site
  MovImm(T1, pc);
  MovImm(T3, R_LINK | F_MEMIF | F_MEMID | Whose());
  Jump(CommonExit);
  Hot();
 }
 void LinkTarget(void)
 {
  const int t = regs.host[G_TARGET];

  Flush();
  SettleTime();
  AddImm(T1, t, 4);
  I(0x4A400000 | T1 << 16 | SLOT_FOLD << 10 | T1 << 5 | T2);	// eor w8,w7,w7,lsr #SLOT_FOLD
  Ubfx(T2, T2, 1, SLOT_BITS);
  Ldrx(T3, offsetof(decltype(Shared), slots) + which * 8);
  I(0x8B001400 | T2 << 16 | T3 << 5 | T3);			// add x9,x9,x8,lsl #5
  Ldr(T2, 0, T3);
  Cmp(T2, T1);
  uint32* const other = Hole(0x54000000 | NE);
  I(0xF9400000 | (offsetof(Slot, code) / 8) << 10 | T3 << 5 | T3);	// ldr x9,[x9,#code]
  uint32* const none = Hole(0xB4000000 | T3);			// cbz x9
  I(0xD61F0000 | T3 << 5);					// br x9
  Cold();
  Fill(other, p);
  Fill(none, p);
  I(0xD2800001);						// mov x1,#0
  MovImm(T3, R_LINK | F_MEMIF | F_MEMID | Whose());
  Jump(CommonExit);
  Hot();
 }

 //
 // The instructions one after another
 //
 void Begin(const Pipe& first)
 {
  pipe = first;
  pipe.open = pipe.dynamic = pipe.linked = false;
  time.k = time.m = 0;
  time.known = time.passed = false;
  memset(regs.host, -1, sizeof(regs.host));
  memset(regs.guest, -1, sizeof(regs.guest));
  memset(regs.used, 0, sizeof(regs.used));
  regs.dirty = 0;
  stored = false;
  clock = 0;
  pins = 0;
 }

 // The bus is late enough for something else to be due: StepNext() has to look. The write has left the answer in the flags or w8.
 void AfterStore(void)
 {
  if(!which)
   AddStub(stored_flag ? Hole(0x35000000 | T2) : Hole(0x54000000 | GE), R_NEXT, pipe, time, pipe.linked ? nullptr : p);
  stored = false;
 }
 bool stored_flag;

 void Check(void)		// Is there time for this instruction?
 {
  int now = TS;

  if(time.k)
   AddImm(now = T1, TS, time.k);
  Cmp(now, UNTIL);
  uint32* const h = Hole(0x54000000 | GT);
  AddStub(h, R_TIME, pipe, time, p);
 }

 static bool Supported(const Pipe& at) { return Supported(at.op); }

 // Does a block begin here already? Then there is no need for the same code a second time.
 static bool IsHead(unsigned w, uint32 pc)
 {
  const Slot* const h = SlotOf(w, pc);

  return h->pc == pc && h->code;
 }

 // Does this instruction only change registers, in a time that is known already?
 bool Plain(void) const
 {
  if(!(pipe.pc & 2) && !time.known && !time.passed)
   return false;
  switch(pipe.op)
  {
   #define BEGIN_OP(x) OP_##x
   BEGIN_OP(MOV_IMM_REG) BEGIN_OP(MOV_REG_REG) BEGIN_OP(NOP) BEGIN_OP(MOVA_PCREL_REG0) BEGIN_OP(MOVT_REG) BEGIN_OP(SWAP_B_REG_REG) BEGIN_OP(SWAP_W_REG_REG) BEGIN_OP(XTRCT_REG_REG) BEGIN_OP(ADD_REG_REG) BEGIN_OP(ADD_IMM_REG) BEGIN_OP(ADDC_REG_REG) BEGIN_OP(ADDV_REG_REG)
   BEGIN_OP(SUB_REG_REG) BEGIN_OP(SUBC_REG_REG) BEGIN_OP(SUBV_REG_REG) BEGIN_OP(NEG_REG_REG) BEGIN_OP(NEGC_REG_REG) BEGIN_OP(CMP_EQ_IMM_REG0) BEGIN_OP(CMP_EQ_REG_REG) BEGIN_OP(CMP_HS_REG_REG) BEGIN_OP(CMP_GE_REG_REG) BEGIN_OP(CMP_HI_REG_REG) BEGIN_OP(CMP_GT_REG_REG)
   BEGIN_OP(CMP_PZ_REG) BEGIN_OP(CMP_PL_REG) BEGIN_OP(CMP_STR_REG_REG) BEGIN_OP(DIV0S_REG_REG) BEGIN_OP(DIV0U) BEGIN_OP(DIV1_REG_REG) BEGIN_OP(DT) BEGIN_OP(EXTS_B_REG_REG) BEGIN_OP(EXTS_W_REG_REG) BEGIN_OP(EXTU_B_REG_REG) BEGIN_OP(EXTU_W_REG_REG) BEGIN_OP(AND_REG_REG)
   BEGIN_OP(OR_REG_REG) BEGIN_OP(XOR_REG_REG) BEGIN_OP(NOT_REG_REG) BEGIN_OP(AND_IMM_REG0) BEGIN_OP(OR_IMM_REG0) BEGIN_OP(XOR_IMM_REG0) BEGIN_OP(TST_REG_REG) BEGIN_OP(TST_IMM_REG0) BEGIN_OP(ROTL_REG) BEGIN_OP(ROTR_REG) BEGIN_OP(ROTCL_REG) BEGIN_OP(ROTCR_REG) BEGIN_OP(SHAR_REG)
   BEGIN_OP(SHLR_REG) BEGIN_OP(SHLL_REG) BEGIN_OP(SHLL2_REG) BEGIN_OP(SHLR2_REG) BEGIN_OP(SHLL8_REG) BEGIN_OP(SHLR8_REG) BEGIN_OP(SHLL16_REG) BEGIN_OP(SHLR16_REG) BEGIN_OP(CLRT) BEGIN_OP(SETT) BEGIN_OP(CLRMAC)
	return true;
   #undef BEGIN_OP
  }
  return false;
 }

 //
 // One look at the time is enough for such instructions and the one that comes after them. If there is not enough of it for all,
 // it goes on in a copy that looks before each of them, and stops where it has to.
 //
 struct Run { uint32 *hole, *join; Pipe pipe; Timing time; Regs regs; uint8 clock; unsigned n; Timing end_time; Regs end_regs; };
 Run runs[MAX_INSTRS];
 unsigned nruns = 0;

 unsigned PlainRun(const unsigned n, int* const k)
 {
  const Pipe p0 = pipe;
  const Timing t0 = time;
  const unsigned nr = nranges;
  Range r0[MAX_RANGES];
  unsigned m = 0;

  memcpy(r0, ranges, sizeof(r0));
  while(n + m < MAX_INSTRS && Supported(pipe) && CanNote(pipe.pc) && Plain() && (!(n + m) || (pipe.pc != stop_pc && !IsHead(which, pipe.pc))))
  {
   Advance();
   pipe.pc += 2;
   m++;
  }
  *k = time.k;
  pipe = p0;
  time = t0;
  nranges = nr;
  memcpy(ranges, r0, sizeof(r0));
  return m;
 }
 void RunCopies(void)
 {
  Cold();
  for(unsigned i = 0; i < nruns; i++)
  {
   Run& u = runs[i];

   Fill(u.hole, p);
   pipe = u.pipe;
   time = u.time;
   regs = u.regs;
   clock = u.clock;
   for(unsigned j = 0; j < u.n; j++)
   {
    Check();
    Instr();
   }
   Check();
   assert(!memcmp(&regs, &u.end_regs, sizeof(regs)) && time.k == u.end_time.k && time.known == u.end_time.known && time.passed == u.end_time.passed);
   Jump(u.join);
  }
  nruns = 0;
  Hot();
 }

 void Trace(void)
 {
  unsigned rest = 0;		// So many instructions need not look at the time.

  for(unsigned n = 0; ; n++)
  {
   if(rest)
   {
    if(!--rest && !dry)
    {
     Run& u = runs[nruns++];

     u.join = p;
     u.end_time = time;
     u.end_regs = regs;
    }
   }
   else
   {
    int k;

    rest = PlainRun(n, &k);
    if(!rest)
     Check();
    else
    {
     Run& u = runs[nruns];

     AddImm(T1, TS, k);
     Cmp(T1, UNTIL);
     u.hole = Hole(0x54000000 | GT);
     u.pipe = pipe;
     u.time = time;
     u.regs = regs;
     u.clock = clock;
     u.n = rest;
    }
   }

   if(n == MAX_INSTRS || !Supported(pipe) || !CanNote(pipe.pc))
   {
    if(!n || !Supported(pipe) || (pipe.op & 0x80))
     AddStub(Hole(0x14000000), R_OP, pipe, time);
    else
     Link(pipe.pc);
    return;
   }
   if(n && (pipe.pc == stop_pc || IsHead(which, pipe.pc)))
   {
    Link(pipe.pc);
    return;
   }
   if(dry)
   {
    count++;
    if(nwent && went[nwent - 1].lo + went[nwent - 1].len == pipe.pc)
     went[nwent - 1].len += 2;
    else if(nwent < MAX_RANGES)
     went[nwent++] = { pipe.pc, 2 };
   }
   uint32* const start_p = p;
   const Regs start_regs = regs;
   const unsigned first = nstubs;

   if(!Instr())
    return;
   if(stored)
    AfterStore();

   uint32 around = 0;
   for(unsigned i = first; i < nstubs; i++)
   {
    if(stubs[i].reason != R_ACCESS || stubs[i].pipe.open)	// The one in a delay slot goes on somewhere else.
     continue;
    if(!around)
    {
     Around& a = Arounds[around = NumArounds++];

     a.start = start_p - Code;
     a.after = p - Code;
     a.k = time.k;
     a.m = time.m;
     a.known = time.known;
     a.passed = time.passed;
     memcpy(a.start_host, start_regs.host, sizeof(a.start_host));
     memcpy(a.after_host, regs.host, sizeof(a.after_host));
    }
    stubs[i].around = around;
   }
  }
 }

 // One stub for all refusals of an instruction: with the registers that hold the same in all these places.
 void Refuse(uint32* hole)
 {
  if(!dry && refused_at >= 0 && Meet(stubs[refused_at].regs))
  {
   assert(nalso < sizeof(also) / sizeof(also[0]));
   also[nalso++] = { hole, (unsigned)refused_at };
   return;
  }
  AddStub(hole, want.kind == NO_ACCESS ? (uint32)R_OP : (uint32)R_ACCESS, before, before_time);
  if(!dry)
   refused_at = nstubs - 1;
 }
 bool Meet(Regs& r)
 {
  if(r.dirty != regs.dirty)
   return false;
  for(int g = 0; g < G_COUNT; g++)
  {
   if(r.host[g] != regs.host[g] && ((r.dirty & (1U << g)) || g == G_TARGET))
    return false;
  }
  for(int g = 0; g < G_COUNT; g++)
  {
   if(r.host[g] >= 0 && r.host[g] != regs.host[g])
   {
    r.guest[r.host[g]] = -1;
    r.host[g] = -1;
   }
  }
  return true;
 }
 enum : uint8 { NO_ACCESS = 0xFF };
 enum : uint32 { R_ACCESS = 0xE };		// Not a way out: the slow way.
 Want want;
 Pipe before;		// this instruction
 Timing before_time;


 void Ldrx(int t, uint32 ofs) { I(0xF9400000 | (ofs / 8) << 10 | LRU << 5 | t); }	// of Shared
 void PairX(int a, int b, int n, uint32 ofs) { I(0xA9400000 | (ofs / 8) << 15 | b << 10 | n << 5 | a); }
 void Pair(int a, int b, int n, uint32 ofs) { I(0x29400000 | (ofs / 4) << 15 | b << 10 | n << 5 | a); }

 static uint32 DataOffset(void) { return offsetof(SH7095, Cache[0].Data) - offsetof(SH7095, Cache); }

 // dst: a register of the processor. post: the one that is moved on by the size, or -1.
 void Load(int dst, int base, int index, uint32 disp, unsigned size, int post = -1)
 {
  want = { (uint8)__builtin_ctz(size), (int8)base, (int8)index, (int8)dst, (int8)(post >= 0 ? size : 0), false, 0, disp };

  if(index >= 0)
   Add(T1, Use(base), Use(index));
  else
   AddImm(T1, Use(base), disp);
  Read(dst, size, post);
 }
 void Read(int dst, unsigned size, int post)
 {
  Call(Loads[which][want.kind]);
  Refuse(Hole(0x54000000 | NE));
  if(post >= 0)
   AddImm(Change(post), Use(post), size);
  Mov(Def(dst), T2);
  Advance();
  Access();
 }
 void LoadConst(int dst, uint32 a, unsigned size)
 {
  want = { (uint8)__builtin_ctz(size), -1, -1, (int8)dst, 0, false, 0, a };
  if((a >> 29) || (a & (size - 1)))
  {
   Refuse(Hole(0x14000000));
   refused = true;
   return;
  }

  MovImm(T1, a);
  Read(dst, size, -1);
 }
 bool refused;

 // Is this one word that the processor has fetched already, or that the block was made from?
 void NotCode(uint32 lo, uint32 len)	// w9: the address in the RAM
 {
  if((lo & 0x1FFFFFFF) < 0x06000000)
   return;
  MovImm(T0, (lo & 0xFFFFF) - 3);
  Sub(T0, T3, T0);
  CmpImm(T0, len + 3);
  Refuse(Hole(0x54000000 | LO));
 }

 // late: the write comes before the next instruction word is fetched, and "more" cycles pass in between.
 void Write(int src, int base, int index, uint32 disp, unsigned lg, bool predec = false, bool late = false, int more = 0)
 {
  const uint32 size = 1U << lg;

  want = { (uint8)(ACCESS_WRITE + lg), (int8)base, (int8)index, (int8)src, (int8)(predec ? -(int)size : 0), late, (uint8)more, predec ? -size : disp };

  const int b = Use(base), v = Use(src);

  if(index >= 0)
   Add(T1, b, Use(index));
  else
   AddImm(T1, b, predec ? -(int)size : (int)disp);

  Call(Probes[lg]);
  Refuse(Hole(0x54000000 | NE));
  if(pipe.dynamic)
  {
   Eor(T0, T1, regs.host[G_TARGET]);
   TstImm(T0, 0xFFFFC, T2);
   Refuse(Hole(0x54000000 | EQ));
  }
  else if(pipe.open)
   NotCode(pipe.pc - 2, 2);

  if(!which)
   TellTime();
  if(!late)
   Advance();
  SettleTime();
  Mov(T2, v);
  Call(Stores[lg]);
  if(predec)
   AddImm(Change(base), b, -(int)size);
  stored = true;
  stored_flag = late;
  if(late)
  {
   if(!which)
    Cset(T2, GE);
   Pass(more);
   Advance();
  }
 }

 void MultiplyAdd(unsigned size, unsigned n, unsigned m)
 {
  // Both have to be there before anything changes. Otherwise, and with saturation, it is left to the interpreter.
  if(!pipe.open)
   want = { ACCESS_STEP, -1, -1, -1, 0, false, 0, 0 };
  TstImm(Use(G_SR), 2);
  Refuse(Hole(0x54000000 | NE));
  pins = 0;

  const int rm = Use(m), rn = Use(n);

  Mov(T1, rm);
  AddImm(T2, rn, (n == m) ? size : 0);
  Call(LoadPairs[which][__builtin_ctz(size)]);
  Refuse(Hole(0x54000000 | NE));
  AddImm(Change(m), rm, size);
  AddImm(Change(n), rn, size);

  // MAC += w7 * w8
  const int hi = Change(G_MACH), lo = Change(G_MACL);
  I(0x2A0003E0 | lo << 16 | T3);				// mov w9,lo
  I(0xAA008000 | hi << 16 | T3 << 5 | T3);			// orr x9,x9,hi,lsl #32
  I(0x9B200000 | T2 << 16 | T3 << 10 | T1 << 5 | T3);		// smaddl x9,w7,w8,x9
  Mov(lo, T3);
  I(0xD360FC00 | T3 << 5 | hi);					// lsr hi,x9,#32
  Advance();
  Access();
  Pass(1);
 }

 void DelaySlot(uint32 target, bool dynamic)
 {
  pipe.op |= 0x80;
  pipe.open = true;
  pipe.dynamic = dynamic;
  pipe.pc = target + 2;
  Check();
  if(!Supported(pipe))
  {
   AddStub(Hole(0x14000000), R_OP, pipe, time);
   return;
  }
  Instr();
  if(refused)
   return;
  if(stored)
  {
   pipe.pc = target + 4;
   pipe.linked = true;
   AfterStore();
  }
  if(dynamic)
   LinkTarget();
  else
   Link(target + 4);
 }
 void Jump2(uint32 target, bool dynamic)		// UCDelayBranch()
 {
  pipe.id = pipe.iff;
  pipe.op = InstrDecodeTab[pipe.id];
  Pass(1);
  Wait();
  Pass(1);
  DelaySlot(target, dynamic);
 }
 int Target(int from, uint32 add)
 {
  const int s = Use(from), t = Pin(Take(G_TARGET));

  if(add)
  {
   MovImm(T1, add);
   Add(t, s, T1);
  }
  else
   Mov(t, s);
  TstImm(t, 0x80000001);
  Refuse(Hole(0x54000000 | NE));
  return t;
 }

 void Branch(bool on, bool delayed)
 {
  const uint32 disp = (uint32)(int8)pipe.id << 1;

  Advance();

  const uint32 target = pipe.pc + disp;
  uint32* const h = Hole((on ? 0x36000000 : 0x37000000) | Use(G_SR));	// tbz, tbnz sr,#0
  const Pipe p0 = pipe;
  const Timing t0 = time;
  const Regs r0 = regs;

  if(!(target & 2))
   Wait();
  Pass(1);
  if(delayed)
   DelaySlot(target, false);
  else
  {
   if(target & 2)
    Wait();
   Pass(1);
   Link(target + 4);
  }
  Fill(h, p);
  pipe = p0;
  time = t0;
  regs = r0;
  refused = false;
 }

 bool Instr(void)		// false: the block ends here
 {
  const uint32 instr = pipe.id;
  const unsigned n = (instr >> 8) & 0xF, m = (instr >> 4) & 0xF;

  before = pipe;
  before_time = time;
  refused_at = -1;
  refused = false;
  want.kind = NO_ACCESS;
  clock++;
  pins = 0;
  for(int g = G_TMP0; g < G_COUNT; g++)
  {
   if(regs.host[g] >= 0)
   {
    regs.guest[regs.host[g]] = -1;
    regs.host[g] = -1;
   }
  }

  #define BEGIN_OP(x) OP_##x {
  #define END_OP } break;
  #define SIMPLE Advance();
  switch(pipe.op)
  {
   BEGIN_OP(MOV_IMM_REG) SIMPLE MovImm(Def(n), (uint32)(int8)instr); END_OP
   BEGIN_OP(MOV_REG_REG) SIMPLE const int s = Use(m); Mov(Def(n), s); END_OP
   BEGIN_OP(NOP) SIMPLE END_OP

   BEGIN_OP(MOV_W_PCREL_REG) if(pipe.dynamic) goto Refused; LoadConst(n, pipe.pc + ((instr & 0xFF) << 1), 2); END_OP
   BEGIN_OP(MOV_L_PCREL_REG) if(pipe.dynamic) goto Refused; LoadConst(n, (pipe.pc &~ 3) + ((instr & 0xFF) << 2), 4); END_OP
   BEGIN_OP(MOVA_PCREL_REG0) if(pipe.dynamic) goto Refused; const uint32 a = (pipe.pc &~ 3) + ((instr & 0xFF) << 2); SIMPLE MovImm(Def(0), a); END_OP
   BEGIN_OP(MOV_B_REGINDIR_REG) Load(n, m, -1, 0, 1); END_OP
   BEGIN_OP(MOV_W_REGINDIR_REG) Load(n, m, -1, 0, 2); END_OP
   BEGIN_OP(MOV_L_REGINDIR_REG) Load(n, m, -1, 0, 4); END_OP
   BEGIN_OP(MOV_B_REGINDIRPI_REG) Load(n, m, -1, 0, 1, m); END_OP
   BEGIN_OP(MOV_W_REGINDIRPI_REG) Load(n, m, -1, 0, 2, m); END_OP
   BEGIN_OP(MOV_L_REGINDIRPI_REG) Load(n, m, -1, 0, 4, m); END_OP
   BEGIN_OP(MOV_B_REGINDIRDISP_REG0) Load(0, m, -1, instr & 0xF, 1); END_OP
   BEGIN_OP(MOV_W_REGINDIRDISP_REG0) Load(0, m, -1, (instr & 0xF) << 1, 2); END_OP
   BEGIN_OP(MOV_L_REGINDIRDISP_REG) Load(n, m, -1, (instr & 0xF) << 2, 4); END_OP
   BEGIN_OP(MOV_B_IDXREGINDIR_REG) Load(n, m, 0, 0, 1); END_OP
   BEGIN_OP(MOV_W_IDXREGINDIR_REG) Load(n, m, 0, 0, 2); END_OP
   BEGIN_OP(MOV_L_IDXREGINDIR_REG) Load(n, m, 0, 0, 4); END_OP
   BEGIN_OP(MOV_B_GBRINDIRDISP_REG0) Load(0, G_GBR, -1, instr & 0xFF, 1); END_OP
   BEGIN_OP(MOV_W_GBRINDIRDISP_REG0) Load(0, G_GBR, -1, (instr & 0xFF) << 1, 2); END_OP
   BEGIN_OP(MOV_L_GBRINDIRDISP_REG0) Load(0, G_GBR, -1, (instr & 0xFF) << 2, 4); END_OP

   BEGIN_OP(MOV_B_REG_REGINDIR) Write(m, n, -1, 0, 0); END_OP
   BEGIN_OP(MOV_W_REG_REGINDIR) Write(m, n, -1, 0, 1); END_OP
   BEGIN_OP(MOV_L_REG_REGINDIR) Write(m, n, -1, 0, 2); END_OP
   BEGIN_OP(MOV_B_REG_REGINDIRPD) Write(m, n, -1, 0, 0, true); END_OP
   BEGIN_OP(MOV_W_REG_REGINDIRPD) Write(m, n, -1, 0, 1, true); END_OP
   BEGIN_OP(MOV_L_REG_REGINDIRPD) Write(m, n, -1, 0, 2, true); END_OP
   BEGIN_OP(MOV_B_REG0_REGINDIRDISP) Write(0, m, -1, instr & 0xF, 0); END_OP
   BEGIN_OP(MOV_W_REG0_REGINDIRDISP) Write(0, m, -1, (instr & 0xF) << 1, 1); END_OP
   BEGIN_OP(MOV_L_REG_REGINDIRDISP) Write(m, n, -1, (instr & 0xF) << 2, 2); END_OP
   BEGIN_OP(MOV_B_REG_IDXREGINDIR) Write(m, n, 0, 0, 0); END_OP
   BEGIN_OP(MOV_W_REG_IDXREGINDIR) Write(m, n, 0, 0, 1); END_OP
   BEGIN_OP(MOV_L_REG_IDXREGINDIR) Write(m, n, 0, 0, 2); END_OP
   BEGIN_OP(MOV_B_REG0_GBRINDIRDISP) Write(0, G_GBR, -1, instr & 0xFF, 0); END_OP
   BEGIN_OP(MOV_W_REG0_GBRINDIRDISP) Write(0, G_GBR, -1, (instr & 0xFF) << 1, 1); END_OP
   BEGIN_OP(MOV_L_REG0_GBRINDIRDISP) Write(0, G_GBR, -1, (instr & 0xFF) << 2, 2); END_OP
   BEGIN_OP(MOVT_REG) SIMPLE const int s = Use(G_SR); Ubfx(Def(n), s, 0, 1); END_OP
   BEGIN_OP(SWAP_B_REG_REG) SIMPLE const int s = Use(m); Ubfx(T1, s, 8, 8); I(0x53181C00 | s << 5 | T2); /* ubfiz w8,s,#8,#8 */ Orr(T1, T1, T2); AndImm(T2, s, 0xFFFF0000, T3); Orr(Def(n), T1, T2); END_OP
   BEGIN_OP(SWAP_W_REG_REG) SIMPLE const int s = Use(m); Extr(Def(n), s, s, 16); END_OP
   BEGIN_OP(XTRCT_REG_REG) SIMPLE const int s = Use(m), d = Change(n); Extr(d, s, d, 16); END_OP

   BEGIN_OP(ADD_REG_REG) SIMPLE const int s = Use(m), d = Change(n); Add(d, d, s); END_OP
   BEGIN_OP(ADD_IMM_REG) SIMPLE const int d = Change(n); AddImm(d, d, (int8)instr); END_OP
   BEGIN_OP(ADDC_REG_REG) SIMPLE const int s = Use(m), d = Change(n);
	Ubfx(T1, Use(G_SR), 0, 1); CmpImm(T1, 1);
	I(0x3A000000 | s << 16 | d << 5 | d); SetT(HS); END_OP				// adcs
   BEGIN_OP(ADDV_REG_REG) SIMPLE const int s = Use(m), d = Change(n); Use(G_SR); I(0x2B000000 | s << 16 | d << 5 | d); SetT(VS); END_OP
   BEGIN_OP(SUB_REG_REG) SIMPLE const int s = Use(m), d = Change(n); Sub(d, d, s); END_OP
   BEGIN_OP(SUBC_REG_REG) SIMPLE const int s = Use(m), d = Change(n);
	Ubfx(T1, Use(G_SR), 0, 1); Cmp(ZR, T1);
	I(0x7A000000 | s << 16 | d << 5 | d); SetT(LO); END_OP				// sbcs
   BEGIN_OP(NEGC_REG_REG) SIMPLE const int s = Use(m); Ubfx(T1, Use(G_SR), 0, 1); const int d = Def(n);
	Cmp(ZR, T1); I(0x7A000000 | s << 16 | ZR << 5 | d); SetT(LO); END_OP
   BEGIN_OP(SUBV_REG_REG) SIMPLE const int s = Use(m), d = Change(n); Use(G_SR); I(0x6B000000 | s << 16 | d << 5 | d); SetT(VS); END_OP
   BEGIN_OP(NEG_REG_REG) SIMPLE const int s = Use(m); Sub(Def(n), ZR, s); END_OP

   BEGIN_OP(CMP_EQ_IMM_REG0) SIMPLE const int s = Use(0); const int32 v = (int8)instr; Use(G_SR); if(v >= 0) CmpImm(s, v); else I(0x3100001F | (uint32)-v << 10 | s << 5); /* cmn */ SetT(EQ); END_OP
   BEGIN_OP(CMP_EQ_REG_REG) SIMPLE Compare(n, m, EQ); END_OP
   BEGIN_OP(CMP_HS_REG_REG) SIMPLE Compare(n, m, HS); END_OP
   BEGIN_OP(CMP_GE_REG_REG) SIMPLE Compare(n, m, GE); END_OP
   BEGIN_OP(CMP_HI_REG_REG) SIMPLE Compare(n, m, HI); END_OP
   BEGIN_OP(CMP_GT_REG_REG) SIMPLE Compare(n, m, GT); END_OP
   BEGIN_OP(CMP_PZ_REG) SIMPLE const int s = Use(n); Use(G_SR); CmpImm(s, 0); SetT(GE); END_OP
   BEGIN_OP(CMP_PL_REG) SIMPLE const int s = Use(n); Use(G_SR); CmpImm(s, 0); SetT(GT); END_OP
   BEGIN_OP(CMP_STR_REG_REG) SIMPLE const int a = Use(n), b = Use(m); Use(G_SR);
	Eor(T1, a, b); OrrImm(T2, ZR, 0x01010101); Sub(T2, T1, T2);
	I(0x0A200000 | T1 << 16 | T2 << 5 | T2);						// bic w8,w8,w7
	TstImm(T2, 0x80808080); SetT(NE); END_OP

   BEGIN_OP(DIV0S_REG_REG) SIMPLE const int a = Use(n), b = Use(m), sr = Change(G_SR);
	Lsr(T1, a, 31); Lsr(T2, b, 31); Bfi(sr, T1, 8, 1); Bfi(sr, T2, 9, 1); Eor(T1, T1, T2); Bfi(sr, T1, 0, 1); END_OP
   BEGIN_OP(DIV0U) SIMPLE const int sr = Change(G_SR); Bfi(sr, ZR, 8, 2); Bfi(sr, ZR, 0, 1); END_OP
   BEGIN_OP(DIV1_REG_REG) SIMPLE Divide(n, m); END_OP
   BEGIN_OP(DT) SIMPLE const int d = Change(n); Use(G_SR); I(0x71000400 | d << 5 | d); SetT(EQ); END_OP

   BEGIN_OP(EXTS_B_REG_REG) SIMPLE const int s = Use(m); Sbfx(Def(n), s, 0, 8); END_OP
   BEGIN_OP(EXTS_W_REG_REG) SIMPLE const int s = Use(m); Sbfx(Def(n), s, 0, 16); END_OP
   BEGIN_OP(EXTU_B_REG_REG) SIMPLE const int s = Use(m); Ubfx(Def(n), s, 0, 8); END_OP
   BEGIN_OP(EXTU_W_REG_REG) SIMPLE const int s = Use(m); Ubfx(Def(n), s, 0, 16); END_OP

   BEGIN_OP(MAC_L) MultiplyAdd(4, n, m); END_OP
   BEGIN_OP(MAC_W) MultiplyAdd(2, n, m); END_OP
   BEGIN_OP(DMULS_L_REG_REG) Pass(1); Multiply(4); Advance(); LongProduct(0x9B207C00, n, m); END_OP	// smull
   BEGIN_OP(DMULU_L_REG_REG) Pass(1); Multiply(4); Advance(); LongProduct(0x9BA07C00, n, m); END_OP	// umull
   BEGIN_OP(MUL_L_REG_REG) Pass(1); Multiply(4); Advance(); const int a = Use(n), b = Use(m); I(0x1B007C00 | b << 16 | a << 5 | Def(G_MACL)); END_OP
   BEGIN_OP(MULS_W_REG_REG) SIMPLE Multiply(2); const int a = Use(n), b = Use(m); Sbfx(T1, a, 0, 16); Sbfx(T2, b, 0, 16); I(0x1B007C00 | T2 << 16 | T1 << 5 | Def(G_MACL)); END_OP
   BEGIN_OP(MULU_W_REG_REG) SIMPLE Multiply(2); const int a = Use(n), b = Use(m); Ubfx(T1, a, 0, 16); Ubfx(T2, b, 0, 16); I(0x1B007C00 | T2 << 16 | T1 << 5 | Def(G_MACL)); END_OP

   BEGIN_OP(AND_REG_REG) SIMPLE const int s = Use(m), d = Change(n); And(d, d, s); END_OP
   BEGIN_OP(OR_REG_REG) SIMPLE const int s = Use(m), d = Change(n); Orr(d, d, s); END_OP
   BEGIN_OP(XOR_REG_REG) SIMPLE const int s = Use(m), d = Change(n); Eor(d, d, s); END_OP
   BEGIN_OP(NOT_REG_REG) SIMPLE const int s = Use(m); I(0x2A2003E0 | s << 16 | Def(n)); END_OP
   BEGIN_OP(AND_IMM_REG0) SIMPLE const int d = Change(0); AndImm(d, d, instr & 0xFF); END_OP
   BEGIN_OP(OR_IMM_REG0) SIMPLE const int d = Change(0); OrrImm(d, d, instr & 0xFF); END_OP
   BEGIN_OP(XOR_IMM_REG0) SIMPLE const int d = Change(0); EorImm(d, d, instr & 0xFF); END_OP
   BEGIN_OP(TST_REG_REG) SIMPLE const int a = Use(n), b = Use(m); Use(G_SR); I(0x6A00001F | b << 16 | a << 5); SetT(EQ); END_OP
   BEGIN_OP(TST_IMM_REG0) SIMPLE const int a = Use(0); Use(G_SR); TstImm(a, instr & 0xFF); SetT(EQ); END_OP

   BEGIN_OP(ROTL_REG) SIMPLE const int d = Change(n), sr = Change(G_SR); Extr(d, d, d, 31); Bfi(sr, d, 0, 1); END_OP
   BEGIN_OP(ROTR_REG) SIMPLE const int d = Change(n), sr = Change(G_SR); Bfi(sr, d, 0, 1); Extr(d, d, d, 1); END_OP
   BEGIN_OP(ROTCL_REG) SIMPLE const int d = Change(n), sr = Change(G_SR); Ubfx(T1, sr, 0, 1); Lsr(T2, d, 31); Orr(d, T1, d, 1); Bfi(sr, T2, 0, 1); END_OP
   BEGIN_OP(ROTCR_REG) SIMPLE const int d = Change(n), sr = Change(G_SR); Mov(T1, sr); Bfi(sr, d, 0, 1); Extr(d, T1, d, 1); END_OP
   BEGIN_OP(SHAR_REG) SIMPLE const int d = Change(n), sr = Change(G_SR); Bfi(sr, d, 0, 1); Asr(d, d, 1); END_OP
   BEGIN_OP(SHLR_REG) SIMPLE const int d = Change(n), sr = Change(G_SR); Bfi(sr, d, 0, 1); Lsr(d, d, 1); END_OP
   BEGIN_OP(SHLL_REG) SIMPLE const int d = Change(n), sr = Change(G_SR); Lsr(T1, d, 31); Lsl(d, d, 1); Bfi(sr, T1, 0, 1); END_OP
   BEGIN_OP(SHLL2_REG) SIMPLE const int d = Change(n); Lsl(d, d, 2); END_OP
   BEGIN_OP(SHLR2_REG) SIMPLE const int d = Change(n); Lsr(d, d, 2); END_OP
   BEGIN_OP(SHLL8_REG) SIMPLE const int d = Change(n); Lsl(d, d, 8); END_OP
   BEGIN_OP(SHLR8_REG) SIMPLE const int d = Change(n); Lsr(d, d, 8); END_OP
   BEGIN_OP(SHLL16_REG) SIMPLE const int d = Change(n); Lsl(d, d, 16); END_OP
   BEGIN_OP(SHLR16_REG) SIMPLE const int d = Change(n); Lsr(d, d, 16); END_OP

   BEGIN_OP(CLRT) SIMPLE Bfi(Change(G_SR), ZR, 0, 1); END_OP
   BEGIN_OP(SETT) SIMPLE const int sr = Change(G_SR); OrrImm(sr, sr, 1); END_OP
   BEGIN_OP(CLRMAC) SIMPLE MovImm(Def(G_MACH), 0); MovImm(Def(G_MACL), 0); END_OP
   BEGIN_OP(LDS) if((m & 3) == 3) goto Refused; SIMPLE const int s = Use(n); Mov(Def(G_MACH + (m & 3)), s); END_OP
   BEGIN_OP(STS) if((m & 3) == 3) goto Refused; SIMPLE const int s = Use(G_MACH + (m & 3)); Mov(Def(n), s); END_OP
   BEGIN_OP(LDS_L) if((m & 3) == 3) goto Refused; Load(G_MACH + (m & 3), n, -1, 0, 4, n); END_OP

   BEGIN_OP(STS_L) if((m & 3) == 3) goto Refused; Write(G_MACH + (m & 3), n, -1, 0, 2, true, true); END_OP
   BEGIN_OP(STC_L) if((m & 3) == 3) goto Refused; Write(Control(m & 3), n, -1, 0, 2, true, true, 1); END_OP
   BEGIN_OP(STC) if((m & 3) == 3) goto Refused; SIMPLE const int s = Use(Control(m & 3)); Mov(Def(n), s); END_OP
   BEGIN_OP(LDC) if((m & 3) == 3) goto Refused; if(!(m & 3)) { want = { ACCESS_SR, (int8)n, -1, 0, 0, true, 0, 0 }; Refuse(Hole(0x14000000)); refused = true; break; } SIMPLE const int s = Use(n); Mov(Def(Control(m & 3)), s); END_OP

   BEGIN_OP(BT) Branch(true, false); END_OP
   BEGIN_OP(BF) Branch(false, false); END_OP
   BEGIN_OP(BT_S) Branch(true, true); END_OP
   BEGIN_OP(BF_S) Branch(false, true); END_OP
   BEGIN_OP(BRA) Jump2(pipe.pc + ((uint32)sign_x_to_s32(12, instr) << 1), false); return false; END_OP
   BEGIN_OP(BSR) MovImm(Def(G_PR), pipe.pc); Jump2(pipe.pc + ((uint32)sign_x_to_s32(12, instr) << 1), false); return false; END_OP
   BEGIN_OP(BRAF_REG) Target(n, pipe.pc); Jump2(0, true); return false; END_OP
   BEGIN_OP(BSRF_REG) Target(n, pipe.pc); MovImm(Def(G_PR), pipe.pc); Jump2(0, true); return false; END_OP
   BEGIN_OP(JMP_REGINDIR) Target(n, 0); Jump2(0, true); return false; END_OP
   BEGIN_OP(JSR_REGINDIR) Target(n, 0); MovImm(Def(G_PR), pipe.pc); Jump2(0, true); return false; END_OP
   BEGIN_OP(RTS) Target(G_PR, 0); Jump2(0, true); return false; END_OP

   default:
   Refused:
	Refuse(Hole(0x14000000));
	refused = true;
	break;
  }
  #undef BEGIN_OP
  #undef END_OP
  #undef SIMPLE

  if(refused)
   return false;

  pipe.pc += 2;

  return true;
 }

 static int Control(unsigned m) { return m == 0 ? G_SR : m == 1 ? G_GBR : G_VBR; }
 void Compare(unsigned n, unsigned m, int cond) { const int a = Use(n), b = Use(m); Use(G_SR); Cmp(a, b); SetT(cond); }

 void LongProduct(uint32 op, unsigned n, unsigned m)
 {
  const int a = Use(n), b = Use(m);

  I(op | b << 16 | a << 5 | T1);
  Mov(Def(G_MACL), T1);
  I(0xD360FC00 | T1 << 5 | Def(G_MACH));				// lsr mach,x7,#32
 }

 void Divide(unsigned n, unsigned m)
 {
  const int d = Change(n), sr = Change(G_SR);
  int s = Use(m);

  Lsr(T2, d, 31);						// w8: the bit that goes out
  Ubfx(T1, sr, 0, 1);
  Orr(T3, T1, d, 1);						// w9: the shifted one
  if(n == m)
   s = T3;
  I(0x4A400000 | sr << 16 | 1 << 10 | sr << 5 | T1);		// eor w7,sr,sr,lsr #1
  Ubfx(T1, T1, 8, 1);						// Q ^ M
  CmpImm(T1, 0);
  Csneg(T0, s, s, NE);
  Add(d, T3, T0);
  Cmp(d, T3);
  Cset(T0, HI);
  Cset(T3, LO);
  CmpImm(T1, 0);
  Csel(T0, T3, T0, NE);
  Eor(T0, T0, T2);						// new Q ^ M
  EorImm(T1, T0, 1);
  Bfi(sr, T1, 0, 1);
  Ubfx(T1, sr, 9, 1);
  Eor(T1, T1, T0);
  Bfi(sr, T1, 8, 1);
 }
};

#undef COFS

//
// From here on the side of the interpreter
//

static INLINE const Pause& PauseAt(const uint32* where)
{
 assert(where[1] < NumPauses);

 return Pauses[where[1]];
}

// regs: R[0] and what follows it, up to JitDummy
static void Settle(uint32* const regs, const SH7095::JitRaw& raw)
{
 #define AT(field) regs[(offsetof(SH7095, field) - offsetof(SH7095, R)) / 4]
 const Pause& s = PauseAt(raw.where);

 for(unsigned i = 0; i < 8; i++)
  regs[s.guest[i]] = raw.regs[i];
 AT(PC) = s.pc;
 AT(Pipe_ID) = s.id;
 AT(Pipe_IF) = s.iff;
 AT(timestamp) = raw.ts + s.k;
 AT(MA_until) = (s.how & HOW_KNOWN) ? raw.ts + s.m : raw.ma;
 #undef AT
}

// To be gone on with in the middle of a block, if nothing speaks against it. Returns the record of the place.
static const Pause* Rearm(SH7095* const c)
{
 const Pause& s = PauseAt(c->JitLater);
 const int32 ts = c->timestamp, ma = c->MA_until;
 SH7095::JitRaw& raw = c->JitState;

 if((s.how & HOW_KNOWN) ? (ma - ts != s.m - s.k) : ((s.how & HOW_PASSED) && ma > ts))
 {
  c->JitLater = nullptr;
  return nullptr;
 }
 raw.ts = ts - s.k;
 raw.ma = ma;

 return &s;
}

// The one that is not on now, so that the code itself can go on with it
static INLINE void Arm(SH7095* const c)
{
 if(c->JitLater && !c->IdleVirtual)
 {
  const Pause* const s = Rearm(c);

  if(s && Code[s->seen])
  {
   c->JitState.where = c->JitLater;
   c->JitLater = nullptr;
  }
 }
}

//
// The slow way of one instruction. In the upper half of the first result is the new limit, and it is not 0 if there is
// nothing for StepNext() to look at.
//
template<unsigned which, unsigned kind>
static Result Access(SH7095* const cpu, const uint32 A, const uint32 V)
{
 uint32 ret = 0;

 // An access to memory or to a chip on the bus rarely has anything to do with the events.
 QuietOpen = true;
 if(kind == ACCESS_SR || kind == ACCESS_STEP || (int32)A < 0 || (A >> 29) > 1)
  QuietClose();
 if(!which)
  SH7095_mem_timestamp = std::max<sscpu_timestamp_t>(CPU[1].IdleSyncTS, SH7095_mem_timestamp);

 if(kind == ACCESS_SR)
 {
  cpu->SR = A & 0x3F3;
  cpu->RecalcPendingIntPEX();
 }
 else if(kind == ACCESS_STEP)
  cpu->StepOne<which>();
 else if(kind == 0)
  ret = (int8)cpu->MemRead<uint8>(A);
 else if(kind == 1)
  ret = (int16)cpu->MemRead<uint16>(A);
 else if(kind == 2)
  ret = cpu->MemRead<uint32>(A);
 else if(kind == ACCESS_WRITE + 0)
  cpu->MemWrite<uint8>(A, V);
 else if(kind == ACCESS_WRITE + 1)
  cpu->MemWrite<uint16>(A, V);
 else
  cpu->MemWrite<uint32>(A, V);

 LookAtIdle();
 Arm(&CPU[!which]);
 if(QuietOpen)
  QuietOpen = false;
 else
  QuietBegin(Shared.quiet);

 // As StepNext(), but without doing anything.
 const sscpu_timestamp_t ts = cpu->timestamp;
 sscpu_timestamp_t until;

 if(cpu->EPending || !cpu->CacheReadEnd || ts >= cpu->FRT_WDT_NextTS)
  return { 0, ret };

 if(which)
 {
  until = std::min<sscpu_timestamp_t>(CPU[0].timestamp - 1, ts + SH7095::AHEAD_MAX_CYCLES);
  cpu->AheadLRUCount = 0;
 }
 else
 {
  if(cpu->DMA_PenaltyKludgeAccum || std::max<sscpu_timestamp_t>(ts, SH7095_mem_timestamp) >= next_event_ts)
   return { 0, ret };
  until = std::min<sscpu_timestamp_t>(CPU[1].IdleVirtual ? CPU[1].IdleLimit : CPU[1].timestamp, next_event_ts - 1);
 }
 until = std::min<sscpu_timestamp_t>(until, cpu->FRT_WDT_NextTS - 1);
 if(ts > until)
  return { 0, ret };


 return { 1 | (uint64)(uint32)until << 32, ret };
}

// An event is due for the master. Most of them are checks for transfers that find nothing to do. 0: this one is not.
static Result Polls(SH7095*, uint32, uint32)
{
 const sscpu_timestamp_t ts = CPU[0].timestamp;

 QuietEnd(Shared.quiet);
 SH7095_mem_timestamp = std::max<sscpu_timestamp_t>(ts, SH7095_mem_timestamp);
 CPU[1].IdleSyncTS = ts;

 const Result res = { RunEvents(SH7095_mem_timestamp), 0 };

 LookAtIdle();
 for(SH7095& c : CPU)
  Arm(&c);
 QuietBegin(Shared.quiet);
 return res;
}

// The timers of the master are due: the beginning of Step().
static Result Timer(SH7095*, uint32, uint32)
{
 QuietEnd(Shared.quiet);
 CPU[0].FRT_WDT_Update();
 CPU[0].FRT_WDT_Recalc_NET();
 QuietBegin(Shared.quiet);

 return { 1, 0 };
}

template<unsigned which>
static void FillAccess(void)
{
 void** const f = Shared.access[which];

 f[0] = (void*)Access<which, 0>;
 f[1] = (void*)Access<which, 1>;
 f[2] = (void*)Access<which, 2>;
 f[3] = nullptr;
 f[4] = (void*)Access<which, 4>;
 f[5] = (void*)Access<which, 5>;
 f[6] = (void*)Access<which, 6>;
 f[7] = nullptr;
 f[8] = (void*)Access<which, 8>;
 f[9] = (void*)Access<which, 9>;
}

// Where the block begins that is to be gone on with
static uint32 HeadOf(const SH7095* const c)
{
 return c->JitResume ? c->JitResume[-1] : Blocks[PauseAt(c->JitLater ? c->JitLater : c->JitState.where).block].start_pc;
}

static void Patch(uint32* site, uint32 v)
{
 *site = v;
 #ifndef ECH_SH2_JIT_SIM
 __builtin___clear_cache((char*)site, (char*)(site + 1));
 #endif
}

static void Branch(uint32* site, const uint32* to) { Patch(site, 0x14000000 | ((uint32)(to - site) & 0x3FFFFFF)); }

// It is too big for the stack.
static union Space { Compiler c; Space() { } ~Space() { } } CompilerSpace;

static Result MakeLate(const uint32* back)
{
 const uint32 site = back - 1 - Code;
 unsigned lo = 0, hi = NumLates;

 while(hi - lo > 1)
 {
  const unsigned mid = (lo + hi) / 2;

  if(Lates[mid].site <= site)
   lo = mid;
  else
   hi = mid;
 }

 const Late l = Lates[lo];
 assert(l.site == site);
 bool simple = MAX_LATES - NumLates < 8;

 if(WarmPart.Room() < TAIL_WORDS || ColdPart.Room() < TAIL_WORDS)
 {
  if(Segment + 1 < NUM_SEGS)
   UseSegment(Segment + 1);
  else
   simple = true;
 }
 uint32* const at = simple ? CodeEnd : WarmPart.at;

 Full |= simple || MAX_LATES - NumLates < TAIL_RESERVE;
 Compiler* const c = new(&CompilerSpace.c) Compiler(at, ColdPart.at, Blocks[l.block].which);
 uint32* const to = c->Tail(l, simple);
 assert(c->p - at <= (int)TAIL_WORDS);
 #ifndef ECH_SH2_JIT_SIM
 __builtin___clear_cache((char*)at, (char*)c->p);
 #endif
 if(!simple)
 {
  #ifndef ECH_SH2_JIT_SIM
  __builtin___clear_cache((char*)ColdPart.at, (char*)c->q);
  #endif
  WarmPart.at = c->p;
  ColdPart.at = c->q;
  if(c->direct)
   Patch(c->direct, (*c->direct & 0xFF00001F) | ((uint32)(at - c->direct) & 0x7FFFF) << 5);
  Branch(Code + site, to);
 }

 return { (uint64)(uintptr_t)to, 0 };
}

static bool Start(void)
{
 if(!Requested)
 {
  Requested = true;
 #ifdef ECH_SH2_JIT_SIM
  Code = (uint32*)malloc(CODE_WORDS * 4);
 #else
  // In large pages, where the system has them.
  const size_t large = 2 << 20;
  void* const m = mmap(nullptr, CODE_WORDS * 4 + large, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);

  if(m != MAP_FAILED)
  {
   Code = (uint32*)(((uintptr_t)m + large - 1) & ~(uintptr_t)(large - 1));
   madvise(Code, CODE_WORDS * 4, MADV_HUGEPAGE);
  }
 #endif
  if(!Code)
  {
   Enabled = false;
   return false;
  }
  CodeEnd = Code + CODE_WORDS - TAIL_WORDS;
  Shared.mem_ts = &SH7095_mem_timestamp;
  Shared.wramh = WorkRAMH;
  Shared.db = &SH7095_DB;
  Shared.next_event = &next_event_ts;
  Shared.watch = IdleWatch;
  Shared.map = SH7095_FastMap;
  Shared.decode = (void*)InstrDecodeTab;
  Shared.generation = &Generation;
  Shared.cpu[0] = &CPU[0];
  Shared.cpu[1] = &CPU[1];
  Shared.polls = (void*)Polls;
  Shared.timer = (void*)Timer;
  Shared.marks = CodeMark[1];
  Shared.late = (void*)MakeLate;
  Shared.slots[0] = Slots[0];
  Shared.slots[1] = Slots[1];
  Lates = (Late*)calloc(MAX_LATES, sizeof(Late));		// Only what is used becomes real.
  Members = (Member*)calloc(MAX_MEMBERS, sizeof(Member));
  Pauses = (Pause*)calloc(MAX_PAUSES, sizeof(Pause));
  Arounds = (Around*)calloc(MAX_LATES, sizeof(Around));
  if(!Lates || !Members || !Arounds || !Pauses)
  {
   Enabled = false;
   return false;
  }
  FillAccess<0>();
  FillAccess<1>();
  memset(Shared.lru, 4, 64);
  for(unsigned way = 0; way < 4; way++)
  {
   for(unsigned lru = 0; lru < 64; lru++)
   {
    Shared.lru[64 + way * 64 + lru] = (lru & LRU_Update_Tab[way].AND) | LRU_Update_Tab[way].OR;
    if(Shared.lru[64 + way * 64 + lru] == lru)
     Shared.lru[lru] = way;
   }
  }
 }

 UseSegment(0);

 Compiler c(Code, nullptr, 0);

 c.Prologue();
 CommonExit = c.p;
 c.Epilogue();
 NextMaster = c.p;
 c.Next();
 for(unsigned lg = 0; lg < 3; lg++)
 {
  Stores[lg] = c.p;
  c.Store(lg);
  Probes[lg] = c.p;
  c.Probe(lg);
 }
 for(unsigned w = 0; w < 2; w++)
 {
  Compiler d(c.p, nullptr, w);

  for(unsigned lg = 0; lg < 3; lg++)
  {
   Loads[w][lg] = d.p;
   d.ReadOne(1U << lg);
   LoadPairs[w][lg] = d.p;
   d.ReadTwo(1U << lg);
  }
  c.p = d.p;
 }
 for(unsigned w = 0; w < 2; w++)
 {
  for(unsigned kind = 0; kind < ACCESS_KINDS; kind++)
  {
   Accesses[w][kind] = c.p;
   c.Access(w, kind);
  }
 }
 for(unsigned w = 0; w < 2; w++)
 {
  Compiler d(c.p, nullptr, w);

  d.Turn(w);
  d.Pauses_(w);
  d.Finish();
  c.p = d.p;
  Resumes[w] = c.p;
  c.LdrX(9, (uint32)offsetof(SH7095, JitResume));
  c.ResumeRec(w);
 }
 Enters = c.p;
 c.EnterRaw();
 LateEntry = c.p;
 c.MakeEntry();
 c.Finish();
 HotPart.at = c.p;
 #ifndef ECH_SH2_JIT_SIM
 __builtin___clear_cache((char*)Code, (char*)HotPart.at);
 #endif

 return true;
}

// The addresses of the memory may be different ones from now on, or the arena is full.
static NO_INLINE void Reset(void)
{
 memset(Slots, 0, sizeof(Slots));
 memset(KnownHeads, 0, sizeof(KnownHeads));
 NumKnown = 0;
 NumLates = NumBlocks = NumMembers = 0;
 NumArounds = 1;
 NumPauses = 0;
 memset(MemberHeads, 0, sizeof(MemberHeads));
 Full = false;
 for(SH7095& c : CPU)
 {
  assert(!c.JitState.where);
  c.JitForget();
 }
 memset(CodeMark, 0, sizeof(CodeMark));
 MarkWatched();
 if(!++Generation)
  Generation = 1;
 HotPart.at = nullptr;
}

static INLINE uint16 WordAt(uint32 a) { return *(const uint16*)(SH7095_FastMap[a >> SH7095_EXT_MAP_GRAN_BITS] + a); }

static NO_INLINE bool Make(const unsigned which, Slot* s, const uint32 pc, const uint32 id, const uint32 iff, const uint32 stop = ~0U)
{
 if(!Enabled || (int32)pc < 0 || (uint32)(InstrDecodeTab[(uint16)id] << 24 | (uint16)id) != id)
  return false;

 if((uint16)id != WordAt(pc - 4) || iff != WordAt(pc - 2))	// It has been changed meanwhile.
  return false;

 if(HotPart.at && (HotPart.Room() < BLOCK_WORDS || ColdPart.Room() < BLOCK_WORDS || WarmPart.Room() < TAIL_WORDS) && Segment + 1 < NUM_SEGS)
  UseSegment(Segment + 1);
 if(!HotPart.at || HotPart.Room() < BLOCK_WORDS || ColdPart.Room() < BLOCK_WORDS || MAX_LATES - NumLates < 2 * TAIL_RESERVE || NumBlocks == MAX_BLOCKS || MAX_PAUSES - NumPauses < BLOCK_PAUSES || MAX_MEMBERS - NumMembers < BLOCK_MEMBERS)
 {
  Reset();
  if(!Start())
   return false;
 }

 Compiler* const c = new(&CompilerSpace.c) Compiler(HotPart.at, ColdPart.at, which);

 const unsigned lates = NumLates, members = NumMembers, arounds = NumArounds, pauses = NumPauses;

 if(!c->Compile(pc, (uint16)id, (uint16)iff, stop))
 {
  NumLates = lates;
  NumArounds = arounds;
  NumPauses = pauses;
  NumMembers = members;
  s->pc = pc;
  s->id = id;
  s->iff = iff;
  s->code = nullptr;
  s->hits = -4096;		// Nothing here to translate; ask again after a while.
  return false;
 }

 #ifndef ECH_SH2_JIT_SIM
 __builtin___clear_cache((char*)HotPart.at, (char*)c->p);
 __builtin___clear_cache((char*)ColdPart.at, (char*)c->q);
 #endif
 if(s->pc == pc && s->code)		// Others may still go to the old one.
  Branch((uint32*)s->code, c->entry);
 s->pc = pc;
 s->id = id;
 s->iff = iff;
 s->code = c->entry;
 Remember(which, pc, id, iff, s->code);
 HotPart.at = c->p;
 ColdPart.at = c->q;

 return true;
}

//
// Goes on from here with blocks. 0: there is none, and nothing has changed. 1: the next instruction is for the interpreter, if
// it may begin at limit at the latest, and if this is not IdlePC. 2: StepNext() has to look at the events. 3: it is the other
// processor that has stopped, and RunLoop() has to look at both.
//
template<unsigned which>
static INLINE unsigned Run(SH7095* const cpu, sscpu_timestamp_t& limit)
{
 uint32* site = nullptr;
 uint32 site_generation = 0;

 if(ECH_UNLIKELY(Full))
  Reset();
 unsigned any = 0;

 for(;;)
 {
  const uint32 pc = cpu->PC;
  const uint32* code;

  if(ECH_UNLIKELY(cpu->EPending) || ECH_UNLIKELY(!cpu->CacheReadEnd))
   return any;

  const Pause* mid = nullptr;

  if(cpu->JitLater)
   mid = Rearm(cpu);

  if(mid)
  {
   Shared.look = Code[mid->seen] ? nullptr : Blocks[mid->block].look;
   code = Enters;
  }
  else if(cpu->JitResume)
   code = Resumes[which];
  else
  {
   Slot* const s = SlotOf(which, pc);

   if(ECH_UNLIKELY(s->pc != pc || !s->code))
   {
    if(s->pc != pc)
    {
     s->pc = pc;
     s->hits = 0;
     s->code = nullptr;
     s->stale = 0;
     s->refused = 0;

     uint32* head;
     if(const Known* const k = FindKnown(which, pc, cpu->Pipe_ID, cpu->Pipe_IF, &head))
     {
      s->id = k->id;
      s->iff = k->iff;
      s->code = k->code;
     }
    }
    if(!s->code && (++s->hits < (int32)HOT || !Make(which, s, pc, cpu->Pipe_ID, cpu->Pipe_IF)))
     return any;
   }
   if(ECH_UNLIKELY(cpu->Pipe_ID != s->id) || ECH_UNLIKELY(cpu->Pipe_IF != s->iff))
    return any;

   if(site && site_generation == Generation)
    Branch(site, s->code);
   code = s->code + 1;
  }
  site = nullptr;
  LookAtIdle();

  const sscpu_timestamp_t ts = cpu->timestamp;
  sscpu_timestamp_t until = limit;

  if(which && !cpu->AheadOn)
  {
   cpu->AheadLRUCount = 0;
   until = std::min<sscpu_timestamp_t>(until, ts + SH7095::AHEAD_MAX_CYCLES);
  }

  for(SH7095& c : CPU)
   c.JitNoStore = c.DMA_PenaltyKludgeAmount;

  if(mid)
  {
   cpu->JitState.where = cpu->JitLater;
   cpu->JitLater = nullptr;
  }
  Arm(&CPU[!which]);
  QuietBegin(Shared.quiet);
 #ifdef ECH_SH2_JIT_SIM
  const Result r = SimulateSH2(Code, cpu, code, until, ts, cpu->MA_until, cpu->Cache, Shared.lru);
 #else
  const Result r = ((Enter)Code)(cpu, code, until, ts, cpu->MA_until, cpu->Cache, Shared.lru);
 #endif
  QuietEnd(Shared.quiet);
  for(SH7095& c : CPU)
   c.JitSync();
  if(CPU[1].AheadOn && CPU[1].JitAhead.where)
  {
   Settle(CPU[1].AheadState, CPU[1].JitAhead);
   CPU[1].JitAhead.where = nullptr;
  }
  if(ECH_UNLIKELY(EventsAgain))
   return 3;

  const uint32 flags = (uint32)r.flags;
  const unsigned reason = flags & R_MASK;
  const unsigned w = (flags & F_WHICH) ? 1 : 0;
  SH7095* const c = &CPU[w];

  any = 1;
  limit = (int32)(r.flags >> 32);	// It may have become another one on the way.

  if(flags & F_TURN)
  {
   if(w == which)
    return (reason == R_OP) ? 1 : 2;
   if(which)	// What RunLoop() does after Step<0>()
   {
    c->DMA_BusTimingKludge();
    cpu->IdleSyncTS = c->timestamp;
   }
   else if(flags & F_HEAD)
    c->IdleHit();
   return 3;
  }

  if(flags & F_KEEP)
  {
   c->JitForget();
   if(reason == R_STALE)
   {
    // Other instructions than before. Code that keeps changing is not worth it.
    Slot* const s = SlotOf(w, c->PC);

    if(s->pc == c->PC && s->code && (++s->stale < 16 || !(s->stale & 0xFF)))
     Make(w, s, s->pc, c->Pipe_ID, c->Pipe_IF);
   }
  }
  else
  {
   if(flags & F_MEMID)
   {
    const uint16 v = WordAt(c->PC - 4);
    c->Pipe_ID = v | InstrDecodeTab[v] << 24;
   }
   if(flags & (F_MEMIF | F_MEMID))
    c->Pipe_IF = WordAt(c->PC - 2);
  }

  if(reason == R_START && c->PC != c->IdlePC)
  {
   // A block that ends there, once this has happened a few times.
   Slot* const s = SlotOf(w, c->PC);

   if(s->pc == c->PC && s->code && ++s->refused >= 64 && !(s->refused & (s->refused - 1)))
    Make(w, s, s->pc, c->Pipe_ID, c->Pipe_IF, c->IdlePC);
  }

  if(w != which)
  {
   if(reason == R_LINK && r.aux)
   {
    const Slot* const s = SlotOf(w, c->PC);

    if(s->pc == c->PC && s->code)
     Branch((uint32*)(uintptr_t)r.aux, s->code);
   }
   if(which)
   {
    c->DMA_BusTimingKludge();
    cpu->IdleSyncTS = c->timestamp;
   }
   else if(c->PC == c->IdlePC)
    c->IdleHit();
   return 3;
  }

  if(reason != R_LINK && (reason != R_STALE || (flags & F_KEEP)))
   return 1;

  if(cpu->timestamp > limit || cpu->PC == cpu->IdlePC)
   return 2;

  if(reason == R_LINK)
  {
   site = (uint32*)(uintptr_t)r.aux;
   site_generation = Generation;
  }
 }
}

#ifdef ECH_SH2_JIT_SIM
extern "C" void SimCheckSH2(const uint32_t* at)
{
 const SimCheck_& c = sim_checks.at(at);
 for(unsigned i = 0; i < c.n; i++) if(memcmp(c.r[i].v, (const void*)(SH7095_FastMap[c.r[i].lo >> SH7095_EXT_MAP_GRAN_BITS] + c.r[i].lo), c.r[i].len)) { fprintf(stderr, "assert: old code at %08x\n", c.r[i].lo); fflush(stderr); abort(); }
 for(unsigned i = 0; i < c.nw; i++) if(CPU[c.which].IdlePC - c.w[i].lo < c.w[i].len) { fprintf(stderr, "assert: IdlePC %08x\n", CPU[c.which].IdlePC); fflush(stderr); abort(); }
}
#endif
}
