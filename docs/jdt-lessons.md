# JDT and wildj: lessons learned

What working on wildj has taught so far: facts about JDT that weren't obvious, and ways of working that paid off or would have saved time. Each lesson says where it came from and what to do about it. Add to it as the port goes on. VarJ's counterparts are `varj/docs/jastadd-lessons.md` (JastAdd and performance) and the "Lessons learned" section of `varj/docs/known-unsafe-rewrites.md` (designing sound rewrite rules), which apply to wildj's rules too.

## JDT

### Bindings are usable only inside `createASTs` (Phase 2)

`ASTParser.createASTs` delivers each compilation unit (`FileASTRequestor.acceptAST`), then each requested binding key (`acceptBinding`), all before it returns. Once it returns, JDT may not resolve bindings it hasn't resolved yet: the lookup environment behind them is gone.

**Do:** walk bindings inside the requestor's callbacks, as `JdtAnalyzer` does (`BindingHandler`). Compute what a rule needs there, and keep plain values (strings, records), not bindings, for later.

All compilation units arrive before the requested bindings. So a fact that needs a scan of every source, such as which private members are used through another instance (`PrivateThisUses`), is complete by the time the bindings are processed. `SignatureBoundsTest.privateFieldUsedThroughAnotherInstanceCounts` depends on that order and checks it.

### An exception from the requestor stops `createASTs` (Phase 7b)

An unchecked exception thrown from `acceptAST` or `acceptBinding` passes out of `createASTs`: JDT stops parsing and doesn't swallow it (checked in standalone mode, `JdtSourcesTest.cancelingStopsTheAnalysis`). So wildj cancels by throwing `AnalysisCanceledException` from its callbacks, and an IDE's parse can also take its own monitor.

**Do:** give the analysis to an IDE as a requestor its parser calls (`JdtSources`), not as a method taking finished `CompilationUnit`s: bindings must be walked inside the callbacks, and a whole-program analysis needs all units from one parse, whose bindings are shared.

### The class library: a jar only up to source level 8 (setup, Phase 1)

JDT reads a jar like JDK 7's `rt.jar` as the class library only at source level 8 or lower. At 9 or later, `ASTParser` needs a modular JDK and throws `IllegalStateException: Missing system library`.

A JDK 9+ home works if it's passed as its `lib/jrt-fs.jar`, with `includeRunningVMBootclasspath` false. That's how `--jdk` takes a JDK home. Passing a jar that isn't a class library at source level 9+ fails with the same "Missing system library".

**Do:** reject a jar at source level 9+ with a clear message before parsing (`ClassLibrary.of`), and use `--source 7 --jdk $JDK7_RT` to compare with VarJ's references.

### Source levels: `1.7`, not `7` (Phase 1)

`JavaCore.setComplianceOptions` and `JavaCore.getAllVersions()` name Java 8 and older as `1.8`, `1.7` and so on, and 9 and later as `9`, `10` and so on. The first entry of `getAllVersions()` is `cldc1.1`, not a Java version.

**Do:** normalize `--source` (`JdtAnalyzer.jdtVersion`), and name the latest supported version in messages (`JavaCore.latestSupportedJavaVersion()`), not the first.

### JDT's compiler starts at Java 8 (wildj-ide's Phase 4)

JDT 3.47 knows the names of Java 7 and older (`getAllVersions()` lists them), but its compiler supports only source level 1.8 and later: `JavaCore.isJavaSourceVersionSupportedByCompiler("1.7")` is false, `getAllJavaSourceVersionsSupportedByCompiler()` starts at `1.8`, and `setComplianceOptions("1.7", options)` sets no source level at all. An Eclipse 2026-09 project set to 1.7 reports 1.8. So `--source 7` parses Java 7 code as Java 8 in effect: on the paper's five libraries, the command line at `--source 7` and the plugin on Eclipse projects at 1.8 make the same edits. The differences that matter (Java 8's inference of poly expressions) are what `CompileCheckTest` checks with JDK 8's javac at `-source 1.6`.

