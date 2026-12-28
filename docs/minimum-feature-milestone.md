# Minimum feature milestone

Target: every active feature reaches at least 50% functional coverage. This is a planning target, not a measured completion claim. Deferred Windows support, removed voice input and automatic model unloading are excluded.

## Acceptance gates

- Git and coding agent: repository-scoped task state, reviewed multi-file edits, durable drafts, verified commits and actionable CI feedback.
- Local/cloud: shared persistent conversations, bounded context transfer, explicit provider consent, model selection and recovery.
- Memory: measured device budgets, opt-in storage-backed experiments, safe allocation failures and manual unloading.
- Attachments: persistent metadata, bounded extraction, archive safety, retrieval and export.
- Plugins: validated manifests, scoped grants, revocation, reviewed MCP calls, provider-independent result handling and cancellation.
- Recovery: durable checkpoints, interruption detection, explicit resume and backup/restore tests.
- UI: accessible setup, clear progress, actionable errors and discoverable controls.
- Releases: successful existing CI gates, checksums and device smoke testing before stable claims.

For each active master-spec requirement, track implemented behavior, tests, remaining limitations and evidence. Do not count documentation or a placeholder alone as 50% functional implementation. Keep existing workflows intact and avoid automatic remote writes.
