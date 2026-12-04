package io.github.jgaltidor.wildj.variance;

/**
 * A constraint {@code var ⊑ bound}: the definition-site variance of a type
 * parameter must be at most the variance of one of its occurrences.
 *
 * @param var    the type parameter constrained
 * @param bound  the variance of the occurrence
 * @param origin where the occurrence is, in VarJ's log notation, such as
 *               {@code boundsFromArgTypes(test.WList.add [arg 0])}, so bounds
 *               can be compared with VarJ's
 */
public record Bound(VExpr.DVar var, VExpr bound, String origin) {

    /** {@code origin: bound}, the line VarJ logs for this bound. */
    public String varjLogLine() {
        return origin + ": " + bound;
    }

    @Override
    public String toString() {
        return var + " <= " + bound + " from " + origin;
    }
}
