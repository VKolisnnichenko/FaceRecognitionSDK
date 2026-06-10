cmake_minimum_required(VERSION 3.22.1)

project("facerecognitionsdk")

add_library(
        facerecognitionsdk
        SHARED
        native-lib.cpp
)

target_link_libraries(
        facerecognitionsdk
        android
        log
)