/**
 ** Supermodel
 ** A Sega Model 3 Arcade Emulator.
 ** Copyright 2011 Bart Trzynadlowski, Nik Henson
 **
 ** This file is part of Supermodel. Added for the EmuCoreH Android port, 2026 SBRO.
 **
 ** Supermodel is free software: you can redistribute it and/or modify it under
 ** the terms of the GNU General Public License as published by the Free
 ** Software Foundation, either version 3 of the License, or (at your option)
 ** any later version.
 **
 ** Supermodel is distributed in the hope that it will be useful, but WITHOUT
 ** ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 ** FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
 ** more details.
 **
 ** You should have received a copy of the GNU General Public License along
 ** with Supermodel.  If not, see <http://www.gnu.org/licenses/>.
 **/

/*
 * ppc_jit_arm64.h
 *
 * PowerPC 603e to ARM64 recompiler. Included from ppc.cpp; do not include elsewhere.
 *
 * It gives exactly the state the interpreter gives, after every ppc_execute() slice:
 *
 *   - An instruction costs one cycle in the interpreter, so a block of N instructions costs N. A block is entered
 *     only if more than N cycles are left before the next event (end of the slice or decrementer exception). The
 *     rest, always at least one instruction, is interpreted. Events are therefore taken at the same instruction.
 *   - Whatever is not plain work on registers and main RAM (device access, misaligned access, NaNs, rare
 *     instructions) runs the interpreter's own handler with all registers in memory and the exact cycle count.
 *   - A write that changes translated code drops its blocks at once, also when a DMA device does it.
 *
 * Host registers: x19 = &ppc, x20 = main RAM, w21 = cycles left before the next event, x22 = entry table,
 * x23 = map of RAM lines with translated code, x24 = code buffer; w0-w4, d0-d3 are temporaries, the others cache
 * guest registers inside a block and are written back at its exits.
 */

#include <sys/mman.h>
#include <unordered_map>
#include <vector>

namespace ppcjit {

typedef UINT32 u32;

static const u32 RAM_BYTES = 0x800000;
static const u32 LINE_SHIFT = 6;					// 64-byte lines in the map of translated code
static const size_t CODE_BYTES = 32 << 20;
static const size_t CODE_RESERVE = 256 << 10;		// always enough for one more block
static const u32 TABLE_ENTRIES = 0x1000000 / 4;		// program ROM (0xFF800000...) and RAM, by (address + 0x800000) / 4
static const int MAX_BLOCK = 48;

struct Block
{
	u32		pc;
	u32		count;
	u32		*entry;
	u32		*invalidStub;
	bool	live;
};

static PPC_JIT_STATS	stats;
static bool		active = false;			// chosen for this machine
static bool		flushRequested = true;	// RAM was replaced as a whole
static bool		codeChanged = false;	// a block was dropped by the running instruction
static u32		*code = nullptr;		// executable buffer
static u32		*codeEnd = nullptr;
static u32		*codePtr = nullptr;
static u32		*blocksStart = nullptr;	// after the common stubs
static u32		*table = nullptr;		// offset of the block entry in the buffer, 0 = none
static UINT8	*lines = nullptr;		// one byte per RAM line, not zero if it holds translated code
static std::vector<Block> blocks;
static std::unordered_map<u32, std::vector<int>> lineBlocks;
static std::unordered_map<u32, std::vector<u32 *>> openExits;	// exits waiting for a block at this address
static std::unordered_map<u32, std::vector<u32 *>> oldEntries;	// entries of dropped blocks at this address

static int		(*enter)(const u32 *entry, int budget) = nullptr;
static u32		*stubExit, *stubHandler, *stubHandlerEnd, *stubWatch;

/******************************************************************************
 Interpreter handlers called by translated code
******************************************************************************/

static inline void SyncFPRF()
{
	if (ppc.jit_fprf_pending)
	{
		ppc.jit_fprf_pending = 0;
		set_fprf(ppc.jit_fprf);
	}
}

static inline void Interpret(u32 op)
{
	const u32 sub = (op >> 1) & 0x3FF;
	switch (op >> 26)
	{
	case 19:	optable19[sub](op); break;
	case 31:	optable31[sub](op); break;
	case 59:	optable59[sub](op); break;
	case 63:	optable63[sub](op); break;
	default:	optable[op >> 26](op); break;
	}
}

// Returns 1 if translated code must be left: control flow, the code itself or the machine state changed
static int HandlerCall(u32 op)
{
	SyncFPRF();
	stats.handlers++;
	Interpret(op);
	ppc.icount--;
	if (ppc.icount == ppc.dec_trigger_cycle)	// only if this instruction has just written the decrementer
	{
		ppc.interrupt_pending |= 0x2;
		ppc603_check_interrupts();
	}
	return ppc.npc != ppc.pc + 4 || codeChanged || ppc.fatalError;
}

static int HandlerEndCall(u32 op)
{
	HandlerCall(op);
	return 1;
}

// A taken backward branch that may close an idle loop. Returns the new budget, negative to leave translated code.
static int WatchCall(u32 op, u32 pc, u32 target)
{
	SyncFPRF();
	ppc.pc = pc;
	ppc.npc = target;
	ppc_change_pc(target);
	if (idleRAMSize)
	{
		if ((op >> 26) == 18)
			IdleSkip(1);
		else
			WatchBackwardBranch(op);
	}
	ppc.icount--;
	if (ppc.icount == ppc.dec_trigger_cycle)
	{
		ppc.interrupt_pending |= 0x2;
		ppc603_check_interrupts();
		return -1;
	}
	return ppc.icount - ppc.jit_guard;
}

/******************************************************************************
 Assembler
******************************************************************************/

enum Cond { EQ, NE, CS, CC, MI, PL, VS, VC, HI, LS, GE, LT, GT, LE };
enum { WZR = 31, SP = 31 };

static bool EncodeLogical(u32 v, u32 *enc)	// 32-bit immediate made of one cyclic run of ones
{
	if (v == 0 || v == 0xFFFFFFFFu)
		return false;
	const int n = __builtin_popcount(v);
	int start = 0;
	while (!((v >> start) & 1) || ((v >> ((start + 31) & 31)) & 1))
		start++;
	const u32 run = n == 32 ? 0xFFFFFFFFu : (1u << n) - 1;
	const u32 back = start ? (run << start) | (run >> (32 - start)) : run;
	if (back != v)
		return false;
	*enc = (u32) ((32 - start) & 31) << 16 | (u32) (n - 1) << 10;
	return true;
}

class Asm
{
public:
	u32 *p;

	void I(u32 v)								{ *p++ = v; }
	void RRR(u32 base, int d, int n, int m)		{ I(base | m << 16 | n << 5 | d); }
	void RR(u32 base, int d, int n)				{ I(base | n << 5 | d); }

	void Mov(int d, int m)						{ if (d != m) RRR(0x2A000000, d, WZR, m); }
	void MovImm(int d, u32 v)
	{
		u32 enc;
		if ((v & 0xFFFF0000u) == 0)				I(0x52800000 | v << 5 | d);
		else if ((v & 0xFFFF) == 0)				I(0x52A00000 | (v >> 16) << 5 | d);
		else if ((~v & 0xFFFF0000u) == 0)		I(0x12800000 | (~v & 0xFFFF) << 5 | d);
		else if (EncodeLogical(v, &enc))		I(0x32000000 | enc | WZR << 5 | d);
		else { I(0x52800000 | (v & 0xFFFF) << 5 | d); I(0x72A00000 | (v >> 16) << 5 | d); }
	}
	void MovPtr(int d, const void *ptr)
	{
		const UINT64 v = (UINT64) ptr;
		I(0xD2800000 | (u32) (v & 0xFFFF) << 5 | d);
		for (int hw = 1; hw < 4; hw++)
			if ((v >> (16 * hw)) & 0xFFFF)
				I(0xF2800000 | hw << 21 | (u32) ((v >> (16 * hw)) & 0xFFFF) << 5 | d);
	}

	void AddImm(int d, int n, u32 v, int tmp)
	{
		const u32 m = 0u - v;
		if (v == 0)											Mov(d, n);
		else if (v < 0x1000)								I(0x11000000 | v << 10 | n << 5 | d);
		else if (m < 0x1000)								I(0x51000000 | m << 10 | n << 5 | d);
		else if ((v & 0xFFF) == 0 && v < 0x1000000)			I(0x11400000 | (v >> 12) << 10 | n << 5 | d);
		else if ((m & 0xFFF) == 0 && m < 0x1000000)			I(0x51400000 | (m >> 12) << 10 | n << 5 | d);
		else { MovImm(tmp, v); RRR(0x0B000000, d, n, tmp); }
	}
	void Add(int d, int n, int m)				{ RRR(0x0B000000, d, n, m); }
	void Adds(int d, int n, int m)				{ RRR(0x2B000000, d, n, m); }
	void Sub(int d, int n, int m)				{ RRR(0x4B000000, d, n, m); }
	void Subs(int d, int n, int m)				{ RRR(0x6B000000, d, n, m); }
	void Adcs(int d, int n, int m)				{ RRR(0x3A000000, d, n, m); }
	void Sbcs(int d, int n, int m)				{ RRR(0x7A000000, d, n, m); }
	void Cmp(int n, int m)						{ Subs(WZR, n, m); }
	void CmpImm(int n, u32 v, int tmp)
	{
		if (v < 0x1000)							I(0x7100001F | v << 10 | n << 5);
		else if (0u - v < 0x1000)				I(0x3100001F | (0u - v) << 10 | n << 5);
		else { MovImm(tmp, v); Cmp(n, tmp); }
	}

	void And(int d, int n, int m)				{ RRR(0x0A000000, d, n, m); }
	void Bic(int d, int n, int m)				{ RRR(0x0A200000, d, n, m); }
	void Orr(int d, int n, int m)				{ RRR(0x2A000000, d, n, m); }
	void Orn(int d, int n, int m)				{ RRR(0x2A200000, d, n, m); }
	void Eor(int d, int n, int m)				{ RRR(0x4A000000, d, n, m); }
	void Eon(int d, int n, int m)				{ RRR(0x4A200000, d, n, m); }
	void OrrLsl(int d, int n, int m, int s)		{ I(0x2A000000 | m << 16 | s << 10 | n << 5 | d); }
	void OrrLsr(int d, int n, int m, int s)		{ I(0x2A400000 | m << 16 | s << 10 | n << 5 | d); }
	void AndLsr(int d, int n, int m, int s)		{ I(0x0A400000 | m << 16 | s << 10 | n << 5 | d); }
	void LogImm(u32 base, u32 regBase, int d, int n, u32 v, int tmp)
	{
		u32 enc;
		if (EncodeLogical(v, &enc))				I(base | enc | n << 5 | d);
		else { MovImm(tmp, v); RRR(regBase, d, n, tmp); }
	}
	void AndImm(int d, int n, u32 v, int tmp)	{ LogImm(0x12000000, 0x0A000000, d, n, v, tmp); }
	void OrrImm(int d, int n, u32 v, int tmp)	{ LogImm(0x32000000, 0x2A000000, d, n, v, tmp); }
	void EorImm(int d, int n, u32 v, int tmp)	{ LogImm(0x52000000, 0x4A000000, d, n, v, tmp); }
	void TstImm(int n, u32 v, int tmp)			{ LogImm(0x72000000, 0x6A000000, WZR, n, v, tmp); }
	void AndsImm(int d, int n, u32 v, int tmp)	{ LogImm(0x72000000, 0x6A000000, d, n, v, tmp); }

