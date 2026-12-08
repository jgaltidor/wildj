#!/usr/bin/env bash
# Fails if a JUnit XML report in DIR records a skipped test, or if DIR has
# no reports. CI uses it after each test task: wildj's tests skip when
# JDK7_RT, JDK8_HOME or the Java 8+ libraries are missing, and in CI a skip
# means a setup problem, not a pass.
#
# Usage: scripts/check-no-skipped-tests.sh DIR
set -euo pipefail

dir=${1:?usage: $0 DIR}
shopt -s nullglob
reports=("$dir"/TEST-*.xml)
if [ ${#reports[@]} -eq 0 ]; then
    echo "no test reports in $dir" >&2
    exit 1
fi
tests=0
skipped=0
for r in "${reports[@]}"; do
    header=$(grep -m1 -o '<testsuite [^>]*>' "$r")
    t=$(sed -n 's/.* tests="\([0-9]*\)".*/\1/p' <<<"$header")
    s=$(sed -n 's/.* skipped="\([0-9]*\)".*/\1/p' <<<"$header")
    tests=$((tests + t))
    skipped=$((skipped + s))
    if [ "$s" -gt 0 ]; then
        echo "$(basename "$r"): $s skipped" >&2
    fi
done
echo "$tests tests, $skipped skipped"
[ "$skipped" -eq 0 ]
