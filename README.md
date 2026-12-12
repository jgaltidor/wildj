# wildj

`wildj` infers the variance of Java's generic type parameters and rewrites sources to add or generalize use-site wildcards (`? extends`, `? super`, `?`) where that makes declarations more reusable without breaking compilation. It reimplements the analysis of [VarJ](https://github.com/jgaltidor/VarJ), the tool of the OOPSLA 2014 paper *Refactoring Java Generics by Inferring Wildcards, In Practice*, on Eclipse JDT, so it reads current Java. It is a command (`wildj`) and a library; [`wildj-ide`](https://github.com/jgaltidor/wildj-ide) builds the Eclipse plugin on it (install it from its [update site](https://jgaltidor.github.io/wildj-ide-updates/); its Eclipse Marketplace listing is awaiting review).

**Java versions.** Like VarJ, wildj's rules and tests cover the features of **Java 7 and older** (the code the paper analyzed). JDT reads any Java version; near the features Java 8 and later added (lambdas, method references, Java 8's type inference, `var`, records, patterns, switch expressions), wildj gives up rewrites rather than risk breaking compilation (`docs/java8-guards.md`, `docs/java12-guards.md`). Precise rules for them come later (`docs/roadmap.md`).

- [`docs/roadmap.md`](docs/roadmap.md): the plan and its decisions (moved here from VarJ at `134a96c`).
- [`DEVELOPMENT.md`](DEVELOPMENT.md): how to work on wildj, and how the analysis works; [`docs/jdt-lessons.md`](docs/jdt-lessons.md): lessons learned.

Status: version 1.1.1, the one the Eclipse plugin and the VS Code extension bundle (since their 1.2.1; 1.1.0 before). The `wildj` command infers variances and rewrites sources as VarJ does, from signatures or also from method bodies (`--bodies`), with the same results as VarJ on the paper's libraries, apart from explained differences; it also prints the paper's statistics (`wildj stats`), matching VarJ's reference runs. Rewrites are checked by compiling the rewritten code: the paper's five libraries and three Java 8+ libraries (Guava 33, Commons Collections 4, JGraphT) compile with no new errors. Since 1.1.0, one declaration can also be selected by its position, for the plugin's "generalize the declaration under the caret".

## Getting started

Clone with the VarJ submodule (the reference for cross-checks, pinned to VarJ `v1.0.1`):

```bash
git clone --recurse-submodules https://github.com/jgaltidor/wildj.git && cd wildj
```

(In an existing clone: `git submodule update --init varj`.)

### In the devcontainer (recommended)

Open the folder in VS Code and choose **Reopen in Container** (requires Docker and the Dev Containers extension). The container has JDK 21 (runs Gradle and wildj), JDK 8 (to build VarJ in `varj/`), JDK 7's `rt.jar` (`$JDK7_RT`), Python 3, Claude Code and `gh`. It fetches the `varj/` submodule if it's missing and runs `./gradlew build` when it's created. Run `claude` and `gh auth login` once; the logins are kept across rebuilds.

### On your own machine

JDK 17 or later to run Gradle; Gradle finds or downloads a JDK 21 for compiling.

```bash
./gradlew build          # compile and test
./gradlew installDist    # the launcher: build/install/wildj/bin/wildj
./gradlew publishToMavenLocal   # the OSGi bundle io.github.jgaltidor:wildj, for wildj-ide
```

## The `wildj` command

`variance` infers variances, the same as `varj variance`: from signatures, on every class in JDK 7's and JDK 8's `java.*` packages the two print identical output; with `--bodies`, also from how method bodies use their parameters. `rewrite` rewrites as VarJ does, with or without `--bodies`: on the paper's five libraries it makes VarJ's edits (with a few explained differences), and the rewritten sources compile with no new errors. `stats` computes the paper's statistics as VarJ's `InferStats` does, with the same results on the paper's libraries (apart from those differences).

