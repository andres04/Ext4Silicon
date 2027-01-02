#!/usr/bin/env bash
set -euo pipefail

APP_VERSION="${1:-1.1.0}"
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
MACOS_APP_DIR="$ROOT_DIR/macosApp"
HELPERS_DIR="$MACOS_APP_DIR/Helpers"
RESOURCES_DIR="$MACOS_APP_DIR/Resources"
BUILD_DIR="$MACOS_APP_DIR/build"
APP_BUNDLE="$BUILD_DIR/Ext4Silicon.app"
DMG_PATH="$BUILD_DIR/Ext4Silicon-${APP_VERSION}.dmg"
FRAMEWORK_DIR="$ROOT_DIR/core/build/bin/macosArm64/releaseFramework"

if [[ -d "/Applications/Xcode.app/Contents/Developer" ]]; then
    export DEVELOPER_DIR="/Applications/Xcode.app/Contents/Developer"
fi

echo "==> 1/4 Compiling Kotlin/Native Ext4SiliconCore.framework (macosArm64)..."
"$ROOT_DIR/gradlew" -p "$ROOT_DIR" :core:linkReleaseFrameworkMacosArm64

echo "==> 2/4 Compiling native macOS Swift helpers & SwiftUI app..."
rm -rf "$APP_BUNDLE" "$DMG_PATH"
mkdir -p "$APP_BUNDLE/Contents/MacOS" "$APP_BUNDLE/Contents/Resources"

SDK_PATH="$(xcrun --sdk macosx --show-sdk-path)"

xcrun swiftc -O \
    -target arm64-apple-macosx14.0 \
    -sdk "$SDK_PATH" \
    "$HELPERS_DIR/ext4silicon-auth.swift" \
    -framework LocalAuthentication \
    -o "$APP_BUNDLE/Contents/Resources/ext4silicon-auth"

xcrun swiftc -O \
    -target arm64-apple-macosx14.0 \
    -sdk "$SDK_PATH" \
    "$HELPERS_DIR/ext4silicon-helper.swift" \
    -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __info_plist -Xlinker "$HELPERS_DIR/ext4silicon-helper-Info.plist" \
    -o "$APP_BUNDLE/Contents/Resources/ext4silicon-helper"

chmod 755 "$APP_BUNDLE/Contents/Resources/ext4silicon-auth" "$APP_BUNDLE/Contents/Resources/ext4silicon-helper"

SWIFT_SOURCES=()
while IFS= read -r file; do
    SWIFT_SOURCES+=("$file")
done < <(find "$MACOS_APP_DIR/Sources" -name '*.swift' | sort)

xcrun swiftc -O -parse-as-library \
    -target arm64-apple-macosx14.0 \
    -sdk "$SDK_PATH" \
    -F "$FRAMEWORK_DIR" \
    "${SWIFT_SOURCES[@]}" \
    -framework Ext4SiliconCore \
    -framework SwiftUI \
    -framework AppKit \
    -framework Foundation \
    -framework Security \
    -framework CoreFoundation \
    -lz \
    -o "$APP_BUNDLE/Contents/MacOS/Ext4Silicon"

echo "==> 3/4 Bundling macOS resources & Info.plist..."
cp "$RESOURCES_DIR/Ext4Silicon.icns" "$APP_BUNDLE/Contents/Resources/Ext4Silicon.icns"
cp "$RESOURCES_DIR/macos_fda_permission.png" "$APP_BUNDLE/Contents/Resources/macos_fda_permission.png"
cp "$RESOURCES_DIR/guest/alpine-guest-agent.sh" "$APP_BUNDLE/Contents/Resources/alpine-guest-agent.sh"

cat <<EOF > "$APP_BUNDLE/Contents/Info.plist"
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleDevelopmentRegion</key>
    <string>en</string>
    <key>CFBundleExecutable</key>
    <string>Ext4Silicon</string>
    <key>CFBundleIconFile</key>
    <string>Ext4Silicon.icns</string>
    <key>CFBundleIdentifier</key>
    <string>io.github.andres04.ext4silicon</string>
    <key>CFBundleInfoDictionaryVersion</key>
    <string>6.0</string>
    <key>CFBundleName</key>
    <string>Ext4Silicon</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>CFBundleShortVersionString</key>
    <string>${APP_VERSION}</string>
    <key>CFBundleVersion</key>
    <string>${APP_VERSION}</string>
    <key>LSMinimumSystemVersion</key>
    <string>14.0</string>
    <key>NSHighResolutionCapable</key>
    <true/>
    <key>NSLocalNetworkUsageDescription</key>
    <string>Ext4Silicon connects to its local Alpine Linux microVM over macOS vmnet to mount ext4 drives in Finder.</string>
</dict>
</plist>
EOF

echo "==> 4/4 Ad-hoc signing (unified bundle identifier) & packaging DMG..."
/usr/bin/codesign --force --sign - --identifier io.github.andres04.ext4silicon "$APP_BUNDLE/Contents/Resources/ext4silicon-helper"
/usr/bin/codesign --force --sign - --identifier io.github.andres04.ext4silicon "$APP_BUNDLE/Contents/Resources/ext4silicon-auth"
/usr/bin/codesign --force --sign - --identifier io.github.andres04.ext4silicon "$APP_BUNDLE"

STAGE_DIR="$(mktemp -d /tmp/ext4silicon-dmg.XXXXXX)"
cp -R "$APP_BUNDLE" "$STAGE_DIR/"
ln -s /Applications "$STAGE_DIR/Applications"
hdiutil create -volname "Ext4Silicon" -srcfolder "$STAGE_DIR" -ov -format UDZO "$DMG_PATH" >/dev/null
rm -rf "$STAGE_DIR"

(cd "$BUILD_DIR" && shasum -a 256 "$(basename "$DMG_PATH")" > "$(basename "$DMG_PATH").sha256")

echo "DONE! Pure Native macOS ARM64 build ready:"
du -sh "$APP_BUNDLE"
ls -lh "$APP_BUNDLE/Contents/MacOS/Ext4Silicon" "$DMG_PATH" "${DMG_PATH}.sha256"
cat "${DMG_PATH}.sha256"
