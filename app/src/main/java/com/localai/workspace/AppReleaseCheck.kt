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
    val expectedAsset = if (installed.vulkan) "Local-AI-vulkan-experimental.apk" else "Local-AI-w-GPT-and-Gemini.apk"
    return releases.mapNotNull { release ->
        val version = PreviewVersion.parse(release.tag) ?: return@mapNotNull null
        if (version.vulkan != installed.vulkan || release.assets.none { it.name == expectedAsset && it.bytes > 0 } ||
            release.assets.none { it.name == "SHA256SUMS.txt" && it.bytes > 0 }) null
        else version to release
    }.maxByOrNull { it.first }?.second
}
