package io.github.jgaltidor.wildj.api;

import static io.github.jgaltidor.wildj.api.Variance.BIVARIANT;
import static io.github.jgaltidor.wildj.api.Variance.CONTRAVARIANT;
import static io.github.jgaltidor.wildj.api.Variance.COVARIANT;
import static io.github.jgaltidor.wildj.api.Variance.INVARIANT;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The operator tables, copied from VarJ's backend.Val (rows: this; columns: + - * o). */
class VarianceTest {

    private static final Variance[] ORDER = {COVARIANT, CONTRAVARIANT, BIVARIANT, INVARIANT};

    private static void check(String name, Variance[][] table, java.util.function.BinaryOperator<Variance> op) {
        for (int i = 0; i < ORDER.length; i++) {
            for (int j = 0; j < ORDER.length; j++) {
                assertEquals(table[i][j], op.apply(ORDER[i], ORDER[j]),
                        name + "(" + ORDER[i].symbol() + ", " + ORDER[j].symbol() + ")");
            }
        }
    }

    @Test
    void transform() {
        check("transform", new Variance[][] {
            {COVARIANT, CONTRAVARIANT, BIVARIANT, INVARIANT},
            {CONTRAVARIANT, COVARIANT, BIVARIANT, INVARIANT},
            {BIVARIANT, BIVARIANT, BIVARIANT, BIVARIANT},
            {INVARIANT, INVARIANT, INVARIANT, INVARIANT},
        }, Variance::transform);
    }

    @Test
    void meet() {
        check("meet", new Variance[][] {
            {COVARIANT, INVARIANT, COVARIANT, INVARIANT},
            {INVARIANT, CONTRAVARIANT, CONTRAVARIANT, INVARIANT},
            {COVARIANT, CONTRAVARIANT, BIVARIANT, INVARIANT},
            {INVARIANT, INVARIANT, INVARIANT, INVARIANT},
        }, Variance::meet);
    }

    @Test
    void join() {
        check("join", new Variance[][] {
            {COVARIANT, BIVARIANT, BIVARIANT, COVARIANT},
            {BIVARIANT, CONTRAVARIANT, BIVARIANT, CONTRAVARIANT},
            {BIVARIANT, BIVARIANT, BIVARIANT, BIVARIANT},
            {COVARIANT, CONTRAVARIANT, BIVARIANT, INVARIANT},
        }, Variance::join);
    }
}
