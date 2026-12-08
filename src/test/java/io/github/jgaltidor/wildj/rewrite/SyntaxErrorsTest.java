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
 * No declaration in a file with syntax errors is generalized, nor one that
 * reaches it (VarJ's unsafe rewrite 16): JDT's parser recovers with a tree
 * that isn't the source. Another file's declarations still are.
 */
class SyntaxErrorsTest {

    @TempDir
    Path tmp;

    @Test
    void filesWithSyntaxErrorsKeepTheirTypes() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("se"));
        Path broken = Files.writeString(dir.resolve("Broken.java"), """
                package se;

                import java.util.Iterator;

                class Broken {
                    static Object plain(Iterator<String> it) { return it.next() }
                }
                """);
        Path clean = Files.writeString(dir.resolve("Clean.java"), """
                package se;

                import java.util.Iterator;

                class Clean {
                    static Object alone(Iterator<String> it) { return it.next(); }
                    static Object passes(Iterator<String> it) { return Broken.plain(it); }
                }
                """);
        for (boolean bodies : new boolean[] {false, true}) {
            Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(new AnalysisRequest(List.of(broken, clean),
                    List.of(), null, "8", AnalysisOptions.DEFAULT.withBodies(bodies)));
            assertTrue(result.problems().stream().anyMatch(p -> p.toString().contains("Broken.java")),
                    result.problems().toString());
            String text = Files.readString(clean);
            assertEquals(List.of("Clean.java:6"), result.edits().stream()
                    .map(e -> e.file().getFileName() + ":" + line(text, e.offset())).toList(), "bodies " + bodies);
        }
    }

    private static long line(String text, int offset) {
        return text.substring(0, offset).chars().filter(c -> c == '\n').count() + 1;
    }
}
