# java25-syntax

Java 22–25 syntax: unnamed variables and patterns (`_`, Java 22), statements before `super(...)` (Java 25) and a compact source file with an instance `main` (`Main.java`, Java 25). wildj analyzes it at `--source 25` without failing and generalizes the four `Source<Object>` declarations. The running JDK's javac (21) can't compile it, so the rewrites aren't compile-checked yet (`docs/java12-guards.md`, "Tests").

**Test:** `Java12GuardsTest.java25Syntax`.
