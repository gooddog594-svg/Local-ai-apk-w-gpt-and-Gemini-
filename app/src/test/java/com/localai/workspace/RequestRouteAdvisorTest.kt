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
    @Test fun unknownAttachmentDoesNotOfferAnUnsupportedRoute() {
        assertNull(RequestRouteAdvisor.recommend(RequestRouteAdvisor.evaluate(false, true, true, "application/zip", configured), "Local"))
    }
}
