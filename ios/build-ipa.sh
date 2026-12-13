#!/bin/bash
# Tạo file .ipa (chưa ký) trên macOS. Trên Windows hãy dùng GitHub Actions:
# xem .github/workflows/build-ipa.yml
set -euo pipefail
cd "$(dirname "$0")"

if ! command -v xcodegen >/dev/null 2>&1; then
  echo "Chưa có xcodegen, cài bằng: brew install xcodegen"
  brew install xcodegen
fi

xcodegen generate
rm -rf build

xcodebuild \
  -project AquaFloat.xcodeproj \
  -scheme AquaFloat \
  -configuration Release \
  -sdk iphoneos \
  -destination 'generic/platform=iOS' \
  -archivePath build/AquaFloat.xcarchive \
  CODE_SIGNING_ALLOWED=NO \
  archive

mkdir -p build/Payload
cp -R build/AquaFloat.xcarchive/Products/Applications/AquaFloat.app build/Payload/
(cd build && rm -f AquaFloat-unsigned.ipa && zip -qry AquaFloat-unsigned.ipa Payload)

echo ""
echo "XONG: $(pwd)/build/AquaFloat-unsigned.ipa"
echo "Ký và cài bằng Sideloadly / AltStore (Windows hoặc macOS) với Apple ID của bạn."
