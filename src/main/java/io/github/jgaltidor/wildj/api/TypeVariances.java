package io.github.jgaltidor.wildj.api;

import java.util.List;

/**
 * The inferred variance of each type parameter of a generic type.
 *
 * @param type       the type with its type parameters, such as
 *                   {@code java.util.Iterator<E>}
 * @param parameters the type parameters, in declaration order
 */
public record TypeVariances(String type, List<Parameter> parameters) {

    public TypeVariances {
        parameters = List.copyOf(parameters);
    }

    /**
     * A type parameter and its variance; {@code variance} is null while wildj
     * can't infer variances yet (before the solver is ported).
     */
    public record Parameter(String name, Variance variance) {
    }
}
