# Local AI w GPT and Gemini

Android development preview for chatting with imported local GGUF models or configured OpenAI and Gemini APIs in a shared conversation. Online requests require confirmation, valid credentials and a model ID. API access is not guaranteed to be free.

## Build variants

- **ARM64 native preview:** includes llama.cpp CPU inference and supports compatible decoder-only instruct GGUF models. Import a model, select Local mode, then send a message. Models are mapped from app-private storage and kept loaded between successful requests. Use Unload to free memory; the app also releases the model when switching models, under low-memory pressure, after inference failure or when the activity is destroyed.
- **Cloud preview:** smaller fallback APK without a native engine. Supports cloud chat and private chat/file storage.

No model weights or API keys are bundled. Local generation has no network fallback. The current implementation returns a complete response rather than streaming live tokens. RAM fit is an estimate, not a guarantee.

## Build locally

Install JDK 17, Gradle 8.9, Android SDK 35 and build tools 35.0.0. For the native build, also install Android NDK 27.2.12479018 and CMake 3.22.1.

```bash
# Cloud preview
gradle :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
# ARM64 preview
bash scripts/fetch-llama.sh
gradle :app:assembleDebug :app:lintDebug :app:testDebugUnitTest -PenableNative=true
```

GitHub Actions builds both variants and checks APK contents before publishing a milestone preview. These debug APKs are for development, not production signing or distribution.

## Current limitations

- Native engine targets the pinned llama.cpp b8185 commit, including Qwen3.5 text architectures; compatible model architecture and chat template required.
- Physical-device inference, speed, memory usage and airplane-mode checks remain to be verified.
- Model import and curated model downloads are supported, including Qwen3.5 0.8B Q4_K_M and Qwen2.5. A broader model browser, plugin runtime and Windows support remain future work.
- Screenshots and files can be stored privately and attached to supported online requests. Offline image and PDF inference are not implemented.

See [native integration notes](app/src/main/cpp/README.md) for manual validation.
