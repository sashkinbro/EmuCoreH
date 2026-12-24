#ifndef __ECH_TYPES
#define __ECH_TYPES

#include <assert.h>
#include <stdint.h>

#ifdef __cplusplus
#include <type_traits>
#endif

typedef int8_t int8;
typedef int16_t int16;
typedef int32_t int32; 
typedef int64_t int64;

typedef uint8_t uint8;  
typedef uint16_t uint16;
typedef uint32_t uint32;
typedef uint64_t uint64;

#include <retro_inline.h>

#ifdef __GNUC__
#define ECH_UNLIKELY(n) __builtin_expect((n) != 0, 0)
#define ECH_LIKELY(n) __builtin_expect((n) != 0, 1)

  #define NO_INLINE __attribute__((noinline))

  #if defined(__386__) || defined(__i386__) || defined(__i386) || defined(_M_IX86) || defined(_M_I386)
    #define ECH_FASTCALL __attribute__((fastcall))
  #else
    #define ECH_FASTCALL
  #endif

  #define ECH_ALIGN(n)	__attribute__ ((aligned (n)))
  #define ECH_FORMATSTR(a,b,c) __attribute__ ((format (a, b, c)));
  #define ECH_WARN_UNUSED_RESULT __attribute__ ((warn_unused_result))
  #define ECH_NOWARN_UNUSED __attribute__((unused))

#elif defined(_MSC_VER)
  #define NO_INLINE
#define ECH_LIKELY(n) ((n) != 0)
#define ECH_UNLIKELY(n) ((n) != 0)

  #define ECH_FASTCALL

  //#define ECH_ALIGN(n) __declspec(align(n))
#define ECH_ALIGN(n)

  #define ECH_FORMATSTR(a,b,c)

  #define ECH_WARN_UNUSED_RESULT
  #define ECH_NOWARN_UNUSED

#else
  #error "Not compiling with GCC nor MSVC"
  #define NO_INLINE

  #define ECH_FASTCALL

  #define ECH_ALIGN(n)

  #define ECH_FORMATSTR(a,b,c)

  #define ECH_WARN_UNUSED_RESULT

#endif

#define ECH_HOT
#define ECH_COLD
#define NO_CLONE

#ifdef __cplusplus
template<typename T> typename std::remove_all_extents<T>::type* MDAP(T* v) { return (typename std::remove_all_extents<T>::type*)v; }
#include "error.h"
#endif

#endif
