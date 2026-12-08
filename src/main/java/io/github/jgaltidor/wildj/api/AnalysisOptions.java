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
 * @param at         if not null, rewrite only the declaration at this
 *                   position, with the declarations its value flows to (see
 *                   {@link DeclarationFilter}); not with {@code only}
 */
public record AnalysisOptions(boolean bodies, boolean allPrivate, List<String> only, List<String> exclude,
        SourcePosition at) {

    /**
     * @throws IllegalArgumentException if both {@code only} and {@code at} are given
     */
    public AnalysisOptions {
        only = List.copyOf(only);
        exclude = List.copyOf(exclude);
        if (at != null && !only.isEmpty()) {
            throw new IllegalArgumentException("select declarations by name (only) or by position (at), not both");
        }
    }

    /** Options with no position selected. */
    public AnalysisOptions(boolean bodies, boolean allPrivate, List<String> only, List<String> exclude) {
        this(bodies, allPrivate, only, exclude, null);
    }

    /** Signatures only, every declaration. */
    public static final AnalysisOptions DEFAULT = new AnalysisOptions(false, false, List.of(), List.of());

    /** These options, with method bodies analyzed or not. */
    public AnalysisOptions withBodies(boolean bodies) {
        return new AnalysisOptions(bodies, allPrivate, only, exclude, at);
    }

    /**
     * These options, rewriting only the declarations {@code only} and
     * {@code exclude} select (and no position).
     */
    public AnalysisOptions withSelection(List<String> only, List<String> exclude) {
        return new AnalysisOptions(bodies, allPrivate, only, exclude, null);
    }

    /**
     * These options, rewriting only the declaration at {@code at} and the
     * declarations its value flows to, minus those {@code exclude} selects (and
     * no {@code only} names).
     */
    public AnalysisOptions withPosition(SourcePosition at, List<String> exclude) {
        return new AnalysisOptions(bodies, allPrivate, List.of(), exclude, at);
    }

    /** The declarations to rewrite, from {@link #only}, {@link #exclude} and {@link #at}. */
    public DeclarationFilter filter() {
        return new DeclarationFilter(only, exclude, at);
    }
}
