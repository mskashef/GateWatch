cmake_minimum_required(VERSION 3.22.1)
project(gatewatch_vpn C)

set(ZDTUN_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/zdtun)

add_library(zdtun STATIC
    ${ZDTUN_DIR}/zdtun.c
    ${ZDTUN_DIR}/utils.c
)
target_include_directories(zdtun PUBLIC ${ZDTUN_DIR})
target_compile_definitions(zdtun PUBLIC ANDROID _LITTLE_ENDIAN)
target_compile_options(zdtun PRIVATE -O2 -fPIC -Wall -Wno-unused-variable -Wno-unused-function)

add_library(gatewatch_vpn SHARED
    gatewatch_vpn.c
)
target_include_directories(gatewatch_vpn PRIVATE ${ZDTUN_DIR})
target_compile_definitions(gatewatch_vpn PRIVATE ANDROID _LITTLE_ENDIAN)
target_compile_options(gatewatch_vpn PRIVATE -O2 -Wall -Wextra -Wno-unused-parameter)

# 16 KB page-size alignment for Android 15+ devices
target_link_options(gatewatch_vpn PRIVATE "-Wl,-z,max-page-size=16384")

find_library(log-lib log)
target_link_libraries(gatewatch_vpn zdtun ${log-lib})
