# Native inference preview

The ARM64 preview links llama.cpp at upstream commit `2afcdb9777b1bac79fa4bfe284b9bf23085b0469` (b8185). Run `bash scripts/fetch-llama.sh` from the repository root to obtain that exact source, then build with `-PenableNative=true`. CMake disables the network and GPU backends; no weights are bundled.

Qwen3.5 (qwen35 and qwen35moe) is supported for text chat with a direct-answer ChatML prompt for the standard Qwen3.5 template. Vision and tools are not enabled. If model or context creation fails, native loader diagnostics are surfaced in the app and Android logcat (`LocalAI` tag).

The JNI bridge opens a GGUF with mmap enabled and mlock disabled, creates a bounded single-sequence CPU context, applies the model's chat template, tokenizes the conversation, and samples at most the configured number of output tokens. The oldest turns are dropped when needed to fit the actual token budget. The latest user turn is not truncated. UTF-8 bytes are transferred rather than JNI modified UTF-8 strings.

Cancellation is checked between prompt batches and generated tokens, so a model load or active decode batch may take time to finish. Samplers are freed after each request. The active model and context are retained between successful requests; token memory is reset and conversation history is re-evaluated each time. A model switch, deletion, manual unload, low-memory eviction, failed generation or activity destruction releases native resources. Generation is intentionally non-streaming in this milestone.

## Manual validation checklist (not yet performed)

- Install the ARM64 preview APK on a real Android device (e.g. Pixel 8a).
- Import a small, compatible decoder-only instruct GGUF with a supported chat template.
- Select Local mode, enable airplane mode, send a short prompt, and verify a meaningful reply.
- Send a follow-up question; confirm the model remains loaded, prior chat context is used and both replies survive app restart.
- Open the keyboard in portrait and landscape; the composer and Send/Cancel controls should stay visible. Scroll the header and saved chat independently of the composer.
- Verify Unload releases the selected model and a subsequent send loads it again. Switch models and confirm only the new model is retained.
- Cancel during generation; confirm no incomplete reply is saved and the next send works.
- Test non-ASCII text (accented characters and emoji), an oversized prompt, and a model with insufficient RAM.
- Remove a selected model, then confirm local send is disabled until a different model is selected.
- Switch to an online provider only with explicit confirmation; confirm the shared chat is retained.

Do not describe the native engine as device-tested until these checks actually pass.

## Run the device smoke test

Download the ARM64 app and Device-smoke-test-arm64 artifacts from the **same** successful Actions run (matching debug signing keys). Install both with adb install. Import a compatible small instruct GGUF in the app, then enable airplane mode on the phone. Find the imported filename with:

```sh
adb shell run-as com.localai.workspace ls files/models
adb shell am instrument -w -e model YOUR_IMPORTED_FILENAME.gguf com.localai.workspace.test/com.localai.workspace.LocalSmokeRunner
```

The runner reports two nonempty generations, model load time, combined generation time, context size and thread count. This is a smoke test, not a semantic accuracy or memory benchmark. A successful result does not replace the manual checklist. Do not uninstall an existing app just to resolve a signing mismatch without first backing up important data.

## CI host regression test

The Android build workflow also compiles this JNI bridge on Linux CPU and uses SHA-256 verified Qwen3.5 0.8B and Qwen2.5 0.5B Q4_K_M weights. It checks rejection of a missing model and two nonblank generations per model. The release job waits for that smoke test as well as both APK builds. This does not verify Android-specific runtime behavior, semantic answer quality or offline image inference.
