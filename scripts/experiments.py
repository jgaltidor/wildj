#!/usr/bin/env python3
"""Whole runs of wildj on the paper's libraries, through VarJ's experiment
harness (varj/scripts/experiments.py).

  scripts/experiments.py run [--lib NAME ...] [--mode sig|bodies|rewrite ...] [--out DIR]
  scripts/experiments.py compare [--current DIR] [--baseline DIR] [--paper FILE] [--lib NAME ...]

`run` runs the `wildj` launcher (build/install/wildj/bin/wildj; it runs
`./gradlew installDist` first unless --no-build) on each library in
varj/experiments/libraries.json, as VarJ's harness runs VarJ: from varj/, so
paths in the outputs are the same; with JDK 7's rt.jar as the class library
(--jdk), source level 7, and the library's classpath. It writes VarJ's run
layout to DIR/<Library>/ (default DIR: build/experiments/current):
  sig.json, bodies.json          totals (wildj stats --json)
  sig.details.txt, ...           per type parameter and per declaration (wildj stats --details)
  rewrite-sig/, rewrite-bodies/  rewriteinfo.txt (wildj rewrite --log), wildj-edits.json
                                 (wildj rewrite --edits) and compile.json: the javac errors of
                                 the original and of the rewritten sources (VarJ's compile check)
  *.log                          console output
and DIR/run-info.json (wildj commit, class library, JDK).

`compare` is VarJ's `compare` on such a run: per library and mode, the paper's
metrics (paper -> VarJ's reference run -> wildj), then the per-item and rewrite
differences, and the compile check. The default baseline is VarJ's reference
run, varj/experiments/baseline-extendj/. Known, explained differences are in
docs/harness-differences.md.

Needs JDK 7's rt.jar (JDK7_RT, else varj/tools/fetch-jdk7-rt.sh downloads it),
a JDK 21+ for wildj (JAVA_HOME, else `java` on PATH), and a JDK 8 for the
compile check (JDK8_HOME or JAVA8_HOME, else `java` on PATH), as VarJ's
reference runs used.
"""
import argparse
import importlib.util
import os
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
VARJ = os.path.join(ROOT, "varj")
WILDJ = os.path.join(ROOT, "build", "install", "wildj", "bin", "wildj")


