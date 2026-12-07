# Examples

Small Java programs that show why each of wildj's rewrite rules exists: a rewrite that broke compilation, or changed which method a call runs, without the rule. A rewrite must never do either (`DEVELOPMENT.md`, "What makes a rewrite correct").

Each example lives in one place:
- **Rules that come from VarJ** have their examples in VarJ's [`src/test/resources/knownissues/`](../varj/src/test/resources/knownissues/), through the `varj/` submodule. VarJ's own regression test checks them there, and its [`docs/known-unsafe-rewrites.md`](../varj/docs/known-unsafe-rewrites.md) explains each one: the rewrite, javac's error, the rule and why it's sound. They aren't copied here.
- **wildj's own examples** are in this directory, one directory each with a `README.md` (the rule, the rewrite and the error, where the rule lives in wildj, the test). An example that explains a VarJ rule moves into VarJ's `knownissues/` when VarJ takes it, and its row below then points there.

## Index

wildj's own examples:

| Example | Rule | Source | Status |
|---|---|---|---|
| [`unsafe-rewrites/lambdas`](unsafe-rewrites/lambdas/) | Rule L: a lambda's results and target type ([`docs/java8-guards.md`](../docs/java8-guards.md)) | Java 11 | to move into VarJ (the guards' port) |
| [`unsafe-rewrites/method-references`](unsafe-rewrites/method-references/) | Rule M: a method reference's method, target and qualifier | Java 11 | to move into VarJ (the guards' port) |
| [`defensive/var-locals`](defensive/var-locals/) | Rule V: a `var` local and its initializer | Java 11 | to move into VarJ (the guards' port) |

VarJ's examples (in `varj/src/test/resources/knownissues/`; "issue N" is unsafe rewrite N in VarJ's `docs/known-unsafe-rewrites.md`):

| Example | Rule | Kind | Where wildj implements it |
|---|---|---|---|
| [`arraycapture`](../varj/src/test/resources/knownissues/arraycapture/) | A directly indexed array type argument keeps its type (`--bodies`); issue 1 | unsafe rewrite | `BodyUses`, `BodyBounds` |
| [`conditional`](../varj/src/test/resources/knownissues/conditional/) | What determines a conditional's branch keeps its type; issue 2 | unsafe rewrite | `SafetyFacts.conditionalBranch` |
| [`overload`](../varj/src/test/resources/knownissues/overload/) | The overload rule, on the case found in Guava; issue 3 | unsafe rewrite | `Overloads` |
| [`overloadrule`](../varj/src/test/resources/knownissues/overloadrule/) | The overload rule's design cases; issue 3 | unsafe rewrite | `Overloads` |
| [`overloadtakeover`](../varj/src/test/resources/knownissues/overloadtakeover/) | **Why only the least specific overload's parameters change**: the overload rule's motivating example; issue 3 | unsafe rewrite | `Overloads` |
| [`bridge`](../varj/src/test/resources/knownissues/bridge/) | Overrides are tied together, also when erasures differ; issue 4 | unsafe rewrite | `InfluenceEdges.overriding` |
| [`scopes`](../varj/src/test/resources/knownissues/scopes/) | Overloads and overrides in anonymous and local classes, intersection bounds, constructors; issue 5 | unsafe rewrite | `InfluenceEdges`, `Overloads` |
| [`nestedprivate`](../varj/src/test/resources/knownissues/nestedprivate/) | "Private, used only through `this`" is checked in the whole top-level class; issue 6 | unsafe rewrite | `PrivateThisUses` |
| [`varargs`](../varj/src/test/resources/knownissues/varargs/) | A fixed-arity method beats a varargs one, never the reverse; issue 7 | unsafe rewrite | `Overloads` |
| [`shareddecl`](../varj/src/test/resources/knownissues/shareddecl/) | Variables declared together change together or not at all; issue 8 | unsafe rewrite | `InfluenceEdges.declaredTogether` |
| [`parens`](../varj/src/test/resources/knownissues/parens/) | `(p).m()` is a use of `p` (`--bodies`); issue 9 | unsafe rewrite | `BodyUses` |
| [`typevarparams`](../varj/src/test/resources/knownissues/typevarparams/) | A parameter whose type is a type variable keeps its type, in every method and constructor ([`docs/nested-type-arguments.md`](../docs/nested-type-arguments.md)); issue 10 | unsafe rewrite | `InfluenceEdges.signatureFacts` |
| [`primitive`](../varj/src/test/resources/knownissues/primitive/) | Overloads that can't take the same arguments don't compete; issue 3's refinement | precision | `Overloads.mayTakeSameArguments` |
| [`enhancedfor`](../varj/src/test/resources/knownissues/enhancedfor/) | An enhanced `for` bounds a parameter only by `iterator()` (`--bodies`) | precision | `BodyUses` |

## Categories (wildj's own examples)

- **`unsafe-rewrites/`**: a rewrite that broke compilation or changed behavior, and the rule that now prevents it (or **open**, if none does yet).
- **`defensive/`**: a guard with no known example of a rewrite that breaks without it, kept to be safe (Phase 7c). Phase 8 may narrow or drop it.
- A refinement that keeps rewrites a cruder sound rule gave up would go in **`precision/`** (VarJ's `primitive` and `enhancedfor` are of that kind).

## How they're tested

- The Java 6 and 7 examples (all VarJ's now): `CompileCheckTest` rewrites each one, from signatures and with `--bodies`, and compiles the original and the rewritten copy with JDK 8's javac (Java 7 source, JDK 7's `rt.jar`). The rewrite may add no error. It needs `JDK7_RT` and a JDK 8 (`JDK8_HOME`, or `JAVA8_HOME` in the devcontainer); without them it's skipped.
- The Java 11 examples: `Java8GuardsTest` checks each guarded declaration's reason, and that the original and the rewritten copy compile with the running JDK's javac at `--release 11`.

To try one by hand:

```sh
./gradlew installDist
build/install/wildj/bin/wildj rewrite --source 7 --jdk "$JDK7_RT" -d /tmp/out varj/src/test/resources/knownissues/typevarparams
diff -r -x wildj-edits.json varj/src/test/resources/knownissues/typevarparams /tmp/out
```

(`--source 11` with no `--jdk` for wildj's Java 11 examples in this directory.)

## Adding an example

For a rule that comes from VarJ or belongs there, add the example to VarJ's `knownissues/` (in VarJ's own terms), move the `varj/` pin, and add a row above and the name to `CompileCheckTest`'s list. For a wildj-only rule: one directory here, under the category that fits, named for what it shows (kebab-case), with its classes in their own package, a `README.md`, a row above, and a test (`CompileCheckTest` for Java 6 and 7, a test like `Java8GuardsTest` for newer Java).
