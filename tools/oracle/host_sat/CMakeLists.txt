# SPDX-License-Identifier: GPL-3.0-only
# Host build of the ECH-SS core plus the host_sat harness (MSYS2 ucrt64 clang).
# SATURN_DIR selects the core tree, so a baseline export can be built side by side.
cmake_minimum_required(VERSION 3.22)
project(host_sat LANGUAGES C CXX)
set(SATURN_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../core/saturn" CACHE PATH "core/saturn tree")
set(HOST_SAT_LTO ON CACHE BOOL "ThinLTO like the Android build")
# The CHD library is shared with ECH-DC; a baseline from before that has its own in deps/.
get_filename_component(SATURN_CHDR "${CMAKE_CURRENT_SOURCE_DIR}/../../../core/dreamcast/core/deps/libchdr" ABSOLUTE)
include(${SATURN_DIR}/sources.cmake)
list(TRANSFORM ECH_SS_SOURCES PREPEND "${SATURN_DIR}/" REGEX "^[a-z_-]+[./]")
if(EXISTS ${SATURN_DIR}/deps)
  set(CHD_INCLUDES ${SATURN_DIR}/deps/libchdr/include ${SATURN_DIR}/deps/lzma-19.00/include ${SATURN_DIR}/deps/zlib-1.2.11)
else()
  set(CHD_INCLUDES ${SATURN_CHDR}/include ${SATURN_CHDR}/deps/lzma-24.05/include ${SATURN_CHDR}/deps/zlib-1.3.1
    ${SATURN_CHDR}/deps/zstd-1.5.6/lib)
endif()
add_executable(host_sat ${ECH_SS_SOURCES} host_sat.cpp)
set_target_properties(host_sat PROPERTIES C_STANDARD 11 CXX_STANDARD 17)
target_include_directories(host_sat PRIVATE ${SATURN_DIR} ${SATURN_DIR}/ech_ss ${SATURN_DIR}/ech_ss/include
  ${SATURN_DIR}/ech_ss/hw_cpu ${SATURN_DIR}/ech_ss/ss ${SATURN_DIR}/ech_ss/cdrom
  ${SATURN_DIR}/libretro-common/include ${CHD_INCLUDES})
# Same definitions as core/saturn/CMakeLists.txt (Android).
target_compile_definitions(host_sat PRIVATE NDEBUG __LIBRETRO__ _LOW_ACCURACY_ INLINE=inline WANT_SATURN_EMU
  PSS_STYLE=1 NEED_CD=1 NEED_BPP=32 WANT_32BPP NEED_DEINTERLACER WANT_THREADING HAVE_THREADS NEED_TREMOR
  FRONTEND_SUPPORTS_RGB565 HAVE_CHD _7ZIP_ST Z7_ST SIZEOF_DOUBLE=8 SIZEOF_VOID_P=8 PACKAGE="ech_ss" STDC_HEADERS
  __STDC_LIMIT_MACROS __STDC_CONSTANT_MACROS MPC_FIXED_POINT HAVE_UNISTD_H)
target_compile_options(host_sat PRIVATE -O3 -g -fomit-frame-pointer -fno-stack-protector -fno-math-errno
  -fno-trapping-math -fno-strict-aliasing -fwrapv -w -include stdint.h)
if(HOST_SAT_LTO)
  target_compile_options(host_sat PRIVATE -flto=thin)
  target_link_options(host_sat PRIVATE -flto=thin -fuse-ld=lld)
endif()
target_link_libraries(host_sat PRIVATE winmm)

# The SH-2 recompiler makes ARM64 code, which runs in a simulator here (a baseline from before it has none).
# SH2_NOJIT=1 in the environment leaves everything to the interpreter.
if(EXISTS ${SATURN_DIR}/ech_ss/ss/sh7095_jit.inc)
  set(VIXL "${CMAKE_CURRENT_SOURCE_DIR}/../../../core/dreamcast/core/deps/vixl")
  file(GLOB VIXL_SOURCES ${VIXL}/*.cc ${VIXL}/aarch64/*.cc)
  add_library(sh2_sim STATIC ${VIXL_SOURCES} sim.cpp fastsim.cpp)
  set_target_properties(sh2_sim PROPERTIES CXX_STANDARD 17)
  target_include_directories(sh2_sim PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/shim ${VIXL} ${VIXL}/aarch64)
  target_compile_definitions(sh2_sim PRIVATE VIXL_INCLUDE_TARGET_AARCH64 VIXL_INCLUDE_TARGET_A64
    VIXL_INCLUDE_SIMULATOR_AARCH64 VIXL_CODE_BUFFER_MALLOC NDEBUG)
  target_compile_options(sh2_sim PRIVATE -O2 -w -include ${CMAKE_CURRENT_SOURCE_DIR}/shim/rand48.h)
  target_compile_definitions(host_sat PRIVATE ECH_SH2_JIT_SIM=1)
  target_link_libraries(host_sat PRIVATE sh2_sim)
endif()
