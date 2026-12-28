package com.localai.workspace

/** Metadata only: catalog entries never authorize or initiate downloads. */
data class ModelCatalogEntry(
    val repository: String,
    val revision: String,
    val filename: String,
    val sizeBytes: Long?,
    val sha256: String?
) {
    init {
        require(repository.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]*/[A-Za-z0-9_-][A-Za-z0-9_.-]*")))
        require(revision.matches(Regex("[a-fA-F0-9]{40}"))) { "An immutable commit revision is required" }
        require(filename.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]*\\.gguf", RegexOption.IGNORE_CASE)))
        require(sizeBytes == null || sizeBytes > 0)
        require(sha256 == null || sha256.matches(Regex("[a-fA-F0-9]{64}")))
    }

    val downloadUrl: String
        get() = "https://huggingface.co/$repository/resolve/$revision/$filename"

    val hasIntegrityMetadata: Boolean
        get() = sizeBytes != null && sha256 != null
}
