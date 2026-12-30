#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"
pin=a7a98e0fffed794396b3fbad4dcdbbc184963645
mkdir -p third_party
if [[ ! -d third_party/llama.cpp/.git ]]; then
  git clone --depth 1 --branch b6500 https://github.com/ggml-org/llama.cpp.git third_party/llama.cpp
fi
test "$(git -C third_party/llama.cpp rev-parse HEAD)" = "$pin"
mkdir -p hologram/main/assets/licenses
cp third_party/llama.cpp/LICENSE hologram/main/assets/licenses/llama.cpp-MIT.txt
curl -fsSL --retry 2 --max-time 60 'https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/raw/91cad51170dc346986eccefdc2dd33a9da36ead9/LICENSE' -o hologram/main/assets/licenses/Qwen-Apache-2.0.txt
grep -q 'Apache License' hologram/main/assets/licenses/Qwen-Apache-2.0.txt
