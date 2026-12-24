/*
	Skips the time a game spends waiting for the next event.
	EmuCoreH, 2026-12-24

	A game that has finished its frame runs a short loop until an interrupt changes something in memory.
	The loop can be several blocks long, call functions and use the stack. When one pass of it leaves every
	register and every memory word as they were, all the following passes are the same, until the scheduler
	runs its next event. So those passes are not executed, only their cycles are counted.

	The result is exact: the cycle counter, the scheduler and the point where the event is noticed are
	the same as if every pass had been executed. That is why:
	- one pass is run here on a copy of the registers, and nothing is written to memory;
	- only main RAM and sound RAM can be read (they are changed by the CPU itself or by an event),
	  and only main RAM can be written, with the value that is already there;
	- the code of the loop is compared too, since a game can replace it.
*/
#include "build.h"
#if FEAT_SHREC != DYNAREC_NONE
#include "idle_skip.h"
#include "blockmanager.h"
#include "hw/sh4/sh4_if.h"
#include "hw/sh4/sh4_mem.h"
#include "hw/sh4/sh4_sched.h"
#include "hw/aica/aica_if.h"
#include "hw/mem/addrspace.h"
#include "cfg/option.h"

#include <xxhash.h>
#include <cstring>

namespace idleskip
{

// All the integer registers, from r0 to old_fpscr
constexpr size_t REGS_START = offsetof(Sh4Context, r);
constexpr size_t REGS_SIZE = offsetof(Sh4Context, CpuRunning) - REGS_START;

constexpr u32 MAX_WORDS = 24;
constexpr u32 MAX_BLOCKS = 16;		// different blocks
constexpr u32 MAX_STEPS = 48;		// executed blocks
constexpr u32 MAX_CYCLES = 1024;
constexpr u32 MAX_WAIT = 512;

struct Word
{
	const u32 *ptr;
	u32 value;
};

struct Code
{
	const u8 *ptr;
	u32 offset;
	u32 size;
};

struct Loop
{
	u32 pc = ~0u;
	u32 cycles = 0;			// of one pass. 0 if this isn't an idle loop
	u32 wordCount = 0;
	u32 codeCount = 0;
	u8 regs[REGS_SIZE];
	Word words[MAX_WORDS];
	Code code[MAX_BLOCKS];
	u8 codeCopy[512];
	// The blocks of the last passes. Something changes at nearly every event, so the same loop needs
	// many passes, and finding its blocks would take longer than running them.
	RuntimeBlockInfoPtr blocks[MAX_BLOCKS];
	u32 blockCount = 0;

	void forget() {
		while (blockCount > 0)
			blocks[--blockCount].reset();
	}
};

// Running a pass takes much longer than a time slice, so only what looks like an idle loop gets one:
// the registers must be as they were the last time a slice ended at this address
struct Candidate
{
	u32 pc = ~0u;
	u32 regs = 0;
	u32 wait = 0;			// times to let pass before the next attempt
	u32 backoff = 1;
};

static Loop loops[64];
static Candidate candidates[256];

// A pass takes about as long as this many time slices of a game that isn't waiting. It has to be earned: by the slices
// that go by, so that a game without idle loops loses next to nothing, and by the slices that were skipped.
constexpr int PASS_COST = 128;
constexpr int SLICE_GAIN = 8;
constexpr int MAX_CREDIT = 1024;
static int credit = MAX_CREDIT;

// One pass of a loop, executed on copies
class Pass
{
public:
	Pass(const Sh4Context& ctx, Loop& loop) : start(ctx), loop(loop) {
		memcpy(&regs, &ctx, sizeof(regs));
	}

	bool run();

private:
	bool step(const RuntimeBlockInfo& block);
	bool addCode(const RuntimeBlockInfo& block);
	const RuntimeBlockInfo *find(u32 pc);
	bool closed() const;

	u32& reg(const shil_param& param) {
		return *(u32 *)((u8 *)&regs + param.reg_offset());
	}
	static bool usable(const shil_param& param) {
		return param.is_null() || param.is_imm() || (param.is_r32i() && param._reg != reg_nextpc);
	}
	u32 value(const shil_param& param) {
		return param.is_null() ? 0 : param.is_imm() ? param._imm : reg(param);
	}
	int word(u32 addr, bool write);
	bool read(u32 addr, u32 size, u32& value);
	bool write(u32 addr, u32 size, u32 value);