**Do:** don't rely on JDT to reject Java 8 code at `--source 7`; check rewrites of Java 7 code with javac at its own source level.

### Looking up types by name (Phase 1)

A standalone `ASTParser` can resolve types that no source mentions, through binding keys passed to `createASTs` (`BindingKey.createTypeBindingKey`). A key uses `$` for nested types, so for a dotted name like `java.util.Map.Entry`, try each split into package and nested names, the longest package first (`JdtAnalyzer.candidateKeys`).

With binding recovery on, a key for a type that doesn't exist can come back as a recovered binding rather than null. **Do:** filter out `isRecovered()` bindings.

### Members don't come in source order (Phase 2)

`ITypeBinding.getDeclaredMethods()` doesn't return members in source order: for a source type, JDT returns them sorted by name (checked: `spike.Source` gives `Source, drainTo, extendsIter, ...`). Binary types come in an order of JDT's own. ExtendJ's order differs from both.

**Do:** sort per-item output (the convention anyway), and compare with VarJ as sorted lists, never by position.

### Type variables: use `isEqualTo` (Phase 2)

The occurrences of a type variable in member signatures, in wildcard bounds and in the declaring type's `getTypeParameters()` are the same variable for `isEqualTo` (`JdtTypeApiTest.wildcardsInSignatures`). `SignatureBounds` relies on that, and doesn't compare names, which can repeat across scopes.

### Wildcards and capture (Phase 2)

- A wildcard argument is `isWildcardType()`. `getBound()` is null for `?`, and `isUpperbound()` tells `? extends` from `? super`.
- From a parameterized type, `getTypeDeclaration()` gives the generic type, and `getTypeArguments()` the arguments.
- Capture types appear in expression types, not in declared signatures. `src.next()` on an `Iterator<? extends T>` has a capture type, and `getWildcard()` leads back to the wildcard and its bound (`JdtTypeApiTest.captureInExpressionTypes`). Method-body analysis (Phase 5) will need this; the signature rules don't.

### JDT and javac disagree on some Java 7 generics (Phase 1)

On Apache Collections (`varj/analyzed_libs/collections-generic-4.01/src/java`, Java 7, JDK 7 class library), javac reports 3 errors and JDT reports 6. They share the 3 "Object cannot be converted to E" errors, and JDT adds 3 about converting captured wildcard types (`Transformer<capture of ? super I, ...>` to `Transformer<I,O>`).

**Do:** check rewritten code with javac's error set, not JDT's, as CLAUDE.md says. Don't treat a JDT compile error as proof that a rewrite broke the code.

### JDT as an OSGi bundle: require it, don't import its packages (Phase 7a)

bnd's default is `Import-Package` for every package the code uses, which for JDT gives `org.eclipse.jdt.core`, `org.eclipse.jdt.core.compiler`, `org.eclipse.jdt.core.dom` and `org.eclipse.core.runtime`. Two of those are split packages: `org.eclipse.jdt.core.compiler` is in both `org.eclipse.jdt.core` and `org.eclipse.jdt.core.compiler.batch` (ECJ; `IProblem` lives there, and `jdt.core` reexports it), and `org.eclipse.core.runtime` in both `org.eclipse.equinox.common` (with a mandatory attribute) and `org.eclipse.core.runtime`. An import wires to one exporter, so it can see only part of the package. `Require-Bundle: org.eclipse.jdt.core` sees all of it, through the reexport, and is what Eclipse's own JDT clients use. Also, JDT's Maven POMs don't bring everything an OSGi framework needs: `org.eclipse.core.contenttype` needs Declarative Services (Felix SCR), which an Eclipse install has. `./gradlew resolveBundle` checks the wiring with bnd's resolver.

## Cross-checking with VarJ

### Compare whole class libraries: it's cheap (Phase 3)

`varj variance` and `wildj variance` each take under a second on all 2,434 classes in JDK 7's `java.*` packages, and the same on JDK 8's 3,102. So the strongest available check of the solver and of reading binary types costs nothing: run both on every class and `diff` the outputs. Identical output there says much more than a few hand-picked types.

