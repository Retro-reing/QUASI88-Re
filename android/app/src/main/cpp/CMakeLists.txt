# Copyright (c) 2026 Retro-reing <retro@nextwired.com>
# Clean permissive-only QUASI88 | Re build (BSD-3-Clause only; NO MAME/XMAME/FMGen/GPL/LGPL)
cmake_minimum_required(VERSION 3.22.1)
project(quasi88re LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)

get_filename_component(Q88_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../.." ABSOLUTE)
set(Q88_SRC "${Q88_ROOT}/quasi88-core/src")
set(YMFM_SRC "${Q88_ROOT}/3rdparty/ymfm/src")

if(NOT EXISTS "${Q88_SRC}/pc88/pc88main.c")
    message(FATAL_ERROR "quasi88-core not found at ${Q88_SRC}")
endif()
if(NOT EXISTS "${YMFM_SRC}/ymfm_opn.cpp")
    message(FATAL_ERROR "ymfm not found at ${YMFM_SRC}")
endif()

set(Q88_CORE_SRCS
    "${Q88_SRC}/quasi88.c"
    "${Q88_SRC}/emu.c"
    "${Q88_SRC}/fname.c"
    "${Q88_SRC}/utility.c"
    "${Q88_SRC}/debug.c"
    "${Q88_SRC}/pc88/basic.c"
    "${Q88_SRC}/pc88/crtcdmac.c"
    "${Q88_SRC}/pc88/fdc.c"
    "${Q88_SRC}/pc88/image.c"
    "${Q88_SRC}/pc88/intr.c"
    "${Q88_SRC}/pc88/keyboard.c"
    "${Q88_SRC}/pc88/memory.c"
    "${Q88_SRC}/pc88/pc88main.c"
    "${Q88_SRC}/pc88/pc88sub.c"
    "${Q88_SRC}/pc88/pio.c"
    "${Q88_SRC}/pc88/romaji.c"
    "${Q88_SRC}/pc88/soundbd.c"
    "${Q88_SRC}/pc88/suspend.c"
    "${Q88_SRC}/pc88/z80.c"
    "${Q88_SRC}/screen/color.c"
    "${Q88_SRC}/screen/putimage.c"
    "${Q88_SRC}/screen/screen.c"
    "${Q88_SRC}/screen/screen-32bpp.c"
)

set(YMFM_SRCS
    "${YMFM_SRC}/ymfm_opn.cpp"
    "${YMFM_SRC}/ymfm_ssg.cpp"
    "${YMFM_SRC}/ymfm_adpcm.cpp"
)

set(ANDROID_SRCS
    "${CMAKE_CURRENT_SOURCE_DIR}/android_fileop.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/AndroidOsd.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/Quasi88YmfmSound.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/AndroidSound.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/AndroidDraw.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/GLRenderer.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/AndroidCore.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/jni_bridge.cpp"
)

add_library(quasi88re SHARED
    ${Q88_CORE_SRCS}
    ${YMFM_SRCS}
    ${ANDROID_SRCS}
)

target_include_directories(quasi88re PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}"
    "${CMAKE_CURRENT_SOURCE_DIR}/compat"
    "${Q88_SRC}"
    "${Q88_SRC}/pc88"
    "${Q88_SRC}/screen"
    "${Q88_SRC}/screen/func"
    "${Q88_SRC}/screen/func/macro"
    "${Q88_SRC}/snddrv"
    "${Q88_SRC}/osdepend"
    "${Q88_SRC}/osdepend/unix"
    "${Q88_SRC}/sysdepend"
    "${YMFM_SRC}"
)

target_compile_definitions(quasi88re PRIVATE
    __ANDROID__
    LSB_FIRST
    USE_SOUND
    SUPPORT_32BPP
    QUASI88_ANDROID
    HAVE_STRDUP
    NOMINMAX
)

target_compile_options(quasi88re PRIVATE
    -Wno-unused-variable
    -Wno-unused-parameter
    -Wno-unused-function
    -Wno-unused-but-set-variable
    -Wno-sign-compare
    -Wno-pointer-sign
    -Wno-missing-field-initializers
    -Wno-deprecated-declarations
    -Wno-switch
    -Wno-narrowing
    -Wno-macro-redefined
    -fno-strict-aliasing
    -fvisibility=hidden
)

set_source_files_properties(
    ${YMFM_SRCS}
    "${CMAKE_CURRENT_SOURCE_DIR}/Quasi88YmfmSound.cpp"
    PROPERTIES COMPILE_OPTIONS "-O3;-fomit-frame-pointer"
)

target_link_libraries(quasi88re
    aaudio
    GLESv3
    EGL
    android
    log
    m
)
