cmake_minimum_required(VERSION 3.22)
project(ech_ss_libretro LANGUAGES C CXX)
if(NOT ANDROID OR NOT ANDROID_ABI STREQUAL "arm64-v8a")
  message(FATAL_ERROR "ECH-SS currently supports Android arm64-v8a only")
endif()
# One CHD library, with zstd, for this core and the Dreamcast one.
set(SATURN_CHDR ${CMAKE_CURRENT_SOURCE_DIR}/../dreamcast/core/deps/libchdr)
include(sources.cmake)
add_library(saturn_libretro SHARED ${ECH_SS_SOURCES})
set_target_properties(saturn_libretro PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED YES
  CXX_STANDARD 11 CXX_STANDARD_REQUIRED YES PREFIX "lib" OUTPUT_NAME "emucore_saturn")
target_include_directories(saturn_libretro PRIVATE
  . ech_ss ech_ss/include ech_ss/hw_cpu ech_ss/ss ech_ss/cdrom
  libretro-common/include
  ${SATURN_CHDR}/include ${SATURN_CHDR}/deps/lzma-24.05/include ${SATURN_CHDR}/deps/zlib-1.3.1
  ${SATURN_CHDR}/deps/zstd-1.5.6/lib)
target_compile_definitions(saturn_libretro PRIVATE
  NDEBUG
  $<$<CONFIG:Debug>:SATURN_ENABLE_DIAGNOSTICS=1>
  __LIBRETRO__ _LOW_ACCURACY_ INLINE=inline WANT_SATURN_EMU
  PSS_STYLE=1 NEED_CD=1 NEED_BPP=32 WANT_32BPP NEED_DEINTERLACER
  WANT_THREADING HAVE_THREADS NEED_TREMOR FRONTEND_SUPPORTS_RGB565
  HAVE_CHD Z7_ST SIZEOF_DOUBLE=8 SIZEOF_VOID_P=8
  PACKAGE="ech_ss" STDC_HEADERS __STDC_LIMIT_MACROS __STDC_CONSTANT_MACROS
  MPC_FIXED_POINT HAVE_UNISTD_H)
# The SH2 interpreter and VDP/SCSP rasterizers are the hot path on Android.
# Keep frame pointers and stack canaries out of them: the emulator has no
# untrusted native input, and the canary setup/teardown shows up in every
# emulated instruction dispatch. -fno-unwind-tables also keeps the generated
# interpreter small enough to stay friendly to the phone's instruction cache.
# Do not tune for a fixed Cortex-A76: the current Snapdragon and Dimensity
# cores use different out-of-order pipelines and the scheduling hint only
# pessimizes them.
target_compile_options(saturn_libretro PRIVATE
  -O3
  -fomit-frame-pointer -fno-stack-protector
  -fno-unwind-tables -fno-asynchronous-unwind-tables
  -fno-semantic-interposition -fno-math-errno -fno-trapping-math
  -fvisibility=hidden -fno-strict-aliasing -fwrapv
  -Wno-sign-compare -Wno-unused-variable -Wno-unused-function -Wno-uninitialized
  -Wno-strict-aliasing)
target_link_options(saturn_libretro PRIVATE
  "-Wl,-z,max-page-size=16384" "-Wl,-z,common-page-size=16384"
  "-Wl,--no-undefined" "-Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/link.T")
target_link_libraries(saturn_libretro PRIVATE log android m)
include(${CMAKE_CURRENT_SOURCE_DIR}/../pgo/EmuCoreLto.cmake)
emucore_enable_lto(saturn_libretro)
include(${CMAKE_CURRENT_SOURCE_DIR}/../pgo/EmuCorePgo.cmake)
emucore_enable_pgo(saturn_libretro saturn "${CMAKE_CURRENT_SOURCE_DIR}/../android/saturn/pgo/saturn.profdata")
