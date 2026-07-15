cmake_minimum_required(VERSION 3.22.1)

project("terminal-native" C)

# The native terminal backend. It only needs the C standard library and
# Android's libc (bionic), which provides open/grantpt/fork/ioctl/etc.
add_library(
        terminal-native
        SHARED
        terminal_native.c)

# log is used for __android_log_print.
find_library(log-lib log)

target_link_libraries(
        terminal-native
        ${log-lib})

# Common compiler flags for a small, warning-clean native lib.
target_compile_options(
        terminal-native
        PRIVATE
        -Wall
        -Wextra
        -O2
        -fvisibility=hidden)
