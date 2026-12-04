#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
SRC="$SCRIPT_DIR/MochyAudioHelper.swift"
mkdir -p "$SCRIPT_DIR/../../src/main/resources/macos"
OUT_DIR="$(cd "$SCRIPT_DIR/../../src/main/resources/macos" && pwd)"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

echo "Compiling MochyAudioHelper for x86_64 (Intel & AMD)..."
swiftc -O -target x86_64-apple-macosx12.0 "$SRC" -framework AVFoundation -framework MediaPlayer -framework AppKit -o "$TMP_DIR/helper_x64"

echo "Compiling MochyAudioHelper for arm64 (Apple Silicon)..."
swiftc -O -target arm64-apple-macosx12.0 "$SRC" -framework AVFoundation -framework MediaPlayer -framework AppKit -o "$TMP_DIR/helper_arm64"

echo "Creating universal binary (x86_64 + arm64)..."
lipo -create "$TMP_DIR/helper_x64" "$TMP_DIR/helper_arm64" -output "$OUT_DIR/mochy-audio-helper"
chmod +x "$OUT_DIR/mochy-audio-helper"

file "$OUT_DIR/mochy-audio-helper"
ls -lh "$OUT_DIR/mochy-audio-helper"
