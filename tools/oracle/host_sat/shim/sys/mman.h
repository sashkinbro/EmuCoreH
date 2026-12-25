// SPDX-License-Identifier: GPL-3.0-only
// PC only: what vixl's simulator needs of it.
#pragma once
#include <stddef.h>
#include <stdlib.h>
#define PROT_NONE 0
#define PROT_READ 1
#define PROT_WRITE 2
#define PROT_EXEC 4
#define MAP_PRIVATE 2
#define MAP_ANONYMOUS 0x20
#define MAP_FAILED ((void*)-1)
static inline void* mmap(void*, size_t n, int, int, int, long) { void* p = _aligned_malloc(n, 65536); return p ? p : MAP_FAILED; }
static inline int munmap(void* p, size_t) { _aligned_free(p); return 0; }
static inline int mprotect(void*, size_t, int) { return 0; }
