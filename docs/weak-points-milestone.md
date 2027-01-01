# Weak-point development milestone — 0.5.17 preview

This checklist is mapped to the original 76-section master prompt. Percentages are approximate planning estimates, not measured code coverage or verified acceptance. A 50% estimate means a usable bounded slice with meaningful tests, not full original-scope completion. 100% requires all agreed acceptance checks including physical Android where relevant. Windows is deferred and voice input was removed at the owner's request.

Do not mark the target complete while any active item remains below 50%.

| Feature area | Previous estimate | Milestone estimate (pending final CI/device testing) | Remaining work |
|---|---:|---:|---|
| Hybrid RAM/storage | 45% | 48% | On-demand project and GitHub index loading reduces RAM; native layer/flash benchmarks still needed. |
| Android resource priority | 30% | 30% | Foreground service, notified tasks, battery and thermal orchestration. |
| Performance modes | 45% | 45% | More adaptive profiles and actual device benchmarks. |
| Large models | 35% | 35% | Model compatibility and real larger-model tests; no oversized-model guarantee. |
| Model browser | 45% | 55% | Custom public GGUF selection, filtering and checksum; registry discovery/metadata still limited. |
| Model import/export | 40% | 42% | Public download expanded; export/uploads and provider access remain. |
| Model routing | 15% | 18% | Guided model advice; capability-based routing remains. |
| Additional providers | 10% | 10% | Compatible adapters and eligible credentials. |
| Offline recovery | 40% | 45% | Task recovery and safe retries; interrupted network response continuation pending. |
| Attachments | 45% | 48% | Local text/ZIP inspection; multiple attachments and formats needed. |
| Screenshot/image analysis | 40% | 40% | Offline OCR and vision support pending. |
| Documents and RAG | 10% | 35% | Persistent bounded text indexing and literal retrieval; PDF/office parsers and embeddings pending. |
| Project archives | 0% | 40% | Bounded ZIP inspection, path validation and text indexing; safe extraction/edit/build/export workflow pending. |
| File generation | 15% | 45% | Real web starter ZIP and index report export; additional file types and APK builds pending. |
| Coding agent | 35% | 48% | Local AI review steps, issue/Actions diagnosis, starter plan; autonomous edit/test/fix cycle pending. |
| Mobile IDE | 20% | 30% | Existing editor plus local source search and project scaffold; tabs, diagnostics and build tools pending. |
| Long-running tasks | 26% | 48% | Persistent dashboard, real local reviews, pause/cancel/retry/resume; foreground execution service, arbitrary multi-step jobs and duration limits pending. |
| Repository memory | 15% | 35% | Private text index and bounded retrieval; project-specific incremental indexing/semantic features pending. |
| Shared agent state | 20% | 35% | Saved review results and issue/Actions drafts transfer between providers; automated orchestration pending. |
| GitHub workflow automation | 40% | 50% | Exact run refresh/watch, failed-job diagnosis and explicit retries; automated fix and test loop pending. |
| Screenshot bug fixing | 25% | 25% | Screenshot OCR and linked source diagnostics pending. |
| One-click app creation | 5% | 35% | Two functional web source templates and AI planning; arbitrary generation/compile/test pending. |
| Agent permissions | 40% | 42% | Read-only, bounded tasks and tools; explicit per-task/repo scopes and policy enforcement pending. |
| Inference recovery | 15% | 18% | Restartable AI review steps; partial token and context snapshot recovery pending. |
| Backups | 10% | 45% | Versioned chat-only export/atomic conflict-safe restore; full incremental project/model/settings backups pending. |
| Self-healing | 45% | 48% | Task interruption recovery and input validation; comprehensive fault recovery pending. |
| Home screen | 45% | 50% | Real menu shortcuts for task, project, backup and guided creation; broader project dashboard pending. |
| Setup wizard | 10% | 50% | Skippable real RAM-aware setup; advanced detection and setup flow pending. |
| Beginner/advanced modes | 30% | 40% | Guided beginner navigation; full separate modes pending. |
| Progress UI | 35% | 50% | Saved step reports, task queue, CI watch control; global consolidated progress pending. |
| Universal plugins | 20% | 30% | MCP manual remote and built-in offline tools; broader adapters and sandbox pending. |
| Plugin hub | 45% | 50% | Built-in tools and metadata/remote server previews; installation/update lifecycle pending. |
| Plugin categories | 5% | 15% | Text, JSON, maths and existing GitHub/MCP; many categories pending. |
| MCP cross-provider tools | 0% | 25% | Manual tool/result drafts can be used with any configured provider; native function/tool adapters pending. |
| Automatic plugin selection | 0% | 0% | Safe tool recommendation and selection remain pending. |
| Plugin SDK | 25% | 25% | Manifest preview documentation; plugin execution extension API pending. |
| Plugin security | 35% | 40% | Local tool input and recursion limits, no execution; full isolation and permission audit pending. |
| Plugin resource management | 15% | 20% | On-demand bounded local tooling and source indexes; resource limits/worker isolation pending. |
| Plugin persistence/updates | 30% | 32% | Existing manifest persistence and saved results via chat; update/rollback pending. |
| Offline plugins | 0% | 50% | Three bounded, actual local tools and explicit result transfer; SDK and additional categories pending. |
| Updater | 25% | 35% | Release metadata and official release URL; automatic artifact download, hashes and signing checks pending. |
| Continuous tests | 40% | 48% | New unit tests for review, archive, backup, workflow, tools, downloads, starter and releases; instrumentation/device coverage pending. |
| Reliability tests | 25% | 35% | Input bounds, interruption state and conflict-safe backup tests; process-kill and device fault tests pending. |
| Acceptance | 30% | 35% | CI compile/lint/host native smoke coverage; physical Android tests and provider credentials still needed. |

