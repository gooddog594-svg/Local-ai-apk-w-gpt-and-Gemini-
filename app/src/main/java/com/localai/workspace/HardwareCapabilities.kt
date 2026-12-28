package com.localai.workspace

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

internal data class HardwareCapabilities(
    val arm64: Boolean,
    val cpuThreads: Int,
    val vulkanAdvertised: Boolean,
    val vulkanComputeCandidate: Boolean
) {
    // Hardware advertisement does not mean the bundled inference engine supports it.
    val activeBackend: String get() = "CPU"
    companion object {
        fun detect(context: Context): HardwareCapabilities {
            val pm = context.packageManager
            return HardwareCapabilities(
                Build.SUPPORTED_ABIS.contains("arm64-v8a"),
                Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
                pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION),
                pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL, 1)
            )
        }
    }
}
