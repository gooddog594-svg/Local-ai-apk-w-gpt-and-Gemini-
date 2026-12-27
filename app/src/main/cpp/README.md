# Native inference preview

The ARM64 preview links llama.cpp at upstream commit `4762ad7316dcdec20016ab5985fb46a27902204d` (b6000). Run `bash scripts/fetch-llama.sh` from the repository root to obtain that exact source, then build with `-PenableNative=true`. CMake disables the network and GPU backends; no weights are bundled.

The JNI bridge opens a GGUF with mmap enabled and mlock disabled, creates a bounded single-sequence CPU context, applies the model's chat template, tokenizes the conversation, and samples at most the configured number of output tokens. The oldest turns are dropped when needed to fit the actual token budget. The latest user turn is not truncated. UTF-8 bytes are transferred rather than JNI modified UTF-8 strings.

Cancellation is checked between prompt batches and generated tokens, so a model load or active decode batch may take time to finish. Samplers, contexts and models are freed after each request. Generation is intentionally non-streaming in this milestone.

## Manual validation checklist (not yet performed)

- Install the ARM64 preview APK on a real Android device (e.g. Pixel 8a).
- Import a small, compatible decoder-only instruct GGUF with a supported chat template.
- Select Local mode, enable airplane mode, send a short prompt, and verify a meaningful reply.
- Send a follow-up question; confirm prior chat context is used and both replies survive app restart.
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
