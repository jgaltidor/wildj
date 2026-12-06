# The overload rule's design cases

**Rule:** the overload rule (see `overload-takes-over-call/`); in wildj, `jdt/Overloads`.

The cases from the rule's design, each of which defeats a weaker rule: `steal` (the motivating example), overloads that would get different wildcard kinds (`kinds`), a type argument nested in a supertype (`Sub<A> extends Super<List<A>>`), the same type at another position, and an overload that would become newly applicable. Under the rule each compiles, and calls resolve as before. For the generic ones, wildj decides the simple cases of Java's inference (`Overloads.fitsGeneric`) and keeps the others fixed.

Copied from VarJ's `src/test/resources/knownissues/overloadrule/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 3 (the table of cases).

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
