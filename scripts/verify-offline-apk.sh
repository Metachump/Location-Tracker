#!/usr/bin/env bash
# Verify an OFFLINE private field-test APK against an independently trusted certificate.
# Never use this script as connected-alpha approval. No credentials or uploads.
set -euo pipefail
if [[ $# != 4 ]]; then
  echo "Usage: $0 APK expected-package expected-version-code expected-cert-sha256" >&2
  exit 2
fi
apk=$1
package=$2
version=$3
expected=$(printf '%s' "$4" | tr '[:upper:]' '[:lower:]')
[[ -f "$apk" && "$package" =~ ^family\.tracker\.app(\.pixeltrial)?$ && "$version" =~ ^[1-9][0-9]*$ && "$expected" =~ ^[a-f0-9]{64}$ ]]
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
signers=$("$tools/apksigner" verify --verbose --print-certs "$apk")
actual=$(awk '/^Signer #[0-9]+ certificate SHA-256 digest: / {print tolower($NF)}' <<< "$signers")
[[ "$actual" == "$expected" ]] || { echo "Unexpected signing certificate or multiple signers" >&2; exit 1; }
badging=$("$tools/aapt" dump badging "$apk")
grep -Fq "package: name='$package' versionCode='$version'" <<< "$badging"
if grep -q 'application-debuggable' <<< "$badging"; then echo "Debuggable APK denied" >&2; exit 1; fi
permissions=$("$tools/aapt" dump permissions "$apk")
if grep -Eq 'android\.permission\.(INTERNET|ACCESS_BACKGROUND_LOCATION)' <<< "$permissions"; then
  echo "Offline APK contains forbidden permissions" >&2; exit 1
fi
manifest=$("$tools/aapt" dump xmltree "$apk" AndroidManifest.xml)
grep -Eq 'android:allowBackup\([^)]*\)=\(type 0x12\)0x0$' <<< "$manifest"
printf 'offline_apk=PASS package=%s versionCode=%s certSHA256=%s\n' "$package" "$version" "$actual"
sha256sum "$apk"
