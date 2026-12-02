cmake_minimum_required(VERSION 3.22.1)
project(echocancel C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
add_subdirectory(llama.cpp)
add_library(command_llm SHARED command_llm.cpp)
target_link_libraries(command_llm PRIVATE llama android log)
target_link_options(command_llm PRIVATE -Wl,-z,max-page-size=16384)

# The echo canceller of the open-source WebRTC audio processing code (third_party/webrtc_aecm, unmodified, see its README.md) and the
# small JNI layer in front of it (echo_canceller_jni.c), as one library for the live microphone broadcast.
file(GLOB_RECURSE WEBRTC_SOURCES CONFIGURE_DEPENDS ${CMAKE_CURRENT_SOURCE_DIR}/third_party/webrtc_aecm/*.c)

add_library(echocancel SHARED echo_canceller_jni.c ${WEBRTC_SOURCES})

target_include_directories(echocancel PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/third_party/webrtc_aecm)
target_compile_definitions(echocancel PRIVATE WEBRTC_POSIX WEBRTC_LINUX WEBRTC_ANDROID)
# The vendored code is not ours to tidy: no warnings from it. Only the JNI functions are exported, and what nothing uses is dropped.
target_compile_options(echocancel PRIVATE -O2 -fvisibility=hidden -ffunction-sections -fdata-sections -w)
target_link_options(echocancel PRIVATE -Wl,--gc-sections -Wl,-z,max-page-size=16384)
