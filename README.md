# wildj

Private. `wildj` reimplements VarJ's wildcard inference and rewriting on Eclipse JDT, for current Java; `wildj-ide` will build IDE plugins on it. VarJ: https://github.com/jgaltidor/VarJ (public; keep `wildj` out of it, see `CLAUDE.md`).

- [`docs/roadmap.md`](docs/roadmap.md): the plan and its decisions (moved here from VarJ at `134a96c`).

So far there's the setup for the work: a Gradle build with JDT, a test command, and a devcontainer.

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

`wildj signatures` parses Java sources with JDT, resolves bindings, and prints each declared method's signature, generics and wildcards included:

```console
$ build/install/wildj/bin/wildj signatures src/test/resources/inputs/demo/Lists.java
demo.Lists: Lists()
demo.Lists: public static <T> void addAll(java.util.Iterator<? extends T>, java.util.Collection<? super T>)
demo.Lists: public <E extends java.lang.Comparable<E>> E max(java.util.List<E>)
demo.Lists: int size(java.util.Map<java.lang.String,java.util.List<java.lang.Integer>>)
```

Options:
- `--source N`: the Java version of the sources (default 11). Records and other newer features need `--source 16` or later.
- `-cp PATH`: jars and class directories the sources use.
- `--bootclasspath JAR`: resolve JDK classes from this class library instead of the JDK running wildj, for example `--bootclasspath $JDK7_RT` (the library VarJ's reference results use). JDT reads a jar like `rt.jar` only with `--source 8` or lower.

## VarJ in `varj/`

The submodule gives VarJ's reference results, unit-test inputs, experiment harness and analyzed libraries without building VarJ. To run VarJ itself (for example on new inputs), build it in the devcontainer:

```bash
cd varj && scripts/build.sh      # fetches ExtendJ, builds with JDK 8
build/install/varj/bin/varj variance --bootclasspath $JDK7_RT java.util.Iterator
```

To move the reference to a newer VarJ: `cd varj && git fetch && git checkout <tag>`, then commit the new pointer in wildj.

## License

Apache License 2.0; see [`LICENSE`](LICENSE).
