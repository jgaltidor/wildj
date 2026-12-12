# Examples

Small Java programs that show why each of wildj's rewrite rules exists: a rewrite that broke compilation, or changed which method a call runs, without the rule. A rewrite must never do either (`DEVELOPMENT.md`, "What makes a rewrite correct").

Each example lives in one place, with the tool that has the rule (`docs/roadmap.md`, "Where examples live"):
- **Rules that VarJ has**, every rule so far, including the Java 8–11 guards, have their examples in VarJ's [`src/test/resources/knownissues/`](../varj/src/test/resources/knownissues/), through the `varj/` submodule. VarJ's own regression test checks them there, and its [`docs/known-unsafe-rewrites.md`](../varj/docs/known-unsafe-rewrites.md) explains each one: the rewrite, javac's error, the rule and why it's sound. They aren't copied here.
- **wildj's own rules**, for Java 12+ features ExtendJ can't parse, have their examples in this directory, one directory each with a `README.md` (the rule, the rewrite and the error, where the rule lives in wildj, the test). See "wildj's own examples" below.

## Index

VarJ's examples ("issue N" is unsafe rewrite N in VarJ's `docs/known-unsafe-rewrites.md`):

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
| [`arraystore`](../varj/src/test/resources/knownissues/arraystore/) | A value stored into an array element flows to the array's declaration and is bounded by its element type (`--bodies`); a store into an array with no declaration keeps the value's type; issue 12 | unsafe rewrite | `InfluenceEdges.arrayDecl`, `BodyBounds.flowBounds`, `SafetyFacts.untrackedArrayStore` |
| [`nestedinference`](../varj/src/test/resources/knownissues/nestedinference/) | A generic method's return keeps its type when a call to it is an argument of a call that infers its type arguments: Java 8 infers both together ([`docs/newer-libraries.md`](../docs/newer-libraries.md), 3); issue 14; Java 8 | unsafe rewrite | `InfluenceEdges.nestedInference` |
| [`varargsarguments`](../varj/src/test/resources/knownissues/varargsarguments/) | Every argument from position n-1 on of a variable arity invocation flows to the varargs parameter (methods and constructors); issue 15 | unsafe rewrite | `InfluenceEdges.argument` |
| [`enumconstants`](../varj/src/test/resources/knownissues/enumconstants/) | An enum constant's arguments, `ONE(x)`, flow to the enum's constructor, also with a class body or varargs; issue 17 | unsafe rewrite | `InfluenceEdges.destination`, `InfluenceEdges.calledConstructor` |
| [`anonymousarguments`](../varj/src/test/resources/knownissues/anonymousarguments/) | An argument of `new C(x) { ... }` flows to the constructor of `C` the anonymous class calls; issue 18 | unsafe rewrite | `InfluenceEdges.calledConstructor` |
| [`parseerrors`](../varj/src/test/resources/knownissues/parseerrors/) | No declaration in a file with syntax errors is generalized, nor one that reaches it. VarJ can't parse its type annotation; JDT can, so wildj's type-annotation guard applies instead; issue 16; Java 8 | unsafe rewrite | `InfluenceEdges.fixAll`; `SyntaxErrorsTest` |
| [`lambdas`](../varj/src/test/resources/knownissues/lambdas/) | Rule L: a lambda's target type, results and explicit parameters ([`docs/java8-guards.md`](../docs/java8-guards.md)); issue 11; Java 8 | unsafe rewrite (guard) | `InfluenceEdges.newerJava` |
| [`methodrefs`](../varj/src/test/resources/knownissues/methodrefs/) | Rule M: a method reference's target type, method and qualifier; issue 11; Java 8 | unsafe rewrite (guard) | `InfluenceEdges.newerJava` |
| [`functionalmethods`](../varj/src/test/resources/knownissues/functionalmethods/) | Rule F: the parameters of the method a lambda or method reference implements ([`docs/java8-guards.md`](../docs/java8-guards.md)); issue 13; Java 8 | unsafe rewrite (guard) | `InfluenceEdges.functionalMethods` |
| [`varlocals`](../varj/src/test/resources/knownissues/varlocals/) | Rule V: a `var` local and its initializer; issue 11; Java 10 | defensive guard | `InfluenceEdges.newerJava`, `Declarations` |
| [`primitive`](../varj/src/test/resources/knownissues/primitive/) | Overloads that can't take the same arguments don't compete; issue 3's refinement | precision | `Overloads.mayTakeSameArguments` |
| [`enhancedfor`](../varj/src/test/resources/knownissues/enhancedfor/) | An enhanced `for` bounds a parameter only by `iterator()` (`--bodies`) | precision | `BodyUses` |