	void Ubfx(int d, int n, int lsb, int w)		{ I(0x53000000 | lsb << 16 | (lsb + w - 1) << 10 | n << 5 | d); }
	void Bfi(int d, int n, int lsb, int w)		{ I(0x33000000 | ((32 - lsb) & 31) << 16 | (w - 1) << 10 | n << 5 | d); }
	void LsrImm(int d, int n, int s)			{ I(0x53007C00 | s << 16 | n << 5 | d); }
	void AsrImm(int d, int n, int s)			{ I(0x13007C00 | s << 16 | n << 5 | d); }
	void RorImm(int d, int n, int s)			{ if (s) I(0x13800000 | n << 16 | s << 10 | n << 5 | d); else Mov(d, n); }
	void Sxtb(int d, int n)						{ RR(0x13001C00, d, n); }
	void Sxth(int d, int n)						{ RR(0x13003C00, d, n); }
	void Rev(int d, int n)						{ RR(0x5AC00800, d, n); }
	void Rev16(int d, int n)					{ RR(0x5AC00400, d, n); }
	void Clz(int d, int n)						{ RR(0x5AC01000, d, n); }
	void Csel(int d, int n, int m, Cond c)		{ I(0x1A800000 | m << 16 | c << 12 | n << 5 | d); }
	void Cset(int d, Cond c)					{ I(0x1A9F07E0 | (c ^ 1) << 12 | d); }

	void Ldr(int t, int n, u32 off)				{ I(0xB9400000 | (off >> 2) << 10 | n << 5 | t); }
	void Str(int t, int n, u32 off)				{ I(0xB9000000 | (off >> 2) << 10 | n << 5 | t); }
	void Ldrb(int t, int n, u32 off)			{ I(0x39400000 | off << 10 | n << 5 | t); }
	void Strb(int t, int n, u32 off)			{ I(0x39000000 | off << 10 | n << 5 | t); }
	void LdrD(int t, int n, u32 off)			{ I(0xFD400000 | (off >> 3) << 10 | n << 5 | t); }
	void StrD(int t, int n, u32 off)			{ I(0xFD000000 | (off >> 3) << 10 | n << 5 | t); }
	void LdrX(int t, int n, u32 off)			{ I(0xF9400000 | (off >> 3) << 10 | n << 5 | t); }
	void StrX(int t, int n, u32 off)			{ I(0xF9000000 | (off >> 3) << 10 | n << 5 | t); }

	void Patch(u32 *at, const u32 *to)			// branch at `at`, of any kind, goes to `to`
	{
		const ptrdiff_t d = to - at;
		const u32 op = *at;
		if ((op & 0x7C000000) == 0x14000000)
			*at = (op & 0xFC000000) | ((u32) d & 0x03FFFFFF);
		else if ((op & 0x7E000000) == 0x36000000)
		{
			if (d < -0x2000 || d > 0x1FFF)
				tooFar = true;
			*at = (op & ~(0x3FFFu << 5)) | ((u32) d & 0x3FFF) << 5;
		}
		else
			*at = (op & ~(0x7FFFFu << 5)) | ((u32) d & 0x7FFFF) << 5;
	}
	void B(const u32 *to)						{ I(0x14000000); Patch(p - 1, to); }
	void Bl(const u32 *to)						{ I(0x94000000); Patch(p - 1, to); }
	u32 *Bcond(Cond c)							{ I(0x54000000 | c); return p - 1; }
	u32 *Cbz(int t)								{ I(0x34000000 | t); return p - 1; }
	u32 *Cbnz(int t)							{ I(0x35000000 | t); return p - 1; }
	u32 *Tb(bool set, int t, int bit)			{ I((set ? 0x37000000 : 0x36000000) | bit << 19 | t); return p - 1; }

	bool tooFar = false;
};

static void FlushICache(u32 *from, u32 *to)
{
	__builtin___clear_cache((char *) from, (char *) to);
}

static void PatchLive(u32 *at, const u32 *to)
{
	*at = 0x14000000 | ((u32) (to - at) & 0x03FFFFFF);
	FlushICache(at, at + 1);
}

/******************************************************************************
 Guest register cache of one block
******************************************************************************/

// Cached words: 32 GPRs, then these
enum { G_LR = 32, G_CTR, G_XER, G_CR, GUEST_WORDS = G_CR + 8 };

#define PPC_OFS(field)	((u32) offsetof(PPC_REGS, field))

static u32 GuestOffset(int g)
{
	if (g < 32)			return PPC_OFS(r) + 4 * g;
	if (g == G_LR)		return PPC_OFS(lr);
	if (g == G_CTR)		return PPC_OFS(ctr);
	if (g == G_XER)		return PPC_OFS(xer);
	return PPC_OFS(cr) + (g - G_CR);
}

static const UINT8 GPR_POOL[] = { 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 25, 26, 27, 28 };
static const UINT8 FPR_POOL[] = { 4, 5, 6, 7, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31 };

struct Slot
{
	signed char	guest;		// -1 = free
	bool		dirty;		// newer than memory
	unsigned	used;		// for the choice of a victim, and to keep the operands of this instruction
};

struct CacheState
{
	Slot		g[sizeof(GPR_POOL)];
	Slot		f[sizeof(FPR_POOL)];
	int			fprf;		// guest FPR whose class belongs into FPSCR[FPRF], -1 = none
};

class Compiler : public Asm
{
public:
	// `before` and `available`: words of the fetch region in front of src and from it on
	void Compile(u32 startPC, const u32 *src, u32 before, u32 available, Block *out);

private:
	enum StubKind { STUB_SLOW, STUB_EXIT, STUB_INDIRECT, STUB_WATCH };
	enum ColdKind { COLD_NONE, COLD_ROM, COLD_NAN, COLD_COMPARE, COLD_ROUND };

	struct Stub
	{
		StubKind			kind;
		std::vector<u32 *>	from;
		u32					*back;
		CacheState			pre, post;
		u32					op, pc, target;
		u32					left;		// instructions of the block not done yet when the stub starts, this one included
		ColdKind			cold;		// what is tried before the handler
		int					what;		// its details: LoadKind, FPKind
		bool				single;
		int					d, base;	// host registers of the result and of the updated address, -1 = none
		int					n[3];		// host registers of the operands, -1 = none
	};

	CacheState			st;
	std::vector<Stub>	stubs;
	unsigned			tick;
	u32					op, pc, count, index;
	int					flagsCR;		// CR field the host flags still belong to, -1 = none
	bool				flagsSigned, flagsFloat;
	bool				ended;
	std::vector<std::pair<u32, u32 *>> exits;

	// Integer registers

	int FindG(int g)
	{
		for (unsigned i = 0; i < sizeof(GPR_POOL); i++)
			if (st.g[i].guest == g)
				return (int) i;
		return -1;
	}

	void StoreG(const Slot &s, int host)
	{
		if (s.guest >= G_CR)	Strb(host, 19, GuestOffset(s.guest));
		else					Str(host, 19, GuestOffset(s.guest));
	}

	void LoadG(int g, int host)
	{
		if (g >= G_CR)	Ldrb(host, 19, GuestOffset(g));
		else			Ldr(host, 19, GuestOffset(g));
	}

	int AllocG(int g, bool load)
	{
		int i = FindG(g);
		if (i < 0)
		{
			for (unsigned k = 0; k < sizeof(GPR_POOL); k++)
			{
				if (st.g[k].guest < 0) { i = k; break; }
				if (i < 0 || st.g[k].used < st.g[i].used) i = k;
			}
			if (st.g[i].guest >= 0 && st.g[i].dirty)
				StoreG(st.g[i], GPR_POOL[i]);
			st.g[i].guest = (signed char) g;
			st.g[i].dirty = false;
			if (load)
				LoadG(g, GPR_POOL[i]);
		}
		st.g[i].used = tick;
		return GPR_POOL[i];
	}

	int R(int g)	{ return AllocG(g, true); }
	int W(int g)	{ const int h = AllocG(g, false); st.g[FindG(g)].dirty = true; return h; }
	int RW(int g)	{ const int h = AllocG(g, true); st.g[FindG(g)].dirty = true; return h; }

	void DropG(int g)
	{
		const int i = FindG(g);
		if (i >= 0)
			st.g[i].guest = -1;
	}

	// Floating point registers

	int FindF(int f)
	{
		for (unsigned i = 0; i < sizeof(FPR_POOL); i++)
			if (st.f[i].guest == f)
				return (int) i;
		return -1;
	}

	int AllocF(int f, bool load)
	{
		int i = FindF(f);
		if (i < 0)
		{
			for (unsigned k = 0; k < sizeof(FPR_POOL); k++)
			{
				if (st.f[k].guest < 0) { i = k; break; }
				if (i < 0 || st.f[k].used < st.f[i].used) i = k;
			}
			if (st.f[i].guest >= 0 && st.f[i].dirty)
				StrD(FPR_POOL[i], 19, PPC_OFS(fpr) + 8 * st.f[i].guest);
			st.f[i].guest = (signed char) f;
			st.f[i].dirty = false;
			if (load)
				LdrD(FPR_POOL[i], 19, PPC_OFS(fpr) + 8 * f);
		}
		st.f[i].used = tick;
		return FPR_POOL[i];
	}

	int FR(int f)	{ return AllocF(f, true); }
	int FW(int f)	{ const int h = AllocF(f, false); st.f[FindF(f)].dirty = true; return h; }

	// Hands the pending FPRF source over to memory; uses w0 and d0
	void StoreFPRF(const CacheState &s)
	{
		if (s.fprf < 0)
			return;
		int host = -1;
		for (unsigned i = 0; i < sizeof(FPR_POOL); i++)
			if (s.f[i].guest == s.fprf)
				host = FPR_POOL[i];
		if (host < 0)
			LdrD(host = 0, 19, PPC_OFS(fpr) + 8 * s.fprf);
		StrD(host, 19, PPC_OFS(jit_fprf));
		I(0x52800020);										// mov w0,#1
		Str(0, 19, PPC_OFS(jit_fprf_pending));
	}

