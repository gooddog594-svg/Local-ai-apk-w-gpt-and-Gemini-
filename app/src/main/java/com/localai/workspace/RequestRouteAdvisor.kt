package com.localai.workspace

internal data class RouteCandidate(val provider: String, val eligible: Boolean, val reason: String)
internal object RequestRouteAdvisor {
    /** Use one capability matrix for advice and send validation. Unknown connectors fail closed. */
    fun acceptsAttachment(provider: String, mimeType: String?): Boolean = when (provider) {
        "Local", "Compatible" -> mimeType == null
        "Gemini" -> mimeType == null || mimeType in setOf("image/jpeg", "image/png", "image/webp", "application/pdf", "text/plain")
        "OpenAI" -> mimeType == null || mimeType in setOf("image/jpeg", "image/png", "image/webp", "text/plain")
        else -> false
    }
    fun evaluate(offlineOnly: Boolean, localReady: Boolean, localResident: Boolean, mimeType: String?,
                 configured: Set<String>): List<RouteCandidate> {
        val attachment = mimeType != null
        val local = RouteCandidate("Local", localReady && acceptsAttachment("Local", mimeType),
            when {
                attachment -> "Local chat is text-only. Use on-device OCR or a reviewed text excerpt instead."
                !localReady -> "Select a compatible model and ensure sufficient RAM."
                localResident -> "Selected model is already resident; no network or reload."
                else -> "Offline text generation; selected model will load first."
            })
        val online = listOf("Gemini", "OpenAI", "Compatible").map { name ->
            val accepts = acceptsAttachment(name, mimeType)
            val ready = name in configured
            RouteCandidate(name, !offlineOnly && accepts && ready,
                when {
                    offlineOnly -> "Blocked by offline-only mode."
                    !accepts -> "This connector does not support the selected attachment type."
                    !ready -> "Connector model is not configured."
                    else -> "Configured connector; remote request requires your confirmation and server permission."
                })
        }
        return listOf(local) + online
    }

    /** Keep an eligible selection. Otherwise offer an explicit local switch without unloading weights. */
    fun localChoice(models: List<ModelCandidate>, selected: String?, preference: ModelPreference,
                    native: Boolean, paused: Boolean, mime: String?, task: ModelTask = ModelTask.GENERAL): ModelCandidate? {
        if (!native || paused || !acceptsAttachment("Local", mime)) return null
        val eligible = models.filter { it.bytes > 0 && (it.resident || (it.estimatedContext ?: 0) >= 256) }
        // A task tag is a user annotation, not a proven benchmark or backend capability.
        val tagged = eligible.filter { task != ModelTask.GENERAL && task in it.tasks }
        val pool = if (tagged.isNotEmpty()) tagged else eligible
        val resident = pool.firstOrNull { it.resident }
        if (resident != null) return resident
        val usable = pool.filter { (it.estimatedContext ?: 0) >= 256 }
        return usable.firstOrNull { it.name == selected }
            ?: ModelAdvisor.recommend(usable, preference)?.candidate
    }

    /** Suggest offline when available; otherwise preserve explicit current eligible provider. */
    fun recommend(candidates: List<RouteCandidate>, current: String): RouteCandidate? =
        candidates.firstOrNull { it.provider == "Local" && it.eligible }
            ?: candidates.firstOrNull { it.provider == current && it.eligible }
            ?: candidates.firstOrNull { it.eligible }
}
