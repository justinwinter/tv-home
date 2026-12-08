#!/usr/bin/env bash
# Copies the Moonshine model to the TV, into the launcher's own folder
# (/sdcard/Android/data/dev.jw.tvhome/files). Open the voice screen once first so the app owns files/.
# Run by hand, with the TV's adb address:
#   TV=<TV_IP>:5555 scripts/push-voice-model.sh
# Undo: adb -s "$TV" shell rm -r /sdcard/Android/data/dev.jw.tvhome/files/models
set -euo pipefail
cd "$(dirname "$0")/.."
: "${TV:?set TV=<TV_IP>:5555}"
MODEL="${MODELS:-$HOME/Library/Caches/tvhome-models}/sherpa-onnx-moonshine-base-en-int8"
DEST=/sdcard/Android/data/dev.jw.tvhome/files
adb -s "$TV" shell mkdir -p "$DEST/models/moonshine-base-en-int8"
for f in preprocess.onnx encode.int8.onnx uncached_decode.int8.onnx cached_decode.int8.onnx tokens.txt; do
  adb -s "$TV" push "$MODEL/$f" "$DEST/models/moonshine-base-en-int8/$f"
done
# adb creates these as shell:ext_data_rw 770, which the app's own uid can't open; open them up to read.
adb -s "$TV" shell "chmod 775 $DEST/models $DEST/models/moonshine-base-en-int8; chmod 664 $DEST/models/moonshine-base-en-int8/*"
adb -s "$TV" shell ls -l "$DEST/models/moonshine-base-en-int8" "$DEST"