## Evidence boundaries

- The local AI review uses the selected resident model only; outputs are suggestions, not actual fixes, builds or test results.
- GitHub Actions watch is bounded and stops on completion or user cancellation; it does not cancel the remote run or auto-retry.
- The archive inspector does not extract or execute files. Search is literal, not semantic.
- Chat backup is manual, text-only and readable JSON. Restore only extends a matching history; no existing messages are removed.
- Custom GGUF downloads are public-only and require a compatible model; unverified checksums are identified.
- Release metadata is read-only and opens the official page; it is not an APK installer.
- The first-run guide, starter generator, task panel, and storage footprint changes still need physical-device UI and lifecycle testing.
- No unrestricted shell agent, background execution guarantee, paid-service bypass, or automated publishing of user code added.

## 0.5.18 follow-up milestone

The following revisions supersede the 0.5.17 row estimates where listed. Other active areas retain the earlier estimate. These are scope estimates pending final CI and physical-device verification, not evidence of full acceptance.

| Feature | Revised estimate | New working slice |
|---|---:|---|
| Performance modes | 55% | Battery Saver, Adaptive and High Performance settings; actual thread limits and thermal-aware load policy. |
| Model import/export | 55% | User-selected, bounded streaming GGUF export, without automatic model unloading. |
| Model library | 70% | Persistent favorites, display-only aliases, header inspection, exports and model list recommendations. |
| Model routing | 45% | Resident/size/context recommendations; capability routing and cloud selection remain manual. |
| Offline recovery | 55% | Explicit retry of saved unanswered message with current provider, no duplicate user message. |
| Attachments | 55% | On-device OCR from supported saved image attachments. |
| Screenshot/image analysis | 60% | Actual bundled text OCR and review; full visual interpretation and device tests pending. |
| Documents and RAG | 50% | Bounded ranked term retrieval, local storage and selected multi-file excerpts; embeddings and office parsers pending. |
| Project archives | 50% | Safe indexed-text browse/edit/save/export with confirmation; skipped files are not exported. |
| File generation | 50% | Functional starter and edited text ZIP exports, report and chat backup exports. |
| Coding agent | 52% | Real multi-step resident-model review, issue and screenshot diagnosis, local source edits; autonomous edit/test loop pending. |
| Mobile IDE | 45% | Offline text editing and source ZIP export, ranked search, GitHub editor and staged changes; tabs/syntax/build tools pending. |
| Long-running tasks | 55% | Real 5–360 minute per-run deadlines and active-time checkpoints, pause/resume/cancel, local model review; Android foreground service and broader task types pending. |
| Repository memory | 50% | Private indexed text, ranked retrieval and evidence transfer; incremental repo-wide index and embeddings pending. |
| Shared agent state | 50% | Saved task findings, explicit tool-result journal and saved selections, provider-independent proposal transfer. |
| Screenshot bug fixing | 50% | Actual OCR plus reviewed diagnosis draft; no automatic verified fix claimed. |
| Agent permissions | 55% | Persisted read-only GitHub policy enforced before network; offline request mode and manual approval preserved. |
| Inference recovery | 30% | Retry saved unanswered message and checkpoint AI tasks; no partial token or KV recovery yet. |
| Backups | 48% | Chat snapshot and edited indexed-text export; full encrypted incremental backups still missing. |
| Self-healing | 50% | Explicit retries, thermal-aware load selection, validated checkpoint transitions; full device fault tests pending. |
| Beginner/advanced modes | 45% | Guides and explicit permissions, no complete separate advanced UI mode. |
| Progress UI | 60% | Per-run limit, active duration and saved review steps. |
| Universal plugins | 40% | Manual MCP plus built-in local tools, OCR path and explainable tool matching; general executable adapters pending. |
| Plugin hub | 60% | Saved tool results, matching suggestions and restored selections; plugin package install/update pending. |
| Plugin categories | 25% | Current GitHub, text, JSON, arithmetic, OCR and MCP catalog features; many official integrations pending. |
| MCP cross-provider tools | 45% | Direct latest assistant reply proposal transfer and private result history, still manual approval and no provider-native call adapters. |
| Automatic plugin selection | 50% | Explainable tool recommendations and explicit selection; never auto-executes. |
| Plugin SDK | 35% | Updated examples and documented built-in and MCP lifecycle; no third-party executable SDK. |
| Plugin security | 50% | Offline-only remote request policy, bounded metadata recommendations and private opt-in result journal; full sandbox and audit pending. |
| Plugin resources | 25% | Bounded local tools and on-demand result/index use; OS-level isolation not yet present. |
| Plugin persistence/updates | 50% | Explicit saved results and saved-server tool selection restoration; update and rollback lifecycle pending. |
| Offline plugins | 55% | Local tools, OCR and file retrieval; no arbitrary executable plugin runtime. |
| Updater | 45% | Dedicated matching-channel official release checker requiring APK/checksum asset metadata; actual hash/signature validation and installer handoff pending. |
| Continuous tests | 55% | New policy, backup, model advice, tool recommendations, timing, OCR sampling, release selection, editor and retry tests. |
| Reliability tests | 45% | More transition/size/permission checks; actual process-kill, low-RAM and physical-device cases remain. |
| Acceptance | 40% | More functional Android slices and checked CI; physical Android, eligible cloud accounts and broader integrations unverified. |

