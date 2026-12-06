package io.github.jgaltidor.wildj.rewrite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * Phases 4a and 5a: wildj's declarations and generalized types on the paper's
 * libraries match VarJ's reference runs ({@code sig.details.txt} in
 * varj/experiments/baseline-extendj/, signature-only, and
 * {@code bodies.details.txt}, with {@code --bodies}; JDK 7's rt.jar):
 * <ul>
 * <li>the variance of every type parameter declared in the library;</li>
 * <li>the declarations with parameterized types (VarJ's IDs) and their
 * declared types;</li>
 * <li>the new type of every declaration VarJ marks rewritable. (Which
 * declarations are rewritable needs the influence analysis, Phase 4b and
 * 4c.)</li>
 * </ul>
 * Sources and classpaths are the harness's (varj/experiments/libraries.json).
 * wildj's lines are written to build/candidates/ (build/candidates-bodies/)
 * for diffing.
 */
@Tag("libraries") // slow: ./gradlew libraryTest
public class CandidatesOracleTest {

    private static final Path LIBS = Path.of("varj/analyzed_libs");
    private static final Path BASELINE = Path.of("varj/experiments/baseline-extendj");
    private static final List<Path> SHARED_CLASSPATH = List.of(LIBS.resolve("trove-2.1.0/lib/junit.jar"),
            LIBS.resolve("jscience-4.3/lib/javolution.jar"), LIBS.resolve("jscience-4.3/lib/geoapi.jar"),
            LIBS.resolve("guava-libraries-read-only/lib/jsr305.jar"));
    private static final Map<String, String> SOURCES = Map.of(
            "JScience", "jscience-4.3/src",
            "Apache", "collections-generic-4.01/src/java",
            "Guava", "guava-libraries-read-only/src",
            "Trove", "trove-2.1.0/src",
            "JPaul", "jpaul-2.5.1/src");

    @ParameterizedTest
    @ValueSource(strings = {"JScience", "Apache", "Guava", "Trove", "JPaul"})
    void matchesVarjReference(String library) throws IOException {
        check(library, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"JScience", "Apache", "Guava", "Trove", "JPaul"})
    void matchesVarjReferenceWithBodies(String library) throws IOException {
        check(library, true);
    }

    private static void check(String library, boolean bodies) throws IOException {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        List<Path> files;
        try (Stream<Path> walk = Files.walk(LIBS.resolve(SOURCES.get(library)))) {
            files = walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
        List<Path> classpath = library.equals("Apache") ? List.of() : SHARED_CLASSPATH;
        AnalysisRequest request = new AnalysisRequest(files, classpath, Path.of(rt), "1.7",
                AnalysisOptions.DEFAULT.withBodies(bodies));
        JdtAnalyzer.Candidates candidates = new JdtAnalyzer().candidates(request);

        List<String> variances = new ArrayList<>();
        candidates.typeParameters().forEach(v -> variances.add("variance\t" + v.type() + "#" + v.parameter() + "\t"
                + candidates.variances().get(v).symbol()));
        List<String> decls = new ArrayList<>();
        Map<String, Integer> newTypes = new HashMap<>();
        for (Declaration d : candidates.declarations()) {
            String newType = d.type().newText(candidates::variance);
            decls.add("decl\t" + d.id() + "\t" + d.type().oldText());
            newTypes.merge(d.id() + "\t" + d.type().oldText() + "\t" + newType, 1, Integer::sum);
        }
        List<String> oracle = applyExplainedDifferences(library, bodies,
                Files.readAllLines(BASELINE.resolve(library).resolve(bodies ? "bodies.details.txt" : "sig.details.txt")));
        List<String> oracleVariances = oracle.stream().filter(l -> l.startsWith("variance\t")).sorted().toList();
        List<String> oracleDecls = new ArrayList<>();
        List<String> oracleNewTypes = new ArrayList<>();
        for (String line : oracle) {
            String[] f = line.split("\t");
            if (f[0].equals("decl")) {
                oracleDecls.add("decl\t" + f[1] + "\t" + f[3]);
                if (f[2].equals("rewritable")) {
                    oracleNewTypes.add(f[1] + "\t" + f[3] + "\t" + f[4]);
                }
            }
        }
        sortAll(variances, decls, oracleDecls, oracleNewTypes);
        Path out = Path.of(bodies ? "build/candidates-bodies" : "build/candidates", library);
        Files.createDirectories(out);
        Files.write(out.resolve("variances.txt"), variances);
        Files.write(out.resolve("varj-variances.txt"), oracleVariances);
        Files.write(out.resolve("decls.txt"), decls);
        Files.write(out.resolve("varj-decls.txt"), oracleDecls);

        assertEquals(oracleVariances, variances, "variances; diff " + out + "/*variances.txt");
        assertEquals(oracleDecls, decls, "declarations; diff " + out + "/*decls.txt");
        List<String> missing = new ArrayList<>();
        for (String expected : oracleNewTypes) {
            if (newTypes.merge(expected, -1, Integer::sum) < 0) {
                missing.add(expected);
            }
        }
        Files.write(out.resolve("new-types-not-matched.txt"), missing);
        assertTrue(missing.isEmpty(), missing.size() + " of " + oracleNewTypes.size()
                + " rewritable declarations got another new type; see " + out
                + "/new-types-not-matched.txt");
    }

    /** VarJ's signature-only lines with the explained differences (oracle/candidates-differences.tsv) applied. */
    static List<String> applyExplainedDifferences(String library, List<String> oracle) throws IOException {
        return applyExplainedDifferences(library, false, oracle);
    }

    /**
     * VarJ's lines with the explained differences (oracle/candidates-differences.tsv)
     * applied: those for the library, and with {@code bodies} those for
     * {@code library:bodies}.
     */
    public static List<String> applyExplainedDifferences(String library, boolean bodies, List<String> oracle)
            throws IOException {
        List<String> lines = new ArrayList<>(oracle);
        for (String d : Files.readAllLines(Path.of("src/test/resources/oracle/candidates-differences.tsv"))) {
            String[] f = d.split("\t");
            if (d.startsWith("#") || d.isBlank()
                    || !(f[0].equals(library) || bodies && f[0].equals(library + ":bodies"))) {
                continue;
            }
            f[1] = f[1].replace("\\t", "\t");
            f[2] = f[2].replace("\\t", "\t");
            boolean applied = false;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).contains(f[1])) {
                    lines.set(i, lines.get(i).replace(f[1], f[2]));
                    applied = true;
                }
            }
            assertTrue(applied, "explained difference no longer applies: " + d);
        }
        return lines;
    }

    @SafeVarargs
    private static void sortAll(List<String>... lists) {
        for (List<String> list : lists) {
            java.util.Collections.sort(list);
        }
    }
}
