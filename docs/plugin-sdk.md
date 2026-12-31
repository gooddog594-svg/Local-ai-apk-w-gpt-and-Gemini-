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

## MCP preview (0.5.18)

Open Menu → Plugin Hub, enter a trusted HTTPS MCP endpoint, and choose Discover server. The preview uses the 2025-03-26 Streamable HTTP protocol, supports JSON and SSE response bodies (LF, CRLF and CR), closes server-assigned sessions on a best-effort basis, and accepts an optional in-memory bearer token. Tokens are not saved. Catalogs support bounded pagination for tools, resources, resource templates and prompts.

### Try a tool
1. Select a tool and preview the AI instructions; add them to a chat draft if desired. The local metadata matcher can recommend up to four explicitly declared read-only/non-destructive/closed-world tools and display matched terms. Recommendations are not permissions.
2. Paste a standalone proposal with `name` and `arguments`, or explicitly import the latest AI reply into the proposal field. Review the exact request, schema, endpoint and server hints. If the endpoint was saved, the last selected unique tool names may be restored after rediscovery; no approval or access token is persisted.
3. For explicitly read-only, non-destructive, closed-world tools, confirm trust and run once. A fresh catalog check must match the review. Server hints are unverified claims, so use a trusted server and never supply unnecessary sensitive data.
4. Review the bounded text result and optionally add it to the existing chat draft. Explicitly save a preview to the private journal (20 results, 4,000 characters each), or remove it later. The journal contains result text that may be sensitive; no credential or endpoint fields are included. There is no automatic submission or automatic retry.

### Browse context
Select a listed resource or prompt. For prompts, enter declared string arguments as JSON. Review the complete request and explicitly approve retrieval, which rechecks the selected metadata against the current catalog. Text results are previews; binary content, extra resource URIs and over-limit text are omitted. Resource templates can be browsed but are not expanded.

### Built-in offline tools

The Plugin Hub exposes deterministic text statistics, bounded JSON formatting and a small arithmetic parser. These receive text inputs only, do not execute arbitrary code or open files/network connections, and return visible results that can be explicitly saved or transferred to the chat draft. Offline-only request mode blocks remote MCP calls while these built-in tools remain available. The built-in registry is not a third-party executable plugin SDK.

### Remaining limitations
- No unattended tool execution, write-capable tool calls, stdio subprocesses, OAuth flows, or automatic resource subscriptions.
- No full JSON Schema validation, structured/image results, or provider-native tool call/result messages.
- Only the pinned 2025-03-26 HTTP protocol is supported; newer and legacy transports require separate compatibility work.
- Remote server interoperability and physical Android behavior still require real-device testing. The fake-server unit tests check request order, pagination, review invalidation and result limits.

### Build recipes in Plugin Hub

Open Built-in offline tools, enable Declarative recipe and choose Build recipe visually. Add up to five operations. Move a step up or remove it before applying the new recipe to the JSON editor. Applying updates the draft only. Save recipe persists it locally and the run button executes it on your input.

For a readable table preview, use CSV_ROWS followed by JSON_FORMAT. CSV_ROWS reads comma-separated text, supports double-quoted cells including embedded newlines, keeps all values as strings and returns JSON arrays of rows. Limits are 256 rows and 64 columns. MARKDOWN_OUTLINE extracts hash-prefixed headings outside backtick and tilde fences. ACTIONS_LOG counts annotation lines in pasted logs and PATCH_STATS counts changed lines in Git patch hunks. These tools run offline within the existing input and output limits.

### Built-in tool categories

The offline picker groups operations by text and documents, data and calculation, development, integrity, and network/URLs. Network and URL inspection operates on pasted text without requests. JSON_STRUCTURE counts nested object, array and value types. PATH_INVENTORY counts duplicate relative paths, depth and file extensions from pasted path lists. Both return bounded summaries and can be used in recipes.

### Install a declarative offline recipe plugin

A version-1 manifest may contain an optional offlineRecipe object using recipe schema version 1. It must request no permissions and may contain only the known manifest fields. Example:

```json
{
  "schemaVersion": 1,
  "id": "local.clean-text",
  "displayName": "Clean text",
  "version": "1.0.0",
  "description": "Remove duplicate lines and count the result.",
  "permissions": [],
  "offlineRecipe": {
    "schemaVersion": 1,
    "name": "Clean and count",
    "steps": ["UNIQUE_LINES", "TEXT_STATS"]
  }
}
```

In Plugin Hub import or paste the manifest, validate and save it. The package remains in private plugin storage. Open Built-in offline tools, turn on Declarative recipe, then select Load saved recipe plugin. Review steps before loading the draft, then provide input and run it explicitly. Replacing or removing a saved package changes the package library only. A recipe already copied into the editor is independent. No shell, executable downloads, permissions, network requests or arbitrary third-party code are supported by this package format.

## Portable MCP server configuration

A version 1 manifest can include a fixed server address instead of an offline recipe:

```json
{
  "schemaVersion": 1,
  "id": "example.mcp",
  "displayName": "Example MCP",
  "version": "1.0.0",
  "permissions": ["NETWORK"],
  "mcpEndpoint": "https://example.invalid/mcp"
}
```

Use a trusted HTTPS server address with no credentials, query or fragment. Import and save it in Plugin Hub, then select **Use address in MCP discovery**. This fills the address and clears the previous token and results; it does not connect. Discover explicitly, review the catalog and approve any supported read-only operation separately. This format stores configuration only and cannot contain credentials, scripts, extra permissions or executable code.

## Fixed HTTPS REST JSON adapter

```json
{
  "schemaVersion": 1,
  "id": "example.rest",
  "displayName": "Example JSON resource",
  "version": "1.0.0",
  "permissions": ["NETWORK"],
  "restEndpoint": "https://example.invalid/data"
}
```

Import and save the manifest, then select **Review REST request** in the saved plugin entry. Approve one GET only if the fixed destination is trusted and known to be read-only. Responses must be JSON objects or arrays, with bounded previews. No credentials, custom headers, query strings, dynamic URLs, redirects or other methods are supported. Saving, rollback and viewing a result never trigger a connection. This is a limited REST adapter, not automatic OpenAPI execution.
