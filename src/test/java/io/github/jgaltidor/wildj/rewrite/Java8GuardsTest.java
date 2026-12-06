package io.github.jgaltidor.wildj.rewrite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.DeclarationFilter;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * The guards for Java 8–11 features (docs/java8-guards.md), on the inputs in
 * inputs/java8/: each guarded declaration isn't rewritten, for the rule's
 * reason, and the rewritten sources compile with javac at Java 11, as the
 * originals do. Without the guards, four of the rewrites don't compile
 * (Lambdas' result, blockResult and replace, MethodRefs' supplier).
 */
class Java8GuardsTest {

    private static final Path ROOT = Path.of("src/test/resources/inputs/java8");

    private static List<Path> files;

    @TempDir
    Path tmp;

    @BeforeAll
    static void listFiles() throws IOException {
        try (Stream<Path> walk = Files.walk(ROOT)) {
            files = walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    private static AnalysisRequest request(boolean bodies) {
        return new AnalysisRequest(files, List.of(), null, "11", AnalysisOptions.DEFAULT.withBodies(bodies));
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
    void guardedDeclarationsKeepTheirTypes() {
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = new JdtAnalyzer().candidates(request(bodies), call -> false);
            assertTrue(c.problems().isEmpty(), c.problems().toString());
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            // Rule L
            assertReason(c, r, "j8.Lambdas#result(j8.Box)#param0", "a lambda's result");
            assertReason(c, r, "j8.Lambdas#blockResult(j8.Box)#param0", "a lambda's result");
            assertReason(c, r, "j8.Lambdas#replace(j8.Box,java.util.List)#param0", "a lambda's");
            assertReason(c, r, "j8.Lambdas#target()#local:size@31", "a lambda's target type");
            assertNull(whyNot(c, r, "j8.Lambdas#plain(j8.Box)#param0"));
            // Rule M
            assertReason(c, r, "j8.MethodRefs#boxed()#return", "a method reference refers to its method");
            assertReason(c, r, "j8.MethodRefs#size(j8.Box)#param0", "a method reference refers to its method");
            assertReason(c, r, "j8.MethodRefs#getter(j8.Box)#param0", "the method a method reference refers to");
            assertReason(c, r, "j8.MethodRefs#getter(j8.Box)#return", "a method reference's target type");
            // Rule V
            assertReason(c, r, "j8.Vars#field", "a var local's inferred type");
            assertReason(c, r, "j8.Vars#local(j8.Box)#param0", "a var local's inferred type");
            assertTrue(c.declarations().stream().noneMatch(d -> d.id().contains("#local:b@")
                    || d.id().contains("#local:q@")), "a var local's type isn't written: nothing to rewrite");
        }
    }

    @Test
    void rewrittenSourcesCompileAtJava11() throws IOException {
        for (boolean bodies : new boolean[] {false, true}) {
            List<Edit> edits = new JdtAnalyzer().rewrite(request(bodies)).edits();
            assertEquals(List.of("j8/Lambdas.java"), edits.stream().map(e -> ROOT.relativize(e.file()).toString())
                    .distinct().toList(), "only Lambdas' result return and plain's parameter change");
            Path out = tmp.resolve(bodies ? "bodies" : "signatures");
            List<Path> rewritten = write(edits, out);
            assertEquals(List.of(), javacErrors(files, tmp.resolve("original-classes")));
            assertEquals(List.of(), javacErrors(rewritten, out.resolve("classes")));
        }
    }

    /** Applies the edits to copies of the inputs under out. */
    private static List<Path> write(List<Edit> edits, Path out) throws IOException {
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
            Path copy = out.resolve(ROOT.relativize(file).toString());
            Files.createDirectories(copy.getParent());
            Files.writeString(copy, s, StandardCharsets.UTF_8);
            copies.add(copy);
        }
        return copies;
    }

    /** javac's errors, compiling at Java 11 with the running JDK's javac. */
    private static List<String> javacErrors(List<Path> sources, Path classes) throws IOException {
        Files.createDirectories(classes);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fm = javac.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            javac.getTask(null, fm, diagnostics, List.of("--release", "11", "-d", classes.toString()), null,
                    fm.getJavaFileObjectsFromPaths(sources)).call();
        }
        return diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                .map(d -> d.getSource().getName() + ":" + d.getLineNumber() + ": " + d.getMessage(null)).toList();
    }
}