**Do:** whenever a phase changes what wildj infers, compare on a whole library, not only on small inputs.

### Generate constraints inside JDT's callbacks, solve outside (Phase 3)

Constraint generation needs bindings, so it must run inside `createASTs`'s callbacks (see above). Solving needs only the variance expressions, which are plain values. So `JdtAnalyzer.variances` builds the whole constraint system in the callbacks, and solves once after parsing returns. The split also keeps the solver free of JDT, as decided.

### VarJ's log is an exact oracle (Phase 2)

`varj variance -v 3` logs every bound it computes, in a stable notation. Making wildj's `VExpr.toString()` and `Bound.origin` write the same notation turned the spike into a line-by-line comparison (`scripts/varj-bounds.py`, `SignatureBoundsTest`), rather than a comparison of final variances, which can agree by accident.

Two details:
- **Lines name declarations, not type parameters.** Each line names the declaration a bound comes from (`boundsFromArgTypes(test.WList.add [arg 0])`), not the type parameter it bounds. So compare per declaring type. An inner class's members bound the enclosing class's parameters but carry the inner class's name, so list the inner class too.
- **Lines are logged once.** VarJ's attributes are cached, so each bound is logged once however many times it's used. Ask VarJ for the variances of exactly the types to compare, so their bounds are all computed.

**Do:** check the oracles in as files, so the tests don't need a VarJ build, and regenerate them when an input or the VarJ pin changes.

### Matching VarJ's IDs means matching ExtendJ's names (Phase 4a)

VarJ's per-item IDs come from ExtendJ's `fullName`, which has quirks a port must copy to compare line by line:
- **Primitives:** a primitive type is `@primitive.int`.
- **Arrays:** an array type is its element's simple name plus `[]`, without the package: `Object[]`, `Entry[]`, even `Set[][]` for `Set<Integer>[][]`.
- **Local and anonymous classes:** a local class is `pkg.Outer.Local`, and an anonymous class is `pkg.Outer.#Anonymous`, so IDs repeat. Compare sorted lists, not sets.
- **Raw types count:** ExtendJ's raw types are parameterized types (`RawClassDecl` extends `ParClassDecl`), so VarJ lists raw-typed declarations (860 in the five libraries). But JDT also calls a non-generic inner class of a raw type raw, and ExtendJ doesn't.
- **Varargs:** a varargs parameter's type access is its element type.

**Do:** when a comparison shows a whole class of differences, look for a naming rule before suspecting the analysis. Every declaration difference in 4a was one of these, except the two explained ones.

### Build constraints in `acceptBinding` when they depend on every unit (Phase 4a)

JDT calls `acceptAST` once per compilation unit, in order. A type's bounds depend on the private-use scan of its unit, and a constraint system pulls in types from other units. Building constraints in `acceptAST` would read scans not done yet.

**Do:** collect in `acceptAST` and build in `acceptBinding`, which JDT calls only after every unit. Request at least one binding (`JdtAnalyzer.candidates` asks for `java.lang.Object`) so that it's called at all.

### That one callback must check for a cancel too (wildj-ide's Phase 4)

Building in `acceptBinding` puts most of the work after the last unit in a single callback: on Guava it took 15 of the analysis's 16 seconds, with no check for a cancel, so canceling in Eclipse a few seconds in stopped nothing until the end. Most of it was finding overriding methods and overloads in subtypes, which walked every source type's supertypes for every method.

**Do:** check for a cancel inside long loops in the callback (`InfluenceEdges.finish` takes a checkpoint, run before each method), and walk the source types' supertypes once (`SourceSubtypes`). Guava now takes 4 seconds, and `libraryTest` about 2 minutes instead of 6.

### The cross-check can find bugs in the reference (Phase 4a)

