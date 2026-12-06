# An enhanced `for` over a parameter

**Refinement of the method-body rules:** `for (Box<Number> b : boxes)` bounds `boxes`'s type argument only by the `iterator()` call. The loop variable receives an element, and an element of `List<? extends Box<Number>>` is a `Box<Number>`, so `boxes` can become `List<? extends Box<Number>>`. VarJ also compared the loop variable's type with the parameter's, which is sound but kept 9 parameters in JPaul from getting a wildcard. Decided in wildj (Phase 5a) and taken into VarJ (its PR #33). In wildj, `BodyUses`.

Copied from VarJ's `src/test/resources/knownissues/enhancedfor/` (pinned `v1.0.0`); the file's comment refers to VarJ's `experiments/explained-differences.md`.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
