#!/usr/bin/env bash
# Emulator smoke test: build this tree's debug APK, boot the headless emulator, install,
# and check the launcher is the resumed activity, shows its own UI (home.png), and that a swipe up
# opens the app drawer with a "Settings" label (drawer.png), surviving KEYCODE_BACK.
# Run inside the devShell:  nix develop -c scripts/emulator-smoke.sh [--keep] [--tour] [--docs]
#
#   --keep   leave the emulator running afterwards (default: stop it on exit)
#   --tour   after the smoke checks, walk every screen with Settings > Theme on Light, then on Dark,
#            and save a PNG of each: build/emulator-tour/<light|dark>/<screen>.png (ends with TOUR OK)
#   --docs   after the smoke checks (and the tour, if asked), seed the demo layout scripts/docs-demo-settings.json
#            (an app box and a folder on Home) into the launcher's prefs, set Theme to Light, and save the six docs
#            screenshots docs/screenshots/{home,drawer,app-box,folder,search,settings}.png (ends with DOCS OK).
#            The emulator's own launcher.xml comes back on exit (or is removed again, if there was none), and Theme
#            goes back to Follow system.
#
# Holds an exclusive lock for the whole run so two worktrees never share the one emulator.
# Always headless; every adb call uses `-s emulator-5580`. Screenshots: build/emulator-smoke/home.png, drawer.png
set -euo pipefail

PORT=5580
SERIAL="emulator-$PORT"
PKG=io.github.caprapaul.drawerkin
ACTIVITY="$PKG/com.paul.launcher.MainActivity"
LOCK_WAIT=900
UI_TIMEOUT=60

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
LOCK="${XDG_STATE_HOME:-$HOME/.local/state}/project-launcher/emulator.lock"
OUT="$ROOT/build/emulator-smoke"
TOUR_OUT="$ROOT/build/emulator-tour"
DOCS_OUT="$ROOT/docs/screenshots"
DOCS_FIXTURE="$ROOT/scripts/docs-demo-settings.json"
PREFS=shared_prefs/launcher.xml

adb_() { adb -s "$SERIAL" "$@"; }
fail() { echo "SMOKE FAIL: $*" >&2; exit 1; }

keep=0
tour=0
docs=0
for arg in "$@"; do
  case "$arg" in
    --keep) keep=1 ;;
    --tour) tour=1 ;;
    --docs) docs=1 ;;
    *) echo "usage: scripts/emulator-smoke.sh [--keep] [--tour] [--docs]" >&2; exit 2 ;;
  esac
done

mkdir -p "$(dirname "$LOCK")" "$OUT"
exec 9>"$LOCK"
if ! flock -n 9; then
  echo "waiting for emulator lock $LOCK (held by another run, up to $((LOCK_WAIT / 60)) min)"
  flock -w "$LOCK_WAIT" 9 || fail "could not get emulator lock $LOCK within $((LOCK_WAIT / 60)) min"
fi
echo "got emulator lock"

# --docs state: set once the demo layout is about to replace the launcher's prefs, so any exit puts them back.
docs_seeded=0
docs_had_prefs=0
docs_backup=

# Whether the launcher's prefs file exists on the emulator (run-as reaches its private storage: the debug build is debuggable).
prefs_exist() { [ "$(adb_ shell "run-as $PKG sh -c 'test -f $PREFS && echo yes'" | tr -d '\r')" = yes ]; }

# Put the launcher's prefs back as --docs found them: the saved copy, or no file at all. The file changes first and the
# app is force-stopped after: Android restarts the home app at once, and one restarted before the change would keep the
# demo layout in memory and save it over the file again.
restore_prefs() {
  [ "$docs_seeded" = 1 ] || return 0
  docs_seeded=0
  if [ "$docs_had_prefs" = 1 ]; then
    adb_ shell "run-as $PKG sh -c 'cat > $PREFS'" <"$docs_backup"
  else
    adb_ shell "run-as $PKG rm -f $PREFS"
  fi
  adb_ shell am force-stop "$PKG"
  [ "$keep" = 0 ] || adb_ shell input keyevent KEYCODE_HOME
}

cleanup() {
  restore_prefs || true
  [ -z "$docs_backup" ] || rm -f "$docs_backup"
  if [ "$keep" = 0 ]; then
    "$ROOT/scripts/emulator.sh" stop 9>&- || true
  else
    echo "--keep: emulator $SERIAL left running (stop: scripts/emulator.sh stop)"
  fi
}
trap cleanup EXIT

