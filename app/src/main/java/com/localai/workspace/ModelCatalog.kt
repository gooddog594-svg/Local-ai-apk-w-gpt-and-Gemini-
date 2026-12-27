package com.localai.workspace

data class CatalogModel(val name: String, val repository: String, val description: String, val suggestedFilename: String) {
    val pageUrl: String get() = "https://huggingface.co/$repository"
}

object ModelCatalog {
    val entries = listOf(
        CatalogModel("Qwen2.5 0.5B Instruct", "Qwen/Qwen2.5-0.5B-Instruct-GGUF", "Small starter model; choose a Q4 GGUF.", "qwen2.5-0.5b-instruct-q4_k_m.gguf"),
        CatalogModel("Qwen2.5 1.5B Instruct", "Qwen/Qwen2.5-1.5B-Instruct-GGUF", "Larger model; check available RAM before loading.", "qwen2.5-1.5b-instruct-q4_k_m.gguf")
    )
}
