package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class AppReleaseCheckTest {
    private fun release(tag: String, vulkan: Boolean = false, checksum: Boolean = true): GitHubReleaseInfo {
        val asset = GitHubReleaseAsset(if (vulkan) "Local-AI-vulkan-experimental.apk" else "Local-AI-w-GPT-and-Gemini.apk", 100)
        return GitHubReleaseInfo(1, tag, tag, true, listOf(asset) + if (checksum) listOf(GitHubReleaseAsset("SHA256SUMS.txt", 20)) else emptyList())
    }

    @Test fun comparesVersionNumericallyAndKeepsSameChannel() {
        val releases = listOf(release("v0.5.9-preview"), release("v0.5.18-preview"),
            release("v0.5.20-vulkan-preview", vulkan = true), release("v0.5.99-preview", checksum = false))
        assertEquals("v0.5.18-preview", latestCompatibleRelease("0.5.17-preview", releases)?.tag)
        assertEquals("v0.5.20-vulkan-preview", latestCompatibleRelease("0.5.17-vulkan-preview", releases)?.tag)
        assertTrue(PreviewVersion.parse("v0.5.18-preview")!! > PreviewVersion.parse("v0.5.9-preview")!!)
    }

    @Test fun rejectsMalformedOrUnmatchedReleaseMetadata() {
        assertNull(PreviewVersion.parse("other"))
        assertNull(latestCompatibleRelease("0.5.17-preview", listOf(release("v0.5.20-preview", checksum = false))))
    }
}
