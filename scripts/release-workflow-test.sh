#!/usr/bin/env bash
# Checks .github/workflows/release.yml: actionlint (with shellcheck on the run: blocks) and greps for
# the tag trigger, the write permission and SHA-pinned actions. Prints ok/FAIL per check and exits 1 on
# any failure.
set -uo pipefail

cd "$(dirname "$0")/.."
wf=.github/workflows/release.yml
failures=0

pass() { echo "ok   $1"; }
fail() {
    echo "FAIL $1"
    failures=$((failures + 1))
}
# check <name> <command...>: one assertion.
check() {
    local name=$1
    shift
    if "$@"; then pass "$name"; else fail "$name"; fi
}
unpinned() {
    local bad
    bad=$(grep -E '^\s*(-\s+)?uses:' "$wf" | grep -vE 'uses:\s+\S+@[0-9a-f]{40}(\s|$)')
    [ -z "$bad" ] && return 0
    printf '     not pinned to a SHA:\n%s\n' "$bad"
    return 1
}

check "actionlint" nix run nixpkgs#actionlint -- "$wf"
check "triggers on v* tags" bash -c "grep -qE \"^\s+tags:\s*\['v\*'\]\" '$wf'"
check "permissions contents: write" grep -qE '^\s+contents: write$' "$wf"
check "every uses: is pinned to a 40-hex SHA" unpinned
check "at least one uses: line" grep -qE '^\s*(-\s+)?uses:' "$wf"

[ "$failures" -eq 0 ]
