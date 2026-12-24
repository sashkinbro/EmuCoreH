/**
 ** Recompiler for the DSP of the SCSP (ARM64), EmuCoreH, 2026
 **
 ** The effect program of up to 128 steps runs once for every sample of both sound chips. Here it becomes one piece of
 ** straight code with the same results as the interpreter in SCSPDSP.cpp. What a program does not use is left out:
 ** products nobody reads, the shifter where its output goes nowhere.
 **
 ** Included by SCSPDSP.cpp only.
 **/

#if defined(__aarch64__)

#include <cstddef>
#include <vector>
#include <sys/mman.h>

namespace dspjit {

typedef void (*Program)(_SCSPDSP *);

static const size_t CODE_BYTES = 64 * 1024;		// 128 steps of at most 80 instructions
static const int STABLE_SAMPLES = 32;			// the program must rest this long before it is translated

#define OFS(field)	((UINT32) offsetof(_SCSPDSP, field))

class Compiler
{
public:
	explicit Compiler(UINT32 *at) : start(at), p(at) {}

	size_t Compile(const _SCSPDSP *DSP)
	{
		const int steps = DSP->LastStep;

		// Which step's product is read by the next one
		bool productUsed[129] = {};
		for (int step = 1; step < steps; step++)
			productUsed[step - 1] = NeedsShifted(DSP->Decoded[step], step) ||
				((DSP->Decoded[step].flags & (SCSPDSP_F_BSEL | SCSPDSP_F_ZERO)) == SCSPDSP_F_BSEL);

		MovImm(MAX, 0x007FFFFF);
		MovImm(MIN, 0xFF800000);
		for (int r : { FRC, YREG, ADRS, MEMVAL, ACC })
			Mov(r, ZR);
		Ldr(DEC, OFS(DEC));
		Ldr(RBL, OFS(RBL));
		I(0x51000400 | RBL << 5 | RBL);						// sub rbl,rbl,#1
		Ldr(RBP, OFS(RBP));
		I(0x53144C00 | RBP << 5 | RBP);						// lsl rbp,rbp,#12
		I(0xF9400000 | (OFS(SCSPRAM) / 8) << 10 | RAM);		// ldr ram,[x0]
		static_assert(sizeof(_SCSPDSP::EFREG) == 32 && sizeof(_SCSPDSP::MIXS) == 64, "cleared below");
		AddImm(1, 0, OFS(EFREG));
		I(0xA9007C3F);										// stp xzr,xzr,[x1]
		I(0xA9017C3F);										// stp xzr,xzr,[x1,#16]

		for (int step = 0; step < steps; step++)
		{
			if (DSP->Decoded[step].ira >= 0x32)				// ends the program at once, as in the interpreter
			{
				Ret();
				return p - start;
			}
			Step(DSP->Decoded[step], step, productUsed[step]);
		}

		I(0x51000400 | DEC << 5 | DEC);						// sub dec,dec,#1
		Str(DEC, OFS(DEC));
		AddImm(1, 0, OFS(MIXS));
		for (int i = 0; i < 4; i++)
			I(0xA9007C3F | i * 2 << 15);					// stp xzr,xzr,[x1,#16*i]
		Ret();
		return p - start;
	}

private:
	enum { DSPREG = 0, Y = 2, X = 3, B = 4, INPUTS = 5, SHIFTED = 6, FRC = 7, YREG = 8, ADRS = 9, MEMVAL = 10, ACC = 11,
		DEC = 12, RBL = 13, RBP = 14, RAM = 15, MAX = 16, MIN = 17, ZR = 31 };		// w1 is free, x18 belongs to the system

	UINT32 *start, *p;

