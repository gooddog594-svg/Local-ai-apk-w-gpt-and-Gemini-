package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class BeginnerGuidanceTest {
    @Test fun prioritizesOfflineAndAttachmentConstraints() {
        assertEquals(BeginnerAction.ROUTE, beginnerGuidance("Gemini", true, true, false, null, null, true).action)
        assertEquals(BeginnerAction.ROUTE, beginnerGuidance("Local", true, true, true, null, "image/png", true).action)
    }
    @Test fun localSetupAndPressureOnlyOfferAvailableActions() {
        assertEquals(BeginnerAction.MODELS, beginnerGuidance("Local", true, true, false, null, null, true).action)
        assertEquals(BeginnerAction.ROUTE, beginnerGuidance("Local", true, false, false, null, null, true).action)
        assertEquals(BeginnerGuidance("Heat limit", BeginnerAction.NONE),
            beginnerGuidance("Local", true, true, true, "Heat limit", null, true))
    }
    @Test fun onlineNeedsExplicitSettingsAndConfirmation() {
        assertEquals(BeginnerAction.SETTINGS, beginnerGuidance("Gemini", false, true, false, null, null, false).action)
        assertTrue(beginnerGuidance("Gemini", false, true, false, null, null, true).text.contains("confirmation"))
    }
}
