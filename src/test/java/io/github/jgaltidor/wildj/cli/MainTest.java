package io.github.jgaltidor.wildj.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class MainTest {

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int run(String... args) {
        return Main.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    private String out() {
        return out.toString(StandardCharsets.UTF_8);
    }

    private String err() {
        return err.toString(StandardCharsets.UTF_8);
    }

    @Test
    void signaturesOfADirectory() {
        assertEquals(0, run("signatures", "--source", "21", "src/test/resources/inputs/demo"));
        assertTrue(out().contains("demo.Lists: public static <T> void addAll(java.util.Iterator<? extends T>, "
                + "java.util.Collection<? super T>)"), out());
        assertTrue(out().contains("demo.Pair: public <C> demo.Pair<C,B> mapFirst("), out());
        assertEquals("", err());
    }

    @Test
    void syntaxErrorsAreReported() {
        assertEquals(1, run("signatures", "src/test/resources/inputs/demo/Pair.java"));
        assertTrue(err().contains("error: ") && err().contains("Pair.java:6"), err());
    }

    @Test
    void help() {
        assertEquals(0, run("--help"));
        assertTrue(out().contains("signatures"), out());
    }

    @Test
    void noCommandPrintsUsage() {
        assertEquals(2, run());
        assertTrue(err().contains("Usage: wildj"), err());
    }

    @Test
    void missingInput() {
        assertEquals(2, run("signatures", "no/such/File.java"));
        assertTrue(err().contains("no such file or directory: no/such/File.java"), err());
    }

    @Test
    void missingBootclasspath() {
        assertEquals(2, run("signatures", "--bootclasspath", "/no/such/rt.jar", "src/test/resources/inputs/demo"));
        assertTrue(err().contains("--bootclasspath: no such file or directory"), err());
    }
}
