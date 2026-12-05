package io.github.jgaltidor.wildj.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.jgaltidor.wildj.Libraries;
import io.github.jgaltidor.wildj.api.Stats;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;
import io.github.jgaltidor.wildj.rewrite.CandidatesOracleTest;

/**
 * Phase 6a: wildj's stats on the paper's libraries match VarJ's reference
 * runs (varj/experiments/baseline-extendj/; JDK 7's rt.jar):
 * <ul>
 * <li>the per-item lines, {@code sig.details.txt} and {@code bodies.details.txt}
 * ({@code InferStats --details}), with the explained differences of
 * oracle/candidates-differences.tsv and oracle/rewrite-differences.tsv
 * applied;</li>
 * <li>every total of {@code sig.json} and {@code bodies.json}
 * ({@code InferStats --json}) but the running time, with the explained
 * differences of oracle/stats-differences.tsv.</li>
 * </ul>
 * As in RewriteOracleTest, the calls ExtendJ can't resolve are treated as
 * unresolved. wildj's outputs are written to build/stats/ for diffing.
 */
@Tag("libraries") // slow: ./gradlew libraryTest
class StatsOracleTest {

    private static final Path DIFFERENCES = Path.of("src/test/resources/oracle/stats-differences.tsv");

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
        String mode = bodies ? "bodies" : "sig";
        JdtAnalyzer.Candidates c = new JdtAnalyzer().candidates(Libraries.request(library, rt, bodies),
                Libraries.extendjUnresolved(library));
        Stats stats = c.stats(0);
        Path out = Path.of("build/stats", library);
        Files.createDirectories(out);
        Files.write(out.resolve(mode + ".details.txt"), stats.details());
        Files.writeString(out.resolve(mode + ".json"), stats.toJson() + "\n");
        List<String> variant = new ArrayList<>();
        for (io.github.jgaltidor.wildj.rewrite.Declaration d : c.declarations()) {
            TypeShape shape = c.statsFacts().decl(d.node()).shape();
            variant.add(d.id() + "\t" + d.type().oldText() + "\t" + shape.getClass().getSimpleName() + "\t"
                    + shape.isVariantType(c::variance));
        }
        java.util.Collections.sort(variant);
        Files.write(out.resolve(mode + ".vdecls.txt"), variant);

        Path base = Libraries.BASELINE.resolve(library);
        List<String> oracle = CandidatesOracleTest.applyExplainedDifferences(library, bodies,
                Files.readAllLines(base.resolve(mode + ".details.txt")));
        oracle = applyRewriteDifferences(library, bodies, oracle);
        oracle = new ArrayList<>(oracle);
        java.util.Collections.sort(oracle);
        Files.write(out.resolve("varj-" + mode + ".details.txt"), oracle);
        assertEquals(oracle, stats.details(), "details; diff " + out + "/{varj-," + "}" + mode + ".details.txt");

        String json = Files.readString(base.resolve(mode + ".json"));
        List<String> mismatches = new ArrayList<>();
        for (String category : List.of("clsStats", "intStats")) {
            Stats.Counts counts = category.equals("clsStats") ? stats.classes() : stats.interfaces();
            for (Stats.Metric m : Stats.Metric.values()) {
                long expected = explained(library, mode, category, m, value(json, category, m));
                if (counts.get(m) != expected) {
                    mismatches.add(category + "." + m + ": VarJ " + expected + ", wildj " + counts.get(m));
                }
            }
        }
        assertTrue(mismatches.isEmpty(), "totals differ from " + base.resolve(mode + ".json") + ":\n"
                + String.join("\n", mismatches));
    }

    /** A metric's value in a category of VarJ's JSON. */
    private static long value(String json, String category, Stats.Metric m) {
        int start = json.indexOf("\"" + category + "\"");
        Matcher matcher = Pattern.compile("\"" + m.name() + "\":(\\d+)").matcher(json);
        assertTrue(start >= 0 && matcher.find(start), m + " not in " + category);
        return Long.parseLong(matcher.group(1));
    }

    /** VarJ's value with an explained difference applied, if there is one. */
    private static long explained(String library, String mode, String category, Stats.Metric m, long varj)
            throws IOException {
        for (String d : Files.readAllLines(DIFFERENCES)) {
            String[] f = d.split("\t");
            if (d.startsWith("#") || d.isBlank()) {
                continue;
            }
            if (f[0].equals(library) && f[1].equals(mode) && f[2].equals(category) && f[3].equals(m.name())) {
                assertEquals(varj, Long.parseLong(f[4]), "explained difference no longer applies: " + d);
                return Long.parseLong(f[5]);
            }
        }
        return varj;
    }

    /**
     * VarJ's decl lines with the status differences of
     * oracle/rewrite-differences.tsv applied: VarJ's rewritable declarations
     * that wildj keeps fixed keep their declared types.
     */
    private static List<String> applyRewriteDifferences(String library, boolean bodies, List<String> lines)
            throws IOException {
        List<String> out = new ArrayList<>(lines);
        for (String d : Files.readAllLines(Path.of("src/test/resources/oracle/rewrite-differences.tsv"))) {
            String[] f = d.split("\t");
            if (d.startsWith("#") || d.isBlank() || f[1].equals("edit")
                    || !(f[0].equals(library) || bodies && f[0].equals(library + ":bodies"))) {
                continue;
            }
            boolean applied = false;
            for (int i = 0; i < out.size(); i++) {
                String[] l = out.get(i).split("\t");
                if (l[0].equals("decl") && l[1].equals(f[1]) && l[2].equals(f[2])) {
                    out.set(i, "decl\t" + l[1] + "\t" + f[3] + "\t" + l[3] + "\t"
                            + (f[3].equals("fixed") ? l[3] : l[4]));
                    applied = true;
                }
            }
            assertTrue(applied, "explained difference no longer applies: " + d);
        }
        return out;
    }
}