def varj_harness():
    """VarJ's scripts/experiments.py, as a module."""
    path = os.path.join(VARJ, "scripts", "experiments.py")
    if not os.path.isfile(path):
        sys.exit("%s not found: fetch the submodule with: git submodule update --init varj" % path)
    spec = importlib.util.spec_from_file_location("varj_experiments", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def javac_home():
    """The JDK for the compile check: JDK8_HOME, JAVA8_HOME, else VarJ's choice."""
    for var in ("JDK8_HOME", "JAVA8_HOME"):
        home = os.environ.get(var)
        if home and os.path.exists(os.path.join(home, "bin", "javac")):
            os.environ["JAVA8_HOME"] = home
            break
    return varj_harness().java_home()


def run(args):
    vh = varj_harness()
    config = vh.load_config()
    out = os.path.abspath(args.out)
    os.makedirs(out, exist_ok=True)
    if not args.no_build:
        subprocess.check_call([os.path.join(ROOT, "gradlew"), "-q", "installDist"], cwd=ROOT)
    if not os.path.isfile(WILDJ):
        sys.exit("%s not found: run ./gradlew installDist" % WILDJ)
    rt = vh.boot_classpath(config)
    if not rt:
        sys.exit("classLibrary %s isn't supported: wildj's runs use JDK 7's rt.jar" % config["classLibrary"])
    jdk = javac_home()
    shared = ":".join(os.path.join(VARJ, p) for p in config["sharedClasspath"])
    java = os.path.join(os.environ["JAVA_HOME"], "bin", "java") if os.environ.get("JAVA_HOME") \
        else shutil.which("java")

    vh.write_json(os.path.join(out, "run-info.json"), {
        "tool": "wildj (JDT)",
        "commit": git(["rev-parse", "HEAD"]),
        "dirty": bool(git(["status", "--porcelain", "--untracked-files=no"])),
        "classLibrary": config["classLibrary"],
        "jdk": subprocess.run([java, "-version"], capture_output=True, text=True).stderr.splitlines()[0],
        "javac": subprocess.run([os.path.join(jdk, "bin", "javac"), "-version"], capture_output=True,
                                text=True).stderr.strip(),
    })

    for lib in vh.selected_libraries(config, args.lib):
        name, src = lib["name"], lib["sources"]
        libout = os.path.join(out, name)
        os.makedirs(libout, exist_ok=True)
        classpath = shared if lib["sharedClasspath"] else ""
        common = ["--source", "7", "--jdk", rt] + (["-cp", classpath] if classpath else [])
        for mode in vh.MODES:
            flag = ["--bodies"] if mode == "bodies" else []
            if mode in args.mode:
                print("%s %s: wildj stats" % (name, mode), flush=True)
                wildj(["stats"] + common + flag + [
                    "--json", os.path.join(libout, mode + ".json"),
                    "--details", os.path.join(libout, mode + ".details.txt"), src],
                    os.path.join(libout, mode + ".log"))
            if "rewrite" in args.mode:
                print("%s %s: wildj rewrite, then compile" % (name, mode), flush=True)
                rdir = os.path.join(libout, "rewrite-" + mode)
                shutil.rmtree(rdir, ignore_errors=True)
                os.makedirs(rdir)
                wildj(["rewrite"] + common + flag + [
                    "-d", os.path.join(rdir, "sources"),
                    "--edits", os.path.join(rdir, "wildj-edits.json"),
                    "--log", os.path.join(rdir, "rewriteinfo.txt"), src],
                    os.path.join(rdir, "rewrite.log"))
                check = vh.compile_check(jdk, rt, classpath, os.path.join(VARJ, src),
                                         os.path.join(rdir, "sources"), lib.get("encoding", "UTF-8"))
                vh.write_json(os.path.join(rdir, "compile.json"), check)
                print("  %s: %d javac errors in the original, %d in the rewritten sources, %d new"
                      % ("PASS" if not check["newErrors"] else "FAIL", len(check["originalErrors"]),
                         len(check["rewrittenErrors"]), len(check["newErrors"])))
                if not args.keep_sources:
                    shutil.rmtree(os.path.join(rdir, "sources"))
    print("Results in %s" % out)


def wildj(args, log):
    # From varj/, as VarJ's harness runs VarJ, so paths in the outputs match.
    with open(log, "w") as f:
        rc = subprocess.call([WILDJ] + args, cwd=VARJ, stdout=f, stderr=subprocess.STDOUT)
    if rc != 0:
        sys.exit("wildj %s failed (exit %d); see %s" % (args[0], rc, log))


def git(args):
    return subprocess.run(["git"] + args, cwd=ROOT, capture_output=True, text=True).stdout.strip()


def compare(args):
    varj_harness().compare(args)


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("run", help="run wildj on the libraries")
    r.add_argument("--lib", nargs="*", help="library names (default: all available)")
    r.add_argument("--mode", nargs="*", default=["sig", "bodies", "rewrite"],
                   choices=["sig", "bodies", "rewrite"])
    r.add_argument("--out", default=os.path.join(ROOT, "build", "experiments", "current"))
    r.add_argument("--keep-sources", action="store_true", help="keep the rewritten sources")
    r.add_argument("--no-build", action="store_true", help="don't run ./gradlew installDist")
    c = sub.add_parser("compare", help="compare the paper, VarJ's reference run and a wildj run")
    c.add_argument("--current", default=os.path.join(ROOT, "build", "experiments", "current"))
    c.add_argument("--baseline", default=os.path.join(VARJ, "experiments", "baseline-extendj"))
    c.add_argument("--paper", default=os.path.join(VARJ, "experiments", "paper-oopsla2014.json"))
    c.add_argument("--lib", nargs="*")
    args = parser.parse_args()
    {"run": run, "compare": compare}[args.cmd](args)


if __name__ == "__main__":
    main()
