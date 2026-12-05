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

import org.junit.jupiter.api.Test;

/**
 * {@code wildj variance} prints exactly what {@code varj variance} (VarJ
 * v1.0.0) prints, from signatures, or with {@code --bodies}. The oracles in src/test/resources/oracle/
 * varj-variances/ come from scripts/varj-variances.sh, with JDK 7's rt.jar.
 */
class VarianceOracleTest {

    private static final Path ORACLE = Path.of("src/test/resources/oracle/varj-variances");

    private static String wildjVariance(String jdk, String source, List<String> extra) {
        List<String> args = new ArrayList<>(List.of("variance", "--source", source));
        if (jdk != null) {
            args.addAll(List.of("--jdk", jdk));
        }
        args.addAll(extra);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int status = Main.run(args.toArray(String[]::new), new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertEquals(0, status, err.toString(StandardCharsets.UTF_8));
        return out.toString(StandardCharsets.UTF_8).replace(System.lineSeparator(), "\n");
    }

    private static List<String> types(String name) throws IOException {
        return Files.readAllLines(ORACLE.resolve(name + "-types.txt"));
    }

    private static String oracle(String name) throws IOException {
        return Files.readString(ORACLE.resolve(name + ".txt"));
    }

    private static List<String> with(List<String> types, String source) {
        List<String> args = new ArrayList<>(types);
        args.add(source);
        return args;
    }

    /** VarJ's unittests/Lists.java: RList +, WList -, IList and SpecialIList o. */
    @Test
    void varjUnitTestLists() throws IOException {
        assertEquals(oracle("lists"), wildjVariance(null, "11",
                with(types("lists"), "varj/src/test/resources/unittests/Lists.java")));
    }

    @Test
    void signatureShapes() throws IOException {
        assertEquals(oracle("shapes"), wildjVariance(null, "11",
                with(types("shapes"), "src/test/resources/inputs/spike/spike/Shapes.java")));
    }

    /** Method bodies that use their parameters in each way the body analysis looks at (Phase 5). */
    @Test
    void methodBodies() throws IOException {
        List<String> args = with(types("bodies"), "src/test/resources/inputs/bodies/bodies/Uses.java");
        args.add("--bodies");
        assertEquals(oracle("bodies"), wildjVariance(null, "11", args));
    }

    /** Every class in JDK 7's java.* packages (2,434 classes, 221 generic). */
    @Test
    void everyJdk7JavaClass() throws IOException {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        assertEquals(oracle("jdk7-java"), wildjVariance(rt, "7", types("jdk7-java")));
    }
}
