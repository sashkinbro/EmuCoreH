// SPDX-License-Identifier: GPL-3.0-only
// A small and quick interpreter of the ARM64 instructions the recompiler may use. Checked against vixl (SIM_VIXL=1 uses that one).
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
typedef uint64_t u64; typedef uint32_t u32; typedef int64_t s64; typedef int32_t s32;
static inline u64 ror(u64 v, unsigned r, unsigned w) { r %= w; if (w == 32) { u32 x = (u32)v; return r ? (x >> r | x << (32 - r)) : x; } return r ? (v >> r | v << (64 - r)) : v; }
static u64 bitmask(unsigned N, unsigned imms, unsigned immr, bool wantw, u64* tmask) {
    unsigned len = 31 - __builtin_clz((N << 6) | (~imms & 0x3F)), esize = 1u << len, lv = esize - 1, S = imms & lv, R = immr & lv, d = (S - R) & lv;
    u64 em = esize == 64 ? ~0ull : (1ull << esize) - 1, we = S == 63 ? ~0ull : (1ull << (S + 1)) - 1, te = d == 63 ? ~0ull : (1ull << (d + 1)) - 1;
    u64 r = R ? ((we >> R | we << (esize - R)) & em) : we;
    for (unsigned s = esize; s < 64; s *= 2) { r |= r << s; te |= te << s; }
    if (tmask) *tmask = te; return r;
}
struct St { u64 x[33]; bool N, Z, C, V; const u32* pc; };
static inline bool cond(const St& s, unsigned c) {
    bool r; switch (c >> 1) { case 0: r = s.Z; break; case 1: r = s.C; break; case 2: r = s.N; break; case 3: r = s.V; break; case 4: r = s.C && !s.Z; break; case 5: r = s.N == s.V; break; case 6: r = s.N == s.V && !s.Z; break; default: return true; }
    return (c & 1) ? !r : r;
}
static inline u64 addc(St& s, u64 a, u64 b, unsigned c, bool sf, bool set) {
    if (sf) { unsigned __int128 t = (unsigned __int128)a + b + c; u64 r = (u64)t; if (set) { s.N = r >> 63; s.Z = !r; s.C = (t >> 64) != 0; s.V = ((a ^ r) & (b ^ r)) >> 63; } return r; }
    u64 t = (u64)(u32)a + (u32)b + c; u32 r = (u32)t; if (set) { s.N = r >> 31; s.Z = !r; s.C = t >> 32; s.V = (((u32)a ^ r) & ((u32)b ^ r)) >> 31; } return r;
}
[[noreturn]] static void bad(const u32* pc) { std::fprintf(stderr, "fastsim: unknown %08x\n", *pc); std::fflush(stderr); std::abort(); }
static inline u64 shifted(u64 v, unsigned t, unsigned n, bool sf) {
    if (!n) return sf ? v : (u32)v;
    switch (t) { case 0: v <<= n; break; case 1: v = sf ? v >> n : (u32)v >> n; break; case 2: v = sf ? (u64)((s64)v >> n) : (u64)(u32)((s32)v >> n); break; default: v = ror(v, n, sf ? 64 : 32); }
    return sf ? v : (u32)v;
}
static inline u64 extended(u64 v, unsigned o) { switch (o) { case 0: return (uint8_t)v; case 1: return (uint16_t)v; case 2: return (u32)v; case 3: return v; case 4: return (s64)(int8_t)v; case 5: return (s64)(int16_t)v; case 6: return (s64)(s32)v; default: return v; } }
static inline bool step(St& s) {        // false: returned
    const u32 i = *s.pc; const u32* next = s.pc + 1;
    u64* X = s.x; // x[31]: SP, x[32]: zero
    const unsigned d = i & 31, n = (i >> 5) & 31, m = (i >> 16) & 31; const bool sf = i >> 31;
    #define R(r) ((r) == 31 ? 0 : X[r])
    #define W(r, v) do { u64 v_ = (v); if ((r) != 31) X[r] = sf ? v_ : (u32)v_; } while (0)
    switch ((i >> 24) & 0x1F) {
    case 0x0A: { u64 b = shifted(R(m), (i >> 22) & 3, (i >> 10) & 63, sf); if (i & (1 << 21)) b = ~b; u64 a = R(n), r; unsigned op = (i >> 29) & 3; r = op == 0 || op == 3 ? a & b : op == 1 ? a | b : a ^ b; if (!sf) r = (u32)r; if (op == 3) { s.N = sf ? r >> 63 : r >> 31; s.Z = !r; s.C = s.V = false; } W(d, r); break; }
    case 0x0B: { u64 b; u64 a; bool S = i & (1 << 29);
        if (i & (1 << 21)) { b = extended(R(m), (i >> 13) & 7) << ((i >> 10) & 7); a = X[n]; } else { b = shifted(R(m), (i >> 22) & 3, (i >> 10) & 63, sf); a = R(n); }
        bool sub = i & (1 << 30); u64 r = addc(s, a, sub ? ~b : b, sub, sf, S); if (!S && (i & (1 << 21)) && d == 31) X[31] = r; else W(d, r); break; }
    case 0x11: { u64 b = (i >> 10) & 0xFFF; if (i & (1 << 22)) b <<= 12; if (i & (1 << 23)) bad(s.pc); bool S = i & (1 << 29), sub = i & (1 << 30); u64 r = addc(s, X[n], sub ? ~b : b, sub, sf, S); if (!S && d == 31) X[31] = r; else W(d, r); break; }
    case 0x12: if (i & (1 << 23)) { // move wide
            unsigned sh = ((i >> 21) & 3) * 16; u64 v = (u64)((i >> 5) & 0xFFFF) << sh; unsigned op = (i >> 29) & 3; if (op == 0) v = ~v; else if (op == 3) v |= R(d) & ~(0xFFFFull << sh); W(d, v);
        } else { u64 b = bitmask((i >> 22) & 1, (i >> 10) & 63, (i >> 16) & 63, false, nullptr), a = R(n), r; unsigned op = (i >> 29) & 3; if (!sf) b = (u32)b; r = op == 0 || op == 3 ? a & b : op == 1 ? a | b : a ^ b; if (!sf) r = (u32)r; if (op == 3) { s.N = sf ? r >> 63 : r >> 31; s.Z = !r; s.C = s.V = false; W(d, r); } else if (d == 31) X[31] = r; else X[d] = r; } break;
    case 0x13: if (i & (1 << 23)) { unsigned l = (i >> 10) & 63; if (sf) W(d, l ? R(n) << (64 - l) | R(m) >> l : R(m)); else W(d, l ? (u32)R(n) << (32 - l) | (u32)R(m) >> l : (u32)R(m)); }
        else { unsigned immr = (i >> 16) & 63, imms = (i >> 10) & 63, op = (i >> 29) & 3, w = sf ? 64 : 32; u64 tm, wm = bitmask((i >> 22) & 1, imms, immr, false, &tm); u64 src = sf ? R(n) : (u32)R(n), bot = ror(src, immr, w) & wm, r;
            if (op == 1) { u64 dst = R(d); bot |= dst & ~wm; r = (dst & ~tm) | (bot & tm); } else { u64 top = op == 0 && ((src >> imms) & 1) ? ~0ull : 0; r = (top & ~tm) | (bot & tm); } W(d, r); } break;
    case 0x0D: { static uint8_t V[32][16]; unsigned op = (i >> 22) & 0x3FF, t2 = (i >> 10) & 31; if (op != 0x2B4 && op != 0x2B5) bad(s.pc); uint8_t* a = (uint8_t*)(uintptr_t)X[n] + ((s32)(i << 10) >> 25) * 16; if (op & 1) { memcpy(V[d], a, 16); memcpy(V[t2], a + 16, 16); } else { memcpy(a, V[d], 16); memcpy(a + 16, V[t2], 16); } break; }
    case 0x10: { s64 o = (s64)((s32)(((i >> 5) & 0x7FFFF) << 13) >> 11) | ((i >> 29) & 3); if (sf) bad(s.pc); if (d != 31) X[d] = (u64)(uintptr_t)s.pc + o; break; }
    case 0x14: case 0x15: case 0x16: case 0x17:
        if ((i >> 26) == 5 || (i >> 26) == 0x25) { if (sf) X[30] = (u64)(uintptr_t)next; next = s.pc + ((s32)(i << 6) >> 6); break; }
        if ((i & 0xFF000010) == 0x54000000) { if (cond(s, i & 15)) next = s.pc + ((s32)(i << 8) >> 13); break; }
        if ((i & 0x7E000000) == 0x34000000) { u64 v = sf ? R(d) : (u32)R(d); if ((v != 0) == ((i >> 24) & 1)) next = s.pc + ((s32)(i << 8) >> 13); break; }
        if ((i & 0x7E000000) == 0x36000000) { unsigned b = (i >> 19 & 31) | (i >> 31) << 5; if (((R(d) >> b) & 1) == ((i >> 24) & 1)) next = s.pc + ((s32)(i << 13) >> 18); break; }
        if ((i & 0xFF9FFC1F) == 0xD61F0000) { u64 t = X[n]; unsigned op = (i >> 21) & 3; if (op == 1) X[30] = (u64)(uintptr_t)next; if (op == 2 && !t) return false; next = (const u32*)(uintptr_t)t; break; }
        if (i == 0xD503201F) break;
        bad(s.pc);
    case 0x1A: { unsigned k = (i >> 21) & 7; unsigned c = (i >> 12) & 15;
        if (k == 0) { bool sub = i & (1 << 30); u64 b = R(m); W(d, addc(s, R(n), sub ? ~b : b, s.C, sf, i & (1 << 29))); }
        else if (k == 2) { if (cond(s, c)) { u64 b = (i & (1 << 11)) ? m : R(m); bool sub = i & (1 << 30); addc(s, R(n), sub ? ~b : b, sub, sf, true); } else { s.N = i & 8; s.Z = i & 4; s.C = i & 2; s.V = i & 1; } }
        else if (k == 4) { bool op = i & (1 << 30), o2 = i & (1 << 10); if (cond(s, c)) W(d, R(n)); else { u64 b = R(m); if (op) b = ~b; if (o2) b++; W(d, b); } }
        else if (k == 6 && !(i & (1 << 30))) { unsigned o = (i >> 10) & 63, w = sf ? 64 : 32; u64 b = R(m); unsigned a = b & (w - 1); if (o == 2) { u64 q = sf ? b : (u32)b, p = sf ? R(n) : (u32)R(n); W(d, q ? p / q : 0); } else if (o == 3) { if (sf) { s64 q = (s64)b, p = (s64)R(n); W(d, q == 0 ? 0 : q == -1 ? (u64)0 - (u64)p : (u64)(p / q)); } else { s32 q = (s32)b, p = (s32)R(n); W(d, (u32)(q == 0 ? 0 : q == -1 ? (s32)(0u - (u32)p) : p / q)); } } else if (o >= 8 && o <= 11) W(d, shifted(R(n), o - 8, a, sf)); else bad(s.pc); }
        else if (k == 6) { unsigned o = (i >> 10) & 63; u64 v = R(n); if (o == 4) W(d, sf ? (v ? __builtin_clzll(v) : 64) : ((u32)v ? __builtin_clz((u32)v) : 32)); else if (o == 1 && !sf) W(d, (((u32)v & 0xFF00FF) << 8) | (((u32)v >> 8) & 0xFF00FF)); else if (o == 2 && !sf) W(d, __builtin_bswap32((u32)v)); else if (o == 0 && !sf) { u32 r = 0; for (int q = 0; q < 32; q++) r |= ((u32)v >> q & 1) << (31 - q); W(d, r); } else bad(s.pc); }
        else bad(s.pc); break; }
    case 0x1B: { unsigned k = (i >> 21) & 7, a = (i >> 10) & 31; bool sub = i & (1 << 15); u64 p; if (k == 0) p = R(n) * R(m); else if (k == 1) p = (u64)((s64)(s32)R(n) * (s32)R(m)); else if (k == 5) p = (u64)(u32)R(n) * (u32)R(m); else bad(s.pc); W(d, sub ? R(a) - p : R(a) + p); break; }
    case 0x18: { if (i & (1 << 31)) bad(s.pc); const char* a = (const char*)(s.pc + ((s32)(i << 8) >> 13)); u64 v = 0; memcpy(&v, a, (i >> 30) & 1 ? 8 : 4); if (d != 31) X[d] = v; break; }
    case 0x08: case 0x09: { if (((i >> 23) & 7) < 1 || (i & (1 << 26)) || ((i >> 30) != 0 && (i >> 30) != 2)) bad(s.pc); unsigned mode = (i >> 23) & 3, sz = sf ? 8 : 4, t2 = (i >> 10) & 31; if (!(i & (1 << 29))) bad(s.pc); s64 o = (s64)((s32)(i << 10) >> 25) * sz; u64 a = X[n]; if (mode != 1) a += o;
        if (i & (1 << 22)) { u64 u = 0, v = 0; memcpy(&u, (void*)a, sz); memcpy(&v, (void*)(a + sz), sz); if (d != 31) X[d] = u; if (t2 != 31) X[t2] = v; } else { u64 u = R(d), v = R(t2); memcpy((void*)a, &u, sz); memcpy((void*)(a + sz), &v, sz); } if (mode & 1) X[n] += o; break; }
    case 0x19: goto mem;
    default: bad(s.pc);
    mem: { if (i & (1 << 26)) bad(s.pc); u64 a = X[n] + ((u64)((i >> 10) & 0xFFF) << (i >> 30)); goto acc;
        acc: unsigned lg = i >> 30, op = (i >> 22) & 3; u64 v = 0;
        if (op == 0) { v = R(d); memcpy((void*)a, &v, 1u << lg); } else { memcpy(&v, (void*)a, 1u << lg); if (op >= 2) { v = extended(v, 4 + lg); if (op == 3) v = (u32)v; } if (d != 31) X[d] = v; }
        break; }
    }
    s.pc = next; return true;
}
static inline bool step_mem18(St& s) { // 0x38: unscaled, pre, post, register offset
    const u32 i = *s.pc; const unsigned d = i & 31, n = (i >> 5) & 31, m = (i >> 16) & 31; u64* X = s.x; unsigned lg = i >> 30, op = (i >> 22) & 3; u64 a = X[n], v = 0;
    if (i & (1 << 21)) { if (((i >> 10) & 3) != 2) bad(s.pc); a += extended(R(m), (i >> 13) & 7) << ((i >> 12) & 1 ? lg : 0); }
    else { s64 o = (s32)(i << 11) >> 23; unsigned md = (i >> 10) & 3; if (md == 2) bad(s.pc); if (md != 1) a += o; if (md & 1) X[n] += o; }
    if (op == 0) { v = R(d); memcpy((void*)a, &v, 1u << lg); } else { memcpy(&v, (void*)a, 1u << lg); if (op >= 2) { v = extended(v, 4 + lg); if (op == 3) v = (u32)v; } if (d != 31) X[d] = v; }
    s.pc++; return true;
}
extern "C" void SimulateVixl(const void* entry, const uint64_t* a, uint64_t* r);
#include <csignal>
extern "C" void DisasmARM64(const uint32_t* from, const uint32_t* to, FILE* f);
static St* cur;
extern "C" void SimCheckSH2(const uint32_t* at);
static void crash(int) { std::fprintf(stderr, "crash at %p\n", (void*)cur->pc); for (int i = 0; i < 31; i++) std::fprintf(stderr, "x%d=%llx%c", i, (unsigned long long)cur->x[i], i % 6 == 5 ? '\n' : ' '); std::fprintf(stderr, "\n"); std::fflush(stderr); DisasmARM64(cur->pc - 24, cur->pc + 4, stderr); std::fflush(stderr); std::_Exit(9); }
extern "C" void SimulateARM64(const void* entry, const uint64_t* a, uint64_t* r) {
    static const bool slow = getenv("SIM_VIXL") != nullptr; if (slow) return SimulateVixl(entry, a, r);
    alignas(16) static u64 stack[512]; static St s; if (!cur) { cur = &s; signal(SIGSEGV, crash); } for (int i = 0; i < 7; i++) s.x[i] = a[i]; for (int i = 7; i < 31; i++) s.x[i] = 0x5A5A5A5A5A5A5A5Aull; s.x[30] = 0; s.x[31] = (u64)(uintptr_t)(stack + 500); s.x[32] = 0; s.N = s.Z = s.C = s.V = false; s.pc = (const u32*)entry;
    for (;;) {
        if (*s.pc == 0x0000F001) { SimCheckSH2(s.pc); s.pc++; continue; }
        if (*s.pc == 0x0000F002) { SimCheckSH2((const uint32_t*)(uintptr_t)s.x[10]); s.pc++; continue; }	// the block in x10
        if (*s.pc == 0x0000F000) { struct Two { u64 a, b; }; Two t = ((Two (*)(void*, u32, u32))(uintptr_t)s.x[9])((void*)(uintptr_t)s.x[0], (u32)s.x[1], (u32)s.x[2]); for (int i = 0; i < 18; i++) s.x[i] = 0x5A5A5A5A5A5A5A5Aull; s.x[30] = 0x77; s.x[0] = t.a; s.x[1] = t.b; s.pc++; continue; }
        if ((*s.pc & 0x3F000000) == 0x38000000) step_mem18(s); else if (!step(s)) break; }
    r[0] = s.x[0]; r[1] = s.x[1];
}