```
wildj [rewrite] [options] PATH...           write rewritten copies of the sources (the default command)
wildj variance [options] TYPE... [PATH...]  print each type parameter's inferred variance
wildj stats [options] PATH...               print the paper's statistics for the sources
wildj COMMAND --help                        a command's options
```

`rewrite` writes a copy of every `.java` file in the inputs, with its rewrites applied, to `wildj-out/`, paths relative to each input, plus the list of edits as JSON (`wildj-out/wildj-edits.json`). It never modifies the sources.

```console
$ build/install/wildj/bin/wildj src/
$ build/install/wildj/bin/wildj variance java.util.Iterator
java.util.Iterator<E>
  E: + (covariant)
```

Options for all commands:
- `-cp, --classpath PATH`: jars and class directories the sources use (can be repeated).
- `--source N`: the Java version of the sources (default 11).
- `--jdk PATH`: the class library, a JDK home or a jar such as JDK 7's `rt.jar`; by default, the JDK running wildj. VarJ's reference results use `--source 7 --jdk $JDK7_RT`: JDT reads a jar like `rt.jar` only with `--source 8` or lower.
- `--bodies`: also analyze method bodies. `--all-private`: also analyze private instance members (accepted, but it has no effect yet: issue #23).
- `-v, --verbose N`: 2 lists the files analyzed, 3 prints stack traces.

Options for `rewrite`:
- `-d, --outdir DIR` (default `wildj-out`); `--force` writes into a non-empty one.
- `-n, --dry-run`: list the rewrites without writing files.
- `--edits FILE`: where to write the list of edits.
- `--log FILE`: also write the edits in VarJ's rewrite log format (`varj rewrite -m`), which VarJ's experiment harness compares.
- `--only NAME`, `--exclude NAME` (repeatable): rewrite only, or never, this package, type or member and what it declares, as in `--only com.example.Box --exclude com.example.Box.get`.

Options for `stats`:
- `--json FILE`: also write the totals as VarJ's `InferStats --json` does.
- `--details FILE`: also write the per-item lines, as `InferStats --details` does: each type parameter's variance, and each declaration with a parameterized type, whether it's rewritable, its type and its new type.

Exit status: 0 on success (compile errors in the sources are reported as warnings), 1 if the analysis failed, a type wasn't found or a file couldn't be written, 2 for a command-line mistake.

## Using wildj as a library

The jar is also an OSGi bundle, `io.github.jgaltidor.wildj`, so Eclipse and jdt.ls can load it with the IDE's own JDT; `wildj-ide` uses it that way. The `api` package and `JdtAnalyzer` are the API (`package-info.java`); it follows Semantic Versioning from 1.0.0.

**Getting it.** It isn't on Maven Central or GitHub Packages yet: `./gradlew publishToMavenLocal` installs `io.github.jgaltidor:wildj` in `~/.m2/repository`, at the version in `build.gradle` (`1.1.1`, the tag `v1.1.1`; `main` keeps that version until the next release). In Gradle or Maven, depend on it from `mavenLocal()`; JDT Core comes with it as a compile dependency. In a Tycho target platform, take wildj alone from Maven and JDT from the Eclipse release:

```xml
<location includeDependencyDepth="none" includeSource="yes" missingManifest="error" type="Maven">
  <dependencies>
    <dependency>
      <groupId>io.github.jgaltidor</groupId>
      <artifactId>wildj</artifactId>
      <version>1.1.1</version>
      <type>jar</type>
    </dependency>
  </dependencies>
</location>
```

**The bundle.** It exports `io.github.jgaltidor.wildj.api` (the API) and `io.github.jgaltidor.wildj.jdt` (for `JdtAnalyzer`). It requires the bundles `org.eclipse.jdt.core` 3.36 (Eclipse 2023-12) or a later 3.x and `org.eclipse.core.runtime`, and Java 17. The packages exported with `x-internal` (`influence`, `rewrite`, `stats`, `variance`) aren't API. `DEVELOPMENT.md`, "How the build works", explains the manifest.

**The API.** Build an `AnalysisRequest` and pass it to `JdtAnalyzer`. The edits are data, and the analyzer never writes files:

```java
AnalysisRequest request = new AnalysisRequest(
        List.of(Path.of("src/Box.java")),  // the sources, analyzed together
        List.of(),                         // classpath: jars and class directories
        null,                              // class library: null for the running JDK
        "11",                              // source level
        new AnalysisOptions(true, false,   // bodies, allPrivate
                List.of(), List.of()));    // only, exclude: see DeclarationFilter
Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(request);
for (Edit e : result.edits()) {
    // Replace e.length() characters at e.offset() of e.file() with e.replacement().
    System.out.println(e.file() + "@" + e.offset() + ": " + e.oldType()
            + " -> " + e.replacement() + " (" + e.explanation() + ")");
}
result.problems().forEach(p -> System.err.println("compile error: " + p));
```

**One declaration.** `AnalysisOptions.withPosition` selects a declaration by a position in its file, as an editor's caret does: on its name (or just after it) or anywhere in its type. It rewrites that declaration, a field, a parameter, a local or a method's return type, with the declarations its value flows to, which must change with it, and nothing else. The result names what was selected, and says why when it can't be generalized:

```java
AnalysisOptions one = AnalysisOptions.DEFAULT.withPosition(
        new SourcePosition(Path.of("src/Shelter.java"), offset), List.of());  // exclude: none
Analyzer.RewriteResult r = new JdtAnalyzer().rewrite(new AnalysisRequest(files, List.of(), null, "11", one));
for (SelectedDeclaration s : r.selected()) {  // none if no declaration with a parameterized type is there
    System.out.println(s.id() + (s.rewritable() ? "" : ": can't be generalized: " + s.whyNotRewritable()));
}
```

On `static int sum(List<Integer> xs)`, whose body only reads `xs`, it prints `List<Integer> -> List<? extends Integer> (... the method's body lets type argument 1 be covariant.)`. Offsets count characters (UTF-16 code units) of the file read as UTF-8, and a request's edits don't overlap. `variances` and `stats` work the same way; the Javadoc of `api` describes each type. Always analyze every source that uses the declarations you rewrite, since a rewrite is safe only if all uses were seen.

**In an IDE.** An IDE already parses its compilation units, with the project's classpath, source level and unsaved editors, so it doesn't build an `AnalysisRequest`: it implements `JdtSources`, whose `parse` runs one `ASTParser.createASTs` over the units and forwards the callbacks to wildj, which does its work inside them (the Javadoc of `JdtSources` has the Eclipse code). The units' files are the ones edits name:

```java
Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(sources, options, progress);
```

`progress` is an `api.Progress` (an adapter for Eclipse's `IProgressMonitor`, or `Progress.NONE`): wildj reports one unit of work per compilation unit and a few for the steps after, and if `isCanceled()` returns true it stops and throws `AnalysisCanceledException`. The `AnalysisRequest` methods take one too.

## Examples

[`examples/README.md`](examples/README.md) indexes small programs that show why each rewrite rule exists: a rewrite that once broke compilation or changed which method runs, and the rule that now prevents it. wildj's own are in `examples/`; those of rules from VarJ are in VarJ's `src/test/resources/knownissues/`.

## VarJ in `varj/`

The submodule gives VarJ's reference results, unit-test inputs, experiment harness and analyzed libraries without building VarJ. To run VarJ itself (for example on new inputs), build it in the devcontainer:

```bash
cd varj && scripts/build.sh      # fetches ExtendJ, builds with JDK 8
build/install/varj/bin/varj variance --bootclasspath $JDK7_RT java.util.Iterator
```

To move the reference to a newer VarJ: `cd varj && git fetch && git checkout <tag>`, then commit the new pointer in wildj.

## License

Apache License 2.0; see [`LICENSE`](LICENSE).
