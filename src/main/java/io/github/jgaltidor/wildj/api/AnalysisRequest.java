package io.github.jgaltidor.wildj.api;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * What to analyze: Java source files plus what they compile against, and the
 * analysis settings.
 *
 * @param sourceFiles the Java source files, analyzed together (influence
 *                    analysis crosses files)
 * @param classpath   jars and class directories the sources use
 * @param jdk         the class library: a JDK home, or a jar such as JDK 7's
 *                    rt.jar (source level 8 or lower only); null for the JDK
 *                    running wildj
 * @param sourceLevel the Java version of the sources, such as "1.7" or "11"
 * @param bodies      also analyze method bodies (VarJ's {@code --bodies})
 * @param allPrivate  also analyze private instance members
 * @param only        if not empty, rewrite only these declarations (see
 *                    {@link DeclarationFilter})
 * @param exclude     never rewrite these declarations
 */
public record AnalysisRequest(List<Path> sourceFiles, List<Path> classpath, Path jdk, String sourceLevel,
        boolean bodies, boolean allPrivate, List<String> only, List<String> exclude) {

    public AnalysisRequest {
        sourceFiles = List.copyOf(sourceFiles);
        classpath = List.copyOf(classpath);
        Objects.requireNonNull(sourceLevel, "sourceLevel");
        only = List.copyOf(only);
        exclude = List.copyOf(exclude);
    }

    /** The declarations to rewrite, from {@link #only} and {@link #exclude}. */
    public DeclarationFilter filter() {
        return new DeclarationFilter(only, exclude);
    }
}
