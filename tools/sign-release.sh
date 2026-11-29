#!/usr/bin/env bash
set -euo pipefail

tag="${1:?Pass a version tag, for example v0.1.0}"
output="${2:?Pass the output directory}"
build_tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"
unsigned_apk=app/build/outputs/apk/release/app-release-unsigned.apk

: "${FIN_TRACKER_KEYSTORE_BASE64:?Set the signing keystore}"
: "${FIN_TRACKER_STORE_PASSWORD:?Set the keystore password}"
: "${FIN_TRACKER_KEY_PASSWORD:?Set the signing key password}"

work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
umask 077
printf '%s' "$FIN_TRACKER_KEYSTORE_BASE64" | base64 --decode > "$work/keystore"
unset FIN_TRACKER_KEYSTORE_BASE64
mkdir -p -- "$output"

"$build_tools/zipalign" -P 16 -f 4 "$unsigned_apk" "$work/aligned.apk"
"$build_tools/apksigner" sign --ks "$work/keystore" --ks-key-alias fin-tracker \
  --ks-pass env:FIN_TRACKER_STORE_PASSWORD --key-pass env:FIN_TRACKER_KEY_PASSWORD \
  --v4-signing-enabled false --out "$output/fin-tracker.apk" "$work/aligned.apk"
certificate="$("$build_tools/apksigner" verify --print-certs "$output/fin-tracker.apk" |
  sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
[[ "$certificate" =~ ^[a-f0-9]{64}$ ]]

badging="$("$build_tools/aapt2" dump badging "$output/fin-tracker.apk")"
package_line="${badging%%$'\n'*}"
package_pattern="^package: name='io.github.welel.fintracker' versionCode='([1-9][0-9]{0,9})' versionName='([0-9]+\.[0-9]+\.[0-9]+)'"
[[ "$package_line" =~ $package_pattern ]]
version_code="${BASH_REMATCH[1]}"
version_name="${BASH_REMATCH[2]}"
[[ "$tag" == "v$version_name" && "$version_code" -le 2100000000 ]]

checksum="$(sha256sum "$output/fin-tracker.apk" | cut -d ' ' -f 1)"
jq -n --argjson versionCode "$version_code" --arg versionName "$version_name" \
  --arg apkSha256 "$checksum" --arg signingCertificateSha256 "$certificate" \
  '{versionCode: $versionCode, versionName: $versionName, apkSha256: $apkSha256,
    signingCertificateSha256: $signingCertificateSha256}' > "$output/fin-tracker-update.json"