# Children (adb server, emulator, gradle daemon) outlive this script: keep them off the lock fd,
# or they would hold the lock after we exit.
adb start-server 9>&-
cd "$ROOT"
./gradlew assembleDebug 9>&-
"$ROOT/scripts/emulator.sh" 9>&-

check_resumed() {
  local resumed=
  for ((i = 0; i < 15; i++)); do
    resumed=$(adb_ shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' || true)
    case "$resumed" in *"$ACTIVITY"*) break ;; esac
    sleep 2
  done
  case "$resumed" in
    *"$ACTIVITY"*) echo "resumed: $ACTIVITY" ;;
    *) fail "$ACTIVITY is not the resumed activity (got: ${resumed:-nothing})" ;;
  esac
}

# Poll the UI hierarchy until it matches the grep pattern, or fail with the given message.
wait_ui() {
  local pattern=$1 msg=$2 start=$SECONDS
  until adb_ shell "rm -f /sdcard/smoke-ui.xml; uiautomator dump /sdcard/smoke-ui.xml >/dev/null 2>&1; cat /sdcard/smoke-ui.xml" 2>/dev/null | grep -q "$pattern"; do
    ((SECONDS - start > UI_TIMEOUT)) && fail "$msg"
    sleep 2
  done
}

# Save a screenshot to the given .png path.
screenshot() {
  adb_ exec-out screencap -p >"$1"
  [ -s "$1" ] || fail "empty screenshot $1"
  echo "screenshot: $1"
}

check_resumed

wait_ui "package=\"$PKG\"" "launcher UI not loaded: no node from $PKG within ${UI_TIMEOUT}s"
echo "launcher UI loaded"
screenshot "$OUT/home.png"

size=$(adb_ shell wm size | tr -d '\r')
line=$(grep 'Override size' <<<"$size" || grep 'Physical size' <<<"$size" || true)
dims=$(grep -oE '[0-9]+x[0-9]+' <<<"$line" | head -n1 || true)
[ -n "$dims" ] || fail "cannot read screen size from: $size"
W=${dims%x*}
H=${dims#*x}
adb_ shell input swipe $((W / 2)) $((H * 80 / 100)) $((W / 2)) $((H * 25 / 100)) 300

wait_ui 'text="Settings"' "drawer not loaded: no \"Settings\" label within ${UI_TIMEOUT}s after swipe up"
echo "drawer loaded (found \"Settings\")"
screenshot "$OUT/drawer.png"

adb_ shell input keyevent KEYCODE_BACK
check_resumed
echo "SMOKE OK"

# ---- --tour: a screenshot of every screen, in Light and then Dark ----

# The UI hierarchy as one node per line.
dump_nodes() {
  adb_ shell "rm -f /sdcard/smoke-ui.xml; uiautomator dump /sdcard/smoke-ui.xml >/dev/null 2>&1; cat /sdcard/smoke-ui.xml" 2>/dev/null | grep -oE '<node [^>]*>' || true
}

# Print "x y", the centre of the first node whose text or content description is exactly $1, waiting for it to
# show up; fail naming the current screen if it does not.
node_center() {
  local label=$1 start=$SECONDS bounds
  while :; do
    bounds=$(dump_nodes | grep -E " (text|content-desc)=\"$label\" " |
      sed -nE 's/.* bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/p' | head -n1)
    if [ -n "$bounds" ]; then
      read -r x1 y1 x2 y2 <<<"$bounds"
      echo "$(((x1 + x2) / 2)) $(((y1 + y2) / 2))"
      return
    fi
    ((SECONDS - start > UI_TIMEOUT)) && fail "tour screen $screen: no \"$label\" within ${UI_TIMEOUT}s"
    sleep 1
  done
}

# node_center runs in a subshell, where fail only ends the subshell: stop the script too.
tap_text() {
  local xy x y
  xy=$(node_center "$1") || exit 1
  read -r x y <<<"$xy"
  adb_ shell input tap "$x" "$y"
  sleep 1
}

long_press() { adb_ shell input swipe "$1" "$2" "$1" "$2" 800; }

long_press_text() {
  local xy x y
  xy=$(node_center "$1") || exit 1
  read -r x y <<<"$xy"
  long_press "$x" "$y"
}

# Home is showing: MainActivity is the resumed activity (the Settings app has the same package, and "Launcher
# settings" is also an app label in All apps), and none of the other screens' marks (back arrow, edit mode, the
# long-press menus) are on screen.
is_home() {
  local nodes
  case "$(adb_ shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' || true)" in
    *"$ACTIVITY"*) ;;
    *) return 1 ;;
  esac
  nodes=$(dump_nodes)
  grep -q "package=\"$PKG\"" <<<"$nodes" &&
    ! grep -qE ' (text|content-desc)="(Back|Editing layout|Edit layout|Launcher settings|App info)" ' <<<"$nodes"
}

