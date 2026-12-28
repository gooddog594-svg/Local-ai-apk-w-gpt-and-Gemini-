# Native inference preview

The ARM64 preview links llama.cpp at upstream commit `2afcdb9777b1bac79fa4bfe284b9bf23085b0469` (b8185). Run `bash scripts/fetch-llama.sh` from the repository root to obtain that exact source, then build with `-PenableNative=true`. CMake disables network backends. The standard release disables GPU backends; no weights are bundled.

Qwen3.5 (qwen35 and qwen35moe) is supported for text chat with a direct-answer ChatML prompt for the standard Qwen3.5 template. Vision and tools are not enabled. If model or context creation fails, native loader diagnostics are surfaced in the app and Android logcat (`LocalAI` tag).

The JNI bridge opens a GGUF with mmap enabled and mlock disabled, creates a bounded single-sequence CPU context, applies the model's chat template, tokenizes the conversation, and samples at most the configured number of output tokens. The oldest turns are dropped when needed to fit the actual token budget. The latest user turn is not truncated. UTF-8 bytes are transferred rather than JNI modified UTF-8 strings.

Cancellation is checked between prompt batches and generated tokens, so a model load or active decode batch may take time to finish. Samplers are freed after each request. The active model and context are retained between successful requests; token memory is reset and conversation history is re-evaluated each time. A model switch, deletion, manual unload, failed generation or activity destruction releases native resources. Low RAM blocks new requests but does not deliberately evict a loaded model. Generation is intentionally non-streaming in this milestone.

## Experimental Vulkan

The optional developer build uses `gradle :app:assembleDebug -PenableVulkan=true` with the pinned NDK, native llama.cpp checkout and a host Vulkan shader compiler. Run `bash scripts/fetch-vulkan-headers.sh` first to fetch the pinned Khronos Vulkan-Hpp headers; the Android NDK loader is still used. The experimental build requires Android 9 (API 28) because the pinned native backend directly references a Vulkan 1.1 loader symbol introduced there. The standard release remains CPU-only and supports API 26+. The separate Experimental Vulkan preview workflow builds the experimental ARM64 APK, checks its Vulkan library linkage, and attempts generation using a software Vulkan driver on Linux. These tests do not prove Android GPU execution or a speedup.

In the experimental APK, open Options → Local inference and enable “Try Vulkan when eligible”. This setting is off by default and applies only to the next load; manually unload if you want to switch backends. The Android loader defaults to eight layers. Options offers 4, 8, 16 and all-layers requests (the latter passes 1024 as the llama.cpp cap). These require 512, 512, 1024 and 1536 MiB of extra estimated RAM headroom, respectively, above the existing CPU plan. Requests apply on the next model load only, and require the experimental build and runtime preference, advertised Vulkan hardware, a model at most 1 GiB and a non-Low-RAM profile. Ineligible requests use CPU; the cap is not a measured layer-placement count or guaranteed performance improvement. A normal load/context failure releases the failed model and recalculates available RAM before retrying CPU. Driver crashes and system OOM kills cannot be recovered by this in-process fallback. GPU loading and generation now write a durable in-progress marker, cleared when the operation returns (including ordinary failures). If a later app process finds an unfinished marker, startup disables the experimental GPU preference and shows a CPU recovery message. Users may explicitly re-enable Vulkan in Options. This signal cannot distinguish driver crashes from force-stops or OS process kills, and it does not cover every GPU driver failure (for example, a crash during teardown or native library initialization on a CPU-only path). Saved conversations and models are not removed. The pinned loader also requires a positive Vulkan device-buffer allocation report, excluding the Vulkan_Host buffer, before accepting a GPU load. This check depends on b8185's log format and must be revisited on upstream updates. It confirms allocated weights, not that every operation executes on GPU.

Status shows the resident backend, requested layer cap and approximate GPU model-buffer MiB summed from the pinned loader's rounded device-buffer reports. The value excludes host staging, context and scratch buffers and is not total GPU RAM or utilization. The host Vulkan smoke also compares the all-layers request with eight layers for the smaller model, checking that more device-buffer bytes were reported; that is allocation validation, not a physical GPU speed test. When GPU opt-in is enabled but eligibility fails, the CPU status includes the specific policy reason. Compare median prefill and generation rates for the same model, prompt, context, and input on CPU and Vulkan, while monitoring RAM and thermal state. Keep both builds offline for local tests. Do not claim a GPU speedup, NPU support, or device compatibility without measurement.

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

For Vulkan testing, install the experimental APK and its matching Vulkan-device-smoke-test-arm64 test APK from the same successful workflow run. Use the same model on both backends:

```sh
adb shell am instrument -w -e model YOUR_IMPORTED_FILENAME.gguf -e backend cpu com.localai.workspace.test/com.localai.workspace.LocalSmokeRunner
adb shell am instrument -w -e model YOUR_IMPORTED_FILENAME.gguf -e backend vulkan -e offload BALANCED com.localai.workspace.test/com.localai.workspace.LocalSmokeRunner
# Optional higher offload test: replace BALANCED with HIGH or FULL (may fall back and fail the strict test).
```

The Vulkan run fails if it falls back to CPU or declines GPU allocation. The runner reports two nonempty generations, resident backend, model load time, combined generation time, per-turn prefill and generation speeds, first-token latency, context usage and thread count. This is a smoke test, not a semantic accuracy or memory benchmark. A successful result does not replace the manual checklist. Do not uninstall an existing app just to resolve a signing mismatch without first backing up important data.

## CI host regression test

The Android build workflow also compiles this JNI bridge on Linux CPU and uses SHA-256 verified Qwen3.5 0.8B and Qwen2.5 0.5B Q4_K_M weights. It checks rejection of a missing model and two nonblank generations per model. The release job waits for that smoke test as well as both APK builds. This does not verify Android-specific runtime behavior, semantic answer quality or offline image inference.
