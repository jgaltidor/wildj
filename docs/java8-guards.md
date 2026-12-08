# Guards for Java 8–11 features (Phase 7c)

wildj's rules, like VarJ's, cover the features of Java 7 and older. A project in an IDE is usually at source level 8 or newer and uses lambdas, so wildj must not make a rewrite that breaks compilation near a feature it doesn't model. Phase 7c adds **guards**: rules that give up rewrites near those features rather than model them. Phase 8 will replace them with precise rules, one at a time.

Each guard keeps the declarations a feature reads as they are. They fail the rewrite check, so no declaration whose value reaches them is rewritten either: the rewrite check covers everything a declaration reaches (`DEVELOPMENT.md`, "The rewrite check and the edits"). `InfluenceEdges.newerJava` collects the declarations (`SafetyFacts.newerJava`), and `Rewrites.whyNotRewritable` gives the guard's reason.

## Why they're needed

The influence graph follows values through arguments, assignments, returns and enhanced `for` loops. It has no node for a lambda's parameters or result, nor for a method reference, so flows through them are lost. On `main` before 7c, wildj made rewrites like these, which javac rejects (VarJ's `knownissues/lambdas/` and `methodrefs/`; VarJ made them too):

```java
static Src<Box<String>> result(Box<String> x) {        // Src<R> { R get(); }
    Src<Box<String>> s = () -> x;
    return s;
}
// rewritten (before 7c):
static Src<? extends Box<String>> result(Box<? extends String> x) {
    Src<? extends Box<String>> s = () -> x;            // error: bad return type in lambda expression
    return s;
}
```

`x` flows to the lambda's result, which the graph doesn't see. As `Box<? extends String>`, `x` no longer fits the lambda's function type, whose result is `Box<String>`. The same happens with a block body (`return () -> { return y; };`), with a lambda given to a class-library method (`l.replaceAll(e -> b)`: `UnaryOperator<E>` takes `E` from `l`'s type), and with a method reference whose method's return type is generalized (`return MethodRefs::boxed;` with `Box<String> boxed()` becoming `Box<? extends String> boxed()`: "bad return type in method reference").

## The rules

A declaration fails the rewrite check if one of these holds. "The declarations that determine an expression's type" are VarJ's `nodesAffectingType`, the set the conditional-expression and unresolved-call rules use. A primitive-typed expression has none.

**L. Lambdas.** For each lambda expression:
1. *Its target type.* The declarations that determine it, by the lambda's context (`InfluenceEdges.fixContext`):
   - a variable's initializer, or an assignment's right side: the variable;
   - a `return` in a method: the method's return;
   - an argument of a method or constructor call: the parameter it's passed to (the last one for varargs), and the declarations that determine the types of the call's receiver and of all its arguments, since they decide the parameter's type through the receiver's type arguments or the call's type inference. If the method or constructor is generic, or it's a diamond `new C<>(...)`, the call's own context too, by the same rules, since its inference can use the call's target type.

   Parentheses, conditional branches and array initializers pass the context through. A cast gives the target type itself. Any other context (a statement, a receiver, another lambda's body) gives no declaration.
2. *Its results.* The declarations that determine the type of its expression body, or of each expression its block body returns (not counting nested lambdas' or classes' returns).

**M. Method references.** For each method reference (`expr::m`, `Type::m`, `super::m`, `Type::new`):
1. its target type, as for a lambda (L1);
2. the method or constructor it refers to: its return and its parameters;
3. for `expr::m`, the declarations that determine `expr`'s type, which decide the method referred to.

**F. Functional interface methods** (added 2026-12-07, `docs/newer-libraries.md`, "Unsafe rewrites found", 2; VarJ's unsafe rewrite 13). For each lambda and method reference, the parameters of the methods it implements: its target type's abstract methods with the function type's name and number of parameters, in the interface and the interfaces it extends (a function type can merge one from each), and in each component of an intersection target. An implicitly typed lambda's parameters take their types, an explicitly typed one's must equal them, and a referenced method or constructor must accept them. L1 and M1 keep the target type's declaration (the variable, the return, the parameter that holds the lambda), not the interface's method, which is declared elsewhere. Returns aren't kept: a lambda's results only need to be assignable to the function type's result, and a generalized return is a supertype of the old one. Matching by name and arity, not signature, keeps more than needed only for Object's methods redeclared in an interface, whose parameters aren't generic.

**V. `var` locals.** For each local declared with `var` (also in an enhanced `for`): the local itself, and the declarations that determine its initializer's type (or the type of the enhanced `for`'s expression). A `var` local's type isn't written, so it's never a rewrite target (`Declarations` skips it), and the stats don't count it.

The guards apply at every source level: the features can't appear below Java 8 (or 10 for `var`), so results on Java ≤ 7 code, including the paper's libraries, don't change.

## Why they're sound

A rewrite changes only the declared types of rewritten declarations. The Java 7 rules make sure a rewrite stays type-correct where values flow along the influence graph's edges, and where declarations are used through their members (declaration-site variance, and use-site variables with `--bodies`). The features above add places where a declaration's type is read without an edge:

- **A lambda's or method reference's function type** is derived from its target type, which comes from its context (L1, M1). Its body is then checked against the function type: its parameters get their types from it, its results must be compatible with its result type (L2), and a referenced method's signature must fit it (M2, M3). A guard keeps every declaration that feeds the target type, the function type's parameters (F), the results, or the referenced method's signature, so none of the types the check compares changes, except the function type's result, which can only become more general. The lambda body's own expressions are ordinary code: flows from them to declarations have edges as before.
- **A `var` local's type** is its initializer's type, not a type wildj chooses. The rewrite check assumes that every declaration reached takes its own new type. A `var` local instead takes its initializer's new type, which may differ (capture and its upward projection, a method parameter's use-site type with `--bodies`). V keeps the initializer's declarations, so the local's type doesn't change.

