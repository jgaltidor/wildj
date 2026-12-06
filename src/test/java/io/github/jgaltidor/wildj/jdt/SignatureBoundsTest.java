package io.github.jgaltidor.wildj.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.variance.Bound;

/**
 * Phase 2's spike: the signature-only bounds wildj computes from JDT bindings
 * are VarJ's, line for line. The oracles in src/test/resources/oracle/
 * varj-bounds/ come from VarJ v1.0.0's log (scripts/varj-bounds.py, with JDK
 * 7's rt.jar).
 */
class SignatureBoundsTest {

    private static final Path ORACLE = Path.of("src/test/resources/oracle/varj-bounds");

    /** wildj's bounds as VarJ's log lines, sorted. */
    private static List<String> bounds(List<Path> sources, Path jdk, List<String> types) {
        AnalysisRequest request = new AnalysisRequest(sources, List.of(), jdk, jdk == null ? "11" : "1.7",
                AnalysisOptions.DEFAULT);
        return new JdtAnalyzer().signatureBounds(request, types).stream().map(Bound::varjLogLine).sorted().toList();
    }

    private static List<String> oracle(String name) throws IOException {
        return Files.readAllLines(ORACLE.resolve(name));
    }

    /** The spike's target: VarJ's unittests/Lists.java (Java 5 code, no wildcards). */
    @Test
    void varjUnitTestLists() throws IOException {
        assertEquals(oracle("lists.txt"), bounds(List.of(Path.of("varj/src/test/resources/unittests/Lists.java")),
                null, List.of("test.RList", "test.WList", "test.IList", "test.SpecialIList")));
    }

    /**
     * Wildcards of all three kinds, arrays, nesting, type parameter bounds,
     * generic methods, final and private fields, inner and nested classes.
     */
    @Test
    void wildcardsAndOtherSignatureShapes() throws IOException {
        assertEquals(oracle("shapes.txt"),
                bounds(List.of(Path.of("src/test/resources/inputs/spike/spike/Shapes.java")), null,
                        List.of("spike.Source", "spike.Bounded", "spike.Sub", "spike.Sub.Inner", "spike.Sub.Nested",
                                "spike.Sink")));
    }

    /** Binary types from a jar: JDK 7's collection interfaces. */
    @Test
    void jdk7Collections() throws IOException {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        assertEquals(oracle("jdk7-collections.txt"), bounds(List.of(), Path.of(rt),
                List.of("java.lang.Iterable", "java.util.Iterator", "java.util.Collection", "java.util.List",
                        "java.util.Map", "java.util.Map.Entry", "java.util.Comparator", "java.lang.Comparable")));
    }

    @Test
    void privateFieldUsedThroughAnotherInstanceCounts() {
        List<String> bounds = bounds(List.of(Path.of("src/test/resources/inputs/spike/spike/Shapes.java")), null,
                List.of("spike.Bounded"));
        assertTrue(bounds.contains("varBounds(spike.Bounded.shared): +"), bounds.toString());
        assertTrue(bounds.stream().noneMatch(b -> b.startsWith("varBounds(spike.Bounded.cached)")),
                bounds.toString());
    }
}
