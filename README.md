# CantoScribe — Offline Cantonese & English Voice Message Transcriber

**CantoScribe** is an on-device Android app built specifically for **Google Pixel 11 Pro XL** (Tensor G6, `arm64-v8a`, 16 KB ELF page alignment, **Material 3 Expressive** + Pixel Material You dynamic color) that lets you share voice messages from **WhatsApp, Signal, Telegram, WeChat, Pixel Recorder, or Files** and immediately transcribe them into text **100% locally on the phone's hardware**.

## Highlights

- **Built for Hong Kong Spoken Cantonese + English Code-Switching ("Kongish")**
  - Choose between three on-device `sherpa-onnx` v2.0.4 AI models downloaded inside the app:
    1. **SenseVoice Cantonese (Fast, ~166 MB download / ~227 MB disk)** — Fine-tuned on 21.8k hours of Cantonese (`WenetSpeech-Yue`) + English/Mandarin. Transcribes a 30s voice message in ~1–2 seconds, paired with an optional **ZH/EN CT-Transformer punctuation model** (~65 MB).
    2. **Qwen3-ASR 0.6B INT8 (Balanced, ~879 MB download)** — Official Qwen3-ASR 0.6B with strong Hong Kong Cantonese + English code-switching and built-in punctuation.
    3. **Qwen3-ASR 1.7B INT8 (Max Accuracy, ~2.3 GB, SHA-256 verified)** — Top open-source model on mixed Cantonese-English benchmarks (~15.4% CER), comfortably supported by Pixel 11 Pro XL's 12/16 GB RAM.
  - **Bundled Silero VAD** (`silero_vad.int8.onnx`, 208 KB) automatically splits long voice messages at natural speech pauses so multi-minute voice essays transcribe cleanly without cutoffs.
  - **Hong Kong Traditional Chinese (`OpenCC s2hk`)** converts Simplified model output into Hong Kong Traditional Chinese while preserving colloquial Cantonese characters (`喺`, `唔`, `嘅`, `咗`, `嘢`, `佢哋`) and leaving embedded English words untouched.
- **Instant Share Bottom-Sheet Overlay**
  - Long-press any voice message in **WhatsApp** (`.opus`/Ogg), **Signal** (`.aac`/`.m4a`), or **Telegram** (`.ogg`) → **Share** → **Transcribe with CantoScribe**.
  - Pops up directly over your chat with an inline audio player (`1× / 1.5× / 2×`), live segment progress, one-tap **Re-transcribe** with another installed model, optional timestamps, and automatic clipboard copy.
- **Searchable Local History & Privacy**
  - All audio decoding, VAD, ASR, punctuation, and OpenCC formatting happen 100% locally. Internet permission is used solely for one-time AI model downloads.
  - Includes searchable Room history, audio replay, pin/share/delete, file picker import, and an in-app **Quick Mic Test** recorder.

## Building & Installing on Pixel 11 Pro XL

### Build from source
```bash
./gradlew assembleDebug
```
The compiled `arm64-v8a` APK is written to:
`app/build/outputs/apk/debug/app-debug.apk`

### Install via ADB (USB or Wireless Debugging)
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Or copy `app-debug.apk` to your Pixel 11 Pro XL and open it in the Files app to sideload.

### First-Time Usage
1. Open **CantoScribe** → **Models** tab.
2. Download **SenseVoice Cantonese (Fast)** (recommended starter, ~166 MB) and/or **Qwen3-ASR 1.7B** (~2.3 GB) for maximum Hong Kong Cantonese + English code-switching accuracy.
3. Try the **Quick Mic Test** button on the History tab, or share any voice message directly from WhatsApp / Signal!
