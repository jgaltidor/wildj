# Development

How to work on wildj: the build, where the code is, how the analysis and the command line work, the tests and the cross-checks against VarJ, and the conventions for changes. The [README](README.md) covers using wildj; `CLAUDE.md` summarizes it for Claude Code; [`docs/roadmap.md`](docs/roadmap.md) is the plan and its decisions; [`docs/jdt-lessons.md`](docs/jdt-lessons.md) collects the lessons learned so far.

wildj reimplements VarJ's analysis, so VarJ's own documentation (in `varj/`) explains the theory: the paper's definitions, `varj/docs/known-unsafe-rewrites.md` (five kinds of unsafe rewrite and the rules that fixed them) and `varj/docs/jastadd-lessons.md`.

## Quick start

Use the devcontainer, or JDK 17+ for Gradle (it finds or downloads a JDK 21 for the toolchain), as in the README. Then the loop is:

```bash
./gradlew build                      # compile and run the fast tests, seconds (CI's test job)
./gradlew libraryTest                # the tests on the paper's five libraries and the Java 8+ ones, about 4 minutes (local only)
./gradlew installDist                # the launcher: build/install/wildj/bin/wildj
build/install/wildj/bin/wildj variance java.util.Iterator
```

Set `JDK7_RT` to JDK 7's `rt.jar` to run the tests that need it (the devcontainer and CI set it; elsewhere `varj/tools/fetch-jdk7-rt.sh ~/.cache/jdk7/rt.jar` downloads it). The rewrite-then-compile check also needs a JDK 8, for its javac: `JDK8_HOME`, or `JAVA8_HOME`, which the devcontainer sets. Without them those tests are skipped, not failed.

CI (`.github/workflows/test.yml`) has two jobs, in parallel: `test` runs `./gradlew build`, the fast tests against JDT 3.36, and a smoke test of the launcher; `libraries` fetches the Java 8+ libraries (`scripts/fetch-newer-libs.sh`, cached) and runs `./gradlew libraryTest`, split into four parallel jobs: `-PlibraryShard=1`, `2`, `3` (named tests, balanced by run time; `build.gradle`) and `rest` (every other library test, so a new one runs without a change to the shards). In one job they took about 15 minutes on GitHub's runners, against about 3.5 on a recent Mac; each job also runs two test classes at a time (`maxParallelForks`), so CI takes about 5 minutes. Both set `JDK7_RT` and `JDK8_HOME`, and each fails if a test was skipped (`scripts/check-no-skipped-tests.sh`): tests skip when their JDK or libraries are missing, and in CI that's a setup problem. So a change that passes `./gradlew build libraryTest` locally with everything set passes CI. Changes to Markdown files alone skip those jobs (the `changes` job decides, from the files the change touches); the `ci` job passes when every other job passed or was skipped, and it's the check `main`'s ruleset requires before a merge. A newer push to the same branch cancels the run in progress.

## How the build works

One Gradle project (`build.gradle`), on Gradle 9.9.3:
- **JDK 21** is the toolchain: it runs the build and the tests. wildj's own code is compiled for **Java 17** (`compileJava`'s `release`), which JDT Core needs, so the bundle runs in Eclipse 2023-12 and later (decided 2026-12-08). The Foojay plugin (`settings.gradle`) downloads a JDK 21 if none is installed. `-PjdtVersion=3.36.0` builds and tests against the oldest JDT the bundle accepts, as CI does; the default is 3.47.0.
- **Dependencies:** Eclipse JDT Core (standalone `ASTParser` with bindings, no Eclipse workspace), JCommander (the command line), JUnit (tests).
- `./gradlew installDist` writes the `wildj` launcher to `build/install/wildj/bin/` and the jars to `build/install/wildj/lib/`.
- **The jar is an OSGi bundle** (Phase 7a), so Eclipse and jdt.ls can load wildj with the IDE's own JDT instead of a copy. The bnd Gradle plugin (`biz.aQute.bnd.builder`) writes its manifest from the instructions on the `jar` task:
  - `Bundle-SymbolicName: io.github.jgaltidor.wildj`; `Bundle-Version` is the project's version (`1.1.1`), and the exported packages carry it without the qualifier.
  - **Exports** `api` and `jdt` (`JdtAnalyzer` makes an `Analyzer`). The packages `JdtAnalyzer`'s public methods mention, for the tests in other packages (`influence`, `rewrite`, `stats`, `variance`), are exported too but marked `x-internal:=true`, as Eclipse marks its internals: PDE warns where a plugin uses them. `cli` isn't exported.
  - **JDT through `Require-Bundle`** (`org.eclipse.jdt.core` `[3.36.0,4.0.0)`, Eclipse 2023-12 and later, and `org.eclipse.core.runtime`), as Eclipse's own JDT clients do: JDT splits `org.eclipse.jdt.core.compiler` between `org.eclipse.jdt.core` and `org.eclipse.jdt.core.compiler.batch` (which it reexports), and Equinox splits `org.eclipse.core.runtime`, so importing those packages one by one could wire to only part of a package. `Import-Package` leaves out `org.eclipse.*`.
  - **JCommander's import is optional**: only `cli` uses it, and a bundle's users don't load `cli`.
- `./gradlew resolveBundle` (part of `check`, so `build` and CI run it) resolves the bundle in Equinox with bnd's resolver (`src/osgi/resolve.bndrun`), from wildj's runtime classpath (JDT and its dependencies from Maven Central) plus Declarative Services (Felix SCR, the `osgiResolve` configuration: Eclipse bundles JDT needs use it, and JDT's Maven dependencies leave it out). It fails if a required bundle or import doesn't wire, or if the bundle stops exporting `api` or `jdt`; the resolved bundles go to `build/resolve.bndrun`. It doesn't start the bundle: `wildj-ide`'s build does that inside Eclipse.
- `./gradlew publishToMavenLocal` publishes `io.github.jgaltidor:wildj` (the bundle, its sources jar and the POM) to `~/.m2/repository`, where `wildj-ide`'s target platform reads it (decided 2026-12-05; wildj isn't published to a Maven repository yet). JDT is a compile dependency in the POM (an `api` dependency: the exported `jdt` package's signatures use JDT's types), JCommander a runtime one. A Tycho target's Maven location should take only wildj (`includeDependencyDepth="none"`), so that JDT comes from the Eclipse target, not from Maven.

## Code layout

