# Native inference integration

The JNI bridge is experimental and not yet included in the Android APK.

## Build prerequisites
- Android NDK and CMake 3.22.1.
- ARM64 Android ABI (arm64-v8a).
- A reviewed llama.cpp checkout pinned to an immutable commit in this directory.
- Verify the bridge against the pinned llama.h API before enabling externalNativeBuild.

## Acceptance criteria
1. Build and package liblocalai.so for arm64-v8a.
2. Load a compatible GGUF with mmap enabled and mlock disabled.
3. Create a bounded context, tokenize the prompt, decode and sample tokens.
4. Stop at end-of-generation, output limit or cancellation.
5. Free sampler, context and model resources in reverse order.
6. Test airplane-mode generation and repeated load/unload on a real Android device.
7. Report native failures to the UI without claiming successful inference.

No model weights are bundled. Users import compatible models separately.

## Opt-in build
With a reviewed pinned source checkout in place and NDK 27.2.12479018 installed, run `gradle :app:assembleDebug -PenableNative=true`. The default build remains cloud-only. Native compilation and device tests are required before release.