**Remaining below 50%:** additional providers, Android foreground resource priority, larger models, hybrid storage benchmarks, capability routing, mobile IDE, one-click arbitrary app generation, inference recovery, full project backups, separate UI modes, universal plugin runtime/categories/SDK/resources, provider-native tool adapters, updater verification, and device reliability/acceptance. The user's all-50% goal is not complete.


## Next development branch — compatible cloud, UI modes and declarative tool SDK

Not yet released. The following are implemented on the development branch and await full CI and device verification.

- Additional providers: approximately 50% (generic compatible text endpoint, optional endpoint-bound encrypted token, no redirects, explicit destination disclosure or automatic fallback; provider-native non-text capabilities remain unsupported).
- Beginner/advanced modes: approximately 55% (persistent and reversible menu modes; advanced controls remain accessible by switching back).
- Plugin categories: approximately 50% for bounded built-in utility categories (text, arithmetic, JSON, digest, URI inspection and local pipeline recipes alongside existing MCP/GitHub/OCR). External service integrations are still limited.
- Plugin SDK: approximately 50% (versioned, strictly allowlisted JSON recipe format, one to five local operations, private validated recipe persistence, no executable scripts or network access, explicit review and execution; general executable package SDK remains outside this slice).
- Universal plugins: approximately 45% (declarative recipes are real local tools but are not arbitrary third-party executable packages).
- Mobile IDE: approximately 50% (bounded source change preview, exact unique-context replacement and an explicit file-excerpt AI review handoff; full build/debug features pending).
- Updater: approximately 55% (user-selected APK streaming SHA-256 comparison and Android package/signer/version inspection; no auto-download or installation, device validation pending).
- Plugin resources: approximately 35% (bounded input/step/output sizes and interruptible checks; no arbitrary code sandbox).

The remaining below-50% features are unchanged unless listed above. Never regard these estimates as verified release acceptance.


## Post-0.5.19 recovery and resource safeguards

Development changes; CI and physical device verification are tracked separately. These estimates do not mean the entire master prompt is 50% complete.

- Inference recovery: completed response checkpoints cannot be replaced by another response, a new user message or a backup restore. Before a new request, reconcile a pending completed response without sending again; cancellation/error paths attempt recovery. Completed replies are saved with a non-cancellable database commit. Tokens that have not reached the Kotlin layer and KV-cache state are still not recoverable (approximately 40%).
- Model routing: advice and actual send/retry share one attachment-capability matrix. Unsupported attachments block sending instead of being silently omitted; route changes and cloud requests still require user interaction (approximately 50%).
- Android resource management: existing foreground transfer service plus review step-boundary low-RAM/critical-thermal pause, saved progress and explicit resume. No foreground inference execution or dynamic mid-generation thermal controls (approximately 40%).
- Plugin resources: bounded built-in work has a cooperative five-second timeout and cancellation, and reports measured elapsed milliseconds and input/output character counts. This does not guarantee hard CPU/memory isolation (approximately 45%).
- Backups: reject restores while a completed response is pending; existing encrypted chat export remains. Full project/settings/model backups and incremental history remain unfinished.
- Reliability: extend SQLite migration/recovery smoke test to reject checkpoint overwrite, new sends and conflicting restores, and confirm exactly-once recovery. Extend route unit tests to assert advice and send policy match. Android instrumentation must still be executed on a compatible device, not merely compiled.

