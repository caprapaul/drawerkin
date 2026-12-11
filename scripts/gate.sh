#!/usr/bin/env bash
# Gate for implementer runs: debug and release build (R8 included), lint, unit tests, a build-warning
# check, every scripts/*-test.sh, then the whitespace check, in the current directory. Exits 0 only
# when every step passes.
# --rerun makes R8 run even when the build cache holds its output, so its warnings always show.
set -euo pipefail

log=$(mktemp)
trap 'rm -f "$log"' EXIT

nix develop -c ./gradlew --console=plain assembleDebug lintDebug testDebugUnitTest assembleRelease :app:minifyReleaseWithR8 --rerun 2>&1 | tee "$log"
scripts/check-build-warnings.sh "$log"
for t in scripts/*-test.sh; do
    [ -e "$t" ] || continue
    "$t"
done
git add -N .
git diff --check
