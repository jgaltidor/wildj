package io.github.jgaltidor.wildj.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.api.Progress;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

class MainTest {

    static final String DEMO = "src/test/resources/inputs/demo";
    static final String LISTS = DEMO + "/Lists.java";

    @TempDir
    Path tmp;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int run(String... args) {
        return run(new JdtAnalyzer(), args);
    }

    private int run(Analyzer analyzer, String... args) {
        return Main.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8), analyzer);
    }

    private String out() {
        return out.toString(StandardCharsets.UTF_8);
    }

    private String err() {
        return err.toString(StandardCharsets.UTF_8);
    }

    private String outdir() {
        return tmp.resolve("out").toString();
    }

    // Commands and usage

    @Test
    void helpListsTheCommands() {
        assertEquals(0, run("--help"));
        assertTrue(out().contains("rewrite PATH...") && out().contains("variance TYPE..."), out());
    }

    @Test
    void noArgumentsPrintsTheCommands() {
        assertEquals(2, run());
        assertTrue(err().contains("Usage: wildj COMMAND"), err());
    }

    @Test
    void commandHelpShowsItsOptions() {
        assertEquals(0, run("rewrite", "--help"));
        assertTrue(out().contains("--outdir") && out().contains("--jdk") && out().contains("--only"), out());
        assertFalse(out().contains("--jastaddj"), out());
    }

    @Test
    void optionBeforeTheCommandIsRejected() {
        assertEquals(2, run("--bodies", "variance", "java.util.List"));
        assertTrue(err().contains("put the command first"), err());
    }

    @Test
    void unknownOption() {
        assertEquals(2, run("rewrite", "--nope", LISTS));
        assertTrue(err().contains("Run 'wildj rewrite --help'"), err());
    }

    // rewrite

    @Test
    void rewriteIsTheDefaultCommand() {
        assertEquals(0, run("-d", outdir(), LISTS));
        assertTrue(Files.isRegularFile(tmp.resolve("out/Lists.java")));
        assertTrue(out().contains("0 changes in 0 of 1 files"), out());
    }

    @Test
    void rewriteCopiesADirectoryWithRelativePaths() throws IOException {
        assertEquals(0, run("rewrite", "--source", "21", "-d", outdir(), "src/test/resources/inputs"));
        assertEquals(Files.readString(Path.of(LISTS)), Files.readString(tmp.resolve("out/demo/Lists.java")));
        assertTrue(Files.isRegularFile(tmp.resolve("out/demo/Pair.java")));
        assertTrue(Files.readString(tmp.resolve("out/demo/Pair.java"))
                .contains("public <C> Pair<? extends C, ? extends B> mapFirst("));
        assertTrue(Files.readString(tmp.resolve("out/spike/spike/Shapes.java"))
                .contains("<U extends E> void addAll(Iterator<? extends U> items)"));
        String json = Files.readString(tmp.resolve("out/wildj-edits.json"));
        assertTrue(json.contains("\"explanation\": \"Iterator<U> -> Iterator<? extends U>: java.util.Iterator's E is "
                + "covariant.\""), json);
        assertEquals("", err());
    }

    @Test
    void rewriteAppliesTheAnalyzersEdits() throws IOException {
        Path lists = Path.of(LISTS);
        String text = Files.readString(lists);
        int offset = text.indexOf("Iterator<? extends T>");
        Analyzer analyzer = fakeAnalyzer(List.of(
                new Edit(lists, offset, "Iterator<? extends T>".length(), "Iterator<? extends T>",
                        "Iterator<? extends \"T\">", "why")));
        assertEquals(0, run(analyzer, "-d", outdir(), LISTS));
        String copy = Files.readString(tmp.resolve("out/Lists.java"));
        assertTrue(copy.contains("Iterator<? extends \"T\">"), copy);
        assertTrue(out().contains("1 change in 1 of 1 files"), out());
        assertTrue(out().contains("To see the changes: diff " + LISTS), out());
        String json = Files.readString(tmp.resolve("out/wildj-edits.json"));
        assertTrue(json.contains("\"replacement\": \"Iterator<? extends \\\"T\\\">\""), json);
        assertTrue(json.contains("\"line\": 13"), json);
    }

    @Test
    void dryRunListsEditsAndWritesNothing() throws IOException {
        Path lists = Path.of(LISTS);
        int offset = Files.readString(lists).indexOf("Collection<? super T>");
        Analyzer analyzer = fakeAnalyzer(List.of(new Edit(lists, offset, 10, "Collection", "Iterable", "why")));
        assertEquals(0, run(analyzer, "-n", "-d", outdir(), LISTS));
        assertTrue(out().contains(LISTS + ":13: Collection -> Iterable"), out());
        assertTrue(out().contains("dry run"), out());
        assertFalse(Files.exists(tmp.resolve("out")));
    }

    /** Phase 5b: the same edits as {@code varj rewrite -n --bodies} on this input (VarJ v1.0.0). */
    @Test
    void rewriteWithBodies() {
        String uses = "src/test/resources/inputs/bodies/bodies/Uses.java";
        assertEquals(0, run("-n", uses));
        assertEquals(List.of(uses + ":91: Iterator<T> -> Iterator<? extends T>"), editLines());
        out.reset();
        assertEquals(0, run("-n", "--bodies", uses));
        assertEquals(List.of(
                uses + ":17: List<T> -> List<? extends T>",
                uses + ":46: Box<T> -> Box<? super T>",
                uses + ":51: Box<T> -> Box<? extends T>",
                uses + ":56: Box<T> -> Box<? super T>",
                uses + ":66: Box<T> -> Box<?>",
                uses + ":74: Map<K, String> -> Map<K, ?>",
                uses + ":85: List<T> -> List<? extends T>",
                uses + ":90: List<T> -> List<? extends T>",
                uses + ":91: Iterator<T> -> Iterator<? extends T>"), editLines());
    }

    /** The edit lines of a dry run's output. */
    private List<String> editLines() {
        return out().lines().filter(l -> l.contains(".java:")).toList();
    }

    @Test
    void selectionReachesTheAnalyzer() {
        List<AnalysisRequest> requests = new ArrayList<>();
        Analyzer analyzer = new FakeAnalyzer(List.of()) {
            @Override
            public RewriteResult rewrite(AnalysisRequest request, Progress progress) {
                requests.add(request);
                return super.rewrite(request, progress);
            }
        };
        assertEquals(0, run(analyzer, "-n", "--only", "demo.Lists", "--only", "demo.Pair,x", "--exclude",
                "demo.Lists.addAll", "--bodies", "--all-private", LISTS));
        AnalysisRequest request = requests.get(0);
        assertEquals(List.of("demo.Lists", "demo.Pair,x"), request.options().only());
        assertEquals(List.of("demo.Lists.addAll"), request.options().exclude());
        assertTrue(request.options().bodies() && request.options().allPrivate());
        assertFalse(request.options().filter().includes("demo.Lists.addAll"));
        assertTrue(request.options().filter().includes("demo.Lists.other"));
    }

    @Test
    void nonEmptyOutdirNeedsForce() throws IOException {
        Files.createDirectories(tmp.resolve("out"));
        Files.writeString(tmp.resolve("out/old.txt"), "x");
        assertEquals(2, run("-d", outdir(), LISTS));
        assertTrue(err().contains("isn't empty"), err());
        assertEquals(0, run("--force", "-d", outdir(), LISTS));
    }

    @Test
    void outdirMayNotContainAnInput() throws IOException {
        Path input = tmp.resolve("out/src/A.java");
        Files.createDirectories(input.getParent());
        Files.writeString(input, "class A {}");
        assertEquals(2, run("--force", "-d", outdir(), input.toString()));
        assertTrue(err().contains("contains the input"), err());
    }

    @Test
    void outdirInsideAnInputIsSkipped() throws IOException {
        Path src = tmp.resolve("src");
        Files.createDirectories(src);
        Files.writeString(src.resolve("A.java"), "class A {}");
        assertEquals(0, run("-d", src.resolve("wildj-out").toString(), src.toString()));
        out.reset();
        assertEquals(0, run("--force", "-d", src.resolve("wildj-out").toString(), src.toString()));
        assertTrue(out().contains("of 1 files"), out());
    }

    @Test
    void byteOrderMarkIsKeptAndEditsLandInPlace() throws IOException {
        // JDT skips a UTF-8 byte-order mark, so edits count from after it
        // (issue #49: they landed one character early).
        Path src = tmp.resolve("src/p");
        Files.createDirectories(src);
        Files.writeString(src.resolve("S.java"), "\uFEFFpackage p;\ninterface Source<T> { T next(); }\n"
                + "class S { static int count(Source<Number> s) { return s.next().intValue(); } }\n");
        assertEquals(0, run("-d", outdir(), tmp.resolve("src").toString()));
        assertEquals("\uFEFFpackage p;\ninterface Source<T> { T next(); }\n"
                + "class S { static int count(Source<? extends Number> s) { return s.next().intValue(); } }\n",
                Files.readString(tmp.resolve("out/p/S.java"), StandardCharsets.UTF_8));
        assertTrue(Files.readString(tmp.resolve("out/wildj-edits.json")).contains("\"line\": 3"),
                "the edit's line counts from the text after the mark");
    }

    @Test
    void copiesWithTheSamePathAreRefused() throws IOException {
        // Issue #49: the second copy replaced the first.
        Path a = tmp.resolve("a/S.java");
        Path b = tmp.resolve("b/S.java");
        Files.createDirectories(a.getParent());
        Files.createDirectories(b.getParent());
        Files.writeString(a, "class S {}");
        Files.writeString(b, "class T {}");
        assertEquals(2, run("-d", outdir(), a.toString(), b.toString()));
        assertTrue(err().contains("would both be copied to"), err());
        assertFalse(Files.exists(tmp.resolve("out")), "nothing is written");
        // A dry run writes no copies, so it's allowed.
        assertEquals(0, run("-n", a.toString(), b.toString()));
    }

    @Test
    void aFileGivenTwiceIsAnalyzedOnce() throws IOException {
        Path src = tmp.resolve("src");
        Files.createDirectories(src);
        Files.writeString(src.resolve("A.java"), "class A {}");
        assertEquals(0, run("-d", outdir(), src.toString(), src.resolve("../src/A.java").toString()));
        assertTrue(out().contains("of 1 files"), out());
        assertFalse(err().contains("error"), err());
    }

    @Test
    void missingInput() {
        assertEquals(2, run("no/such/File.java"));
        assertTrue(err().contains("no such file or directory: no/such/File.java"), err());
    }

    @Test
    void noInputs() {
        assertEquals(2, run("rewrite", "-n"));
        assertTrue(err().contains("no source files or directories given"), err());
    }

    @Test
    void compileErrorsAreWarnings() {
        // Pair.java declares a record: a syntax error at Java 11.
        assertEquals(0, run("-n", DEMO));
        assertTrue(err().contains("error: " + DEMO + "/Pair.java:6: "), err());
        assertTrue(err().contains("Warning: "), err());
    }

    @Test
    void missingClasspathEntry() {
        assertEquals(2, run("-n", "-cp", "/no/such.jar", LISTS));
        assertTrue(err().contains("-cp: no such file or directory: /no/such.jar"), err());
    }

    // --jdk and --source

    @Test
    void jdkHome() {
        assertEquals(0, run("-n", "--jdk", System.getProperty("java.home"), LISTS));
        assertEquals("", err());
    }

    @Test
    void missingJdk() {
        assertEquals(2, run("-n", "--jdk", "/no/such/jdk", LISTS));
        assertTrue(err().contains("--jdk: no such file or directory"), err());
    }

    @Test
    void jarNeedsSourceLevel8OrLower() throws IOException {
        Path jar = Files.createFile(tmp.resolve("rt.jar"));
        assertEquals(2, run("-n", "--jdk", jar.toString(), LISTS));
        assertTrue(err().contains("works only with --source 8 or lower"), err());
    }

    @Test
    void unsupportedSourceLevel() {
        assertEquals(2, run("-n", "--source", "99", LISTS));
        assertTrue(err().contains("--source 99 isn't supported"), err());
    }

    // variance

    @Test
    void varianceOfLibraryTypes() {
        assertEquals(0, run("variance", "java.util.Iterator", "java.util.Map.Entry", "java.lang.String"));
        assertEquals("java.util.Iterator<E>\n  E: + (covariant)\njava.util.Map.Entry<K, V>\n  K: + (covariant)\n"
                + "  V: o (invariant)\njava.lang.String has no type parameters\n",
                out().replace(System.lineSeparator(), "\n"));
        assertEquals("", err());
    }

    @Test
    void varianceOfATypeInTheSources() {
        assertEquals(0, run("variance", "--source", "21", "demo.Pair", DEMO));
        assertTrue(out().startsWith("demo.Pair<A, B>\n"), out());
    }

    /** Uses of a private member from the enclosing class count; ignoring them would make K covariant, unsoundly. */
    @Test
    void privateMethodCalledFromTheEnclosingClassCounts() {
        assertEquals(0, run("variance", "p.Outer.Node", "src/test/resources/inputs/privatethis"));
        assertTrue(out().contains("K: o (invariant)"), out());
    }

    @Test
    void varianceOfAMissingType() {
        assertEquals(1, run("variance", "no.Such", "java.util.List"));
        assertTrue(err().contains("type not found: no.Such"), err());
        assertTrue(out().contains("java.util.List<E>"), out());
    }

    @Test
    void varianceNeedsATypeName() {
        assertEquals(2, run("variance", DEMO));
        assertTrue(err().contains("no type names given"), err());
    }

    /** Returns the given edits and no problems. */
    private static Analyzer fakeAnalyzer(List<Edit> edits) {
        return new FakeAnalyzer(edits);
    }

    private static class FakeAnalyzer implements Analyzer {
        private final List<Edit> edits;

        FakeAnalyzer(List<Edit> edits) {
            this.edits = edits;
        }

        @Override
        public void check(AnalysisRequest request) {
        }

        @Override
        public RewriteResult rewrite(AnalysisRequest request, Progress progress) {
            return new RewriteResult(edits, List.of());
        }

        @Override
        public VarianceResult variances(AnalysisRequest request, List<String> typeNames, Progress progress) {
            throw new UnsupportedOperationException();
        }

        @Override
        public StatsResult stats(AnalysisRequest request, Progress progress) {
            throw new UnsupportedOperationException();
        }
    }
}