### Indexed-project edit rollback

- Backups: one pre-edit snapshot is written atomically before saving a changed indexed file. SHA-256 binds it to the exact resulting revision and checks the decoded prior content. Explicit Undo last saved text edit restores it once; new imports and explicit clearing remove the old rollback. Original files, credentials, and model weights are not backed up. This is one-step private indexed-text rollback, not full-project incremental backup (approximately 52%).
- Device smoke runner covers a reopened store, stale revision refusal, exact restoration, repeat-undo refusal and clearing the rollback with the index. Execution on an Android device is still required.

### Conservative large-model profile

- New optional Large model profile caps context at 1,024 tokens and CPU workers at three, with GPU loading disabled. It does not relax weight memory, Android reserve, model training context or current low-memory checks. Unit tests cover a synthetic 4 GiB weight estimate, oversized rejection, low-memory rejection and persistence. A synthetic fit is not a real 7B/70B model benchmark. Larger-model compatibility remains experimental (approximately 40%); device model measurements remain required.

### Recoverable verified model downloads

- Download manager: trusted SHA-256 model downloads retain up to four bounded-by-disk partial files privately; choose the same verified model again to resume via an exact HTTP Range request. Range mismatches are rejected, an HTTP 200 response restarts from zero, and final promotion requires a complete GGUF header and full SHA-256 check. No unverified partial is listed as installed. Explicit clearing removes only unfinished verified downloads. Unverified custom imports keep the previous one-shot behavior. No auto retry, concurrent queue, Wi-Fi policy, or real network/device validation claimed (approximately 50%).
- Unit tests cover interrupted stream/reopen/resume, incomplete/incorrect ranges, checksum failure, and clearing partials without deleting models. CI and actual HF range behavior must be checked separately.

### AI-generated web project source

- One-click app creation: prepare an explicit provider-neutral source generation request from a project name/description, then review the latest AI response as four bounded text files with fixed safe paths. Each source file is readable in the review panel; all four must be marked reviewed before exporting a real ZIP. No source execution, testing, publishing or APK generation is performed. This complements the two working templates (approximately 45%).
- Unit tests cover actual ZIP export, missing/duplicate/traversing paths, oversized content, trailing text and overly nested JSON. Model output quality and device UI remain unverified.

### Plugin resource coordination

- Local built-in tool execution and remote MCP operations now share a UI execution lane. While a local tool runs, discovery and reviewed remote calls cannot start; while remote operations run, offline tool execution is unavailable. The Plugin Hub remains open until a running local/remote operation finishes or is cancelled, preventing ordinary dismissal from immediately starting inference while plugin work is active. Existing explicit permission reviews and timeout controls are preserved. This is cooperative UI scheduling, not OS sandboxing or hard resource isolation (approximately 50%).

- The shared idle policy is unit-tested across all 32 combinations of the five busy flags; Android interaction tests remain pending.

### GitHub Actions, app creation and provider review

- Select an Actions run and choose Show build artifacts. The app checks the run and branch, lists up to 30 items, and opens unexpired artifacts on GitHub for manual download. Browser access can require sign-in. The app does not install or execute these files.
- Create a project, review each file, then stage the four files under a named folder in a GitHub workspace. Staging uses one private snapshot and rejects duplicate paths, mixed targets and overflow. Check staged revisions before publishing a review branch. Web project creation is estimated at 50% for this bounded workflow. Generated projects still need independent execution and testing.
- Plugin Hub accepts standalone OpenAI function tool call and Gemini functionCall JSON alongside neutral proposals. The existing selected-tool checks, manual review and explicit approval still apply. Estimated cross-provider proposal support is 50%. Live provider tool-call dispatch and arbitrary runtimes remain outside this implementation.
- Android power saving caps CPU availability for the next model load and disables GPU loading. Critical heat or low memory stops new local chat inference. The model browser reports estimated peak memory or minimum shortfall. Resource management is estimated at 45%. Larger model performance still needs physical-device measurements.
- Tests cover artifact identity, provider proposal forms and rejection, resource thresholds, and staging persistence and conflicts. CI, physical Android behavior and live provider checks are separate evidence.

### Pull request review and offline retry

- Opening a PR checks the head and base before and after reading the file list. Merge also checks the reviewed base SHA. GitHub's merge endpoint guards the head SHA, but the base can still move after the last check.
- Select a text patch to append up to 4,000 UTF-16 code units to the chat draft. Review any sensitive content and the selected provider before sending. No GitHub comment is posted.
- Retry offline with just the last unanswered message to reduce context pressure without deleting earlier messages. This restarts generation from the saved input. Partial output is not resumed.
- Route advice and local controls now reflect critical heat and low memory. Backup import rejects non-string message fields and malformed version types.

