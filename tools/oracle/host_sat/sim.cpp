// SPDX-License-Identifier: GPL-3.0-only
// vixl's simulator and disassembler for the SH-2 recompiler.
#include "aarch64/simulator-aarch64.h"
#include "aarch64/decoder-aarch64.h"
#include "aarch64/disasm-aarch64.h"
using namespace vixl::aarch64;
extern "C" void SimulateVixl(const void* entry, const uint64_t* a, uint64_t* r)
{
 static Decoder decoder; static Simulator sim(&decoder);
 for(int i = 0; i < 7; i++) sim.WriteXRegister(i, (int64_t)a[i]);
 for(int i = 7; i < 18; i++) sim.WriteXRegister(i, 0x5A5A5A5A5A5A5A5All);
 sim.RunFrom(reinterpret_cast<const Instruction*>(entry));
 r[0] = sim.ReadXRegister(0); r[1] = sim.ReadXRegister(1);
}
extern "C" void DisasmARM64(const uint32_t* from, const uint32_t* to, FILE* f)
{
 Decoder d; PrintDisassembler dis(f); d.AppendVisitor(&dis);
 for(; from < to; from++) d.Decode(reinterpret_cast<const Instruction*>(from));
}
