package io.github.jgaltidor.wildj.api;

import java.util.List;

/**
 * The analysis settings, whichever way the sources are read: from files
 * ({@link AnalysisRequest}) or from an IDE's compilation units
 * ({@code io.github.jgaltidor.wildj.jdt.JdtSources}).
 *
 * @param bodies     also analyze method bodies (VarJ's {@code --bodies})
 * @param allPrivate also analyze private instance members
 * @param only       if not empty, rewrite only these declarations (see
 *                   {@link DeclarationFilter})
 * @param exclude    never rewrite these declarations
 */
public record AnalysisOptions(boolean bodies, boolean allPrivate, List<String> only, List<String> exclude) {

    public AnalysisOptions {
        only = List.copyOf(only);
        exclude = List.copyOf(exclude);
    }

    /** Signatures only, every declaration. */
    public static final AnalysisOptions DEFAULT = new AnalysisOptions(false, false, List.of(), List.of());

    /** These options, with method bodies analyzed or not. */
    public AnalysisOptions withBodies(boolean bodies) {
        return new AnalysisOptions(bodies, allPrivate, only, exclude);
    }

    /** These options, rewriting only the declarations {@code only} and {@code exclude} select. */
    public AnalysisOptions withSelection(List<String> only, List<String> exclude) {
        return new AnalysisOptions(bodies, allPrivate, only, exclude);
    }

    /** The declarations to rewrite, from {@link #only} and {@link #exclude}. */
    public DeclarationFilter filter() {
        return new DeclarationFilter(only, exclude);
    }
}