	void I(UINT32 v)						{ *p++ = v; }
	void Ret()								{ I(0xD65F03C0); }
	void Mov(int d, int m)					{ if (d != m) I(0x2A0003E0 | m << 16 | d); }
	void MovImm(int d, UINT32 v)			{ I(0x52800000 | (v & 0xFFFF) << 5 | d); if (v >> 16) I(0x72A00000 | (v >> 16) << 5 | d); }
	void AddImm(int d, int n, UINT32 v)		// 64 bit, below 16 MB
	{
		if (v >> 12) { I(0x91400000 | (v >> 12) << 10 | n << 5 | d); n = d; }
		I(0x91000000 | (v & 0xFFF) << 10 | n << 5 | d);
	}
	void Ldr(int t, UINT32 ofs, int n = 0)	{ I(0xB9400000 | (ofs / 4) << 10 | n << 5 | t); }
	void Str(int t, UINT32 ofs, int n = 0)	{ I(0xB9000000 | (ofs / 4) << 10 | n << 5 | t); }
	void Ldrh(int t, UINT32 ofs)			{ I(0x79400000 | (ofs / 2) << 10 | t); }
	void Ldrsh(int t, UINT32 ofs)			{ I(0x79C00000 | (ofs / 2) << 10 | t); }
	void Strh(int t, UINT32 ofs)			{ I(0x79000000 | (ofs / 2) << 10 | t); }
	void Add(int d, int n, int m)			{ I(0x0B000000 | m << 16 | n << 5 | d); }
	void OrrLsl(int d, int n, int m, int s)	{ I(0x2A000000 | m << 16 | s << 10 | n << 5 | d); }
	void Asr(int d, int n, int s)			{ I(0x13007C00 | s << 16 | n << 5 | d); }
	void Ubfx(int d, int n, int lsb, int w)	{ I(0x53000000 | lsb << 16 | (lsb + w - 1) << 10 | n << 5 | d); }
	void Sbfx(int d, int n, int lsb, int w)	{ I(0x13000000 | lsb << 16 | (lsb + w - 1) << 10 | n << 5 | d); }
	void Ubfiz(int d, int n, int lsb, int w){ I(0x53000000 | (32 - lsb) << 16 | (w - 1) << 10 | n << 5 | d); }
	void Sbfiz(int d, int n, int lsb, int w){ I(0x13000000 | (32 - lsb) << 16 | (w - 1) << 10 | n << 5 | d); }
	void Cmp(int n, int m)					{ I(0x6B00001F | m << 16 | n << 5); }
	void CmpImm(int n, UINT32 v)			{ I(0x7100001F | v << 10 | n << 5); }
	void Csel(int d, int n, int m, int cond){ I(0x1A800000 | m << 16 | cond << 12 | n << 5 | d); }
	enum { LO = 3, HI = 8, LT = 11, GT = 12 };

	static bool NeedsShifted(const _SCSPDSPDecodedStep &ds, int step)
	{
		return (ds.flags & (SCSPDSP_F_TWT | SCSPDSP_F_FRCL | SCSPDSP_F_EWT)) || ((ds.flags & SCSPDSP_F_ADRL) && ds.shift == 3) ||
			((step & 1) && (ds.flags & SCSPDSP_F_MWT));
	}

	void TempAddress(int index)				// x1 + OFS(TEMP) = &TEMP[(index + DEC) & 0x7F]
	{
		I(0x11000000 | index << 10 | DEC << 5 | 1);			// add w1,dec,#index
		I(0x12001800 | 1 << 5 | 1);							// and w1,w1,#0x7F
		I(0x8B204800 | 1 << 16 | DSPREG << 5 | 1);			// add x1,x0,w1,uxtw #2
	}

