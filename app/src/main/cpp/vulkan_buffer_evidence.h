#pragma once
#include <cmath>
#include <cstdio>

// The pinned llama.cpp b8185 logs model-buffer allocations by backend.
// Only a positive device buffer counts; a Vulkan_Host buffer is host RAM.
// This is weight allocation evidence, not proof of accelerated computation.
inline bool has_vulkan_weight_buffer(const char *text) noexcept {
    if (!text) return false;
    unsigned device = 0;
    double mib = 0;
    int consumed = 0;
    const int matched = std::sscanf(text,
        "%*[^:]: Vulkan%u model buffer size = %lf MiB%n", &device, &mib, &consumed);
    return matched == 2 && consumed > 0 && std::isfinite(mib) && mib > 0.0;
}