| Path | Contents |
|---|---|
| `src/main/java/io/github/jgaltidor/wildj/api/` | The API, independent of JDT: `AnalysisRequest` (files, classpath, class library, source level), `AnalysisOptions` (the settings), `Analyzer`, `Progress` and `AnalysisCanceledException`, `Edit` (edits as data), `DeclarationFilter` and `SourcePosition` (which declarations to rewrite: by name, or the one at a position), `SelectedDeclaration` (what a position selected, and why it can't be generalized), `Variance`, `TypeVariances`, `Problem`, `Stats` (the paper's statistics, VarJ's JSON and per-item lines). |
| `.../wildj/variance/` | Independent of JDT: the variance-expression model (`VExpr`: values, the variables `DVar` and `UVar`, `Transform`, `Join`, `Meet`; `Bound`) and the worklist `Solver`. |
| `.../wildj/rewrite/` | Independent of JDT: `Declaration` (a declaration with a parameterized type, with VarJ's ID and its influence node), `TypeTemplate` (its type, and how to write it generalized), `SafetyFacts` (what the rewrite check needs besides the graph) and `Rewrites` (the rewrite check, rewritability, and the rewrites with their explanations). |
| `.../wildj/influence/` | Independent of JDT: `InfluenceGraph` (the nodes, the edges with the condition under which each holds, usefulness, and reachability once the variances are solved). |
| `.../wildj/stats/` | Independent of JDT: `TypeShape` (a declared type's parameterized types at every depth, with their wildcards), `StatsFacts` (the types counted, each declaration's counted type and shape) and `StatsCollector` (VarJ's totals and per-item lines from them and the analysis results). |
| `.../wildj/jdt/` | Everything that talks to JDT: `JdtAnalyzer` (the analysis), `JdtSources` (the sources as the caller parses them: input mode (b), for IDEs), `StandaloneSources` (the files parsed in standalone mode: input mode (a), the command line), `ClassLibrary` (`--jdk`), `SignatureBounds` (the signature rules), `BodyUses` and `BodyBounds` (the method-body rules, `--bodies`), `ConstraintSystem` (the bounds of the requested types and every generic type they mention), `PrivateThisUses`, `Declarations` (finds the declarations, builds their templates and collects the stats facts), `InfluenceEdges` (builds the influence graph and collects the safety facts), `Overloads` (the overload rule), `SourceSubtypes` (the source types by supertype, for both). |
| `.../wildj/cli/` | The `wildj` command: `Main` dispatches to `RewriteCommand`, `VarianceCommand` and `StatsCommand`. |
| `src/test/java/` | JUnit tests, one package per main package. |
| `src/test/resources/inputs/` | Test inputs: `demo/` (small examples), `spike/` (signature shapes for the cross-check), `privatethis/` (VarJ's unsafe rewrite 6), `bodies/` (each use of a parameter the body analysis looks at). |
| `examples/` | `README.md`: the index of the examples that show why each rewrite rule exists. All are VarJ's so far, in `varj/src/test/resources/knownissues/` (each example in one place); wildj's own, for Java 12+ rules, will go here. `CompileCheckTest` and `Java8GuardsTest` run them. |
| `src/test/resources/oracle/` | VarJ's results, the oracles for the cross-checks: `varj-bounds/` (bounds), `varj-variances/` (variances) and `varj-flows/` (influence graphs) `varj-stats/` (stats on small inputs) and `varj-logs/` (rewrite logs on small inputs), and the explained differences, `candidates-differences.tsv`, `flows-differences.tsv`, `rewrite-differences.tsv` and `stats-differences.tsv` (see [Cross-checking with VarJ](#cross-checking-with-varj)). |
| `scripts/` | `varj-bounds.py`, `varj-variances.sh`, `varj-flows.sh` (with `varj-flows/VarjFlows.java`), `varj-stats.sh` and `varj-logs.sh` regenerate those oracles from VarJ. `experiments.py` runs wildj on the paper's libraries through VarJ's experiment harness (see [Whole runs through VarJ's harness](#whole-runs-through-varjs-harness)). |
| `varj/` | VarJ as a git submodule, pinned to `v1.0.1`: its results, inputs, harness and `analyzed_libs/`. |
| `docs/` | The roadmap, the lessons learned, the specs of rules that aren't VarJ's (`java8-guards.md`, `java12-guards.md`), unsafe rewrites found here (`nested-type-arguments.md`, fixed) and the harness differences. |

The packages follow the decided design: only `jdt/` imports JDT, so another frontend (javac, IntelliJ PSI) could replace it, and the solver can be tested without parsing anything.

## How the analysis works

The pipeline, and where each stage stands:

| Stage | What it does | Status |
|---|---|---|
| 1. Parse | Parse the sources with bindings against a classpath and a class library. | Done (`JdtAnalyzer`, `ClassLibrary`). |
| 2. Constraint generation | Turn each occurrence of a type parameter into a bound on its variance. | Signature rules done (`SignatureBounds`, Phase 2); method bodies done (`BodyUses`, `BodyBounds`, Phase 5a). |
| 3. Solving | Compute the variances: the greatest solution of the bounds. | Done (`ConstraintSystem`, `Solver`, Phase 3). |
| 4. Influence analysis | Find the declarations whose types can change together, so rewritten code still compiles. | The graph and reachability done (`InfluenceEdges`, `InfluenceGraph`, Phase 4b); the safety rules done (`Rewrites`, `SafetyFacts`, `Overloads`, Phase 4c). |
| 5. Rewriting | Turn the solution into edits, and apply them. | Applying edits done (`cli/`); the new types done (`Declarations`, `TypeTemplate`, Phase 4a); the edits done (`JdtAnalyzer.rewrite`, Phase 4c), also with `--bodies` (Phase 5b). |

### Variances and their operators

A type parameter's definition-site variance is one of four values (`api/Variance`, VarJ's `backend.Val`):

| Symbol | Name | Meaning for `C<X>` |
|---|---|---|
| `+` | covariant | X is only read: `C<Integer>` can be used as a `C<Number>` (`C<? extends Number>`). |
| `-` | contravariant | X is only written: `C<Number>` can be used as a `C<Integer>` (`C<? super Integer>`). |
| `o` | invariant | X is read and written: no wildcard is safe. |
| `*` | bivariant | X isn't used: any `C<T>` will do (`C<?>`). |

They form a lattice: `o` is the bottom, `*` the top, and `+` and `-` are in between and unordered. A smaller value is more restrictive. Three operators combine them:
- **Join** (⊔, least upper bound) and **meet** (⊓, greatest lower bound) in that lattice: `+ ⊔ - = *`, `+ ⊓ - = o`.
- **Transform** (⊗) gives the variance of a position inside a position: `+ ⊗ v = v`, `- ⊗ v` flips `v` (`+` and `-` swap, `o` and `*` stay), `o ⊗ v = o` and `* ⊗ v = *`.

### Variance expressions

Constraints are written with variance expressions (`variance/VExpr`, VarJ's `VExpr`): a value, an operator applied to two expressions, or a variable. A **`DVar(C, X)`** stands for the definition-site variance of type parameter X of generic type C, the unknown the analysis solves for. (VarJ's `UVar`, the use-site variance of a parameter's type argument, comes with method-body analysis.)

`VExpr.toString()` writes VarJ's notation, such as `Transform(Join(DVar(java.util.List, E), +), +)`, so wildj's constraints can be compared with VarJ's log line by line.

### The variance of a type parameter in a type: var(X; T)

The core rule (`SignatureBounds.varExpr`, VarJ's `varExpr` in `VExprJ.jrag`) computes the variance of type parameter X in a type T:

| T | var(X; T) |
|---|---|
| X itself | `+` |
| another type variable, or a type without type arguments | `*` |
| an array `U[]` | `o ⊗ var(X; U)`: arrays can be read and written |
| a wildcard `? extends U` or `? super U` | var(X; U); `?` alone is `*` |
| `C<v1 T1, ..., vn Tn>` | the meet, over the type arguments Ti that contain X, of `(DVar(C, i) ⊔ vi) ⊗ var(X; Ti)` |

In the last row, vi is the use-site variance of the i-th type argument: `+` for `? extends`, `-` for `? super`, and `o` for no wildcard. Joining it with the definition-site variance is what makes wildcards count. In `Iterator<? extends T>`, T is covariant whatever Iterator's own variance is, and in `List<? super T>`, T is contravariant even though List is invariant. Type arguments that don't contain X are skipped (`SignatureBounds.contains`, VarJ's `structurallyContains`). A type that contains no X gives no bound at all.

### Signature-only constraints

For each type parameter X of a generic type C, each occurrence of X in C's signature gives a bound `DVar(C, X) ⊑ e` (`SignatureBounds.bounds`, VarJ's `AnalyzeSig.jrag`). The expression e depends on where X occurs:

| Occurrence | Bound | Why |
|---|---|---|
| A supertype `C extends D<...X...>` | var(X; supertype) | A C is used as a D. |
| The bound of one of C's own type parameters | var(X; bound) | Covariant position. |
| A field's type T | var(X; T), and also `- ⊗ var(X; T)` unless the field is final | Fields are read; non-final ones are written too. |
| A method's return type T | var(X; T) | Return values are read. |
| A method parameter's type T | `- ⊗ var(X; T)` | Arguments are written in. |
| The bound of a generic method's type parameter | `- ⊗ var(X; bound)` | Callers choose the type argument, as with a parameter. |

Not analyzed:
- **Static members:** they can't refer to C's type parameters.
- **Constructors:** they create an object rather than act on one, so they're never called through a value whose type has wildcards.
- **Private members used only through `this`** (`PrivateThisUses`, VarJ's `quantifiesWithNonThis`): they can't be reached from a value whose type has wildcards. A private member used as `other.f` or `other.m()` is analyzed. Private members of binary types are treated as used only through `this`, as in VarJ, since their uses aren't visible.

Members of a non-static inner class are analyzed too, since its signature can use the enclosing class's type parameters.

Example, VarJ's `unittests/Lists.java`:

```java
class RList<E> {
    private List<E> elems;          // private, used only through this: skipped
    E get(int index) { ... }        // DVar(RList, E) ⊑ +
    Iterator<E> iterator() { ... }  // DVar(RList, E) ⊑ Transform(Join(DVar(java.util.Iterator, E), o), +)
}
```

Iterator's E is covariant, so the second bound evaluates to `(+ ⊔ o) ⊗ + = +`, and E is covariant in RList.

Each bound carries its origin in VarJ's log notation (`Bound.origin`), such as `boundsFromReturnType(test.RList.get [return])`. That's what makes the line-by-line cross-check possible, and it can later explain each inferred variance to users.

### Building the constraint system

A type's bounds mention the variables of other generic types: `RList`'s bounds mention `DVar(java.util.Iterator, E)`, so Iterator's bounds are needed too, and so on. `ConstraintSystem.addType` adds a type, then every generic type its bounds mention, transitively, with a worklist. `SignatureBounds` reports those types as it builds the bounds (`addGenerics`, which follows the same path as `varExpr`). Every type parameter of an added type gets an entry, even with no bounds.

Building the system needs bindings, so it runs inside JDT's callbacks. Solving needs only the variance expressions, so it runs after parsing returns.

### Solving

`Solver.solve` computes the greatest assignment of variances that satisfies every bound, which is what VarJ's circular attribute `VVar.eval()` computes (`ConstraintSystem.jrag`). It's a worklist algorithm:
1. Every variable starts at `*`, the top of the lattice.
2. Take a variable from the worklist. Its new value is the meet of its bounds, evaluated with the current values. Once it reaches `o`, the remaining bounds can't lower it further.
3. If the value changed, put back every variable whose bounds mention it.
4. Stop when the worklist is empty.

It terminates and finds the greatest solution:
- **Values only go down:** all the operators are monotone (`⊗` in both arguments, as the operator tables show), and every value starts at the top.
- **Each variable changes at most twice:** the lattice has three levels (`*`, then `+` or `-`, then `o`).
- **Cycles are fine:** a type that mentions itself (`IList<X>` has a field of type `IList<X>`), or mutually recursive types, just take more rounds. The greatest solution is the one the definition wants: a self-reference doesn't make a type parameter invariant by itself.

A variable with no bounds is `*`: its type parameter isn't used. A variable that a bound mentions but that isn't in the system (its type couldn't be analyzed) is taken as `o`. That's conservative: an occurrence without a wildcard then counts as both read and written, and only an explicit wildcard helps.

### Method-body constraints (Phase 5a)

With `--bodies`, wildj also looks at how each method's body uses its parameters (VarJ's `AnalyzeMethodBody.jrag` and `VirtualMethods.jrag`). A method parameter p whose declared type `C<T1, ..., Tn>` is parameterized (not an array; not a constructor's, catch or lambda parameter) gets a **use-site variable** `UVar(p, i)` per type argument (`VExpr.UVar`): the most general use-site variance Ti could take, given what the body does with p. Its inferred use-site variance is then `DVar(C, X) ⊔ vi ⊔ UVar(p, i)` instead of `DVar(C, X) ⊔ vi` (X is C's i-th type parameter, vi the variance written), in its new type and in the influence graph's usefulness.

`BodyUses` collects, per parameter, what the body does with it (VarJ's `getMemberAccesses`); `BodyBounds.uvarBounds` turns that into the variable's bounds:

| Use of p in the body | Bound on `UVar(p, i)` |
|---|---|
| `p.m(...)`, m declared in C | m's bounds on X (return covariant, parameters contravariant, as in the signature rules) |
| `p.f`, f an instance field declared in C | var(X; f's type) if read; `- ⊗ var(X; f's type)` if written |
| `for (x : p)` | the bounds of the `iterator()` method p's type has, as for a call |
| a member declared in another type (inherited), or `p.new D()` | `DVar(C, X)`: no gain over the signature |
| a call or field read whose value is indexed directly (`p.get(k)[0]`), with the array type argument Ti as its type | `o` (VarJ's unsafe rewrite 1) |
| p's value flows to a declaration (argument, assignment, initializer, return) of type `C<...>` | `vi ⊔` the destination's inferred use-site variance at i |
| ... of another parameterized type | `DVar(C, X)` |
| the same parameter of every overriding and overridden method | that parameter's `UVar(q, i)` |

A parameter not in the sources is bounded by the variance written; one whose declared type isn't parameterized (possible for a related method's parameter: raw, an array, a type variable) by `o`.

Use-site variables feed back into definition-site variances: a source method whose overriding and overridden methods are all in the sources bounds its class's variances with `(DVar(C, X) ⊔ vi ⊔ UVar(p, i)) ⊗ var(Y; Ti)` for a parameter's type (`BodyBounds.parameterExpr`, overriding `SignatureBounds.parameterExpr`), if every parameter at its position in the hierarchy has a parameterized type. `ConstraintSystem` adds the use-site variables the bounds mention, and those of every source method parameter, and the solver solves both kinds of variable together.

Example (`inputs/bodies/`): `Sink<T>.addAll(List<T> xs)` only iterates over `xs`, so `UVar(xs, 0) ⊑ +` (`Iterator<E>` is covariant). With `--bodies` the parameter contributes `- ⊗ ((o ⊔ o ⊔ +) ⊗ +) = -`, and T is contravariant; from signatures alone it's `- ⊗ (o ⊗ +) = o`.

Rules this comparison changed in VarJ (both now in the retagged v1.0.0 the `varj/` pin points to, so the tools agree):
- A parenthesized parameter used as a qualifier (`(p).add(x)`) counts as `p.add(x)`. VarJ missed it, so nothing bounded the variable by that member, which was unsound; fixed in VarJ as its unsafe rewrite 9 (VarJ PR #32). No library has one.
- An enhanced `for` over p, `for (Constraint<V, Info> c : cs)`, bounds p's variables only by the `iterator()` call (decided 2026-12-05). VarJ also counted the loop variable as p's destination and compared its type with p's (`Constraint` with `Collection`), which kept p's type arguments as written. But the loop variable receives an element, not p: an element of `Collection<? extends E>` is an E. Sound either way, but this gives 9 parameters in JPaul a wildcard. Ported to VarJ as a precision change (VarJ PR #33, its `knownissues/enhancedfor/` example).

`FBound.jrag` isn't ported: it only reports F-bounded types for VarJ's `PrintFBoundInfo`.

### Declarations and their new types (Phase 4a)

The declarations a rewrite can change are VarJ's influence nodes whose type contains a parameterized type (`isPDecl`). `Declarations.scan` finds them in each compilation unit:
- **Fields:** one per declarator.
- **Method return types.**
- **Parameters:** of methods and constructors.
- **Local variables:** in statements, `for` initializers, enhanced `for` loops, `catch` clauses, and try-with-resources.

"Contains a parameterized type" means parameterized or raw, through array dimensions, as in ExtendJ, whose raw types are parameterized types. A raw type counts only if the type itself is generic: JDT also calls a non-generic inner class of a raw type raw, and ExtendJ doesn't.

Each declaration gets VarJ's ID (`Details.jrag`), so wildj's per-item results can be compared with VarJ's line by line:

| Declaration | ID |
|---|---|
| field | `pkg.Type#name` |
| method return | `pkg.Type#m(erased param types)#return` |
| parameter | `pkg.Type#m(erased param types)#param<i>`, or `pkg.Type#<init>(...)#param<i>` for a constructor |
| local variable | `<enclosing member>#local:name@line`, where the enclosing member is a method or constructor as above, `pkg.Type#<instance-init>`, `pkg.Type#<static-init>`, or a field `pkg.Type#name` |

Type names follow ExtendJ's `fullName` (`SignatureBounds.name`): nested types are separated by dots, a local class is `pkg.Outer.Local`, an anonymous class is `pkg.Outer.#Anonymous` (so IDs can repeat), a primitive is `@primitive.int`, and an array is its element's simple name plus `[]` (`Object[]`, `Entry[]`).

A declaration's type becomes a `TypeTemplate`. Built inside JDT's callbacks, it keeps what's needed to write the type generalized once the variances are solved:
- the text as written, in VarJ's `prettyPrint` style (type arguments separated by `, `);
- for each type argument of the outermost parameterized type, through array dimensions: the variable of the generic type's parameter at that position, the use-site variance written, and the text inside any wildcard.

The new text (VarJ's `ParTypeAccess.wildString` and `inferredUseSite`) gives each type argument the use-site variance `DVar(C, i) ⊔ written`, where `written` is `o` for no wildcard, `+` for `? extends`, `-` for `? super`, and `*` for `?`:

| `DVar(C, i) ⊔ written` | The argument becomes |
|---|---|
| `o` | `T`, unchanged |
| `+` | `? extends T` |
| `-` | `? super T` |
| `*` | `?`, unless T mentions a generic method's type parameter: then it stays as written, since `?` would erase it |

Only the outermost type arguments change: `List<List<T>>` can become `List<? extends List<T>>`, never `List<List<? extends T>>`. Raw types and types without type arguments stay as they are. A varargs parameter's written type is its element type, without the `...`.

These are candidates. Which declarations may actually change needs the influence analysis (4b) and the safety rules (4c, below). `JdtAnalyzer.candidates` returns the declarations, the solution, and the type parameters declared in the sources. It builds the constraints in `acceptBinding` rather than `acceptAST`, because a type's bounds depend on the private-use scan of its compilation unit, and only `acceptBinding` comes after every unit. It requests `java.lang.Object` so that callback always runs.

### The influence graph (Phase 4b)

Changing one declaration's type can force others to change: if `List<String> a` becomes `List<? extends String> a`, then `List<String> b = a` no longer compiles. VarJ's influence analysis (`InfluenceAnalysis.jrag`, `Reachability.jrag`, `VirtualMethods.jrag`) links the declarations whose types depend on each other; a rewrite is allowed only if every declaration it reaches can change too (next section). wildj builds the same graph: `InfluenceEdges` reads JDT's AST inside the callbacks, and `InfluenceGraph`, without JDT, evaluates it once the variances are solved.

**Nodes** are VarJ's influence nodes: method returns, parameters, fields and local variables (including enhanced `for` variables), from the sources and from the class library. Catch parameters and enum constants aren't nodes. Each node keeps what usefulness needs: whether it's from source, whether its type is an array, a type variable, parameterized or raw, and its type arguments as (`DVar`, written variance) pairs.

**Usefulness** (`InfluenceGraph.isUseful`, VarJ's `isUseful` and `mayPromoteWildcard`): a node is useful if a rewrite could flow through it.
- A source node *may promote a wildcard* if some type argument, other than `?`, has an inferred use-site variance (`DVar ⊔ written`) strictly above the one written. A raw type never may.
- A class-library node may if some parameter of its generic type isn't invariant (never for an array).
- Fields and locals are useful if they may promote a wildcard. Returns and parameters whose type involves a generic type are useful unless the type is parameterized (not raw, not an array) and may not promote.

**Edges** X → Y mean "if X changes, Y must be checked". Each edge carries the condition under which it counts (`Condition`):

| Source of the edge | Edges | Condition |
|---|---|---|
| An expression e whose value flows to a destination D | X → D for each node X affecting e's type | both useful |
| A method that overrides another, or a parameter of one | to the overridden method or parameter | always |
| A source method or parameter | from each method or parameter it overrides, or that overrides it in a source subtype | both useful |
| `q.m(...)` on an instance method, m last in its chain | Q → each parameter of m | Q useful, the parameter may promote |
| `q.f = ...` on an instance field | Q → F | Q useful, F may promote |
| Variables or fields declared together (`List<T> a, b;`) | each to each other, both ways | always |

The destination of an expression is the nearest enclosing call argument (argument i goes to parameter i), assignment right side (to the variable, or to the head of the chain for an array element), variable initializer, `return` or enhanced `for` expression. The nodes affecting an expression's type are, for an unqualified call, the method (and the arguments' nodes if a generic method's return type depends on them), none for `new`, and otherwise every variable and method accessed anywhere under the expression, as in ExtendJ's `Dot` chains. Methods are related by overriding, and static methods by hiding, as VarJ finds them by signature (`InfluenceEdges.finish`, after every unit).

Some cases follow from ExtendJ's model of raw types: a call or field write through a raw type of a source class goes to the erased member, so an argument or assigned value whose declared target type is parameterized has no destination.

`InfluenceGraph.evaluate` keeps the edges whose conditions hold and computes, for each node, the nodes it reaches (Tarjan's algorithm, iterative; one closure per strongly connected component, as VarJ's `Reachability.jrag`). `Declaration.node` links each 4a declaration to its node.

`JdtAnalyzer.candidates` can also take calls to treat as unresolved: ExtendJ fails to resolve some calls JDT resolves, and VarJ's graph has no edges through them. Only the cross-check uses this.

### The rewrite check and the edits (Phase 4c)

A declaration gets its new type if it and every declaration its value flows to can change (VarJ's `RewriteWildcardsBase.jadd`). `InfluenceEdges` collects the facts this needs while bindings are live (`SafetyFacts`); `Rewrites`, without JDT, decides once the variances are solved.

**The rewrite check** (`Rewrites.check`, VarJ's `rewriteCheck`): a node passes unless one of these holds (`Rewrites.failure` says which):
- it's declared in the class library or on the classpath;
- its new type would replace a generic method's type parameter with `?` (VarJ's `inferredTypeKeepsMethodVars`);
- it's an instance method's return whose type is a type variable (an override may need it), any method's or constructor's parameter whose type is a type variable (an argument's new wildcards would land inside the call's result type: `docs/nested-type-arguments.md`), or a varargs parameter;
- it's a generic method's return, and a call to it without type arguments, whose return type mentions the method's type parameters, is an argument of a call that infers its type arguments (a generic method or constructor called without type arguments, or a diamond): Java 8 infers both calls together, and javac can't capture a wildcard in the inner return type while doing so (VarJ's unsafe rewrite 14; `docs/newer-libraries.md`, 3; at every source level, since Java 7 code is compiled as Java 8 or later);
- its type determines the type of a branch of a conditional expression `c ? a : b`, other than a primitive branch (VarJ's unsafe rewrite 2: under Java 6 rules the conditional's type is the branches' least upper bound, which a generalized branch can change);
- its type determines an argument or the receiver of a call that can't be resolved (JDT has no binding for it, or the cross-check names it as one ExtendJ can't resolve): such a call has no influence edges;
- it's a parameter of a method or constructor that a competing overload doesn't beat (the overload rule, below);
- a Java 8–11 feature the analysis doesn't model reads its type: it determines a lambda's or method reference's target type or a lambda's result, a method reference refers to it, or it determines a `var` local's type (Phase 7c's guards, specified in `docs/java8-guards.md`);
- a Java 12+ feature reads its type: it determines the type a pattern or a non-reifiable `instanceof` tests, a switch expression's target type or values, or it's a record's canonical constructor's parameter, accessor's return or component (`docs/java12-guards.md`);
- `--exclude` selects it.

**Rewritable** (`Rewrites.isRewritable`): the node and every node it reaches pass the check. Without `--only`, each rewritable declaration whose type may promote a wildcard gets its new type; with `--only`, each selected rewritable declaration does, with every declaration it reaches (VarJ's `RewritesSelected.jadd`). Variables declared together (`for (Entry<K, V> e = ..., end = ...)`) share their type's text, so the influence graph links them both ways (`DECLARED_TOGETHER`): they're rewritable together or not at all, and their shared type is one edit. Only skipping the shared text when one of them can't change wouldn't be sound: a declaration whose value flows into another of them would still be rewritten.

**The overload rule** (`Overloads`, VarJ's unsafe rewrites 3 and 5): a parameter of an overloaded method or constructor may change only if every competing overload beats the method, judged on the original signatures, so no call that compiled resolves to another method afterwards. Competing overloads are the methods with the same name seen with it from its class, from its source subtypes (including local and anonymous classes) and from source type variables with intersection bounds, other than its own override family, that could take the same arguments: a compatible number of parameters, and no position where one is primitive and the other a reference type the primitive's box class isn't a subtype of. A constructor's competitors are the other constructors of its class. *Beats*: between a fixed-arity and a varargs method, the fixed-arity one (Java tries it first); otherwise JLS 15.12.2.5 as ExtendJ implements it (`moreSpecificThan`), with JDT's subtype test. When the method being beaten is generic, Java infers its type arguments; only the simple case is decided (each type parameter the whole type of at most one parameter, bounds that don't mention the method's type parameters: `Overloads.fitsGeneric`), and the others count as not beaten, which is sound.

**Edits** (`JdtAnalyzer.rewrite`): each rewrite replaces the declared type's text (`Declaration.offset`, `length`) with the new type, with an explanation such as `Iterator<U> -> Iterator<? extends U>: java.util.Iterator's E is covariant.` `Rewrites.whyNotRewritable` explains a declaration that isn't rewritten.

**Where wildj differs from VarJ** (each confirmed with javac on a reduced example):
- *Two unsafe rewrites in VarJ, found by this comparison and now fixed there* (its unsafe rewrites 7 and 8, in the retagged v1.0.0 the `varj/` pin points to), so the tools agree on them:
  - Its overload rule never saw a varargs method as varargs: in ExtendJ, `MethodDecl.isVariableArity()` is true only for the synthetic copy ExtendJ builds for varargs calls; `hasVarargsParameter()` is the right test. It was unsound (with `m(Iterator<Number>, Iterator<Number>)` and `m(Iterator<? extends Number>...)`, VarJ generalized the first, which then took over a call `m(ints, ints)` that went to the second) and also too strict.
  - It rewrote a type shared by variables declared together when one of them was rewritable, which also changed the others' types. Both tools now link them in the influence graph (`DECLARED_TOGETHER` edges); just skipping the shared text isn't sound.
- *wildj resolves calls ExtendJ can't* (63 in the five libraries), so it has their influence edges and doesn't need the unresolved-calls rule for them. That allows 2 more rewrites in Guava (`ImmutableSortedSet.copyOf`'s local `naturalOrder`, `Ordering.immutableSortedCopy`'s parameter), which compile. The oracle tests emulate ExtendJ's failures only to compare exactly; wildj is free to do better than VarJ when the rewrites stay sound.

### Rewriting with `--bodies` (Phase 5b)

The rewrite check, reachability and the edits are the same in both modes, as in VarJ: `--bodies` changes them only through each method parameter's inferred use-site variance (`DVar(C, X) ⊔ vi ⊔ UVar(p, i)`, Phase 5a), which gives a parameter its new type and decides whether it's useful, and so which conditional edges of the influence graph hold. `wildj rewrite --bodies` makes VarJ's `--bodies` edits on `inputs/bodies/` (`MainTest.rewriteWithBodies`) and on all five libraries, with no explained difference; the rewritten libraries and VarJ's reduced examples compile with no new errors in both modes (`CompileCheckTest`).

Before VarJ took the enhanced `for` rule above, JPaul differed: wildj made 8 more edits (`Collection<? extends Constraint<V, Info>>` in `ConstraintSystem`), and kept `ArcBasedDiGraph.edgeColl2Relation`'s parameter `arcs` fixed where VarJ marked it rewritable (with its type unchanged). The second is a consequence worth knowing: `arcs`'s use-site wildcard makes it useful, so its edge to the loop variable `arc` (both ends useful) holds, and `arc` flows to `Relation.add`'s type-variable parameter, which can't change. The edge is stricter than needed here (the loop variable receives an element, which keeps its type when only the top-level type argument gets a wildcard), but it's needed when a nested type argument changes, and staying fixed is sound.

### Stats (Phase 6a)

`wildj stats` computes the paper's statistics as VarJ's `InferStats` does (`Stats.jrag`, `ComputeStats`), split into classes (enums included) and interfaces (annotation types included). The counted types are the top-level types and their member types, at any depth (VarJ's `ProgramQuery.getTypes`); a declaration counts in its innermost counted type, so one in a local or anonymous class counts in the type around it (`Declarations.countedType`). Per type: whether it's generic, and the variance of each type parameter, and whether it's recursively bounded (in the closure of the variables its bounds mention, `StatsCollector.RecursiveBounds`). Per declaration with a parameterized type (VarJ's `isPDecl`): rewritable, rewritten (rewritable and may promote a wildcard: VarJ's `willRewrite`, not whether an edit was made), the number of nodes it reaches, and whether its type is variant (`isVariantType`: a parameterized or raw type, not an array, whose generic type has a type parameter that isn't invariant). The wildcard metrics walk the declared type at every depth (`TypeShape`): `totalWildCardActuals` counts wildcards, `totalUselessWildcards` those the generic type's variance already gives (`? extends` on a covariant parameter), and, for methods' parameters only (not constructors'), `totalOverSpecified` counts type arguments whose written variance is below the generic type's and `totalArgActuals` all type arguments. Generic methods' type parameter bounds count in the wildcard totals too. A varargs parameter counts as its array type, as VarJ's `type()` is: an array is never a variant type.

`--json` writes VarJ's JSON: an array with one object named `Total`, as VarJ names a single library's. `--details` writes `InferStats --details`'s lines, sorted: the variance of each counted type's type parameters, and for each declaration its ID, `rewritable` or `fixed`, its declared type and its new type (the declared type unless it's rewritten). The stats count every declaration, so `--only` and `--exclude` don't apply.

### The rule style

Following `varj/docs/jastadd-lessons.md` ("What JastAdd made easy, and what it didn't"), each rule is a pure function of JDT bindings: `varExpr`, `contains` and the per-member bounds take bindings and return values, with no caching or state. Facts that need a scan of the code (`PrivateThisUses`) are computed once and passed in. Caching and evaluation order belong to `ConstraintSystem` and `Solver`, outside the rules.

### Parsing with JDT

The analysis reads its sources through `JdtSources`: `parse(bindingKeys, requestor)` runs one `createASTs` over every compilation unit and forwards its callbacks, and `JdtAnalyzer.parse` does all its work in them. There are two implementations:
- **The command line** (`StandaloneSources`, made from an `AnalysisRequest`): JDT's standalone `ASTParser` over the files.
- **An IDE** (in `wildj-ide`): an `ASTParser` set up for the project over its `ICompilationUnit`s, so the project's classpath, source level and unsaved editors are what the analysis sees. `JdtSources`'s Javadoc has the Eclipse code. The IDE gives each unit's file, which edits and compile errors name.

Why a callback and not a list of `CompilationUnit`s: the analysis is whole-program, so every unit must come from one parse whose bindings are shared, and it walks bindings while JDT's lookup environment is open, which is only inside the callbacks (`docs/jdt-lessons.md`).

**Progress and cancellation** (`api.Progress`): one unit of work per compilation unit, then one each for building the constraints, solving, and the rewrites (or stats, or variances). `isCanceled` is checked before parsing, in each callback, inside the long loops of the last binding callback (the overrides, the overload rule, each generic type's constraints) and between steps; a cancel throws `AnalysisCanceledException`, which passes through `createASTs` (`JdtSourcesTest`). The plugin adapts Eclipse's `IProgressMonitor`, and can also pass its monitor to `createASTs`.

`StandaloneSources` gives the parser the classpath and the class library from `ClassLibrary`:
- **No `--jdk`:** the JDK running wildj.
- **A JDK 9+ home:** passed to JDT as its `lib/jrt-fs.jar`.
- **A JDK 8 home or a jar like `rt.jar`:** passed as the jar, which JDT accepts only at source level 8 or lower.

Types named on the command line are looked up through binding keys (`candidateKeys`: `java.util.Map.Entry` may be a nested type, so each split into package and nested names is tried).

JDT delivers every compilation unit, then the requested bindings, all inside `createASTs`, and bindings must be used there: afterwards JDT may not resolve more of them. So everything that walks bindings (`signatureBounds`, the type lookups) runs in the requestor's callbacks. `docs/jdt-lessons.md` has this and the other JDT facts.

## The command line

- `Main` builds a JCommander parser with one object per command, and puts `rewrite` in front of the arguments when the first one isn't a command (JCommander has no default command).
- Commands implement `Command`. The analysis commands extend `AnalysisCommand`, which holds the shared options (`CommonOptions`, a JCommander delegate) and turns them into an `AnalysisRequest`. To add a command, write a class with a `@Parameters(commandNames = ...)` annotation and register it in `Main.run`.
- `UsageException` is a command-line mistake: exit status 2 and a pointer to `--help`. The analysis failing is status 1, and compile errors in the sources are warnings (status 0), as in VarJ.
- `RewriteCommand` never modifies the sources. It writes a copy of every file to the output directory, with paths relative to the innermost input directory (the rule VarJ uses), and the edits as JSON (`EditsFile`); `--log` also writes them in VarJ's rewrite log format (`EditsFile.writeLog`: per edit, the file, the line and column of the replaced text's first and last characters, from 1, a tab counting as one column, the old type as VarJ prints it, `Edit.oldType`, and the new type; then a `file|-1|-1|-1|-1| | ` line per file). `SourceEdits` applies a file's edits, locates them, and rejects overlapping ones.
- `StatsCommand` prints the totals as a table, and writes `--json` and `--details` in VarJ's formats (`Stats.toJson`, `Stats.details`).
- List options use `NoSplitter`: JCommander splits list values at commas by default.

## Tests

`./gradlew build` runs every test except those tagged `libraries` (marked *libraryTest* below), which `./gradlew libraryTest` runs:

| Test | Checks |
|---|---|
| `cli.MainTest` | The commands, options, messages and exit codes; the rewrite steps with a fake analyzer (edits applied, the JSON, dry runs, output directory checks). |
| `api.DeclarationFilterTest` | `--only`/`--exclude` selection. |
| `jdt.ClassLibraryTest` | Resolving `--jdk`. |
| `rewrite.SelectByPositionTest` | `AnalysisOptions.at`, a declaration selected by position, in both modes: a parameter (in its type, on its name, just after it) selects only itself and the declarations it reaches, not its method's other parameters or overloads; a return type; a local, and the type it shares with another; a position in no declaration, or in another file, selects nothing; a declaration that can't be generalized says why (a library method's return it overrides, an excluded declaration it reaches). |
| `jdt.JdtAnalyzerTest` | Type lookup, source levels, and JDK 7's `rt.jar` (with `JDK7_RT`). |
| `jdt.JdtSourcesTest` | Input mode (b): sources the caller parses (here a standalone parser that names files by "workspace" paths) give the edits, variances and stats the command line's mode gives, with the caller's file names; progress counts every unit and step; canceling before parsing, inside JDT's callbacks (also inside the overrides, in the last binding callback) or after the last step throws `AnalysisCanceledException`. |
| `rewrite.Java12GuardsTest` | The Java 12+ guards (`docs/java12-guards.md`) on wildj's own examples (`examples/patterns`, `records`, `switch-expressions`, `no-rule-needed`) at source level 21, in both modes: each guarded declaration's reason, the declarations still generalized, and the inputs and their rewritten copies compile at `--release 21`; `examples/java25-syntax` is analyzed at `--source 25` without failing. |
| `rewrite.Java8GuardsTest` | Phase 7c's guards (`docs/java8-guards.md`) on its examples (VarJ's `knownissues/lambdas/`, `methodrefs/`, `varlocals/`) at source level 11, in both modes: each guarded declaration isn't rewritten, with its rule's reason; the inputs and their rewritten copies compile at `--release 11` with the running JDK's javac. |
| `jdt.SignatureBoundsTest` | The signature bounds equal VarJ's, line for line, on three oracles: VarJ's `unittests/Lists.java`, `inputs/spike/` (wildcards, arrays, bounds, generic methods, inner classes), and JDK 7's collection interfaces (with `JDK7_RT`). |
| `jdt.JdtTypeApiTest` | The JDT API facts the rules rely on: wildcard kinds, type variable identity, capture types. |
| `api.VarianceTest` | The lattice operators, against VarJ's tables. |
| `variance.SolverTest` | The solver: meets of bounds, dependencies between types, self-reference, mutual recursion, wildcards, missing variables. |
| `rewrite.CandidatesOracleTest` (*libraryTest*) | Phase 4a on the paper's libraries, against VarJ's reference runs (`sig.details.txt`, with `JDK7_RT`): the variance of every type parameter declared in each library, the declarations with parameterized types (VarJ's IDs) and their declared types (10,293), and the new type of every declaration VarJ marks rewritable (7,118). Phase 5a, the same with `--bodies` against `bodies.details.txt`. Explained differences are in `oracle/candidates-differences.tsv`. |
| `rewrite.RewriteOracleTest` (*libraryTest*) | Phase 4c on the paper's libraries, against VarJ's reference runs (with `JDK7_RT`): which declarations are rewritable (the `rewritable` column of `sig.details.txt`) and the edits (`rewrite-sig/rewriteinfo.txt`: file, line, old and new text). Phase 5b, the same with `--bodies` against `bodies.details.txt` and `rewrite-bodies/rewriteinfo.txt` (wildj's lines in `build/rewrites-bodies/`). Explained differences are in `oracle/rewrite-differences.tsv` (a `library:bodies` line applies only with `--bodies`); `build/rewrites/<library>/fixed-why.txt` says why each declaration isn't rewritable. It also writes the rewrites wildj makes on its own, where JDT resolves the calls ExtendJ can't (`edits-with-jdt-resolution.txt`, next to `edits-as-extendj.txt`): 2 more in Guava. |
| `rewrite.CompileCheckTest` | Rewrite, then compile, as VarJ's harness does it: the rewritten sources must have no javac errors the originals don't. JDK 8's javac (`JDK8_HOME` or `JAVA8_HOME`), JDK 7's `rt.jar` (`JDK7_RT`), type-checking after errors. On VarJ's reduced examples (`varj/src/test/resources/knownissues/`) (as Java 7; `nestedinference` as Java 8) and the paper's five libraries (as Java 6, *libraryTest*); each signature-only and with `--bodies`. Also on Java 8+ libraries (*libraryTest*, Phase 7d, `docs/newer-libraries.md`): Guava 33, Commons Collections 4 and JGraphT, fetched by `scripts/fetch-newer-libs.sh` into `newer_libs/` (skipped until fetched), compiled with the running JDK's javac at their source level; the new errors still to fix are listed in `oracle/newer-compile-differences.tsv`, and the test fails on any other, or on a listed one that's gone. |
| `influence.InfluenceOracleTest` (*libraryTest*) | Phase 4b on the paper's libraries, against VarJ's influence graphs (`oracle/varj-flows/`, with `JDK7_RT`): for each declaration with a parameterized type, whether it's useful and how many nodes it reaches, and the edges of every node reachable from them (about 15,800 edges). Explained differences are in `oracle/flows-differences.tsv`. |
| `cli.RewriteLogTest` | `wildj rewrite --log` writes VarJ's rewrite log (`RewriteAllSources -m`), from signatures and with `--bodies`, on VarJ's `unittests/`, `knownissues/arraystore/` and `knownissues/nestedinference/`, and `inputs/spike/`, `inputs/bodies/` and `inputs/privatethis/` (`oracle/varj-logs/`, with `JDK7_RT`). |
| `cli.StatsCommandTest` | `wildj stats --json --details` writes what VarJ's `InferStats` writes (the totals but the running time, and the per-item lines), from signatures and with `--bodies`, on VarJ's `unittests/`, `inputs/spike/` and `inputs/bodies/` (`oracle/varj-stats/`, with `JDK7_RT`). |
| `stats.StatsOracleTest` (*libraryTest*) | Phase 6a on the paper's libraries, against VarJ's reference runs (with `JDK7_RT`): the per-item lines (`sig.details.txt`, `bodies.details.txt`) and every total of `sig.json` and `bodies.json` but the running time. Explained differences are in `oracle/stats-differences.tsv`, plus those of `candidates-differences.tsv` and `rewrite-differences.tsv` for the lines; wildj's outputs go to `build/stats/<library>/` (with `*.vdecls.txt`, each declaration's shape and whether it's variant). |
| `cli.VarianceOracleTest` | `wildj variance` prints exactly what `varj variance` prints, on VarJ's `unittests/Lists.java`, `inputs/spike/`, `inputs/bodies/` (with `--bodies`), and every class in JDK 7's `java.*` packages (2,434 classes, 221 generic; with `JDK7_RT`). |

Reports are in `build/reports/tests/test/`; CI uploads them when a run fails. Run one class with `./gradlew test --tests '*SignatureBoundsTest'`.

## Cross-checking with VarJ

On Java 7 or older code, wildj should infer what VarJ infers, or the difference should be explained (CLAUDE.md, "VarJ, the reference"). Right now the cross-check covers the signature bounds, the variances, the declarations with their new types, the influence graph, the rewrites in both modes, and the stats. Phase 6b will cover whole runs through VarJ's experiment harness.

**Variances.** `wildj variance` prints VarJ's format, so its output can be compared with `varj variance`'s using `diff`. `scripts/varj-variances.sh RT_JAR TYPES_FILE OUT [--bodies] [SOURCE...]` writes VarJ's output for the types listed in a file. Its header shows how to list every class in a jar's `java.*` packages, as the JDK 7 oracle does. On JDK 8's `rt.jar` too (3,102 classes, `--source 8`), the two outputs are identical; that check isn't in the tests, since CI has only JDK 7's jar.

**Declarations and new types.** VarJ's reference runs (`varj/experiments/baseline-extendj/<library>/sig.details.txt`, and `bodies.details.txt` with `--bodies`) list, for each library, every type parameter's variance and every declaration with a parameterized type: its ID, whether it's rewritable, its declared type and its new type. `CandidatesOracleTest` compares wildj with them, using the sources and classpaths from `varj/experiments/libraries.json`; the reference runs are in the submodule, so this needs no VarJ build. wildj's lines go to `build/candidates/<library>/` (`build/candidates-bodies/` with `--bodies`), next to VarJ's, so `diff build/candidates/Apache/varj-decls.txt build/candidates/Apache/decls.txt` shows any difference. When a difference is explained, add it to `src/test/resources/oracle/candidates-differences.tsv` with the reason, as VarJ does in `baseline-differences.json`.

**The influence graph.** VarJ doesn't print its graph, so `scripts/varj-flows.sh RT_JAR LIBRARY OUT` runs a small program against VarJ's jars (`scripts/varj-flows/VarjFlows.java`, in ExtendJ's package because `InfluenceNode` is package-private; build VarJ first) with the library's sources and classpath from `libraries.json`. It writes a `node` line per declaration with a parameterized type (useful or not, and the number of nodes it reaches), an `edge` line per edge of each node reachable from them (class-library nodes marked `binary:`), and two kinds of call:
- `unresolved`: calls ExtendJ can't resolve. wildj resolves them (JDT does); for the comparison only, `matchesVarj` tells wildj to treat them as unresolved (`JdtAnalyzer.candidates`'s second argument). `resolvesWhatExtendjCannot` checks what that hides: resolving them only adds edges (229 in all, written to `build/influence/<library>/resolved-edges.txt`), each touching a method or constructor named at one of the calls or ending at a return (a generic call's arguments affecting its result type).
- `ambiguous`: calls on a type variable whose bound inherits the same abstract method from two interfaces (JScience's `Field<F>` gets `times` from `Ring` and `GroupMultiplicative`). ExtendJ picks one through a `HashSet` ordered by identity hash codes, so VarJ's graph changed from run to run. VarjFlows fixes each such call to the first candidate in the bounds' declaration order (the one JDT picks) before running the analysis.

`InfluenceOracleTest` writes wildj's lines to `build/influence/<library>/`, next to VarJ's; diff edge lists with `uniq -c`, since an edge can be listed once per contribution.

```bash
for l in JScience Apache Guava Trove JPaul; do scripts/varj-flows.sh "$JDK7_RT" $l src/test/resources/oracle/varj-flows/$l.txt; done
```

**Stats.** `StatsOracleTest` compares `wildj stats`'s totals and per-item lines with VarJ's reference runs, which need no VarJ build. They match on all five libraries in both modes, except JScience's two `compose` returns of `rewrite-differences.tsv`, which make 2 more rewritable declarations and one more rewritable flow (`stats-differences.tsv`). For small inputs, `scripts/varj-stats.sh RT_JAR SOURCE OUT [--bodies]` runs VarJ's `InferStats` and writes `OUT.json` and `OUT.details.txt` (`StatsCommandTest`'s oracles):

```bash
for n in unittests:varj/src/test/resources/unittests spike:src/test/resources/inputs/spike bodies:src/test/resources/inputs/bodies; do
  scripts/varj-stats.sh "$JDK7_RT" ${n#*:} src/test/resources/oracle/varj-stats/${n%%:*}-sig
  scripts/varj-stats.sh "$JDK7_RT" ${n#*:} src/test/resources/oracle/varj-stats/${n%%:*}-bodies --bodies
done
```

**Rewrite logs.** `scripts/varj-logs.sh RT_JAR SOURCE OUT [--bodies]` runs VarJ's `RewriteAllSources -m` from the checkout's root and writes its log, sorted and without duplicates (`RewriteLogTest`'s oracles):

```bash
for n in unittests:varj/src/test/resources/unittests spike:src/test/resources/inputs/spike bodies:src/test/resources/inputs/bodies privatethis:src/test/resources/inputs/privatethis; do
  scripts/varj-logs.sh "$JDK7_RT" ${n#*:} src/test/resources/oracle/varj-logs/${n%%:*}-sig.txt
  scripts/varj-logs.sh "$JDK7_RT" ${n#*:} src/test/resources/oracle/varj-logs/${n%%:*}-bodies.txt --bodies
done
```

**Bounds.** The oracles are VarJ's own log. `varj variance -v 3` logs every bound it computes, and `scripts/varj-bounds.py` keeps the lines for some types, sorted:

```bash
cd varj && scripts/build.sh && cd ..       # build VarJ once (needs JDK 8; the devcontainer has it)
scripts/varj-bounds.py --jdk "$JDK7_RT" -o src/test/resources/oracle/varj-bounds/shapes.txt \
    src/test/resources/inputs/spike/spike/Shapes.java spike.Source spike.Bounded spike.Sub spike.Sub.Inner spike.Sub.Nested spike.Sink
```

The tests read the checked-in files, so they don't need VarJ built. Regenerate an oracle when you change its input, or when the VarJ pin moves (see "Moving the VarJ pin").

VarJ's log names the declaration each bound comes from, not the type parameter it bounds, so the comparison is per declaring type: the sorted lines of all the listed types. For an inner class, list it too: its members bound the enclosing class's parameters, but their lines carry the inner class's name.

### Whole runs through VarJ's harness

The oracle tests compare parts of the analysis, with ExtendJ's unresolved calls emulated. `scripts/experiments.py` checks the `wildj` command itself, as users run it: `run` runs `wildj stats` and `wildj rewrite` (with `--log`) on each library in `varj/experiments/libraries.json`, in both modes, from `varj/` so paths match, and writes VarJ's run layout to `build/experiments/current/` (the totals, the per-item lines, the rewrite logs, and `compile.json` from VarJ's own compile check, which it imports from `varj/scripts/experiments.py`); `compare` is VarJ's `compare` on that run, against VarJ's reference run. It needs `JDK7_RT` and a JDK 8 (`JDK8_HOME` or `JAVA8_HOME`), takes about 2 minutes, and needs no VarJ build:

```bash
scripts/experiments.py run && scripts/experiments.py compare > build/experiments/compare.md
```

The variances and the rewrite logs match VarJ's (but 2 more edits in Guava), and every rewritten library compiles with no new errors. `docs/harness-differences.md` explains every difference, nearly all from the 63 calls JDT resolves and ExtendJ can't. Run it after a change to the analysis, with `libraryTest`, and update that file if the comparison changes.

### Moving the VarJ pin

`varj/` is pinned to a VarJ tag, and every cross-check reads something from it, so moving the pin is its own change, on its own branch and pull request. Which tag to move to, and whether a VarJ fix gets a new tag or a retag, is the maintainer's decision.

1. **See what changed.** `git -C varj fetch --tags`, then read `git -C varj log --oneline OLD..NEW`, VarJ's `CHANGELOG.md`, `docs/known-unsafe-rewrites.md` and `docs/explained-differences.md`. Note which of wildj's explained differences each change should remove.
2. **Move the pin, as its own commit.** `git -C varj checkout NEW && git add varj`. VarJ's reference runs (`varj/experiments/baseline-extendj/`), its inputs and `libraries.json` move with it: `CandidatesOracleTest`, `RewriteOracleTest` and `CompileCheckTest` read them from the submodule, with nothing to regenerate.
3. **Build VarJ:** `cd varj && scripts/build.sh` (needs JDK 8).
4. **Regenerate the checked-in oracles** in `src/test/resources/oracle/`, with JDK 7's `rt.jar`. Each test names its inputs:
   - `varj-flows/`: the loop under "The influence graph" above.
   - `varj-variances/`: `scripts/varj-variances.sh "$JDK7_RT" <name>-types.txt <name>.txt [SOURCE]` for `jdk7-java` (no source), `lists` (`varj/src/test/resources/unittests/Lists.java`) and `shapes` (`src/test/resources/inputs/spike/spike/Shapes.java`), as `VarianceOracleTest` does.
   - `varj-bounds/`: `scripts/varj-bounds.py` for `lists.txt`, `shapes.txt` and `jdk7-collections.txt`, with the sources and types `SignatureBoundsTest` uses.
   - `varj-stats/` and `varj-logs/`: the loops under "Stats" and "Rewrite logs" above.

   Check `git diff --stat src/test/resources/oracle`: every changed line should come from a VarJ change you noted in step 1.
5. **Prune the explained differences.** Run `./gradlew build libraryTest` with `JDK7_RT` and `JDK8_HOME` set. Lines in `candidates-differences.tsv`, `flows-differences.tsv` and `rewrite-differences.tsv` that VarJ now matches make the tests fail (the oracle no longer has VarJ's text to replace): delete them. A new difference is either a wildj bug to fix or a difference to explain, with its reason.
6. **Pick up what the new VarJ adds:** new reduced examples in `varj/src/test/resources/knownissues/` go in `CompileCheckTest`'s list and get a row in `examples/README.md` (not a copy); a wildj example VarJ took over leaves `examples/`, and workarounds for VarJ bugs the new tag fixes come out (search for the VarJ issue numbers).
7. **Update the docs that name the tag:** `CLAUDE.md`, `README.md`, `DEVELOPMENT.md` (the code layout and the differences from VarJ), `docs/roadmap.md`, and the test classes' comments; add a `CHANGELOG.md` entry.

**The last move** (2026-12-11, to the new tag v1.0.1 with VarJ's unsafe rewrites 17 and 18, VarJ PRs #46 and #47: an enum constant's arguments flow to the enum's constructor, and an argument of `new C(x) { ... }` to the constructor of `C` the anonymous class calls) changed Apache's reference run (`totalFlowsTo` only: a dead-end node, a generated constructor parameter, is gone; 67 fewer in `cls`, 1 in `int`, both modes) and the `varj-flows/` oracle for Apache (that edge). wildj ported both rules in the same pull request (`InfluenceEdges.calledConstructor`: JDT also gives the anonymous class's constructor, and its parameters had no declaration) and dropped the same node, so the explained `--bodies` `totalFlowsTo` difference for Apache (`stats-differences.tsv`) keeps its 12-node gap with both numbers 67 lower; `CompileCheckTest` runs `enumconstants` and `anonymousarguments`. The one before (2026-12-08, to the retagged v1.0.0 with VarJ's unsafe rewrites 15 and 16, VarJ PRs #40 and #41: every argument of a variable arity invocation flows to the varargs parameter; no rewrite in a file with syntax errors) changed Guava's `--bodies` and JPaul's reference runs (one more influence edge each, `totalFlowsTo` only) and the `varj-flows/` oracles for Guava and JPaul (an `Arrays.asList` call's second argument now reaches its parameter); no explained difference changed. wildj ported both rules in the same pull request (`InfluenceEdges.argument`, `InfluenceEdges.fixAll`): `CompileCheckTest` runs `varargsarguments`, `Java8GuardsTest` runs `parseerrors` (which JDT parses, so wildj's type-annotation guard applies), and `SyntaxErrorsTest` checks wildj's syntax-error rule. The one before (2026-12-07, to the retagged v1.0.0 with VarJ's unsafe rewrite 14, VarJ PR #39: the returns of generic calls passed to generic calls) changed Apache's and Guava's reference runs in both modes (15 returns from rewritable to fixed, no rewrite) and VarJ's unit-test results (`Lists.idItr` loses its 2 rewrites), so the `varj-logs/unittests-*` and `varj-stats/unittests-*` oracles were regenerated. wildj ported the rule (`InfluenceEdges.nestedInference`) in the same pull request; `CompileCheckTest` and `RewriteLogTest` run VarJ's new `nestedinference` example. The one before (2026-12-07, to the retagged v1.0.0 with VarJ's unsafe rewrite 13, VarJ PR #38: the parameters of functional interface methods) changed no reference run and no checked-in oracle: the rule applies only to lambdas and method references, which the paper's libraries and the oracles' inputs don't have. wildj ported the rule (guard F) in the same pull request, and `Java8GuardsTest` runs VarJ's new `functionalmethods` example. The one before (2026-12-07, to the retagged v1.0.0 with VarJ's unsafe rewrite 12, VarJ PR #37: values stored into array elements) changed Apache's `--bodies` reference run. No checked-in oracle changed (their inputs have no array stores). wildj ported the fix in the same pull request; one new stats difference is explained (`stats-differences.tsv`: Apache's `--bodies` `totalFlowsTo`, from VarJ's use-site variables for a varargs parameter), and the `arraystore` input went into `CompileCheckTest` and `RewriteLogTest` (with its `varj-logs/` oracles). The one before (2026-12-05, to the retagged v1.0.0 with VarJ's README change, VarJ PR #34: its rules cover the features of Java 7 and older) changed only VarJ's README and changelog, so no oracle, explained difference or input changed. The one before that (to VarJ's enhanced `for` precision change, VarJ PR #33) changed JPaul's `--bodies` reference run only. It removed the `JPaul:bodies` lines from `candidates-differences.tsv` and `rewrite-differences.tsv` (9 and 9), and added the `enhancedfor` input to `CompileCheckTest`. The one before that, to VarJ's unsafe rewrite 9 (a parameter used in parentheses, `(p).m()`, missed by method-body analysis), changed no oracle and no explained difference, and added the `parens` input. Before that, the move to VarJ's unsafe rewrites 7 and 8, changed only JScience's influence graph (VarJ's new edges between variables declared together), removed 33 lines from `rewrite-differences.tsv` (only the two `compose` lines, from ExtendJ's call resolution, remain), added the `varargs` and `shareddecl` inputs to `CompileCheckTest`, and let `InfluenceOracleTest` keep the `DECLARED_TOGETHER` edges.

## Releasing

wildj is released with the plugin that bundles it (`wildj-ide`'s `RELEASING.md`, which also builds and checks it), or on its own for a command-line fix:

1. **Version:** a pull request "Version X.Y.Z" sets `build.gradle`'s `version` and moves `CHANGELOG.md`'s `[Unreleased]` entries under `[X.Y.Z] - date` (Semantic Versioning: a patch for fixes, as 1.1.1).
2. **Check:** `./gradlew build libraryTest` (with `JDK7_RT` and `JDK8_HOME`), then `./gradlew publishToMavenLocal`.
3. **Tag** the merge commit and push the tag: `git tag -a vX.Y.Z -m "wildj X.Y.Z"`, `git push origin vX.Y.Z`.
4. **A GitHub release** from the tag, with the version's `CHANGELOG.md` section as its notes: `gh release create vX.Y.Z --verify-tag --title "wildj X.Y.Z" --notes-file <notes>`. 1.1.1 was the first; earlier tags have none, on purpose (superseded, and their changes are in `CHANGELOG.md`).

## What makes a rewrite correct

From CLAUDE.md, and the test for every rule:
- **Type safety:** the refactoring makes code more general in a type-safe way. A rule may give up rewrites, but must never allow one that breaks compilation.
- **Simple and sound:** prefer sound rules over precise but unsound ones, and simple rules users can understand over complicated ones.
- **Parameters first:** give up return-type generalizations before parameter ones, since generalizing parameters is what adds reusability.
- **Behavior:** a rewrite must not change which method a call resolves to.
- **Checking:** compile the rewritten code and compare javac's errors with the original's (some libraries already have errors). Use javac, not JDT: they disagree on some Java 7 generics code (`docs/jdt-lessons.md`).
- **More than VarJ:** more rewrites than VarJ isn't wrong if the code still compiles. Differences from VarJ must be explained.

## Conventions

- **Branches and pull requests:** each phase or change gets its own branch off `main` and its own pull request, and CI must pass before merging. Read `docs/roadmap.md` first, and update its status when a phase finishes.
- **Before merging a pull request** that changes code (`src/`, `examples/`, the build, the `varj/` pin), CI must pass: both jobs, the `libraries` tests included (since 2026-12-08; before, they ran only locally). Running `./gradlew build libraryTest` locally first, with `JDK7_RT` and `JDK8_HOME` set, gives faster feedback on a change to the analysis, but isn't required.
- **Changelog:** add notable changes to `[Unreleased]` in `CHANGELOG.md` (Keep a Changelog, SemVer) in the same pull request.
- **Formatting:** Java is indented with 4 spaces.
- **Sorted output:** tools write per-item outputs in sorted order, so runs can be compared line by line. JDT doesn't return members in source order (see the lessons), so sort.
- **Logging:** no logging framework. Results are output, and if diagnostics are needed later, use `java.lang.System.Logger` (roadmap, "Decisions").
- **VarJ:** it may mention and link wildj and the plugin (since 2026-12-08), but stays the paper's artifact: its rules are written in its own terms, and its docs cite only VarJ's results (CLAUDE.md).
- **JDT's license:** JDT is EPL-2.0 and wildj is Apache 2.0, so don't copy JDT source into wildj's files.
