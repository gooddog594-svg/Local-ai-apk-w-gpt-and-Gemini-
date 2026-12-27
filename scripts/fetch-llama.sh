#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
dest="$root/app/src/main/cpp/llama.cpp"
# llama.cpp b6000, immutable upstream commit. Update only with JNI API review.
revision=4762ad7316dcdec20016ab5985fb46a27902204d
if [[ -e "$dest" ]]; then
  [[ -d "$dest/.git" && "$(git -C "$dest" rev-parse HEAD)" == "$revision" ]] || {
    echo "Existing llama.cpp directory is not at the required revision: $revision" >&2
    exit 1
  }
  [[ -z "$(git -C "$dest" status --porcelain)" ]] || {
    echo "Existing llama.cpp checkout contains local changes" >&2
    exit 1
  }
  exit 0
fi
temp="$(mktemp -d "$root/app/src/main/cpp/.llama-fetch.XXXXXX")"
trap 'rm -rf "$temp"' EXIT
git -C "$temp" init -q
git -C "$temp" remote add origin https://github.com/ggml-org/llama.cpp.git
git -C "$temp" fetch --depth=1 origin "$revision"
git -C "$temp" checkout --detach FETCH_HEAD
[[ "$(git -C "$temp" rev-parse HEAD)" == "$revision" ]]
mv "$temp" "$dest"
