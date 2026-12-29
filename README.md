# Local AI w GPT and Gemini

Android development preview for chatting with imported local GGUF models or configured OpenAI and Gemini APIs in a shared conversation. Online requests require confirmation, valid credentials and a model ID. API access is not guaranteed to be free.

## Unified ARM64 APK

The standard APK includes both the existing online chat backend and native llama.cpp CPU inference on ARM64 phones. No second installation or model weights are required. Import a compatible GGUF, select Local mode, and use Load model to warm up and Unload model to free memory. The model remains resident between successful requests and clean cancellation. Switching or deleting models, genuine inference failure, or activity destruction can release it. Low RAM blocks new requests without automatically unloading the model. Other CPU architectures are not supported by the standard APK.

The two curated Qwen2.5 0.5B and Qwen3.5 0.8B default Q4 downloads are verified against the same SHA-256 values used in CI. Filter the starter catalog or choose another public Hugging Face owner/repository and exact GGUF filename. An optional trusted SHA-256 can be supplied for custom downloads; without one, only size and GGUF header checks apply. Curated checksums cannot be overridden. Custom model compatibility is not guaranteed. No model weights or API keys are bundled. Local generation has no network fallback. The current implementation returns a complete response rather than streaming live tokens. RAM fit is an estimate, not a guarantee.

## Memory controls

Open **Menu → Options**. Low RAM permits up to 2,048 tokens, Balanced up to 4,096, and Long context up to 10,240. The native engine checks model training limits and estimates full-layer KV memory for recognized model architectures; unknown geometry falls back to the conservative generic estimate. A normal native allocation rejection can fall back to a smaller context; actual memory consumption and Android device compatibility remain unverified. The chosen profile is applied the next time a model loads; it does not interrupt a loaded model. The native planner reduces context further if needed; the model list shows a conservative estimate before loading, while actual context capacity is displayed in inference stats. Local history preparation maps only the latest 256 messages before applying the existing character/token budget.

**Clear RAM** explicitly unloads the resident model and requests JVM garbage collection. It reports observed process PSS before/after and available system RAM; these are approximate snapshots, not guaranteed reclaimed memory. Saved chats, models, attachments, credentials and staged files are not deleted. Android app settings can be opened for other apps; the app does not request or attempt to kill other apps' processes.

## Offline performance

Tap the status line beneath the composer to see measured prefill and generation rates, prompt/output token counts, context usage, native first-token latency, RAM and thermal status. Native latency excludes model loading and UI rendering. Warm-up and total response time are shown separately in the status line. Timing is reported after completion, not streamed.

### Experimental hardware acceleration

The [Experimental Vulkan preview workflow](../../actions/workflows/vulkan-preview.yml) is separate from the normal CPU release. Its ARM64 artifact is a developer preview, not a device-tested release. If built with Vulkan, Options → Local inference offers a persistent GPU opt-in (off by default), applied only on the next model load. Low RAM mode retains CPU inference. The loader attempts eight layers for eligible models with extra RAM headroom and falls back to CPU after normal allocation failures. Status distinguishes CPU from confirmed Vulkan weight-buffer allocation, which does not guarantee faster GPU compute. See the native notes for device validation and limitations.

## GitHub workspace

Open **Menu → GitHub repository**. Enter the repository owner/name and branch, browse folders, pull a regular UTF-8 text file, or create a new file. Use **Ask AI about this file** to insert a bounded excerpt into the chat draft; it is not sent automatically. After asking for a complete replacement in one fenced code block, reopen the GitHub workspace, pull the file and select Stage latest AI code. Confirm staging and inspect the entire replacement; nothing is committed until you explicitly push. You can also edit manually, enter a commit message and confirm **Commit & push**. The GitHub Contents API creates a remote commit using the original blob revision to reject conflicting modifications.

