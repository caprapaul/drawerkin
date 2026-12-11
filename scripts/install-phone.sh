#!/usr/bin/env bash
# Build the release APK (minified, debug-signed) and install it on a phone over adb (USB first, wireless optional).
# Run inside the devShell:  nix develop -c scripts/install-phone.sh
#
# After enabling USB debugging once and authorizing this PC on the phone, plug it in and that
# one command is enough. Optional shell alias:
#   alias install-phone='nix develop -c scripts/install-phone.sh'   (run from the repo root)
#
# The phone is picked in this order:
#   1. PHONE_SERIAL from the environment.
#   2. If PHONE_SERIAL is unset, the optional untracked file .phone.env in the repo root is
#      sourced; it may set PHONE_SERIAL / PHONE_ADB_HOST / PHONE_LAUNCH / PHONE_VARIANT.
#   3. If still unset, `adb devices`: exactly one non-emulator device listed as `device` is
#      used; none or several is an error (several: set PHONE_SERIAL). No mdns discovery.
#
#   PHONE_SERIAL    optional: the phone's adb serial, host:port for wireless or a USB serial
#   PHONE_ADB_HOST  optional: host:port to `adb connect` first (usually the same as PHONE_SERIAL)
#   PHONE_LAUNCH=1  optional: start the launcher after installing
#   PHONE_VARIANT   optional: release (the default, minified with R8, signed with the debug key so
#                   it installs over the debug build) or debug (the unminified debug build)
#
# One-time setup over USB: Settings > About phone: tap Build number 7 times, enable
# Developer options > USB debugging, plug the phone in and accept the prompt on it.
#
# Wireless alternative (explicit PHONE_SERIAL / PHONE_ADB_HOST only), one-time setup:
#   1. Settings > About phone: tap Build number 7 times to enable Developer options.
#   2. Developer options > Wireless debugging: turn it on (same Wi-Fi as this machine).
#   3. Tap "Pair device with pairing code"; on this machine run
#        adb pair <pairing-host>:<pairing-port>
#      and enter the six-digit code. Pairing is remembered; do it once.
#   4. Back on the Wireless debugging screen, note "IP address & Port" (it differs from the
#      pairing port and can change) and run `adb connect <host>:<port>`, or just set
#      PHONE_ADB_HOST to it and let this script connect.
#
# Every adb install/query uses `-s "$SERIAL"`, and serials starting with `emulator-`
# are refused (also when filtering `adb devices`), so this script can never reach the
# emulator. Only `adb connect` (it creates the device entry) and `adb devices` (discovery,
# emulator-* filtered out) run without -s.
set -euo pipefail

PKG=io.github.caprapaul.drawerkin
ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)

die() { echo "install-phone: $*" >&2; exit 1; }

if [[ -z "${PHONE_SERIAL:-}" && -f "$ROOT/.phone.env" ]]; then
  # shellcheck disable=SC1091
  source "$ROOT/.phone.env"
fi

if [[ -n "${PHONE_ADB_HOST:-}" ]]; then
  [[ "$PHONE_ADB_HOST" != emulator-* ]] || die "refusing emulator host '$PHONE_ADB_HOST'"
  adb connect "$PHONE_ADB_HOST" || die "adb connect $PHONE_ADB_HOST failed"
fi

SERIAL=${PHONE_SERIAL:-}
if [[ -z "$SERIAL" ]]; then
  devices=()
  while read -r serial dstate _; do
    [[ "$dstate" == device && "$serial" != emulator-* ]] && devices+=("$serial")
  done < <(adb devices | tail -n +2)
  case ${#devices[@]} in
    1) SERIAL=${devices[0]} ;;
    0) die "no phone found: plug it in, enable USB debugging and accept the prompt on the phone (or set PHONE_SERIAL)" ;;
    *) die "several devices found (${devices[*]}); set PHONE_SERIAL to pick one" ;;
  esac
fi
[[ "$SERIAL" != emulator-* ]] || die "refusing emulator serial '$SERIAL': this script is for a real phone"

adb_() { adb -s "$SERIAL" "$@"; }

state=$(adb_ get-state 2>/dev/null) || state=""
[[ "$state" == device ]] || die "'$SERIAL' is not listed as 'device' (got: ${state:-not found}); check pairing/connection and authorize the debugging prompt on the phone"

VARIANT=${PHONE_VARIANT:-release}
case "$VARIANT" in
  release) TASK=assembleRelease ;;
  debug) TASK=assembleDebug ;;
  *) die "PHONE_VARIANT must be release or debug (got '$VARIANT')" ;;
esac
APK="$ROOT/app/build/outputs/apk/$VARIANT/app-$VARIANT.apk"

# A shell that exports the release-signing variables would sign this build with the release key,
# which won't install over the debug-signed one on the phone.
unset DRAWERKIN_KEYSTORE DRAWERKIN_KEYSTORE_PASSWORD DRAWERKIN_KEY_ALIAS DRAWERKIN_KEY_PASSWORD
(cd "$ROOT" && ./gradlew "$TASK")
[[ -f "$APK" ]] || die "build did not produce $APK"

adb_ install -r "$APK"

if [[ "${PHONE_LAUNCH:-}" == 1 ]]; then
  adb_ shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p "$PKG"
fi
echo "installed $PKG on $SERIAL"
