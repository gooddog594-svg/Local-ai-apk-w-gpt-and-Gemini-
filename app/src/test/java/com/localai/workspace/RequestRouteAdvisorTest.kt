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
}