Public pull works without authentication; private repositories and pushes require an eligible GitHub token with the appropriate repository permissions. Saving the token is optional and uses Android Keystore encryption. The token is sent only as an authorization header to GitHub, never in commits or AI drafts. Models and chat history are not uploaded by this tool. Only selected text files up to 256 KiB are supported. Add up to four files to an AI context basket; excerpts are limited to 4,000 characters total. Stage up to eight changed files for one source branch, review their changed-region previews, and publish a single commit on a new review branch. Use Check staged revisions to read all staged paths against one immutable source revision before publishing. Changed, removed, colliding and unsupported paths are flagged. For changed text files, Review conflict compares local and remote edits, suggests a conservative merge only for separated changed regions, and requires review before saving the resolved file against its new blob revision. Overlapping changes require manual editing. Removed stages can be undone during the current panel session. The full change set is previewed before publication. The app verifies original blob revisions and checks that the source branch did not move while preparing the commit. It never updates the source branch in this mode. After publishing, create a draft or normal pull request with a title and description, after explicit confirmation. The app checks the published branch head first and can open the resulting pull request in your browser. Pull request creation requires the corresponding GitHub repository permission; no automatic merge is performed. The most recent published review and pull request are saved privately along with staging and context, and remain available after restarting the app. Selected cached files with verified original Git blob hashes can be opened and edited offline; a remote push still requires network access and revision checks. Staged changes and context are stored atomically in app-private, non-backed-up storage, and restored when the GitHub workspace is opened. Closing the panel releases the in-memory snapshot without deleting the saved workspace. Use Clear saved workspace to remove the local copy (including the remembered review and pull request); it does not delete remote files or credentials. If restoration fails, explicitly clear the saved workspace before staging or adding context. Unstaged edits are lost on dismissal. This is GitHub API-based sync, not full Git clone, merge, or a background coding agent.

For AI multi-file edits, add pulled files to context, select Prepare multi-file edit prompt, describe the changes, and review the latest AI change set after the response. The app accepts only a single structured JSON change set for selected files from one branch. It verifies the full original text against the original Git blob SHA, rejects duplicate or already staged paths, and previews the changes before explicitly staging. Multi-file replacement staging is disabled if the selected files do not fit the complete 4,000-character context budget; inspect complete replacements before publishing. No commands or remote writes are executed automatically.

Use Default branch or Find branches to select the source, and inspect recent commits, open pull requests and workflow status directly from the panel. Search repository finds up to 100 regular, small file paths from a single remote tree revision, without downloading file contents. Truncated results are labeled; large repositories can still be browsed by folder. Each activity list is bounded to the first page (100 branches, 20 commits, pull requests or workflow runs). Select an open pull request to view its description, head/base revisions, reported mergeability and up to 30 changed-file patch previews. Patches are bounded and may be unavailable; full review and merge remain on GitHub. Select a workflow run to inspect up to 30 jobs and 20 steps per job, open full logs in GitHub, or explicitly retry a failed or cancelled run. The retry verifies its current branch, status and conclusion, and requires a token with Actions write permission. Failed runs retry failed jobs; cancelled runs retry the complete workflow. No automatic retries are made. Refresh the exact selected run or watch it for up to 12 checks at 15-second intervals, with a stop-watching control that never cancels the remote run. A completed unsuccessful run can prepare a bounded AI diagnosis draft from failing job/step metadata (not full logs). Browse published release metadata and assets, open the official release page, and inspect open issues or prepare an AI fix-plan draft. Release installation and signature verification are not implemented in the panel. Results link to GitHub for full details.

## Workspace tasks

Open **Menu → Workspace tasks**, queue a saved GitHub workspace review, then start it. The review runs four local checks of the saved context and staging snapshot: cached original Git blob hashes, staged file counts, basic text diagnostics, and replacement byte totals. Each completed check is saved atomically alongside its report; pause, cancel, retry as a new task, or remove finished history. Closing the panel does not stop an active review while the activity remains alive. After process interruption, explicitly resume; a changed input fingerprint refuses to mix old and new results. Alternatively queue **Local AI repository review**, select a compatible GGUF in Local mode, save GitHub context or staged files, and start the task. It performs four actual local model requests for code purpose, risks, tests and an improvement plan, using bounded excerpts and the same resident session. Each short result is checkpointed; resuming requires the same snapshot and model file identity (filename, size and modification time). Results are suggestions, not verified findings, and can be explicitly added to a chat draft. Conflicting model operations are disabled while the AI review runs. No remote requests, code execution, automated edits or build verification occur. Android foreground services and unattended coding remain future work.

