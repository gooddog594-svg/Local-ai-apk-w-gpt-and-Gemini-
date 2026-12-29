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
