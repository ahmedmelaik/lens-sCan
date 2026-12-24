#!/bin/bash
# Signs an APK so that the app moves from the key in this repository to a private one without being removed first:
# the old key vouches for the new one (APK signature v3, Android 9 and later). Android 8 only knows the old key.
# SIGNING_KEY is "password:" followed by the key store (PKCS12, alias "app") in base64.
set -e
APK=$1
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
TOOLS=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
export NEW_PASS="${SIGNING_KEY%%:*}" OLD_PASS=lensscan
echo "${SIGNING_KEY#*:}" | base64 -d > "$T/new.p12"
OLD="--ks keystore/lensscan.jks --ks-key-alias lensscan --ks-pass env:OLD_PASS"
NEW="--ks $T/new.p12 --ks-key-alias app --ks-pass env:NEW_PASS"
"$TOOLS/apksigner" rotate --out "$T/line" --old-signer $OLD --new-signer $NEW
"$TOOLS/apksigner" sign $OLD --next-signer $NEW --lineage "$T/line" --rotation-min-sdk-version 28 "$APK"
"$TOOLS/apksigner" verify --verbose --print-certs "$APK" | grep -v "^WARNING"
