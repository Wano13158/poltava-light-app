#!/usr/bin/env bash
set -e

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

echo "=== [1/5] Extracting version info ==="
VERSION_NAME=$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts || echo "1.0")
VERSION_CODE=$(grep -oP 'versionCode = \K[0-9]+' app/build.gradle.kts || echo "1")
DATE_STR=$(date +"%Y-%m-%d")

APK_FILENAME="PoltavaLight_v${VERSION_NAME}_build${VERSION_CODE}_${DATE_STR}.apk"
echo "Target version: $VERSION_NAME (code: $VERSION_CODE)"
echo "Target APK file: $APK_FILENAME"

echo "=== [2/5] Building APK ==="
./gradlew assembleDebug

BUILD_APK="app/build/outputs/apk/debug/app-debug.apk"
if [ ! -f "$BUILD_APK" ]; then
    echo "Error: $BUILD_APK not found!"
    exit 1
fi

echo "=== [3/5] Saving to releases folder ==="
mkdir -p releases
cp "$BUILD_APK" "releases/$APK_FILENAME"
cp "$BUILD_APK" "releases/PoltavaLight_latest.apk"
echo "Saved to releases/$APK_FILENAME and releases/PoltavaLight_latest.apk"

# Also sync to conversation artifacts if available
ARTIFACTS_DIR="/home/grut123/.gemini/antigravity/brain/5efda44f-cc57-4108-b04f-dd1e53e842c8"
if [ -d "$ARTIFACTS_DIR" ]; then
    mkdir -p "$ARTIFACTS_DIR/releases"
    cp "$BUILD_APK" "$ARTIFACTS_DIR/releases/$APK_FILENAME"
    cp "$BUILD_APK" "$ARTIFACTS_DIR/poltava-light.apk"
fi

echo "=== [4/5] Checking connected ADB device ==="
DEVICE=$(adb devices | grep -w "device" | head -n 1 | awk '{print $1}')
if [ -n "$DEVICE" ]; then
    echo "Found device: $DEVICE"
    PHONE_DIR="/sdcard/Download/PoltavaLight_APKs"
    
    echo "Creating folder on phone: $PHONE_DIR"
    adb -s "$DEVICE" shell "mkdir -p $PHONE_DIR"
    
    echo "Pushing $APK_FILENAME to phone..."
    adb -s "$DEVICE" push "releases/$APK_FILENAME" "$PHONE_DIR/$APK_FILENAME"
    adb -s "$DEVICE" push "releases/PoltavaLight_latest.apk" "$PHONE_DIR/PoltavaLight_latest.apk"
    
    echo "=== [5/5] Installing APK on phone ==="
    adb -s "$DEVICE" install -r "releases/$APK_FILENAME"
    
    echo "Starting application on phone..."
    adb -s "$DEVICE" shell monkey -p ua.poltava.light -c android.intent.category.LAUNCHER 1 || true
    echo "SUCCESS: Installed and running on $DEVICE!"
else
    echo "No ADB device connected. APK saved in releases/$APK_FILENAME."
fi

if [ -f "telegram_bot/bot.py" ]; then
    echo "=== [6/6] Broadcasting new APK to Telegram Bot subscribers ==="
    python3 telegram_bot/bot.py --broadcast || true
fi

echo "=== Done ==="
