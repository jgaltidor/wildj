#!/usr/bin/env bash
# Writes VarJ's inferred variances for some types, as an oracle for wildj.
#
# Runs `varj variance` (the varj/ submodule, built with
# `cd varj && scripts/build.sh`) on the types listed in TYPES_FILE (one per
# line), with the sources given, if any, and writes its output to OUT.
# `wildj variance` prints the same format, so the two can be compared with
# diff. Options after OUT go to VarJ too: with --bodies, VarJ also analyzes
# method bodies, as `wildj variance --bodies` does.
#
# Usage: scripts/varj-variances.sh RT_JAR TYPES_FILE OUT [--bodies] [SOURCE...]
#
# To list every class in a jar's java.* packages (nested ones with dots,
# without anonymous and local classes), as the JDK 7 oracle does:
#   unzip -Z1 RT_JAR | grep '^java/.*\.class$' | sed 's/\.class$//' \
#     | grep -v '\$[0-9]' | tr '/$' '..' | LC_ALL=C sort > TYPES_FILE
set -euo pipefail

if [ $# -lt 3 ]; then
  sed -n '2,/^set /p' "$0" | sed '$d' | sed 's/^# \{0,1\}//'
  exit 2
fi
ROOT=$(cd "$(dirname "$0")/.." && pwd)
VARJ=$ROOT/varj/build/install/varj/bin/varj
if [ ! -x "$VARJ" ]; then
  echo "$VARJ not found: build VarJ with: cd varj && scripts/build.sh" >&2
  exit 1
fi
rt=$1 types=$2 out=$3
shift 3
# shellcheck disable=SC2046
"$VARJ" variance --bootclasspath "$rt" $(cat "$types") "$@" > "$out"
echo "$(wc -l < "$out" | tr -d ' ') lines -> $out"
