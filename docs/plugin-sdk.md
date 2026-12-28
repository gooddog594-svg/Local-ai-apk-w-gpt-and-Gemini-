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

All requested permissions must be explicitly granted before a plugin can be permitted. This is a metadata validation foundation, not an execution sandbox. Runtime execution, installation UI, MCP transport and persistent grants are not implemented by this schema.

Run the Android unit tests to validate the parser and permission checks.
