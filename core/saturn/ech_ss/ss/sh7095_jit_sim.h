// The recompiler on a PC: the ARM64 code runs in a simulator (tools/oracle). Not part of the app.
#include <new>
#include <unordered_map>
extern "C" void SimulateARM64(const void* entry, const uint64_t* args, uint64_t* results);
#define SimulateSH2(entry, cpu, code, until, ts, ma, cache, lru) \
 ({ const uint64_t a[7] = { (uint64_t)(uintptr_t)(cpu), (uint64_t)(uintptr_t)(code), (uint32_t)(until), (uint32_t)(ts), (uint32_t)(ma), (uint64_t)(uintptr_t)(cache), (uint64_t)(uintptr_t)(lru) }; uint64_t o[2]; SimulateARM64(entry, a, o); Result res = { o[0], o[1] }; res; })
#undef assert
#define assert(x) ((x) ? (void)0 : (fprintf(stderr, "assert %s:%d %s\n", __FILE__, __LINE__, #x), fflush(stderr), abort()))