	// Before guest FPR f gets a value that does not set FPRF
	void KeepFPRF(int f)
	{
		if (st.fprf == f)
		{
			StoreFPRF(st);
			st.fprf = -1;
		}
	}

	void WriteBack(const CacheState &s)
	{
		for (unsigned i = 0; i < sizeof(GPR_POOL); i++)
			if (s.g[i].guest >= 0 && s.g[i].dirty)
				StoreG(s.g[i], GPR_POOL[i]);
		for (unsigned i = 0; i < sizeof(FPR_POOL); i++)
			if (s.f[i].guest >= 0 && s.f[i].dirty)
				StrD(FPR_POOL[i], 19, PPC_OFS(fpr) + 8 * s.f[i].guest);
		StoreFPRF(s);
	}

	void Reload(const CacheState &s)
	{
		for (unsigned i = 0; i < sizeof(GPR_POOL); i++)
			if (s.g[i].guest >= 0)
				LoadG(s.g[i].guest, GPR_POOL[i]);
		for (unsigned i = 0; i < sizeof(FPR_POOL); i++)
			if (s.f[i].guest >= 0)
				LdrD(FPR_POOL[i], 19, PPC_OFS(fpr) + 8 * s.f[i].guest);
	}

	void ForgetAll()
	{
		for (Slot &s : st.g) s = Slot{ -1, false, 0 };
		for (Slot &s : st.f) s = Slot{ -1, false, 0 };
		st.fprf = -1;
	}

	// Slow paths: the interpreter's handler does the whole instruction

	Stub &BeginSlow()
	{
		stubs.push_back(Stub{ STUB_SLOW, {}, nullptr, st, st, op, pc, 0, count - index, COLD_NONE, 0, false, -1, -1, { -1, -1, -1 } });
		flagsCR = -1;										// the checks use the host flags
		return stubs.back();
	}

	void EndSlow()
	{
		stubs.back().back = p;
		stubs.back().post = st;
		flagsCR = -1;										// and are not there after the slow path
	}

	void CallHandler(const u32 *stub, u32 theOp, u32 thePC, u32 left)
	{
		MovImm(0, theOp);
		MovImm(1, thePC);
		MovImm(2, left);
		Bl(stub);
	}

	void Handler(bool end)
	{
		WriteBack(st);
		CallHandler(end ? stubHandlerEnd : stubHandler, op, pc, count - index);
		ForgetAll();
		flagsCR = -1;
		ended = ended || end;
	}

	// Leaves the block for a known address; `left` instructions of it were not executed
	void ExitTo(u32 target, u32 left)
	{
		if (left)
			AddImm(21, 21, left, 3);
		exits.push_back({ target, p });
		I(0x14000001);										// to the next instruction until the target is translated
		MovImm(1, target);
		B(stubExit);
	}

	// Leaves the block for the address in w4
	void ExitIndirect(u32 left)
	{
		if (left)
			AddImm(21, 21, left, 3);
		I(0x11400000 | (0x800000 >> 12) << 10 | 4 << 5);	// add w0,w4,#0x800000
		LsrImm(1, 0, 24);
		u32 *outside = Cbnz(1);
		RRR(0xB8604800, 1, 22, 0);							// ldr w1,[x22,w0,uxtw]
		u32 *missing = Cbz(1);
		RRR(0x8B204000, 0, 24, 1);							// add x0,x24,w1,uxtw
		I(0xD61F0000);										// br x0
		Patch(outside, p);
		Patch(missing, p);
		Mov(1, 4);
		B(stubExit);
	}

	// Condition register

	void SetCRFromFlags(int field, bool isSigned)
	{
		const int xer = R(G_XER);
		const int cr = W(G_CR + field);
		CRValue(isSigned ? LT : CC, isSigned ? GT : HI);
		OrrLsr(cr, 1, xer, 31);
		flagsCR = field;
		flagsSigned = isSigned;
		flagsFloat = false;
	}

	void CRValue(Cond lt, Cond gt)							// w1 = 8, 4 or 2
	{
		I(0x52800041);										// mov w1,#2
		I(0x52800082);										// mov w2,#4
		Csel(1, 2, 1, gt);
		I(0x52800102);										// mov w2,#8
		Csel(1, 2, 1, lt);
	}

	void Record(int host)									// CR0 of a result
	{
		CmpImm(host, 0, 3);
		SetCRFromFlags(0, true);
	}

	void RecordFP()											// CR1 = FPSCR[0-3]
	{
		const int cr = W(G_CR + 1);
		Ldr(cr, 19, PPC_OFS(fpscr));
		LsrImm(cr, cr, 28);
		if (flagsCR == 1)
			flagsCR = -1;
	}

	void CarryFromFlags()									// XER[CA] = host carry
	{
		const int xer = RW(G_XER);
		Cset(1, CS);
		Bfi(xer, 1, 29, 1);
	}

	void CarryToFlags()
	{
		const int xer = R(G_XER);
		Ubfx(1, xer, 29, 1);
		CmpImm(1, 1, 3);
	}

	void Address(bool indexed, bool update)					// w0 = effective address
	{
		const int ra = RA;
		if (indexed)
		{
			if (ra || update)	Add(0, R(ra), R(RB));
			else				Mov(0, R(RB));
		}
		else if (ra || update)	AddImm(0, R(ra), (u32) SIMM16, 3);
		else					MovImm(0, (u32) SIMM16);
	}

	void CheckRange(Stub &s, int bytes)						// main RAM and aligned, else the slow path
	{
		if (bytes == 8)
		{
			I(0x11001001);									// add w1,w0,#4
			Orr(1, 1, 0);
			TstImm(1, 0xFF800003u, 3);
		}
		else
			TstImm(0, 0xFF800000u | (bytes - 1), 3);
		s.from.push_back(Bcond(NE));
	}

	void CheckCode(Stub &s, int addr)						// no translated code there, else the slow path
	{
		LsrImm(1, addr, LINE_SHIFT);
		RRR(0x38604800, 1, 23, 1);							// ldrb w1,[x23,w1,uxtw]
		s.from.push_back(Cbnz(1));
	}

	enum LoadKind { LBZ, LHZ, LHA, LWZ, LHBR, LWBR, LFS, LFD };
	enum StoreKind { STB, STH, STW, STHBR, STWBR, STFS, STFD, STFIW };

	void Load(LoadKind kind, bool indexed, bool update)
	{
		const int t = RT, ra = RA;
		const bool fp = kind >= LFS;
		if (fp)
			KeepFPRF(t);
		Address(indexed, update);
		int d = fp ? AllocF(t, false) : AllocG(t, false);
		int base = 0;
		if (update)
			base = AllocG(ra, false);
		Stub &s = BeginSlow();
		if (ppc.rom[0] && ppc.rom[1])
			s.cold = COLD_ROM;
		s.what = kind;
		s.d = d;
		s.base = update ? base : -1;
		switch (kind)
		{
		case LBZ:
			CheckRange(s, 1);
			EorImm(1, 0, 3, 3);
			RRR(0x38604800, d, 20, 1);
			break;
		case LHZ: case LHA: case LHBR:
			CheckRange(s, 2);
			EorImm(1, 0, 2, 3);
			RRR(kind == LHA ? 0x78E04800 : 0x78604800, d, 20, 1);
			if (kind == LHBR)
				Rev16(d, d);
			break;
		case LWZ: case LWBR:
			CheckRange(s, 4);
			RRR(0xB8604800, d, 20, 0);
			if (kind == LWBR)
				Rev(d, d);
			break;
		case LFS:
			CheckRange(s, 4);
			RRR(0xBC604800, 0, 20, 0);						// ldr s0
			RR(0x1E22C000, d, 0);							// fcvt d,s0
			break;
		case LFD:
			s.cold = COLD_NONE;
			CheckRange(s, 8);
			RRR(0xF8604800, 1, 20, 0);						// ldr x1
			I(0x93C08000 | 1 << 16 | 1 << 5 | 1);			// ror x1,x1,#32
			RR(0x9E670000, d, 1);							// fmov d,x1
			break;
		}
		if (fp)	FW(t);
		else	W(t);
		if (update)
		{
			W(ra);
			Mov(base, 0);
		}
		EndSlow();
	}

	void ColdROM(const Stub &s, std::vector<u32 *> &slow)	// FF000000: the selected bank, FF800000: fixed
	{
		const int bytes = s.what == LBZ ? 1 : s.what == LHZ || s.what == LHA || s.what == LHBR ? 2 : 4;
		Ubfx(1, 0, 23, 9);
		I(0x51000000 | 0x1FE << 10 | 1 << 5 | 1);			// sub w1,w1,#0x1FE
		CmpImm(1, 1, 3);
		slow.push_back(Bcond(HI));
		if (bytes > 1)
		{
			TstImm(0, bytes - 1, 3);
			slow.push_back(Bcond(NE));
		}
		I(0x8B204C00 | 1 << 16 | 19 << 5 | 1);				// add x1,x19,w1,uxtw #3
		LdrX(1, 1, PPC_OFS(rom));
		Ubfx(2, 0, 0, 23);
		if (bytes < 4)
			EorImm(2, 2, 4 - bytes, 3);
		switch (s.what)
		{
		case LBZ:	RRR(0x38604800, s.d, 1, 2); break;
		case LHZ:	RRR(0x78604800, s.d, 1, 2); break;
		case LHA:	RRR(0x78E04800, s.d, 1, 2); break;
		case LHBR:	RRR(0x78604800, s.d, 1, 2); Rev16(s.d, s.d); break;
		case LWZ:	RRR(0xB8604800, s.d, 1, 2); break;
		case LWBR:	RRR(0xB8604800, s.d, 1, 2); Rev(s.d, s.d); break;
		case LFS:	RRR(0xBC604800, 0, 1, 2); RR(0x1E22C000, s.d, 0); break;
		}
		if (s.base >= 0)
			Mov(s.base, 0);
	}

	void Store(StoreKind kind, bool indexed, bool update)
	{
		const int t = RT, ra = RA;
		const bool fp = kind >= STFS;
		Address(indexed, update);
		const int v = fp ? FR(t) : R(t);
		int base = 0;
		if (update)
			base = AllocG(ra, true);
		Stub &s = BeginSlow();
		CheckRange(s, kind == STB ? 1 : kind == STH || kind == STHBR ? 2 : kind == STFD ? 8 : 4);
		CheckCode(s, 0);
		if (kind == STFD)									// may reach into the next line
		{
			I(0x11001002);									// add w2,w0,#4
			CheckCode(s, 2);
		}
		switch (kind)
		{
		case STB:	EorImm(1, 0, 3, 3); RRR(0x38204800, v, 20, 1); break;
		case STH:	EorImm(1, 0, 2, 3); RRR(0x78204800, v, 20, 1); break;
		case STHBR:	EorImm(1, 0, 2, 3); Rev16(2, v); RRR(0x78204800, 2, 20, 1); break;
		case STW:	RRR(0xB8204800, v, 20, 0); break;
		case STWBR:	Rev(2, v); RRR(0xB8204800, 2, 20, 0); break;
		case STFS:	RR(0x1E624000, 0, v); RRR(0xBC204800, 0, 20, 0); break;		// fcvt s0,d; str s0
		case STFIW:	RR(0x9E660000, 1, v); RRR(0xB8204800, 1, 20, 0); break;		// fmov x1,d; str w1
		case STFD:	RR(0x9E660000, 1, v); I(0x93C08000 | 1 << 16 | 1 << 5 | 1); RRR(0xF8204800, 1, 20, 0); break;
		}
		if (update)
		{
			W(ra);
			Mov(base, 0);
		}
		EndSlow();
	}

