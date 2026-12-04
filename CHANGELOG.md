# Changelog

All notable changes to wildj are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added
- Gradle build on a JDK 21 toolchain with Eclipse JDT Core, JCommander and JUnit.
- The `wildj` command's interface, modeled on VarJ's without ExtendJ's options: `wildj [rewrite] PATH...` writes rewritten copies to `wildj-out/` with the edits as JSON (`-d`, `-n`, `--force`, `--edits`, `--only`, `--exclude`), and `wildj variance TYPE... [PATH...]` prints each type parameter's variance. Both take `-cp`, `--source`, `--jdk` (a JDK home or a jar such as JDK 7's `rt.jar`), `--bodies`, `--all-private` and `-v`. The analysis isn't ported yet: no rewrites, and variances print as `?`.
- A frontend-independent API (`io.github.jgaltidor.wildj.api`): requests, edits as data, variances; and its JDT implementation, which parses with bindings, reports compile errors and looks up types.
- `wildj signatures` (temporary): prints the signature of each method declared in Java sources, from JDT bindings (`--source`, `-cp`, `--jdk`).
- Devcontainer with JDK 21, JDK 8, JDK 7's `rt.jar`, Python 3, Claude Code and `gh`.
- VarJ as the `varj/` git submodule (pinned to `v1.0.0`), the reference for cross-checks.
- Apache License 2.0 (`LICENSE`).
- Signature-only constraint generation on JDT (`jdt/SignatureBounds`, the variance-expression model in `variance/`): VarJ's bounds, line for line, checked against oracles from VarJ's log (`scripts/varj-bounds.py`).
- `DEVELOPMENT.md` (the build, the code, how the analysis and the command line work, the tests) and `docs/jdt-lessons.md` (lessons learned).
- CI (`.github/workflows/test.yml`): `./gradlew build`, with JDK 7's `rt.jar` fetched so its tests run, and a smoke test of the `wildj` launcher, on pull requests and pushes to `main`.
