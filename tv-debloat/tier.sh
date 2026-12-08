#!/usr/bin/env bash
# Prints the package names of one or more tiers from packages.tsv, one per line.
# Usage: ./tier.sh ads tcl      (tiers: ads, tcl, apps, home, voice-screensaver, play)
set -eu
DIR="$(cd "$(dirname "$0")" && pwd)"
for t in "$@"; do
  awk -F'\t' -v t="$t" 'NR>1 && $1==t {print $2}' "$DIR/packages.tsv"
done
