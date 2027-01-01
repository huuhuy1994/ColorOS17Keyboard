#!/usr/bin/env bash
# Phát hành một bản để ứng dụng trên máy tự cập nhật.
#
#   tools/phat-hanh.sh <apk đã ký> <tên gốc của tệp> [SHA-256 chứng chỉ phải có]
#
# Tạo update.json (ứng dụng đọc tệp này để biết có bản mới) rồi đăng cùng APK lên GitHub Releases.
# Dừng lại nếu khóa ký khác mọi lần, hoặc mã phiên bản không lớn hơn bản đang phát hành:
# hai trường hợp đó Android sẽ từ chối cài đè, người dùng kẹt ở bản cũ.
set -euo pipefail
apk="${1:?Thiếu đường dẫn APK}"; base="${2:?Thiếu tên gốc}"; cert="$(tr -d ': ' <<< "${3:-}" | tr 'A-F' 'a-f')"
B="$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"/build-tools/* | grep -v -- '-rc' | sort -V | tail -n 1)"

info="$("$B/aapt2" dump badging "$apk")"
code="$(sed -n "s/^package:.* versionCode='\([0-9]*\)'.*/\1/p" <<< "$info")"
name="$(sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p" <<< "$info")"
signer="$("$B/apksigner" verify --print-certs "$apk" | tr -d ':')"
if [ -n "$cert" ] && ! grep -qi "$cert" <<< "$signer"; then
  echo "::error::APK không mang khóa ký quen thuộc, bản này không cài đè lên máy được. Không phát hành."; exit 1
fi

latest="https://github.com/$GITHUB_REPOSITORY/releases/latest/download/update.json"
live="$(curl -fsSL --retry 3 "$latest" 2>/dev/null | python3 -c 'import json,sys; print(int(json.load(sys.stdin)["code"]))' 2>/dev/null || echo 0)"
if [ "$code" -le "$live" ]; then
  echo "::error::Mã phiên bản $code không lớn hơn bản đang phát hành ($live). Không phát hành."; exit 1
fi

tag="v$name"; file="$base-$tag.apk"; out="$(mktemp -d)"
cp "$apk" "$out/$file"
NOTES="$(git log -1 --format=%B | grep -viE '^(co-authored-by|claude-session|generated with)' || true)"
CODE="$code" NAME="$name" TAG="$tag" FILE="$file" OUT="$out" NOTES="$NOTES" python3 - <<'PY'
import hashlib, json, os, pathlib
e = os.environ; out = pathlib.Path(e["OUT"]); data = (out / e["FILE"]).read_bytes()
json.dump({"code": int(e["CODE"]), "name": e["NAME"], "tag": e["TAG"], "apk": e["FILE"],
           "sha256": hashlib.sha256(data).hexdigest(), "size": len(data), "notes": e["NOTES"].strip()},
          open(out / "update.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
PY
cat "$out/update.json"
# versionCode=… trong ghi chú là để các bản cài từ trước, còn dùng trình cập nhật cũ, vẫn nhận ra bản này.
gh release create "$tag" "$out/$file" "$out/update.json" --repo "$GITHUB_REPOSITORY" --target "$GITHUB_SHA" \
  --title "$base $name" --notes "$NOTES

versionCode=$code" --latest
echo "Đã phát hành $tag (mã $code). Ứng dụng trên máy sẽ tự cập nhật." | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
