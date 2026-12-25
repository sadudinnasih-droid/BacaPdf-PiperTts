#!/usr/bin/env bash
# Mengambil Kotlin API dan library native sherpa-onnx untuk plugin Android.
# Dijalankan otomatis oleh GitHub Actions, atau manual: npm run fetch:sherpa
set -euo pipefail

PLUGIN="plugins/native-tts/android/src/main"
KT_DST="$PLUGIN/java/com/k2fsa/sherpa/onnx"
JNI_DST="$PLUGIN/jniLibs"
WORK="$(mktemp -d)"

echo "==> Mengunduh sumber sherpa-onnx..."
git clone --depth 1 https://github.com/k2-fsa/sherpa-onnx.git "$WORK/sherpa-onnx"
SRC="$WORK/sherpa-onnx"

echo "==> Menyalin Kotlin API..."
mkdir -p "$KT_DST"
KT_COUNT=$(find "$SRC/sherpa-onnx/kotlin-api" -maxdepth 1 -name '*.kt' | wc -l)
if [ "$KT_COUNT" -eq 0 ]; then
  echo "ERROR: file .kt tidak ditemukan di sherpa-onnx/kotlin-api. Struktur repo mungkin berubah."
  exit 1
fi
cp "$SRC/sherpa-onnx/kotlin-api/"*.kt "$KT_DST/"
echo "    $KT_COUNT file disalin."

echo "==> Menyalin library native (jniLibs)..."
JNI_SRC="$SRC/android/SherpaOnnxTtsEngine/app/src/main/jniLibs"
if [ ! -d "$JNI_SRC" ]; then
  echo "ERROR: folder jniLibs tidak ditemukan di $JNI_SRC."
  echo "Cari folder jniLibs di contoh aplikasi Android sherpa-onnx lalu ubah JNI_SRC di skrip ini."
  exit 1
fi
mkdir -p "$JNI_DST"
cp -r "$JNI_SRC/"* "$JNI_DST/"
echo "    library native disalin."

rm -rf "$WORK"
echo "==> Selesai."
