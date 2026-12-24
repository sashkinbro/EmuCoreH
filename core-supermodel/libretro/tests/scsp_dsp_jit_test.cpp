// SPDX-License-Identifier: GPL-3.0-or-later
// Runs random programs of the sound DSP with the interpreter and with the ARM64 recompiler and compares everything they
// leave behind after every sample. Usage: scsp_dsp_jit_test [programs] [first seed]. ARM64 only.

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>
#include "Sound/SCSPDSP.cpp"

namespace {

struct Random
{
	UINT64 s;
	UINT32 operator()()			{ s ^= s << 13; s ^= s >> 7; s ^= s << 17; return (UINT32) (s >> 16); }
	UINT32 below(UINT32 n)		{ return (*this)() % n; }
	bool chance(UINT32 percent)	{ return below(100) < percent; }
};

const UINT32 RAM_WORDS = 0x80000;
std::vector<UINT16> ram[2];
_SCSPDSP dsp[2];

// Everything up to the host's own data
const size_t COMPARED = offsetof(_SCSPDSP, Decoded);

void Program(Random &rnd, _SCSPDSP &d)
{
	const UINT32 steps = rnd.chance(30) ? 128 : 1 + rnd.below(128), density = rnd.below(100);
	memset(d.MPRO, 0, sizeof(d.MPRO));
	for (UINT32 i = 0; i < steps; i++)
	{
		if (!rnd.chance(density))
			continue;
		for (int k = 0; k < 4; k++)
			d.MPRO[i * 4 + k] = (UINT16) rnd();
		UINT32 ira = rnd.chance(98) ? rnd.below(0x32) : rnd.below(0x40);
		if (rnd.chance(15))
			ira = d.MPRO[i * 4 + 1] & 0x1F;						// reads what it writes
		if (ira >= 0x32 && !rnd.chance(20))
			ira = 0;
		d.MPRO[i * 4 + 1] = (UINT16) ((d.MPRO[i * 4 + 1] & ~(0x3F << 6)) | ira << 6);
	}
}

int Compare(UINT64 seed)
{
	Random rnd{ seed * 0x9E3779B97F4A7C15ULL + 1 };
	static _SCSPDSP d;
	memset(&d, 0, sizeof(d));
	SCSPDSP_Init(&d);
	d.RBL = 8192u << rnd.below(4);
	d.RBP = rnd.below(128);
	d.DEC = rnd.chance(50) ? rnd() : rnd.below(300);
	for (INT16 &v : d.COEF)		v = (INT16) rnd();
	for (UINT16 &v : d.MADRS)	v = (UINT16) rnd();
	for (INT32 &v : d.TEMP)		v = (INT32) (rnd() << 8) >> 8;
	for (INT32 &v : d.MEMS)		v = (INT32) (rnd() << 8) >> 8;
	for (INT16 &v : d.EXTS)		v = (INT16) rnd();
	Program(rnd, d);
	for (UINT32 i = 0; i < 4096; i++)
		ram[0][rnd.below(RAM_WORDS)] = (UINT16) rnd();
	ram[1] = ram[0];
	for (int i = 0; i < 2; i++)
	{
		dsp[i] = d;
		SCSPDSP_Start(&dsp[i]);
		dsp[i].SCSPRAM = ram[0].data();		// the same address in both, the memory is exchanged below
	}
	dspjit::Find(&dsp[1])->rest = dspjit::STABLE_SAMPLES;
	for (int sample = 0; sample < 24; sample++)
	{
		for (int i = 0; i < 16; i++)
		{
			const INT32 v = rnd.chance(50) ? 0 : (INT32) rnd() >> 12;
			dsp[0].MIXS[i] = dsp[1].MIXS[i] = v;
		}
		if (rnd.chance(10))					// the 68000 changes parameters while the program runs
		{
			dsp[0].COEF[5] = dsp[1].COEF[5] = (INT16) rnd();
			dsp[0].MADRS[3] = dsp[1].MADRS[3] = (UINT16) rnd();
			dsp[0].RBP = dsp[1].RBP = rnd.below(128);
		}
		for (int i = 0; i < 2; i++)
		{
			dspjit::enabled = i == 1;
			dsp[i].SCSPRAM = ram[i].data();
			SCSPDSP_Step(&dsp[i]);
			dsp[i].SCSPRAM = nullptr;
		}
		if (memcmp(&dsp[0], &dsp[1], COMPARED))
		{
			for (size_t b = 0; b < COMPARED; b++)
				if (((UINT8 *) &dsp[0])[b] != ((UINT8 *) &dsp[1])[b])
				{
					printf("seed %llu sample %d: byte %zu (TEMP %zu MEMS %zu DEC %zu MIXS %zu EFREG %zu)\n", (unsigned long long) seed,
						sample, b, offsetof(_SCSPDSP, TEMP), offsetof(_SCSPDSP, MEMS), offsetof(_SCSPDSP, DEC),
						offsetof(_SCSPDSP, MIXS), offsetof(_SCSPDSP, EFREG));
					break;
				}
			return 1;
		}
	}
	if (ram[0] != ram[1])
	{
		printf("seed %llu: sound RAM differs\n", (unsigned long long) seed);
		return 1;
	}
	return 0;
}

double Time(bool jit)
{
	Random rnd{ 12345 };
	SCSPDSP_Init(&dsp[1]);
	Program(rnd, dsp[1]);
	for (int i = 0; i < 128; i++)
	{
		for (int k = 0; k < 4; k++)
			dsp[1].MPRO[i * 4 + k] = (UINT16) rnd();
		dsp[1].MPRO[i * 4 + 1] &= ~(0x20 << 6);
	}
	SCSPDSP_Start(&dsp[1]);
	dsp[1].SCSPRAM = ram[1].data();
	dspjit::enabled = jit;
	const auto t = std::chrono::steady_clock::now();
	for (int i = 0; i < 200000; i++)
		SCSPDSP_Step(&dsp[1]);
	return std::chrono::duration<double>(std::chrono::steady_clock::now() - t).count() * 1e9 / 200000;
}

}	// namespace

int main(int argc, char **argv)
{
	const int programs = argc > 1 ? atoi(argv[1]) : 20000;
	const UINT64 first = argc > 2 ? strtoull(argv[2], nullptr, 10) : 1;
	setvbuf(stdout, nullptr, _IOLBF, 0);
	ram[0].resize(RAM_WORDS);
	int failed = 0;
	for (int i = 0; i < programs && failed < 5; i++)
		failed += Compare(first + i);
	const double slow = Time(false), fast = Time(true);
	printf("%s: %d programs; one sample of a full program: interpreter %.0f ns, recompiler %.0f ns\n", failed ? "FAILED" : "OK", programs,
		slow, fast);
	return failed != 0;
}
