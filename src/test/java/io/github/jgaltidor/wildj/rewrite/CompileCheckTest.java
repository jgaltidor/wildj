package io.github.jgaltidor.wildj.rewrite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.jgaltidor.wildj.Libraries;
import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * Rewrite, then compile: wildj's rewritten sources must have no javac errors
 * that the originals don't. As VarJ's harness checks it
 * ({@code scripts/experiments.py}, {@code compile_check}): JDK 8's javac,
 * Java 6 source against JDK 7's rt.jar, type-checking after errors. JDK 21's
 * javac can't compile Java 6 or 7 source, so this runs only when a JDK 8
 * ({@code JDK8_HOME}, or {@code JAVA8_HOME} as in the devcontainer) and
 * {@code JDK7_RT} are set.
 *
 * <p>Each input is checked signature-only and with {@code --bodies}.
 *
 * <p>Inputs: the Java 6 and 7 examples in examples/ (reduced examples of
 * unsafe rewrites and of the rules' refinements, most copied from VarJ's
 * src/test/resources/knownissues/; examples/README.md), compiled as Java 7,
 * and the paper's libraries, compiled as Java 6 as VarJ's harness does.
 */
class CompileCheckTest {

    private static final Path EXAMPLES = Path.of("examples");
    private static final Pattern ERROR = Pattern.compile("^(.+\\.java):(\\d+): error: (.*)$");

    @TempDir
    Path tmp;

    @ParameterizedTest
    @ValueSource(strings = {"unsafe-rewrites/array-indexing", "unsafe-rewrites/conditional-branches",
            "unsafe-rewrites/overload-takes-over-call", "unsafe-rewrites/ambiguous-overload",
            "unsafe-rewrites/overload-rule-cases", "unsafe-rewrites/missed-override",
            "unsafe-rewrites/unseen-overloads-and-overrides", "unsafe-rewrites/nested-private-members",
            "unsafe-rewrites/varargs-overloads", "unsafe-rewrites/variables-declared-together",
            "unsafe-rewrites/parenthesized-parameter", "precision/primitive-overloads", "precision/enhanced-for"})
    void examplesCompileAfterRewriting(String input) throws Exception {
        example(input, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unsafe-rewrites/array-indexing", "unsafe-rewrites/conditional-branches",
            "unsafe-rewrites/overload-takes-over-call", "unsafe-rewrites/ambiguous-overload",
            "unsafe-rewrites/overload-rule-cases", "unsafe-rewrites/missed-override",
            "unsafe-rewrites/unseen-overloads-and-overrides", "unsafe-rewrites/nested-private-members",
            "unsafe-rewrites/varargs-overloads", "unsafe-rewrites/variables-declared-together",
            "unsafe-rewrites/parenthesized-parameter", "precision/primitive-overloads", "precision/enhanced-for"})
    void examplesCompileAfterRewritingWithBodies(String input) throws Exception {
        example(input, true);
    }

    /** Open: wildj (and VarJ) still make these unsafe rewrites. Enable with the fix. */
    @Disabled("open: docs/nested-type-arguments.md")
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nestedTypeArgumentsCompileAfterRewriting(boolean bodies) throws Exception {
        example("unsafe-rewrites/nested-type-arguments", bodies);
    }

    private void example(String input, boolean bodies) throws Exception {
        String rt = environment();
        Path root = EXAMPLES.resolve(input);
        AnalysisRequest request = new AnalysisRequest(javaFiles(root), List.of(), Path.of(rt), "1.7",
                AnalysisOptions.DEFAULT.withBodies(bodies));
        assertEquals(List.of(), newErrors(root, request, List.of(), rt, "1.7"));
    }

    @Tag("libraries") // slow: ./gradlew libraryTest
    @ParameterizedTest
    @ValueSource(strings = {"JScience", "Apache", "Guava", "Trove", "JPaul"})
    void librariesCompileAfterRewriting(String library) throws Exception {
        library(library, false);
    }

