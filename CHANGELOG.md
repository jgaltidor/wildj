# Changelog

All notable changes to wildj are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added
- Gradle build on a JDK 21 toolchain with Eclipse JDT Core, JCommander and JUnit.
- The `wildj` command's interface, modeled on VarJ's without ExtendJ's options: `wildj [rewrite] PATH...` writes rewritten copies to `wildj-out/` with the edits as JSON (`-d`, `-n`, `--force`, `--edits`, `--only`, `--exclude`), and `wildj variance TYPE... [PATH...]` prints each type parameter's variance. Both take `-cp`, `--source`, `--jdk` (a JDK home or a jar such as JDK 7's `rt.jar`), `--bodies`, `--all-private` and `-v`.
- A frontend-independent API (`io.github.jgaltidor.wildj.api`): requests, edits as data, variances; and its JDT implementation, which parses with bindings, reports compile errors and looks up types.
- Devcontainer with JDK 21, JDK 8, JDK 7's `rt.jar`, Python 3, Claude Code and `gh`.
- VarJ as the `varj/` git submodule (pinned to `v1.0.0`), the reference for cross-checks.
- Apache License 2.0 (`LICENSE`).
- Signature-only constraint generation on JDT (`jdt/SignatureBounds`, the variance-expression model in `variance/`): VarJ's bounds, line for line, checked against oracles from VarJ's log (`scripts/varj-bounds.py`).
- Variance inference from signatures: the lattice operators (`api/Variance`), the worklist solver (`variance/Solver`) and the transitive constraint system (`jdt/ConstraintSystem`). `wildj variance` prints real variances, in VarJ's format: identical to `varj variance` on VarJ's unit tests and on every class in JDK 7's and JDK 8's `java.*` packages (`scripts/varj-variances.sh` makes the oracles).
- The declarations a rewrite can change and their generalized types (Phase 4a: `jdt/Declarations`, `rewrite/TypeTemplate`, `JdtAnalyzer.candidates`), with VarJ's per-item IDs. They match VarJ's reference runs on the paper's five libraries, with one explained difference (`src/test/resources/oracle/candidates-differences.tsv`). The comparison found an unsound rule in VarJ (uses of a nested class's private members from enclosing classes were ignored; `src/test/resources/inputs/privatethis/`), which was fixed there.
- The `varj/` submodule moves to the retagged VarJ `v1.0.0`, which includes that fix.
- The influence graph (Phase 4b: `influence/InfluenceGraph`, `jdt/InfluenceEdges`): the flows between declarations, override links, usefulness and reachability, as in VarJ's influence analysis. It matches VarJ's graph on the paper's five libraries (`InfluenceOracleTest`, oracles from `scripts/varj-flows.sh`). The differences are explained in `src/test/resources/oracle/flows-differences.tsv`, except one edge that is listed there and still to explain. `JdtAnalyzer.candidates` returns the graph, and each `Declaration` names its node.
- Signature-only rewriting (Phase 4c): `wildj rewrite` now rewrites. The rewrite check (`rewrite/Rewrites`, `rewrite/SafetyFacts`): class-library declarations, generic method type parameters that would become `?`, an instance method's type-variable returns and parameters, varargs parameters, conditional-expression branches, unresolved calls, `--exclude`; and the overload rule for methods and constructors (`jdt/Overloads`). A declaration is rewritten if it and everything it reaches pass the check. Each edit has an explanation. On the paper's five libraries wildj makes VarJ's edits and finds VarJ's rewritable declarations, except for the differences explained in `src/test/resources/oracle/rewrite-differences.tsv` (`RewriteOracleTest`). The rewritten libraries and VarJ's reduced unsafe-rewrite examples compile with JDK 8's javac with no new errors (`CompileCheckTest`).
- Variables declared together keep their shared type unless all of them can change. VarJ rewrites it when one of them can.
- The comparison found an unsound rule in VarJ: its overload rule never sees a varargs method as varargs, so a fixed-arity method can be generalized past a varargs overload and take over its calls (`DEVELOPMENT.md`, "The rewrite check and the edits"). wildj applies the rule as specified.
- `DEVELOPMENT.md` (the build, the code, how the analysis and the command line work, the tests) and `docs/jdt-lessons.md` (lessons learned).
- CI (`.github/workflows/test.yml`): `./gradlew build`, with JDK 7's `rt.jar` fetched and JDK 8 installed so their tests run, and a smoke test of the `wildj` launcher, on pull requests and pushes to `main`.
