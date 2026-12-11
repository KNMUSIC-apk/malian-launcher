cmake_minimum_required(VERSION 3.22.1)
project(malianjvm C)

add_library(malianjvm SHARED jvm_bridge.c)
find_library(log-lib log)
target_link_libraries(malianjvm ${log-lib} dl)
