# BacaPDF & Terjemah (APK Android)

Pembaca PDF/EPUB dengan text-to-speech Bahasa Indonesia offline (Piper via sherpa-onnx).
Arab dan Inggris memakai engine TTS bawaan Android.

## Cara kerja

- **Saat build (GitHub Actions):** library sherpa-onnx diambil otomatis oleh `scripts/fetch-sherpa.sh`.
- **Saat pertama kali app dibuka:** model suara Indonesia dan `espeak-ng-data` diunduh otomatis
  (sekitar puluhan MB). Setelah itu tersimpan di HP dan tidak diunduh lagi.
- **Progres unduhan** tampil sebagai bar di bagian atas layar, lengkap dengan persen.
- **Tombol "Unduh Suara Gratis"** di pengaturan TTS bisa dipakai untuk mengunduh ulang bila gagal saat pertama kali.

Sumber unduhan saat runtime:
- Model: `huggingface.co/csukuangfj/vits-piper-id_ID-news_tts-medium`
- espeak-ng-data: `github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models`

## Struktur

```
www/                       web app (index.html)
plugins/native-tts/        plugin Capacitor "NativeTts" (Kotlin)
  └ java/id/bacapdf/tts/   PiperModelManager (unduh), PiperEngine (TTS), NativeTtsPlugin
scripts/fetch-sherpa.sh    ambil Kotlin API & jniLibs sherpa-onnx
.github/workflows/         build APK otomatis
```

## Build di GitHub (disarankan)

1. Buat repo baru di GitHub, lalu upload seluruh isi folder ini (termasuk `.github/`).
2. Buka tab **Actions** → workflow **Build APK** berjalan otomatis setiap push ke `main`.
3. Setelah selesai, unduh **bacapdf-debug-apk** dari bagian **Artifacts**.
4. Install APK di HP. Saat pertama dibuka, suara Indonesia akan terunduh otomatis.

Untuk build manual: jalankan `npm install`, `bash scripts/fetch-sherpa.sh`, `npx cap add android`,
`npx cap sync android`, lalu `cd android && ./gradlew assembleDebug`.

## Catatan

- Build pertama butuh koneksi internet untuk mengambil sumber sherpa-onnx.
- `minSdkVersion` 26 (Android 8.0+), karena memakai `AudioTrack.Builder`.
- Web app memanggil CDN (Tailwind, pdf.js, Lucide, Google Fonts), jadi tampilan lengkap butuh internet.
- Jika `fetch-sherpa.sh` gagal karena struktur repo sherpa-onnx berubah, sesuaikan path di skrip.