### Encrypted GitHub workspace recovery

GitHub workspace backup exports staged originals and replacements, selected context files, review branch metadata and the saved pull request reference. The .laiw archive has a distinct authenticated header from .laib chat backups. It uses the same password-based encryption and limits plaintext to 4 MiB. API settings, account tokens and unsaved editor changes are excluded. Source files can contain secrets.

Inspect the archive and confirm its paths before restoring. The app checks again for existing work inside the synchronized save operation. It refuses to replace any nonempty workspace. Restore uses private local storage and never publishes to GitHub. Review file contents and run preflight before publishing. Full device recovery, large archives and on-device document provider tests remain pending.

### Single-turn CPU recovery

The offline CPU retry button unloads the resident model and uses a temporary CPU-only large-model profile for the last saved unanswered message. The context cap of 1,024 tokens includes input and output. The temporary model closes on completion, failure or cancellation. The regular profile, GPU preference and earlier chat history remain intact. Retry starts a fresh response and cannot resume a partial generation. The loader checks heat, power saving and RAM again before context allocation and CPU fallback.

### GGUF inspection and plugin resource limits

- Inspect reads bounded GGUF metadata to report architecture, training context and split count. Estimated context uses the active memory profile, current RAM and the reported training limit. Split files receive a warning. The scanner skips tokenizer payloads and marks truncated, unsupported or oversized metadata partial. It does not join shards or certify backend compatibility.
- Remote MCP sessions share a 4 MiB response budget across discovery, revalidation and results. Android pressure stops new requests and subsequent stream reads. A blocked socket may still wait for its timeout. Check the remote service before repeating any approved tool call.

### Commit review and recipe exchange

Commit history supports in-app inspection of up to 30 paths for an exact commit SHA. A selected text patch can be added to a chat draft. Check the excerpt for private information before sending. Browser links remain available for complete diffs.

Plugin Hub imports and exports UTF-8 recipe JSON through the Android document picker. Import previews the name and ordered operations before replacing the draft. Saving and running require separate actions. Export contains the recipe definition only. The Android crash summary tool extracts up to six JVM exception types and three frames per type from pasted text. Identifiers and filenames can still be sensitive.

### Installed model routing and issue discussions

- Recommend a route retains a resident or eligible selected local model. If neither is available, it offers a compatible installed alternative using the current preference. Choosing it updates the selection without sending a message. Local model inspection informs estimates for the current library session, including training context and split-file warnings. Uninspected files still use size estimates.
- Open issues → Review comments loads up to 30 comments. Select one to three excerpts (up to 2,000 UTF-16 units each) to append a fix-plan request to the chat draft with the issue title and description excerpt. No comments are posted. Review private data before sending.

### Release asset and model integrity checks

GitHub Releases displays selectable SHA-256 values when supplied by GitHub. Paste a trusted reference in Import GGUF to compare bytes during the existing streaming copy. A mismatch prevents promoting the temporary file. Import shows copied MiB and, when the document provider supplies size, a percentage. An empty checksum retains header and size checks only.

Plugin Hub → Built-in offline tools → Check a file against SHA-256 reads a user-selected file in chunks with cancellation. It does not install files or send data to chat. A cloud document provider may fetch bytes remotely. A matching file hash alone does not authenticate its publisher.

### Update checks and device recovery coverage

App release check accepts the official same-channel asset digest or a selected SHA256SUMS.txt file with exactly one matching APK filename. CPU and Vulkan names are handled independently. Verification remains local and checks the APK hash, package, installed signer and version code; no installation occurs. Cancelling a check releases temporary storage when the active read returns.

The device smoke runner's recovery-only mode also exercises encrypted workspace backup, restoration into an empty private store, overwrite refusal and corrupted archive rejection. Android CI compiles this runner; a real device execution is still required.

### Local context trimming and split-model preflight

Completed local inference now reports the number of prepared messages removed by native token-budget fitting. Saved history remains unchanged. This count covers the native stage only, after the transport's existing 256-message and character limits. The host JNI fixture verifies trimming with a prompt that exceeds a 512-token context and retains the final request. The loader rejects identified multi-shard GGUFs before opening native weights. Unknown or incomplete metadata remains subject to native validation. Shard joining, oversized-model performance and on-device acceptance remain outstanding.

### Larger-model regression workflow

A separate larger-model CPU workflow runs the production JNI host fixture against Qwen2.5 0.5B and Qwen2.5 3B Q4_K_M. The 3B model is pinned to [the upstream revision](https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/blob/cc1e68eea5f05f88f41a6de1fc73110178f23715/qwen2.5-3b-instruct-q4_k_m.gguf) and verified with the published SHA-256 digest before loading. The model is used for compatibility evaluation under its upstream terms and is not bundled, cached for distribution or uploaded as a build artifact. This workflow runs when native code/test inputs change or on demand. It does not establish Android RAM or temperature performance.

