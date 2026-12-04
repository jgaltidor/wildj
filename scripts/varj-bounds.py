#!/usr/bin/env python3
"""Writes VarJ's signature-only bounds for some types, as an oracle for wildj.

Runs `varj variance -v 3` (the varj/ submodule, built with
`cd varj && scripts/build.sh`) and keeps the bound lines its log prints for
the given types, such as

    boundsFromArgTypes(test.WList.add [arg 0]): Transform(-, +)

sorted, one per line. wildj's SignatureBounds prints the same lines
(Bound.varjLogLine), so the two can be compared line by line.

A line belongs to the type that declares it: the declaration itself for a
supertype or a class type parameter's bound (`varBounds(C [super type 0])`),
otherwise the declaration minus its member name. Members of an inner class
bound the enclosing type's parameters; list the inner class to keep them.

Usage: scripts/varj-bounds.py --jdk RT_JAR -o OUT SOURCE TYPE...
"""
import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VARJ = ROOT / "varj" / "build" / "install" / "varj" / "bin" / "varj"
LINE = re.compile(r"^\[[^\]]*INFO\]: ((?:boundsFromReturnType|boundsFromArgTypes|varBounds)\((.*?)(?: \[.*\])?\): .*)$")


def owner(decl, types):
    if decl in types:
        return decl
    return decl.rsplit(".", 1)[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--jdk", required=True, help="the class library, e.g. JDK 7's rt.jar")
    parser.add_argument("-o", "--output", required=True)
    parser.add_argument("source", help="a Java file or directory, or - for none")
    parser.add_argument("types", nargs="+")
    args = parser.parse_args()
    if not VARJ.exists():
        sys.exit(f"{VARJ} not found: build VarJ with: cd varj && scripts/build.sh")
    command = [str(VARJ), "variance", "-v", "3", "--nologcolor", "--bootclasspath", args.jdk, *args.types]
    if args.source != "-":
        command.append(args.source)
    log = subprocess.run(command, capture_output=True, text=True, check=True).stderr
    types = set(args.types)
    lines = sorted(m.group(1) for m in map(LINE.match, log.splitlines())
                   if m and owner(m.group(2), types) in types)
    Path(args.output).write_text("".join(line + "\n" for line in lines))
    print(f"{len(lines)} bounds -> {args.output}")


if __name__ == "__main__":
    main()
