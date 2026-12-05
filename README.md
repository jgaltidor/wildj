# wildj

Private. `wildj` reimplements VarJ's wildcard inference and rewriting on Eclipse JDT, for current Java; `wildj-ide` will build IDE plugins on it. VarJ: https://github.com/jgaltidor/VarJ (public; keep `wildj` out of it, see `CLAUDE.md`).

- [`docs/roadmap.md`](docs/roadmap.md): the plan and its decisions (moved here from VarJ at `134a96c`).
- [`DEVELOPMENT.md`](DEVELOPMENT.md): how to work on wildj, and how the analysis works; [`docs/jdt-lessons.md`](docs/jdt-lessons.md): lessons learned.

So far: the `wildj` command, with variance inference from signatures (the same results as VarJ), and the declarations a rewrite can change with their generalized types (the same as VarJ's on the paper's libraries, but not yet applied), and the influence graph between them (the same as VarJ's); the safety rules, the edits and method bodies are still to port.

## Getting started

Clone with the VarJ submodule (the reference for cross-checks, pinned to VarJ `v1.0.0`):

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
```

## The `wildj` command

`variance` infers variances from signatures, the same as `varj variance`: on every class in JDK 7's and JDK 8's `java.*` packages, the two print identical output. `rewrite` rewrites as VarJ does in signature-only mode: on the paper's five libraries it makes VarJ's edits (with a few explained differences), and the rewritten sources compile with no new errors. Method bodies (`--bodies`) aren't analyzed yet (`docs/roadmap.md`, "Repo 2", "Phases").

```
wildj [rewrite] [options] PATH...           write rewritten copies of the sources (the default command)
wildj variance [options] TYPE... [PATH...]  print each type parameter's inferred variance
wildj COMMAND --help                        a command's options
```

`rewrite` writes a copy of every `.java` file in the inputs, with its rewrites applied, to `wildj-out/`, paths relative to each input, plus the list of edits as JSON (`wildj-out/wildj-edits.json`). It never modifies the sources.

```console
$ build/install/wildj/bin/wildj src/
$ build/install/wildj/bin/wildj variance java.util.Iterator
java.util.Iterator<E>
  E: + (covariant)
```

Options for both commands:
- `-cp, --classpath PATH`: jars and class directories the sources use (can be repeated).
- `--source N`: the Java version of the sources (default 11).
- `--jdk PATH`: the class library, a JDK home or a jar such as JDK 7's `rt.jar`; by default, the JDK running wildj. VarJ's reference results use `--source 7 --jdk $JDK7_RT`: JDT reads a jar like `rt.jar` only with `--source 8` or lower.
- `--bodies`: also analyze method bodies. `--all-private`: also analyze private instance members.
- `-v, --verbose N`: 2 lists the files analyzed, 3 prints stack traces.

Options for `rewrite`:
- `-d, --outdir DIR` (default `wildj-out`); `--force` writes into a non-empty one.
- `-n, --dry-run`: list the rewrites without writing files.
- `--edits FILE`: where to write the list of edits.
- `--only NAME`, `--exclude NAME` (repeatable): rewrite only, or never, this package, type or member and what it declares, as in `--only com.example.Box --exclude com.example.Box.get`.

Exit status: 0 on success (compile errors in the sources are reported as warnings), 1 if the analysis failed, a type wasn't found or a file couldn't be written, 2 for a command-line mistake.

## VarJ in `varj/`

The submodule gives VarJ's reference results, unit-test inputs, experiment harness and analyzed libraries without building VarJ. To run VarJ itself (for example on new inputs), build it in the devcontainer:

```bash
cd varj && scripts/build.sh      # fetches ExtendJ, builds with JDK 8
build/install/varj/bin/varj variance --bootclasspath $JDK7_RT java.util.Iterator
```

To move the reference to a newer VarJ: `cd varj && git fetch && git checkout <tag>`, then commit the new pointer in wildj.

## License

Apache License 2.0; see [`LICENSE`](LICENSE).