### CI annotations and beginner guidance

In Actions, choose a completed job and Review check annotations. The app verifies job membership in the selected workflow run and reconstructs the check-run path on GitHub's fixed API origin. The first 30 supported annotations are available, with excerpts limited to 1,600 UTF-16 units. Choose up to three for an AI diagnosis draft. Raw details are omitted and no logs, comments, writes or reruns are triggered automatically.

Get started now offers a persisted mode choice. Beginner mode provides contextual next steps for missing models, incompatible attachments, unavailable local execution and online configuration. It preserves the current chat and never changes provider automatically. Existing advanced GitHub, project and plugin controls remain accessible by switching mode.

### Reviewed MCP resource templates

Plugin Hub can now select a resource template, enter a JSON object of text variables, and review the expanded resource-read request. Only simple named variables occupying complete URI path segments are supported. Values are limited to bounded unreserved URI characters; dot and dot-dot values are refused. Before one approved read, the client relists the template catalog and rejects changed, duplicate or incomplete metadata. Returned text must match the concrete reviewed URI. Results remain untrusted and require a separate action to add to chat. Unsupported URI-template operators, arbitrary plugin runtimes and physical-device testing remain outstanding.

### Per-request online context control

Every online send and retry explicitly offers recent history (the existing 256-message maximum) or the latest unanswered user message alone. The dialog displays the destination and selected attachment. The same bounded history helper applies to official and compatible providers. Selecting latest-only excludes previous local and remote messages from that request, without deleting chat history. Attachment data remains independently included if selected. No background sending or automatic provider switch is introduced.

### Exact pull request checks and portable MCP configuration

Pull request review can load the latest check runs for the exact displayed head commit, with a bounded 30-item preview. Check responses with a different head SHA or duplicate ID are rejected. Results do not establish required-check or merge eligibility and do not trigger writes or reruns.

Plugin Hub accepts an optional MCP server configuration manifest with only NETWORK requested. The endpoint is validated as a bounded HTTPS address without embedded credentials, query or fragment. Saving does not connect or grant permissions; selecting a saved address clears the prior token and catalog. The existing discovery and per-request approval flows remain separate. Arbitrary executable packages remain unsupported.

### Local online chat attempt budget

Options now offers an optional daily request-attempt limit from 0 (unlimited, preserving existing behavior) to 1,000. The shared counter covers Gemini, OpenAI and compatible chat requests, including retries, and is persisted before invoking a provider. Failed or cancelled attempts after reservation are not refunded, and moving the device clock backwards does not reset a used day. The counter resets on a later UTC day. Confirming a cloud request displays the budget; local chat, GitHub and MCP are unaffected. This is not a currency spending limit, provider quota or billing guarantee. Actual token/cost reporting and eligible live-provider tests remain outstanding.

### Multi-file pull request review and offline spreadsheet profile

Pull request review can explicitly select up to three distinct text patches from the loaded snapshot, with 3,000 UTF-16 units per excerpt and a clear truncation marker. The local chat draft includes the exact head SHA and only selected paths. The check-run snapshot can also prepare a separate diagnosis draft containing up to 12 non-success/non-skipped check states, including pending checks without claiming they failed. Neither action sends data, reruns CI, changes files or posts to GitHub.

Plugin Hub's built-in CSV column profile uses the same bounded quoted-field parser as CSV conversion. It counts rows, ragged widths, finite decimal numbers, text, blank and missing cells without echoing cell values or assuming a header. It can be used in an offline declarative recipe; it neither executes spreadsheet formulas nor opens external files. Full spreadsheet workbook parsing remains pending.

### Saved plugin version recovery

Replacing a saved manifest keeps one preceding version in private preferences, in the same atomic edit as the active copy. The existing 32 active-manifest limit is independent of recovery copies. Review previous version lists its requested permissions, endpoint or built-in recipe steps, then explicitly swaps active and previous copies. A stale review is rejected by comparing both exact raw manifests. Removing a plugin removes its recovery copy. Previously saved metadata remains compatible. Restoring a manifest grants no permissions and neither executes a recipe nor changes any manually selected MCP address. Remote update discovery, package signature verification and general third-party execution remain outstanding.

### Fixed-address REST JSON plugin adapter (master prompt sections 52–56, 59–60)

