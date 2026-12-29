package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class ModelAdvisorTest {
    private val small = ModelCandidate("small", 100, 512, false)
    private val loaded = ModelCandidate("loaded", 200, null, true)
    private val long = ModelCandidate("long", 300, 2048, false)
    private val tooLarge = ModelCandidate("too-large", 20, null, false)
    private val candidates = listOf(small, loaded, long, tooLarge)

    @Test fun prefersResidentForQuickChat() {
        assertEquals("loaded", ModelAdvisor.recommend(candidates, ModelPreference.QUICK)?.candidate?.name)
    }

    @Test fun prefersEstimatedContextForLongContext() {
        assertEquals("long", ModelAdvisor.recommend(candidates, ModelPreference.CONTEXT)?.candidate?.name)
    }

    @Test fun excludesUnfitExceptExistingResidentAndChoosesSmallest() {
        assertEquals("small", ModelAdvisor.recommend(candidates, ModelPreference.SMALL)?.candidate?.name)
        assertNull(ModelAdvisor.recommend(listOf(tooLarge), ModelPreference.SMALL))
        assertNull(ModelAdvisor.recommend(listOf(loaded), ModelPreference.CONTEXT))
    }
}
