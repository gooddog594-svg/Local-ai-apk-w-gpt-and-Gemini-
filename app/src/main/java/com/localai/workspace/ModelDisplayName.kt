package com.localai.workspace

// Remove the UUID added by ModelLibrary, not meaningful model/quantization details.
private val importId = Regex("-[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
internal fun displayModelName(filename: String): String =
    filename.removeSuffix(".gguf").replace(importId, "").ifBlank { "Model" }
