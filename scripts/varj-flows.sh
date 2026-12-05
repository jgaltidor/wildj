#!/usr/bin/env bash
# Writes VarJ's influence graph for a library (signature analysis), as an
# oracle for wildj's: each declaration with a parameterized type, whether it's
# useful and how many nodes it reaches, the edges of every node reachable
# from them, the calls ExtendJ can't resolve, and the calls whose choice among
# equally specific abstract methods it fixes, since ExtendJ's choice changes
# from run to run (scripts/varj-flows/VarjFlows.java).
#
# Builds VarjFlows against the varj/ submodule's jars (build VarJ first:
# `cd varj && scripts/build.sh`) and runs it like the experiment harness runs
# InferStats, with the sources and classpath from varj/experiments/libraries.json.
#
# Usage: scripts/varj-flows.sh RT_JAR LIBRARY OUT
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RT="$1"; LIB="$2"; OUT="$3"
LIBJARS="$ROOT/varj/build/install/varj/lib"
[ -d "$LIBJARS" ] || { echo "Build VarJ first: cd varj && scripts/build.sh" >&2; exit 1; }
CLASSES="$ROOT/build/varj-flows"
mkdir -p "$CLASSES"
javac -nowarn -d "$CLASSES" -cp "$LIBJARS/*" "$ROOT/scripts/varj-flows/VarjFlows.java"
read -r SRC CP < <(python3 - "$ROOT/varj" "$LIB" <<'PY'
import json, os, sys
root, name = sys.argv[1], sys.argv[2]
cfg = json.load(open(os.path.join(root, "experiments", "libraries.json")))
libs = {l["name"]: l for l in cfg["libraries"]}
lib = libs[name]
cp = ":".join(os.path.join(root, p) for p in cfg.get("sharedClasspath", [])) if lib.get("sharedClasspath") else "-"
print(os.path.join(root, lib["sources"]), cp)
PY
)
ARGS=(-j -bootclasspath -j "$RT")
[ "$CP" = "-" ] || ARGS+=(-j -classpath -j "$CP")
java -Xss16m -cp "$CLASSES:$LIBJARS/*" org.extendj.ast.VarjFlows "${ARGS[@]}" -o "$OUT" "$SRC"
