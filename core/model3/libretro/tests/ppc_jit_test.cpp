// SPDX-License-Identifier: GPL-3.0-or-later
// Runs random PowerPC programs with the interpreter and with the ARM64 recompiler and compares the whole machine
// after every time slice: registers, main RAM and all device accesses with their cycle counts.
// Usage: ppc_jit_test [programs] [first seed]. ARM64 only.

#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>
#include "CPU/PowerPC/ppc.cpp"

// What the CPU core needs from the rest of Supermodel
void DebugLog(const char *, ...) {}
void InfoLog(const char *, ...) {}
bool ErrorLog(const char *, ...) { return FAIL; }
unsigned CBlockFile::Read(void *, uint32_t) { return 0; }
void CBlockFile::Write(const void *, uint32_t) {}
void CBlockFile::NewBlock(const std::string &, const std::string &) {}
bool CBlockFile::FindBlock(const std::string &) { return FAIL; }

namespace {

const UINT32 RAM = 0x800000, CODE = 0x10000, CODE_WORDS = 1024, DATA = 0x40000, DEVICE = 0xF0000000, ROM = 0xFF800000;
const UINT32 ROM_WORDS = 0x800000 / 4;

struct Random
{
	UINT64 s;
	UINT32 operator()()			{ s ^= s << 13; s ^= s >> 7; s ^= s << 17; return (UINT32) (s >> 16); }
	UINT32 below(UINT32 n)		{ return (*this)() % n; }
	bool chance(UINT32 percent)	{ return below(100) < percent; }
};

std::vector<UINT32> ramWords(RAM / 4), romWords(ROM_WORDS), bankWords(ROM_WORDS);
UINT8 *const ram = (UINT8 *) ramWords.data();
IBus *dma;

UINT32 Mix(UINT32 h)	{ h ^= h >> 16; h *= 0x7FEB352D; h ^= h >> 15; h *= 0x846CA68B; return h ^ (h >> 16); }

// The two ROM windows at the top of the address space
bool InROM(UINT32 a)		{ return a >= 0xFF000000; }
UINT8 *AtROM(UINT32 a)		{ return (UINT8 *) (a < ROM ? bankWords : romWords).data() + (a & 0x7FFFFF); }

class Machine : public IBus
{
public:
	UINT64 log = 0;

	void Note(UINT32 a, UINT64 d, int kind)
	{
		log = (log ^ a) * 0x100000001B3ULL;
		log = (log ^ d) * 0x100000001B3ULL;
		log = (log ^ (ppc_total_cycles() * 8 + kind)) * 0x100000001B3ULL;
	}

