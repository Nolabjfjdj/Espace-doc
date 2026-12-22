#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${ROOT_DIR}/build/rclone-source"
OUTPUT_DIR="${ROOT_DIR}/build/rclone-framework"
RCLONE_VERSION="${RCLONE_VERSION:-v1.73.5}"
GOMOBILE_VERSION="${GOMOBILE_VERSION:-v0.0.0-20260312152759-81488f6aeb60}"

mkdir -p "${ROOT_DIR}/build"
rm -rf "${WORK_DIR}" "${OUTPUT_DIR}"
mkdir -p "${OUTPUT_DIR}"

export PATH="$(go env GOPATH)/bin:${PATH}"

go install "golang.org/x/mobile/cmd/gomobile@${GOMOBILE_VERSION}"
gomobile init

git clone --depth 1 --branch "${RCLONE_VERSION}" https://github.com/rclone/rclone.git "${WORK_DIR}"

cd "${WORK_DIR}"
gomobile bind \
  -v \
  -target=ios/arm64 \
  -iosversion=16.0 \
  -o "${OUTPUT_DIR}/RcloneKit.xcframework" \
  ./librclone/gomobile

test -d "${OUTPUT_DIR}/RcloneKit.xcframework"
test -f "${OUTPUT_DIR}/RcloneKit.xcframework/Info.plist"
plutil -lint "${OUTPUT_DIR}/RcloneKit.xcframework/Info.plist"

echo "Rclone iOS framework generated:"
du -sh "${OUTPUT_DIR}/RcloneKit.xcframework"
