# Local AI w GPT and Gemini

Android development preview for chatting with imported local GGUF models or configured OpenAI and Gemini APIs in a shared conversation. Online requests require confirmation, valid credentials and a model ID. API access is not guaranteed to be free.

## Build variants

- **ARM64 native preview:** includes llama.cpp CPU inference and supports compatible decoder-only instruct GGUF models. Import a model, select Local mode, then send a message. Models are mapped from app-private storage and kept loaded between successful requests. Use Load model to warm up the selected model before sending a message, and Unload model to free memory. The app releases the model when switching/deleting models, after genuine inference failure, or when the activity is destroyed. A clean Stop between native decode operations keeps the model loaded. Low RAM blocks new local requests but does not automatically unload a resident model.
- **Cloud preview:** smaller fallback APK without a native engine. Supports cloud chat and private chat/file storage.

The two curated Qwen2.5 0.5B and Qwen3.5 0.8B default Q4 downloads are verified against the same SHA-256 values used in CI. Other filenames have size and GGUF header checks only. No model weights or API keys are bundled. Local generation has no network fallback. The current implementation returns a complete response rather than streaming live tokens. RAM fit is an estimate, not a guarantee.

## Offline performance

Tap the status line beneath the composer to see measured prefill and generation rates, prompt/output token counts, context usage, native first-token latency, RAM and thermal status. Native latency excludes model loading and UI rendering. Warm-up and total response time are shown separately in the status line. Timing is reported after completion, not streamed.

## GitHub workspace

Open **Menu → GitHub repository**. Enter the repository owner/name and branch, browse folders, pull a regular UTF-8 text file, or create a new file. Use **Ask AI about this file** to insert a bounded excerpt into the chat draft; it is not sent automatically. After asking for a complete replacement in one fenced code block, reopen the GitHub workspace, pull the file and select Stage latest AI code. Confirm staging and inspect the entire replacement; nothing is committed until you explicitly push. You can also edit manually, enter a commit message and confirm **Commit & push**. The GitHub Contents API creates a remote commit using the original blob revision to reject conflicting modifications.

Public pull works without authentication; private repositories and pushes require an eligible GitHub token with the appropriate repository permissions. Saving the token is optional and uses Android Keystore encryption. The token is sent only as an authorization header to GitHub, never in commits or AI drafts. Models and chat history are not uploaded by this tool. Only selected text files up to 256 KiB are supported. Add up to four files to an AI context basket; excerpts are limited to 4,000 characters total. Stage up to eight changed files for one source branch, review their changed-region previews, and publish a single commit on a new review branch. The app verifies original blob revisions and checks that the source branch did not move while preparing the commit. It never updates the source branch in this mode. After publishing, create a draft or normal pull request with a title and description, after explicit confirmation. The app checks the published branch head first and can open the resulting pull request in your browser. Pull request creation requires the corresponding GitHub repository permission; no automatic merge is performed. The published review and pull request controls remain available until the GitHub panel is dismissed. Staged changes and context are held in memory across chat/repository navigation, but are not persisted across activity or process recreation. Unstaged edits are lost on dismissal. This is GitHub API-based sync, not full Git clone, merge, or a background coding agent.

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