	void Step(const _SCSPDSPDecodedStep &ds, int step, bool productUsed)
	{
		const UINT32 flags = ds.flags;
		const bool write = (step & 1) && (flags & SCSPDSP_F_MWT), read = (step & 1) && (flags & SCSPDSP_F_MRD);

		// Inputs
		const bool usesInputs = ((flags & SCSPDSP_F_XSEL) && productUsed) || (flags & SCSPDSP_F_YRL) ||
			((flags & SCSPDSP_F_ADRL) && ds.shift != 3);
		if (usesInputs)
		{
			if ((flags & SCSPDSP_F_IWT) && ds.ira == ds.iwa)
				Mov(INPUTS, MEMVAL);
			else if (ds.ira <= 0x1F)
			{
				Ldr(INPUTS, OFS(MEMS) + 4 * ds.ira);
				Sbfx(INPUTS, INPUTS, 0, 24);
			}
			else if (ds.ira <= 0x2F)
			{
				Ldr(INPUTS, OFS(MIXS) + 4 * (ds.ira - 0x20));
				Sbfiz(INPUTS, INPUTS, 4, 20);
			}
			else
			{
				Ldrh(INPUTS, OFS(EXTS) + 2 * (ds.ira - 0x30));
				Sbfiz(INPUTS, INPUTS, 8, 16);
			}
		}
		if (flags & SCSPDSP_F_IWT)
			Str(MEMVAL, OFS(MEMS) + 4 * ds.iwa);

		// The shifter works on the product of the step before
		if (NeedsShifted(ds, step))
			switch (ds.shift)
			{
			case 0: case 1:
				if (ds.shift)
					I(0x531F7800 | ACC << 5 | SHIFTED);		// lsl shifted,acc,#1
				Cmp(ds.shift ? SHIFTED : ACC, MAX);
				Csel(SHIFTED, MAX, ds.shift ? SHIFTED : ACC, GT);
				Cmp(SHIFTED, MIN);
				Csel(SHIFTED, MIN, SHIFTED, LT);
				break;
			case 2:	Sbfiz(SHIFTED, ACC, 1, 23); break;
			default: Sbfx(SHIFTED, ACC, 0, 24); break;
			}

		// The new product
		if (productUsed)
		{
			const bool zero = flags & SCSPDSP_F_ZERO, xIn = flags & SCSPDSP_F_XSEL, bACC = flags & SCSPDSP_F_BSEL;
			int b = B, x = X;
			if (!xIn || (!zero && !bACC))
			{
				TempAddress(ds.tra);
				Ldr(X, OFS(TEMP), 1);
				Sbfx(X, X, 0, 24);
			}
			if (!zero)
			{
				b = bACC ? ACC : X;
				if (flags & SCSPDSP_F_NEGB)
				{
					I(0x4B0003E0 | b << 16 | B);			// neg
					b = B;
				}
			}
			if (xIn)
				x = INPUTS;
			switch (ds.ysel)
			{
			case 0:	Sbfx(Y, FRC, 0, 13); break;
			case 1:	Ldrsh(Y, OFS(COEF) + 2 * ds.coef); Asr(Y, Y, 3); break;
			case 2:	Sbfx(Y, YREG, 11, 13); break;
			default: Ubfx(Y, YREG, 4, 12); break;
			}
			I(0x9B207C00 | Y << 16 | x << 5 | Y);			// smull y,x,y
			I(0xD34CFC00 | Y << 5 | Y);						// lsr y,y,#12
			if (zero)	Mov(ACC, Y);
			else		Add(ACC, Y, b);
		}
		if (flags & SCSPDSP_F_YRL)
			Mov(YREG, INPUTS);

		if (flags & SCSPDSP_F_TWT)
		{
			TempAddress(ds.twa);
			Str(SHIFTED, OFS(TEMP), 1);
		}
		if (flags & SCSPDSP_F_FRCL)
		{
			if (ds.shift == 3)	Ubfx(FRC, SHIFTED, 0, 12);
			else				Ubfx(FRC, SHIFTED, 11, 13);
		}
		if (read || write)
			Memory(ds, read, write);
		if (flags & SCSPDSP_F_ADRL)
		{
			if (ds.shift == 3)	Ubfx(ADRS, SHIFTED, 12, 12);
			else				Asr(ADRS, INPUTS, 16);
		}
		if (flags & SCSPDSP_F_EWT)
		{
			Ldrh(1, OFS(EFREG) + 2 * ds.ewa);
			I(0x0B800000 | SHIFTED << 16 | 8 << 10 | 1 << 5 | 1);	// add w1,w1,shifted,asr #8
			Strh(1, OFS(EFREG) + 2 * ds.ewa);
		}
	}

