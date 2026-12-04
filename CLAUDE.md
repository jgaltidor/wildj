# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

`wildj`: a reimplementation of VarJ's analysis on Eclipse JDT, so it handles current Java. VarJ infers the definition-site variance of Java generic type parameters and rewrites sources to add or generalize use-site wildcards (`? extends`/`? super`). It is the research artifact for the OOPSLA 2014 paper *Refactoring Java Generics by Inferring Wildcards, In Practice*. VarJ is built on ExtendJ, which stops at Java 11.

The plan has a library and CLI here, and IDE plugins later in a separate repo, `wildj-ide` (Eclipse first, then VS Code through jdt.ls).

**Status:** planning only. There's no code or build yet; the next step is Phase 1, the JDT spike (`docs/roadmap.md`, "Repo 2", "Phases"). Update this file once a build and code exist (or rerun `/init`).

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

Ask the user before Phase 1: the license, the minimum Java version (JDT Core needs 17 or later), and the scope (port only rules VarJ already has, plus rules for Java 12+ features designed here).

## What makes a rewrite correct

- The refactoring makes code more general in a type-safe way. A rule may give up rewrites, but must never allow one that breaks compilation.
- Prefer sound rules over precise but unsound ones, and simple rules users can understand over complicated ones.
- Give up return-type generalizations before parameter ones: a more specific return type doesn't make a method less reusable; generalizing parameters is what adds reusability.
- A rewrite must not change which method a call resolves to, even when the new target is more specific: a refactoring preserves behavior.
- Check rewrites by compiling the rewritten code and comparing javac's error set with the original's (some analyzed libraries already have errors), not by expecting a clean compile.
- More rewrites than VarJ isn't wrong if the rewritten code still compiles. Differences from VarJ must be explained, not necessarily eliminated.

## VarJ, the reference

VarJ's local clone is `../VarJ` (`~/Documents/mywork/repos/VarJ`); read its `CLAUDE.md` for its commands. What `wildj` builds on:
- **The test oracle.** On Java ≤ 11 code, both tools should infer the same variances and propose the same rewrites, or explain the difference. VarJ's experiment harness (`scripts/experiments.py`, `experiments/libraries.json`) compares totals and per-item lists; `InferStats --details` writes the per-item IDs (`docs/phase6-tests-harness.md`), which `wildj` should produce identically, with per-item outputs in sorted order.
- **The rules and their pitfalls.** `docs/known-unsafe-rewrites.md`: five kinds of unsafe rewrite found in the 2014 analysis, the sound rules that fixed them, and the lessons; `wildj` should avoid all five. `docs/jastadd-lessons.md`, "What JastAdd made easy, and what it didn't": write each rule as a pure function over the program's facts (JDT bindings here), with caching and evaluation phases kept outside the rules.
- **The analyzed class library changes results.** VarJ's references analyze against JDK 7's `rt.jar` (VarJ's `tools/fetch-jdk7-rt.sh`); Java 8's default methods make `Consumer`, `Comparator`, `Spliterator` and `Iterable` invariant under the paper's definition (VarJ's `docs/phase5-devcontainer.md`).
- The paper's libraries are in VarJ's `analyzed_libs/`.

## Conventions

Carried over from VarJ:
- Each phase or change gets its own branch off `main` and its own PR. Commit or push only when the user asks.
- Keep a `CHANGELOG.md` (Keep a Changelog, SemVer) once there's code; add notable changes to `[Unreleased]` in the same PR.
- New tools emit per-item outputs in sorted order, so runs can be compared line by line.
