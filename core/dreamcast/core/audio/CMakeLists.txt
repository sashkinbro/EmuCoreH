target_sources(${PROJECT_NAME} PRIVATE
        audiostream.h)

if(NOT LIBRETRO)
    target_sources(${PROJECT_NAME} PRIVATE
            audiobackend_directsound.cpp
            audiobackend_null.cpp
            audiobackend_oboe.cpp
            audiobackend_sdl2.cpp
            audiostream.cpp)
endif()
