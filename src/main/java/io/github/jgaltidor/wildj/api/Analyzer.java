package io.github.jgaltidor.wildj.api;

import java.util.List;
import java.util.Map;

/**
 * wildj's analysis: infers the variance of type parameters and the wildcards
 * that make declarations more general. Only implementations talk to a Java
 * frontend (JDT); this API doesn't depend on one.
 */
public interface Analyzer {

    /**
     * The edits that add or generalize wildcards, the compile errors seen, and
     * the declarations {@link AnalysisOptions#at()} selects (none without a
     * position, or if no declaration with a parameterized type is there).
     */
    record RewriteResult(List<Edit> edits, List<Problem> problems, List<SelectedDeclaration> selected) {
        public RewriteResult {
            edits = List.copyOf(edits);
            problems = List.copyOf(problems);
            selected = List.copyOf(selected);
        }

        /** A result with no position selected. */
        public RewriteResult(List<Edit> edits, List<Problem> problems) {
            this(edits, problems, List.of());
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

    /** {@link #rewrite(AnalysisRequest, Progress)} with no progress. */
    default RewriteResult rewrite(AnalysisRequest request) {
        return rewrite(request, Progress.NONE);
    }

    /**
     * The edits that add or generalize wildcards in the request's sources.
     *
     * @throws AnalysisCanceledException if {@code progress} is canceled
     */
    RewriteResult rewrite(AnalysisRequest request, Progress progress);

    /** {@link #stats(AnalysisRequest, Progress)} with no progress. */
    default StatsResult stats(AnalysisRequest request) {
        return stats(request, Progress.NONE);
    }

    /**
     * The stats count every declaration: {@code only} and {@code exclude} don't apply.
     *
     * @throws AnalysisCanceledException if {@code progress} is canceled
     */
    StatsResult stats(AnalysisRequest request, Progress progress);

    /** {@link #variances(AnalysisRequest, List, Progress)} with no progress. */
    default VarianceResult variances(AnalysisRequest request, List<String> typeNames) {
        return variances(request, typeNames, Progress.NONE);
    }

    /**
     * @param typeNames fully qualified type names, nested types separated by
     *                  dots (java.util.Map.Entry); looked up in the sources,
     *                  then in the class library and the classpath
     * @throws AnalysisCanceledException if {@code progress} is canceled
     */
    VarianceResult variances(AnalysisRequest request, List<String> typeNames, Progress progress);
}
