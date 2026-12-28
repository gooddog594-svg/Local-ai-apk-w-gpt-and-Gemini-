# Plugin SDK — manifest preview

Schema version 1 describes plugin metadata only. Importing a manifest does not install executable code, enable a plugin, or grant permissions.

```json
{
  "schemaVersion": 1,
  "id": "example.reader",
  "displayName": "Example Reader",
  "version": "1.0.0",
  "description": "Example attachment reader",
  "permissions": ["READ_ATTACHMENTS"]
}
```

Supported permission identifiers: NETWORK, READ_ATTACHMENTS, READ_REPOSITORY, WRITE_REPOSITORY. Unknown and duplicate permissions are rejected. Manifest limit: 16 KiB. IDs must be ASCII letters, digits, dots, underscores or hyphens, beginning with a letter or digit. Versions use three numeric components with an optional prerelease suffix.

All requested permissions must be explicitly granted before a plugin can be permitted. This is a metadata validation foundation, not an execution sandbox. Runtime execution and persistent grants are not implemented by this schema. The separate MCP client below does not install plugins or grant manifest permissions.

Run the Android unit tests to validate the parser and permission checks.

## MCP preview (0.5.16)

Open Options → Plugin Hub, enter a trusted HTTPS MCP endpoint, and choose Discover server. The preview uses the 2025-03-26 Streamable HTTP protocol, supports JSON and SSE response bodies (LF, CRLF and CR), closes server-assigned sessions on a best-effort basis, and accepts an optional in-memory bearer token. Tokens are not saved. Catalogs support bounded pagination for tools, resources, resource templates and prompts.

### Try a tool
1. Select a tool and preview the AI instructions; add them to a chat draft if desired.
2. Paste a standalone proposal with `name` and `arguments`, then review the exact request, schema, endpoint and server hints.
3. For explicitly read-only, non-destructive, closed-world tools, confirm trust and run once. A fresh catalog check must match the review. Server hints are unverified claims, so use a trusted server and never supply unnecessary sensitive data.
4. Review the bounded text result and optionally add it to the existing chat draft. There is no automatic submission or automatic retry.

### Browse context
Select a listed resource or prompt. For prompts, enter declared string arguments as JSON. Review the complete request and explicitly approve retrieval, which rechecks the selected metadata against the current catalog. Text results are previews; binary content, extra resource URIs and over-limit text are omitted. Resource templates can be browsed but are not expanded.

### Remaining limitations
- No unattended tool execution, write-capable tool calls, stdio subprocesses, OAuth flows, or automatic resource subscriptions.
- No full JSON Schema validation, structured/image results, or provider-native tool call/result messages.
- Only the pinned 2025-03-26 HTTP protocol is supported; newer and legacy transports require separate compatibility work.
- Remote server interoperability and physical Android behavior still require real-device testing. The fake-server unit tests check request order, pagination, review invalidation and result limits.
