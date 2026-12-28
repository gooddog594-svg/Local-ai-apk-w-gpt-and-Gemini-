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
    assert(vulkan_weight_buffer_bytes("load_tensors: Vulkan2 model buffer size = 1.00 MiB\n") == 1048576);
    assert(vulkan_weight_buffer_bytes("load_tensors: Vulkan2 model buffer size = 0.50 MiB\n") == 524288);
    assert(vulkan_weight_buffer_bytes("load_tensors: Vulkan2 model buffer size = 176.25 MiB\n") == 184811520);
    assert(vulkan_weight_buffer_bytes("load_tensors: Vulkan2 model buffer size = 1048577 MiB\n") == 0);
    assert(vulkan_weight_buffer_bytes("load_tensors: Vulkan2 model buffer size = 10 MiB garbage\n") == 0);
    assert(vulkan_weight_buffer_bytes("load_tensors: Vulkan_Host model buffer size = 10 MiB\n") == 0);
    std::puts("PASS Vulkan device-buffer classification and rounded byte reporting");
}