# Press KEYCODE_BACK until Home is showing again, so every screen starts from the same state.
back_home() {
  local i
  for ((i = 0; i < 8; i++)); do
    if is_home; then
      check_resumed
      return
    fi
    adb_ shell input keyevent KEYCODE_BACK
    sleep 1
  done
  fail "tour screen $screen: Back did not return to Home"
}

# Shoot the current screen as <theme>/<screen>.png.
snap() {
  sleep 1.5
  mkdir -p "$TOUR_OUT/$theme"
  screenshot "$TOUR_OUT/$theme/$screen.png"
  tour_files+=("$TOUR_OUT/$theme/$screen.png")
}

# Shoot the current screen, then return to Home.
shoot() {
  snap
  back_home
}

tour_wait() { wait_ui "$1" "tour screen $screen: no $1 within ${UI_TIMEOUT}s"; }

# An empty spot on Home: the saved Home layout varies (icons can sit anywhere), so look at where the labelled
# nodes (icons, search bar) are and long-press the first point of a grid that is at least $pad px clear of them.
long_press_home() {
  local xy x y pad=$((W / 8))
  xy=$(dump_nodes | { grep -E " (text|content-desc)=\"[^\"]+\" " || true; } |
    sed -nE 's/.* bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/p' |
    awk -v W="$W" -v H="$H" -v pad="$pad" '
      { x1[NR] = $1; y1[NR] = $2; x2[NR] = $3; y2[NR] = $4 }
      END {
        for (fy = 30; fy <= 85; fy += 5) for (fx = 25; fx <= 75; fx += 25) {
          x = W * fx / 100; y = H * fy / 100; free = 1
          for (i = 1; i <= NR; i++)
            if (x >= x1[i] - pad && x <= x2[i] + pad && y >= y1[i] - pad && y <= y2[i] + pad) { free = 0; break }
          if (free) { printf "%d %d\n", x, y; exit }
        }
      }')
  [ -n "$xy" ] || fail "tour screen $screen: no empty spot on Home to long-press"
  read -r x y <<<"$xy"
  long_press "$x" "$y"
  sleep 1
}

open_apps() {
  adb_ shell input swipe $((W / 2)) $((H * 80 / 100)) $((W / 2)) $((H * 25 / 100)) 300
  tour_wait 'text="Settings"'
}

# Home's long-press menu leads to the launcher's Settings app (the drawer's "Settings" app is Android's).
open_settings() {
  long_press_home
  tap_text "Launcher settings"
  tour_wait 'text="Backup"'
}

# Settings > Theme, with the tile labelled $1 chosen.
choose_theme() {
  screen=settings-theme
  open_settings
  tap_text "Theme"
  tap_text "$1"
  back_home
}

tour_screens() {
  screen=home
  shoot

  screen=home-menu
  long_press_home
  tour_wait 'text="Edit layout"'
  shoot

  screen=app-menu
  open_apps
  long_press_text "Settings"
  tour_wait 'text="App info"'
  shoot

  screen=edit-mode
  long_press_home
  tap_text "Edit layout"
  tour_wait 'text="Editing layout"'
  snap
  tap_text "Done"
  back_home

  screen=apps
  open_apps
  shoot

  screen=settings
  open_settings
  shoot

  screen=settings-drawers
  open_settings
  tap_text "Drawers"
  tour_wait 'content-desc="Open Home"'
  shoot

  screen=settings-drawer-home
  open_settings
  tap_text "Drawers"
  tap_text "Home"
  tour_wait 'text="Gestures"'
  shoot

  screen=settings-groups
  open_settings
  tap_text "Groups"
  tour_wait 'content-desc="New group"'
  shoot

  screen=settings-theme
  open_settings
  tap_text "Theme"
  tour_wait 'text="Follow system"'
  shoot

  screen=settings-backup
  open_settings
  tap_text "Backup"
  tour_wait 'text="Export settings"'
  shoot
}

if [ "$tour" = 1 ]; then
  rm -rf "$TOUR_OUT"
  tour_files=()
  screen=start
  back_home
  for theme in light dark; do
    echo "tour: $theme"
    choose_theme "${theme^}"
    tour_screens
  done
  theme=
  choose_theme "Follow system"
  echo "TOUR OK"
  printf '%s\n' "${tour_files[@]}"
fi

# ---- --docs: the six screenshots for README.md and the user guide pages in docs/guide/, on the demo layout in Light ----

# Install the demo layout as the launcher's prefs, keeping what was there to put back, then start the launcher on it.
seed_demo() {
  [ -s "$DOCS_FIXTURE" ] || fail "docs: demo layout $DOCS_FIXTURE is missing or empty"
  local json
  # The one settings string, XML-escaped, on a single line.
  json=$(tr -d '\n' <"$DOCS_FIXTURE" | sed -e 's/&/\&amp;/g' -e 's/</\&lt;/g' -e 's/>/\&gt;/g' -e 's/"/\&quot;/g' -e "s/'/\&apos;/g")
  docs_backup=$(mktemp)
  if prefs_exist; then
    adb_ exec-out "run-as $PKG cat $PREFS" >"$docs_backup"
    docs_had_prefs=1
  fi
  docs_seeded=1
  printf "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"settings\">%s</string>\n</map>\n" "$json" |
    adb_ shell "run-as $PKG sh -c 'mkdir -p shared_prefs; cat > $PREFS'"
  # The restarted app (Android brings the home app back by itself) reads the demo layout.
  adb_ shell am force-stop "$PKG"
  adb_ shell input keyevent KEYCODE_HOME
  check_resumed
  wait_ui "package=\"$PKG\"" "docs: launcher UI not loaded on the demo layout within ${UI_TIMEOUT}s"
}

# Shoot the current screen as docs/screenshots/<name>.png.
docs_snap() {
  sleep 3
  mkdir -p "$DOCS_OUT"
  screenshot "$DOCS_OUT/$1.png"
  docs_files+=("$DOCS_OUT/$1.png")
}

# Fail naming the current screen unless every label given shows up on it.
expect_nodes() {
  local label
  for label in "$@"; do
    node_center "$label" >/dev/null || exit 1
  done
}

docs_screens() {
  screen=docs-seed
  seed_demo
  back_home
  choose_theme Light

  screen=docs-home
  expect_nodes Everyday Media
  docs_snap home

  # The app box in focus: its long-press menu is up, its apps still showing behind it (the menu's window is the only one
  # the UI dump lists, so the apps are checked before the press). Pressed on the box's empty second row, right of its
  # apps, so the menu covers none of them.
  screen=docs-app-box
  expect_nodes Clock Calendar Messaging
  read -r x y <<<"$(node_center Everyday)"
  long_press $((W * 55 / 100)) $((y + H * 14 / 100))
  tour_wait 'text="App box settings"'
  docs_snap app-box
  back_home

  screen=docs-folder
  tap_text Media
  expect_nodes Gallery Camera Files
  docs_snap folder
  back_home

  screen=docs-drawer
  open_apps
  expect_nodes Calendar Phone
  docs_snap drawer
  back_home

  # "c" matches Calendar, Camera, Clock and Contacts; the "Search with" strip only shows once something is typed.
  screen=docs-search
  open_apps
  tap_text "Search apps"
  adb_ shell input text c
  tour_wait 'text="Search with"'
  expect_nodes Calendar Camera Clock Contacts
  docs_snap search
  back_home

  screen=docs-settings
  open_settings
  docs_snap settings
  back_home

  screen=docs-theme
  choose_theme "Follow system"
  restore_prefs
  sleep 2 # the restarted app must not have written its settings back
  if [ "$docs_had_prefs" = 0 ]; then
    ! prefs_exist || fail "docs: the launcher's prefs were not removed again"
  else
    cmp -s <(adb_ exec-out "run-as $PKG cat $PREFS") "$docs_backup" || fail "docs: the launcher's prefs were not restored"
  fi
}

if [ "$docs" = 1 ]; then
  docs_files=()
  theme=
  screen=start
  back_home
  docs_screens
  for f in "${docs_files[@]}"; do
    [ -s "$f" ] || fail "docs: $f is missing or empty"
  done
  echo "DOCS OK"
  printf '%s\n' "${docs_files[@]}"
fi
