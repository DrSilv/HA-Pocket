#!/usr/bin/env bash
# Holt die Bausteine für das Weckwort (beide Apache-2.0, feste Stände):
#  - Ton-Aufbereitung: der "micro frontend" aus TensorFlow Lite Micro, wie ihn rhasspy/pymicro-features
#    bündelt (samt kissfft) → wird mit der App als kleine native Bibliothek gebaut
#  - Weckwort-Modelle von ESPHome (esphome/micro-wake-word-models), dieselben wie in den
#    Sprach-Geräten von Home Assistant
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
FRONTEND_SHA="96bd69cfad79aa67697e176570d3dd87052c3def"
MODELS_SHA="40ff33f57f8fc6ad71a75ef085abbf742495b225"
TP="$ROOT/app/src/main/cpp/third_party"
MODELS="$ROOT/app/src/main/assets/wakeword"
LIC="$ROOT/app/src/main/assets/licenses"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

echo "Lade Ton-Aufbereitung (pymicro-features @ ${FRONTEND_SHA:0:7})"
curl -fsSL "https://github.com/rhasspy/pymicro-features/archive/$FRONTEND_SHA.tar.gz" -o "$WORK/fe.tar.gz"
rm -rf "$TP/pymicro-features"
mkdir -p "$TP/pymicro-features"
tar xzf "$WORK/fe.tar.gz" -C "$TP/pymicro-features" --strip-components=1
test -f "$TP/pymicro-features/tensorflow/lite/experimental/microfrontend/lib/frontend.cc"

echo "Lade Weckwort-Modelle (micro-wake-word-models @ ${MODELS_SHA:0:7})"
mkdir -p "$MODELS" "$LIC"
BASE="https://raw.githubusercontent.com/esphome/micro-wake-word-models/$MODELS_SHA"
for name in hey_jarvis okay_nabu hey_mycroft; do
  curl -fsSL "$BASE/models/v2/$name.tflite" -o "$MODELS/$name.tflite"
  curl -fsSL "$BASE/models/v2/$name.json" -o "$MODELS/$name.json"
done
curl -fsSL "$BASE/LICENSE" -o "$LIC/micro-wake-word-models-LICENSE.txt"
cp "$TP/pymicro-features/LICENSE" "$LIC/pymicro-features-LICENSE.txt"
ls -l "$MODELS"
