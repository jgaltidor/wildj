package io.github.jgaltidor.wildj.rewrite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * A parameterized type with a type annotation anywhere in it isn't rewritten:
 * the replacement would be printed without the annotation
 * ({@code Iterator<@Nullable String>} became {@code Iterator<? extends String>}), which
 * changes the type nullness checkers see (docs/newer-libraries.md, "Also
 * found"). The same type without annotations still is.
 */
class TypeAnnotationsTest {

    private static final String SOURCE = """
            package ta;

            import java.lang.annotation.ElementType;
            import java.lang.annotation.Target;
            import java.util.Iterator;

            @Target(ElementType.TYPE_USE)
            @interface Nullable {}

            class Uses {
                Object annotatedArgument(Iterator<@Nullable String> it) { return it.next(); }
                Object annotatedNested(Iterator<Iterator<@Nullable String>> it) { return it.next().next(); }
                Object qualifiedAnnotated(java.util.@Nullable Iterator<String> it) { return it.next(); }
                Object plain(Iterator<String> it) { return it.next(); }
            }
            """;

    @TempDir
    Path tmp;

    @Test
    void annotatedTypesAreKept() throws IOException {
        Path file = Files.createDirectories(tmp.resolve("ta")).resolve("Uses.java");
        Files.writeString(file, SOURCE);
        for (boolean bodies : new boolean[] {false, true}) {
            Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(new AnalysisRequest(List.of(file), List.of(),
                    null, "8", AnalysisOptions.DEFAULT.withBodies(bodies)));
            assertTrue(result.problems().isEmpty(), result.problems().toString());
            assertEquals(List.of("Iterator<String> -> Iterator<? extends String>"),
                    result.edits().stream().map(e -> e.oldType() + " -> " + e.replacement()).toList(),
                    "bodies " + bodies);
        }
    }
}
