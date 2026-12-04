#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
DESKTOP_DIR="$(cd "$SCRIPT_DIR/../.." && pwd)"
APP_PATH="$DESKTOP_DIR/build/compose/binaries/main/app/Mochy Music.app"
DMG_DIR="$DESKTOP_DIR/build/compose/binaries/main/dmg"
OUT_DMG="$DMG_DIR/Mochy Music-1.0.0.dmg"
VOL_NAME="Mochy Music"
ICON_ICNS="$DESKTOP_DIR/src/main/resources/icons/MochyMusic.icns"
FONTS_DIR="$DESKTOP_DIR/src/main/resources/fonts"

if [ ! -d "$APP_PATH" ]; then
    echo "Error: $APP_PATH not found. Run ./gradlew :desktop:createDistributable first."
    exit 1
fi

mkdir -p "$DMG_DIR"
TMP_DIR="$(mktemp -d)"
BG_PNG="$TMP_DIR/background.png"
RW_DMG="$TMP_DIR/rw.dmg"
MOUNT_DIR="/Volumes/$VOL_NAME"

cleanup() {
    if [ -d "$MOUNT_DIR" ]; then
        hdiutil detach "$MOUNT_DIR" -force >/dev/null 2>&1 || true
    fi
    rm -rf "$TMP_DIR"
}
trap cleanup EXIT

# Detach any previously mounted Mochy Music volume
if [ -d "$MOUNT_DIR" ]; then
    hdiutil detach "$MOUNT_DIR" -force >/dev/null 2>&1 || true
fi

# 1. Render Retina Mochy-branded background
swift "$SCRIPT_DIR/render_dmg_bg.swift" "$FONTS_DIR" "$BG_PNG"

# 2. Prepare staging folder
STAGE="$TMP_DIR/stage"
mkdir -p "$STAGE/.background"
cp -R "$APP_PATH" "$STAGE/Mochy Music.app"
ln -s /Applications "$STAGE/Applications"
cp "$BG_PNG" "$STAGE/.background/background.png"
if [ -f "$ICON_ICNS" ]; then
    cp "$ICON_ICNS" "$STAGE/.VolumeIcon.icns"
fi

# 3. Create writable DMG
hdiutil create -srcfolder "$STAGE" -volname "$VOL_NAME" -fs HFS+ -format UDRW -size 360m "$RW_DMG" >/dev/null

# 4. Mount and apply custom Finder layout & volume icon
hdiutil attach "$RW_DMG" -readwrite -noverify -noautoopen -mountpoint "$MOUNT_DIR" >/dev/null
sleep 1

# Enable custom volume icon bit & hide .background
if command -v SetFile >/dev/null 2>&1; then
    SetFile -a C "$MOUNT_DIR" || true
    SetFile -a V "$MOUNT_DIR/.background" || true
    SetFile -a V "$MOUNT_DIR/.VolumeIcon.icns" || true
fi
chflags hidden "$MOUNT_DIR/.background" "$MOUNT_DIR/.VolumeIcon.icns" 2>/dev/null || true

# Configure Finder window geometry, background image, and icon positions (660x420 pt)
osascript <<EOF
tell application "Finder"
    tell disk "$VOL_NAME"
        open
        set current view of container window to icon view
        set toolbar visible of container window to false
        set statusbar visible of container window to false
        set the bounds of container window to {200, 120, 860, 540}
        set viewOptions to the icon view options of container window
        set arrangement of viewOptions to not arranged
        set icon size of viewOptions to 112
        set text size of viewOptions to 13
        set background picture of viewOptions to file ".background:background.png"
        set position of item "Mochy Music.app" of container window to {185, 222}
        set position of item "Applications" of container window to {475, 222}
        try
            set position of item ".background" of container window to {900, 900}
        end try
        try
            set position of item ".fseventsd" of container window to {900, 960}
        end try
        try
            set position of item ".VolumeIcon.icns" of container window to {900, 1020}
        end try
        update without registering applications
        delay 2
        close
    end tell
end tell
EOF

sync
hdiutil detach "$MOUNT_DIR" -force >/dev/null
sleep 1

# 5. Convert to compressed read-only DMG
rm -f "$OUT_DMG"
hdiutil convert "$RW_DMG" -format UDZO -imagekey zlib-level=9 -o "$OUT_DMG" >/dev/null
ls -lh "$OUT_DMG"
echo "Branded Mochy Music DMG created successfully: $OUT_DMG"
