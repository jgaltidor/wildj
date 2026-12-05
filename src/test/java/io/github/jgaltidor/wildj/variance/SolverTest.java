package io.github.jgaltidor.wildj.variance;

import static io.github.jgaltidor.wildj.variance.VExpr.CONTRAVARIANT;
import static io.github.jgaltidor.wildj.variance.VExpr.COVARIANT;
import static io.github.jgaltidor.wildj.variance.VExpr.INVARIANT;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.variance.VExpr.DVar;
import io.github.jgaltidor.wildj.variance.VExpr.Join;
import io.github.jgaltidor.wildj.variance.VExpr.Transform;

class SolverTest {

    private static final DVar ITER = new DVar("java.util.Iterator", "E");
    private static final DVar RLIST = new DVar("test.RList", "E");
    private static final DVar A = new DVar("p.A", "T");
    private static final DVar B = new DVar("p.B", "T");

    /** {@code (DVar ⊔ use) ⊗ inner}, var(X; C<use X>)'s shape. */
    private static VExpr in(DVar generic, VExpr useSite, VExpr inner) {
        return new Transform(new Join(generic, useSite), inner);
    }

    @Test
    void noBoundsIsBivariant() {
        assertEquals(Variance.BIVARIANT, Solver.solve(Map.of(A, List.of())).get(A));
    }

    @Test
    void meetOfBounds() {
        assertEquals(Variance.INVARIANT, Solver.solve(Map.of(A, List.of(COVARIANT,
                new Transform(CONTRAVARIANT, COVARIANT)))).get(A));
    }

    /** VarJ's RList: E ⊑ + (get) and E ⊑ (Iterator.E ⊔ o) ⊗ + (iterator), with Iterator.E ⊑ +. */
    @Test
    void dependsOnAnotherType() {
        Map<DVar, List<VExpr>> bounds = new LinkedHashMap<>();
        bounds.put(RLIST, List.of(COVARIANT, in(ITER, INVARIANT, COVARIANT)));
        bounds.put(ITER, List.of(COVARIANT));
        Map<VExpr.Var, Variance> solution = Solver.solve(bounds);
        assertEquals(Variance.COVARIANT, solution.get(RLIST));
        assertEquals(Variance.COVARIANT, solution.get(ITER));
    }

    /** {@code A<T> { A<T> next(); T get(); }}: bounded by itself, and the greatest solution is +. */
    @Test
    void selfReferenceKeepsTheGreatestSolution() {
        assertEquals(Variance.COVARIANT, Solver.solve(Map.of(A, List.of(in(A, INVARIANT, COVARIANT), COVARIANT)))
                .get(A));
    }

    /** {@code A<T> { void set(T t); A<T> self(); }}: writing T makes it -, and the self-reference agrees. */
    @Test
    void selfReferenceWithAWrite() {
        assertEquals(Variance.CONTRAVARIANT, Solver.solve(Map.of(A, List.of(new Transform(CONTRAVARIANT, COVARIANT),
                in(A, INVARIANT, COVARIANT)))).get(A));
    }

    /**
     * Mutual recursion: {@code A<T> { B<T> b(); }}, {@code B<T> { T get(); void put(A<T> a); }}.
     * A.T ⊑ B.T; B.T ⊑ + and B.T ⊑ - ⊗ A.T. Both drop to + in the first round, then B.T to o
     * (+ ⊓ -), then A.T follows.
     */
    @Test
    void mutualRecursion() {
        Map<DVar, List<VExpr>> bounds = new LinkedHashMap<>();
        bounds.put(A, List.of(in(B, INVARIANT, COVARIANT)));
        bounds.put(B, List.of(COVARIANT, new Transform(CONTRAVARIANT, in(A, INVARIANT, COVARIANT))));
        Map<VExpr.Var, Variance> solution = Solver.solve(bounds);
        assertEquals(Variance.INVARIANT, solution.get(B));
        assertEquals(Variance.INVARIANT, solution.get(A));
    }

    /** A wildcard decides: {@code put(Sink<? super T>)} with Sink invariant still makes T +. */
    @Test
    void wildcardsCount() {
        DVar sink = new DVar("p.Sink", "C");
        Map<DVar, List<VExpr>> bounds = new LinkedHashMap<>();
        bounds.put(A, List.of(new Transform(CONTRAVARIANT, in(sink, CONTRAVARIANT, COVARIANT))));
        bounds.put(sink, List.of(COVARIANT, new Transform(CONTRAVARIANT, COVARIANT)));
        Map<VExpr.Var, Variance> solution = Solver.solve(bounds);
        assertEquals(Variance.INVARIANT, solution.get(sink));
        assertEquals(Variance.COVARIANT, solution.get(A));
    }

    /** A type that couldn't be analyzed counts as invariant: only an explicit wildcard helps. */
    @Test
    void missingVariableIsTakenAsInvariant() {
        DVar unknown = new DVar("p.Unknown", "X");
        assertEquals(Variance.INVARIANT, Solver.solve(Map.of(A, List.of(in(unknown, INVARIANT, COVARIANT))))
                .get(A));
        assertEquals(Variance.COVARIANT, Solver.solve(Map.of(A, List.of(in(unknown, COVARIANT, COVARIANT))))
                .get(A));
    }
}
