package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class InstalledRouteTest {
    private val small = ModelCandidate("small", 100, 512, false)
    private val large = ModelCandidate("large", 200, 2048, false)
    private val models = listOf(small, large, ModelCandidate("split", 30, null, false))

    @Test fun keepsValidSelectionAndOffersFallbackForIneligibleModel() {
        assertEquals(large, RequestRouteAdvisor.localChoice(models, "large", ModelPreference.SMALL, true, false, null))
        assertEquals(small, RequestRouteAdvisor.localChoice(models, "split", ModelPreference.QUICK, true, false, null))
        assertEquals(large, RequestRouteAdvisor.localChoice(models, null, ModelPreference.CONTEXT, true, false, null))
    }

    @Test fun residentWeightsTakePriorityWithoutNewAllocation() {
        val loaded = large.copy(resident = true, estimatedContext = null)
        assertEquals(loaded, RequestRouteAdvisor.localChoice(listOf(small, loaded), "small", ModelPreference.SMALL, true, false, null))
    }

    @Test fun unavailableLocalExecutionNeverSuggestsSwitch() {
        assertNull(RequestRouteAdvisor.localChoice(models, null, ModelPreference.SMALL, false, false, null))
        assertNull(RequestRouteAdvisor.localChoice(models, null, ModelPreference.SMALL, true, true, null))
        assertNull(RequestRouteAdvisor.localChoice(models, null, ModelPreference.SMALL, true, false, "image/png"))
    }
}
