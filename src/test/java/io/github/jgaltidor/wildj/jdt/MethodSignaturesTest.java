package io.github.jgaltidor.wildj.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class MethodSignaturesTest {

    private static final Path INPUTS = Path.of("src/test/resources/inputs/demo");

    private static final List<String> LISTS = List.of(
            "demo.Lists: Lists()",
            "demo.Lists: public static <T> void addAll(java.util.Iterator<? extends T>, java.util.Collection<? super T>)",
            "demo.Lists: public <E extends java.lang.Comparable<E>> E max(java.util.List<E>)",
            "demo.Lists: int size(java.util.Map<java.lang.String,java.util.List<java.lang.Integer>>)");

    @Test
    void genericSignaturesWithWildcards() {
        MethodSignatures.Result result =
                new MethodSignatures("11", List.of(), true).analyze(List.of(INPUTS.resolve("Lists.java")));
        assertEquals(List.of(), result.errors());
        assertEquals(LISTS, result.signatures());
    }

    @Test
    void recordsParseAtJava21() {
        MethodSignatures.Result result =
                new MethodSignatures("21", List.of(), true).analyze(List.of(INPUTS.resolve("Pair.java")));
        assertEquals(List.of(), result.errors());
        assertEquals(List.of("demo.Pair: public <C> demo.Pair<C,B> mapFirst("
                + "java.util.function.Function<? super A,? extends C>)"), result.signatures());
    }

    @Test
    void recordsAreSyntaxErrorsAtJava11() {
        MethodSignatures.Result result =
                new MethodSignatures("11", List.of(), true).analyze(List.of(INPUTS.resolve("Pair.java")));
        assertFalse(result.errors().isEmpty());
    }

    /** VarJ's reference results use JDK 7's class library; JDT reads it as a jar up to source level 8. */
    @Test
    void jdk7ClassLibrary() {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null && Files.isRegularFile(Path.of(rt)), "JDK7_RT isn't set (the devcontainer sets it)");
        MethodSignatures.Result result =
                new MethodSignatures("1.7", List.of(rt), false).analyze(List.of(INPUTS.resolve("Lists.java")));
        assertEquals(List.of(), result.errors());
        assertEquals(LISTS, result.signatures());
    }
}
