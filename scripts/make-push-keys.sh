#!/bin/sh
# Makes the key pair for staff push notifications and writes it into an env
# file. The private key is never printed. Needs only openssl.
#
#   sh scripts/make-push-keys.sh /srv/csp/.env
#
# Refuses to replace keys that are already there: notifications would stop
# until each person next opened the app.
set -eu

env_file="${1:?Usage: sh scripts/make-push-keys.sh <env file>}"
[ -f "$env_file" ] || { echo "No such file: $env_file" >&2; exit 1; }

if grep -Eq '^PUSH_VAPID_(PUBLIC|PRIVATE)_KEY=.' "$env_file"; then
  echo "Push keys are already set in $env_file. Nothing changed."
  exit 1
fi

umask 077
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

openssl ecparam -name prime256v1 -genkey -noout -outform DER -out "$work/key.der"

base64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
# The file has a fixed layout: the private number is bytes 8 to 39, the public point the last 65.
private_key=$(tail -c +8 "$work/key.der" | head -c 32 | base64url)
public_key=$(tail -c 65 "$work/key.der" | base64url)
if [ "${#private_key}" -ne 43 ] || [ "${#public_key}" -ne 87 ]; then
  echo "Key generation failed. Nothing changed." >&2
  exit 1
fi

# Drop empty placeholders, make sure the file ends with a new line, add the keys.
{ grep -Ev '^PUSH_VAPID_(PUBLIC|PRIVATE)_KEY=[[:space:]]*$' "$env_file" || true; } > "$work/env"
printf 'PUSH_VAPID_PUBLIC_KEY=%s\nPUSH_VAPID_PRIVATE_KEY=%s\n' "$public_key" "$private_key" >> "$work/env"
# Through cat, so the file keeps its owner and permissions.
cat "$work/env" > "$env_file"

echo "Push keys added to $env_file."
