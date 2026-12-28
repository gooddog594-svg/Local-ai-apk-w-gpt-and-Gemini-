#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
dest="$root/app/src/main/cpp/vulkan-headers"
# KhronosGroup/Vulkan-Headers v1.4.328, pinned for reproducible NDK cross-builds.
revision=9a0f3099c8a9607a7c0f3127d8abfdc19a93e8c5
if [[ -e "$dest" ]]; then
  [[ -d "$dest/.git" && "$(git -C "$dest" rev-parse HEAD)" == "$revision" && -z "$(git -C "$dest" status --porcelain)" ]] || {
    echo "Existing Vulkan-Headers directory must be clean and at $revision" >&2
    exit 1
  }
  exit 0
fi
temp="$(mktemp -d "$root/app/src/main/cpp/.vulkan-headers-fetch.XXXXXX")"
trap 'rm -rf "$temp"' EXIT
git -C "$temp" init -q
git -C "$temp" remote add origin https://github.com/KhronosGroup/Vulkan-Headers.git
git -C "$temp" fetch --depth=1 origin "$revision"
git -C "$temp" checkout --detach FETCH_HEAD
[[ "$(git -C "$temp" rev-parse HEAD)" == "$revision" ]]
test -f "$temp/include/vulkan/vulkan.hpp"
mv "$temp" "$dest"
