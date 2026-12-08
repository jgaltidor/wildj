# Guards for Java 12+ features

wildj's rules, like VarJ's, cover the features of Java 7 and older; the Java 8–11 guards (`docs/java8-guards.md`) give up rewrites near lambdas, method references and `var`. This document does the same for the features added from Java 12 to 25. The goal (decided 2026-12-08, for a first public release of the plugin): code using them must neither crash the analysis nor get a rewrite that breaks compilation. Precision can come later (the roadmap's Phase 9).

## How the rules were found

Written 2026-12-08 by probing first: small programs using each feature next to a declaration wildj could generalize, rewritten from signatures and with `--bodies`, then compiled with javac 21 and ECJ 3.46 (Eclipse's compiler). They're now wildj's examples (`examples/patterns`, `records`, `switch-expressions`, `no-rule-needed`, `java25-syntax`; `examples/README.md`).

- **No crash.** The analysis finished on every example, at `--source 21` and, for Java 22–25 syntax (unnamed variables and patterns, statements before `super(...)`, a compact source file), at `--source 25`.
- **Unsafe rewrites.** Without these rules, javac reported 21 errors in the rewrites from signatures, in three groups; ECJ reported the same ones except group 3's second case, a javac bug. Rules P, R and S below remove them all.
- **No rule needed** for sealed classes and interfaces, records' other members, local records, enums and interfaces, text blocks, a diamond with an anonymous class (Java 9), private interface methods (Java 9), or unnamed variables: the declarations near them are generalized, and the result compiles (`examples/no-rule-needed`).

The probe also found a Java 5 bug, in VarJ too: arguments after the first in a varargs position have no flow to the parameter (wildj issue #33). It's to fix in VarJ first, as Java ≤ 7 rules are.

## The rules

Each rule keeps declarations' types, so they fail the rewrite check, and no declaration whose value reaches them is rewritten either, as with the Java 8–11 guards (`SafetyFacts.newerJava`, collected by `InfluenceEdges.newerJava`). "The declarations that determine an expression's type" are VarJ's `nodesAffectingType`, as in `docs/java8-guards.md`.

**P. Patterns and type tests** (Java 16, 21). The declarations that determine the type of:
- the operand of an `instanceof` with a pattern (`s instanceof Cell<Animal> c`, `p instanceof Pair<A, B>(var a, var b)`, `p instanceof Pair(var a, var b)`);
- the operand of an `instanceof` against a type that isn't reifiable (`s instanceof Cell<Animal>`, legal since Java 16);
- the selector of a `switch` (statement or expression) with a pattern label.

Why: javac (and ECJ) reject a type test that isn't checked ("Source<CAP#1> cannot be safely cast to Cell<Animal>"). Against `Source<Animal>` the test `Cell<Animal>` is checked; once the operand is `Source<? extends Animal>`, it isn't. A record pattern without type arguments infers them from the operand's type, so generalizing the operand changes the types of the pattern's variables (with `--bodies`, `a` became `Object` and `return a` failed). Any pattern keeps its operand, even a reifiable one: simpler to state, and it costs only Java 16+ code.

**R. Records** (Java 16). In each record: its canonical constructor's parameters (implicit, compact or written), its accessors' returns (implicit or written) and its components' fields.

Why: javac requires a written accessor to return exactly its component's type ("invalid accessor method") and a written canonical constructor to take exactly the components' types ("invalid canonical constructor"). The implicit ones have no declaration wildj could rewrite, yet before this rule the influence graph treated them as changeable, so a value passed to one (`new Holder(s)`, `this(a)`, a compact constructor's `src = wrap(src)`) was generalized past what the constructor accepts. A compact constructor's parameters aren't written: `InfluenceEdges.compactParameters` maps the ones its body uses to the constructor's parameters by name, so flows to them have edges. A record's other members are ordinary methods, and a record type's own type parameters get variances as a class's do (`Pair<A, B>` is covariant in both).

**S. Switch expressions** (Java 14). A switch expression is treated as rule L treats a lambda: the declarations that determine its target type (by its context: `InfluenceEdges.fixContext`), and those that determine the type of each value it yields (not counting a nested switch expression's, lambda's or class's). A lambda that is a switch expression's value takes the switch expression's context.

Why, two cases:
- With `--bodies`, a switch expression used as a receiver (`(switch (k) { case 0 -> a; default -> b; }).get()`) isn't seen as a use of `a` and `b`, which became `Source<?>`, so `get()` returned a capture, not an `Animal` (VarJ's issue 9, for parentheses, is the same kind of gap).
- javac 21 rejects a switch expression whose target type is a captured wildcard: once `out` became `List<? super Source<Animal>>` (with `--bodies`) or a `Sink<? super Source<Animal>>` (from signatures), `out.add(switch ...)` fails with "<captured wildcard> is not public in null". ECJ accepts it, and javac accepts the same code with a conditional expression, so it's a javac bug; but projects built with Maven or Gradle compile with javac, so the rewrite is unsafe for them.

The second case needs only the call's receiver; keeping the whole target type and every value, as for a lambda, is simpler to state and to check. A switch expression assigned to a variable or returned (`Source<? extends Animal> r = switch ...`) compiled after rewriting, so S is partly defensive there.

All three rules apply at every source level; the features can't appear below Java 14, so results on Java ≤ 11 code, including the paper's libraries and the Java 8–11 libraries of `docs/newer-libraries.md`, don't change (`libraryTest`).

## Why they're sound

As for the Java 8–11 guards: a rewrite changes only the declared types of rewritten declarations, and the Java 7 rules make it type-correct along the influence graph's edges and through declarations' members. P, R and S keep every declaration whose type the features read without an edge: a type test's operand, a record's members whose types the language ties to its components, and a switch expression's target type and values. Keeping a declaration's type never breaks compilation, so the rules can only give up rewrites.

## Tests

`Java12GuardsTest` (fast tests, `./gradlew build`) analyzes the examples at source level 21 in both modes: each guarded declaration isn't rewritten, for its rule's reason; declarations away from the features still are; the originals and the rewritten copies compile with no errors with the running JDK's javac at `--release 21`; and `examples/java25-syntax` is analyzed at `--source 25` without failing (javac 21 can't compile it). Not done yet: one real Java 17+ library in `CompileCheckTest` (to choose), and compiling the Java 22–25 example with a JDK 25.
