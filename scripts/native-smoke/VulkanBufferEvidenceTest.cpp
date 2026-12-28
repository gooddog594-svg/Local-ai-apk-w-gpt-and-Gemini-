#include "vulkan_buffer_evidence.h"
#include <cassert>
#include <cstdio>

int main() {
    assert(has_vulkan_weight_buffer("load_tensors:      Vulkan0 model buffer size =   176.25 MiB\n"));
    assert(has_vulkan_weight_buffer("load_tensors:      Vulkan12 model buffer size =     1.00 MiB\n"));
    assert(!has_vulkan_weight_buffer(nullptr));
    assert(!has_vulkan_weight_buffer("load_tensors: Vulkan_Host model buffer size = 123.00 MiB\n"));
    assert(!has_vulkan_weight_buffer("load_tensors: CPU model buffer size = 176.25 MiB\n"));
    assert(!has_vulkan_weight_buffer("load_tensors: Vulkan0 model buffer size = 0.00 MiB\n"));
    assert(!has_vulkan_weight_buffer("load_tensors: Vulkan0 model buffer size = -3 MiB\n"));
    assert(!has_vulkan_weight_buffer("load_tensors: Vulkan0 model buffer size = inf MiB\n"));
    assert(!has_vulkan_weight_buffer("load_tensors: Vulkan0 model buffer size = 10 KB\n"));
    assert(!has_vulkan_weight_buffer("load_tensors: offloaded 8/24 layers to GPU\n"));
    std::puts("PASS Vulkan device-buffer classification");
}
