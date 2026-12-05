#!/usr/bin/env bash
# Writes VarJ's stats for some sources, as an oracle for `wildj stats`.
#
# Runs VarJ's InferStats (the varj/ submodule, built with
# `cd varj && scripts/build.sh`) on SOURCE against RT_JAR, and writes its
# totals to OUT.json (InferStats --json) and its per-item lines to
# OUT.details.txt (InferStats --details), the formats of `wildj stats --json`
# and `--details`. Options after SOURCE go to InferStats too: with --bodies,
# VarJ also analyzes method bodies, as `wildj stats --bodies` does.
#
# Usage: scripts/varj-stats.sh RT_JAR SOURCE OUT [--bodies]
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
java -cp "$LIB/*" ui.InferStats "$@" -j -bootclasspath -j "$rt" --texout "$tmp/stats.tex" \
  --json "$out.json" --details "$out.details.txt" "$src:Total" > "$tmp/log" 2>&1 \
  || { cat "$tmp/log" >&2; exit 1; }
echo "$(wc -l < "$out.details.txt" | tr -d ' ') per-item lines -> $out.details.txt, totals -> $out.json"