	const Sh4Context& start;
	Loop& loop;
	alignas(Sh4Context) u8 regs[sizeof(Sh4Context)];
	u32 current[MAX_WORDS];		// the words as the pass has left them
	const RuntimeBlockInfo *blocks[MAX_BLOCKS];		// held by the loop
	u32 codeSize = 0;
};

int Pass::word(u32 addr, bool write)
{
	const u32 *ptr;
	if ((addr >> 29) == 7)
		return -1;
	if ((addr & 0x1C000000) == 0x0C000000)
		ptr = (const u32 *)&mem_b[addr & RAM_MASK & ~3];
	else if (!write && (addr & 0x1F800000) == 0x00800000)
		ptr = (const u32 *)&aica::aica_ram[addr & ARAM_MASK & ~3];
	else
		return -1;
	for (u32 i = 0; i < loop.wordCount; i++)
		if (loop.words[i].ptr == ptr)
			return i;
	if (loop.wordCount == MAX_WORDS)
		return -1;
	loop.words[loop.wordCount] = { ptr, *ptr };
	current[loop.wordCount] = *ptr;
	return loop.wordCount++;
}

bool Pass::read(u32 addr, u32 size, u32& value)
{
	if (addr & (size - 1))
		return false;
	int idx = word(addr, false);
	if (idx < 0)
		return false;
	const u32 v = current[idx] >> ((addr & 3) * 8);
	value = size == 1 ? (u32)(s32)(s8)v : size == 2 ? (u32)(s32)(s16)v : v;
	return true;
}

bool Pass::write(u32 addr, u32 size, u32 value)
{
	if (addr & (size - 1))
		return false;
	int idx = word(addr, true);
	if (idx < 0)
		return false;
	const u32 shift = (addr & 3) * 8;
	const u32 mask = (size == 4 ? ~0u : (1u << (size * 8)) - 1) << shift;
	current[idx] = (current[idx] & ~mask) | ((value << shift) & mask);
	return true;
}

bool Pass::addCode(const RuntimeBlockInfo& block)
{
	const u32 size = block.sh4_code_size;
	if (loop.codeCount == MAX_BLOCKS || codeSize + size > sizeof(loop.codeCopy))
		return false;
	const u8 *ptr = GetMemPtr(block.addr, size);
	// The game may have replaced the code since the block was compiled
	if (ptr == nullptr || XXH32(ptr, size, 7) != block.code_hash)
		return false;
	loop.code[loop.codeCount++] = { ptr, codeSize, size };
	memcpy(&loop.codeCopy[codeSize], ptr, size);
	codeSize += size;
	return true;
}

const RuntimeBlockInfo *Pass::find(u32 pc)
{
	for (u32 i = 0; i < loop.blockCount; i++)
		if (loop.blocks[i]->vaddr == pc)
			return loop.blocks[i].get();
	if (loop.blockCount == MAX_BLOCKS)
		return nullptr;
	RuntimeBlockInfoPtr found = bm_GetBlock(pc);
	if (found == nullptr || found->vaddr != pc)
		return nullptr;
	loop.blocks[loop.blockCount++] = found;
	return found.get();
}

bool Pass::step(const RuntimeBlockInfo& block)
{
	for (const shil_opcode& op : block.oplist)
	{
		if (!usable(op.rd) || !usable(op.rd2) || !usable(op.rs1) || !usable(op.rs2) || !usable(op.rs3))
			return false;
		const u32 a = value(op.rs1);
		const u32 b = value(op.rs2);
		const u32 c = value(op.rs3);
		u32 res = 0;
		u32 res2 = 0;

		switch (op.op)
		{
		case shop_readm:
			if (op.size > 4 || !read(a + c, op.size, res))
				return false;
			break;
		case shop_writem:
			if (op.size > 4 || !write(a + c, op.size, b))
				return false;
			continue;
		case shop_mov32:
		case shop_jcond:
			res = a;
			break;
		case shop_jdyn:
			res = a + (op.rs2.is_imm() ? b : 0);
			break;
		case shop_and: res = a & b; break;
		case shop_or: res = a | b; break;
		case shop_xor: res = a ^ b; break;
		case shop_not: res = ~a; break;
		case shop_add: res = a + b; break;
		case shop_sub: res = a - b; break;
		case shop_neg: res = 0 - a; break;
		case shop_shl: res = a << (b & 31); break;
		case shop_shr: res = a >> (b & 31); break;
		case shop_sar: res = (u32)((s32)a >> (b & 31)); break;
		case shop_shld:
			res = !(b & 0x80000000) ? a << (b & 31)
				: (b & 31) == 0 ? 0 : a >> (32 - (b & 31));
			break;
		case shop_shad:
			res = !(b & 0x80000000) ? a << (b & 31)
				: (u32)((s32)a >> ((b & 31) == 0 ? 31 : 32 - (b & 31)));
			break;
		case shop_ext_s8: res = (u32)(s32)(s8)a; break;
		case shop_ext_s16: res = (u32)(s32)(s16)a; break;
		case shop_mul_u16: res = (u32)(u16)a * (u16)b; break;
		case shop_mul_s16: res = (u32)((s32)(s16)a * (s16)b); break;
		case shop_mul_i32: res = a * b; break;
		case shop_test: res = (a & b) == 0; break;
		case shop_seteq: res = a == b; break;
		case shop_setge: res = (s32)a >= (s32)b; break;
		case shop_setgt: res = (s32)a > (s32)b; break;
		case shop_setae: res = a >= b; break;
		case shop_setab: res = a > b; break;
		case shop_rocl:
			res = (a << 1) | b;
			res2 = a >> 31;
			break;
		case shop_rocr:
			res = (a >> 1) | (b << 31);
			res2 = a & 1;
			break;
		default:
			return false;
		}
		if (!op.rd.is_reg() || op.rd2.is_reg() != (op.op == shop_rocl || op.op == shop_rocr))
			return false;
		reg(op.rd) = res;
		if (op.rd2.is_reg())
			reg(op.rd2) = res2;
	}
	return true;
}

bool Pass::closed() const
{
	if (memcmp(&regs[REGS_START], (const u8 *)&start + REGS_START, REGS_SIZE) != 0)
		return false;
	for (u32 i = 0; i < loop.wordCount; i++)
		if (current[i] != loop.words[i].value)
			return false;
	return true;
}

bool Pass::run()
{
	loop.cycles = 0;
	loop.wordCount = 0;
	loop.codeCount = 0;
	memcpy(loop.regs, (const u8 *)&start + REGS_START, REGS_SIZE);

	const Sh4Context& ctx = reinterpret_cast<const Sh4Context&>(regs);
	u32 pc = loop.pc;
	u32 cycles = 0;
	for (u32 i = 0; i < MAX_STEPS; i++)
	{
		const RuntimeBlockInfo *block = nullptr;
		for (u32 j = 0; j < loop.codeCount && block == nullptr; j++)
			if (blocks[j]->vaddr == pc)
				block = blocks[j];
		if (block == nullptr)
		{
			block = find(pc);
			if (block == nullptr || block->guest_cycles > SH4_TIMESLICE)
				return false;
			if (!addCode(*block))
				return false;
			blocks[loop.codeCount - 1] = block;
		}
		cycles += block->guest_cycles;
		if (cycles > MAX_CYCLES || !step(*block))
			return false;

		switch (block->BlockType)
		{
		case BET_StaticJump:
		case BET_StaticCall:
			pc = block->BranchBlock;
			break;
		case BET_Cond_0:
		case BET_Cond_1:
			pc = (block->has_jcond ? ctx.jdyn : ctx.sr.T) == (u32)(block->BlockType & 1) ? block->BranchBlock : block->NextBlock;
			break;
		case BET_DynamicJump:
		case BET_DynamicCall:
		case BET_DynamicRet:
			pc = ctx.jdyn;
			break;
		default:
			return false;
		}
		if (pc == loop.pc && closed())
		{
			loop.cycles = cycles;
			return cycles != 0;
		}
	}
	return false;
}

// The loop is still the one that was checked, with the same registers and memory
static bool unchanged(const Loop& loop, const Sh4Context *ctx)
{
	if (memcmp(loop.regs, (const u8 *)ctx + REGS_START, REGS_SIZE) != 0)
		return false;
	for (u32 i = 0; i < loop.wordCount; i++)
		if (*loop.words[i].ptr != loop.words[i].value)
			return false;
	for (u32 i = 0; i < loop.codeCount; i++)
		if (memcmp(loop.code[i].ptr, &loop.codeCopy[loop.code[i].offset], loop.code[i].size) != 0)
			return false;
	return true;
}

// Never 0
static u32 hashRegs(const Sh4Context *ctx)
{
	static constexpr u64 factors[8] = {
		0x9E3779B185EBCA87ull, 0xC2B2AE3D27D4EB4Full, 0x165667B19E3779F9ull, 0x85EBCA77C2B2AE63ull,
		0x27D4EB2F165667C5ull, 0xD6E8FEB86659FD93ull, 0xA0761D6478BD642Full, 0xE7037ED1A0B428DBull
	};
	u64 pairs[8];
	memcpy(pairs, ctx->r, sizeof(pairs));
	u64 hash = ctx->pr;
	for (int i = 0; i < 8; i++)
		hash += (pairs[i] ^ (pairs[i] >> 32)) * factors[i] + (pairs[i] >> 32);
	return (u32)(hash >> 32) | 1;
}

// Skips to the event with a checked loop. Returns the number of time slices skipped.
static int skip(Sh4Context *ctx, const Loop& loop)
{
	// Every time the counter goes below zero, a time slice is added to it and taken from the scheduler.
	// As many passes as possible without reaching the event.
	const int slices = ctx->sh4_sched_next / SH4_TIMESLICE;
	const int passes = (ctx->cycle_counter + slices * SH4_TIMESLICE) / (int)loop.cycles;
	if (passes == 0)
		return 0;
	const int counter = ctx->cycle_counter - passes * (int)loop.cycles;
	const int used = counter >= 0 ? 0 : (-counter + SH4_TIMESLICE - 1) / SH4_TIMESLICE;
	ctx->cycle_counter = counter + used * SH4_TIMESLICE;
	ctx->sh4_sched_next -= used * SH4_TIMESLICE;
	return used;
}

[[gnu::noinline]] static void attempt(Sh4Context *ctx, Candidate& candidate)
{
	Loop& loop = loops[(ctx->pc >> 1) % std::size(loops)];
	if (loop.pc != ctx->pc || loop.cycles == 0 || !unchanged(loop, ctx))
	{
		if (candidate.wait > 0)
		{
			candidate.wait--;
			return;
		}
		if (credit < PASS_COST)
			return;
		credit -= PASS_COST;
		if (loop.pc != ctx->pc)
			loop.forget();
		loop.pc = ctx->pc;
		if (!Pass(*ctx, loop).run())
		{
			// The blocks may be outdated
			loop.forget();
			loop.cycles = 0;
			candidate.wait = candidate.backoff;
			candidate.backoff = std::min(candidate.backoff * 2, MAX_WAIT);
			return;
		}
		candidate.backoff = 1;
	}
	credit = std::min(credit + skip(ctx, loop) * SLICE_GAIN, MAX_CREDIT);
}

void run(Sh4Context *ctx)
{
	// Less than a time slice until the next event
	if (ctx->sh4_sched_next < SH4_TIMESLICE || ctx->cycle_counter < 0)
		return;
	if (credit < MAX_CREDIT)
		credit++;
	Candidate& candidate = candidates[(ctx->pc >> 1) % std::size(candidates)];
	if (candidate.pc != ctx->pc)
	{
		candidate = { ctx->pc, 0, 0, 1 };
		return;
	}
	const u32 regs = hashRegs(ctx);
	if (candidate.regs != regs)
	{
		candidate.regs = regs;
		return;
	}
	attempt(ctx, candidate);
}

void reset()
{
	for (Loop& loop : loops)
	{
		loop.pc = ~0u;
		loop.cycles = 0;
		loop.forget();
	}
	for (Candidate& candidate : candidates)
		candidate.pc = ~0u;
}

}
#endif
