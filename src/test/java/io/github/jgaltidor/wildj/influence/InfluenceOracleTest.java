package io.github.jgaltidor.wildj.influence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;
import io.github.jgaltidor.wildj.rewrite.Declaration;

/**
 * Phase 4b: wildj's influence graph on the paper's libraries matches VarJ's
 * (signature analysis, JDK 7's rt.jar). The oracles, in
 * oracle/varj-flows/, come from scripts/varj-flows.sh:
 * <ul>
 * <li>for each declaration with a parameterized type: whether it's useful
 * and how many nodes it reaches;</li>
 * <li>the edges of every node reachable from those declarations;</li>
 * <li>the calls ExtendJ couldn't resolve, which wildj then treats as
 * unresolved too (JDT resolves them; ExtendJ's failures aren't rules to
 * port), and the calls whose choice among equally specific abstract methods
 * the oracle's generator fixed (no difference to apply: JDT makes the same
 * choice).</li>
 * </ul>
 * Explained differences (oracle/flows-differences.tsv) are applied to the
 * oracle first. wildj's lines are written to build/influence/ for diffing.
 */
class InfluenceOracleTest {

    private static final Path LIBS = Path.of("varj/analyzed_libs");
    private static final Path ORACLE = Path.of("src/test/resources/oracle/varj-flows");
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
    void matchesVarj(String library) throws IOException {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        List<Path> files;
        try (Stream<Path> walk = Files.walk(LIBS.resolve(SOURCES.get(library)))) {
            files = walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
        List<Path> classpath = library.equals("Apache") ? List.of() : SHARED_CLASSPATH;
        AnalysisRequest request = new AnalysisRequest(files, classpath, Path.of(rt), "1.7", false, false, List.of(),
                List.of());
        List<String> oracle = Files.readAllLines(ORACLE.resolve(library + ".txt"));
        Path root = LIBS.resolve(SOURCES.get(library)).toAbsolutePath().normalize();
        Set<JdtAnalyzer.CallSite> unresolved = new HashSet<>();
        for (String l : oracle) {
            String[] f = l.split("\t");
            if (f[0].equals("unresolved")) {
                unresolved.add(new JdtAnalyzer.CallSite(root.resolve(f[1]), Integer.parseInt(f[2]), f[3]));
            }
        }
        JdtAnalyzer.Candidates c = new JdtAnalyzer().candidates(request,
                call -> unresolved.contains(new JdtAnalyzer.CallSite(call.file().toAbsolutePath().normalize(),
                        call.line(), call.name())));
        InfluenceGraph.Evaluated g = c.graph().evaluate(v -> c.variances().getOrDefault(v, Variance.INVARIANT));

        List<String> nodes = new ArrayList<>();
        List<String> edges = new ArrayList<>();
        Deque<String> work = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        for (Declaration d : c.declarations()) {
            nodes.add("node\t" + d.id() + "\t" + (g.isUseful(d.node()) ? "useful" : "useless") + "\t"
                    + g.reachable(d.node()).size());
            if (seen.add(d.node())) {
                work.add(d.node());
            }
        }
        while (!work.isEmpty()) {
            String n = work.pop();
            for (String s : g.successors(n)) {
                edges.add("edge\t" + id(g, n) + "\t" + id(g, s));
                if (seen.add(s)) {
                    work.add(s);
                }
            }
        }
        oracle = explained(library, oracle);
        List<String> oracleNodes = oracle.stream().filter(l -> l.startsWith("node\t")).sorted().toList();
        List<String> oracleEdges = oracle.stream().filter(l -> l.startsWith("edge\t")).sorted().toList();
        Collections.sort(nodes);
        Collections.sort(edges);
        Path out = Path.of("build/influence", library);
        Files.createDirectories(out);
        Files.write(out.resolve("nodes.txt"), nodes);
        Files.write(out.resolve("varj-nodes.txt"), oracleNodes);
        Files.write(out.resolve("edges.txt"), edges);
        Files.write(out.resolve("varj-edges.txt"), oracleEdges);
        assertEquals(oracleEdges, edges, "edges; diff build/influence/" + library + "/*edges.txt");
        assertEquals(oracleNodes, nodes, "nodes; diff build/influence/" + library + "/*nodes.txt");
    }

    /** The oracle's lines with the explained differences (oracle/flows-differences.tsv) applied. */
    private static List<String> explained(String library, List<String> lines) throws IOException {
        List<String> out = new ArrayList<>(lines);
        for (String d : Files.readAllLines(Path.of("src/test/resources/oracle/flows-differences.tsv"))) {
            if (d.startsWith("#") || d.isBlank()) {
                continue;
            }
            String[] f = d.split("\t", -1);
            if (!f[0].equals(library)) {
                continue;
            }
            String varj = f[1].replace("\\t", "\t");
            String wildj = f[2].replace("\\t", "\t");
            boolean found = false;
            for (int i = 0; i < out.size(); i++) {
                if (out.get(i).contains(varj)) {
                    out.set(i, out.get(i).replace(varj, wildj));
                    found = true;
                }
            }
            assertTrue(found, "an explained difference no longer occurs: " + d);
        }
        out.removeIf(String::isEmpty);
        return out;
    }

    private static String id(InfluenceGraph.Evaluated g, String key) {
        InfluenceGraph.Node n = g.node(key);
        return n == null ? "?" + key : n.id();
    }
}
