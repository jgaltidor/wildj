# Java 8+ libraries (Phase 7d)

The paper's five libraries are Java ≤ 7 code, so they can't show whether wildj's rewrites are safe in code that uses Java 8+ features. Phase 7c's guards (`docs/java8-guards.md`) were checked only on small examples. Phase 7d adds real Java 8+ libraries to the compile check: wildj rewrites them, and the rewritten sources must have no javac errors the originals don't. It comes first in `wildj-ide`'s Phase 4b (Java 8–11 projects), which then checks the same libraries as Eclipse projects.

## The libraries

Chosen 2026-12-07:

| Library | Version | Source level | Files | Why |
|---|---|---|---|---|
| Guava (`-jre`) | 33.8.0 | 8 | 610 | The paper's Guava a decade later: lambdas, method references, default methods. |
| Apache Commons Collections | 4.6.0 | 8 | 367 | The successor of the paper's `collections-generic`. |
| JGraphT (`jgrapht-core`) | 1.5.3 | 11 | 463 | A library outside the paper, at Java 11. It has no `var` locals, so guard V isn't exercised. |

Left out: Eclipse Collections and Vavr (mostly generated code), Commons Lang 3 (few generics), application projects (too many dependencies; later if needed). Trove, JScience and JPaul have no Java 8+ versions.

`scripts/fetch-newer-libs.sh` downloads each library's sources jar and the jars it compiles against from Maven Central, at pinned versions checked against pinned SHA-256 sums, into `newer_libs/` (gitignored): `newer_libs/<library>/src/` and `lib/`. Nothing is committed. Licenses: Apache-2.0 (Guava and its annotations, Commons Collections, Commons Codec, JHeaps), EPL-2.0 or LGPL-2.1 (JGraphT), MIT (apfloat).

`module-info.java` (Guava, JGraphT) is left out of the analysis and of the compile: the libraries are compiled on the classpath.

### Class libraries

The analyzed class library changes the results (`CLAUDE.md`, "The analyzed class library changes results"), and here it decides whether the libraries compile at all:
- **Guava** uses Java 9+ APIs (`CRC32C`, `VarHandle`) behind run-time checks, so JDK 8's `rt.jar` (or `--release 8`) can't compile it. It's analyzed against the running JDK (21) and compiled with `-source 8 -target 8`.
- **Commons Collections** needs Java 8's class library. Against JDK 21's, its `addFirst` and `addLast` clash with `SequencedCollection`'s, in JDT and in javac. It's analyzed against JDK 8 (`JDK8_HOME` or `JAVA8_HOME`; the case is skipped without one) and compiled with `--release 8`.
- **JGraphT** is analyzed against the running JDK and compiled with `--release 11`.

javac is the running JDK's (21). JDT reports errors in Guava's originals that javac doesn't (`AbstractFutureState`'s private nested `AtomicHelper` "cannot be resolved", and an inference error in `ClosingFuture`). wildj prints them and goes on.

## The tests

`CompileCheckTest.newerLibrariesCompileAfterRewriting` and `...WithBodies`, tagged `libraries` (`./gradlew libraryTest`), one case per library (`NewerLibraries`). Each is skipped if the library isn't fetched. The new errors that remain are listed, with their cause, in `src/test/resources/oracle/newer-compile-differences.tsv`. The test fails on an error that isn't listed, and on a listed one that's gone, so each fix removes its lines.

Cost, measured on the user's Mac: Guava takes about 30 s to analyze (about 2 GB of heap) and 2.4 s to compile, in each mode; the other two about 4 s and 1.3 s. The six cases add about 1.5 minutes to `libraryTest`. `libraryTest` now runs with a 4 GB heap (Gradle's default is 512 MB, which Guava's analysis overruns).

## Unsafe rewrites found

The first run (2026-12-07) found three kinds, each reduced below. Each gets its own pull request and leaves `newer-compile-differences.tsv`. All three are fixed; no error remains. Decided 2026-12-07: land the check first, with the errors listed, then fix them one at a time.

### 1. Array element store (Java 7; `--bodies`): fixed

