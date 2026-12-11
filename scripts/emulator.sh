#!/usr/bin/env bash
# Start/stop the project's Android emulator (AVD launcher-api35, API 35 x86_64).
# Run inside the devShell:  nix develop -c scripts/emulator.sh [start|stop] [--window]
#
#   scripts/emulator.sh            boot headless (-no-window), install the debug APK, set it as home
#   scripts/emulator.sh --window   same, but with a window (Qt via xcb): for the OWNER only,
#                                  agents and automation never pass it
#   scripts/emulator.sh stop       kill the emulator and wait for the process to exit
#
# Every adb call uses `-s emulator-5580` (console port 5580), so this script can
# never reach a phone plugged into the machine. Exit 0 only when the launcher is
# installed and set as home on a booted emulator.
set -euo pipefail

AVD_NAME=launcher-api35
PORT=5580
SERIAL="emulator-$PORT"
IMAGE="system-images;android-35;default;x86_64"
PKG=io.github.caprapaul.drawerkin
ACTIVITY="$PKG/com.paul.launcher.MainActivity"
BOOT_TIMEOUT=300

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
STATE_DIR="${XDG_STATE_HOME:-$HOME/.local/state}/project-launcher/android"
# The Nix store is read-only: keep AVDs and emulator state outside it, shared by all worktrees.
export ANDROID_USER_HOME="$STATE_DIR/user"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
LOG="$STATE_DIR/emulator.log"

adb_() { adb -s "$SERIAL" "$@"; }

running() { [ "$(adb_ get-state 2>/dev/null)" = device ]; }

# Process ids of the emulator launched for our AVD/port (wrapper and qemu).
emulator_pids() {
  pgrep -f -- "-avd $AVD_NAME .*-port $PORT" || true
}

usage() {
  echo "usage: scripts/emulator.sh [start|stop] [--window]" >&2
  exit 2
}

cmd=start
window=0
for arg in "$@"; do
  case "$arg" in
    start | stop) cmd=$arg ;;
    --window) window=1 ;;
    *) usage ;;
  esac
done

stop() {
  if running; then
    adb_ emu kill >/dev/null 2>&1 || true
  fi
  local i pids
  for ((i = 0; i < 60; i++)); do
    pids=$(emulator_pids)
    if [ -z "$pids" ] && ! running; then
      echo "emulator stopped"
      return 0
    fi
    # Not reachable through adb (still booting, or adb lost it): signal the processes directly.
    if ((i == 10)) && [ -n "$pids" ]; then
      # shellcheck disable=SC2086 # one pid per word
      kill $pids 2>/dev/null || true
    elif ((i == 30)) && [ -n "$pids" ]; then
      # shellcheck disable=SC2086
      kill -9 $pids 2>/dev/null || true
    fi
    sleep 1
  done
  echo "emulator on port $PORT did not exit within 60s" >&2
  return 1
}

create_avd() {
  mkdir -p "$ANDROID_AVD_HOME"
  if [ -d "$ANDROID_AVD_HOME/$AVD_NAME.avd" ]; then
    return 0
  fi
  echo "creating AVD $AVD_NAME in $ANDROID_AVD_HOME"
  echo no | avdmanager create avd --name "$AVD_NAME" --package "$IMAGE" --device pixel_6 >/dev/null
}

boot() {
  mkdir -p "$STATE_DIR"
  create_avd
  local gpu=swiftshader_indirect win=-no-window
  if [ "$window" = 1 ]; then
    win=
    # The session may export QT_QPA_PLATFORM=wayland, which the emulator's bundled Qt lacks: use XWayland.
    export QT_QPA_PLATFORM=xcb
  fi
  echo "booting $AVD_NAME on port $PORT (log: $LOG)"
  # shellcheck disable=SC2086 # $win is intentionally empty or a single flag
  setsid nohup emulator -avd "$AVD_NAME" $win -gpu "$gpu" -no-audio -no-boot-anim \
    -no-snapshot -port "$PORT" >"$LOG" 2>&1 </dev/null &
  # Right after the &, the child is still this script's fork, before it execs setsid/emulator, so
  # pgrep can miss it: the launch pid counts too.
  local pid=$!
  local start=$SECONDS
  until [ "$(adb_ shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
    if ((SECONDS - start > BOOT_TIMEOUT)); then
      echo "emulator did not finish booting within ${BOOT_TIMEOUT}s; see $LOG" >&2
      stop >&2 || true
      exit 1
    fi
    # An emulator adb can see is alive, whatever the process lookup says.
    if [ -z "$(emulator_pids)" ] && ! kill -0 "$pid" 2>/dev/null && ! running; then
      echo "emulator exited early; last lines of $LOG:" >&2
      tail -n 20 "$LOG" >&2 || true
      exit 1
    fi
    sleep 2
  done
  echo "boot completed in $((SECONDS - start))s"
}

install_launcher() {
  local apk="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
  if [ ! -f "$apk" ]; then
    (cd "$ROOT" && ./gradlew assembleDebug)
  fi
  # A package left by a build with another debug keystore fails with a signature mismatch:
  # on the emulator only, uninstall it and install fresh.
  adb_ install -r "$apk" || {
    echo "install failed; uninstalling $PKG and retrying"
    adb_ uninstall "$PKG" >/dev/null || true
    adb_ install "$apk"
  }
  # Read the list first: `grep -q` in a pipeline SIGPIPEs the writer, and pipefail then fails the `if`.
  installed=$(adb_ shell pm list packages | tr -d '\r')
  if grep -qx 'package:com.paul.launcher' <<<"$installed"; then
    adb_ uninstall com.paul.launcher >/dev/null
    echo "uninstalled old com.paul.launcher"
  fi
  adb_ shell cmd package set-home-activity "$ACTIVITY"
  adb_ shell input keyevent KEYCODE_HOME
}

case "$cmd" in
  stop) stop ;;
  start)
    if running; then
      echo "emulator $SERIAL already running, skipping boot"
    else
      boot
    fi
    install_launcher
    echo "$SERIAL"
    ;;
esac