	void Multiple(bool store)								// lmw, stmw
	{
		const int first = RT, n = 32 - first;
		Address(false, false);
		Stub &s = BeginSlow();
		AddImm(2, 0, 4 * (n - 1), 3);
		Orr(1, 2, 0);
		TstImm(1, 0xFF800003u, 3);
		s.from.push_back(Bcond(NE));
		if (store)
		{
			CheckCode(s, 0);
			CheckCode(s, 2);
			if (n > 16)
			{
				I(0x11010002);								// add w2,w0,#64
				CheckCode(s, 2);
			}
		}
		RRR(0x8B204000, 2, 20, 0);							// add x2,x20,w0,uxtw
		for (int r = first; r < 32; r++)
		{
			if (store)
			{
				const int i = FindG(r);
				if (i < 0)
					Ldr(1, 19, GuestOffset(r));
				Str(i < 0 ? 1 : GPR_POOL[i], 2, 4 * (r - first));
			}
			else
			{
				Ldr(1, 2, 4 * (r - first));
				Str(1, 19, GuestOffset(r));
				DropG(r);
			}
		}
		EndSlow();
	}

	// Floating point

	enum FPKind { FADD, FSUB, FMUL, FDIV, FMADD, FMSUB, FNMADD, FNMSUB, FRSP, FRES, FRSQRTE, FSQRT };

	void FloatOp(FPKind kind, bool single)
	{
		const int t = RT;
		int a = 0, b = 0, c = 0;
		if (kind <= FNMSUB)						a = FR(RA);
		if (kind != FMUL)						b = FR(RB);
		if (kind == FMUL || (kind >= FMADD && kind <= FNMSUB))	c = FR(RC);
		const int d = AllocF(t, false);
		Stub &s = BeginSlow();
		switch (kind)										// of two NaNs the first operand wins: the order is the handlers'
		{
		case FADD:		RRR(0x1E602800, 0, b, a); break;
		case FSUB:		RRR(0x1E603800, 0, a, b); break;
		case FMUL:		RRR(0x1E600800, 0, c, a); break;
		case FDIV:		RRR(0x1E601800, 0, a, b); break;
		case FMADD: case FNMADD:	I(0x1F400000 | c << 16 | b << 10 | a << 5); break;	// fmadd d0,a,c,b
		case FMSUB: case FNMSUB:	I(0x1F608000 | c << 16 | b << 10 | a << 5); break;	// fnmsub: a * c - b
		case FRSP:		RRR(0x1E604000, 0, b, 0); break;
		case FRES:		I(0x1E6E1001); RRR(0x1E601800, 0, 1, b); break;						// fmov d1,#1
		case FRSQRTE:	RR(0x1E61C000, 0, b); I(0x1E6E1001); RRR(0x1E601800, 0, 1, 0); break;
		case FSQRT:		RR(0x1E61C000, 0, b); break;
		}
		if (!RCBIT)
		{
			s.cold = COLD_NAN;
			s.what = kind;
			s.single = single;
			s.d = d;
			if (kind <= FNMSUB)										s.n[0] = a;
			if (kind != FMUL)										s.n[1] = b;
			if (kind == FMUL || (kind >= FMADD && kind <= FNMSUB))	s.n[2] = c;
		}
		if ((kind == FNMADD || kind == FNMSUB) && single)	// negated after rounding, a zero too
		{
			I(0x1E602000);									// fcmp d0,d0
			s.from.push_back(Bcond(VS));
			RR(0x1E614000, 0, 0);							// fneg d0,d0
		}
		else if (kind == FNMADD || kind == FNMSUB)
		{
			// The sign of a zero depends on how the compiler fuses the handler's expression: leave it to the handler
			s.cold = COLD_NONE;
			I(0x1E602008);									// fcmp d0,#0
			s.from.push_back(Bcond(EQ));
			s.from.push_back(Bcond(VS));
			RR(0x1E614000, 0, 0);							// fneg d0,d0
		}
		else
		{
			I(0x1E602000);									// fcmp d0,d0: a signalling operand gives a NaN too
			s.from.push_back(Bcond(VS));
		}
		if (single)
		{
			RR(0x1E624000, 0, 0);
			RR(0x1E22C000, 0, 0);
		}
		RR(0x1E604000, d, 0);								// fmov
		FW(t);
		st.fprf = t;
		if (RCBIT)
			RecordFP();
		EndSlow();
	}

	void CheckSignalling(const Stub &s, std::vector<u32 *> &slow)	// uses x1, x2
	{
		for (int f : s.n)
			if (f >= 0)
			{
				RR(0x9E660000, 1, f);						// fmov x1,f
				I(0xD373F822);								// ubfx x2,x1,#51,#12
				CmpImm(2, 0xFFE, 3);						// all ones and not quiet: infinity or signalling
				u32 *other = Bcond(NE);
				I(0xD373C821);								// lsl x1,x1,#13
				slow.push_back(p);
				I(0xB5000001);								// cbnz x1
				Patch(other, p);
			}
	}

	void ColdNaN(const Stub &s, std::vector<u32 *> &slow)	// d0 is a NaN; FPSCR changes only for a signalling operand
	{
		CheckSignalling(s, slow);
		if (s.what == FNMADD || s.what == FNMSUB)
			RR(0x1E614000, 0, 0);
		if (s.single)
		{
			RR(0x1E624000, 0, 0);
			RR(0x1E22C000, 0, 0);
		}
		RR(0x1E604000, s.d, 0);
	}

	void ColdCompare(const Stub &s, std::vector<u32 *> &slow)
	{
		CheckSignalling(s, slow);
		I(0x52800021);										// mov w1,#1
		StoreCompare(s.d);
	}

	void ColdRound(const Stub &s, std::vector<u32 *> &slow)	// fctiw, not to nearest
	{
		const int b = s.n[0];
		I(0x1E602000 | b << 16 | b << 5);					// fcmp b,b
		slow.push_back(Bcond(VS));
		Ldr(1, 19, PPC_OFS(fpscr));
		AndImm(1, 1, 3, 3);
		RR(0x1E780000, 0, b);								// fcvtzs w0,b
		RR(0x1E680000, 2, b);								// fcvtps w2,b
		RR(0x1E700000, 3, b);								// fcvtms w3,b
		I(0x71000000 | 2 << 10 | 1 << 5 | WZR);				// cmp w1,#2
		Csel(0, 2, 0, EQ);
		Csel(0, 3, 0, HI);
		RR(0x9E670000, s.d, 0);
	}

	void FloatMove(int kind)								// 0 fmr, 1 fneg, 2 fabs, 3 fnabs
	{
		const int t = RT;
		const int b = FR(RB);
		KeepFPRF(t);
		const int d = FW(t);
		if (kind == 0)		{ if (d != b) RR(0x1E604000, d, b); }
		else if (kind == 1)	RR(0x1E614000, d, b);
		else				{ RR(0x1E60C000, d, b); if (kind == 3) RR(0x1E614000, d, d); }
		if (RCBIT)
			RecordFP();
	}

	void FloatSelect()
	{
		const int t = RT;
		const int a = FR(RA), b = FR(RB), c = FR(RC);
		KeepFPRF(t);
		const int d = FW(t);
		I(0x1E602008 | a << 5);								// fcmp a,#0
		flagsCR = -1;
		I(0x1E600C00 | b << 16 | GE << 12 | c << 5 | d);	// fcsel d,c,b,ge
		if (RCBIT)
			RecordFP();
	}

	void FloatToInt()										// fctiwz
	{
		const int t = RT;
		const int b = FR(RB);
		KeepFPRF(t);
		const int d = AllocF(t, false);
		Stub &s = BeginSlow();
		I(0x1E602000 | b << 16 | b << 5);					// fcmp b,b
		s.from.push_back(Bcond(VS));
		RR(0x1E780000, 0, b);								// fcvtzs w0,b saturates as the handler does
		RR(0x9E670000, d, 0);								// fmov d,x0
		FW(t);
		if (RCBIT)
			RecordFP();
		EndSlow();
	}

	void FloatToIntRounded()								// fctiw by FPSCR[RN], inline to nearest: halves away from zero
	{
		const int t = RT;
		const int b = FR(RB);
		KeepFPRF(t);
		const int d = AllocF(t, false);
		Stub &s = BeginSlow();
		s.cold = COLD_ROUND;
		s.d = d;
		s.n[0] = b;
		Ldr(1, 19, PPC_OFS(fpscr));
		TstImm(1, 3, 3);
		s.from.push_back(Bcond(NE));
		I(0x1E602008 | b << 5);								// fcmp b,#0
		s.from.push_back(Bcond(VS));
		I(0x1E6C1001);										// fmov d1,#0.5
		I(0x1E7C1000);										// fmov d0,#-0.5
		I(0x1E600C00 | 0 << 16 | GE << 12 | 1 << 5 | 1);	// fcsel d1,d1,d0,ge
		RRR(0x1E602800, 1, b, 1);							// fadd d1,b,d1
		RR(0x1E780000, 0, 1);								// fcvtzs w0,d1
		RR(0x9E670000, d, 0);								// fmov d,x0
		FW(t);
		EndSlow();
	}

	bool MoveFromFPSCR()									// mcrfs
	{
		static const u32 clears[] = { 0x90000000, 0x0F000000, 0x00F00000, 0, 0, 0x00000700, 0, 0 };
		const int from = CRFA, field = CRFD;
		if (from == 3 || from == 4)							// FPRF may still be pending
			return false;
		const int cr = W(G_CR + field);
		Ldr(1, 19, PPC_OFS(fpscr));
		Ubfx(cr, 1, (7 - from) * 4, 4);
		if (clears[from])
		{
			AndImm(1, 1, ~clears[from], 3);
			Str(1, 19, PPC_OFS(fpscr));
		}
		if (flagsCR == field)
			flagsCR = -1;
		return true;
	}

