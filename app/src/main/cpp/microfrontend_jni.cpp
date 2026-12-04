// Brücke zwischen der App und dem "micro frontend" aus TensorFlow Lite Micro.
// Einstellungen wie in ESPHome/microWakeWord: 16 kHz, Fenster 30 ms, Schritt 10 ms, 40 Kanäle.
#include <jni.h>
#include <cstdlib>
#include <cstring>

extern "C" {
#include "tensorflow/lite/experimental/microfrontend/lib/frontend.h"
#include "tensorflow/lite/experimental/microfrontend/lib/frontend_util.h"
}

namespace {
const int kSampleRate = 16000;
const float kScale = 0.0390625f;  // 1/25.6 – so rechnet microWakeWord die Werte in Gleitkomma um

struct Handle {
  FrontendConfig cfg;
  FrontendState st;
};

void InitConfig(FrontendConfig* cfg) {
  std::memset(cfg, 0, sizeof(*cfg));
  cfg->window.size_ms = 30;
  cfg->window.step_size_ms = 10;
  cfg->filterbank.num_channels = 40;
  cfg->filterbank.lower_band_limit = 125.0f;
  cfg->filterbank.upper_band_limit = 7500.0f;
  cfg->noise_reduction.smoothing_bits = 10;
  cfg->noise_reduction.even_smoothing = 0.025f;
  cfg->noise_reduction.odd_smoothing = 0.06f;
  cfg->noise_reduction.min_signal_remaining = 0.05f;
  cfg->pcan_gain_control.enable_pcan = 1;
  cfg->pcan_gain_control.strength = 0.95f;
  cfg->pcan_gain_control.offset = 80.0f;
  cfg->pcan_gain_control.gain_bits = 21;
  cfg->log_scale.enable_log = 1;
  cfg->log_scale.scale_shift = 6;
}
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_de_drsilv_hapocket_MicroFrontend_nativeCreate(JNIEnv*, jclass) {
  auto* h = static_cast<Handle*>(std::calloc(1, sizeof(Handle)));
  if (h == nullptr) return 0;
  InitConfig(&h->cfg);
  if (!FrontendPopulateState(&h->cfg, &h->st, kSampleRate)) {
    std::free(h);
    return 0;
  }
  return reinterpret_cast<jlong>(h);
}

// Nimmt genau einen Schritt Ton (160 Werte = 10 ms) und schreibt, sobald ein Fenster voll ist,
// 40 Merkmale nach out. Rückgabe: Anzahl geschriebener Merkmale (0 oder 40).
JNIEXPORT jint JNICALL Java_de_drsilv_hapocket_MicroFrontend_nativeProcess(
    JNIEnv* env, jclass, jlong handle, jshortArray samples, jint count, jfloatArray out) {
  auto* h = reinterpret_cast<Handle*>(handle);
  if (h == nullptr || samples == nullptr || out == nullptr) return -1;
  if (count <= 0 || count > env->GetArrayLength(samples)) return -1;
  jshort* data = env->GetShortArrayElements(samples, nullptr);
  if (data == nullptr) return -1;
  size_t read = 0;
  FrontendOutput fo = FrontendProcessSamples(&h->st, data, static_cast<size_t>(count), &read);
  env->ReleaseShortArrayElements(samples, data, JNI_ABORT);
  const jsize room = env->GetArrayLength(out);
  const jsize n = fo.size < static_cast<size_t>(room) ? static_cast<jsize>(fo.size) : room;
  if (n > 0) {
    jfloat buf[64];
    const jsize m = n < 64 ? n : 64;
    for (jsize i = 0; i < m; ++i) buf[i] = static_cast<float>(fo.values[i]) * kScale;
    env->SetFloatArrayRegion(out, 0, m, buf);
    return m;
  }
  return 0;
}

JNIEXPORT void JNICALL Java_de_drsilv_hapocket_MicroFrontend_nativeDestroy(JNIEnv*, jclass, jlong handle) {
  auto* h = reinterpret_cast<Handle*>(handle);
  if (h == nullptr) return;
  FrontendFreeStateContents(&h->st);
  std::free(h);
}

}  // extern "C"