Commons Collections, `TreeBidiMap` (3 errors) and `CompositeMap` (1):

```java
class ArrayStore<K, V> {
    Map<K, V>[] maps;

    Set<K> add(Map<K, V> m) {     // --bodies: Map<K, ?> m
        maps[0] = m;              // error: Map<K,CAP#1> cannot be converted to Map<K,V>
        return m.keySet();
    }
}
```

Storing a value into an array element (`a[i] = m`) isn't a flow in the influence graph, so with `--bodies` the parameter's use-site variance comes only from `m.keySet()`. It's a Java 7 bug: VarJ `v1.0.0` makes the same rewrite, and JDK 8's javac rejects it at `-source 7`. By the roadmap's approach it's fixed in VarJ first, as its unsafe rewrite 12 (decided 2026-12-07: `v1.0.0` is retagged with it), then ported, with the `varj/` pin moved.

**Fixed 2026-12-07** (VarJ PR #37; branch `array-element-store` here). The store's destination is the indexed array's declaration, also through `this.a[i]`, `x.a[i]`, `(a)[i]`, `a[i][j]` and `m()[i]` (VarJ took the left of the whole qualified name, so `this.a[i] = b` had no flow even in signature analysis), and `--bodies` bounds the parameter by the element type (`InfluenceEdges.arrayDecl`, `BodyBounds.flowBounds`). A value stored into an array with no declaration (a cast, a conditional) keeps its type (`SafetyFacts.untrackedArrayStore`). VarJ's `docs/known-unsafe-rewrites.md`, section 12, has the rule and its example, `knownissues/arraystore/`. The four Commons Collections errors are gone, and only Apache's `--bodies` results change among the paper's libraries, as in VarJ.

### 2. A functional interface's method (Java 8): fixed

Guava, `RemovalListeners` (an explicitly typed lambda) and `CollectSpliterators` (four constructor references, `FlatMapSpliteratorOfObject::new`):

```java
interface Listener<K> {
    void on(Box<K> box);          // --bodies: Box<?> box
}
static <K> Listener<K> explicit() {
    return (Box<K> box) -> System.out.println(box);
    // error: incompatible parameter types in lambda expression
}
```

A lambda or method reference implements its functional interface's method without a declaration of its own, so nothing ties it to that method's parameters and return the way overriding ties a method to the one it overrides. An explicitly typed lambda's parameter types must equal the function type's, and a referenced method or constructor must accept its parameters. 7c's guards keep a lambda's target type (L1) and a method reference's method (M2), not the interface method's own declarations. In Guava the constructor references break signature-only (`Factory`'s `Function<? super InElementT, OutSpliteratorT>` parameter becomes `Function<? super InElementT, ? extends OutSpliteratorT>`, which `FlatMapSpliteratorOfObject`'s constructor doesn't accept), and the lambda in both modes.

A guard that would fix it, in the style of 7c's: for each lambda or method reference, the parameters and return of its function type's method (JDT's `getFunctionalInterfaceMethod()`), when declared in the sources, fail the rewrite check. By the roadmap's approach it's prototyped in VarJ, which has the 7c guards (its unsafe rewrite 11), then ported.

**Fixed 2026-12-07** (VarJ PR #38, its unsafe rewrite 13; branch `functional-interface-methods` here): rule F (`docs/java8-guards.md`). The guard keeps only the parameters: a lambda's results only need to be assignable to the function type's result, so a generalized return is safe. It keeps every abstract method the function type merges (an interface inheriting one from each of two interfaces), and each component of an intersection target. VarJ's `docs/known-unsafe-rewrites.md`, section 13, has the soundness argument and the example, `knownissues/functionalmethods/`. The 10 errors are gone in both modes. Guava loses 6 rewrites in each mode (348 to 342, 449 to 443): `RemovalListener.onRemoval`'s and `CollectSpliterators.FlatMapSpliterator.Factory`'s parameters and the declarations that reach them. Commons Collections, JGraphT and the paper's libraries don't change.

### 3. A generic method's return in nested inference (Java 8): fixed

Guava, `MultimapBuilder`:

```java
static <V> Supplier<List<V>> lists() { ... }   // rewritten: Supplier<? extends List<V>>
static <V> List<V> take(Supplier<? extends List<V>> s) { ... }
static <V> List<V> nested() {
    return take(lists());   // error: cannot infer type-variable(s) V#1,CAP#1,V#2
}
```

`take(lists())` compiles only with Java 8's inference, which infers `lists()`'s `V` from `take`'s parameter. Java 7's javac rejects the original ("List<Object> cannot be converted to List<V>"). With the rewritten return, inference must capture `? extends List<V>` while `V` is still an inference variable, and javac gives up. `docs/java8-guards.md` ("Considered and not adopted") dropped a rule for Java 8's inference because no example was known where a rewrite Java 7's inference accepts fails under Java 8's. This is one. A narrow rule could keep the return of a generic method whose return type mentions its own type parameters, when a call to it is an argument of another generic call (a poly expression), at source level 8 or newer only, so the paper's libraries at 7 don't change. To design, measure and prototype in VarJ.

**Fixed 2026-12-07** (VarJ PR #39, its unsafe rewrite 14; branch `nested-inference` here): `InfluenceEdges.nestedInference`. The return of a generic method keeps its type when a call to it is a poly expression (called without type arguments, with a return type that mentions the method's own type parameters, JLS 15.12) and an argument of a call that infers its type arguments (a generic method or constructor called without type arguments, or a diamond), through parentheses and conditional branches. Two findings changed the plan:

- **Every source level, not only 8+.** Valid Java 5–7 code breaks too: `take2(pair(), "s")`, with `<V> void take2(Src<? extends List<V>> s, V v)`, compiles before the rewrite at both levels, and after it as Java 7 but not as Java 8. Java 7 code is compiled as Java 8 or later today (javac dropped `-source 7` in JDK 20), so the rule doesn't look at the source level.
- **Simple, not exact.** javac fails when the outer call pushes the inner call's type argument away from what the inner call would infer alone (`List<Object> h() { return take(listsOf("a")); }` fails too). Telling those calls apart would mean reproducing Java 8's inference, so the rule keeps every such return, and gives up some rewrites that compiled.

VarJ's `docs/known-unsafe-rewrites.md`, section 14, has the soundness argument and the example, `knownissues/nestedinference/` (`CompileCheckTest.nestedInferenceCompilesAsJava8AfterRewriting`, `RewriteLogTest`). The 2 errors are gone in both modes. Guava loses 2 rewrites in each mode (342 to 340, 443 to 441): `LinkedListSupplier.instance()`'s return and its local `result`, the error's cause. Commons Collections loses 3 in each mode (180 to 177, 260 to 257), rewrites that compiled: the returns of `ConstantTransformer.constantTransformer` and `FactoryTransformer.factoryTransformer` (passed to `new DefaultedMap<>(map, ...)`) and `DefaultEquator.defaultEquator` (passed to `ListUtils.longestCommonSubsequence`). JGraphT doesn't change. In the paper's libraries no rewrite changes; 6 returns in Apache and 9 in Guava go from rewritable to fixed, as in VarJ's reference runs (VarJ's `experiments/explained-differences.md`, section 12). In VarJ's unit tests, `Lists.idItr` loses its 2 rewrites, in both tools (the `varj-logs` and `varj-stats` oracles are regenerated).

### Also found: type annotations dropped

Guava uses JSpecify's type-use `@Nullable`. A rewritten type argument loses its annotations: `Function<? super InElementT, @Nullable OutSpliteratorT>` becomes `Function<? super InElementT, ? extends OutSpliteratorT>`, and `MultimapBuilderWithKeys<@Nullable Object>` becomes `MultimapBuilderWithKeys<? super Object>`. javac accepts it, but nullness checkers would see different types. The replacement should keep them (`? extends @Nullable OutSpliteratorT`). *Guarded 2026-12-08*: a parameterized type with a type annotation anywhere in it is not a rewrite candidate (`Declarations.hasTypeAnnotations`; `TypeAnnotationsTest`), the conservative choice for a public release; keeping the annotations in the replacement would restore those rewrites. Not yet ported to VarJ, which may drop them too.