	void Trap()												// twi
	{
		const int to = RT, x = R(RA);
		if (!to)
			return;
		Stub &s = BeginSlow();
		CmpImm(x, (u32) SIMM16, 3);
		if (to & 0x10)	s.from.push_back(Bcond(LT));
		if (to & 0x08)	s.from.push_back(Bcond(GT));
		if (to & 0x04)	s.from.push_back(Bcond(EQ));
		if (to & 0x02)	s.from.push_back(Bcond(CC));
		if (to & 0x01)	s.from.push_back(Bcond(HI));
		EndSlow();
	}

	void StoreCompare(int cr)								// w1 = the CR value
	{
		Mov(cr, 1);
		Ldr(2, 19, PPC_OFS(fpscr));
		Bfi(2, 1, 12, 5);
		Str(2, 19, PPC_OFS(fpscr));
		Str(WZR, 19, PPC_OFS(jit_fprf_pending));
	}

	void FloatCompare()
	{
		const int field = CRFD;
		const int a = FR(RA), b = FR(RB);
		const int cr = AllocG(G_CR + field, false);
		Stub &s = BeginSlow();
		s.cold = COLD_COMPARE;
		s.d = cr;
		s.n[0] = a;
		s.n[1] = b;
		I(0x1E602000 | b << 16 | a << 5);					// fcmp a,b
		s.from.push_back(Bcond(VS));
		CRValue(MI, GT);
		StoreCompare(cr);
		W(G_CR + field);
		st.fprf = -1;
		EndSlow();
	}

	// Branches

	bool MayBeIdle(u32 target);
	void OtherLoop(u32 from, u32 target);
	void Branch();
	void BranchConditional(int where);						// 0 = bc, 1 = bclr, 2 = bcctr

	bool Integer31();
	bool Float();
	void CRLogic(u32 sub);
	void Instruction();
	void EmitStubs();