## Offline project files and chat backups

Open **Menu → Project files** to inspect a ZIP or UTF-8 text file using the system document picker. The preview indexes up to 48 text files (32 KiB each), 256 archive entries and 16 MiB compressed/expanded data. It rejects traversal paths and duplicate entries, skips unsupported files and common secret filenames, never extracts or executes archives, and stores the bounded text index privately. Search is literal and case-insensitive, not semantic or embedding-based. Review a chosen excerpt before adding it to the chat draft; provider confirmation still applies. Export a plain-text index report or clear the derived index without changing the original files. The index is not a complete backup of your project and does not replace reviewing files for secrets. It is loaded on demand and releases its text from memory when the panel closes.

Open **Menu → Chat backup** to export a versioned JSON snapshot of up to 4 MiB of supported chat messages. The system picker controls the destination; the snapshot is readable text and must be kept private. Restore checks that the current and backup histories share the same prefix, previews the missing-message count and appends only missing messages in one SQLite transaction after confirmation. A conflicting backup is rejected without replacing the current chat. Models, attachments, API credentials, settings and drafts are not part of this snapshot. This is manual text-only backup, not automatic or encrypted full-device backup.

## Guided start and starter projects

A skippable quick-start guide shows the current device RAM, memory profile and shortcuts to models, GitHub, local files and tasks; it can be reopened from Menu → Get started. Existing settings are not changed automatically. Menu → Create a project generates a functional offline web task-list or notes starter with four source files and exports it as a ZIP. It can also prepare a reviewed AI planning draft. It does not execute generated code, build an APK or publish a repository.

## MCP preview

Open **Menu → Plugin Hub** to add a trusted HTTPS MCP server. Server addresses can be saved; optional bearer credentials remain in memory only. Discover tools, resources, resource templates and prompts. Tool and context requests require explicit review of the endpoint, selected metadata and exact arguments. Read-only tool execution is limited to servers that explicitly declare read-only, non-destructive and closed-world hints; these declarations are not guarantees. No AI reply automatically invokes a tool.

Plugin Hub also includes built-in, bounded offline arithmetic, text statistics and JSON formatting. These tools use deterministic local code, not an embedded interpreter or network. Review text results before optionally adding them to your existing chat draft. No content is automatically sent to a model, and no resource URI is opened directly. Resource templates are listed but not expanded. The preview supports the pinned 2025-03-26 HTTPS Streamable HTTP protocol, not all MCP deployments.

See [MCP setup and limitations](docs/plugin-sdk.md#mcp-preview-0516) for step-by-step instructions and remaining restrictions.

## Build locally

Install JDK 17, Gradle 8.9, Android SDK 35 and build tools 35.0.0. For the native build, also install Android NDK 27.2.12479018 and CMake 3.22.1.

```bash
# Unified ARM64 preview (default)
bash scripts/fetch-llama.sh
gradle :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
# Optional cloud-only developer build (not released)
gradle :app:assembleDebug -PenableNative=false
```

GitHub Actions builds the unified ARM64 APK and checks both native and online backend packaging before publishing a milestone preview. These debug APKs are for development, not production signing or distribution.

## Current limitations

- Native engine targets the pinned llama.cpp b8185 commit, including Qwen3.5 text architectures; compatible model architecture and chat template required.
- Physical-device inference, speed, memory usage and airplane-mode checks remain to be verified.
- Model import and curated model downloads are supported, including Qwen3.5 0.8B Q4_K_M and Qwen2.5. A broader model browser, general plugin runtime and Windows support remain future work. MCP is a manual, bounded HTTPS preview; local stdio, provider-native tool calls and full permission isolation remain unfinished.
- Screenshots and files can be stored privately and attached to supported online requests. Offline image and PDF inference are not implemented.

See the [weak-point milestone checklist](docs/weak-points-milestone.md) for the remaining master-prompt gaps and evidence boundaries.

See [native integration notes](app/src/main/cpp/README.md) for manual validation.
