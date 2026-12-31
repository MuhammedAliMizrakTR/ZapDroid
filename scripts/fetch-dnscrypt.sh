#!/usr/bin/env bash
# Fetch the official, SHA-256-pinned Android dnscrypt-proxy executables.
# Generated files are build inputs and are intentionally not committed.
set -euo pipefail
VERSION="2.1.22"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/app/src/main/jniLibs"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

fetch_one() {
  local abi="$1" asset_abi="$2" expected="$3"
  local archive="$TMP/dnscrypt-$asset_abi.zip"
  local url="https://github.com/DNSCrypt/dnscrypt-proxy/releases/download/$VERSION/dnscrypt-proxy-android_${asset_abi}-$VERSION.zip"
  echo "Fetching dnscrypt-proxy $asset_abi ($VERSION)"
  curl -fL --retry 3 "$url" -o "$archive"
  echo "$expected  $archive" | sha256sum -c -
  unzip -q "$archive" -d "$TMP/$asset_abi"
  mkdir -p "$OUT/$abi"
  local binary
  binary="$(find "$TMP/$asset_abi" -type f -name 'dnscrypt-proxy' -print -quit)"
  if [[ -z "$binary" ]]; then
    echo "dnscrypt-proxy executable missing from $archive" >&2
    return 1
  fi
  cp "$binary" "$OUT/$abi/libdnscrypt-proxy.so"
  chmod 755 "$OUT/$abi/libdnscrypt-proxy.so"
}

fetch_one arm64-v8a arm64 fd1a69c0f25ed7318a9791de446930133e3ca498e9453707e5bb33950f01ffe1
fetch_one armeabi-v7a arm 137c6c6f0ebd658efbff3479039e7f2c6b0f52ea4929b88ea7ced3535f76a39e
fetch_one x86_64 x86_64 7d43ef226c7cf1ef21f3160616a37255949b687d9d3f3c54fa7c3099d4ac0e35
