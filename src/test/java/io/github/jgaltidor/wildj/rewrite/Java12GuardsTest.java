package io.github.jgaltidor.wildj.rewrite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.eclipse.jdt.core.JavaCore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.DeclarationFilter;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * The guards for Java 12+ features (docs/java12-guards.md), on wildj's own
 * examples (examples/patterns, records, switch-expressions, no-rule-needed):
 * each guarded declaration isn't rewritten, for its rule's reason, those away
 * from the features still are, and the rewritten sources compile with javac
 * at Java 21, as the originals do. Without the guards, javac reports 21
 * errors in the rewrites from signatures. Java 22–25 syntax is analyzed without
 * failing; javac 21 can't compile it.
 */
class Java12GuardsTest {

    private static final Path EXAMPLES = Path.of("examples");
    private static final String PATTERN = "its type determines a pattern's or type test's type";

    @TempDir
    Path tmp;

    private static List<Path> files(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    private static AnalysisRequest request(Path root, String source, boolean bodies) throws IOException {
        return new AnalysisRequest(files(root), List.of(), null, source, AnalysisOptions.DEFAULT.withBodies(bodies));
    }

    /** Why a declaration isn't rewritable (null if it is), by its ID. */
    private static String whyNot(JdtAnalyzer.Candidates c, Rewrites r, String id) {
        Declaration d = c.declarations().stream().filter(x -> x.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("no declaration " + id));
        return r.whyNotRewritable(d.node());
    }

    private static void assertReason(JdtAnalyzer.Candidates c, Rewrites r, String id, String reason) {
        String why = whyNot(c, r, id);
        assertNotNull(why, id + " is rewritable");
        assertTrue(why.contains(reason), id + ": " + why);
    }

    @Test
    void patterns() throws IOException {
        Path root = EXAMPLES.resolve("patterns");
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = candidates(root, "21", bodies);
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            for (String m : List.of("typePattern(patterns.Source)", "negated(patterns.Source)",
                    "recordPattern(patterns.Pair)", "nestedRecordPattern(patterns.Pair)",
                    "inferredRecordPattern(patterns.Pair)", "plainInstanceof(patterns.Source)",
                    "reifiablePattern(patterns.Source)")) {
                assertReason(c, r, "patterns.Patterns#" + m + "#param0", PATTERN);
            }
            for (String m : List.of("typeCases(patterns.Shape)", "recordCases(patterns.Shape)",
                    "statementSwitch(patterns.Producer)")) {
                assertReason(c, r, "patterns.SwitchPatterns#" + m + "#param0", PATTERN);
            }
            assertNull(whyNot(c, r, "patterns.Patterns#plain(patterns.Source)#param0"));
            assertNull(whyNot(c, r, "patterns.SwitchPatterns#producerRead(patterns.Producer)#param0"));
        }
        // plain's and producerRead's parameters
        assertEquals(2, compilesAfterRewriting(root));
    }

