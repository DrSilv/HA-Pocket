# Kleine native Bibliothek für das Weckwort: bereitet den Mikrofon-Ton so auf, wie es die
# microWakeWord-Modelle erwarten (40 Mel-Kanäle, alle 10 ms). Die Quellen holt
# scripts/fetch-wakeword.sh nach third_party/ (TensorFlow Lite Micro "microfrontend" + kissfft).
cmake_minimum_required(VERSION 3.22.1)
project(hapocket_wakeword CXX)

set(TP ${CMAKE_CURRENT_SOURCE_DIR}/third_party/pymicro-features)
set(FE ${TP}/tensorflow/lite/experimental/microfrontend/lib)

add_library(microfrontend SHARED
    microfrontend_jni.cpp
    ${FE}/kiss_fft_int16.cc
    ${FE}/fft.cc
    ${FE}/fft_util.cc
    ${FE}/filterbank.cc
    ${FE}/filterbank_util.cc
    ${FE}/frontend.cc
    ${FE}/frontend_util.cc
    ${FE}/log_lut.cc
    ${FE}/log_scale.cc
    ${FE}/log_scale_util.cc
    ${FE}/noise_reduction.cc
    ${FE}/noise_reduction_util.cc
    ${FE}/pcan_gain_control.cc
    ${FE}/pcan_gain_control_util.cc
    ${FE}/window.cc
    ${FE}/window_util.cc
    ${TP}/kissfft/kiss_fft.cc
    ${TP}/kissfft/tools/kiss_fftr.cc)

target_include_directories(microfrontend PRIVATE ${TP} ${TP}/kissfft)
target_compile_definitions(microfrontend PRIVATE FIXED_POINT=16)
target_compile_options(microfrontend PRIVATE -O2 -fvisibility=hidden)
# Geräte mit 16-KB-Speicherseiten (neuere Android-Versionen)
target_link_options(microfrontend PRIVATE -Wl,-z,max-page-size=16384)
