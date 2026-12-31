package com.localai.workspace

internal data class PreviewVersion(val major: Int, val minor: Int, val patch: Int, val vulkan: Boolean) : Comparable<PreviewVersion> {
    override fun compareTo(other: PreviewVersion): Int = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
    companion object {
        fun parse(tag: String): PreviewVersion? {
            val match = Regex("v?(\\d{1,5})\\.(\\d{1,5})\\.(\\d{1,5})(-vulkan)?(?:-preview)?").matchEntire(tag) ?: return null
            return PreviewVersion(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt(), match.groupValues[4].isNotEmpty())
        }
    }
}

internal fun latestCompatibleRelease(current: String, releases: List<GitHubReleaseInfo>): GitHubReleaseInfo? {
    val installed = PreviewVersion.parse(current) ?: return null
    val expectedAsset = releaseApkName(installed)
    return releases.mapNotNull { release ->
        val version = PreviewVersion.parse(release.tag) ?: return@mapNotNull null
        if (version.vulkan != installed.vulkan || release.assets.count { it.name == expectedAsset } != 1 || release.assets.none { it.name == expectedAsset && it.bytes > 0 } ||
            release.assets.none { it.name == "SHA256SUMS.txt" && it.bytes > 0 }) null
        else version to release
    }.maxByOrNull { it.first }?.second
}

internal fun releaseApkName(version: PreviewVersion): String =
    if (version.vulkan) "Local-AI-vulkan-experimental.apk" else "Local-AI-w-GPT-and-Gemini.apk"

/** GNU sha256sum format. Require one exact filename, no path guesses or ambiguous duplicates. */
internal fun releaseChecksum(text: String, filename: String): String {
    require(text.toByteArray(Charsets.UTF_8).size <= 64 * 1024)
    require(filename in listOf("Local-AI-vulkan-experimental.apk", "Local-AI-w-GPT-and-Gemini.apk"))
    val entry = Regex("^([0-9a-fA-F]{64}) [ *](.+)$")
    val hashes = text.lineSequence().mapNotNull { line ->
        val match = entry.matchEntire(line.trimEnd('\r')) ?: return@mapNotNull null
        if (match.groupValues[2] != filename) null else FileIntegrity.expected(match.groupValues[1])
    }.toList()
    require(hashes.size == 1) { "Expected exactly one checksum for $filename" }
    return hashes.single()
}

internal fun releaseChecksum(input: java.io.InputStream, filename: String): String {
    val bytes = ByteArray(64 * 1024 + 1)
    var size = 0
    while (size < bytes.size) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Checksum read cancelled")
        val n = input.read(bytes, size, bytes.size - size)
        if (n < 0) break
        require(n > 0)
        size += n
    }
    require(size < bytes.size) { "Checksum file exceeds 64 KiB" }
    return releaseChecksum(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes, 0, size)).toString(), filename)
}