    @Tag("libraries") // slow: ./gradlew libraryTest
    @ParameterizedTest
    @ValueSource(strings = {"JScience", "Apache", "Guava", "Trove", "JPaul"})
    void librariesCompileAfterRewritingWithBodies(String library) throws Exception {
        library(library, true);
    }

    private void library(String library, boolean bodies) throws Exception {
        String rt = environment();
        List<String> added = newErrors(Libraries.sourceRoot(library), Libraries.request(library, rt, bodies),
                Libraries.classpath(library), rt, "1.6");
        assertEquals(List.of(), added, "new javac errors in the rewritten " + library
                + (bodies ? " (--bodies)" : ""));
    }

    private static String environment() {
        String rt = System.getenv("JDK7_RT");
        assumeTrue(rt != null, "JDK7_RT isn't set");
        assumeTrue(jdk8() != null, "neither JDK8_HOME nor JAVA8_HOME is set");
        return rt;
    }

    /** A JDK 8 home: JDK8_HOME, or JAVA8_HOME (the devcontainer sets it). */
    private static String jdk8() {
        String home = System.getenv("JDK8_HOME");
        return home != null ? home : System.getenv("JAVA8_HOME");
    }

    /** Rewrites the sources under root into tmp, compiles both, and returns the errors only the rewrite has. */
    private List<String> newErrors(Path root, AnalysisRequest request, List<Path> classpath, String rt,
            String source) throws Exception {
        Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(request);
        Path rewritten = tmp.resolve("rewritten");
        Map<Path, List<Edit>> byFile = new LinkedHashMap<>();
        for (Edit e : result.edits()) {
            byFile.computeIfAbsent(e.file(), f -> new ArrayList<>()).add(e);
        }
        for (Path file : request.sourceFiles()) {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            List<Edit> edits = new ArrayList<>(byFile.getOrDefault(file, List.of()));
            edits.sort(Comparator.comparingInt(Edit::offset).reversed());
            StringBuilder s = new StringBuilder(text);
            for (Edit e : edits) {
                s.replace(e.offset(), e.offset() + e.length(), e.replacement());
            }
            Path copy = rewritten.resolve(root.relativize(file).toString());
            Files.createDirectories(copy.getParent());
            Files.writeString(copy, s, StandardCharsets.UTF_8);
        }
        TreeSet<String> before = javacErrors(root, classpath, rt, source);
        TreeSet<String> after = javacErrors(rewritten, classpath, rt, source);
        after.removeAll(before);
        return List.copyOf(after);
    }

    /** javac's errors as "path relative to dir:line: message". */
    private TreeSet<String> javacErrors(Path dir, List<Path> classpath, String rt, String source)
            throws Exception {
        Path classes = Files.createTempDirectory(tmp, "classes");
        Path argfile = Files.createTempFile(tmp, "files", ".txt");
        Files.write(argfile, javaFiles(dir).stream().map(p -> p.toAbsolutePath().toString()).toList());
        List<String> cmd = new ArrayList<>(List.of(Path.of(jdk8(), "bin", "javac").toString(),
                "-nowarn", "-Xmaxerrs", "100000", "-XDshouldStopPolicyIfError=FLOW", "-XDshould-stop.ifError=FLOW",
                "-encoding", "UTF-8", "-source", source, "-target", source, "-bootclasspath", rt,
                "-d", classes.toString()));
        if (!classpath.isEmpty()) {
            cmd.add("-classpath");
            cmd.add(classpath.stream().map(p -> p.toAbsolutePath().toString())
                    .collect(Collectors.joining(java.io.File.pathSeparator)));
        }
        cmd.add("@" + argfile);
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(p.waitFor(10, TimeUnit.MINUTES), "javac timed out");
        Path abs = dir.toAbsolutePath();
        TreeSet<String> errors = new TreeSet<>();
        for (String line : output.split("\\R")) {
            Matcher m = ERROR.matcher(line);
            if (m.matches()) {
                Path file = Path.of(m.group(1));
                String rel = file.startsWith(abs) ? abs.relativize(file).toString() : file.toString();
                errors.add(rel + ":" + m.group(2) + ": " + m.group(3));
            }
        }
        return errors;
    }

    private static List<Path> javaFiles(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }
}
