package io.github.jgaltidor.wildj.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Phase 6b: {@code wildj rewrite --log} writes VarJ's rewrite log
 * ({@code RewriteAllSources -m}) on small inputs, from signatures and with
 * {@code --bodies}: the same lines (positions, old and new types, and the line
 * after each file). The oracles in src/test/resources/oracle/varj-logs/ come
 * from {@code scripts/varj-logs.sh} (JDK 7's rt.jar), sorted and without
 * duplicates; the paper's libraries are compared by scripts/experiments.py.
 */
class RewriteLogTest {

    private static final Path ORACLE = Path.of("src/test/resources/oracle/varj-logs");

    @TempDir
    Path tmp;

    @ParameterizedTest
    @CsvSource({
        "unittests, varj/src/test/resources/unittests, sig",
        "unittests, varj/src/test/resources/unittests, bodies",
        "spike, src/test/resources/inputs/spike, sig",
        "spike, src/test/resources/inputs/spike, bodies",
        "bodies, src/test/resources/inputs/bodies, sig",
        "bodies, src/test/resources/inputs/bodies, bodies",
        "privatethis, src/test/resources/inputs/privatethis, sig",
        "privatethis, src/test/resources/inputs/privatethis, bodies",
        "arraystore, varj/src/test/resources/knownissues/arraystore, sig",
        "arraystore, varj/src/test/resources/knownissues/arraystore, bodies",
        "nestedinference, varj/src/test/resources/knownissues/nestedinference, sig",
        "nestedinference, varj/src/test/resources/knownissues/nestedinference, bodies"})
    void matchesVarj(String name, String source, String mode) throws IOException {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        Path log = tmp.resolve("log.txt");
        List<String> args = new ArrayList<>(List.of("rewrite", "--source", "7", "--jdk", rt, "-n",
                "--log", log.toString()));
        if (mode.equals("bodies")) {
            args.add("--bodies");
        }
        args.add(source);
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int status = Main.run(args.toArray(String[]::new), new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(0, status, err.toString(StandardCharsets.UTF_8));
        List<String> lines = Files.readAllLines(log);
        assertEquals(new TreeSet<>(lines).size(), lines.size(), "duplicate lines");
        assertEquals(String.join("\n", Files.readAllLines(ORACLE.resolve(name + "-" + mode + ".txt"))),
                String.join("\n", new TreeSet<>(lines)));
    }
}