	const u32 *source;
	u32 sourceBefore;
};

// Cheap test at translation time for WatchBackwardBranch(): short loops of instructions IsIdleLoop() accepts
bool Compiler::MayBeIdle(u32 target)
{
	if (target > pc || !(BO & 0x04) || LKBIT)
		return false;
	const u32 n = (pc - target) / 4;
	if (n > 8 || n > index + sourceBefore)
		return false;
	const u32 *body = source + (int) index - (int) n;
	for (u32 i = 0; i < n; i++)
	{
		const u32 w = body[i];
		switch (w >> 26)
		{
		case 10: case 11: case 14: case 15: case 21: case 28: case 32: case 34: case 40: case 42:
			break;
		case 13:
			if (n != 1)
				return false;
			break;
		case 31:
		{
			const u32 sub = (w >> 1) & 0x3FF;
			if (sub != 0 && sub != 32 && sub != 954 && sub != 922 && sub != 339)
				return false;
			break;
		}
		default:
			return false;
		}
	}
	return true;
}

// Any other backward branch ends the row of passes that WatchBackwardBranch() counts
void Compiler::OtherLoop(u32 from, u32 target)
{
	if (target <= from)
	{
		MovImm(1, from);
		Str(1, 19, PPC_OFS(idle_loop_pc));
	}
}

void Compiler::Branch()
{
	u32 target = op & 0x3FFFFFC;
	if (target & 0x2000000)
		target |= 0xFC000000;
	if (!AABIT)
		target += pc;
	if (LKBIT)
		MovImm(W(G_LR), pc + 4);
	WriteBack(st);
	if (target == pc && !LKBIT)								// "b ."
	{
		MovImm(0, op); MovImm(1, pc); MovImm(2, target); MovImm(3, count - index);
		Bl(stubWatch);
		ExitTo(target, 0);
	}
	else
		ExitTo(target, count - index - 1);
	ended = true;
}

void Compiler::BranchConditional(int where)
{
	const u32 bo = BO, bi = BI;
	const bool useCTR = !(bo & 0x04), useCR = !(bo & 0x10);
	u32 target = 0;
	if (where == 0)
		target = (u32) (SIMM16 & ~3) + (AABIT ? 0 : pc);

	int crHost = -1, ctrHost = -1;
	const int field = bi / 4, bit = 3 - bi % 4;
	const bool onFlags = useCR && !useCTR && flagsCR == field && bit != 0;
	if (useCR && !onFlags)
		crHost = R(G_CR + field);
	if (useCTR)
	{
		ctrHost = RW(G_CTR);
		I(0x51000400 | ctrHost << 5 | ctrHost);				// sub ctr,ctr,#1
	}
	if (where)
		AndImm(4, R(where == 1 ? G_LR : G_CTR), ~3u, 3);
	if (LKBIT)
		MovImm(W(G_LR), pc + 4);

	const bool idle = where == 0 && MayBeIdle(target);
	const u32 left = count - index - 1;
	if (!useCR && !useCTR)									// always taken
	{
		WriteBack(st);
		if (where)
			ExitIndirect(left);
		else if (idle)
		{
			MovImm(0, op); MovImm(1, pc); MovImm(2, target); MovImm(3, count - index);
			Bl(stubWatch);
			ExitTo(target, 0);
		}
		else
		{
			OtherLoop(pc, target);
			ExitTo(target, left);
		}
		ended = true;
		return;
	}

	stubs.push_back(Stub{ where ? STUB_INDIRECT : idle ? STUB_WATCH : STUB_EXIT, {}, nullptr, st, st, op, pc, target,
		idle ? count - index : left });
	Stub &s = stubs.back();
	const bool wantSet = (bo & 0x08) != 0;
	u32 *skip = nullptr;
	if (useCTR)
	{
		const bool onZero = (bo & 0x02) != 0;
		if (useCR)
			skip = onZero ? Cbnz(ctrHost) : Cbz(ctrHost);
		else
			s.from.push_back(onZero ? Cbz(ctrHost) : Cbnz(ctrHost));
	}
	if (onFlags)
	{
		Cond c = bit == 1 ? EQ : bit == 2 ? GT : LT;
		if (!flagsSigned && !flagsFloat)
			c = bit == 1 ? EQ : bit == 2 ? HI : CC;
		s.from.push_back(Bcond(wantSet ? c : (Cond) (c ^ 1)));
	}
	else if (useCR)
		s.from.push_back(Tb(wantSet, crHost, bit));
	if (skip)
		Patch(skip, p);
}

void Compiler::CRLogic(u32 sub)
{
	const int d = RT, a = RA, b = RB;
	const int fd = G_CR + d / 4, bd = 3 - d % 4;
	flagsCR = flagsCR == d / 4 ? -1 : flagsCR;
	if (a == b && a == d && (sub == 193 || sub == 289))		// crclr, crset
	{
		const int cr = RW(fd);
		if (sub == 193)	AndImm(cr, cr, ~(1u << bd), 3);
		else			OrrImm(cr, cr, 1u << bd, 3);
		return;
	}
	Ubfx(1, R(G_CR + a / 4), 3 - a % 4, 1);
	Ubfx(2, R(G_CR + b / 4), 3 - b % 4, 1);
	switch (sub)
	{
	case 257:	And(1, 1, 2); break;	// crand
	case 129:	Bic(1, 1, 2); break;	// crandc
	case 289:	Eon(1, 1, 2); break;	// creqv
	case 225:	And(1, 1, 2); Orn(1, WZR, 1); break;	// crnand
	case 33:	Orr(1, 1, 2); Orn(1, WZR, 1); break;	// crnor
	case 449:	Orr(1, 1, 2); break;	// cror
	case 417:	Orn(1, 1, 2); break;	// crorc
	case 193:	Eor(1, 1, 2); break;	// crxor
	}
	Bfi(RW(fd), 1, bd, 1);
}

// Returns false if the interpreter's handler has to do it
bool Compiler::Integer31()
{
	const u32 sub = (op >> 1) & 0x3FF;
	const int t = RT, a = RA, b = RB;
	if (OEBIT)
	{
		switch (sub & 0x1FF)	// overflow is rare enough to be left to the handler
		{
		case 266: case 10: case 138: case 234: case 202: case 491: case 459: case 235: case 104: case 40: case 8:
		case 136: case 232: case 200:
			return false;
		}
	}
	int result = -1;
	switch (sub)
	{
	case 266: { const int x = R(a), y = R(b); result = W(t); Add(result, x, y); break; }
	case 40:  { const int x = R(a), y = R(b); result = W(t); Sub(result, y, x); break; }
	case 10:  { const int x = R(a), y = R(b); result = W(t); Adds(result, x, y); flagsCR = -1; CarryFromFlags(); break; }
	case 8:   { const int x = R(a), y = R(b); result = W(t); Subs(result, y, x); flagsCR = -1; CarryFromFlags(); break; }
	case 138: { const int x = R(a), y = R(b); flagsCR = -1; CarryToFlags(); result = W(t); Adcs(result, x, y); CarryFromFlags(); break; }
	case 136: { const int x = R(a), y = R(b); flagsCR = -1; CarryToFlags(); result = W(t); Sbcs(result, y, x); CarryFromFlags(); break; }
	case 202: { const int x = R(a); flagsCR = -1; CarryToFlags(); result = W(t); Adcs(result, x, WZR); CarryFromFlags(); break; }
	case 200: { const int x = R(a); flagsCR = -1; CarryToFlags(); result = W(t); Sbcs(result, WZR, x); CarryFromFlags(); break; }
	case 234: { const int x = R(a); flagsCR = -1; CarryToFlags(); result = W(t); Sbcs(result, x, WZR); CarryFromFlags(); break; }
	case 232: { const int x = R(a); flagsCR = -1; Orn(2, WZR, x); CarryToFlags(); result = W(t); Sbcs(result, 2, WZR); CarryFromFlags(); break; }
	case 104: { const int x = R(a); result = W(t); Sub(result, WZR, x); break; }
	case 235: { const int x = R(a), y = R(b); result = W(t); RRR(0x1B007C00, result, x, y); break; }
	case 75:  { const int x = R(a), y = R(b); result = W(t); RRR(0x9B207C00, result, x, y); I(0xD360FC00 | result << 5 | result); break; }
	case 11:  { const int x = R(a), y = R(b); result = W(t); RRR(0x9BA07C00, result, x, y); I(0xD360FC00 | result << 5 | result); break; }
	case 459: { const int x = R(a), y = R(b); result = W(t); RRR(0x1AC00800, result, x, y); break; }
	case 491:
	{
		const int x = R(a), y = R(b);
		result = AllocG(t, false);
		if (RCBIT) { R(G_XER); AllocG(G_CR, false); }
		Stub &s = BeginSlow();
		I(0x11000401 | y << 5);								// add w1,y,#1: divisors 0 and -1 are special
		CmpImm(1, 1, 3);
		s.from.push_back(Bcond(LS));
		RRR(0x1AC00C00, result, x, y);
		W(t);
		if (RCBIT)
			Record(result);
		EndSlow();
		return true;
	}
	case 28:  { const int x = R(t), y = R(b); result = W(a); And(result, x, y); break; }
	case 60:  { const int x = R(t), y = R(b); result = W(a); Bic(result, x, y); break; }
	case 444: { const int x = R(t), y = R(b); result = W(a); if (x == y) Mov(result, x); else Orr(result, x, y); break; }
	case 412: { const int x = R(t), y = R(b); result = W(a); Orn(result, x, y); break; }
	case 316: { const int x = R(t), y = R(b); result = W(a); Eor(result, x, y); break; }
	case 284: { const int x = R(t), y = R(b); result = W(a); Eon(result, x, y); break; }
	case 476: { const int x = R(t), y = R(b); result = W(a); And(1, x, y); Orn(result, WZR, 1); break; }
	case 124: { const int x = R(t), y = R(b); result = W(a); Orr(1, x, y); Orn(result, WZR, 1); break; }
	case 24: case 536:										// slw, srw: by 0-63
	{
		const int x = R(t), y = R(b);
		result = W(a);
		Ubfx(1, y, 0, 6);
		Mov(2, x);											// clears the upper half
		if (x == 2) I(0x2A0203E2);
		RRR(sub == 24 ? 0x9AC02000 : 0x9AC02400, 2, 2, 1);	// lsl, lsr x2,x2,x1
		Mov(result, 2);
		break;
	}
	case 792:												// sraw
	{
		const int x = R(t), y = R(b);
		result = W(a);
		Ubfx(1, y, 0, 6);
		RR(0x93407C00, 0, x);								// sxtw x0,x
		RRR(0x9AC02800, 2, 0, 1);							// asr x2,x0,x1
		RRR(0x9AC02000, 3, 2, 1);							// lsl x3,x2,x1
		RRR(0xEB000000, WZR, 3, 0);							// cmp x3,x0: did it lose ones?
		flagsCR = -1;
		Cset(1, NE);
		AndLsr(1, 1, 0, 31);								// only for negative values
		Bfi(RW(G_XER), 1, 29, 1);
		Mov(result, 2);
		break;
	}
	case 824:												// srawi
	{
		const int x = R(t), sh = SH;
		if (sh)
		{
			TstImm(x, (1u << sh) - 1, 3);
			flagsCR = -1;
			Cset(1, NE);
			AndLsr(1, 1, x, 31);
		}
		else
			Mov(1, WZR);
		result = W(a);
		if (sh)	AsrImm(result, x, sh);
		else	Mov(result, x);
		Bfi(RW(G_XER), 1, 29, 1);
		break;
	}
	case 26:  { const int x = R(t); result = W(a); Clz(result, x); break; }
	case 954: { const int x = R(t); result = W(a); Sxtb(result, x); break; }
	case 922: { const int x = R(t); result = W(a); Sxth(result, x); break; }
	case 0: case 32:
	{
		const int x = R(a), y = R(b);
		R(G_XER); AllocG(G_CR + CRFD, false);
		Cmp(x, y);
		SetCRFromFlags(CRFD, sub == 0);
		return true;
	}

	case 87:  Load(LBZ, true, false); return true;
	case 119: Load(LBZ, true, true); return true;
	case 279: Load(LHZ, true, false); return true;
	case 311: Load(LHZ, true, true); return true;
	case 343: Load(LHA, true, false); return true;
	case 375: Load(LHA, true, true); return true;
	case 23:  Load(LWZ, true, false); return true;
	case 55:  Load(LWZ, true, true); return true;
	case 790: Load(LHBR, true, false); return true;
	case 534: Load(LWBR, true, false); return true;
	case 535: Load(LFS, true, false); return true;
	case 567: Load(LFS, true, true); return true;
	case 599: Load(LFD, true, false); return true;
	case 631: Load(LFD, true, true); return true;
	case 215: Store(STB, true, false); return true;
	case 247: Store(STB, true, true); return true;
	case 407: Store(STH, true, false); return true;
	case 439: Store(STH, true, true); return true;
	case 151: Store(STW, true, false); return true;
	case 183: Store(STW, true, true); return true;
	case 918: Store(STHBR, true, false); return true;
	case 662: Store(STWBR, true, false); return true;
	case 663: Store(STFS, true, false); return true;
	case 695: Store(STFS, true, true); return true;
	case 727: Store(STFD, true, false); return true;
	case 759: Store(STFD, true, true); return true;
	case 983: Store(STFIW, true, false); return true;

	// Caches and ordering are not emulated
	case 86: case 470: case 54: case 278: case 246: case 1014: case 758: case 854: case 982: case 598: case 306:
	case 370: case 566:
		return true;

	case 339:												// mfspr
		switch (SPR)
		{
		case SPR_LR:	{ const int x = R(G_LR); Mov(W(t), x); return true; }
		case SPR_CTR:	{ const int x = R(G_CTR); Mov(W(t), x); return true; }
		case SPR_XER:	{ const int x = R(G_XER); Mov(W(t), x); return true; }
		case SPR_SRR0:	Ldr(W(t), 19, PPC_OFS(srr0)); return true;
		case SPR_SRR1:	Ldr(W(t), 19, PPC_OFS(srr1)); return true;
		case SPR_SPRG0: case SPR_SPRG1: case SPR_SPRG2: case SPR_SPRG3:
			Ldr(W(t), 19, PPC_OFS(sprg) + 4 * (SPR - SPR_SPRG0)); return true;
		}
		return false;
	case 467:												// mtspr
		switch (SPR)
		{
		case SPR_LR:	{ const int x = R(t); Mov(W(G_LR), x); return true; }
		case SPR_CTR:	{ const int x = R(t); Mov(W(G_CTR), x); return true; }
		case SPR_XER:	{ const int x = R(t); Mov(W(G_XER), x); return true; }
		case SPR_SRR0:	Str(R(t), 19, PPC_OFS(srr0)); return true;
		case SPR_SRR1:	Str(R(t), 19, PPC_OFS(srr1)); return true;
		case SPR_SPRG0: case SPR_SPRG1: case SPR_SPRG2: case SPR_SPRG3:
			Str(R(t), 19, PPC_OFS(sprg) + 4 * (SPR - SPR_SPRG0)); return true;
		}
		return false;
	case 83:												// mfmsr
		Ldr(W(t), 19, PPC_OFS(msr));
		return true;
	case 19:												// mfcr
		Mov(1, WZR);
		for (int f = 0; f < 8; f++)
			OrrLsl(1, 1, R(G_CR + f), 28 - 4 * f);
		Mov(W(t), 1);
		return true;
	case 144:												// mtcrf
	{
		const int x = R(t);
		for (int f = 0; f < 8; f++)
			if (FXM & (0x80 >> f))
				Ubfx(W(G_CR + f), x, 28 - 4 * f, 4);
		flagsCR = -1;
		return true;
	}
	default:
		return false;
	}
	if (RCBIT)
		Record(result);
	return true;
}

bool Compiler::Float()
{
	const bool single = (op >> 26) == 59;
	const u32 sub = (op >> 1) & 0x3FF;
	switch (sub & 0x1F)
	{
	case 25:	FloatOp(FMUL, single); return true;
	case 28:	FloatOp(FMSUB, single); return true;
	case 29:	FloatOp(FMADD, single); return true;
	case 30:	FloatOp(FNMSUB, single); return true;
	case 31:	FloatOp(FNMADD, single); return true;
	case 23:	if (single) return false; FloatSelect(); return true;
	}
	switch (sub)
	{
	case 18:	FloatOp(FDIV, single); return true;
	case 20:	FloatOp(FSUB, single); return true;
	case 21:	FloatOp(FADD, single); return true;
	case 22:	FloatOp(FSQRT, single); return true;
	case 24:	if (!single) return false; FloatOp(FRES, false); return true;
	}
	if (single)
		return false;
	switch (sub)
	{
	case 0:		FloatCompare(); return true;
	case 32:	FloatCompare(); return true;
	case 12:	FloatOp(FRSP, true); return true;
	case 14:	if (RCBIT) return false; FloatToIntRounded(); return true;
	case 15:	FloatToInt(); return true;
	case 64:	return MoveFromFPSCR();
	case 26:	FloatOp(FRSQRTE, false); return true;
	case 72:	FloatMove(0); return true;
	case 40:	FloatMove(1); return true;
	case 264:	FloatMove(2); return true;
	case 136:	FloatMove(3); return true;
	}
	return false;
}

static bool EndsBlock(u32 op)		// the handler changes the event schedule or the mode: back to the dispatcher
{
	const u32 sub = (op >> 1) & 0x3FF;
	switch (op >> 26)
	{
	case 17:	return true;							// sc
	case 19:	return sub == 50;						// rfi
	case 31:	return sub == 146 || (sub == 467 && SPR != SPR_LR && SPR != SPR_CTR && SPR != SPR_XER && SPR != SPR_SRR0 &&
					SPR != SPR_SRR1 && !(SPR >= SPR_SPRG0 && SPR <= SPR_SPRG3));	// mtmsr, mtspr
	}
	return false;
}

static bool AlwaysBranches(u32 op)
{
	const u32 sub = (op >> 1) & 0x3FF;
	return (op >> 26) == 18 || (((op >> 26) == 16 || ((op >> 26) == 19 && (sub == 16 || sub == 528))) && (BO & 0x14) == 0x14);
}

void Compiler::Instruction()
{
	const int t = RT, a = RA;
	switch (op >> 26)
	{
	case 3:		Trap(); return;
	case 7:		{ const int x = R(a); MovImm(1, (u32) SIMM16); RRR(0x1B007C00, W(t), x, 1); return; }
	case 8:													// subfic
	{
		const int x = R(a);
		MovImm(1, (u32) SIMM16);
		Subs(W(t), 1, x);
		flagsCR = -1;
		CarryFromFlags();
		return;
	}
	case 10: case 11:
	{
		const int x = R(a);
		R(G_XER); AllocG(G_CR + CRFD, false);
		CmpImm(x, (op >> 26) == 11 ? (u32) SIMM16 : UIMM16, 3);
		SetCRFromFlags(CRFD, (op >> 26) == 11);
		return;
	}
	case 12: case 13:										// addic, addic.
	{
		const int x = R(a);
		MovImm(1, (u32) SIMM16);
		const int d = W(t);
		Adds(d, x, 1);
		flagsCR = -1;
		CarryFromFlags();
		if ((op >> 26) == 13)
			Record(d);
		return;
	}
	case 14: case 15:
	{
		const u32 imm = (op >> 26) == 15 ? UIMM16 << 16 : (u32) SIMM16;
		if (a)	{ const int x = R(a); AddImm(W(t), x, imm, 3); }
		else	MovImm(W(t), imm);
		return;
	}
	case 16:	BranchConditional(0); return;
	case 18:	Branch(); return;
	case 19:
	{
		const u32 sub = (op >> 1) & 0x3FF;
		switch (sub)
		{
		case 16:	BranchConditional(1); return;
		case 528:	BranchConditional(2); return;
		case 150:	return;									// isync
		case 0:
		{
			const int x = R(G_CR + (a >> 2));
			Mov(W(G_CR + (t >> 2)), x);
			if (flagsCR == t >> 2)
				flagsCR = -1;
			return;
		}
		case 257: case 129: case 289: case 225: case 33: case 449: case 417: case 193:
			CRLogic(sub);
			return;
		}
		break;
	}
	case 20:												// rlwimi
	{
		const u32 mask = GET_ROTATE_MASK(MB, ME);
		const int x = R(t);
		RorImm(1, x, (32 - SH) & 31);
		int d;
		if (mask == 0xFFFFFFFFu)
			Mov(d = W(a), 1);
		else
		{
			d = RW(a);
			AndImm(1, 1, mask, 3);
			AndImm(2, d, ~mask, 3);
			Orr(d, 1, 2);
		}
		if (RCBIT)
			Record(d);
		return;
	}
	case 21:												// rlwinm
	{
		const u32 mask = GET_ROTATE_MASK(MB, ME), sh = SH;
		const int x = R(t);
		const int d = W(a);
		const u32 low = sh ? 0xFFFFFFFFu << sh : 0xFFFFFFFFu;
		if (mask == 0xFFFFFFFFu)
			RorImm(d, x, (32 - sh) & 31);
		else if (sh == 0)
			AndImm(d, x, mask, 3);
		else if (mask == low)								// slwi
			I(0x53000000 | (32 - sh) << 16 | (31 - sh) << 10 | x << 5 | d);
		else if (mask == ~low)								// srwi by 32 - sh
			LsrImm(d, x, 32 - sh);
		else if (ME == 31 && MB >= 32 - sh)					// extrwi
			Ubfx(d, x, 32 - sh, 32 - MB);
		else
		{
			RorImm(1, x, 32 - sh);
			AndImm(d, 1, mask, 3);
		}
		if (RCBIT)
			Record(d);
		return;
	}
	case 23:												// rlwnm
	{
		const u32 mask = GET_ROTATE_MASK(MB, ME);
		const int x = R(t), y = R(RB);
		const int d = W(a);
		Sub(1, WZR, y);
		RRR(0x1AC02C00, 1, x, 1);							// rorv
		if (mask == 0xFFFFFFFFu)	Mov(d, 1);
		else						AndImm(d, 1, mask, 3);
		if (RCBIT)
			Record(d);
		return;
	}
	case 24: case 25: case 26: case 27:
	{
		const u32 imm = ((op >> 26) & 1) ? UIMM16 << 16 : UIMM16;
		if (imm == 0 && t == a)
			return;
		const int x = R(t);
		const int d = W(a);
		if (imm == 0)				Mov(d, x);
		else if ((op >> 26) < 26)	OrrImm(d, x, imm, 3);
		else						EorImm(d, x, imm, 3);
		return;
	}
	case 28: case 29:
	{
		const u32 imm = (op >> 26) == 29 ? UIMM16 << 16 : UIMM16;
		const int x = R(t);
		const int d = W(a);
		if (imm)	AndImm(d, x, imm, 3);
		else		Mov(d, WZR);
		Record(d);
		return;
	}
	case 31:	if (Integer31()) return; break;
	case 32:	Load(LWZ, false, false); return;
	case 33:	Load(LWZ, false, true); return;
	case 34:	Load(LBZ, false, false); return;
	case 35:	Load(LBZ, false, true); return;
	case 36:	Store(STW, false, false); return;
	case 37:	Store(STW, false, true); return;
	case 38:	Store(STB, false, false); return;
	case 39:	Store(STB, false, true); return;
	case 40:	Load(LHZ, false, false); return;
	case 41:	Load(LHZ, false, true); return;
	case 42:	Load(LHA, false, false); return;
	case 43:	Load(LHA, false, true); return;
	case 44:	Store(STH, false, false); return;
	case 45:	Store(STH, false, true); return;
	case 46:	Multiple(false); return;
	case 47:	Multiple(true); return;
	case 48:	Load(LFS, false, false); return;
	case 49:	Load(LFS, false, true); return;
	case 50:	Load(LFD, false, false); return;
	case 51:	Load(LFD, false, true); return;
	case 52:	Store(STFS, false, false); return;
	case 53:	Store(STFS, false, true); return;
	case 54:	Store(STFD, false, false); return;
	case 55:	Store(STFD, false, true); return;
	case 59: case 63:	if (Float()) return; break;
	}
	Handler(EndsBlock(op));
}

void Compiler::EmitStubs()
{
	for (Stub &s : stubs)
	{
		for (u32 *from : s.from)
			Patch(from, p);
		if (s.cold != COLD_NONE)
		{
			std::vector<u32 *> slow;
			switch (s.cold)
			{
			case COLD_ROM:		ColdROM(s, slow); break;
			case COLD_NAN:		ColdNaN(s, slow); break;
			case COLD_COMPARE:	ColdCompare(s, slow); break;
			default:			ColdRound(s, slow); break;
			}
			B(s.back);
			for (u32 *from : slow)
				Patch(from, p);
		}
		WriteBack(s.pre);
		switch (s.kind)
		{
		case STUB_SLOW:
			CallHandler(stubHandler, s.op, s.pc, s.left);
			Reload(s.post);
			B(s.back);
			break;
		case STUB_EXIT:
			OtherLoop(s.pc, s.target);
			ExitTo(s.target, s.left);
			break;
		case STUB_INDIRECT:
			ExitIndirect(s.left);
			break;
		case STUB_WATCH:
			MovImm(0, s.op); MovImm(1, s.pc); MovImm(2, s.target); MovImm(3, s.left);
			Bl(stubWatch);
			ExitTo(s.target, 0);
			break;
		}
	}
}

void Compiler::Compile(u32 startPC, const u32 *src, u32 before, u32 available, Block *out)
{
	source = src;
	sourceBefore = before;
	for (u32 limit = std::min<u32>(available, MAX_BLOCK); ; limit /= 2)
	{
		count = 0;
		while (count < limit)
		{
			const u32 w = src[count++];
			if (AlwaysBranches(w) || EndsBlock(w))
				break;
		}
		p = codePtr;
		tooFar = ended = false;
		tick = 0;
		flagsCR = -1;
		flagsSigned = flagsFloat = false;
		stubs.clear();
		exits.clear();
		ForgetAll();

		I(count);											// read by the dispatcher, in front of the entry
		u32 *entry = p;
		I(0x71000000 | count << 10 | 21 << 5 | 21);			// subs w21,w21,#count
		u32 *bail = Bcond(LE);
		for (index = 0; index < count; index++)
		{
			op = src[index];
			pc = startPC + 4 * index;
			tick++;
			Instruction();
		}
		if (!ended)
		{
			WriteBack(st);
			ExitTo(startPC + 4 * count, 0);
		}
		EmitStubs();
		Patch(bail, p);
		I(0x11000000 | count << 10 | 21 << 5 | 21);			// add w21,w21,#count
		u32 *invalid = p;
		MovImm(1, startPC);
		B(stubExit);
		if (tooFar)
			continue;

		FlushICache(codePtr, p);
		*out = Block{ startPC, count, entry, invalid, true };
		codePtr = p;
		for (const auto &e : exits)
		{
			const u32 at = e.first + 0x800000;
			if (at < 0x1000000 && table[at >> 2])
				PatchLive(e.second, code + table[at >> 2] / 4);
			else
				openExits[e.first].push_back(e.second);
		}
		return;
	}
}

/******************************************************************************
 Blocks
******************************************************************************/

static Compiler compiler;

static inline u32 TableIndex(u32 pc)	{ return (pc + 0x800000) >> 2; }
static inline bool InTable(u32 pc)		{ return pc + 0x800000 < 0x1000000; }

static void EmitCommonStubs()
{
	Asm a;
	a.p = code;
	a.I(0);													// offset 0 means "no block"

	// int enter(const u32 *entry, int budget)
	enter = (int (*)(const u32 *, int)) a.p;
	a.I(0xA9B97BFD);										// stp x29,x30,[sp,#-112]!
	a.I(0x910003FD);										// mov x29,sp
	a.I(0xA90153F3);										// stp x19,x20,[sp,#16]
	a.I(0xA9025BF5);										// stp x21,x22,[sp,#32]
	a.I(0xA90363F7);										// stp x23,x24,[sp,#48]
	a.I(0xA9046BF9);										// stp x25,x26,[sp,#64]
	a.I(0xA90573FB);										// stp x27,x28,[sp,#80]
	a.MovPtr(19, &ppc);
	a.MovPtr(20, ppc_saved_fast_ram);
	a.Mov(21, 1);
	a.MovPtr(22, table);
	a.MovPtr(23, lines);
	a.MovPtr(24, code);
	a.I(0xD61F0000);										// br x0

	// Leave: next address in w1, cycles in w21
	stubExit = a.p;
	a.Str(1, 19, PPC_OFS(npc));
	a.Ldr(2, 19, PPC_OFS(jit_guard));
	a.Add(2, 21, 2);
	a.Str(2, 19, PPC_OFS(icount));
	u32 *leave = a.p;										// npc and icount are up to date
	a.I(0xA94153F3);
	a.I(0xA9425BF5);
	a.I(0xA94363F7);
	a.I(0xA9446BF9);
	a.I(0xA94573FB);
	a.I(0xA8C77BFD);										// ldp x29,x30,[sp],#112
	a.I(0xD65F03C0);										// ret

	// Handler call: op in w0, its address in w1, instructions of the block from this one on in w2
	for (int end = 0; end < 2; end++)
	{
		(end ? stubHandlerEnd : stubHandler) = a.p;
		a.StrX(30, SP, 96);
		a.Ldr(3, 19, PPC_OFS(jit_guard));
		a.Add(2, 2, 21);
		a.Add(2, 2, 3);
		a.Str(2, 19, PPC_OFS(icount));
		a.Str(1, 19, PPC_OFS(pc));
		a.I(0x11001021);									// add w1,w1,#4
		a.Str(1, 19, PPC_OFS(npc));
		a.MovPtr(16, end ? (void *) HandlerEndCall : (void *) HandlerCall);
		a.I(0xD63F0200);									// blr x16
		a.LdrX(30, SP, 96);
		a.Patch(a.Cbnz(0), leave);
		a.I(0xD65F03C0);
	}

	// Idle loop check: op in w0, its address in w1, target in w2, instructions from this one on in w3
	stubWatch = a.p;
	a.StrX(30, SP, 96);
	a.Ldr(4, 19, PPC_OFS(jit_guard));
	a.Add(3, 3, 21);
	a.Add(3, 3, 4);
	a.Str(3, 19, PPC_OFS(icount));
	a.MovPtr(16, (void *) WatchCall);
	a.I(0xD63F0200);
	a.LdrX(30, SP, 96);
	a.Patch(a.Tb(true, 0, 31), leave);
	a.Mov(21, 0);
	a.I(0xD65F03C0);

	FlushICache(code, a.p);
	blocksStart = codePtr = a.p;
}

static void FlushAll()
{
	for (const Block &b : blocks)
		table[TableIndex(b.pc)] = 0;
	for (const auto &l : lineBlocks)
		lines[l.first] = 0;
	blocks.clear();
	lineBlocks.clear();
	openExits.clear();
	oldEntries.clear();
	EmitCommonStubs();
	stats.flushes++;
	flushRequested = codeChanged = false;
}

static bool Allocate()
{
	if (code)
		return true;
	void *c = mmap(nullptr, CODE_BYTES, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
	void *t = mmap(nullptr, TABLE_ENTRIES * 4, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
	void *l = mmap(nullptr, RAM_BYTES >> LINE_SHIFT, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
	if (c == MAP_FAILED || t == MAP_FAILED || l == MAP_FAILED)
	{
		if (c != MAP_FAILED) munmap(c, CODE_BYTES);
		if (t != MAP_FAILED) munmap(t, TABLE_ENTRIES * 4);
		if (l != MAP_FAILED) munmap(l, RAM_BYTES >> LINE_SHIFT);
		return false;
	}
	code = (u32 *) c;
	codeEnd = code + CODE_BYTES / 4;
	table = (u32 *) t;
	lines = (UINT8 *) l;
	return true;
}

static void Release()
{
	if (!code)
		return;
	munmap(code, CODE_BYTES);
	munmap(table, TABLE_ENTRIES * 4);
	munmap(lines, RAM_BYTES >> LINE_SHIFT);
	code = nullptr;
	table = nullptr;
	lines = nullptr;
	blocks.clear();
	lineBlocks.clear();
	openExits.clear();
	oldEntries.clear();
}

// Entry of the block at pc, translated if needed; null if there is no code to translate
static const u32 *FindBlock(u32 pc)
{
	if (!InTable(pc) || (pc & 3))
		return nullptr;
	if (const u32 offset = table[TableIndex(pc)])
		return code + offset / 4;

	const PPC_FETCH_REGION *region = ppc.fetch;
	while (region->ptr && !(region->start <= pc && pc <= region->end))
		region++;
	if (!region->ptr)
		return nullptr;
	if ((size_t) (codeEnd - codePtr) * 4 < CODE_RESERVE)
		FlushAll();

	Block b;
	const u32 available = (region->end - pc) / 4 + 1;
	const u32 before = (pc - region->start) / 4;
	compiler.Compile(pc, &region->ptr[before], before, available, &b);
	const int id = (int) blocks.size();
	blocks.push_back(b);
	stats.blocks++;
	table[TableIndex(pc)] = (u32) (b.entry - code) * 4;
	if (pc < RAM_BYTES)
	{
		for (u32 l = pc >> LINE_SHIFT; l <= (pc + 4 * b.count - 1) >> LINE_SHIFT; l++)
		{
			lines[l] = 1;
			lineBlocks[l].push_back(id);
		}
	}

	auto patch = [&](std::unordered_map<u32, std::vector<u32 *>> &from)
	{
		const auto it = from.find(pc);
		if (it == from.end())
			return;
		for (u32 *at : it->second)
			PatchLive(at, b.entry);
		from.erase(it);
	};
	patch(openExits);
	patch(oldEntries);
	return b.entry;
}

// A word of main RAM has a new value
static void WordChanged(u32 addr)
{
	const auto it = lineBlocks.find(addr >> LINE_SHIFT);
	if (it == lineBlocks.end())
		return;
	std::vector<int> &ids = it->second;
	for (size_t i = 0; i < ids.size(); )
	{
		Block &b = blocks[ids[i]];
		if (b.live && addr - b.pc < 4 * b.count)
		{
			b.live = false;
			table[TableIndex(b.pc)] = 0;
			PatchLive(b.entry, b.invalidStub);				// everything that jumps here now asks for the new code
			oldEntries[b.pc].push_back(b.entry);
			codeChanged = true;
			stats.invalidated++;
		}
		if (!b.live)
		{
			ids[i] = ids.back();
			ids.pop_back();
		}
		else
			i++;
	}
	if (ids.empty())
	{
		lines[addr >> LINE_SHIFT] = 0;
		lineBlocks.erase(it);
	}
}

// Bus of the interpreter's handlers and of the DMA devices while the recompiler is used: finds writes to translated code
class WatchedBus final : public IBus
{
public:
	IBus *real = nullptr;

	UINT8	Read8(UINT32 a) override		{ return real->Read8(a); }
	UINT16	Read16(UINT32 a) override		{ return real->Read16(a); }
	UINT32	Read32(UINT32 a) override		{ return active && !(a & ~0x7FFFFCu) ? *(u32 *) (ppc_saved_fast_ram + a) : real->Read32(a); }
	UINT64	Read64(UINT32 a) override		{ return real->Read64(a); }
	UINT8	IORead8(UINT32 a) override		{ return real->IORead8(a); }
	void	IOWrite8(UINT32 a, UINT8 d) override	{ real->IOWrite8(a, d); }
	void	Write8(UINT32 a, UINT8 d) override		{ Watch(a, 1, [&] { real->Write8(a, d); }); }
	void	Write16(UINT32 a, UINT16 d) override	{ Watch(a, 2, [&] { real->Write16(a, d); }); }
	void	Write32(UINT32 a, UINT32 d) override	{ Watch(a, 4, [&] { real->Write32(a, d); }); }
	void	Write64(UINT32 a, UINT64 d) override	{ Watch(a, 8, [&] { real->Write64(a, d); }); }

private:
	template <class F> static inline void Watch(UINT32 a, UINT32 bytes, F write)
	{
		const u32 last = a + bytes - 1;
		if (__builtin_expect(!active || a >= RAM_BYTES || last >= RAM_BYTES || !(lines[a >> LINE_SHIFT] | lines[last >> LINE_SHIFT]), 1))
		{
			write();
			return;
		}
		const u32 first = a & ~3u;
		const int n = (int) ((last & ~3u) - first) / 4 + 1;
		u32 old[3];
		memcpy(old, ppc_saved_fast_ram + first, 4 * n);
		write();
		for (int i = 0; i < n; i++)
			if (memcmp(&old[i], ppc_saved_fast_ram + first + 4 * i, 4))
				WordChanged(first + 4 * i);
	}
};

static WatchedBus watchedBus;

// Runs instructions up to and including the one at which the next event happens
static void InterpretToEvent()
{
	const int stop = ppc.jit_guard > 0 ? ppc.jit_guard - 1 : 0;
	ppc_change_pc(ppc.npc);
	while (ppc.icount > stop && !ppc.fatalError)
	{
		ppc.pc = ppc.npc;
		const u32 op = *ppc.op++;
		ppc.npc = ppc.pc + 4;
		Interpret(op);
		ppc.icount--;
		stats.interpreted++;
		if (ppc.icount == ppc.dec_trigger_cycle)
		{
			ppc.interrupt_pending |= 0x2;
			ppc603_check_interrupts();
			break;
		}
		if (EndsBlock(op))									// the schedule may be different now
			break;
	}
}

static void Run()
{
	if (flushRequested)
		FlushAll();
	while (ppc.icount > 0 && !ppc.fatalError)
	{
		codeChanged = false;
		const int trigger = ppc.dec_trigger_cycle;
		ppc.jit_guard = trigger >= 0 && trigger < ppc.icount ? trigger + 1 : 0;
		const u32 *entry = FindBlock(ppc.npc);
		if (entry && ppc.icount - ppc.jit_guard > (int) entry[-1])
			enter(entry, ppc.icount - ppc.jit_guard);
		else
		{
			SyncFPRF();
			InterpretToEvent();
		}
	}
	SyncFPRF();
}

}	// ppcjit

/******************************************************************************
 Interface
******************************************************************************/

bool ppc_set_jit(bool enable)
{
	if (ppcjit::active)
	{
		const PPC_JIT_STATS &s = ppcjit::stats;
		InfoLog("PowerPC recompiler: %llu instructions, %.2f%% interpreted, %.2f%% handler calls, %llu blocks, %llu dropped, %llu flushes",
			s.executed, 100.0 * s.interpreted / (s.executed + 1), 100.0 * s.handlers / (s.executed + 1), s.blocks, s.invalidated, s.flushes);
	}
	ppcjit::stats = PPC_JIT_STATS{};
	ppcjit::active = enable && ppc_saved_fast_ram && ppcjit::Allocate();
	if (!ppcjit::active)
		ppcjit::Release();
	ppcjit::flushRequested = true;
	ppc_jit_enabled = ppcjit::active;
	// Handlers have to go through the bus, where writes to translated code are noticed
	ppc_fast_ram = ppcjit::active ? nullptr : ppc_saved_fast_ram;
	if (ppcjit::active && Bus != &ppcjit::watchedBus)
	{
		ppcjit::watchedBus.real = Bus;
		Bus = &ppcjit::watchedBus;
	}
	else if (!ppcjit::active && Bus == &ppcjit::watchedBus)
		Bus = ppcjit::watchedBus.real;
	return ppcjit::active;
}

IBus *ppc_watched_bus(IBus *bus)
{
	ppcjit::watchedBus.real = bus;
	return &ppcjit::watchedBus;
}

// Main RAM or program ROM may have new contents
static void ppc_jit_flush(void)
{
	ppcjit::flushRequested = true;
}

void ppc_get_jit_stats(PPC_JIT_STATS *out)
{
	*out = ppcjit::stats;
}

// Same frame as ppc_execute()
static int ppc_jit_execute(int cycles)
{
	ppc.cur_cycles = cycles;
	ppc.icount = cycles;
	ppc.tb_base_icount = cycles + ppc.timer_frac;
	ppc.dec_base_icount = cycles + ppc.timer_frac;

	if ((UINT32)(ppc.dec_base_icount / ppc.timer_ratio) > DEC)
		ppc.dec_trigger_cycle = ppc.dec_base_icount - ((1 + DEC) * ppc.timer_ratio);
	else
		ppc.dec_trigger_cycle = 0x7fffffff;

	ppc_change_pc(ppc.npc);
	ppc603_check_interrupts();
	ppcjit::Run();

	ppc.timer_frac = ((ppc.tb_base_icount - ppc.icount) % ppc.timer_ratio);
	ppc.tb += ((ppc.tb_base_icount - ppc.icount) / ppc.timer_ratio);
	DEC -= ((ppc.dec_base_icount - ppc.icount) / ppc.timer_ratio);

	const int executed = cycles - ppc.icount;
	ppcjit::stats.executed += executed;
	ppc.total_cycles += executed;
	ppc.cur_cycles = 0;
	ppc.icount = 0;
	ppc.tb_base_icount = 0;
	ppc.dec_base_icount = 0;
	return executed;
}