wildj looked for uses of a private member through other instances in the whole compilation unit, VarJ only in the member's own class. On the paper's libraries that gave one difference: Apache's `TreeBidiMap.Node#K`, `+` in VarJ and `o` in wildj, and 9 declarations VarJ generalized to `Node<? extends K, V>`. Java lets the whole top-level class use a private member (JLS 6.6.1), so VarJ's rule missed uses. A 15-line example (`src/test/resources/inputs/privatethis/`) showed VarJ rewriting `fill(Node<String> n) { n.set("x"); }` to `fill(Node<? extends String> n)`, which doesn't compile. The 9 rewrites in Apache happened to compile, so VarJ's own compile check couldn't find it.

The fix went into VarJ (unsafe rewrite 6 in `varj/docs/known-unsafe-rewrites.md`), and v1.0.0 was retagged to include it. With the pin moved, the difference is gone.

**Do:** when wildj and VarJ differ, don't assume VarJ is right. Reduce the difference to the smallest program, compile both tools' rewrites of it with javac, and fix whichever tool is wrong. Fix VarJ in its own terms (CLAUDE.md, "Private: keep it out of VarJ"), then move the pin as its own commit.

### An oracle must be deterministic: check it by running it twice (Phase 4b)

VarJ's influence graph for JScience changed between runs. A call on a type variable whose bound inherits one abstract method from two interfaces (`Field<F>` gets `times` from `Ring` and `GroupMultiplicative`) resolves to whichever ExtendJ's `TypeVariable.memberMethods` lists first, and that's a `HashSet` of `MethodDecl`s, ordered by identity hash codes. So the edges from 31 calls depended on the run. It looked stable for a while because identity hash codes repeat when a program does exactly the same work; changing the generator changed them.

The first fix did nothing: VarJ's `AnalysisSettings.compile()` already runs the whole analysis (`evaluateInPhases`), so setting the calls' `decl()` afterwards came too late. `VarjFlows` now repeats `compile()` without its last step, fixes the calls, and then runs the analysis.

**Do:** generate an oracle twice and `diff` the results before trusting it, and after any change to the generator. When you patch a reference tool's state, check that the patch changes its output.

### Emulate the reference's failures in the test, don't port them (Phase 4b)

ExtendJ fails to resolve 63 calls in the five libraries that JDT and javac resolve, mostly between generic overloads. VarJ's graph has no edges through them, and 4c's unresolved-calls rule keeps what flows into them from changing. Porting that failure into wildj would be wrong. The oracle lists the calls, and the test passes them to `JdtAnalyzer.candidates`, which then treats them as ExtendJ does. That way the rest of the graph can still be compared exactly. A second test runs without the list and checks that the difference is confined to those calls, so the handicap hides nothing else.

**Do:** when the reference fails on input that the new tool handles, make the failure an input to the comparison (a list in the oracle), not a rule.

### ExtendJ's raw types are erased copies (Phase 4b)

In ExtendJ, a member reached through a raw type is the raw type's erased copy, and VarJ asks the copy, not the source member, whether it's useful. A parameterized type erased to a raw one never is. So:
- an argument passed through a raw receiver (`Amount that; that.to(u)`) has no destination if the parameter's declared type is parameterized;
- the same holds for a field written through a raw receiver;
- a source node whose type is raw never "may promote a wildcard".

A type variable or an array still counts. JDT also calls the class of a static call `C.m(...)` raw when C is generic; ExtendJ doesn't, so the rule applies only to instance members.

**Do:** when a whole class of edges differs, look at how the reference represents the types involved before looking at the rules.

### Override edges: what counts as a source type (Phase 4b)