	void Memory(const _SCSPDSPDecodedStep &ds, bool read, bool write)
	{
		const UINT32 flags = ds.flags;
		const bool table = flags & SCSPDSP_F_TABLE;
		Ldrh(1, OFS(MADRS) + 2 * ds.masa);
		if (!table)
			Add(1, 1, DEC);
		if (flags & SCSPDSP_F_ADREB)
		{
			Ubfx(2, ADRS, 0, 12);
			Add(1, 1, 2);
		}
		if (flags & SCSPDSP_F_NXADR)
			I(0x11000400 | 1 << 5 | 1);						// add w1,w1,#1
		if (table)	Ubfx(1, 1, 0, 16);
		else		I(0x0A000000 | RBL << 16 | 1 << 5 | 1);	// and w1,w1,rbl
		Add(1, 1, RBP);
		I(0x7100001F | 1u << 22 | 0x80 << 10 | 1 << 5);		// cmp w1,#0x80000
		Csel(1, 1, ZR, LO);
		I(0x8B204400 | 1 << 16 | RAM << 5 | 1);				// add x1,ram,w1,uxtw #1

		if (read)
		{
			I(0x79400000 | 1 << 5 | 2);						// ldrh w2,[x1]
			if (flags & SCSPDSP_F_NOFL)
				I(0x53185C00 | 2 << 5 | MEMVAL);			// lsl memval,w2,#8
			else
			{
				Ubfiz(MEMVAL, 2, 11, 11);
				Sbfx(3, 2, 15, 1);
				OrrLsl(MEMVAL, MEMVAL, 3, 23);				// the sign and all above
				Ubfx(3, 2, 15, 1);
				I(0x52000000 | 3 << 5 | 4);					// eor w4,w3,#1
				Ubfx(2, 2, 11, 4);
				CmpImm(2, 11);
				Csel(3, 3, 4, HI);
				OrrLsl(MEMVAL, MEMVAL, 3, 22);
				MovImm(4, 11);
				Csel(2, 4, 2, HI);
				I(0x1AC02800 | 2 << 16 | MEMVAL << 5 | MEMVAL);	// asr memval,memval,w2
			}
		}
		if (write)
		{
			if (flags & SCSPDSP_F_NOFL)
				Asr(2, SHIFTED, 8);
			else
			{
				I(0x4A000400 | SHIFTED << 16 | SHIFTED << 5 | 2);	// eor w2,shifted,shifted,lsl #1
				Ubfx(2, 2, 0, 24);
				I(0x32150000 | 2 << 5 | 2);					// orr w2,w2,#0x800
				I(0x5AC01000 | 2 << 5 | 2);					// clz w2,w2
				I(0x51002000 | 2 << 5 | 2);					// sub w2,w2,#8: the exponent
				MovImm(3, 11);
				Cmp(2, 3);
				Csel(3, 3, 2, HI);
				I(0x1AC02000 | 3 << 16 | SHIFTED << 5 | 3);	// lsl w3,shifted,w3
				Ubfx(3, 3, 11, 11);
				OrrLsl(2, 3, 2, 11);
				Ubfx(3, SHIFTED, 23, 1);
				OrrLsl(2, 2, 3, 15);
			}
			I(0x79000000 | 1 << 5 | 2);						// strh w2,[x1]
		}
	}
};

#undef OFS

struct Slot
{
	const _SCSPDSP *owner = nullptr;
	UINT32 *code = nullptr;
	int rest = 0;			// samples since the program has changed
	bool valid = false;
};

static Slot slots[2];
static bool enabled = true;		// the test compares with the interpreter

static Slot *Find(const _SCSPDSP *DSP)
{
	for (Slot &s : slots)
		if (s.owner == DSP)
			return &s;
	for (Slot &s : slots)
		if (!s.owner)
		{
			void *m = mmap(nullptr, CODE_BYTES, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
			s.owner = DSP;
			s.code = m == MAP_FAILED ? nullptr : (UINT32 *) m;
			return &s;
		}
	return nullptr;
}

// The program was replaced or decoded again
static void Invalidate(const _SCSPDSP *DSP)
{
	if (Slot *s = Find(DSP))
	{
		s->valid = false;
		s->rest = 0;
	}
}

// Returns whether the sample is done
static inline bool Run(_SCSPDSP *DSP)
{
	Slot *s = Find(DSP);
	if (!s || !s->code || !enabled)
		return false;
	if (__builtin_expect(!s->valid, 0))
	{
		if (++s->rest < STABLE_SAMPLES)
			return false;
		const size_t words = Compiler(s->code).Compile(DSP);
		__builtin___clear_cache((char *) s->code, (char *) (s->code + words));
		s->valid = true;
	}
	((Program) s->code)(DSP);
	return true;
}

}	// namespace dspjit

#endif
