#!/usr/bin/env bash
# Re-sign the tested Android build without altering its app payload.
# The owner-only signing key must NEVER be committed or shipped with an APK.
set -euo pipefail
input="${1:?Input APK required}"
output="${2:?Output APK required}"
sdk="${ANDROID_SDK_ROOT:?Android SDK required}"
ks="${HENRY_SIGNING_KEY:?Set path to owner-only PKCS12}"
passfile="${HENRY_SIGNING_PASS_FILE:?Set path to owner-only password file}"
bt="$sdk/build-tools/35.0.0"
expected=c99cb8534b4d185e620237f3dbfd2e9686148c64ff8eacaf1490d3a4286f7156
test -s "$ks"; test -s "$passfile"; test -s "$input"
"$bt/apksigner" verify "$input"
"$bt/apksigner" sign --ks "$ks" --ks-key-alias henry --ks-pass "file:$passfile" --key-pass "file:$passfile" --out "$output" "$input"
actual=$("$bt/apksigner" verify --verbose --print-certs "$output" | tee /dev/stderr | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
test "$actual" = "$expected"
"$bt/zipalign" -c -p 4 "$output"
python3 - "$input" "$output" <<'PY'
import sys, hashlib, zipfile
def payload(path):
 with zipfile.ZipFile(path) as z:
  return {n:hashlib.sha256(z.read(n)).digest() for n in z.namelist()
           if not n.startswith('META-INF/') and not n.endswith('/')}
assert payload(sys.argv[1]) == payload(sys.argv[2]), 'APK payload changed'
print('HENRY_SIGNED_PAYLOAD_MATCH=true')
PY
"$bt/aapt2" dump badging "$output" | sed -n '1,3p'
sha256sum "$output"
