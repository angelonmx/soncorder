cmake_minimum_required(VERSION 3.22)
project(soncorder_mp3 C)

set(CMAKE_C_STANDARD 99)

file(GLOB SHINE_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/shine/*.c)

add_library(soncorder_mp3 SHARED
    mp3_jni.c
    ${SHINE_SOURCES})

target_include_directories(soncorder_mp3 PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/shine)
target_compile_options(soncorder_mp3 PRIVATE -O3 -ffast-math)
target_link_libraries(soncorder_mp3 log)