    @Test
    void records() throws IOException {
        Path root = EXAMPLES.resolve("records");
        String canonical = "it's a record's canonical constructor's parameter";
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = candidates(root, "21", bodies);
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            assertReason(c, r, "records.ExplicitAccessor#src()#return", "it's a record's accessor");
            assertReason(c, r, "records.CanonicalCtor#<init>(records.Source)#param0", canonical);
            // flows to the implicit canonical constructor, and to the compact one's implicit parameter
            assertReason(c, r, "records.CompactCtor#wrap(records.Source)#return", canonical);
            assertReason(c, r, "records.NonCanonicalCtor#<init>(records.Source,records.Source)#param0", canonical);
            assertReason(c, r, "records.WithSink#of(records.Sink)#param0", canonical);
            assertReason(c, r, "records.Generic#of(records.Source,records.Sink)#param0", canonical);
            assertReason(c, r, "records.RecordClient#build(records.Source)#param0", canonical);
            assertReason(c, r, "records.RecordClient#localRecord(records.Source)#param0", canonical);
            // a record's other members, and a record type's own variance
            assertNull(whyNot(c, r, "records.NonCanonicalCtor#<init>(records.Source,records.Source)#param1"));
            assertNull(whyNot(c, r, "records.WithMethods#first(records.Source)#param0"));
            assertNull(whyNot(c, r, "records.WithMethods#of(records.Source)#param0"));
            assertNull(whyNot(c, r, "records.RecordClient#firstOf(records.Pair)#param0"));
            assertNull(whyNot(c, r, "records.RecordClient.Local#read(records.Source)#param0"));
        }
        assertEquals(5, compilesAfterRewriting(root));
    }

    @Test
    void switchExpressions() throws IOException {
        Path root = EXAMPLES.resolve("switch-expressions");
        String value = "its type determines the type of a switch expression's value";
        String target = "its type determines a switch expression's target type";
        String p = "switchexpressions.SwitchExpressions#";
        String src = "switchexpressions.Source";
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = candidates(root, "21", bodies);
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            assertReason(c, r, p + "receiver(@primitive.int," + src + "," + src + ")#param1", value);
            assertReason(c, r, p + "receiver(@primitive.int," + src + "," + src + ")#param2", value);
            assertReason(c, r, p + "toList(@primitive.int," + src + "," + src + ",java.util.List)#param3", target);
            assertReason(c, r, p + "toSink(@primitive.int," + src + ",switchexpressions.Sink)#param2", target);
            assertReason(c, r, p + "toReturn(@primitive.int," + src + "," + src + ")#return", target);
            assertReason(c, r, p + "lambdaInArm(@primitive.int," + src + ")#local:f@36", target);
            assertNull(whyNot(c, r, p + "plain(" + src + ")#param0"));
            assertNull(whyNot(c, r, p + "statement(@primitive.int," + src + ")#param1"));
        }
        assertEquals(2, compilesAfterRewriting(root));
    }

    /** Features that need no rule: what's near them is still generalized, and compiles. */
    @Test
    void noRuleNeeded() throws IOException {
        assertEquals(14, compilesAfterRewriting(EXAMPLES.resolve("no-rule-needed")));
    }

    /**
     * Java 22–25 syntax (unnamed variables and patterns, statements before
     * super(...), a compact source file) is analyzed without failing. The
     * running JDK's javac (21) can't compile it, so only the analysis is checked.
     * Skipped with a JDT that doesn't parse Java 25.
     */
    @Test
    void java25Syntax() throws IOException {
        // JDT parses Java 25 from 3.43 (Eclipse 2025-09); the oldest JDT wildj
        // accepts (-PjdtVersion=3.36.0) doesn't.
        assumeTrue(JavaCore.getAllVersions().contains("25"), "this JDT doesn't parse Java 25");
        for (boolean bodies : new boolean[] {false, true}) {
            List<Edit> edits = new JdtAnalyzer().rewrite(request(EXAMPLES.resolve("java25-syntax"), "25", bodies))
                    .edits();
            assertTrue(edits.size() >= 4, edits.toString());
        }
    }

    private static JdtAnalyzer.Candidates candidates(Path root, String source, boolean bodies) throws IOException {
        JdtAnalyzer.Candidates c = new JdtAnalyzer().candidates(request(root, source, bodies), call -> false);
        assertTrue(c.problems().isEmpty(), c.problems().toString());
        return c;
    }

    /**
     * Rewrites the example in both modes, checks that the original and the
     * rewritten copies compile with no errors at Java 21, and returns the
     * number of edits from signatures (--bodies may add some).
     */
    private int compilesAfterRewriting(Path root) throws IOException {
        List<Path> files = files(root);
        assertEquals(List.of(), javacErrors(files, tmp.resolve("original-classes")));
        int signatureEdits = -1;
        for (boolean bodies : new boolean[] {false, true}) {
            List<Edit> edits = new JdtAnalyzer().rewrite(request(root, "21", bodies)).edits();
            if (signatureEdits < 0) {
                signatureEdits = edits.size();
            }
            Path out = tmp.resolve(root.getFileName() + (bodies ? "-bodies" : "-signatures"));
            assertEquals(List.of(), javacErrors(write(root, files, edits, out), out.resolve("classes")));
        }
        return signatureEdits;
    }

    /** Applies the edits to copies of the inputs under out. */
    private static List<Path> write(Path root, List<Path> files, List<Edit> edits, Path out) throws IOException {
        Map<Path, List<Edit>> byFile = new TreeMap<>();
        for (Edit e : edits) {
            byFile.computeIfAbsent(e.file(), f -> new ArrayList<>()).add(e);
        }
        List<Path> copies = new ArrayList<>();
        for (Path file : files) {
            StringBuilder s = new StringBuilder(Files.readString(file, StandardCharsets.UTF_8));
            List<Edit> mine = new ArrayList<>(byFile.getOrDefault(file, List.of()));
            mine.sort(Comparator.comparingInt(Edit::offset).reversed());
            for (Edit e : mine) {
                s.replace(e.offset(), e.offset() + e.length(), e.replacement());
            }
            Path copy = out.resolve(root.relativize(file).toString());
            Files.createDirectories(copy.getParent());
            Files.writeString(copy, s, StandardCharsets.UTF_8);
            copies.add(copy);
        }
        return copies;
    }

    /** javac's errors, compiling at Java 21 with the running JDK's javac. */
    private static List<String> javacErrors(List<Path> sources, Path classes) throws IOException {
        Files.createDirectories(classes);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fm = javac.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            javac.getTask(null, fm, diagnostics, List.of("--release", "21", "-d", classes.toString()), null,
                    fm.getJavaFileObjectsFromPaths(sources)).call();
        }
        return diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                .map(d -> d.getSource().getName() + ":" + d.getLineNumber() + ": " + d.getMessage(null)).toList();
    }
}
