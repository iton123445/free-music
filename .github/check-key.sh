#!/usr/bin/env bash
# Says whether APK_SIGNING holds a usable key, without printing any of it.
set -uo pipefail
value=${APK_SIGNING:-}
password=${value%%:*}
file=$(mktemp); trap 'rm -f "$file"' EXIT
if [ -z "$value" ]; then
  echo "APK_SIGNING is not set"; exit 1
fi
if printf '%s' "${value#*:}" | tr -d '\r\n ' | base64 -d > "$file" 2>/dev/null &&
  PW="$password" openssl pkcs12 -in "$file" -passin env:PW -noout 2>/dev/null; then
  echo "APK_SIGNING is a working key"; exit 0
fi
echo "APK_SIGNING is not a working key (${#value} characters saved)"; exit 1