	UINT8 Read8(UINT32 a) override
	{
		if (a < RAM) return ram[a ^ 3];
		if (InROM(a)) return *AtROM(a ^ 3);
		Note(a, 0, 0);
		return (UINT8) Mix(a);
	}
	UINT16 Read16(UINT32 a) override
	{
		if (a & 1) { const UINT16 hi = Read8(a); return hi << 8 | Read8(a + 1); }
		if (a < RAM) return *(UINT16 *) &ram[a ^ 2];
		if (InROM(a)) return *(UINT16 *) AtROM(a ^ 2);
		Note(a, 0, 1);
		return (UINT16) Mix(a);
	}
	UINT32 Read32(UINT32 a) override
	{
		if (a & 3) { const UINT32 hi = Read16(a); return hi << 16 | Read16(a + 2); }
		if (a < RAM) return *(UINT32 *) &ram[a];
		if (InROM(a)) return *(UINT32 *) AtROM(a);
		Note(a, 0, 2);
		if ((a >> 24) == 0xF0 && (a & 0xFC) == 0x10)
			ppc_set_irq_line(0);
		return Mix(a);
	}
	UINT64 Read64(UINT32 a) override	{ const UINT64 hi = Read32(a); return hi << 32 | Read32(a + 4); }
	void Write8(UINT32 a, UINT8 d) override
	{
		if (a < RAM) { ram[a ^ 3] = d; return; }
		Note(a, d, 3);
	}
	void Write16(UINT32 a, UINT16 d) override
	{
		if (a & 1) { Write8(a, d >> 8); Write8(a + 1, (UINT8) d); return; }
		if (a < RAM) { *(UINT16 *) &ram[a ^ 2] = d; return; }
		Note(a, d, 4);
	}
	void Write32(UINT32 a, UINT32 d) override
	{
		if (a & 3) { Write16(a, d >> 16); Write16(a + 2, (UINT16) d); return; }
		if (a < RAM) { *(UINT32 *) &ram[a] = d; return; }
		Note(a, d, 5);
		if ((a >> 24) == 0xF0)
			switch (a & 0xFC)
			{
			case 0x10:	ppc_set_irq_line(1); break;
			case 0x20:	// DMA copies a piece of the program over another one
			{
				const UINT32 from = CODE + 4 * (d % (CODE_WORDS - 8)), to = CODE + 4 * ((d >> 12) % (CODE_WORDS - 8));
				for (int i = 0; i < 4; i++)
					dma->Write32(to + 4 * i, dma->Read32(from + 4 * i));
				break;
			}
			}
	}
	void Write64(UINT32 a, UINT64 d) override	{ Write32(a, (UINT32) (d >> 32)); Write32(a + 4, (UINT32) d); }
};

Machine machine;
PPC_FETCH_REGION regions[] = { { 0, RAM - 1, ramWords.data() }, { ROM, 0xFFFFFFFF, romWords.data() }, { 0, 0, nullptr } };

// r1, r2 point into data, r3 into the program, r4 at devices, r5 at the start of the program, r9 is for the MSR:
// results go elsewhere
UINT32 Dest(Random &rnd)	{ const UINT32 r = rnd.below(27) + 5; return r == 5 || r == 9 ? 0 : r; }
UINT32 Any(Random &rnd)		{ return rnd.below(32); }

UINT32 Instruction(Random &rnd, UINT32 at, UINT32 words)
{
	const UINT32 d = Dest(rnd) << 21, a = Any(rnd) << 16, b = Any(rnd) << 11, rc = rnd.chance(25);
	const UINT32 s = Any(rnd) << 21, da = Dest(rnd) << 16, imm = rnd() & 0xFFFF;
	const UINT32 oe = rnd.chance(8) ? 0x400 : 0;
	const UINT32 fd = Any(rnd) << 21, fc = Any(rnd) << 6;
	const UINT32 pick = rnd.below(1000);

	if (pick < 200)			// immediate arithmetic and logic
		switch (rnd.below(15))
		{
		case 14:	return 3u << 26 | (rnd.chance(80) ? 1u << rnd.below(5) : rnd.below(32)) << 21 | a | (rnd.chance(50) ? rnd.below(8) : imm);	// twi
		case 0: case 1:	return 14u << 26 | d | a | imm;
		case 2:		return 15u << 26 | d | a | imm;
		case 3:		return 7u << 26 | d | a | imm;
		case 4:		return 8u << 26 | d | a | imm;
		case 5:		return 12u << 26 | d | a | imm;
		case 6:		return 13u << 26 | d | a | imm;
		case 7:		return 24u << 26 | s | da | (rnd.chance(20) ? 0 : imm);
		case 8:		return 25u << 26 | s | da | imm;
		case 9:		return 26u << 26 | s | da | imm;
		case 10:	return 27u << 26 | s | da | imm;
		case 11:	return 28u << 26 | s | da | imm;
		case 12:	return 29u << 26 | s | da | imm;
		default:	return (rnd.chance(50) ? 10u : 11u) << 26 | rnd.below(8) << 23 | a | (rnd.chance(50) ? rnd.below(4) : imm);
		}
	if (pick < 270)			// rotates
		return (UINT32) (rnd.chance(30) ? 20 : rnd.chance(80) ? 21 : 23) << 26 | s | da | (rnd() & 0xFFFE) | rc;
	if (pick < 470)			// register forms
	{
		static const UINT16 dab[] = { 266, 10, 138, 234, 202, 491, 459, 75, 11, 235, 104, 40, 8, 136, 232, 200 };
		static const UINT16 sab[] = { 28, 60, 444, 412, 316, 284, 476, 124, 24, 536, 792, 824, 26, 954, 922, 824 };
		static const UINT16 spr[] = { SPR_LR, SPR_CTR, SPR_XER, SPR_SRR0, SPR_SRR1, SPR_SPRG1, SPR603E_DEC, SPR603E_HID0 };
		switch (rnd.below(16))
		{
		default:	return 31u << 26 | d | a | b | oe | dab[rnd.below(16)] << 1 | rc;
		case 0: case 1: case 2: case 3: case 4: case 5:
			return 31u << 26 | s | da | b | sab[rnd.below(16)] << 1 | rc;
		case 6: case 7:	return 31u << 26 | rnd.below(8) << 23 | a | b | (rnd.chance(50) ? 32 : 0) << 1;
		case 8:		return 31u << 26 | d | (rnd.chance(50) ? 19 : 83) << 1;
		case 9:		return 31u << 26 | s | rnd.below(256) << 12 | 144 << 1;
		case 10:
		{
			const UINT32 n = spr[rnd.below(8)];
			return 31u << 26 | d | (n & 31) << 16 | (n >> 5) << 11 | 339 << 1;
		}
		case 11:
		{
			static const UINT16 to[] = { SPR_CTR, SPR_XER, SPR_SPRG0, SPR_SPRG3, SPR603E_HID0 };
			const UINT32 n = to[rnd.below(5)];
			return 31u << 26 | s | (n & 31) << 16 | (n >> 5) << 11 | 467 << 1;
		}
		case 12:	return 31u << 26 | d | (rnd.chance(50) ? 268 & 31 : 269 & 31) << 16 | 8 << 11 | 371 << 1;	// mftb
		}
	}
	if (pick < 710)			// memory
	{
		const UINT32 base = (rnd.chance(80) ? 1 + rnd.below(2) : rnd.chance(40) ? 3 : rnd.chance(40) ? 4 : Any(rnd)) << 16;
		UINT32 disp = rnd.chance(90) ? (rnd() & 0xFC) : (rnd() & 0xFFFF);
		if (rnd.chance(6))	disp += rnd.below(4);
		if (rnd.chance(45))
		{
			static const UINT8 load[] = { 32, 33, 34, 35, 40, 41, 42, 43, 32, 32 }, store[] = { 36, 37, 38, 39, 44, 45, 36, 36 };
			if (rnd.chance(50))
				return (UINT32) load[rnd.below(10)] << 26 | d | base | disp;
			return (UINT32) store[rnd.below(8)] << 26 | s | base | disp;
		}
		if (rnd.chance(40))
			return (48 + rnd.below(8)) << 26 | fd | base | disp;
		if (rnd.chance(12))
			return (rnd.chance(50) ? 47u << 26 | s : 46u << 26 | (12 + rnd.below(20)) << 21) | base | disp;
		if (rnd.chance(6))	// strings: up to 8 bytes
			return 31u << 26 | (6 + rnd.below(20)) << 21 | base | (1 + rnd.below(8)) << 11 | (rnd.chance(50) ? 597 : 725) << 1;
		static const UINT16 load[] = { 87, 119, 279, 311, 343, 375, 23, 55, 790, 534, 20 };
		static const UINT16 store[] = { 215, 247, 407, 439, 151, 183, 918, 662 };
		static const UINT16 fp[] = { 535, 567, 599, 631, 663, 695, 727, 759, 983 };
		const UINT32 index = (6 + rnd.below(3)) << 11;	// r6-r8 are often small, see Program()
		switch (rnd.below(4))
		{
		case 0:		return 31u << 26 | d | base | index | load[rnd.below(11)] << 1;
		case 1:		return 31u << 26 | s | base | index | store[rnd.below(8)] << 1;
		case 2:		return 31u << 26 | fd | base | index | fp[rnd.below(9)] << 1;
		default:	return rnd.chance(30) ? 31u << 26 | s | base | index | 150 << 1 | 1 : 31u << 26 | d | base | index | 23 << 1;
		}
	}
	if (pick < 870)			// floating point
	{
		static const UINT8 arith[] = { 18, 20, 21, 25, 28, 29, 30, 31, 25, 29 };
		const UINT32 k = arith[rnd.below(10)], single = rnd.chance(60) ? 59u << 26 : 63u << 26;
		if (rnd.chance(65))
			return single | fd | a | b | (k >= 25 ? fc : 0) | k << 1 | rc;
		switch (rnd.below(16))
		{
		case 0:		return 63u << 26 | rnd.below(8) << 23 | a | b;
		case 1:		return 63u << 26 | rnd.below(8) << 23 | a | b | 32 << 1;
		case 2:		return 63u << 26 | fd | b | 12 << 1 | rc;
		case 3:		return 63u << 26 | fd | b | 15 << 1 | rc;
		case 4:		return 63u << 26 | fd | b | 14 << 1 | rc;
		case 5:		return 63u << 26 | fd | b | 72 << 1 | rc;
		case 6:		return 63u << 26 | fd | b | 40 << 1 | rc;
		case 7:		return 63u << 26 | fd | b | 264 << 1 | rc;
		case 8:		return 63u << 26 | fd | b | 136 << 1 | rc;
		case 9:		return 63u << 26 | fd | a | b | fc | 23 << 1 | rc;
		case 10:	return 59u << 26 | fd | b | 24 << 1 | rc;
		case 11:	return 63u << 26 | fd | b | 26 << 1 | rc;
		case 12:	return (rnd.chance(50) ? 59u : 63u) << 26 | fd | b | 22 << 1 | rc;
		case 13:	return 63u << 26 | fd | 583 << 1 | rc;												// mffs
		case 14:	return 63u << 26 | rnd.below(8) << 23 | rnd.below(8) << 18 | 64 << 1;				// mcrfs
		default:	return 63u << 26 | rnd.below(256) << 17 | b | 711 << 1 | rc;						// mtfsf
		}
	}
	if (pick < 890)			// condition register
	{
		static const UINT16 op[] = { 257, 129, 289, 225, 33, 449, 417, 193 };
		if (rnd.chance(20))
			return 19u << 26 | rnd.below(8) << 23 | rnd.below(8) << 18;
		const UINT32 x = Any(rnd);
		if (rnd.chance(25))
			return 19u << 26 | x << 21 | x << 16 | x << 11 | (rnd.chance(50) ? 193 : 289) << 1;
		return 19u << 26 | fd | a | b | op[rnd.below(8)] << 1;
	}
	if (pick < 900)			// no operation here
	{
		static const UINT16 op[] = { 86, 470, 54, 278, 246, 1014, 854, 982, 598 };
		return rnd.chance(20) ? 19u << 26 | 150 << 1 : 31u << 26 | a | b | op[rnd.below(9)] << 1;
	}

	// Branches, mostly short; conditions of every kind
	const int back = (int) std::min(at, 12u), ahead = (int) std::min(words - 1 - at, 12u);
	int to = rnd.chance(30) ? -(int) rnd.below(back + 1) : 1 + (int) rnd.below(ahead);
	if (rnd.chance(6))
		to = (int) rnd.below(words) - (int) at;
	if (pick < 960)
	{
		static const UINT8 bo[] = { 12, 12, 12, 4, 4, 4, 16, 18, 20, 0, 2, 8, 10 };
		return 16u << 26 | (UINT32) bo[rnd.below(13)] << 21 | rnd.below(rnd.chance(70) ? 4 : 32) << 16 | ((UINT32) (to * 4) & 0xFFFC) | rnd.chance(8);
	}
	if (pick < 978)
		return 18u << 26 | ((UINT32) (to * 4) & 0x3FFFFFC) | rnd.chance(40);
	if (pick < 992)			// blr, conditional or not; the link register always holds an address of the program
		return 19u << 26 | (UINT32) (rnd.chance(60) ? 20 : rnd.chance(50) ? 12 : 4) << 21 | rnd.below(4) << 16 | 16 << 1;
	return 31u << 26 | 9u << 21 | 146 << 1;	// mtmsr r9: see Program()
}

UINT32 LoadWord(Random &rnd, UINT32 reg, bool low)	{ return (low ? 14u : 15u) << 26 | reg << 21 | (low ? reg << 16 : 0) | (rnd() & 0xFFFF); }

void Set(std::vector<UINT32> &v, UINT32 reg, UINT32 value)
{
	v.push_back(15u << 26 | reg << 21 | value >> 16);
	v.push_back(24u << 26 | reg << 21 | reg << 16 | (value & 0xFFFF));
}

std::vector<UINT32> Program(Random &rnd, UINT32 origin)
{
	std::vector<UINT32> v;
	while (v.size() < CODE_WORDS)
	{
		const UINT32 kind = rnd.below(100), at = (UINT32) v.size();
		if (kind < 8)		// pointers and small indices again
		{
			Set(v, 1, DATA + 4 * rnd.below(0x4000));
			Set(v, 2, rnd.chance(90) ? DATA + 4 * rnd.below(0x4000) : RAM - 8 - 4 * rnd.below(64));
			Set(v, 3, CODE + 4 * rnd.below(CODE_WORDS));
			Set(v, 4, rnd.chance(40) ? DEVICE : rnd.chance(10) ? ROM - 64 : (rnd.chance(50) ? 0xFF000000 : ROM) + 4 * rnd.below(ROM_WORDS - 64));
			v.push_back(14u << 26 | (6 + rnd.below(3)) << 21 | (rnd() & 0x7C));
		}
		else if (kind < 10)	// call or jump through CTR
		{
			Set(v, 10, origin + 4 * rnd.below(CODE_WORDS));
			v.push_back(31u << 26 | 10 << 21 | SPR_CTR << 16 | 467 << 1);
			v.push_back(19u << 26 | 20 << 21 | 528 << 1 | rnd.chance(50));
		}
		else if (kind < 12)	// counted loop
		{
			v.push_back(14u << 26 | 11 << 21 | (1 + rnd.below(40)));
			v.push_back(31u << 26 | 11 << 21 | SPR_CTR << 16 | 467 << 1);
			const UINT32 n = 1 + rnd.below(6);
			for (UINT32 i = 0; i < n; i++)
				v.push_back(14u << 26 | Dest(rnd) << 21 | Any(rnd) << 16 | (rnd() & 0xFF));
			v.push_back(16u << 26 | 16 << 21 | ((UINT32) (-4 * (int) n) & 0xFFFC));
		}
		else if (kind < 13)	// loops the idle skip knows: countdown, and polling RAM until the counter ends it
		{
			if (rnd.chance(60))
			{
				v.push_back(14u << 26 | 12 << 21 | (1 + rnd.below(3000)));
				v.push_back(13u << 26 | 12 << 21 | 12 << 16 | 0xFFFF);
				v.push_back(0x4082FFFC);			// bne -4
			}
			else
			{
				v.push_back(14u << 26 | 13 << 21 | 1 << 16);
				v.push_back(32u << 26 | 14 << 21 | 13 << 16);
				v.push_back(11u << 26 | 14 << 16 | 0);
				v.push_back(rnd.chance(50) ? 0x4182FFF8 : 0x4082FFF8);	// beq, bne -8
			}
		}
		else if (kind < 15)	// decrementer, interrupts on
		{
			v.push_back(14u << 26 | 11 << 21 | rnd.below(400));
			v.push_back(31u << 26 | 11 << 21 | (SPR603E_DEC & 31) << 16 | (SPR603E_DEC >> 5) << 11 | 467 << 1);
			Set(v, 9, rnd.chance(70) ? 0xA000 : 0x2000);
			v.push_back(31u << 26 | 9u << 21 | 146 << 1);
		}
		else if (kind < 18)	// a new instruction for some place of the program
		{
			Set(v, 3, CODE + 4 * rnd.below(CODE_WORDS / 2));
			Set(v, 15, Instruction(rnd, 0, CODE_WORDS));
			v.push_back(36u << 26 | 15 << 21 | 3 << 16);
		}
		else if (kind < 20)	// device: interrupt or DMA
		{
			Set(v, 4, DEVICE);
			v.push_back(36u << 26 | Any(rnd) << 21 | 4 << 16 | (rnd.chance(50) ? 0x10 : 0x20));
		}
		else
			for (UINT32 n = 1 + rnd.below(16); n--; )
				v.push_back(Instruction(rnd, std::min<UINT32>(at + 1, CODE_WORDS - 2), CODE_WORDS));
	}
	v.resize(CODE_WORDS);
	v.back() = 18u << 26 | ((UINT32) (-4 * (int) (CODE_WORDS - 1)) & 0x3FFFFFC);
	return v;
}

UINT64 RandomFloat(Random &rnd)
{
	static const UINT64 special[] = { 0, 0x8000000000000000ULL, 0x7FF0000000000000ULL, 0xFFF0000000000000ULL,
		0x7FF8000000000000ULL, 0x7FF0000000000001ULL, 0xFFF8000000001234ULL, 1, 0x800FFFFFFFFFFFFFULL,
		0x36A0000000000000ULL, 0x47EFFFFFF0000000ULL, 0x3FF0000000000000ULL, 0x41DFFFFFFFC00000ULL, 0xC1E0000000000000ULL };
	if (rnd.chance(12))
		return special[rnd.below(14)];
	const double v = ((int) rnd() / 65536.0) * (rnd.chance(20) ? 1e30 : rnd.chance(20) ? 1e-30 : 1.0);
	UINT64 bits;
	memcpy(&bits, &v, 8);
	return bits;
}

struct Snapshot
{
	PPC_REGS regs;
	UINT64 log;
};

void Start(UINT64 seed)
{
	Random rnd{ seed * 0x9E3779B97F4A7C15ULL + 1 };
	std::fill(ramWords.begin(), ramWords.end(), 0);
	for (UINT32 i = 0; i < 0x4400; i++)
		ramWords[DATA / 4 + i] = rnd.chance(30) ? rnd.below(100) : rnd();
	const bool inROM = rnd.chance(30);
	const UINT32 origin = inROM ? ROM : CODE;
	const std::vector<UINT32> program = Program(rnd, origin), other = inROM ? Program(rnd, CODE) : program;
	std::copy(other.begin(), other.end(), ramWords.begin() + CODE / 4);
	std::copy(program.begin(), program.end(), romWords.begin());

	// Exception handlers count, acknowledge the interrupt and return
	for (UINT32 vector : { 0x500u, 0x900u, 0xC00u, 0x700u })
	{
		std::vector<UINT32> h;
		h.push_back(31u << 26 | 16 << 21 | (SPR_SPRG2 & 31) << 16 | (SPR_SPRG2 >> 5) << 11 | 467 << 1);
		Set(h, 16, DEVICE);
		h.push_back(32u << 26 | 16 << 21 | 16 << 16 | 0x10);
		h.push_back(32u << 26 | 16 << 21 | 0x80);
		h.push_back(14u << 26 | 16 << 21 | 16 << 16 | 1);
		h.push_back(36u << 26 | 16 << 21 | 0x80);
		h.push_back(31u << 26 | 16 << 21 | (SPR_SPRG2 & 31) << 16 | (SPR_SPRG2 >> 5) << 11 | 339 << 1);
		h.push_back(19u << 26 | 50 << 1);
		std::copy(h.begin(), h.end(), ramWords.begin() + vector / 4);
	}

	const int ratio = ppc_get_timer_ratio();
	ppc_reset();
	ppc_set_timer_ratio(ratio);
	memset(ppc.r, 0, sizeof(ppc.r));
	memset(ppc.cr, 0, sizeof(ppc.cr));
	ppc.reserved = 0;
	ppc.reserved_address = 0;
	ppc.cur_fetch = PPC_FETCH_REGION{ 1, 0, nullptr };
	for (UINT32 r = 6; r < 32; r++)
		ppc.r[r] = rnd.chance(40) ? rnd.below(64) : rnd();
	ppc.r[1] = DATA + 0x100;
	ppc.r[2] = DATA + 0x2000;
	ppc.r[3] = CODE + 0x200;
	ppc.r[4] = DEVICE;
	ppc.r[5] = origin;
	ppc.r[9] = 0xA000;
	for (int f = 0; f < 32; f++)
		ppc.fpr[f].id = RandomFloat(rnd);
	for (int i = 0; i < 4; i++)
		ppc.sprg[i] = rnd();
	ppc.srr0 = ppc.srr1 = 0;
	ppc.xer = rnd() & 0xE0000000;
	ppc.lr = origin + 4 * rnd.below(CODE_WORDS);
	ppc.ctr = rnd.below(50);
	ppc.fpscr = 0;
	ppc.hid0 = ppc.hid1 = ppc.hid2 = ppc.sdr1 = 0;		// code from the ROM may write any of these
	ppc.dsisr = ppc.dar = ppc.ear = ppc.dmiss = ppc.dcmp = ppc.hash1 = ppc.hash2 = ppc.imiss = ppc.icmp = ppc.rpa = 0;
	memset(ppc.ibat, 0, sizeof(ppc.ibat));
	memset(ppc.dbat, 0, sizeof(ppc.dbat));
	memset(ppc.sr, 0, sizeof(ppc.sr));
	ppc.iabr = 0;
	ppc.pc = ppc.npc = origin;
	ppc.msr = 0xA000;
	ppc.dec = rnd.below(2000);
	ppc.jit_guard = 0;
	ppc.jit_fprf.id = 0;
	ppc.op = nullptr;
	machine.log = 0;
	ppc_set_idle_skip(seed % 3 ? RAM : 0);
}

Snapshot Take()
{
	Snapshot s;
	memcpy(&s.regs, &ppc, sizeof(ppc));
	s.log = machine.log;
	s.regs.jit_guard = 0;
	s.regs.jit_fprf.id = 0;
	s.regs.op = nullptr;
	s.regs.idle_loop_pc = 0;
	s.regs.dec_trigger_cycle = 0;
	memset(&s.regs.cur_fetch, 0, sizeof(s.regs.cur_fetch));
	if (ppc.fatalError)			// the machine has stopped at an address without memory
		s.regs.pc = 0;
	return s;
}

int Slice(UINT64 seed, int i)	{ return i % 7 == 6 ? 1 + (int) (Mix((UINT32) seed * 31 + i) % 40) : 200 + (int) (Mix((UINT32) seed * 31 + i) % 2500); }

void Difference(const Snapshot &want, const Snapshot &got)
{
	for (int r = 0; r < 32; r++)
		if (want.regs.r[r] != got.regs.r[r])
			printf("    r%d %08X, got %08X\n", r, want.regs.r[r], got.regs.r[r]);
	for (int r = 0; r < 32; r++)
		if (want.regs.fpr[r].id != got.regs.fpr[r].id)
			printf("    f%d %016llX, got %016llX\n", r, (unsigned long long) want.regs.fpr[r].id, (unsigned long long) got.regs.fpr[r].id);
	for (int r = 0; r < 8; r++)
		if (want.regs.cr[r] != got.regs.cr[r])
			printf("    cr%d %X, got %X\n", r, want.regs.cr[r], got.regs.cr[r]);
#define SHOW(f) if (want.regs.f != got.regs.f) printf("    " #f " %08X, got %08X\n", (UINT32) want.regs.f, (UINT32) got.regs.f)
	SHOW(pc); SHOW(npc); SHOW(lr); SHOW(ctr); SHOW(xer); SHOW(msr); SHOW(fpscr); SHOW(srr0); SHOW(srr1); SHOW(dec);
	SHOW(tb); SHOW(timer_frac); SHOW(total_cycles); SHOW(interrupt_pending); SHOW(fatalError); SHOW(reserved);
	if (want.log != got.log)
		printf("    device accesses differ\n");
	const UINT8 *w = (const UINT8 *) &want.regs, *g = (const UINT8 *) &got.regs;
	for (size_t i = 0; i < sizeof(PPC_REGS); i++)
		if (w[i] != g[i])
		{
			printf("    first difference in PPC_REGS at +%zu\n", i);
			break;
		}
}

const int SLICES = 12;

// Returns the first different slice, or -1. `step` > 0: slices of that many cycles, to look closer.
int Compare(UINT64 seed, int slices, bool verbose)
{
	static std::vector<UINT32> ramAfter;
	std::vector<Snapshot> want;
	ppc_set_jit(false);
	Start(seed);
	for (int i = 0; i < slices; i++)
	{
		ppc_execute(Slice(seed, i));
		want.push_back(Take());
	}
	ramAfter = ramWords;

	if (!ppc_set_jit(true))
	{
		printf("no recompiler\n");
		exit(2);
	}
	Start(seed);
	for (int i = 0; i < slices; i++)
	{
		ppc_execute(Slice(seed, i));
		const Snapshot got = Take();
		if (memcmp(&want[i], &got, sizeof(got)))
		{
			if (verbose)
			{
				printf("seed %llu slice %d (from pc %08X)\n", (unsigned long long) seed, i, i ? want[i - 1].regs.npc : 0);
				Difference(want[i], got);
			}
			return i;
		}
	}
	if (ramAfter != ramWords)
	{
		if (verbose)
			for (UINT32 w = 0, shown = 0; w < RAM / 4 && shown < 8; w++)
				if (ramAfter[w] != ramWords[w])
				{
					printf("seed %llu RAM %06X: %08X, got %08X\n", (unsigned long long) seed, w * 4, ramAfter[w], ramWords[w]);
					shown++;
				}
		return slices;
	}
	return -1;
}

// The shortest run of `slice` that ends differently in the two modes, or its whole length.
int Shortest(UINT64 seed, int slice)
{
	const int all = Slice(seed, slice);
	for (int cycles = 1; cycles < all; cycles++)
	{
		Snapshot want;
		for (int jit = 0; jit < 2; jit++)
		{
			ppc_set_jit(jit != 0);
			Start(seed);
			for (int i = 0; i < slice; i++)
				ppc_execute(Slice(seed, i));
			ppc_execute(cycles);
			if (!jit)
				want = Take();
		}
		const Snapshot got = Take();
		if (memcmp(&want, &got, sizeof(got)))
		{
			printf("differs after %d of %d cycles\n", cycles, all);
			Difference(want, got);
			return cycles;
		}
	}
	return all;
}

// Prints the last instructions of the interpreter before that point, with the CR and the registers they touch.
void Trace(UINT64 seed, int slice)
{
	const int cycles = Shortest(seed, slice);
	ppc_set_jit(false);
	Start(seed);
	for (int i = 0; i < slice; i++)
		ppc_execute(Slice(seed, i));
	for (int done = 0; done < cycles; )
	{
		const UINT32 pc = ppc.npc;
		const UINT32 op = pc < RAM ? ramWords[pc / 4] : 0;
		const UINT32 cr = ppc.cr[0];
		const int n = ppc_execute(1);
		done += n > 0 ? n : 1;
		if (cycles - done < 60)
			printf("%5d %08X %08X cr0 %X -> %X  a %08X b %08X t/s %08X xer %08X dec %08X\n", done, pc, op, cr, ppc.cr[0],
				(UINT32) ppc.r[op >> 16 & 31], (UINT32) ppc.r[op >> 11 & 31], (UINT32) ppc.r[op >> 21 & 31], (UINT32) ppc.xer, (UINT32) ppc.dec);
	}
}

}	// namespace

