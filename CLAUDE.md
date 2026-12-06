# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

`wildj`: a reimplementation of VarJ's analysis on Eclipse JDT, so it handles current Java. VarJ infers the definition-site variance of Java generic type parameters and rewrites sources to add or generalize use-site wildcards (`? extends`/`? super`). It is the research artifact for the OOPSLA 2014 paper *Refactoring Java Generics by Inferring Wildcards, In Practice*. VarJ is built on ExtendJ, which stops at Java 11.

The plan has a library and CLI here, and IDE plugins in a separate private repo, `wildj-ide` (`../wildj-ide`; Eclipse first, then VS Code through jdt.ls).

**Status:** setup done (a Gradle build with JDT, a devcontainer, VarJ as a submodule); Phases 1 (the command-line interface), 2 (the JDT spike, signature bounds equal to VarJ's) and 3 (the solver: `wildj variance` prints the same as `varj variance`) are done; Phase 4, signature-only rewriting, was reordered to include the influence analysis and is split into 4a (the new types, done), 4b (the influence graph, done) and 4c (the safety rules and the edits, done: `wildj rewrite` makes VarJ's signature-only edits); Phase 5, method-body analysis, is done: 5a (use-site variables and body constraints: `wildj variance --bodies` prints the same as `varj variance --bodies`) and 5b (rewriting with `--bodies`: `wildj rewrite --bodies` makes VarJ's `--bodies` edits); Phase 6, stats and the cross-check with VarJ's harness, is done: 6a (`wildj stats`: its JSON and per-item lines match VarJ's reference runs) and 6b (whole runs through VarJ's `experiments.py compare`: `scripts/experiments.py`, `wildj rewrite --log`; the differences are explained in `docs/harness-differences.md`). **Scope (corrected 2026-12-05): wildj, like VarJ, refactors the features of Java 7 and older well**; it reads newer source, but has no rules for Java 8+ features. Reordered 2026-12-05: the IDE plugin comes before any newer Java, to learn what an IDE needs first. Phase 7, what the plugin needs, is in progress: 7a (an OSGi bundle with bnd, published to Maven local: `./gradlew publishToMavenLocal`; `resolveBundle` checks it resolves in Equinox) is done; next are 7b (an API for JDT `CompilationUnit`s with bindings, with cancellation and progress) and 7c (conservative rules that give up rewrites involving Java 8–11 features: lambdas, method references, `var`, Java 8 inference); then Phase 8, precise rules for Java 8–11 features, and Phase 9, Java 12+ (`docs/roadmap.md`, "Repo 2", "Phases"). The plugin is `jgaltidor/wildj-ide` (private, `../wildj-ide`), with its own roadmap.

## Layout and commands

- `src/main/java/io/github/jgaltidor/wildj/`: `api/` (the frontend-independent API: `AnalysisRequest`, `Analyzer`, `Edit`, `Variance`; no JDT imports), `variance/` (`VExpr`, `Bound`: the variance-expression model in VarJ's notation; `Solver`: the worklist solver; no JDT imports), `jdt/` (`JdtAnalyzer`: standalone JDT `ASTParser` with bindings; `ClassLibrary`: resolves `--jdk`; `SignatureBounds`: the signature-only rules; `ConstraintSystem`: the bounds of the requested types and every generic type they mention; `PrivateThisUses`), `rewrite/` (`Declaration`, `TypeTemplate`: declarations with parameterized types, VarJ's IDs, and their generalized types; no JDT imports), `jdt/Declarations` (finds them), `influence/` (`InfluenceGraph`: nodes, conditional edges, usefulness, reachability; no JDT imports), `jdt/InfluenceEdges` (builds it, and collects the `rewrite/SafetyFacts`), `rewrite/Rewrites` (the rewrite check, rewritability, the rewrites; no JDT imports), `jdt/Overloads` (the overload rule), `stats/` (`TypeShape`, `StatsFacts`, `StatsCollector`: VarJ's stats and per-item lines; no JDT imports; `api/Stats` is the result), `cli/` (the `wildj` command, JCommander: `Main` dispatches, `rewrite` is the default command). Tests in `src/test/java/`, inputs in `src/test/resources/inputs/`, VarJ oracles in `src/test/resources/oracle/` (`varj-bounds/` from `scripts/varj-bounds.py`, `varj-variances/` from `scripts/varj-variances.sh`, `varj-flows/` from `scripts/varj-flows.sh`, `varj-stats/` from `scripts/varj-stats.sh`, `varj-logs/` from `scripts/varj-logs.sh`; all need VarJ built in `varj/`); `CandidatesOracleTest` compares with VarJ's reference runs in `varj/experiments/baseline-extendj/` directly, and explained differences go in `oracle/candidates-differences.tsv` (`InfluenceOracleTest`'s in `oracle/flows-differences.tsv`, `RewriteOracleTest`'s in `oracle/rewrite-differences.tsv`, `StatsOracleTest`'s in `oracle/stats-differences.tsv`). `scripts/experiments.py run|compare` runs the `wildj` command on the five libraries and compares the run with VarJ's reference through VarJ's harness (about 2 minutes, `JDK7_RT` and a JDK 8; explained differences in `docs/harness-differences.md`). `CompileCheckTest` compiles the rewritten sources with JDK 8's javac (`JDK8_HOME`, or the devcontainer's `JAVA8_HOME`) and needs no new errors. `DEVELOPMENT.md` documents the build, the code, how the rules work and the tests; `docs/jdt-lessons.md` the lessons learned (add to it). JDT bindings must be used inside `createASTs`'s callbacks: constraint generation runs there, solving after.
- `./gradlew build` (compile, the fast tests and `resolveBundle`, seconds; what CI runs), `./gradlew publishToMavenLocal` (the OSGi bundle `io.github.jgaltidor:wildj` for `wildj-ide`; its manifest's bnd instructions are on the `jar` task), `./gradlew libraryTest` (the tests tagged `libraries`, which analyze the paper's five libraries: the oracle comparisons with VarJ and the libraries' compile check; minutes, run locally with `JDK7_RT` and `JDK8_HOME` set before finishing a change to the analysis), `./gradlew installDist` (launcher at `build/install/wildj/bin/wildj`). Gradle 9.9.3, a JDK 21 toolchain (Foojay downloads one if missing), JDT Core 3.47.0, JCommander 3.0, JUnit 6.1.3. Java code is indented with 4 spaces.
- `wildj [rewrite] [options] PATH...` writes rewritten copies to `wildj-out/` with the edits as JSON; `wildj variance [options] TYPE... [PATH...]` prints variances; `wildj stats [options] PATH...` prints the paper's stats (`--json FILE`, `--details FILE`: VarJ's `InferStats` formats); `rewrite --log FILE` writes VarJ's rewrite log format. Shared options: `-cp`, `--source N` (default 11), `--jdk PATH` (a JDK home or a jar like `rt.jar`), `--bodies`, `--all-private`, `-v N`. `variance` infers as `varj variance` does, and `rewrite` rewrites as VarJ does, from signatures or with `--bodies`.
- **Class library:** JDT reads a jar like JDK 7's `rt.jar` as the class library only for source level 8 or lower; at 9+ `ASTParser` needs a modular JDK and throws "Missing system library". VarJ's reference results use JDK 7's `rt.jar` (`$JDK7_RT` in the devcontainer), and the paper's libraries are Java ≤ 7 code, so cross-checks use `--source 7 --jdk $JDK7_RT`. A JDK 9+ home is passed to JDT as its `lib/jrt-fs.jar`. The `jdk7ClassLibrary` tests run only when `JDK7_RT` is set.
- **CI:** `.github/workflows/test.yml` runs `./gradlew build` (with `JDK7_RT` set, fetched by `varj/tools/fetch-jdk7-rt.sh`) and a launcher smoke test on pull requests and pushes to `main`; Markdown-only changes skip it.
- **`varj/`** is VarJ as a git submodule, pinned to `v1.0.0`. Its checked-in results, inputs (`varj/src/test/resources/unittests/`), harness and `analyzed_libs/` need no build. To run VarJ: `cd varj && scripts/build.sh` (fetches ExtendJ, needs JDK 8: the devcontainer has it). Update the pin deliberately, as its own commit.

## Devcontainer

`.devcontainer/` is adapted from VarJ's: JDK 21 (SDKMAN's default; runs Gradle and wildj), JDK 8 (VarJ's toolchain), JDK 7's `rt.jar` (`JDK7_RT=/opt/jdk7/rt.jar`, fetched by `varj/tools/fetch-jdk7-rt.sh`), Python 3, Claude Code and `gh`. `initializeCommand` fetches the `varj/` submodule on the host before the image is built (the Dockerfile copies a script from it); `.dockerignore` allows only that script. `postCreateCommand` runs `./gradlew build`. VS Code imports only wildj's Gradle project (`java.import.exclusions` excludes `varj/`). Volumes: `wildj-gradle-cache`, `wildj-claude-config`, `wildj-gh-config`.

Testing changes to it:
- VS Code runs `postCreateCommand` and terminals with a login, interactive shell's environment, where `/etc/bash.bashrc` loads SDKMAN (JAVA_HOME = SDKMAN's default). Test with `bash -lic '...'`, or you'll miss JDK problems.
- Without Node on the Mac, run VS Code's bundled devcontainer CLI: `ELECTRON_RUN_AS_NODE=1 "/Applications/Visual Studio Code.app/Contents/MacOS/Code" ~/.vscode/extensions/ms-vscode-remote.remote-containers-*/dist/spec-node/devContainersSpecCLI.js up --workspace-folder <dir>` (then `exec --workspace-folder <dir> bash -lic '...'`). Use a fresh clone in a scratch directory, not the user's checkout, and remove the test container and image afterwards.
- With features, `containerEnv` values are written into the image: keep secrets in `remoteEnv`.
- If VS Code's Gradle import fails with an EOFException on `~/.gradle/daemon/*/registry.bin` (an empty file in the cache volume), delete the file and reload the window.

## Private: keep it out of VarJ

This repository is **private**; VarJ (`jgaltidor/VarJ`) is **public**. Never mention `wildj`, `wildj-ide`, the JDT reimplementation, IDE plugins, or "Repo 2/3" in anything public in VarJ: its files, commit messages, PR titles and descriptions, or release notes. The user doesn't want to promise these tools publicly, and the ideas stay private. When work here needs a change in VarJ (for example, prototyping a rule there), describe it in VarJ in VarJ's own terms.

## The roadmap

`docs/roadmap.md` is the plan and the source of truth for decisions and status. Read it before starting work, and update its status when a phase finishes. It came from VarJ (`docs/roadmap.md` at `134a96c`), so it names the three repos "Repo 1" (VarJ), "Repo 2" (`wildj`) and "Repo 3" (`wildj-ide`). The sections that matter here are "Repo 2: JDT-based core" (scope, design constraints, phases, decisions) and "Repo 3: IDE plugins". VarJ's own copy now covers only VarJ.

Decided:
- A plain Java worklist solver, in a module with no JDT imports; only constraint generation talks to JDT, behind a narrow interface.
- The API takes source paths plus a classpath (CLI) or JDT `CompilationUnit`s with bindings (IDE), and returns edits as data (file, offset, length, replacement) with an explanation of each.
- A Gradle build with the bnd plugin (OSGi manifests; JDT imported, not shaded); group ID `io.github.jgaltidor`.

Open (see the roadmap for the details):
- **Newer Java needs new rules; this isn't a plain port.** For Java 8–11 features VarJ parses but has no rules for (lambdas and method references, poly-expression inference, `var`, default methods), prototype the rule in VarJ, write it up as a specification, then port it. For Java 12+ features ExtendJ can't parse (records, record and generic type patterns, sealed hierarchies), design and test the rules here directly, still with a written specification.
- **Report rewrites that would redirect calls** as suggestions, instead of applying them (an idea, not decided).

Decided 2026-12-04: wildj runs on JDK 21 (its minimum); it first targets refactoring the features of Java 7 and older, the same as VarJ (corrected 2026-12-05: this said Java 11, which VarJ parses but has no rules for beyond Java 7); VarJ is the `varj/` submodule, pinned to `v1.0.0`; the license is Apache 2.0 (`LICENSE`; JDT, a dependency, is EPL-2.0: don't copy JDT source into wildj's files). Also decided: the command-line interface comes before porting the solver, and `wildj signatures` is temporary (it only showed what the devcontainer needs); drop it once wildj prints variances or rewrites.

## What makes a rewrite correct

- The refactoring makes code more general in a type-safe way. A rule may give up rewrites, but must never allow one that breaks compilation.
- Prefer sound rules over precise but unsound ones, and simple rules users can understand over complicated ones.
- Give up return-type generalizations before parameter ones: a more specific return type doesn't make a method less reusable; generalizing parameters is what adds reusability.
- A rewrite must not change which method a call resolves to, even when the new target is more specific: a refactoring preserves behavior.
- Check rewrites by compiling the rewritten code and comparing javac's error set with the original's (some analyzed libraries already have errors), not by expecting a clean compile.
- More rewrites than VarJ isn't wrong if the rewritten code still compiles. Differences from VarJ must be explained, not necessarily eliminated.

## VarJ, the reference

VarJ's local clone is `../VarJ` (`~/Documents/mywork/repos/VarJ`); read its `CLAUDE.md` for its commands. What `wildj` builds on:
- **The test oracle.** On Java ≤ 7 code (VarJ reads up to Java 11, but its rules cover Java 7 and older), both tools should infer the same variances and propose the same rewrites, or explain the difference. VarJ's experiment harness (`scripts/experiments.py`, `experiments/libraries.json`) compares totals and per-item lists; `InferStats --details` writes the per-item IDs (`docs/phase6-tests-harness.md`), which `wildj` should produce identically, with per-item outputs in sorted order.
- **The rules and their pitfalls.** `docs/known-unsafe-rewrites.md`: five kinds of unsafe rewrite found in the 2014 analysis, the sound rules that fixed them, and the lessons; `wildj` should avoid all five. `docs/jastadd-lessons.md`, "What JastAdd made easy, and what it didn't": write each rule as a pure function over the program's facts (JDT bindings here), with caching and evaluation phases kept outside the rules.
- **The analyzed class library changes results.** VarJ's references analyze against JDK 7's `rt.jar` (VarJ's `tools/fetch-jdk7-rt.sh`); Java 8's default methods make `Consumer`, `Comparator`, `Spliterator` and `Iterable` invariant under the paper's definition (VarJ's `docs/phase5-devcontainer.md`).
- The paper's libraries are in VarJ's `analyzed_libs/`.

## Conventions

Carried over from VarJ:
- Each phase or change gets its own branch off `main` and its own PR. Commit or push only when the user asks.
- `CHANGELOG.md` (Keep a Changelog, SemVer): add notable changes to `[Unreleased]` in the same PR.
- New tools emit per-item outputs in sorted order, so runs can be compared line by line.

wildj's own:
- Before opening a PR that changes code (`src/`, the build, the `varj/` pin), run `./gradlew build libraryTest` locally with `JDK7_RT` and `JDK8_HOME` (or `JAVA8_HOME`) set, and say in the PR description that it passed (or what failed and why). CI leaves out the `libraries` tests because they take minutes on every push. Run `libraryTest` again before asking to merge if later commits change the analysis. Markdown-only PRs don't need it.
