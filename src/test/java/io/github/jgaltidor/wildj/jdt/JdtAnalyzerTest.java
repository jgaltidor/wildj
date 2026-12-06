package io.github.jgaltidor.wildj.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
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
}
