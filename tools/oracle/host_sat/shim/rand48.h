// SPDX-License-Identifier: GPL-3.0-only
// What vixl's simulator needs of a POSIX system, on Windows.
#pragma once
#include <stdint.h>
static inline uint64_t next48(unsigned short x[3]) { uint64_t v = x[0] | (uint64_t)x[1] << 16 | (uint64_t)x[2] << 32; v = (v * 0x5DEECE66DULL + 0xB) & 0xFFFFFFFFFFFFULL; x[0] = v; x[1] = v >> 16; x[2] = v >> 32; return v; }
static inline long nrand48(unsigned short x[3]) { return (long)(next48(x) >> 17); }
static inline long jrand48(unsigned short x[3]) { return (long)(int32_t)(next48(x) >> 16); }
#include <io.h>
static inline int pipe(int f[2]) { return _pipe(f, 4096, 0x8000); }
