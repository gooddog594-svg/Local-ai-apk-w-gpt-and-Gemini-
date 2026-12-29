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


## 0.5.20 candidate — recovery, workspace portability and source checking

These estimates are a planning assessment, not coverage measurements. The candidate must pass CI before promotion. Physical Android testing and eligible live API testing have not been performed. Earlier milestone rows remain historical.

| Area previously below 50% | Candidate estimate | Working slice / remaining limit |
|---|---:|---|
| Hybrid RAM/storage | 55% | mmap, on-demand index/catalog release, mapping statistics; device paging benchmarks pending. |
| Android resource priority | 50% | Foreground model transfer and activity-owned review leases, explicit notification permission, thermal policy; not a detached background worker. |
| Large models | 50% | Real host smoke test for Qwen2.5 1.5B plus two smaller fixtures; larger device tests and format coverage pending. |
| Model routing | 55% | Capability-aware selection advice with manual overrides. |
| Inference recovery | 55% | Native partial-output checkpoint plus completed-response recovery; no exact KV/session resume. |
| Backups | 55% | Authenticated encrypted chat and repository staging/context export, conflict-safe restoration; not full incremental device backup. |
| One-click app creation | 48% | Custom generated source JSON, reviewed ZIP, bounded static checks and AI repair request; no arbitrary compilation or verified APK creation. |
| Universal plugins | 48% | Manual MCP and portable bounded declarative recipes; broader protocol adapters and third-party executable sandbox missing. |
| Plugin resources | 50% | Combined MCP catalog bounds, manual reclaim, recipe execution timeout; no OS-level arbitrary-code isolation. |
| Cross-provider MCP | 50% | Reviewed result bundles transferable into any configured provider's chat draft, not native function calling. |
| Reliability testing | 50% | Host native smoke and emulator migration/recovery tests; physical lifecycle and memory pressure tests outstanding. |
| Acceptance | 48% | Host inference and selected emulator tests; full physical install/model, live API and remote Git acceptance remains outstanding. |

The candidate adds source-only static checks for empty files, JSON object/array parsing and literal quoted HTML script/link paths. They are not a compiler, full parser, security scan, dependency resolver or proof of correctness. AI repair requests are manual and reviewed. Export does not execute any project code.

All-50% goal remains open for broader plugin execution/compatibility, automated app compilation and overall device acceptance. In addition, the original prompt's full scope includes production signing, broader libraries and cloud integrations, and much larger models; their full completion is not implied by a planning estimate. Windows remains deferred, and voice input is removed.
