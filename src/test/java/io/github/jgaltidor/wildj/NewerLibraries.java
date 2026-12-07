package io.github.jgaltidor.wildj;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;

/**
 * Libraries that use Java 8+ features, fetched by
 * {@code scripts/fetch-newer-libs.sh} into newer_libs/
 * (docs/newer-libraries.md): their sources, the jars they compile against,
 * their source level and the class library they need.
 */
public enum NewerLibraries {

    /**
     * Guava, the -jre flavor: Java 8 source that also uses Java 9+ APIs
     * ({@code CRC32C}, {@code VarHandle}) behind run-time checks, so it's
     * analyzed and compiled against the running JDK, at -source 8 rather than
     * --release 8.
     */
    GUAVA("guava-33.8.0-jre", "1.8", false, List.of("-source", "8", "-target", "8")),

    /**
     * Apache Commons Collections 4, the successor of the paper's
     * collections-generic. Needs Java 8's class library: against JDK 21's,
     * its {@code addFirst} and {@code addLast} clash with
     * {@code SequencedCollection}'s.
     */
    COLLECTIONS4("commons-collections4-4.6.0", "1.8", true, List.of("--release", "8")),

    /** JGraphT's core: Java 11 source. */
    JGRAPHT("jgrapht-core-1.5.3", "11", false, List.of("--release", "11"));

    public static final Path DIR = Path.of("newer_libs");

    private final String directory;
    private final String sourceLevel;
    private final boolean java8ClassLibrary;
    private final List<String> javacLevel;

    NewerLibraries(String directory, String sourceLevel, boolean java8ClassLibrary, List<String> javacLevel) {
        this.directory = directory;
        this.sourceLevel = sourceLevel;
        this.java8ClassLibrary = java8ClassLibrary;
        this.javacLevel = javacLevel;
    }

    public boolean fetched() {
        return Files.isRegularFile(sourceRoot().resolve(".fetched"));
    }

    public Path sourceRoot() {
        return DIR.resolve(directory).resolve("src");
    }

    /** Whether it needs a JDK 8 as its class library (otherwise the running JDK's). */
    public boolean needsJava8() {
        return java8ClassLibrary;
    }

    /** javac's options for the source level and class library, for the running JDK's javac. */
    public List<String> javacLevel() {
        return javacLevel;
    }

    public List<Path> classpath() throws IOException {
        try (Stream<Path> jars = Files.list(DIR.resolve(directory).resolve("lib"))) {
            return jars.filter(p -> p.toString().endsWith(".jar")).sorted().toList();
        }
    }

    /**
     * The request: every source file but module-info.java (compiled here on
     * the classpath), with {@code jdk8} as the class library if it needs one,
     * else the running JDK.
     */
    public AnalysisRequest request(Path jdk8, boolean bodies) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(sourceRoot())) {
            files = walk.filter(p -> p.toString().endsWith(".java") && !p.endsWith("module-info.java"))
                    .sorted().toList();
        }
        return new AnalysisRequest(files, classpath(), java8ClassLibrary ? jdk8 : null, sourceLevel,
                AnalysisOptions.DEFAULT.withBodies(bodies));
    }
}
