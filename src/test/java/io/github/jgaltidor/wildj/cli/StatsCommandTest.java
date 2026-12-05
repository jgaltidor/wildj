package io.github.jgaltidor.wildj.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Phase 6a: {@code wildj stats} writes what VarJ's {@code InferStats} writes
 * on small inputs, from signatures and with {@code --bodies}: the same JSON
 * totals (but the running time) and the same per-item lines. The oracles in
 * src/test/resources/oracle/varj-stats/ come from {@code scripts/varj-stats.sh}
 * (JDK 7's rt.jar). The paper's libraries are checked by StatsOracleTest.
 */
class StatsCommandTest {

    private static final Path ORACLE = Path.of("src/test/resources/oracle/varj-stats");

    @TempDir
    Path tmp;

    @ParameterizedTest
    @CsvSource({
        "unittests, varj/src/test/resources/unittests, sig",
        "unittests, varj/src/test/resources/unittests, bodies",
        "spike, src/test/resources/inputs/spike, sig",
        "spike, src/test/resources/inputs/spike, bodies",
        "bodies, src/test/resources/inputs/bodies, sig",
        "bodies, src/test/resources/inputs/bodies, bodies"})
    void matchesVarj(String name, String source, String mode) throws IOException {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        Path json = tmp.resolve("stats.json");
        Path details = tmp.resolve("details.txt");
        List<String> args = new ArrayList<>(List.of("stats", "--source", "7", "--jdk", rt, "--json", json.toString(),
                "--details", details.toString()));
        if (mode.equals("bodies")) {
            args.add("--bodies");
        }
        args.add(source);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int status = Main.run(args.toArray(String[]::new), new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(0, status, err.toString(StandardCharsets.UTF_8));
        String stem = name + "-" + mode;
        assertEquals(Files.readString(ORACLE.resolve(stem + ".details.txt")).strip(),
                Files.readString(details).strip());
        assertEquals(withoutRunningTime(Files.readString(ORACLE.resolve(stem + ".json"))),
                withoutRunningTime(Files.readString(json)));
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("totalPDecls"), out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void needsSources() {
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int status = Main.run(new String[] {"stats"}, new PrintStream(new ByteArrayOutputStream()),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(2, status);
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("no source files"), err.toString());
    }

    private static String withoutRunningTime(String json) {
        return json.strip().replaceAll(",\"runningTime\":\\d+", "");
    }
}
