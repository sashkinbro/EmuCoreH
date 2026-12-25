# SPDX-License-Identifier: GPL-3.0-only
# Link-time optimisation for the C/C++ libraries of the app, set up in one place.
#
#   EMUCORE_LTO=thin (default)  hot functions are imported between files
#   EMUCORE_LTO=full            the whole library is optimised as one piece; links much longer
#   EMUCORE_LTO=off             plain build, to look for a fault
#
# Full was compared with thin on an RG556 in five games of three cores: the same speed.
#
# The compiler options that matter at link time are repeated there: without -O3 on the link line the
# final code is generated at -O2. -fwhole-program-vtables turns virtual calls with one possible
# target into direct ones; it covers only classes with hidden visibility.
set(EMUCORE_LTO "thin" CACHE STRING "Link-time optimisation: full, thin or off")
set_property(CACHE EMUCORE_LTO PROPERTY STRINGS full thin off)
if(NOT EMUCORE_LTO MATCHES "^(full|thin|off)$")
  message(FATAL_ERROR "EMUCORE_LTO must be full, thin or off, not '${EMUCORE_LTO}'")
endif()

set(EMUCORE_LTO_COMPILE_OPTIONS)
set(EMUCORE_LTO_LINK_OPTIONS -Wl,--gc-sections -Wl,--icf=safe)
if(NOT EMUCORE_LTO STREQUAL "off")
  set(EMUCORE_LTO_COMPILE_OPTIONS
    "$<$<COMPILE_LANGUAGE:C,CXX>:-flto=${EMUCORE_LTO}>"
    "$<$<COMPILE_LANGUAGE:C,CXX>:-fsplit-lto-unit>"
    "$<$<COMPILE_LANGUAGE:CXX>:-fwhole-program-vtables>")
  list(APPEND EMUCORE_LTO_LINK_OPTIONS -O3 -flto=${EMUCORE_LTO} -fwhole-program-vtables)
endif()

# For every target added later in this directory and below it: a core together with its libraries.
macro(emucore_enable_lto_here)
  add_compile_options(${EMUCORE_LTO_COMPILE_OPTIONS})
  add_link_options(${EMUCORE_LTO_LINK_OPTIONS})
  message(STATUS "${PROJECT_NAME}: LTO ${EMUCORE_LTO}")
endmacro()

function(emucore_enable_lto)
  foreach(target IN LISTS ARGN)
    target_compile_options(${target} PRIVATE ${EMUCORE_LTO_COMPILE_OPTIONS})
    get_target_property(_type ${target} TYPE)
    if(NOT _type STREQUAL "STATIC_LIBRARY")
      target_link_options(${target} PRIVATE ${EMUCORE_LTO_LINK_OPTIONS})
    endif()
    message(STATUS "${target}: LTO ${EMUCORE_LTO}")
  endforeach()
endfunction()