int main(int argc, char **argv)
{
	const int programs = argc > 1 ? atoi(argv[1]) : 2000;
	const UINT64 first = argc > 2 ? strtoull(argv[2], nullptr, 10) : 1;
	setvbuf(stdout, nullptr, _IOLBF, 0);

	PPC_CONFIG config{};
	config.pvr = PPC_MODEL_603R;
	config.bus_frequency = BUS_FREQUENCY_66MHZ;
	config.bus_frequency_multiplier = 0x25;
	ppc_init(&config);
	ppc_attach_bus(&machine);
	dma = ppc_watched_bus(&machine);
	ppc_set_fast_ram(ram);
	for (UINT32 i = 0; i < ROM_WORDS; i++)
	{
		bankWords[i] = Mix(i + 0x1000000);
		romWords[i] = Mix(i + 0x2000000);
	}
	std::fill(romWords.end() - 1024, romWords.end(), 0);	// no instructions: execution must not run off the end
	ppc_set_rom((UINT8 *) bankWords.data(), (UINT8 *) romWords.data());
	ppc_set_fetch(regions);
	ppc.fatalError = false;

	if (argc > 3)
	{
		Trace(first, atoi(argv[3]));
		return 0;
	}

	int failed = 0;
	unsigned long long fatal = 0;
	PPC_JIT_STATS s{};
	for (int i = 0; i < programs && failed < 5; i++)
	{
		if (Compare(first + i, SLICES, true) >= 0)
			failed++;
		fatal += ppc.fatalError;
		PPC_JIT_STATS one;
		ppc_get_jit_stats(&one);
		for (size_t k = 0; k < sizeof(s) / sizeof(unsigned long long); k++)
			((unsigned long long *) &s)[k] += ((unsigned long long *) &one)[k];
	}
	printf("%s: %d programs (%llu ended in a fatal error of the guest), blocks %llu, dropped %llu, flushes %llu, instructions %llu, "
		"interpreted %.1f%%, handlers %.1f%%\n", failed ? "FAILED" : "OK", programs, fatal, s.blocks, s.invalidated, s.flushes, s.executed,
		100.0 * s.interpreted / s.executed, 100.0 * s.handlers / s.executed);
	return failed != 0;
}
