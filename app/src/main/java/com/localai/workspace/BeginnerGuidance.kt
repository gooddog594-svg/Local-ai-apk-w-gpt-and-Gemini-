package com.localai.workspace

internal enum class BeginnerAction(val label: String) {
    MODELS("Choose a model"), ROUTE("Choose a route"), SETTINGS("Open chat menu"), NONE("")
}

internal data class BeginnerGuidance(val text: String, val action: BeginnerAction)

internal fun beginnerGuidance(provider: String, offlineOnly: Boolean, nativeEnabled: Boolean,
    selectedModel: Boolean, localPause: String?, attachmentMime: String?, configured: Boolean): BeginnerGuidance {
    if (offlineOnly && provider != "Local") return BeginnerGuidance("Online requests are disabled. Choose an offline route.", BeginnerAction.ROUTE)
    if (!RequestRouteAdvisor.acceptsAttachment(provider, attachmentMime)) {
        return BeginnerGuidance("This provider cannot read the attached file. Choose a compatible route or remove the file.", BeginnerAction.ROUTE)
    }
    if (provider == "Local") {
        if (!nativeEnabled) return BeginnerGuidance("This build has no local engine. Check available routes.", BeginnerAction.ROUTE)
        if (localPause != null) return BeginnerGuidance(localPause, BeginnerAction.NONE)
        if (!selectedModel) return BeginnerGuidance("Choose or import a small GGUF model to start offline chat.", BeginnerAction.MODELS)
        return BeginnerGuidance("Ready for offline chat. The selected model will load when needed.", BeginnerAction.NONE)
    }
    if (!configured) return BeginnerGuidance("Configure your online model and eligible account in the chat menu.", BeginnerAction.SETTINGS)
    return BeginnerGuidance("Online chat needs confirmation before each send. Provider access and charges depend on your account.", BeginnerAction.NONE)
}
