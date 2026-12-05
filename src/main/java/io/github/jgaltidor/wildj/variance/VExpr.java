package io.github.jgaltidor.wildj.variance;

import java.util.Set;
import java.util.function.Function;

import io.github.jgaltidor.wildj.api.Variance;

/**
 * A variance expression (VarJ's {@code VExpr}): a variance value, a variable,
 * or an operator applied to two expressions. {@link #toString} writes VarJ's
 * notation, such as {@code Transform(Join(DVar(java.util.List, E), +), +)}, so
 * results can be compared with VarJ's logs line by line.
 *
 * <p>No JDT here: constraint generation builds these from JDT bindings, and
 * the solver evaluates them.
 */
public sealed interface VExpr {

    Value COVARIANT = new Value(Variance.COVARIANT);
    Value CONTRAVARIANT = new Value(Variance.CONTRAVARIANT);
    Value INVARIANT = new Value(Variance.INVARIANT);
    Value BIVARIANT = new Value(Variance.BIVARIANT);

    /** The value of this expression when each variable has the value {@code values} gives it. */
    Variance eval(Function<DVar, Variance> values);

    /** Adds the variables this expression mentions to {@code vars}. */
    void addVars(Set<DVar> vars);

    /** A variance: {@code +}, {@code -}, {@code o} or {@code *}. */
    record Value(Variance variance) implements VExpr {
        @Override
        public Variance eval(Function<DVar, Variance> values) {
            return variance;
        }

        @Override
        public void addVars(Set<DVar> vars) {
        }

        @Override
        public String toString() {
            return variance.symbol();
        }
    }

    /**
     * The definition-site variance of a type parameter of a generic type
     * (VarJ's {@code DVar}), such as {@code DVar(java.util.List, E)}.
     *
     * @param type      the generic type's qualified name, nested types
     *                  separated by dots
     * @param parameter the type parameter's name
     */
    record DVar(String type, String parameter) implements VExpr {
        @Override
        public Variance eval(Function<DVar, Variance> values) {
            return values.apply(this);
        }

        @Override
        public void addVars(Set<DVar> vars) {
            vars.add(this);
        }

        @Override
        public String toString() {
            return "DVar(" + type + ", " + parameter + ")";
        }
    }

    /** {@code left ⊗ right}: the variance of a position inside a position. */
    record Transform(VExpr left, VExpr right) implements VExpr {
        @Override
        public Variance eval(Function<DVar, Variance> values) {
            return left.eval(values).transform(right.eval(values));
        }

        @Override
        public void addVars(Set<DVar> vars) {
            left.addVars(vars);
            right.addVars(vars);
        }

        @Override
        public String toString() {
            return "Transform(" + left + ", " + right + ")";
        }
    }

    /** The least upper bound (VarJ's {@code Join}). */
    record Join(VExpr left, VExpr right) implements VExpr {
        @Override
        public Variance eval(Function<DVar, Variance> values) {
            return left.eval(values).join(right.eval(values));
        }

        @Override
        public void addVars(Set<DVar> vars) {
            left.addVars(vars);
            right.addVars(vars);
        }

        @Override
        public String toString() {
            return "Join(" + left + ", " + right + ")";
        }
    }

    /** The greatest lower bound (VarJ's {@code Meet}). */
    record Meet(VExpr left, VExpr right) implements VExpr {
        @Override
        public Variance eval(Function<DVar, Variance> values) {
            return left.eval(values).meet(right.eval(values));
        }

        @Override
        public void addVars(Set<DVar> vars) {
            left.addVars(vars);
            right.addVars(vars);
        }

        @Override
        public String toString() {
            return "Meet(" + left + ", " + right + ")";
        }
    }
}