Plugin Hub now accepts an explicitly saved REST configuration (NETWORK only) with a fixed HTTPS destination. The user reviews the exact GET and separately approves one request. No chat, attachments, app credentials or body are included. Redirects, non-JSON responses, query strings, embedded credentials and arbitrary methods are refused. Responses are bounded to 256 KiB, with a 30-second cooperative deadline, 10-second socket caps, resource-pressure checks, bounded parsing and an 8,192-character preview. The result may be saved privately or added to a chat draft with separate actions. GET semantics cannot guarantee a remote application has no side effects; only trusted read-only resources should be selected. This adapter is not general OpenAPI execution, authenticated REST, or a sandbox for arbitrary code.

### Immutable branch comparison (master prompt sections 29–31, 35)

GitHub repository activity can compare the selected branch against another branch in the same repository. Both refs are resolved and validated before requesting a three-dot comparison by exact commit SHAs; the returned base and complete nonempty ahead-commit list are checked against those revisions. The UI shows ahead/behind counts, merge base, bounded commit and file previews, and an exact comparison link. One selected text patch can be prepared for AI review without sending it. No branch, file or pull request is modified; this is not merge-readiness validation. GitHub's comparison endpoint and existing 2 MiB response cap may limit large comparisons, and the first 30 commit/file previews are not a full repository diff.

### Reviewed manual GitHub Actions dispatch (master prompt sections 29, 35, 67)

The GitHub activity screen can list the first 30 workflow definitions and prepare a read-only manual-run review for an active workflow. The user sees the repository, branch, workflow identity and reviewed branch HEAD before explicitly starting a run. Confirmation rechecks identity, active state and branch revision, and obeys offline/read-only policy. No custom inputs are supplied; workflows without manual dispatch or with missing required inputs may reject the request. GitHub dispatch uses a branch ref, so a branch move between the final check and remote execution remains possible. A successful request is acceptance only, not a successful build or run ID. No automatic retry or workflow dispatch from AI output is implemented.

### Optional idle model release (master prompt sections 5, 6, 8, 15)

Options now includes a persisted, opt-in automatic release setting. While the activity is running, the existing three-second resource monitoring and a monotonic idle clock release resident model weights after five minutes without workspace operations, or sooner on reported low memory or critical thermal status. It uses the existing off-main-thread synchronized unload path, preserves selected model, chat and files, and reloads on the next local request. Active inference, review, attachment operations and transfers are excluded; the idle clock restarts when those operations finish or the resident model changes. It is not a foreground service, a guarantee of background execution, or a means to release other applications' memory. Real-device timing, battery and memory impact still require testing.

### Optional local plugin recommendations (master prompt sections 54, 57, 60)

Built-in offline tools now provide a persisted opt-in recommendation switch and a separate, bounded task description. Deterministic whole-word phrase matching returns at most four supported local tool suggestions with the matching reason. Selecting a suggestion changes the current tool but never executes it, changes input, grants permissions or sends data. The same existing reviewed Run action, resource checks and timeout apply. Recommendations are disabled in recipe mode; manual selection is always available. This is an explainable local heuristic, not general agent-driven plugin orchestration or automatic external calls.

### Durable unfinished request metadata (master prompt sections 21, 39–41, 71)

SQLite schema v3 adds an independent single-slot request checkpoint, keyed to the latest unanswered message. Before inference, it records the selected provider, bounded model identifier, recent/latest-only/temporary CPU context mode and whether an attachment was selected. It contains no API credentials, endpoint URL, attachment payload or generated tokens; the saved conversation remains authoritative. A restart exposes the unfinished attempt and never automatically replays it. Cloud retry defaults to the saved latest-only preference if applicable, but uses current settings and requires confirmation. Completed-response recovery, a new message or a backup append atomically removes the marker. Tests cover validation and the device smoke runner now exercises v1/v2 migrations, checkpoint reopening, stale anchors, retries, backup append and completed recovery. Device execution and native partial-token/KV-cache recovery remain pending.

### Task-aware local model routing (master prompt sections 14–15, 19)

Imported local models can be assigned persistent user-defined task preferences for coding, reasoning, maths, document text and tool planning. Route advice offers an explicit task picker, prefers eligible tagged models, falls back to the existing general resident/selected/fit ordering if none match, and explains the fallback. Offline and attachment policy, RAM estimates, thermal checks and explicit route selection are retained. Removing a model also removes its tags. These user annotations are not verified benchmarks or proof of native vision, embeddings, function execution or document-processing support. No provider is switched or request sent automatically.

### MCP per-session resource profiles (master prompt sections 59–60)

