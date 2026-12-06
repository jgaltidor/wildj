# Examples

Small Java programs that show why each of wildj's rewrite rules exists. Each directory is one example: its `.java` files, and a `README.md` with the rule, the rewrite that broke (or would break) without it, javac's error, where the rule lives in wildj, and the test that checks it.

A rewrite must never break compilation or change which method a call runs (`DEVELOPMENT.md`, "What makes a rewrite correct"). Most of these examples are rewrites that once did.

## Categories

- **`unsafe-rewrites/`**: a rewrite that broke compilation or changed behavior, and the rule that now prevents it. One is still **open** (`nested-type-arguments/`).
- **`precision/`**: a refinement that keeps rewrites a cruder sound rule gave up, with the argument that they're still safe.
- **`defensive/`**: a guard with no known example of a rewrite that breaks without it, kept to be safe (Phase 7c). Phase 8 may narrow or drop it.

## Index

| Example | Rule | Source | Origin |
|---|---|---|---|
| [`unsafe-rewrites/array-indexing`](unsafe-rewrites/array-indexing/) | A directly indexed array type argument keeps its type (`--bodies`) | Java 6 | VarJ issue 1 (JPaul) |
| [`unsafe-rewrites/conditional-branches`](unsafe-rewrites/conditional-branches/) | What determines a conditional's branch keeps its type | Java 6 | VarJ issue 2 (Guava) |
| [`unsafe-rewrites/overload-takes-over-call`](unsafe-rewrites/overload-takes-over-call/) | **Only the least specific overload's parameters change**: the motivating example | Java 6 | VarJ issue 3; this file new in wildj |
| [`unsafe-rewrites/ambiguous-overload`](unsafe-rewrites/ambiguous-overload/) | The overload rule, on the case found in Guava | Java 6 | VarJ issue 3 (Guava) |
| [`unsafe-rewrites/overload-rule-cases`](unsafe-rewrites/overload-rule-cases/) | The overload rule's design cases | Java 6 | VarJ issue 3 |
| [`unsafe-rewrites/missed-override`](unsafe-rewrites/missed-override/) | Overrides are tied together, also when erasures differ | Java 6 | VarJ issue 4 (JScience) |
| [`unsafe-rewrites/unseen-overloads-and-overrides`](unsafe-rewrites/unseen-overloads-and-overrides/) | Overloads and overrides in anonymous and local classes, intersection bounds, constructors | Java 6 | VarJ issue 5 |
| [`unsafe-rewrites/nested-private-members`](unsafe-rewrites/nested-private-members/) | "Private, used only through `this`" is checked in the whole top-level class | Java 6 | VarJ issue 6 (found by wildj) |
| [`unsafe-rewrites/varargs-overloads`](unsafe-rewrites/varargs-overloads/) | A fixed-arity method beats a varargs one, never the reverse | Java 6 | VarJ issue 7 (found by wildj) |
| [`unsafe-rewrites/variables-declared-together`](unsafe-rewrites/variables-declared-together/) | Variables declared together change together or not at all | Java 6 | VarJ issue 8 (found by wildj) |
| [`unsafe-rewrites/parenthesized-parameter`](unsafe-rewrites/parenthesized-parameter/) | `(p).m()` is a use of `p` (`--bodies`) | Java 6 | VarJ issue 9 |
| [`unsafe-rewrites/lambdas`](unsafe-rewrites/lambdas/) | Rule L: a lambda's results and target type | Java 11 | wildj Phase 7c |
| [`unsafe-rewrites/method-references`](unsafe-rewrites/method-references/) | Rule M: a method reference's method, target and qualifier | Java 11 | wildj Phase 7c |
| [`unsafe-rewrites/nested-type-arguments`](unsafe-rewrites/nested-type-arguments/) | **Open**: a value that becomes a nested type argument | Java 7 | found in wildj Phase 7c; VarJ has it too |
| [`precision/primitive-overloads`](precision/primitive-overloads/) | Overloads that can't take the same arguments don't compete | Java 6 | VarJ issue 3's refinement (Trove) |
| [`precision/enhanced-for`](precision/enhanced-for/) | An enhanced `for` bounds a parameter only by `iterator()` (`--bodies`) | Java 6 | wildj Phase 5a, taken into VarJ |
| [`defensive/var-locals`](defensive/var-locals/) | Rule V: a `var` local and its initializer | Java 11 | wildj Phase 7c |

"VarJ issue N" is unsafe rewrite N in VarJ's [`docs/known-unsafe-rewrites.md`](../varj/docs/known-unsafe-rewrites.md), which has the full analysis of each, and the rules' soundness arguments. Those examples are copied from VarJ's `src/test/resources/knownissues/`, where VarJ's own regression test checks them. When the `varj/` pin moves and VarJ adds an example, copy it here too (`DEVELOPMENT.md`, "Moving the VarJ pin").

## How they're tested

- The Java 6 and 7 examples: `CompileCheckTest` rewrites each one, from signatures and with `--bodies`, and compiles the original and the rewritten copy with JDK 8's javac (Java 7 source, JDK 7's `rt.jar`). The rewrite may add no error. It needs `JDK7_RT` and a JDK 8 (`JDK8_HOME`, or `JAVA8_HOME` in the devcontainer); without them it's skipped. The open example's test is `@Disabled` until its fix.
- The Java 11 examples: `Java8GuardsTest` checks each guarded declaration's reason, and that the original and the rewritten copy compile with the running JDK's javac at `--release 11`.

To try one by hand:

```sh
./gradlew installDist
build/install/wildj/bin/wildj rewrite --source 7 --jdk "$JDK7_RT" -d /tmp/out examples/unsafe-rewrites/overload-takes-over-call
diff -r -x wildj-edits.json examples/unsafe-rewrites/overload-takes-over-call /tmp/out
```

(`--source 11` with no `--jdk` for the Java 11 examples.)

## Adding an example

One directory per example, under the category that fits, named for what it shows (kebab-case). Give its classes their own package so examples don't clash. Add a `README.md` (the rule, the rewrite and the error, where the rule lives, the test), a row to the index above, and the directory to `CompileCheckTest`'s list (Java 6 and 7) or a test like `Java8GuardsTest` (newer Java).
