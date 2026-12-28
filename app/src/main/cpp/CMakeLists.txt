cmake_minimum_required(VERSION 3.22.1)
project(expensellama)

# llama.cpp is vendored at the project root (see ../../../../llamacpp).
# Static-link everything into one small JNI lib; CPU backend only.
set(LLAMA_CPP_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../llamacpp)

set(BUILD_SHARED_LIBS OFF)
set(LLAMA_STANDALONE OFF)
set(LLAMA_BUILD_TESTS OFF)
set(LLAMA_BUILD_EXAMPLES OFF)
set(LLAMA_BUILD_TOOLS OFF)
set(LLAMA_BUILD_SERVER OFF)
set(LLAMA_BUILD_COMMON OFF)
set(GGML_NATIVE OFF)

add_subdirectory(${LLAMA_CPP_DIR} ${CMAKE_CURRENT_BINARY_DIR}/llamacpp)

add_library(expensellama SHARED llama_jni.cpp)
find_library(log-lib log)
target_link_libraries(expensellama PRIVATE llama ${log-lib})
# 16KB page-size alignment (required for targetSdk 35+ installs).
target_link_options(expensellama PRIVATE "-Wl,-z,max-page-size=16384")