Plugin Hub offers persisted Standard (36 POSTs, 256 KiB prepared request bodies, 4 MiB accepted response bodies, 75-second cooperative session deadline) and Conservative (12 POSTs, 64 KiB request bodies, 1 MiB response bodies, 35 seconds) profiles. One budget covers initialization, notifications, catalog pagination, revalidation and approved execution. The request budget is reserved before transport, and exhausted budgets block further calls. Deadline extensions are capped by the original session deadline; socket operations and best-effort session-close cleanup may take additional time. Budgeted streams count skips as reads and refuse mark/reset. The displayed counters describe attempted POSTs, prepared outbound and accepted inbound bodies, excluding HTTP headers, rejected over-limit chunks and cleanup. Default limits preserve ordinary discovery; stricter limits can stop large catalogs. This is cooperative resource accounting, not operating-system isolation, CPU measurement or an external spending guarantee.

### Reviewed remote Actions cancellation (master prompt sections 29, 35, 50, 67)

An active selected Actions run can be reviewed for ordinary remote cancellation. The read-only review displays the repository, branch, exact run ID, attempt, commit and current state. Explicit confirmation re-fetches the run and rejects changed identity, attempt, commit, branch or inactive state before one POST to the official cancellation endpoint. Offline/read-only policy is preserved, no force-cancel or automatic retry is added, and stopping local monitoring remains distinct. GitHub may accept a request without having completed cancellation; already performed work is not rolled back. Since the API accepts only a run ID, an attempt change after final revalidation is still possible. Regression tests exercise the transport without cancelling any live workflow.

### Encrypted offline project index backup (master prompt sections 32, 42, 71)

The Offline project files screen exports or inspects a dedicated password-encrypted saved-index snapshot using the existing PBKDF2/AES-GCM archive mechanism and a distinct authenticated LAIP format. It preserves exact UTF-8 indexed paths, saved text edits and inspected/skipped counts, with bounded field sizes and strict decoding. Restoring requires explicit review of file paths/counts and an empty private index; the store checks again at write time. Original archives, skipped files, unsaved edits, credentials stored elsewhere and undo history are excluded; indexed text itself may contain secrets. No automatic upload, restore, deletion or execution occurs. Unit tests cover round trips, maximum indexed content, wrong passwords, tampering, cross-format rejection and malformed authenticated payloads; the device smoke runner includes restore, reopening and nonempty-index refusal. Automatic scheduled and incremental project backups remain outstanding.

### Reviewed local multi-file AI edits (master prompt sections 29–34, 42)

Offline project files now prepares a provider-neutral edit request for up to three explicitly selected complete indexed source files, each up to 2 KiB. A temporary request identifier binds the latest reply to that selection; bounded JSON proposals accept only unique selected paths and complete changed text up to 8 KiB per replacement. Each old/new file must be explicitly marked reviewed before the changes are saved together through the existing atomic index edit and one-step rollback. Exact original text and current stored index are rechecked; stale proposals cannot overwrite changed source. The pending request survives chat navigation but not process death. No automatic send, external execution, test claim, original archive rewrite or upload occurs. Tests cover coordinated changes, stale sources, wrong request identity, unselected and duplicate paths, size limits and malformed replies. A full build/test/fix agent remains outstanding.

### Resident inference resource revalidation (master prompt sections 5–8, 15, 43)

The Android resident backend samples available RAM, thermal status, power-saving mode and processor count immediately before each generation, including reused weights and temporary recovery sessions. Low-memory/critical-heat requests stop before decode; ordinary thermal and battery changes adjust both native CPU decode and batch thread counts without reallocating the context, capped by the original load and chosen profile. A previously loaded Vulkan model is released and loaded in CPU-only mode when severe thermal status or battery saver disallows GPU, with a fresh memory check and no simultaneous second model. The updated backend description is published, and interruption during a resource transition discards a no-longer-loaded backend rather than treating it as reusable. Tests cover policy, failed transition cancellation and updated status; the host JNI smoke changes thread counts on real GGUF contexts and rejects an invalid count. This is between-request adaptation, not mid-decode throttling, OS scheduling priority or a physical-device battery benchmark.

### Unfinished local generation text checkpoint (master prompt sections 21, 39–43, 71)

The native bridge now supports an optional cumulative byte observer at token 8 and every 32 tokens thereafter, on the generation worker. Chat requests (including one-shot CPU recovery) store a bounded partial UTF-8 preview in a new SQLite v4 table tied to the latest unanswered local request. An incomplete trailing UTF-8 sequence is omitted. Every checkpoint must advance the token count and match the current request; failed preview writes stop further checkpoints without discarding the eventual complete answer. Startup or interruption makes the latest preview available for manual review/copy, never an authoritative chat message or an automatic provider request. Starting a retry/new message, completed response staging/recovery or a backup append clears the prior partial. Host JNI smoke asserts cumulative prefix and token-count evidence; unit tests cover UTF-8 and bounds, and the Android smoke includes v3 migration, reopen, stale rejection, retry and completion. Physical-device execution remains pending. No KV-cache serialization, exact token continuation, remote provider streaming or guarantee of retaining the latest unsaved tokens is provided.
