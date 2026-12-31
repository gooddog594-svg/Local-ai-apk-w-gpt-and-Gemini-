package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class ReleaseChecksumTest {
    private val cpu = "Local-AI-w-GPT-and-Gemini.apk"
    private val gpu = "Local-AI-vulkan-experimental.apk"
    private val first = "a".repeat(64)
    private val second = "B".repeat(64)

    @Test fun selectsOnlyExactChannelFilename() {
        val text = "$first  $cpu\r\n$second *$gpu\r\n"
        assertEquals(first, releaseChecksum(text.byteInputStream(), cpu))
        assertEquals(second.lowercase(), releaseChecksum(text, gpu))
        assertEquals(cpu, releaseApkName(PreviewVersion.parse("0.5.19-preview")!!))
        assertEquals(gpu, releaseApkName(PreviewVersion.parse("0.5.19-vulkan-preview")!!))
    }

    @Test fun rejectsWrongPathAmbiguousOrMissingChecksum() {
        for (text in listOf("$first  $gpu", "$first  subdir/$cpu", "$first  $cpu\n$second  $cpu",
            "$first  $cpu\n$first  $cpu", "${first.dropLast(1)}  $cpu")) {
            assertThrows(IllegalArgumentException::class.java) { releaseChecksum(text, cpu) }
        }
    }

    @Test fun refusesOversizedOrInvalidUtf8File() {
        assertThrows(IllegalArgumentException::class.java) {
            releaseChecksum(ByteArray(65537).inputStream(), cpu)
        }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            releaseChecksum(byteArrayOf(0xc0.toByte()).inputStream(), cpu)
        }
    }

    @Test fun duplicateApkNamesDoNotQualifyForUpdate() {
        val file = GitHubReleaseAsset(cpu, 42)
        val release = GitHubReleaseInfo(1, "v0.5.20-preview", "Test", true,
            listOf(file, file, GitHubReleaseAsset("SHA256SUMS.txt", 1)))
        assertNull(latestCompatibleRelease("0.5.19-preview", listOf(release)))
    }
}
