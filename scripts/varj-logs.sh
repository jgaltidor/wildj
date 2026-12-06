#!/usr/bin/env bash
# Writes VarJ's rewrite log for some sources, as an oracle for
# `wildj rewrite --log`.
#
# Runs VarJ's RewriteAllSources (the varj/ submodule, built with
# `cd varj && scripts/build.sh`) on SOURCE against RT_JAR, from the wildj
# checkout's root so the paths in the log are relative to it, and writes its
# log (RewriteAllSources -m) to OUT, its lines sorted and without duplicates
# (VarJ lists a type shared by variables declared together once per variable).
# Options after OUT go to RewriteAllSources too: with --bodies, VarJ also
# analyzes method bodies, as `wildj rewrite --bodies` does.
#
# Usage: scripts/varj-logs.sh RT_JAR SOURCE OUT [--bodies]
set -euo pipefail

if [ $# -lt 3 ]; then
  sed -n '2,/^set /p' "$0" | sed '$d' | sed 's/^# \{0,1\}//'
  exit 2
fi
ROOT=$(cd "$(dirname "$0")/.." && pwd)
LIB=$ROOT/varj/build/install/varj/lib
if [ ! -d "$LIB" ]; then
  echo "$LIB not found: build VarJ with: cd varj && scripts/build.sh" >&2
  exit 1
fi
rt=$1 src=$2 out=$3
shift 3
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
(cd "$ROOT" && java -cp "$LIB/*" ui.RewriteAllSources "$@" -j -bootclasspath -j "$rt" -d "$tmp/out" \
  -m "$tmp/log.txt" "$src") > "$tmp/console" 2>&1 || { cat "$tmp/console" >&2; exit 1; }
LC_ALL=C sort -u "$tmp/log.txt" > "$out"
echo "$(grep -vc '|-1|-1|-1|-1|' "$out" | tr -d ' ') edits -> $out"