Keeping a declaration's type never breaks compilation, so a guard can only give up rewrites. Each rule reads the features directly from JDT's AST and bindings, so a user can see why a declaration wasn't rewritten: the reason names the feature.

## Which guards are needed, and which are defensive

Run on the inputs, `main` before 7c breaks four places (F's example, VarJ's `knownissues/functionalmethods/`, four more without F): `Lambdas.result`, `blockResult` and `replace` (L2) and `MethodRefs.supplier` (M2, the return). The other guarded examples compile with or without the guards: a lambda assigned to a variable whose type is generalized (L1, by itself), a referenced method's parameter (M2), a method reference's qualifier (M3), and `var` locals (V). Those guards are **defensive**. No example that breaks without them is known yet, but showing that they're safe to remove takes the analysis Phase 8 is for. Phase 8 removes or narrows them one at a time, each with its own argument and tests.

## In VarJ

The guards were ported to VarJ (2026-12-06, VarJ PR #36, its unsafe rewrite 11, retagged into `v1.0.0`), as the roadmap's approach for Java 8–11 rules asks, and the examples moved there. On the examples, both tools make the same rewrites and the same per-item stats, in both modes. The port differs in three details, none of which changes those results:
- VarJ also fixes a lambda's explicitly typed parameters (L3 there). wildj doesn't need to: a lambda parameter isn't one of its declarations (`Declarations`), so it's never rewritten. VarJ, which did count lambda parameters, no longer counts them, nor `var` locals, as declarations in its stats, matching wildj.
- VarJ finds a lambda's context with its `destinationNode()`, which for a `return` inside another lambda's block body names the enclosing method, so VarJ keeps that method's return too, which wildj doesn't (`fixContext` gives no declaration there). VarJ is more conservative there.
- VarJ finds the method a method reference refers to through ExtendJ's function descriptor of its target type; wildj through JDT's binding. They should agree wherever both resolve the reference.
- For a lambda or method reference passed to a generic call, L1 also keeps the call's own context. VarJ's check (`call.decl() instanceof GenericMethodDecl`) never holds for a call whose type arguments are inferred, whose `decl()` is the instantiated method, so VarJ doesn't keep that context, and wildj (`getMethodDeclaration().getTypeParameters()`) does. Found 2026-12-07 while porting unsafe rewrite 14; no example that breaks VarJ is known yet. To fix in VarJ.

On Java 8+ code these could make VarJ give up a few more rewrites than wildj.

Rule F was written in VarJ first (VarJ PR #38, its unsafe rewrite 13, retagged into `v1.0.0`), then ported. VarJ finds the abstract methods through ExtendJ's `collectAbstractMethods()` of the target type, wildj by name and arity in the target's interfaces. VarJ skips an intersection target, which ExtendJ can't parse anyway. On the example both tools make the same rewrite (`Maker.make`'s return).

## Considered and not adopted: Java 8's inference of generic calls

The roadmap also listed "the inference of a generic call whose result is a poly expression" (Java 8's target typing). A rule that kept every inferred generic call's arguments, and its target for a poly expression, was tried. At source level 8 it gave up about a third of the rewrites on the paper's libraries (Apache 292 to 185 edits, Guava 258 to 167, JPaul 112 to 102). Yet the rewrites it gave up add no javac errors at `-source 8` on Apache, Guava, JPaul or Trove (JScience wasn't run). The examples that seemed to justify it (`new Box<>(inner)`, `return wrap(s)`) fail under Java 7's javac as well. They're a Java 7 bug that VarJ has too (`docs/nested-type-arguments.md`), not a Java 8 one, so the rule was dropped. No example was known where a rewrite that Java 7's inference accepts fails under Java 8's. Guava 33 has one (2026-12-07, `docs/newer-libraries.md`, "Unsafe rewrites found", 3): a generic method's return generalized, in a call that's another generic call's argument. It got its own, narrower rule (VarJ's unsafe rewrite 14, `InfluenceEdges.nestedInference`): only the inner method's return keeps its type, at every source level, since valid Java 7 code compiled as Java 8 breaks too. On the paper's libraries no rewrite changes.

## Tests

- `Java8GuardsTest` analyzes the examples (VarJ's `varj/src/test/resources/knownissues/lambdas/`, `methodrefs/`, `functionalmethods/` and `varlocals/`) at source level 11, in both modes. Each guarded declaration isn't rewritten, for its rule's reason; a declaration away from the features (`Lambdas.plain`) still is; `var` locals aren't declarations. The originals and the rewritten copies both compile with no errors with the running JDK's javac at `--release 11`.
- On the paper's libraries nothing changes: the oracle tests and `CompileCheckTest` (`./gradlew libraryTest`) pass as before. The same libraries analyzed at `--source 8` give the same edits as at 7.
- On real Java 8+ code (Guava 33, Commons Collections 4, JGraphT; Phase 7d, `docs/newer-libraries.md`), `CompileCheckTest` found that the guards missed a functional interface's own method (an explicitly typed lambda and constructor references that implement it: fixed by rule F), plus a Java 8 inference case and a Java 7 bug. All three are fixed; `oracle/newer-compile-differences.tsv` lists none.
