package com.localai.workspace
import java.net.URL
import org.junit.Test
import org.junit.Assert.fail

class ModelDownloadUrlTest {
    @Test fun allowsPublisherAndCdn() {
        listOf("https://huggingface.co/model", "https://cdn-lfs.huggingface.co/model", "https://cas-bridge.xethub.hf.co/model").forEach { validateModelDownloadUrl(URL(it)) }
    }
    @Test fun rejectsUnsafeUrls() {
        listOf("http://huggingface.co/model", "https://huggingface.co.example.org/model", "https://example.org/model", "https://user@huggingface.co/model", "https://huggingface.co:8443/model").forEach {
            try { validateModelDownloadUrl(URL(it)); fail("Accepted unsafe URL: $it") } catch (_: IllegalArgumentException) {}
        }
    }
}
