cmake_minimum_required(VERSION 3.22.1)
project(cupcake_whisper)

include(ExternalProject)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(WHISPER_BUILD_TESTS   OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER  OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP           OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ARM_ARCH     "" CACHE STRING "" FORCE)
set(BUILD_SHARED_LIBS     OFF CACHE BOOL "" FORCE)

add_subdirectory(whisper.cpp ${CMAKE_CURRENT_BINARY_DIR}/whisper_build)

foreach(target whisper ggml ggml-base ggml-cpu)
    target_compile_options(${target} PRIVATE $<$<CONFIG:Debug>:-O3>)
    target_compile_definitions(${target} PRIVATE $<$<CONFIG:Debug>:NDEBUG>)
endforeach()

add_library(cupcake_whisper SHARED whisper_jni.cpp)
target_link_libraries(cupcake_whisper PRIVATE whisper log)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(V82_BINARY_DIR ${CMAKE_CURRENT_BINARY_DIR}/whisper_v82_build)
    set(V82_LIBRARIES
        ${V82_BINARY_DIR}/src/libwhisper.a
        ${V82_BINARY_DIR}/ggml/src/libggml.a
        ${V82_BINARY_DIR}/ggml/src/libggml-cpu.a
        ${V82_BINARY_DIR}/ggml/src/libggml-base.a
    )
    ExternalProject_Add(whisper_v82
        SOURCE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/whisper.cpp
        BINARY_DIR ${V82_BINARY_DIR}
        CMAKE_ARGS
            -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE}
            -DANDROID_ABI=${ANDROID_ABI}
            -DANDROID_PLATFORM=${ANDROID_PLATFORM}
            -DANDROID_STL=${ANDROID_STL}
            -DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM}
            -DCMAKE_BUILD_TYPE=Release
            -DBUILD_SHARED_LIBS=OFF
            -DWHISPER_BUILD_TESTS=OFF
            -DWHISPER_BUILD_EXAMPLES=OFF
            -DWHISPER_BUILD_SERVER=OFF
            -DGGML_OPENMP=OFF
            -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16
        BUILD_COMMAND ${CMAKE_COMMAND} --build <BINARY_DIR> --target whisper
        INSTALL_COMMAND ""
        BUILD_BYPRODUCTS ${V82_LIBRARIES}
    )
    add_library(cupcake_whisper_v82 SHARED whisper_jni.cpp)
    add_dependencies(cupcake_whisper_v82 whisper_v82)
    target_include_directories(cupcake_whisper_v82 PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/whisper.cpp/include
        ${CMAKE_CURRENT_SOURCE_DIR}/whisper.cpp/ggml/include
    )
    target_link_libraries(cupcake_whisper_v82 PRIVATE ${V82_LIBRARIES} log)
endif()
