#pragma once
#include <cmath>
#include <cstdint>
#include <cstdio>

// The pinned llama.cpp b8185 logs model-buffer allocations by backend.
// Only a positive device buffer counts; a Vulkan_Host buffer is host RAM.
// Values are approximate (upstream prints MiB rounded to two decimals).
// This is weight allocation evidence, not proof of accelerated computation.
inline std::uint64_t vulkan_weight_buffer_bytes(const char *text) noexcept {
    if (!text) return 0;
    unsigned device = 0;
    double mib = 0;
    int consumed = 0;
    const int matched = std::sscanf(text,
        "%*[^:]: Vulkan%u model buffer size = %lf MiB%n", &device, &mib, &consumed);
    constexpr double max_mib = 1024.0 * 1024.0; // reject malformed values over 1 TiB
    if (matched != 2 || consumed <= 0 || !std::isfinite(mib) || mib <= 0.0 || mib > max_mib) return 0;
    const char *tail = text + consumed;
    while (*tail == ' ' || *tail == '\t' || *tail == '\r' || *tail == '\n') ++tail;
    if (*tail) return 0;
    return static_cast<std::uint64_t>(std::llround(mib * 1048576.0));
}

inline bool has_vulkan_weight_buffer(const char *text) noexcept {
    return vulkan_weight_buffer_bytes(text) > 0;
}
