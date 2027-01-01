package com.localai.workspace

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ResidentModelSessionTest {
    private class FakeBackend : ResidentBackend {
        var loads = 0
        var closes = 0
        var calls = 0
        var fail = false
        var cancel = false
        var failLoad = false
        override var readyForReuse = true
        override var backendDescription: String? = "CPU"
        override fun load(file: File) {
            loads++
            check(!failLoad) { "load failed" }
        }
        override fun generate(history: List<InferenceMessage>): String {
            calls++
            if (cancel) throw InterruptedException("Generation cancelled")
            check(!fail) { "decode failed" }
            return "ok"
        }
        override fun close() { closes++ }
    }
    private val history = listOf(InferenceMessage(InferenceMessage.Role.USER, "hello"))
    private val first = File("first.gguf")
    private val second = File("second.gguf")

    @Test fun reusesLoadedModelAndClosesWhenSwitching() {
        val backends = mutableListOf<FakeBackend>()
        val session = ResidentModelSession { FakeBackend().also { backends.add(it) } }
        session.use {
            assertEquals("ok", it.generate(first, history))
            assertEquals("ok", it.generate(first, history))
            assertEquals(1, backends.size)
            assertEquals(1, backends[0].loads)
            assertEquals(2, backends[0].calls)
            assertEquals(first.absolutePath, it.loadedPath)
            it.unloadIf(second.absolutePath)
            assertEquals(0, backends[0].closes)
            it.generate(second, history)
            assertEquals(2, backends.size)
            assertEquals(1, backends[0].closes)
            assertEquals(second.absolutePath, it.loadedPath)
            it.unloadIf(second.absolutePath)
            assertNull(it.loadedPath)
            assertEquals(1, backends[1].closes)
        }
        assertEquals(1, backends[1].closes)
    }

    @Test fun preloadWarmsModelWithoutGeneratingAndNextRequestReusesIt() {
        val engines = mutableListOf<FakeBackend>()
        ResidentModelSession { FakeBackend().also { engines.add(it) } }.use { session ->
            assertNotNull(session.preload(first))
            assertEquals(first.absolutePath, session.loadedPath)
            assertEquals(0, engines.single().calls)
            assertNull(session.preload(first))
            assertEquals("ok", session.generate(first, history))
            assertNull(session.lastLoadMillis)
            assertEquals(1, engines.single().loads)
            assertEquals(1, engines.single().calls)
            assertNotNull(session.preload(second))
            assertEquals(2, engines.size)
            assertEquals(1, engines.first().closes)
            assertEquals(0, engines.last().calls)
        }
    }

    @Test fun failedPreloadClosesCandidateAndAllowsRetry() {
        val engines = mutableListOf<FakeBackend>()
        ResidentModelSession {
            FakeBackend().also {
                it.failLoad = engines.isEmpty()
                engines.add(it)
            }
        }.use { session ->
            assertThrows(IllegalStateException::class.java) { session.preload(first) }
            assertNull(session.loadedPath)
            assertNull(session.lastLoadMillis)
            assertEquals(1, engines.single().closes)
            assertNotNull(session.preload(first))
            assertEquals("ok", session.generate(first, history))
            assertEquals(2, engines.size)
        }
    }

    @Test fun cleanCancellationKeepsResidentModelForNextRequest() {
        val engines = mutableListOf<FakeBackend>()
        ResidentModelSession { FakeBackend().also { engines.add(it) } }.use { session ->
            session.generate(first, history)
            engines.single().cancel = true
            assertThrows(InterruptedException::class.java) { session.generate(first, history) }
            assertEquals(first.absolutePath, session.loadedPath)
            assertEquals(0, engines.single().closes)
            assertNull(session.lastStats)
            engines.single().cancel = false
            assertEquals("ok", session.generate(first, history))
            assertEquals(1, engines.single().loads)
            assertEquals(3, engines.single().calls)
        }
    }

    @Test fun cancelledResourceReloadDiscardsDeadBackend() {
        val engines = mutableListOf<FakeBackend>()
        ResidentModelSession { FakeBackend().also { engines.add(it) } }.use { session ->
            session.preload(first)
            engines.single().cancel = true
            engines.single().readyForReuse = false
            assertThrows(InterruptedException::class.java) { session.generate(first, history) }
            assertNull(session.loadedPath)
            assertEquals(1, engines.single().closes)
            assertEquals("ok", session.generate(first, history))
            assertEquals(2, engines.size)
        }
    }

    @Test fun refreshesBackendDescriptionAfterResourceTransition() {
        val engine = FakeBackend()
        ResidentModelSession { engine }.use { session ->
            session.preload(first)
            engine.backendDescription = "CPU (GPU released)"
            session.generate(first, history)
            assertEquals("CPU (GPU released)", session.backendDescription)
        }
    }

    @Test fun failureDiscardsContextAndNextRequestReloads() {
        val engines = mutableListOf<FakeBackend>()
        ResidentModelSession { FakeBackend().also { engines.add(it) } }.use { session ->
            session.generate(first, history)
            engines[0].fail = true
            try { session.generate(first, history); fail("Expected failed generation") }
            catch (_: IllegalStateException) {}
            assertNull(session.loadedPath)
            assertEquals(1, engines[0].closes)
            assertEquals("ok", session.generate(first, history))
            assertEquals(2, engines.size)
        }
    }

    @Test fun unloadAndCloseReleaseExactlyOnce() {
        val engine = FakeBackend()
        val session = ResidentModelSession { engine }
        session.generate(first, history)
        session.unload()
        session.close()
        assertEquals(1, engine.closes)
        assertNull(session.loadedPath)
        try { session.generate(first, history); fail("Expected closed session") }
        catch (_: IllegalStateException) {}
    }

    @Test fun backendStatusFollowsResidentLifetime() {
        val engines = mutableListOf<FakeBackend>()
        ResidentModelSession {
            FakeBackend().also {
                it.backendDescription = if (engines.isEmpty()) "Vulkan offload requested (8 layers)" else "CPU (GPU load rejected)"
                engines.add(it)
            }
        }.use { session ->
            assertNull(session.backendDescription)
            session.preload(first)
            assertEquals("Vulkan offload requested (8 layers)", session.backendDescription)
            engines.single().cancel = true
            assertThrows(InterruptedException::class.java) { session.generate(first, history) }
            assertEquals("Vulkan offload requested (8 layers)", session.backendDescription)
            session.preload(second)
            assertEquals("CPU (GPU load rejected)", session.backendDescription)
            session.unload()
            assertNull(session.backendDescription)
        }
    }

    @Test fun displayNameHidesStorageUuidOnly() {
        assertEquals("qwen2.5-0.5b-instruct-q4_k_m",
            displayModelName("qwen2.5-0.5b-instruct-q4_k_m-0d9b4028-faab-4355-a410-ff70ecf6b8bc.gguf"))
        assertEquals("custom-model-v2", displayModelName("custom-model-v2.gguf"))
    }

    @Test fun oneShotRetryReleasesBothModelsAndPreservesNormalFactory() {
        val normal = FakeBackend()
        val temporary = FakeBackend()
        ResidentModelSession { normal }.use { session ->
            session.preload(first)
            assertEquals("ok", session.retryOnce(first, history) {
                assertEquals(1, normal.closes)
                temporary
            })
            assertEquals(1, temporary.closes)
            assertNull(session.loadedPath)
            session.generate(first, history)
            assertEquals(2, normal.loads)
        }
    }

    @Test fun recoveryDiscardsTemporaryContextOnFailureOrCancellation() {
        for (mode in 0..2) {
            val temp = FakeBackend().apply { failLoad = mode == 0; fail = mode == 1; cancel = mode == 2 }
            ResidentModelSession { FakeBackend() }.use { session ->
                val error = assertThrows(Exception::class.java) { session.retryOnce(first, history) { temp } }
                assertTrue(if (mode == 2) error is InterruptedException else error is IllegalStateException)
                assertEquals(1, temp.closes)
                assertNull(session.loadedPath)
            }
        }
    }

    @Test fun invalidRetryKeepsResidentModel() {
        ResidentModelSession { FakeBackend() }.use { session ->
            session.preload(first)
            assertThrows(IllegalArgumentException::class.java) { session.retryOnce(first, history + history) { FakeBackend() } }
            assertEquals(first.absolutePath, session.loadedPath)
        }
    }
}