VarJ relates methods by signature among all source types: enums and enum constant bodies included, and static methods to the static methods they hide. Only source methods contribute the edges back from overridden methods, not class-library methods. Each of these was a separate group of differences (Guava's enums alone gave 60 missing edges).

**Do:** start from the smallest library that differs (JPaul here, then Trove) and fix one class of differences at a time. Most fixes made the larger libraries match too.

### The body analysis matched on the first run; JPaul found the one gap (Phase 5a)

Porting `AnalyzeMethodBody.jrag` reused what Phase 4 built: destinations come from `InfluenceEdges.destination` (with raw receivers resolved to the declared member, as VarJ's `sourceDecl()` does), and related methods from its override search. Four libraries matched VarJ's `--bodies` reference on the first run. JPaul's 9 differences were one rule: VarJ treats the collection in an enhanced `for` as flowing to the loop variable, as well as calling `iterator()`.

**Do:** when a rule has several parts in the reference (VarJ's `VarAccess` and `EnhancedForStmt` both contribute uses for the same name), check whether they add up rather than replace each other. And keep the smallest library for last when four match: it's the one with the odd cases.

There's no JDT binding for the `iterator()` an enhanced `for` calls: look it up in the expression's type and its supertypes.

### Run the libraries the way the harness does (Phase 1)

Pointing wildj at a library's whole directory pulls in its test code, which needs JUnit, and gives thousands of compile errors (4,392 for Apache Collections). With the harness's sources and classpath (`varj/experiments/libraries.json`), four libraries have none and Apache has 6.

**Do:** take sources and classpaths from `libraries.json` when running the paper's libraries.

### Where wildj and VarJ differ on purpose

| Difference | Why |
|---|---|
| Line numbers in local variable IDs after escaped Unicode line separators (`\u0085`, `\u2028`, `\u2029`). | ExtendJ's scanner counts them as line breaks; the JLS (3.4) counts only CR and LF, as JDT does. Guava's `CharMatcher.java` has six, so VarJ's two local IDs after them are 6 lines too high. |

| Which inherited abstract method a call resolves to, when an abstract class inherits the same method from a superclass and an interface. | ExtendJ takes the first it finds; JDT may take another. Guava's `forward.next()` on an `UnmodifiableListIterator` is `Iterator.next` in VarJ and `ListIterator.next` in wildj. Both are correct. |
| An enhanced `for` over a parameter (`--bodies`). | Both bound the parameter's use-site variables only by the `iterator()` call. VarJ used to also compare the loop variable's type with the parameter's, keeping 9 JPaul parameters from getting a wildcard (sound, but less precise; changed in VarJ PR #33, in the `varj/` pin since wildj PR #13). |
| A parenthesized parameter used as a qualifier, `(p).m()` (`--bodies`). | Both count it as `p.m()`. VarJ used to miss the use, so nothing bounded the parameter's use-site variable by m (VarJ's unsafe rewrite 9, fixed in VarJ PR #32, in the `varj/` pin since wildj PR #12). No library has one. |
| Calls ExtendJ can't resolve. | JDT and javac resolve them. The influence cross-check emulates ExtendJ's failures (see above); wildj keeps what flows into a call it can't resolve from changing, as VarJ does; JDT resolves those 63, so wildj may rewrite around them. |

Add a row whenever wildj deliberately departs from VarJ. The ones that show up in the cross-checks are also in `src/test/resources/oracle/candidates-differences.tsv` and `flows-differences.tsv`, where the tests apply them. `flows-differences.tsv` also records one difference not yet explained: an edge in JScience from `Amount.to`'s return to its own parameter. No source expression or qualified call produces it in VarJ, and it changes no reach count.

## The command line (Phase 1)

- **Commas in list options.** JCommander splits list option values at commas by default, which would break `-cp` entries and `--only` names that contain commas. Every list option uses `NoSplitter`.
- **Command descriptions in help.** JCommander doesn't print a command's description in `wildj COMMAND --help`, so `Main` prints it, wrapped to 80 columns.
- **Option names.** An option that does nothing yet is worse than a missing one: `--no-color` waits until wildj prints color.

## Working on the setup

- **Test the devcontainer with a login shell.** VS Code runs `postCreateCommand` and terminals in a login, interactive shell, where SDKMAN sets `JAVA_HOME`, so test with `bash -lic '...'` or JDK problems stay hidden (CLAUDE.md, "Devcontainer").
- **Use a scratch clone for container tests.** Build from a fresh clone in a scratch directory, not the working checkout, and remove the container and image afterwards.
