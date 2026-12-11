#!/usr/bin/env bash
# Fails when a Gradle build log has a warning line: "WARNING:" (AGP, R8, Gradle) or "w: " (Kotlin).
# Usage: check-build-warnings.sh <log>. Prints the offending lines and exits 1; exits 0 on a clean log.
set -euo pipefail

if [ $# -ne 1 ]; then
    echo "usage: $0 <log>" >&2
    exit 2
fi

if grep -E '^(WARNING:|w: )' "$1"; then
    echo "build warnings found (see above); fix them at the source" >&2
    exit 1
fi
