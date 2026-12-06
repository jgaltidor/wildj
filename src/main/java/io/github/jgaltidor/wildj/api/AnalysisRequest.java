package io.github.jgaltidor.wildj.api;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * What to analyze, read from files: Java source files plus what they compile
 * against, and the analysis settings. An IDE, which has its own parser and
 * compilation units, uses {@code io.github.jgaltidor.wildj.jdt.JdtSources}
 * instead.
 *
 * @param sourceFiles the Java source files, analyzed together (influence
 *                    analysis crosses files)
 * @param classpath   jars and class directories the sources use
 * @param jdk         the class library: a JDK home, or a jar such as JDK 7's
 *                    rt.jar (source level 8 or lower only); null for the JDK
 *                    running wildj
 * @param sourceLevel the Java version of the sources, such as "1.7" or "11"
 * @param options     the analysis settings
 */
public record AnalysisRequest(List<Path> sourceFiles, List<Path> classpath, Path jdk, String sourceLevel,
        AnalysisOptions options) {

    public AnalysisRequest {
        sourceFiles = List.copyOf(sourceFiles);
        classpath = List.copyOf(classpath);
        Objects.requireNonNull(sourceLevel, "sourceLevel");
        Objects.requireNonNull(options, "options");
    }
}
