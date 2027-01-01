package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class RequestRouteAdvisorTest {
    private val configured = setOf("Gemini", "OpenAI", "Compatible")
    @Test fun offlinePolicyCannotSuggestRemote() {
        val options = RequestRouteAdvisor.evaluate(true, false, false, null, configured)
        assertNull(RequestRouteAdvisor.recommend(options, "Gemini"))
        assertTrue(options.none { it.eligible })
    }
    @Test fun pdfUsesOnlySupportedConfiguredConnector() {
        val options = RequestRouteAdvisor.evaluate(false, true, true, "application/pdf", configured)
        assertEquals(listOf("Gemini"), options.filter { it.eligible }.map { it.provider })
        assertEquals("Gemini", RequestRouteAdvisor.recommend(options, "OpenAI")?.provider)
    }
    @Test fun offlineTextPrefersResidentModel() {
        val options = RequestRouteAdvisor.evaluate(false, true, true, null, configured)
        assertEquals("Local", RequestRouteAdvisor.recommend(options, "OpenAI")?.provider)
        assertTrue(options.first().reason.contains("resident"))
    }
    @Test fun sendValidationMatchesRouteAdvice() {
        for (mime in listOf(null, "image/png", "text/plain", "application/pdf", "application/zip")) {
            val options = RequestRouteAdvisor.evaluate(false, true, true, mime, configured)
            for (option in options) {
                assertEquals(option.eligible, RequestRouteAdvisor.acceptsAttachment(option.provider, mime))
            }
        }
        assertFalse(RequestRouteAdvisor.acceptsAttachment("Unknown", null))
    }
    @Test fun unknownAttachmentDoesNotOfferAnUnsupportedRoute() {
        assertNull(RequestRouteAdvisor.recommend(RequestRouteAdvisor.evaluate(false, true, true, "application/zip", configured), "Local"))
    }
    @Test fun prefersEligibleTaskTaggedModelWithoutChangingGeneralRouting() {
        val resident = ModelCandidate("general", 100, null, true)
        val coder = ModelCandidate("coder", 200, 512, false, setOf(ModelTask.CODING))
        val unable = ModelCandidate("large", 300, null, false, setOf(ModelTask.CODING))
        val models = listOf(resident, coder, unable)
        assertEquals(coder, RequestRouteAdvisor.localChoice(models, "general", ModelPreference.QUICK, true, false, null, ModelTask.CODING))
        assertEquals(resident, RequestRouteAdvisor.localChoice(models, "general", ModelPreference.QUICK, true, false, null, ModelTask.MATH))
        assertEquals(resident, RequestRouteAdvisor.localChoice(models, "general", ModelPreference.QUICK, true, false, null))
        assertNull(RequestRouteAdvisor.localChoice(models, "general", ModelPreference.QUICK, true, true, null, ModelTask.CODING))
        assertNull(RequestRouteAdvisor.localChoice(models, "general", ModelPreference.QUICK, true, false, "image/png", ModelTask.CODING))
    }

    @Test fun preferenceTagsIgnoreUnknownAndGeneralValues() {
        assertEquals(setOf(ModelTask.CODING, ModelTask.MATH), ModelTask.tags(setOf("CODING", "UNKNOWN", "GENERAL", "MATH", 1)))
    }
}
