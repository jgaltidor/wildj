package io.github.jgaltidor.wildj.rewrite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.jgaltidor.wildj.Libraries;
import io.github.jgaltidor.wildj.api.DeclarationFilter;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * Phases 4c and 5b: which declarations are rewritable, and the edits, match
 * VarJ's reference runs (JDK 7's rt.jar): the {@code rewritable} column of
 * {@code sig.details.txt} and {@code rewrite-sig/rewriteinfo.txt} (file, line,
 * old and new text), and with {@code --bodies} {@code bodies.details.txt} and
 * {@code rewrite-bodies/rewriteinfo.txt}. The calls ExtendJ can't resolve are treated
 * as unresolved, as in InfluenceOracleTest; explained differences are in
 * oracle/rewrite-differences.tsv. wildj's lines are written to
 * build/rewrites/ (build/rewrites-bodies/) for diffing.
 */
@Tag("libraries") // slow: ./gradlew libraryTest
class RewriteOracleTest {

    @ParameterizedTest
    @ValueSource(strings = {"JScience", "Apache", "Guava", "Trove", "JPaul"})
    void matchesVarjReference(String library) throws IOException {
        check(library, false);
    }

    /** Phase 5b: with --bodies, against bodies.details.txt and rewrite-bodies/. */
    @ParameterizedTest
    @ValueSource(strings = {"JScience", "Apache", "Guava", "Trove", "JPaul"})
    void matchesVarjReferenceWithBodies(String library) throws IOException {
        check(library, true);
    }

