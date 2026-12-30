#!/usr/bin/env bash
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl -fsSL --retry 3 --max-time 240 https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip -o "$tmp/model.zip"
echo "961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4  $tmp/model.zip" | sha256sum -c -
unzip -q "$tmp/model.zip" -d "$tmp"
mkdir -p hologram/main/assets
rm -rf hologram/main/assets/model
mv "$tmp/vosk-model-small-ru-0.22" hologram/main/assets/model
test -s hologram/main/assets/model/am/final.mdl
test -s hologram/main/assets/model/graph/HCLr.fst
printf 'VOSK_MODEL_READY checksum_verified=true\n'
