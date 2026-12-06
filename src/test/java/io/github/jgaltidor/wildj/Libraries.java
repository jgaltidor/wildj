package io.github.jgaltidor.wildj;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * The paper's libraries as VarJ's harness analyzes them
 * (varj/experiments/libraries.json): sources, classpaths, JDK 7's rt.jar and
 * source level 7.
 */
public final class Libraries {

    public static final Path LIBS = Path.of("varj/analyzed_libs");
    public static final Path BASELINE = Path.of("varj/experiments/baseline-extendj");
    public static final List<Path> SHARED_CLASSPATH = List.of(LIBS.resolve("trove-2.1.0/lib/junit.jar"),
            LIBS.resolve("jscience-4.3/lib/javolution.jar"), LIBS.resolve("jscience-4.3/lib/geoapi.jar"),
            LIBS.resolve("guava-libraries-read-only/lib/jsr305.jar"));
    public static final Map<String, String> SOURCES = Map.of(
            "JScience", "jscience-4.3/src",
            "Apache", "collections-generic-4.01/src/java",
            "Guava", "guava-libraries-read-only/src",
            "Trove", "trove-2.1.0/src",
            "JPaul", "jpaul-2.5.1/src");

    private Libraries() {
    }

    public static Path sourceRoot(String library) {
        return LIBS.resolve(SOURCES.get(library));
    }

    public static List<Path> classpath(String library) {
        return library.equals("Apache") ? List.of() : SHARED_CLASSPATH;
    }

    /** The request for a library, with the class library {@code rt}, signature-only. */
    public static AnalysisRequest request(String library, String rt) throws IOException {
        return request(library, rt, false);
    }

    /** The request for a library, with the class library {@code rt}; with {@code bodies}, VarJ's {@code --bodies}. */
    public static AnalysisRequest request(String library, String rt, boolean bodies) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(sourceRoot(library))) {
            files = walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
        return new AnalysisRequest(files, classpath(library), Path.of(rt), "1.7",
                AnalysisOptions.DEFAULT.withBodies(bodies));
    }

    /**
     * The calls ExtendJ can't resolve in a library: the {@code unresolved}
     * lines of oracle/varj-flows/, as a predicate for
     * {@link JdtAnalyzer#candidates(AnalysisRequest, Predicate)}.
     */
    public static Predicate<JdtAnalyzer.CallSite> extendjUnresolved(String library) throws IOException {
        Path root = sourceRoot(library).toAbsolutePath().normalize();
        Set<JdtAnalyzer.CallSite> calls = new HashSet<>();
        for (String l : Files.readAllLines(Path.of("src/test/resources/oracle/varj-flows", library + ".txt"))) {
            String[] f = l.split("\t");
            if (f[0].equals("unresolved")) {
                calls.add(new JdtAnalyzer.CallSite(root.resolve(f[1]), Integer.parseInt(f[2]), f[3]));
            }
        }
        return call -> calls.contains(new JdtAnalyzer.CallSite(call.file().toAbsolutePath().normalize(),
                call.line(), call.name()));
    }
}
