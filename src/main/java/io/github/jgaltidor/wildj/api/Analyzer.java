package io.github.jgaltidor.wildj.api;

import java.util.List;
import java.util.Map;

/**
 * wildj's analysis: infers the variance of type parameters and the wildcards
 * that make declarations more general. Only implementations talk to a Java
 * frontend (JDT); this API doesn't depend on one.
 */
public interface Analyzer {

    /** The edits that add or generalize wildcards, and the compile errors seen. */
    record RewriteResult(List<Edit> edits, List<Problem> problems) {
        public RewriteResult {
            edits = List.copyOf(edits);
            problems = List.copyOf(problems);
        }
    }

    /**
     * The variances of the requested types, by the name given (no entry for a
     * type that wasn't found), and the compile errors seen.
     */
    record VarianceResult(Map<String, TypeVariances> types, List<Problem> problems) {
        public VarianceResult {
            types = Map.copyOf(types);
            problems = List.copyOf(problems);
        }
    }

    /** The paper's statistics and the per-item lines, and the compile errors seen. */
    record StatsResult(Stats stats, List<Problem> problems) {
        public StatsResult {
            problems = List.copyOf(problems);
        }
    }

    /**
     * Checks the request's settings, such as the class library and the source
     * level, without analyzing anything.
     *
     * @throws InvalidRequestException with a message for the user
     */
    void check(AnalysisRequest request);

    RewriteResult rewrite(AnalysisRequest request);

    /** The stats count every declaration: {@code only} and {@code exclude} don't apply. */
    StatsResult stats(AnalysisRequest request);

    /**
     * @param typeNames fully qualified type names, nested types separated by
     *                  dots (java.util.Map.Entry); looked up in the sources,
     *                  then in the class library and the classpath
     */
    VarianceResult variances(AnalysisRequest request, List<String> typeNames);
}
