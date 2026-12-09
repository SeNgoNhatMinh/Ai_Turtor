#!/usr/bin/env bash
# Build bản iOS "Ai Tutor LAN" gọi stack offline qua router, thành một app RIÊNG
# (Bundle ID có đuôi .router), để cùng một iPhone cài được cả bản Railway lẫn bản router.
#
#   scripts/build-ios-router.sh                 # build + cài lên iPhone duy nhất đang kết nối
#   scripts/build-ios-router.sh -d <UDID>       # chọn máy (xem: xcrun devicectl list devices)
#   scripts/build-ios-router.sh --build-only    # chỉ build, không cài
#
# URL server lấy từ config/router.json. Sau khi build, cấu hình Xcode được trả về
# config/railway.json, nên bấm ▶︎ trong Xcode vẫn ra bản Railway "Ai Tutor".
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CONFIG="$ROOT/config/router.json"
XCODE_DEFAULT_CONFIG="$ROOT/config/railway.json"
APP_NAME="Ai Tutor LAN"
BUILD_DIR="$ROOT/build/ios-router"

DEVICE=""
INSTALL=1
while [[ $# -gt 0 ]]; do
  case "$1" in
    -d|--device) DEVICE="$2"; shift 2 ;;
    --build-only) INSTALL=0; shift ;;
    *) echo "Tham số không hợp lệ: $1" >&2; exit 2 ;;
  esac
done

cd "$ROOT"
PROJECT="ios/Runner.xcodeproj/project.pbxproj"
SUFFIX=".router"
BASE_ID="$(grep -m1 -oE 'PRODUCT_BUNDLE_IDENTIFIER = "?[A-Za-z0-9.-]+\$\(APP_BUNDLE_ID_SUFFIX\)"?;' "$PROJECT" \
  | sed -E 's/.*= "?([^"$]+).*/\1/')"
BUNDLE_ID="${BASE_ID}${SUFFIX}"
API_URL="$(sed -nE 's/.*"API_BASE_URL"[^"]*"([^"]+)".*/\1/p' "$CONFIG")"

echo "App: $APP_NAME | Bundle ID: $BUNDLE_ID | API: $API_URL"
if ! curl -s -o /dev/null -m 5 "$API_URL/health"; then
  echo "Cảnh báo: $API_URL không phản hồi. App sẽ không vào được cho tới khi server chạy" >&2
  echo "và iPhone ở cùng Wi-Fi router. Vẫn tiếp tục build." >&2
fi

restore_xcode_config() {
  flutter build ios --config-only --release --no-pub \
    --dart-define-from-file="$XCODE_DEFAULT_CONFIG" >/dev/null 2>&1 || true
}
trap restore_xcode_config EXIT

flutter pub get >/dev/null
flutter build ios --config-only --release --no-pub --dart-define-from-file="$CONFIG"

xcodebuild -quiet \
  -workspace ios/Runner.xcworkspace -scheme Runner -configuration Release \
  -destination 'generic/platform=iOS' \
  -allowProvisioningUpdates -allowProvisioningDeviceRegistration \
  -derivedDataPath "$BUILD_DIR/DerivedData" \
  APP_BUNDLE_ID_SUFFIX="$SUFFIX" \
  APP_DISPLAY_NAME="$APP_NAME" \
  build

APP="$BUILD_DIR/DerivedData/Build/Products/Release-iphoneos/Runner.app"
echo "Đã build: $APP"
[[ $INSTALL -eq 1 ]] || exit 0

if [[ -z "$DEVICE" ]]; then
  DEVICE="$(xcrun devicectl list devices 2>/dev/null | grep physical | grep -E 'connected|available' \
    | grep -oE '[0-9A-F]{8}-[0-9A-F]{16}' | head -1)"
fi
[[ -n "$DEVICE" ]] || { echo "Không thấy iPhone nào đang kết nối." >&2; exit 1; }

xcrun devicectl device install app --device "$DEVICE" "$APP"
xcrun devicectl device process launch --device "$DEVICE" "$BUNDLE_ID" \
  || echo "Đã cài nhưng chưa mở được: mở khóa iPhone, tin cậy nhà phát triển trong Cài đặt rồi mở \"$APP_NAME\"."
