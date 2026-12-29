package com.localai.workspace

data class CatalogModel(val name: String, val repository: String, val description: String, val suggestedFilename: String, val sha256: String? = null) {
    val pageUrl: String get() = "https://huggingface.co/$repository"
}

object ModelCatalog {
    val entries = listOf(
        CatalogModel("Qwen3.5 0.8B (Q4_K_M)", "lmstudio-community/Qwen3.5-0.8B-GGUF", "Newer 528 MB text model; supported by the updated native engine.", "Qwen3.5-0.8B-Q4_K_M.gguf", "f5b14da98939b60bbe1019a964eba656407e1e0b64f1fe3003ff6d650e93bfec"),
        CatalogModel("Qwen2.5 0.5B Instruct", "Qwen/Qwen2.5-0.5B-Instruct-GGUF", "Small starter model; choose a Q4 GGUF.", "qwen2.5-0.5b-instruct-q4_k_m.gguf", "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db"),
        CatalogModel("Qwen2.5 1.5B Instruct", "Qwen/Qwen2.5-1.5B-Instruct-GGUF", "Larger 1.12 GB model; check available RAM before loading.", "qwen2.5-1.5b-instruct-q4_k_m.gguf", "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e")
    )
}
