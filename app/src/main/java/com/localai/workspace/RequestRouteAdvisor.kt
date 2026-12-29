package com.localai.workspace

internal data class RouteCandidate(val provider: String, val eligible: Boolean, val reason: String)
internal object RequestRouteAdvisor {
    fun evaluate(offlineOnly: Boolean, localReady: Boolean, localResident: Boolean, mimeType: String?,
                 configured: Set<String>): List<RouteCandidate> {
        val attachment = mimeType != null
        val local = RouteCandidate("Local", localReady && !attachment,
            when {
                attachment -> "Local chat is text-only. Use on-device OCR or a reviewed text excerpt instead."
                !localReady -> "Select a compatible model and ensure sufficient RAM."
                localResident -> "Selected model is already resident; no network or reload."
                else -> "Offline text generation; selected model will load first."
            })
        val online = listOf("Gemini", "OpenAI", "Compatible").map { name ->
            val accepts = when (name) {
                "Gemini" -> mimeType == null || mimeType in setOf("image/jpeg", "image/png", "image/webp", "application/pdf", "text/plain")
                "OpenAI" -> mimeType == null || mimeType in setOf("image/jpeg", "image/png", "image/webp", "text/plain")
                else -> !attachment
            }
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

    /** Suggest offline when available; otherwise preserve explicit current eligible provider. */
    fun recommend(candidates: List<RouteCandidate>, current: String): RouteCandidate? =
        candidates.firstOrNull { it.provider == "Local" && it.eligible }
            ?: candidates.firstOrNull { it.provider == current && it.eligible }
            ?: candidates.firstOrNull { it.eligible }
}
