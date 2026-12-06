# VarJ Roadmap: ExtendJ Modernization → JDT Core → IDE Plugins

Status: **Repo 1 (VarJ) is done (2026-12-02): released as `v1.0.0`; its public roadmap now covers only VarJ. Repo 2 setup is done (2026-12-04: Gradle + JDT, devcontainer, VarJ submodule). Repo 2 Phases 1 (command-line interface, PR #2), 2 (JDT spike, PR #4) and 3 (solver, PR #5) are done; Phase 4, signature-only rewriting, is done: 4a (the new types, PR #6), 4b (the influence graph, PR #7) and 4c (the safety rules and the edits, PR #9). Phase 5, method-body analysis, is done: 5a (use-site variables and body constraints, PR #11) and 5b (rewriting with `--bodies`, PR #13). Phase 6, stats and the cross-check with VarJ's harness, is done: 6a (`wildj stats`, PR #14) and 6b (whole runs through VarJ's harness, PR #15). Scope corrected 2026-12-05: both tools refactor the features of **Java 7 and older** well (see "Scope (corrected 2026-12-05)" below). Reordered 2026-12-05: the IDE plugin comes before any newer Java. Next: Phase 7, what the plugin needs from wildj (7a, an OSGi bundle in Maven local; 7b, an API for JDT `CompilationUnit`s that already have bindings; 7c, conservative rules for Java 8–11 features), with repo 3, `wildj-ide` (created 2026-12-05, private). Then Phase 8, precise rules for Java 8–11 features, and Phase 9, Java 12+.**

## Overview

Three repositories, each with its own purpose:

| # | Repo | Purpose | Java frontend | Output |
|---|---|---|---|---|
| 1 | **VarJ** (this repo) | Keep the OOPSLA 2014 research artifact buildable and maintained | ExtendJ (successor to JastAddJ), on JastAdd | CLI; paper-reproduction scripts |
| 2 | **`wildj`** (new) | Reimplement VarJ's analysis and rewriting so it handles modern Java | Eclipse JDT Core | Library + CLI |
| 3 | **`wildj-ide`** (new) | IDE refactoring built on repo 2 | JDT (from the IDE) | Eclipse plugin first, then VS Code |

IntelliJ is out of scope for now. The core's design should still allow it later (see Repo 2, "Design constraints").

### Why this split

- **ExtendJ stops at Java 11.** Master has modules `java4` through `java11`; Java 9–11 support was added in 2023. The latest tag is 11.0.0 (2023-08-15). It's still maintained (commits through 2026-11), but the work is fixing bugs, not adding Java 12+. The current Java release is **Java 27** (2026-09-15), so ExtendJ can't parse switch expressions, text blocks, records, sealed types, pattern matching, unnamed variables, or the Java 25 features.
- **Repo 1** keeps the paper's design (JastAdd aspects, circular attributes) and stays a faithful, reproducible artifact.
- **Repo 2** follows each new Java release because JDT does, so it can be the practical tool.
- **Repo 1 can act as a test oracle for repo 2.** On Java ≤ 7 code (VarJ reads up to Java 11, but its rules cover Java 7 and older), both implementations should infer the same variances and propose the same rewrites, or any difference should be explainable.

### Order and dependencies

```
Repo 1 Phase 0 (baseline) ──► Repo 1 port to ExtendJ ──► golden outputs ─┐
                                                                          ├─► Repo 2 cross-check tests
Repo 2 can start in parallel after Repo 1 Phase 0 ────────────────────────┘
Repo 3 starts once Repo 2 has a stable library API (at least signature-only analysis)
```

---

## Repo 1: VarJ on ExtendJ + Gradle + devcontainer

Phase 0 was done in PR #1 and Phase 1 on the `extendj-port` branch. Each later phase gets its own branch off `main` and its own PR.

**Status (2026-11-30): Repo 1 is done.** Phases 0–7 are complete: the target below is met. What's left are the unsafe-rewrite fixes (to-do list under "Experiment harness").

### Starting state (before Phase 2)

- VarJ's aspects (`src/VarJFrontend/*.jrag|.jadd|.ast`) are woven into **vendored JastAddJ R9401** (Java1.4Frontend + Java1.5Frontend) using **JastAdd2 R20121122**, built with **Ant**.
- Scala 2.9.2 is used in `ui/`. It relies on `scala.collection.JavaConversions` and `scala.util.parsing.json`, both gone from modern Scala.
- JCommander is vendored as source.
- JastAddJ reads `sun.boot.class.path` (`src/JastAddJ_R9401/Java1.4Frontend/ClassPath.jrag:209`), which is `null` on JDK 9+, so it needs an explicit `-bootclasspath` pointing at an old `rt.jar`.
- Tests are in `test.sh`: shell commands that run each `ui.*` main and `javac` the rewritten output.

### Target

- VarJ aspects woven into a **pinned ExtendJ commit**, the `java11` module, built with **Gradle**. ExtendJ itself uses Gradle 8.14.5, the `org.jastadd` Gradle plugin 1.15.0, `org.jastadd:jastadd:2.3.5`, and a JDK 8 toolchain; VarJ should use the same versions.
- Gradle 8.14 can only *run* on JDK ≤ 24 (JDK 25 needs Gradle 9.1+). Run Gradle on JDK 21; the JDK 8 toolchain is used only for compiling.
- A Docker devcontainer that builds, tests, and runs the paper experiments.
- README and CLAUDE.md describe the new architecture.

### Phases

**Phase 0: Baseline (time-boxed).** **Done 2026-11-29:** see `experiments/baseline-legacy/README.md`, reproducible with `docker/legacy/run-baseline.sh`.
- `main` is tagged `VarJ-pre-modernization` (done 2026-11-29): the 2014 code plus README, LICENSE and setup instructions. The existing tag `VarJ-oopsla14-aec` marks the exact version the artifact evaluation saw. Optionally create a GitHub Release from either tag (Zenodo DOI only if citation matters). These tags are the only preservation needed. Exact reproduction of the paper's numbers is **not** a goal, since nobody is known to depend on it.
- Time-box an attempt to build the current code with the old toolchain in a throwaway container: old JDK (Zulu 7/8), Ant, Scala 2.9.2.
- Save the outputs of `test.sh` and `InferStats` JSON for one or two analyzed libraries (e.g., jpaul, Apache collections) as golden files.
- If the old toolchain fights back, skip the golden files and use the ExtendJ build's outputs as the reference for `wildj`.

**Phase 1: Spike to measure the port.** **Done 2026-11-30: go.** See `docs/phase1-extendj-spike.md`.
- ExtendJ's `analysis-template` and `extension-base` are on Bitbucket (`bitbucket.org/extendj/…`), not GitHub. They add ExtendJ as a git submodule and include its `jastadd_modules`. VarJ now does the same: submodule `extendj/` pinned at `18cb131`.
- Spike build: `spike/extendj-weave/` (removed in Phase 2; see PR #2). Weaving needed about 90 changed lines (`spike-patches.diff`). Then 72 javac errors in 9 categories, mostly mechanical: removed `ParTypeDecl.getArgument`, removed `sourceVariableDecl`/`sourceMethodDecl`, the declarator refactoring, and frontend API changes. No refine conflicts.
- The main risks are semantic, not compile errors: the declarator split (`FieldDecl` vs. `FieldDeclarator`), ExtendJ's own `Access.isWildcard()` meaning something different, and lambda parameters lacking equations. Phase 6's baseline diff is what catches these.

**Phase 2: Gradle build on ExtendJ.** **Done 2026-11-30** (branch `gradle-build`).
- Root `build.gradle` follows ExtendJ's `analysis-template` pattern (submodule + `configureModuleBuild()`) with ExtendJ's current versions. [jsonadd's `build.gradle`](https://github.com/jgaltidor/jsonadd/blob/main/build.gradle) runs JastAdd by hand; that isn't needed here because the plugin's module build handles ExtendJ's modules.
- Standard layout via `git mv` (pure renames): aspects in `src/main/jastadd/`, `backend/` and `ui/*.java` in `src/main/java/`, Scala in `src/main/scala/`, `unittests/` in `src/test/resources/`. `ui/` is excluded from the build until Phase 4.
- Generated code goes under `build/`.
- **Moved here from Phase 3:** the spike patches are applied and `spike/` is deleted, because the real build reproduces the spike exactly (weaving passes; javac reports the same 72 errors).
- The legacy Ant build and scripts stayed in `src/VarJFrontend/` as reference until Phase 7 removed them; they no longer worked on `main`. Build the legacy version from the `VarJ-pre-modernization` tag.
- Still to do: delete `src/JastAddJ_R9401/` once the Gradle build compiles (Phase 3).

**Phase 3: Port the aspects.** **Done 2026-11-30** (branch `port-aspects`). See `docs/phase3-port-results.md`.
- The 72 javac errors are fixed (replacements for removed R9401 APIs are in `ExtendJCompat.jrag`), and `VarFrontend` runs on ExtendJ's `Frontend.run`.
- Three bugs the compiler didn't catch were fixed:
  - `ASTNode.toString()` no longer pretty-prints, so the rewrite text uses `prettyPrint()`.
  - `Value` lacked `equals(Object)`, so `VVar.eval()` never converged under JastAdd 2.3.
  - Field checks are now per declarator; this fixes the broken spike patch for `isPrivateThis`.
- Lambda parameters, multi-catch, and enum constants have equations, and a Java 8 smoke test passes.
- `src/JastAddJ_R9401/` is deleted.
- Rewrites match `experiments/baseline-legacy/`: identical on unittests and jpaul, 4/3 lines different on Apache (sig/bodies), at raw-type sites where ExtendJ's type checker differs. **This requires analyzing against JDK 7's `rt.jar`.** On JDK 8's library, `Iterable` gets a different variance (it gained `forEach`/`spliterator`).
- `tools/compare-baseline/compare.sh` reran the comparison until Phase 6 replaced it with `./gradlew test` and `scripts/experiments.py`.

**Phase 4: Dependencies.** **Done 2026-11-30** (branch `java-cli`). See `docs/phase4-java-cli.md`. Scala is replaced by Java; JCommander 1.82 and Gson 2.11.0 come from Maven; `src/3rd_party_libs/` is deleted; `./gradlew installDist` builds the tools. On unittests, every output matches the baseline. The library stats show differences in declaration and flows-to counts that come from `Stats.jrag` on ExtendJ, not from the CLI; they're open for Phase 6.
- **Rewrite `ui/*.scala` (about 1.4k lines) in Java and drop Scala** (decided over Scala 2.13 or 3). This removes a second toolchain, and the stats and reporting code can then be carried into `wildj` almost unchanged. Use a maintained JSON library (e.g., Jackson or Gson).
- Get JCommander from Maven.
- Delete `src/3rd_party_libs/`.

**Phase 5: Devcontainer.** **Done 2026-11-30** (branch `devcontainer`). See `docs/phase5-devcontainer.md`.
- JDK 7's `rt.jar`: `tools/fetch-jdk7-rt.sh` (Zulu 7u352, byte-identical to the baseline's jar, checksum-pinned; it falls back to the `jdk7-rt-mirror` release). The image sets `JDK7_RT`.
- JDK 1.6.0_06 source: a documented manual step (`analyzed_libs/jdk1.6.0_06_src/`, gitignored).
- JDK 9+ libraries work: run on that JDK, or pass its `jimage extract`ed modules as `-bootclasspath`. Java 8's default methods make `Consumer`/`Comparator` (and therefore `Spliterator`/`Iterable`) invariant under the paper's definition, which explains Phase 3's class-library difference.

Original plan:
- `.devcontainer/Dockerfile` based on `mcr.microsoft.com/devcontainers/java`, with JDK 8 (ExtendJ's toolchain) plus a newer JDK if useful, and `python3` (the scripts use `realpath.py` and `pathlist_recursive.py`).
- **The class library changes results** (Phase 3: JDK 8's `Iterable` gets a different variance than JDK 7's). Without `-bootclasspath`, ExtendJ reads the running JVM's classes. To reproduce the paper, ship or document a JDK 7 (or 6) `rt.jar` and pass it with `-bootclasspath`. Also check whether ExtendJ can read a JDK 9+ class library (`jrt:`) for analyzing newer code.
- Decide how to handle the non-redistributable JDK 1.6.0_06 source used for the "Java" analysis: a bind mount or a documented manual step.
- `devcontainer.json`: Java and Gradle extensions, `postCreateCommand: ./gradlew build`, and a Gradle cache volume.

**Phase 6: Tests.** **Done 2026-11-30** (branch `tests-harness`). See `docs/phase6-tests-harness.md`. `./gradlew test` (about a minute) runs `test.sh` as JUnit tests, the known unsafe rewrites, and JPaul against the reference run; `scripts/experiments.py` is the harness (all libraries in about 16 minutes). Each declaration is now counted once. Phased evaluation made the analysis about 4 times faster (`docs/jastadd-lessons.md`). The rewrite-then-compile check found three kinds of unsafe rewrite (to-do items below). Every difference from the paper and the legacy tool is explained in `experiments/explained-differences.md`.
- Port `test.sh` to JUnit 5: run each entry point, compile the rewritten sources with `javax.tools.JavaCompiler`, and diff against the Phase 0 golden files.
- Every difference must be explained, since ExtendJ's type checking differs from R9401's.
- Replace the ~40 per-library scripts in `scripts/` with an **experiment harness** (see "Experiment harness" below).

**Phase 7: Docs and cleanup.** **Done 2026-11-30** (branch `docs-cleanup`). `src/VarJFrontend/` (the Ant build, `test.sh`, the per-library scripts) is deleted; its LaTeX wrapper for the tables moved to `tools/tex-tables/`. The README is rewritten for users: devcontainer and Docker quick start, using the tools, limits (Java ≤ 11, the class library, unsafe rewrites), reproducing the paper, layout, and how it works. `-m` now creates its file's directory. CLAUDE.md is updated.
- Remove the Ant files and the old shell scripts.
- README: architecture, devcontainer quick start, Gradle commands, how to reproduce the paper, and the Java ≤ 11 limit.
- Update CLAUDE.md.

### Decisions (Repo 1)
- Scala: rewrite in Java (decided).
- Reproducibility: git tag + optional GitHub Release only; exact reproduction is not required (decided).
- Experiments: replace the per-library scripts with a results-comparison harness (decided; see below).

### Experiment harness

Purpose: compare **variance inference results**, not runtime, across:
- the paper (OOPSLA 2014 tables)
- a saved baseline run
- the current build
- later, VarJ (ExtendJ) vs. `wildj` (JDT)

Pieces:
- **Config file**: for each library, its name, source path, classpath, and modes (signatures only, with method bodies, rewrite then compile).
- **Driver script**: `scripts/experiments.py run [--lib <name>...] [--mode sig bodies rewrite]` (done in Phase 6, in Python rather than shell).
- **Two outputs per run**:
  1. *Totals*: the existing `InferStats` JSON (`ui/VarStats.java`). It has variance counts per type parameter and per generic type, plus wildcard and rewrite metrics, split into classes and interfaces. `runningTime` is ignored in comparisons.
  2. *Per type parameter* (new): one line per type parameter with its inferred variance (e.g., `java.util.Iterator#E  +`), and one per rewritable declaration with the wildcard it received. IDs must be identical across implementations: fully qualified type name + type parameter name, and for method parameters, the method signature with erased parameter types + parameter index.
- **Paper numbers**: typed once into `experiments/paper-oopsla2014.json`, in the same format as the totals.
- **Compare tool**:
  - per library, a table of `metric: paper → baseline → current (Δ)`
  - a diff of the per-type-parameter list, which turns a changed total into the specific type parameters that changed
  - known, explained differences go in a checked-in notes file
- **Normalize before comparing.** Ignore `runningTime`, and compare rewrite logs and other per-item lists as sorted lines. The legacy tool's results are deterministic, but its output order follows hash-set iteration and changes between runs (see `experiments/baseline-legacy/README.md`). New tools (the ExtendJ port, `wildj`) should emit their per-item outputs in sorted order.
- **Rewrite then compile** is kept only as a pass/fail check.
- **When to run what (decided 2026-11-30; updated 2026-12-01).** `./gradlew test` on every change, and in CI on every PR. Since the attribute audit made the full run take under a minute, it checks every library with a reference run (JScience, Apache, Guava, Trove, JPaul) against it, about a minute and a half in all; before, it checked only JPaul, and all libraries ran only on request (16 minutes). When results change on purpose, explain them and update the affected libraries' reference results in the same PR, or CI fails.
- **No timing for now.** Runtime performance comparisons are deferred. The harness can add timing later (median of a few runs against a baseline on the same machine), so keep the run-output format extensible.
- The JDK 1.6 row can only be compared when the user supplies the source.
- Design the config and output formats to be tool-independent, and share `analyzed_libs/` with `wildj` (git submodule or download) so `wildj` can use the same harness.

### Unsafe rewrites (analysis bugs): all fixed

The rewrite-then-compile check (Phase 6) found rewrites from the 2014 analysis that break compilation. Details, examples and the fixes are in `docs/known-unsafe-rewrites.md`; `ui.UnsafeRewriteRegressionTest` checks each one. All are fixed: the array fix merged via PR #9, the others via PR #10 (2032a8b, 2026-12-01). Every library's rewritten sources now compile with no new errors.
- [x] **`? extends E[]` breaks indexing** (method-body analysis; JPaul). **Done 2026-11-30** (branch `array-index-invariant`; `IndexedArrayAccess` in `AnalyzeMethodBody.jrag`). Decided fix: when a use-site variable's type argument is an array type and the method body indexes the value directly, treat that use as invariant. It goes in `AnalyzeMethodBody.jrag` (the bounds from `getMemberAccesses`).
- [x] **Conditional expression's type** (both analyses; Guava `Predicates.equalTo`). **Done 2026-12-01** (branch `unsafe-rewrite-fixes`; `ConditionalBranches.jrag`). The conservative option: declarations whose type determines the type of a conditional expression's branch (`nodesAffectingType()` of its second and third operands) stay fixed. Mostly this keeps return types specific, which doesn't reduce reusability.
- [x] **Ambiguous overload** (signature analysis; Guava `Futures.compose`). **Done 2026-12-01** (branch `unsafe-rewrite-fixes`; `Overloads.jrag`; constructors, local and anonymous classes, and intersection bounds added after a code review). The rule: a parameter of an overloaded method or constructor may be generalized only if every competing overload is strictly more specific than that method (original signatures; ExtendJ's `moreSpecificThan`). Sound under the closed-world assumption.
- [x] **Unresolved calls** (found 2026-12-01 while implementing the overload rule): ExtendJ can't resolve some valid calls (62 errors in the five libraries, mostly `several most specific methods` between generic overloads), so those calls have no influence edges. **Done 2026-12-01** (branch `unsafe-rewrite-fixes`; `UnresolvedCalls.jrag`): declarations whose types determine an unresolved call's arguments or receiver aren't generalized.
- [x] **Missed override when the erasures differ** (method-body analysis; JScience `Interpolator.Linear`; found 2026-12-01 once the compile check type-checked JScience). **Done 2026-12-01** (branch `unsafe-rewrite-fixes`): overriding methods are also found from the subtype's side (`overriddenMethods()`), since `overrides(m)` compares erased signatures.

Principle (2026-12-01): VarJ's refactoring makes code more general in a type-safe way. Fixes may give up rewrites but must not allow ones that break compilation; prefer giving up return-type generalizations, which don't make methods more reusable; and prefer rules that users can understand, which make the tool more practical. For issue 3, the `moreSpecificThan` rule was chosen over influence edges between overloads plus a subtype check, which allows more rewrites but can make a generalized overload take over calls (motivating example and lessons learned in the doc). Rationale, soundness arguments and rejected alternatives are in `docs/known-unsafe-rewrites.md`.

Each fix changes results, so it gets its own branch and PR after Phase 6, with the change explained and the affected libraries' reference results (`experiments/baseline-extendj/`) updated. `wildj` should avoid all four.

The compile check itself had a blind spot until 2026-12-01: it read the sources as ISO-8859-1 (they're UTF-8), which turned JScience's Greek identifiers into syntax errors, and javac doesn't type-check after syntax errors. It now reads UTF-8 and keeps type-checking after errors (`experiments/explained-differences.md`, section 4).

---

## Repo 2: JDT-based core (library + CLI)

### Name

**`wildj`** (decided). The IDE repo is **`wildj-ide`**. Checked 2026-11-29: `jgaltidor/wildj` and `jgaltidor/wildj-ide` are free; nobody has a repo named `wildj-ide`; the two existing `WildJ` repos are unrelated (an empty repo and a CSS project); no `wildj` artifacts are on Maven Central. Publish under the group ID `io.github.jgaltidor`. Eclipse Marketplace, VS Code Marketplace, and Open VSX have not been checked yet.

### Scope

- A library API plus a CLI that does what VarJ's `ui.*` commands do: infer definition-site variance, report stats, and rewrite sources (signature-only and `--bodies` modes, rewriting all or selected declarations).
- No IDE code.

### Design constraints (so repo 3 and a later IntelliJ port are possible)

- **Pluggable inputs.** The API takes either (a) source paths + classpath (for the CLI, which parses with JDT's `ASTParser` in standalone mode), or (b) JDT `CompilationUnit`s that already have bindings (for an IDE, which shouldn't parse twice).
- **Edits as data.** The output is a list of text edits (file, offset, length, replacement) plus an explanation of what was generalized and why. The IDE converts these into Eclipse refactoring changes or LSP `WorkspaceEdit`s. This replaces `backend/txtreplace/`.
- **The solver doesn't depend on JDT.** The variance lattice, the variance expressions (`VExpr`, `DVar`, `UVar`), and the fixpoint solver get their own module with no JDT imports. It is a **plain Java worklist solver** (decided; no JastAdd in `wildj`):
  - every variable starts at bivariant (`*`)
  - each constraint says a variable must be at most (⊑) a variance expression, and the operators only ever move values in one direction
  - constraints whose inputs changed are re-evaluated until nothing changes
  - the lattice has 3 levels, so each variable changes at most twice and the loop always terminates
  - optionally process strongly connected components so mutually recursive generic types are solved together
- **Only constraint generation talks to JDT**, behind a narrow interface, so a javac or IntelliJ PSI frontend could be added later.
- **OSGi-friendly packaging.** Eclipse and jdt.ls load code as OSGi bundles. Produce bundle manifests (e.g., with the bnd Gradle plugin) and declare JDT as an imported dependency rather than shading it. Inside an IDE, the core must use the IDE's JDT, not a second copy.
- **Whole-program analysis.** Influence analysis spreads changes across files, so the API works on a set of compilation units with an optional "focus" (a method, class, or package), not a single file.

### Phases (outline)
Phases 1–6 make a full working `wildj` for the features of Java 7 and older, as VarJ (decided 2026-12-04 as "Java 11 or older"; corrected 2026-12-05, see "Scope (corrected 2026-12-05)"). Reordered 2026-12-04: influence analysis moved into Phase 4, because VarJ's rewriting depends on it even in signature-only mode (see "Rewriting needs influence analysis" below).
1. Command-line interface: `wildj`'s commands and options, modeled on VarJ's but without ExtendJ's options, replacing the `signatures` test command. The analysis sits behind an interface that returns no results until the later phases fill it in. **Done 2026-12-04 (branch `cli`)**: see "CLI (decided 2026-12-04)" below.
2. Spike: implement one signature rule on JDT bindings against `unittests/Lists.java`, to validate JDT's type API for wildcards and capture. **Done 2026-12-04 (branch `jdt-spike`): go.** `SignatureBounds` implements VarJ's signature-only bounds (`varExpr`, `structurallyContains`, `AnalyzeSig.jrag`'s `varBounds`) as pure functions of JDT bindings, and `variance/VExpr` the expression model (without the solver). Its bounds equal VarJ v1.0.0's line for line on `unittests/Lists.java`, a new input with every signature shape (`inputs/spike/`: all three wildcards, arrays, nesting, type parameter bounds, generic methods, final and private fields, inner classes) and JDK 7's collection interfaces from `rt.jar` (`SignatureBoundsTest`; oracles from VarJ's log by `scripts/varj-bounds.py`). JDT's API covered everything: wildcard kinds, type variable identity (`isEqualTo`), generic types from parameterized ones, binary types from a jar, and capture types (with `getWildcard()`) in expressions (`JdtTypeApiTest`). One constraint found: bindings must be used inside `createASTs`'s callbacks. Findings in `docs/jdt-lessons.md`; the rules in `DEVELOPMENT.md`, "How the analysis works".
3. Port the solver and the variance-expression model. **Done 2026-12-04 (PR #5).** The lattice operators (`api/Variance`, checked against VarJ's `Val` tables), evaluation on `VExpr`, a worklist `Solver` (greatest solution: start at `*`, meet the bounds, re-evaluate dependents), and `jdt/ConstraintSystem`, which adds every generic type the bounds mention, transitively. `wildj variance` now prints real variances in VarJ's format, and drops the `?` placeholder and the temporary `signatures` command. Its output is identical to `varj variance`'s on `unittests/Lists.java`, `inputs/spike/`, every class in JDK 7's `java.*` packages (2,434 classes, 221 generic; `VarianceOracleTest`) and every class in JDK 8's (3,102; checked by hand, `--source 8`). Each tool takes under a second for the whole JDK. SCC processing wasn't needed: the worklist handles cycles.
4. Signature-only rewriting, as VarJ does it, in three pull requests, each checked against VarJ:
   - **4a. The new types:** enumerate the declarations with parameterized types (VarJ's IDs, `Details.jrag`), and compute each one's generalized type and its text (VarJ's `inferredUseSite` and `wildString`). Candidates only; no edits applied. Checked against the reference runs' `sig.details.txt` (`varj/experiments/baseline-extendj/`): the declaration IDs, the declared types, the new types of the rewritable declarations, and the variances of the libraries' type parameters. **Done 2026-12-04 (branch `sig-rewrite`):** `jdt/Declarations`, `rewrite/TypeTemplate`, `JdtAnalyzer.candidates`. On all five libraries, wildj matches VarJ (`CandidatesOracleTest`): 1,216 type parameter variances, 10,293 declarations and their types, and the new types of 7,118 rewritable ones. The one explained difference (`oracle/candidates-differences.tsv`) is two local IDs where ExtendJ miscounts lines after escaped Unicode line separators. The cross-check also found an unsound rule in VarJ: it looked for uses of a nested class's private members only inside that class, so Apache's `TreeBidiMap.Node#K` came out `+` instead of `o`, and on a small example (`inputs/privatethis/`) VarJ made a rewrite that doesn't compile. It was fixed in VarJ (unsafe rewrite 6, `varj/docs/known-unsafe-rewrites.md`; VarJ PRs #29 and #30), v1.0.0 was retagged to include the fix, and the `varj/` pin moved to it.
   - **4b. The influence graph:** the flows between declarations (arguments, assignments, returns, enhanced `for`, `InfluenceAnalysis.jrag`) and the declarations each one reaches (`Reachability.jrag`). Checked against VarJ's flows. **Done 2026-12-04 (branch `influence`):** `influence/InfluenceGraph`, `jdt/InfluenceEdges`. The oracle comes from VarJ's own graph (`scripts/varj-flows.sh`). On all five libraries wildj matches it (`InfluenceOracleTest`): usefulness and reach counts of the 10,293 declarations, and the 15,829 edges of every node they reach. To compare exactly, the test treats the 63 calls ExtendJ can't resolve as unresolved. The generator also fixes ExtendJ's run-to-run choice between equally specific abstract methods (31 calls in JScience), which made VarJ's graph nondeterministic. Three differences are explained in `oracle/flows-differences.tsv`: two CharMatcher line numbers, and one inherited abstract method that JDT and ExtendJ resolve differently. One edge in JScience is listed there but not yet explained; it changes no reach count.
   - **4c. The safety rules and the rewrites:** the rewrite check (type-variable returns and parameters, varargs, overloads and constructors, conditional expressions, unresolved calls), `isRewritable` over the reachable declarations, and the edits. Checked against the reference runs' `rewrite-sig/` and the `rewritable` column, and by compiling the rewritten libraries with javac and comparing the errors with the originals'. **Done 2026-12-04 (branch `sig-rewrite-edits`):** `rewrite/Rewrites`, `rewrite/SafetyFacts`, `jdt/Overloads`, `JdtAnalyzer.rewrite`; `wildj rewrite` now rewrites. On all five libraries wildj makes VarJ's edits, and finds VarJ's rewritable declarations except 2 (JScience's `compose`, where ExtendJ resolves only one of two calls on a line), explained in `oracle/rewrite-differences.tsv` (`RewriteOracleTest`). The rewritten libraries and VarJ's `knownissues/` examples compile with JDK 8's javac (Java 6 source, JDK 7's `rt.jar`) with no new errors (`CompileCheckTest`; CI installs JDK 8). The differences found two gaps in VarJ, both confirmed with javac: its overload rule never sees a varargs method as varargs (ExtendJ's `MethodDecl.isVariableArity()` is true only for the synthetic copy for varargs calls), which is unsound (a fixed-arity method generalized past a varargs overload takes over its calls) and also too strict; and it rewrites a type shared by variables declared together when only one of them can change. wildj applies the rule as specified, and links variables declared together with influence edges both ways (just skipping the shared text isn't sound). Both are fixed in VarJ as its unsafe rewrites 7 and 8 (VarJ PR #31), and `v1.0.0` was retagged to include them; with the `varj/` pin moved (2026-12-05, branch `varj-pin`), the explained differences they caused are gone. For generic overloads, wildj decides the simple cases of Java's inference (`Overloads.fitsGeneric`) and treats the others as not more specific, which is sound.
5. Method-body analysis (`--bodies`): VarJ's use-site variables (`UVar`) and body constraints (`AnalyzeMethodBody.jrag`), overriding (`VirtualMethods.jrag`). Checked against `bodies.details.txt` and `rewrite-bodies/`. Planned 2026-12-05 as two pull requests, as Phase 4 was split (branch `method-bodies` for 5a):
   - **5a. Use-site variables and body constraints:** a use-site variable `UVar(p, i)` for the i-th type argument of each method parameter p whose declared type is parameterized (not an array; not a constructor's, catch or lambda parameter), and its bounds: the members used through p in the method's body (calls `p.m(...)`, field reads and writes `p.f`, an enhanced `for` over p, `p.new Inner()`, the value of p flowing to a destination, and a member access whose value is indexed directly), and the same variable of the parameter in every overriding and overridden method. A source method's parameter types then bound its class's variances through these variables, if every method in its hierarchy is in the sources. The variance model gets a second kind of variable (`VExpr.UVar`) and the solver solves both kinds; a method parameter's generalized type joins in its use-site variable (VarJ's `MethodBodyAnalysis.inferredUseSite`), in the new types and in the influence graph's usefulness. Checked against `bodies.details.txt`: the variances, the declarations and the new types of the rewritable declarations (`CandidatesOracleTest` in bodies mode). `wildj variance --bodies` prints the bodies-mode variances.
   - **5b. Rewriting with `--bodies`:** the rewrite check and the edits in bodies mode, checked against the `rewritable` column of `bodies.details.txt` and `rewrite-bodies/rewriteinfo.txt` (`RewriteOracleTest` in bodies mode), and by compiling the rewritten libraries (`CompileCheckTest` in bodies mode). `wildj rewrite --bodies` rewrites. **Done 2026-12-05 (branch `bodies-rewrite`).** The rewrite check, reachability and edits needed no change: as in VarJ, `--bodies` affects them only through the parameters' use-site variables (5a). `RewriteOracleTest` and `CompileCheckTest` now run in both modes. With `--bodies`, wildj makes VarJ's edits on all five libraries and on `inputs/bodies/` (`MainTest`); every rewritten library and VarJ's `knownissues/` examples compile with no new errors. In JPaul, the enhanced `for` decision below first gave 8 more edits, and kept one parameter VarJ marked rewritable fixed (`edgeColl2Relation`'s `arcs`: its wildcard makes it useful, so its edge to the loop variable holds, and the loop variable can't change; its type didn't change in VarJ either). The rule then went into VarJ as a precision change (VarJ PR #33, `v1.0.0` retagged, the pin moved on this branch), and the explained differences are gone.
   - Decided 2026-12-05: an enhanced `for` over a parameter bounds its use-site variables only by the `iterator()` call (VarJ also compared the loop variable's type with the parameter's, which is sound but kept 9 parameters in JPaul from getting a wildcard; ported to VarJ as a precision change, VarJ PR #33, and `v1.0.0` retagged to include it); a parenthesized parameter used as a qualifier, `(p).m()`, counts as `p.m()` (VarJ misses it, which is unsound; fixed in VarJ as its unsafe rewrite 9, VarJ PR #32, and `v1.0.0` retagged to include it; the pin moves in wildj PR #12).
   - Not ported (decided 2026-12-05): `FBound.jrag` only reports F-bounded types for `PrintFBoundInfo`; no analysis or rewrite uses it. Phase 6 can add the report if the stats need it.
6. Stats and JSON output; cross-check against repo 1 using the shared experiment harness (diff the totals and the per-type-parameter lists) on Java ≤ 7 inputs (the paper's libraries). Planned 2026-12-05 as two pull requests: VarJ's `scripts/experiments.py compare --current DIR` reads any run directory laid out like its reference runs (per library: `sig.json`, `bodies.json`, `*.details.txt`, `rewrite-*/rewriteinfo.txt` and `compile.json`), so wildj needs only to write that layout, and VarJ needs no change.
   - **6a. `wildj stats`:** VarJ's `InferStats` totals (`Stats.jrag`, `ComputeStats`) and per-item lines (`Details.jrag`), with `--json` and `--details` in VarJ's formats. Checked against the reference runs' `sig.json`, `bodies.json` and `*.details.txt` (`StatsOracleTest`), and against VarJ's `InferStats` on small inputs (`StatsCommandTest`, oracles from `scripts/varj-stats.sh`). **Done 2026-12-05 (branch `stats`):** `api/Stats`, `stats/` (`TypeShape`, `StatsFacts`, `StatsCollector`), `cli/StatsCommand`. On all five libraries in both modes, the per-item lines and every total but the running time match VarJ's, except JScience's two `compose` returns already in `oracle/rewrite-differences.tsv` (2 rewritable declarations, 1 rewritable flow; `oracle/stats-differences.tsv`). The one rule found by the comparison: a varargs parameter counts as its array type, which is never a variant type (VarJ's `type()`). `FBound.jrag`'s report wasn't needed.
   - **6b. Whole runs through VarJ's harness:** a wildj script that runs `wildj stats` and `wildj rewrite` on each library in `varj/experiments/libraries.json`, in both modes, writes the run layout (the rewrite log in VarJ's `rewriteinfo.txt` format, and the compile check's `compile.json`), and runs VarJ's `experiments.py compare` on it; and `wildj rewrite --edits` or a new option to write VarJ's log format if needed. **Done 2026-12-05 (branch `harness-runs`):** `scripts/experiments.py run|compare` (it imports VarJ's harness for the library list, the compile check and the comparison, so VarJ needs no change), and `wildj rewrite --log FILE`, VarJ's rewrite log format (`Edit` now carries the old type as VarJ prints it), identical to VarJ's on small inputs (`RewriteLogTest`, oracles from `scripts/varj-logs.sh`). The whole runs take about 2 minutes. The variances are identical, the rewrite logs too except 2 more edits in Guava in each mode, and every rewritten library compiles with no new errors. Every difference is explained in `docs/harness-differences.md`: nearly all come from the 63 calls JDT resolves and ExtendJ can't (the oracle tests emulate ExtendJ there; the command doesn't), and the rest are Guava's CharMatcher line numbers. Not done: a `check` command that fails on unexplained differences; the oracle tests already do that for the parts.
7. What the IDE plugin needs (decided 2026-12-05: **the plugin comes before any newer Java**, to learn what an IDE needs before going further into newer Java). Its first version refactors the features of Java 7 and older in projects at any source level up to 11. Three pull requests:
   - **7a. An OSGi bundle in Maven local**: the bnd Gradle plugin writes the manifest (exports `api` and what the adapter needs; imports JDT; JCommander only for the `cli` package, optional or left out of the bundle), and `./gradlew publishToMavenLocal` publishes `io.github.jgaltidor:wildj` (decided 2026-12-05: Maven local while both repos are private; GitHub Packages or Maven Central later). `wildj-ide`'s Tycho target platform reads it from there. The smallest, and it unblocks `wildj-ide`'s build (its Phase 1), so it goes first.
   - **7b. An API for the IDE (input mode (b), "Design constraints")**: the analysis takes JDT `CompilationUnit`s that already have bindings, or a parser the caller sets up (the IDE's `ASTParser.createASTs` over `ICompilationUnit`s, whose callbacks the analysis must run inside), and the files they come from; edits name those files. Also cancellation and progress, through a small interface with no Eclipse imports (the plugin adapts `IProgressMonitor`). The CLI keeps input mode (a) and its results don't change.
   - **7c. Conservative rules for Java 8–11 features** (decided 2026-12-05: guards first, precise rules in Phase 8). Most projects in an IDE are at source level 8 or newer and use lambdas, so a rewrite must give up wherever a Java 8–11 feature could make it break compilation, instead of modeling the feature: a declaration isn't rewritten if a declaration it reaches has its type read by an implicitly typed lambda's parameters (the lambda's target type), a method reference, a `var` local, or the inference of a generic call whose result is a poly expression (Java 8's target typing). Sound and simple; it gives up rewrites near those features and keeps the Java 7-style ones. The exact cases are specified in the PR (the rule, why it's sound, examples, tests), as VarJ's `docs/known-unsafe-rewrites.md` does. Checked by compiling rewritten Java 8–11 code with a JDK 11 or newer javac and comparing the errors with the original's: a corpus of small inputs for each feature, and real Java 8+ code (to choose). On the paper's libraries (Java ≤ 7) nothing changes. It can come after `wildj-ide`'s first phases; until it does, the plugin warns that rewrites in projects at source level 8 or newer aren't checked against Java 8+ features.
8. Precise rules for Java 8–11 features, replacing 7c's guards one at a time: lambdas and method references, Java 8's type inference, `var`, default methods (see "Open" below: prototype in VarJ, then port).
9. Rules and tests for Java 12+ features (generic records, sealed hierarchies, patterns), designed in wildj directly (see "Open" below).

### Decisions (Repo 2)
- Name: `wildj` (decided).
- License (decided 2026-12-04): **Apache 2.0**, for its patent grant and because it's common for Java libraries and tools. It works with depending on JDT (EPL-2.0) as long as JDT source isn't copied into wildj's files. VarJ is MIT; its copyright holder can bring VarJ code into wildj under Apache 2.0.
- Java versions (decided 2026-12-04): wildj runs on **JDK 21** (its minimum; JDT Core 3.47 needs 17, current Eclipse and jdt.ls need 21). It first targets refactoring the features of **Java 7 and older**, the same as VarJ; newer features come after.
- Scope (corrected 2026-12-05): this roadmap said both tools refactor "Java 11 or older". That is what ExtendJ, and so VarJ, can **read**; VarJ's rules come from the paper, which analyzed Java 5–7 code, and every test and reference run (the paper's five libraries, VarJ's unit tests) is Java ≤ 7 code. Neither tool models lambdas, method references, Java 8's type inference or `var`, so what both refactor well is **the features of Java 7 and older**. The old Phase 7 listed the Java 12+ rules and the missing Java 8–11 rules together, which made it look as if Java 12 came next; now Phase 8 is the Java 8–11 rules and Phase 9 Java 12+. VarJ's README says the same (VarJ, branch `java7-scope`).
- VarJ reference (decided 2026-12-04): VarJ is a **git submodule at `varj/`, pinned to `v1.0.0`**. It works in the devcontainer, CI and a fresh clone; the pin keeps cross-check results reproducible; VarJ's checked-in results, inputs, harness and `analyzed_libs/` need no build. Moving the pin is a deliberate commit. Rejected: bind-mounting a sibling checkout (local layout only, not CI, unpinned) and release downloads (VarJ releases have no files).
- Setup (done 2026-12-04, branch `devcontainer-jdt-setup`): Gradle 9.9.3 on a JDK 21 toolchain with JDT Core 3.47.0, JCommander 3.0 and JUnit 6.1.3; `wildj signatures` prints method signatures from JDT bindings; a devcontainer adapted from VarJ's (JDK 21, JDK 8 to build VarJ, JDK 7's `rt.jar`, Python 3, Claude Code, `gh`), tested from a fresh clone, including building and running VarJ inside it.
- Finding (2026-12-04), for Phase 1: **JDT reads JDK 7's `rt.jar` as the class library only up to source level 8.** At 9+, `ASTParser` needs a modular JDK and throws "Missing system library". The paper's libraries are Java ≤ 7 code, so cross-checks against VarJ's references can use source level 1.7 or 8 with `rt.jar`; Java 9–11 inputs need a JDK 11 class library (ExtendJ reads `rt.jar` at any level, so VarJ and wildj would then use different libraries).
- Solver: plain Java worklist solver (decided).
- CLI (decided 2026-12-04), modeled on VarJ's `ui.Varj`:
  - Commands: `wildj [rewrite] [options] PATH...` (the default command) and `wildj variance [options] TYPE... [PATH...]`; `wildj stats` came in Phase 6a.
  - Shared options: `-cp, --classpath` (repeatable), `--source N` (default 11; JDT needs it, ExtendJ didn't), `--jdk PATH`, `--bodies`, `--all-private`, `-v N`. Dropped from VarJ: `-j/--jastaddj` (no ExtendJ). Not added yet: `--no-color` (VarJ's `--nologcolor`), until wildj prints in color.
  - `--jdk` replaces `--bootclasspath`: one option for a JDK home (any source level; a JDK 9+ home is given to JDT as `lib/jrt-fs.jar`) or a jar like JDK 7's `rt.jar` (source level 8 or lower only).
  - `rewrite`: `-d, --outdir` (default `wildj-out`), `-n, --dry-run`, `--force`, `--edits FILE` (JSON: file, line, offset, length, old text, replacement, explanation; replaces `-m/--modfile`). Selecting declarations is command-line only: `--only NAME` and `--exclude NAME` (repeatable; a package, type or member and what it declares) replace `RewriteClasses -t` and `RewriteSelected --declsfile`; no selection file.
  - `stats` (Phase 6a): `--json FILE` and `--details FILE` (the formats the harness compares); no TeX tables. The totals are also printed as a table.
  - Exit status: 0 on success (compile errors are warnings, as in VarJ), 1 if the analysis failed, 2 for a command-line mistake.
- Rewriting needs influence analysis (found 2026-12-04, Phase 4): in VarJ, a declaration is rewritten only if it and every declaration its type flows into pass the rewrite check (`isRewritable` over `reachableINodes`, `RewriteWildcardsBase.jadd`), and the flows come from method bodies even without `--bodies`. Rewriting without it would break compilation (a parameter generalized without the local it's assigned to), so the influence analysis and the safety rules moved from the old Phase 6 into Phase 4 (decided 2026-12-04), and the old phases 5–8 became 5–7.
- Logging (decided 2026-12-04): **no logging framework (not log4j2).** Results, warnings and compile errors are output, not logs: the CLI prints them, and the API returns them as data (edits with explanations, problems with file and line). The core runs inside Eclipse and jdt.ls, which choose where logs go, so it must not bring a backend: log4j2 would be one more OSGi bundle, could clash with the host's logging, and draws security scrutiny (CVE-2021-44228). If wildj later needs diagnostic logging (solver traces, timings), use `java.lang.System.Logger` (in the JDK since 9, no dependency; the host routes it), with `-v` setting the level. VarJ keeps its own verbosity levels: it's a finished CLI built with JDK 8, where `System.Logger` isn't available.
- Scope and order (decided 2026-12-04): **first a full working `wildj` for the features of Java 7 and older (written "Java 11 and older" until 2026-12-05); later Java versions after that.** The command-line interface comes before porting the solver. `wildj signatures` only showed what the devcontainer needs; drop it once `wildj` can print inferred variances or rewrite sources.
- Approach, not final (2026-12-01): **settle analysis rules in VarJ first, then port them.** Prototype each new rule in VarJ, where it's quick to express with JastAdd attributes and to test on the libraries; record it as a specification (the rule, why it's sound, examples, tests), as `docs/known-unsafe-rewrites.md` does; and port it to `wildj` as a pure function over JDT bindings, with caching and evaluation phases kept separate from the rules. Why: see `docs/jastadd-lessons.md`, "What JastAdd made easy, and what it didn't".
- Open (2026-12-01): **newer Java needs new rules, so `wildj` is more than a port.** VarJ's rules were designed for Java 5–7 code. They port fairly directly, but newer features need rules VarJ doesn't have, in two groups:
  - **Java 8–11: VarJ parses these, but has no rules for them.** So the approach above applies: prototype in VarJ, then port.
    - Lambdas and method references: giving a parameter a wildcard changes the function type of a lambda passed to it, so its body may no longer type-check, and it can change which method a method reference resolves to. Lambda parameters already lack equations in the port (Phase 1).
    - Generic method inference (Java 8 poly expressions): generalizing a parameter or return type can change what a generic call nested in an argument infers.
    - `var` (Java 10): a local declared with `var` takes its type from its initializer, so influence analysis has to follow it when that type changes.
    - Default methods change definition-site variance (JDK 8's `Iterable` differs from JDK 7's; Phase 5).
  - **Java 12+: ExtendJ can't parse these** (`java11` is its newest frontend at the pinned commit). VarJ can't be the prototype, so these rules are designed and tested in `wildj` directly, still with a written specification (the rule, why it's sound, examples, tests).
    - Records: a component is a field, an accessor's return type and a parameter of the canonical constructor, so generalizing it has to change all three together.
    - Record patterns and generic type patterns (Java 21): deconstruction infers type arguments, and patterns can match against values whose types have wildcards.
    - Sealed hierarchies: check whether generalizing a type changes which cases a switch must cover to be exhaustive.
  - Phase 6's cross-check against VarJ covers only Java ≤ 7 inputs. For the newer features the check is to compile the rewritten code and compare javac's errors with the original's.
- Idea, not decided (2026-12-01): **report rewrites that would redirect calls.** The overload rule keeps a rewrite from changing which method a call resolves to (see `docs/known-unsafe-rewrites.md`, issues 3 and 5). Sometimes the method a call would be redirected to is arguably the better choice, since the more specific one has more type information. But that's the user's judgment, so `wildj` could report it instead of rewriting: "generalizing `Host.m` would redirect `x.m(a)` in `Bounds.f` from `Other.m` to `Host.m`." The refactoring stays behavior-preserving, and the user still sees the opportunity. JDT's bindings make it practical: re-resolve the affected calls with the candidate signature and compare the targets.
- Later, not in the first version (2026-12-04): **projects built with Maven or Gradle.** Until then, users pass the sources and `-cp` themselves; both tools can print a project's classpath (`mvn dependency:build-classpath`, or a small Gradle task). Options to weigh then: a Maven and a Gradle plugin that call wildj's API with the project's source sets and classpath (the most reliable: the build tool resolves them), or a `wildj` option that reads the project through the build tool. The IDE plugins (repo 3) get this from the IDE's project model.
- Build: **Gradle**, the same as repo 1, ExtendJ, and jsonadd. Use the bnd Gradle plugin to generate the OSGi manifest and publish to Maven Central. Repo 3's Tycho build pulls the jar from a Maven repository through its target platform, so the IDE plugin doesn't require Maven for `wildj`.

---

## Repo 3: IDE plugins

**`jgaltidor/wildj-ide`, private, created 2026-12-05.** Its plan, phases and decisions are in its own `docs/roadmap.md`; this section keeps what concerns both repos.

- Order (decided 2026-12-05): the plugin starts after Phase 6, before any newer Java, to see what an IDE needs before going further into newer Java. Its first version refactors the features of **Java 7 and older**, the same as wildj, in projects at any source level up to 11. It needs Phase 7 from wildj: its build (its Phase 1) needs 7a, its adapter 7b, and projects at source level 8 or newer 7c.
- Eclipse first, then VS Code through jdt.ls, in the same repo (decided earlier; the layout and reasons are in `wildj-ide`'s roadmap).
- Build: Maven + Tycho (5.0.4 as of 2026-12-05). Target platform: Eclipse 2026-09, whose JDT Core is 3.47, the version wildj builds against. wildj comes from Maven local (7c).
- Whole-program soundness in a workspace: influence crosses projects, so rewriting a public declaration of project A can break project B that depends on A. The plugin analyzes the selected project together with the workspace projects that depend on it, and restricts edits to the selection with `only` (wildj's `--only`). How to treat code outside the workspace (a library others compile against) is open in `wildj-ide`'s roadmap.
- IntelliJ is deferred (PSI, not JDT): run wildj out of process, or a PSI frontend for constraint generation; the JDT-free solver keeps the second open.

---

## Next steps
1. CI (2026-12-01, branch `ci-workflow`): `.github/workflows/test.yml` runs `./gradlew test` on pull requests and pushes to `main`. Once it has proven reliable, consider requiring it before merging (a branch protection setting). The run of all libraries stays manual.
2. Attribute audit (2026-12-01, branch `attribute-audit`): done. Findings and lessons in `docs/jastadd-lessons.md`, "Attribute audit". Fixed: `reachableINodes()` (about 95% of the run time) is computed once per strongly connected component, `isRewritable` isn't circular, the pure memo methods are lazy attributes evaluated in phases, and minor tidying. Results are identical on all libraries; the run of all libraries went from about 16 minutes to 37 seconds. All libraries now run in `./gradlew test`, and so in CI (decided 2026-12-01).
3. Command-line usability (2026-12-01, branch `cli-usability`): `varj src/` works with no options. Copies go to `varj-out/` with paths relative to each input; the tool refuses a non-empty or input-containing output directory (`--force` to write into a non-empty one); adds `-cp`, `--bootclasspath`, `--dry-run`, a summary with the `diff` command, and clear messages for option errors, compile errors and analysis failures. Tested by `ui.CommandLineTest`.
4. Build script and setup (2026-12-01, branch `build-script`, PR #14): `scripts/build.sh` fetches the ExtendJ submodule if it's missing, checks the JDK and builds; `build.gradle` also fetches a missing submodule while configuring (for IDE imports); the Foojay plugin downloads a JDK 8 if none is installed. The devcontainer now makes JDK 21 SDKMAN's default (VS Code's shells load SDKMAN, which had put Gradle on JDK 8) and creates `~/.gradle` owned by `vscode`. Tested in VS Code: the container builds, and `scripts/demo.sh` passes.
5. `varj` commands and `varj variance` (2026-12-01, branch `variance-cli`): the launcher is `ui.Varj`, with JCommander commands `rewrite` (the default, so `varj src/` still works) and `variance`, which prints each type parameter's inferred variance for library types (`varj variance java.util.Iterator`) or types in given sources. Tested by `ui.CommandLineTest`, `ui.ShowVarianceTest` and `scripts/demo.sh`.
6. Repository files and v1.0.0 (2026-12-01, branch `repo-meta-files`): `CHANGELOG.md` (Keep a Changelog, SemVer; 1.0.0 is the modernized VarJ), `DEVELOPMENT.md`, `.editorconfig`, `.gitattributes`, `.dockerignore` (the devcontainer's build context went from the whole checkout to one file) and `.github/dependabot.yml`, modeled on sudoku-solver-modern. Tag `v1.0.0` after merging.
7. Repo 2 (`wildj`), Phase 1: the command-line interface (done, PR #2).
8. `wildj` CI (2026-12-04, PR #3): `.github/workflows/test.yml` runs `./gradlew build` with JDK 7's `rt.jar` (so the `jdk7ClassLibrary` tests run) and a smoke test of the launcher.
9. Repo 2, Phase 2: the JDT spike (done, PR #4), with `DEVELOPMENT.md` and `docs/jdt-lessons.md`.
10. Repo 2, Phase 3: the solver (done, PR #5).
11. Repo 2, Phase 4: signature-only rewriting, reordered to include the influence analysis (4a, 4b, 4c). Done: 4a (PR #6), 4b (PR #7), 4c (branch `sig-rewrite-edits`). Next, Phase 5.
12. Repo 2, Phase 5: method-body analysis. Done: 5a (PR #11), 5b (PR #13).
13. Repo 2, Phase 6: stats and the cross-check with VarJ's harness. Done: 6a (PR #14), 6b (PR #15).
14. Reordered 2026-12-05: the IDE plugin before any newer Java; the scope corrected to the features of Java 7 and older. Repo 2, Phase 7 (7a, 7b, 7c: what the plugin needs), and repo 3, `wildj-ide`, created private with its plan (`docs/roadmap.md` there). Java 8–11 rules become Phase 8, Java 12+ Phase 9.
