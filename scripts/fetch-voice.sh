#!/usr/bin/env bash
# Downloads what voice search needs and checks every file against its SHA-256:
#   - the sherpa-onnx Android library (app/libs, needed to build)
#   - the Moonshine base int8 model (~288 MB, kept outside the repo; pushed to the TV by push-voice-model.sh)
# Runs nothing on the TV.
set -euo pipefail
cd "$(dirname "$0")/.."

AAR=app/libs/sherpa-onnx-2.0.3.aar
AAR_SHA=4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50
MODEL_TAR_SHA=21870cecaa2e44e4e2bf63e02d1072bed183ccd10284871353bd9d24dad14e5e
MODELS="${MODELS:-$HOME/Library/Caches/tvhome-models}"
MODEL="$MODELS/sherpa-onnx-moonshine-base-en-int8"

check() { echo "$2  $1" | shasum -a 256 -c --quiet; }

mkdir -p app/libs
if [ ! -f "$AAR" ] || ! check "$AAR" "$AAR_SHA"; then
  curl -fL -o "$AAR" https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar
  check "$AAR" "$AAR_SHA"
fi
echo "ok  $AAR"

if [ ! -f "$MODEL/encode.int8.onnx" ]; then
  mkdir -p "$MODELS"
  tar="$MODELS/moonshine-base.tar.bz2"
  curl -fL -o "$tar" https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-moonshine-base-en-int8.tar.bz2
  check "$tar" "$MODEL_TAR_SHA"
  tar -xjf "$tar" -C "$MODELS"
  rm "$tar"
fi
(cd "$MODEL" && shasum -a 256 -c --quiet <<'SUMS'
ffa630d395c5ccf76f5d4954be5b882df76aaf6491519ec01fd82ea7a3819fb2  preprocess.onnx
7e38770f776f2e5583a53b052936005df2ba5c833d7e09c2a5fd796b94bf73e2  encode.int8.onnx
c01f4b35093bcac20d352d23a75a539e772964579f9d024a90e5e6f09cae9987  uncached_decode.int8.onnx
2db74e51cedf64a8b1be3c8192e0bb5e4923af0e90bd9e87f8e8771873f8ea03  cached_decode.int8.onnx
1165c2aeb9f72f457a83be2d459a09054f27490acd9b41bd43794dfd25e296ea  tokens.txt
SUMS
)
echo "ok  $MODEL"