wildj's own examples (Java 12+, `docs/java12-guards.md`):

| Example | Rule | Kind | Where wildj implements it |
|---|---|---|---|
| [`patterns`](patterns/) | Rule P: an `instanceof` pattern's or non-reifiable type test's operand, and a pattern `switch`'s selector; Java 16, 21 | unsafe rewrite (guard) | `InfluenceEdges.typeTest` |
| [`records`](records/) | Rule R: a record's canonical constructor's parameters, accessors' returns and components, implicit or written; Java 16 | unsafe rewrite (guard) | `InfluenceEdges.record`, `compactParameters` |
| [`switch-expressions`](switch-expressions/) | Rule S: a switch expression's target type and values, as for a lambda; Java 14 | unsafe rewrite (guard) | `InfluenceEdges.switchExpression` |
| [`no-rule-needed`](no-rule-needed/) | Sealed types, local types, text blocks, anonymous diamonds, private interface methods: no rule needed | precision | (none) |
| [`java25-syntax`](java25-syntax/) | Java 22–25 syntax is analyzed without failing | robustness | (none) |

Kinds: an **unsafe rewrite** is one that broke compilation or changed behavior, and the rule now prevents it; a **guard** gives up rewrites near a feature instead of modeling it; a **defensive guard** has no known example that breaks without it, and is kept to be safe (Phase 8 may narrow or drop it); a **precision** change keeps rewrites that a cruder sound rule gave up.

## How they're tested

- The Java 6 and 7 examples: `CompileCheckTest` rewrites each one, from signatures and with `--bodies`, and compiles the original and the rewritten copy with JDK 8's javac (Java 7 source, JDK 7's `rt.jar`). The rewrite may add no error. It needs `JDK7_RT` and a JDK 8 (`JDK8_HOME`, or `JAVA8_HOME` in the devcontainer); without them it's skipped.
- The Java 8 and 10 examples (`lambdas`, `methodrefs`, `functionalmethods`, `varlocals`): `Java8GuardsTest` checks each guarded declaration's reason, and that the original and the rewritten copy compile with the running JDK's javac at `--release 11`.
- wildj's own examples: `Java12GuardsTest` checks each guarded declaration's reason, and that the original and the rewritten copy compile with the running JDK's javac at `--release 21` (`java25-syntax` is only analyzed, at `--source 25`).
- `varargsarguments`, `enumconstants`, `anonymousarguments`: in `CompileCheckTest`'s lists. `parseerrors` (Java 8 type annotations): `Java8GuardsTest.typeAnnotationsInVarjsParseErrorsExample`; wildj's own syntax-error case is `SyntaxErrorsTest`.
- `nestedinference` (Java 8 calls in Java 7 syntax): `CompileCheckTest.nestedInferenceCompilesAsJava8AfterRewriting` analyzes and compiles it at 1.8 with JDK 8's javac, and `RewriteLogTest` checks wildj's edits against VarJ's log.

To try one by hand:

```sh
./gradlew installDist
build/install/wildj/bin/wildj rewrite --source 7 --jdk "$JDK7_RT" -d /tmp/out varj/src/test/resources/knownissues/typevarparams
diff -r -x wildj-edits.json varj/src/test/resources/knownissues/typevarparams /tmp/out
```

(`--source 11` with no `--jdk` for the Java 8 and 10 examples.)

## Adding an example

For a rule that VarJ has or should have (Java 11 and older), add the example to VarJ's `knownissues/` (in VarJ's own terms), move the `varj/` pin, and add a row above and the name to `CompileCheckTest`'s list (or a test like `Java8GuardsTest` for Java 8+). For a wildj-only rule (Java 12+): one directory here, named for what it shows (kebab-case), with its classes in their own package, a `README.md`, a row in a "wildj's own examples" table above, and a test.