    private static void check(String library, boolean bodies) throws IOException {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        JdtAnalyzer.Candidates c = new JdtAnalyzer().candidates(Libraries.request(library, rt, bodies),
                Libraries.extendjUnresolved(library));
        Rewrites rewrites = c.rewrites(DeclarationFilter.ALL);

        List<String> status = new ArrayList<>();
        List<String> why = new ArrayList<>();
        for (Declaration d : c.declarations()) {
            String w = rewrites.whyNotRewritable(d.node());
            if (w != null) {
                why.add(d.id() + "\t" + w);
            }
            status.add(d.id() + "\t" + d.type().oldText() + "\t"
                    + (rewrites.isRewritable(d.node()) ? "rewritable" : "fixed"));
        }
        Path root = Libraries.sourceRoot(library);
        Map<Path, String> texts = new HashMap<>();
        List<String> edits = new ArrayList<>();
        for (Rewrites.Rewrite r : rewrites.rewrites(c.declarations())) {
            Declaration d = r.declaration();
            String text = texts.computeIfAbsent(d.file(), f -> read(f));
            int line = 1;
            for (int i = 0; i < d.offset(); i++) {
                if (text.charAt(i) == '\n') {
                    line++;
                }
            }
            edits.add(root.relativize(d.file()) + "|" + line + "|" + d.type().oldText() + "|" + r.newText());
        }

        Path base = Libraries.BASELINE.resolve(library);
        List<String> oracleStatus = new ArrayList<>();
        for (String l : CandidatesOracleTest.applyExplainedDifferences(library, bodies,
                Files.readAllLines(base.resolve(bodies ? "bodies.details.txt" : "sig.details.txt")))) {
            String[] f = l.split("\t");
            if (f[0].equals("decl")) {
                oracleStatus.add(f[1] + "\t" + f[3] + "\t" + f[2]);
            }
        }
        oracleStatus = explained(library, bodies, oracleStatus);
        String prefix = Libraries.sourceRoot(library).toString().replace("varj/", "") + "/";
        List<String> oracleEdits = new ArrayList<>();
        // VarJ lists a type shared by variables declared together once per variable
        // (the same line, columns included); it's one edit.
        for (String l : new java.util.LinkedHashSet<>(Files.readAllLines(base.resolve(bodies ? "rewrite-bodies/rewriteinfo.txt" : "rewrite-sig/rewriteinfo.txt")))) {
            String[] f = l.split("\\|", -1);
            if (!f[1].equals("-1")) {
                oracleEdits.add(f[0].substring(prefix.length()) + "|" + f[1] + "|" + f[5] + "|" + f[6]);
            }
        }
        for (String d : Files.readAllLines(Path.of("src/test/resources/oracle/rewrite-differences.tsv"))) {
            String[] f = d.split("\t", -1);
            if (!d.startsWith("#") && f.length > 3 && applies(f[0], library, bodies) && f[1].equals("edit")) {
                if (!f[2].isEmpty()) {
                    org.junit.jupiter.api.Assertions.assertTrue(oracleEdits.remove(f[2]),
                            "explained difference no longer applies: " + d);
                }
                if (!f[3].isEmpty()) {
                    oracleEdits.add(f[3]);
                }
            }
        }
        for (List<String> list : List.of(status, oracleStatus, edits, oracleEdits)) {
            Collections.sort(list);
        }
        Path out = Path.of(bodies ? "build/rewrites-bodies" : "build/rewrites", library);
        Files.createDirectories(out);
        Collections.sort(why);
        Files.write(out.resolve("fixed-why.txt"), why);
        Files.write(out.resolve("status.txt"), status);
        Files.write(out.resolve("varj-status.txt"), oracleStatus);
        Files.write(out.resolve("edits.txt"), edits);
        // What wildj does on its own: JDT resolves the calls ExtendJ can't, which
        // can allow more rewrites (CompileCheckTest compiles these).
        JdtAnalyzer.Candidates own = new JdtAnalyzer().candidates(Libraries.request(library, rt, bodies));
        List<String> ownEdits = new ArrayList<>();
        for (Rewrites.Rewrite r : own.rewrites(DeclarationFilter.ALL).rewrites(own.declarations())) {
            ownEdits.add(r.declaration().id() + "|" + r.declaration().type().oldText() + "|" + r.newText());
        }
        Collections.sort(ownEdits);
        Files.write(out.resolve("edits-with-jdt-resolution.txt"), ownEdits);
        Files.write(out.resolve("edits-as-extendj.txt"), rewrites.rewrites(c.declarations()).stream()
                .map(r -> r.declaration().id() + "|" + r.declaration().type().oldText() + "|" + r.newText())
                .sorted().toList());
        Files.write(out.resolve("varj-edits.txt"), oracleEdits);
        assertEquals(oracleStatus, status, "rewritable; diff " + out + "/*status.txt");
        assertEquals(oracleEdits, edits, "edits; diff " + out + "/*edits.txt");
    }

    /** Whether an explained difference's first column applies: the library, or with --bodies library:bodies. */
    private static boolean applies(String column, String library, boolean bodies) {
        return column.equals(library) || bodies && column.equals(library + ":bodies");
    }

    /** VarJ's status lines with the explained differences (oracle/rewrite-differences.tsv) applied. */
    private static List<String> explained(String library, boolean bodies, List<String> lines) throws IOException {
        List<String> out = new ArrayList<>(lines);
        for (String d : Files.readAllLines(Path.of("src/test/resources/oracle/rewrite-differences.tsv"))) {
            String[] f = d.split("\t");
            if (d.startsWith("#") || d.isBlank() || !applies(f[0], library, bodies) || f[1].equals("edit")) {
                continue;
            }
            boolean applied = false;
            for (int i = 0; i < out.size(); i++) {
                String[] l = out.get(i).split("\t");
                if (l[0].equals(f[1]) && l[2].equals(f[2])) {
                    out.set(i, l[0] + "\t" + l[1] + "\t" + f[3]);
                    applied = true;
                }
            }
            org.junit.jupiter.api.Assertions.assertTrue(applied, "explained difference no longer applies: " + d);
        }
        return out;
    }

    private static String read(Path f) {
        try {
            return Files.readString(f, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
