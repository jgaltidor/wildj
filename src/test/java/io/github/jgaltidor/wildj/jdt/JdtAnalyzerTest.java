package io.github.jgaltidor.wildj.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.api.Variance;

class JdtAnalyzerTest {

    private static final Path LISTS = Path.of("src/test/resources/inputs/demo/Lists.java");

    private static AnalysisRequest request(Path jdk, String sourceLevel) {
        return new AnalysisRequest(List.of(LISTS), List.of(), jdk, sourceLevel, AnalysisOptions.DEFAULT);
    }

    @Test
    void candidateKeysTryTheLongestPackageFirst() {
        assertEquals(List.of("Ljava/util/Map/Entry;", "Ljava/util/Map$Entry;", "Ljava/util$Map$Entry;",
                "Ljava$util$Map$Entry;"), JdtAnalyzer.candidateKeys("java.util.Map.Entry"));
    }

    @Test
    void jdtVersions() {
        assertEquals("1.7", JdtAnalyzer.jdtVersion("7"));
        assertEquals("1.8", JdtAnalyzer.jdtVersion("1.8"));
        assertEquals("11", JdtAnalyzer.jdtVersion("11"));
    }

    @Test
    void rewriteFindsNoEditsYet() {
        Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(request(null, "11"));
        assertTrue(result.edits().isEmpty());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
    }

    /** VarJ's reference results use JDK 7's rt.jar; JDT reads it at source level 1.7. */
    @Test
    void jdk7ClassLibrary() {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        Analyzer.VarianceResult result = new JdtAnalyzer().variances(request(Path.of(rt), "1.7"),
                List.of("java.util.Iterator", "java.util.Map.Entry"));
        assertEquals("java.util.Iterator<E>", result.types().get("java.util.Iterator").type());
        assertEquals("java.util.Map.Entry<K, V>", result.types().get("java.util.Map.Entry").type());
        assertEquals(Variance.COVARIANT, result.types().get("java.util.Iterator").parameters().get(0).variance());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
    }

    private static final Path UNRESOLVED = Path.of("src/test/resources/unresolved/u/U.java");

    /**
     * A generic type JDT can't resolve (not on the classpath) has a recovered
     * binding with no type parameters: the analysis reports the compile error
     * and goes on, in both modes, instead of failing on the missing
     * parameters (it threw ArrayIndexOutOfBoundsException before). The
     * declaration with the missing type isn't a rewrite candidate; the others
     * still are.
     */
    @Test
    void aMissingGenericTypeIsReportedNotFatal() {
        for (boolean bodies : new boolean[] {false, true}) {
            Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(new AnalysisRequest(List.of(UNRESOLVED),
                    List.of(), null, "8", AnalysisOptions.DEFAULT.withBodies(bodies)));
            assertEquals(1, result.problems().size(), result.problems().toString());
            assertEquals(List.of("Iterator<String> -> Iterator<? extends String>"),
                    result.edits().stream().map(e -> e.oldType() + " -> " + e.replacement()).toList());
        }
    }

    /** With no class library at all (an empty jar), the analysis reports the errors and goes on. */
    @Test
    void noClassLibraryIsReportedNotFatal(@TempDir Path tmp) throws IOException {
        Path empty = tmp.resolve("empty.jar");
        new java.util.jar.JarOutputStream(Files.newOutputStream(empty)).close(); // no entries
        for (boolean bodies : new boolean[] {false, true}) {
            Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(new AnalysisRequest(List.of(UNRESOLVED),
                    List.of(), empty, "8", AnalysisOptions.DEFAULT.withBodies(bodies)));
            assertTrue(result.problems().size() > 1, result.problems().toString());
            List<Edit> edits = result.edits();
            assertTrue(edits.isEmpty(), edits.toString());
        }
    }
}
