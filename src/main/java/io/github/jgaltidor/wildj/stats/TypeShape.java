package io.github.jgaltidor.wildj.stats;

import java.util.List;
import java.util.function.Function;

import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.variance.VExpr.DVar;
import io.github.jgaltidor.wildj.variance.VExpr.Var;

/**
 * A declared type's structure, as far as the stats need it (VarJ's
 * {@code Stats.jrag}): the parameterized types in it, at every depth, with
 * their wildcards. No JDT here.
 */
public sealed interface TypeShape {

    /** A type with no parameterized type in it: primitive, a plain class, a type variable. */
    TypeShape OTHER = new Other();

    /** VarJ's {@code numWildCardActuals}: the wildcards in the type, at any depth. */
    int wildcards();

    /**
     * VarJ's {@code uselessWildCards}: wildcards that the generic type's
     * variance already gives, such as {@code ? extends} on a covariant
     * parameter. At any depth.
     */
    int uselessWildcards(Function<? super Var, Variance> variances);

    /**
     * VarJ's {@code overSpecified}: type arguments whose use-site variance is
     * less general than the generic type's variance allows. At any depth.
     */
    int overSpecified(Function<? super Var, Variance> variances);

    /** VarJ's {@code numTypeActuals}: the type arguments in the type, at any depth, wildcards not counted. */
    int typeActuals();

    /**
     * VarJ's {@code isVariantType}: the type (not an array) is a
     * parameterized or raw type whose generic type has a type parameter that
     * isn't invariant.
     */
    default boolean isVariantType(Function<? super Var, Variance> variances) {
        return false;
    }

    /** See {@link #OTHER}. */
    record Other() implements TypeShape {
        @Override
        public int wildcards() {
            return 0;
        }

        @Override
        public int uselessWildcards(Function<? super Var, Variance> variances) {
            return 0;
        }

        @Override
        public int overSpecified(Function<? super Var, Variance> variances) {
            return 0;
        }

        @Override
        public int typeActuals() {
            return 0;
        }
    }

    /** An array: the stats are its component type's. */
    record Array(TypeShape component) implements TypeShape {
        @Override
        public int wildcards() {
            return component.wildcards();
        }

        @Override
        public int uselessWildcards(Function<? super Var, Variance> variances) {
            return component.uselessWildcards(variances);
        }

        @Override
        public int overSpecified(Function<? super Var, Variance> variances) {
            return component.overSpecified(variances);
        }

        @Override
        public int typeActuals() {
            return component.typeActuals();
        }
    }

    /**
     * A raw type: no type arguments to count.
     *
     * @param parameters its generic type's parameters
     */
    record Raw(List<DVar> parameters) implements TypeShape {

        public Raw {
            parameters = List.copyOf(parameters);
        }

        @Override
        public int wildcards() {
            return 0;
        }

        @Override
        public int uselessWildcards(Function<? super Var, Variance> variances) {
            return 0;
        }

        @Override
        public int overSpecified(Function<? super Var, Variance> variances) {
            return 0;
        }

        @Override
        public int typeActuals() {
            return 0;
        }

        @Override
        public boolean isVariantType(Function<? super Var, Variance> variances) {
            return parameters.stream().anyMatch(v -> variances.apply(v) != Variance.INVARIANT);
        }
    }

    /** A parameterized type. */
    record Parameterized(List<Argument> args) implements TypeShape {

        public Parameterized {
            args = List.copyOf(args);
        }

        @Override
        public boolean isVariantType(Function<? super Var, Variance> variances) {
            return args.stream().anyMatch(a -> variances.apply(a.var()) != Variance.INVARIANT);
        }

        @Override
        public int wildcards() {
            int n = 0;
            for (Argument a : args) {
                n += (a.written() == Variance.INVARIANT ? 0 : 1) + a.inner().wildcards();
            }
            return n;
        }

        @Override
        public int uselessWildcards(Function<? super Var, Variance> variances) {
            int n = 0;
            for (Argument a : args) {
                Variance formal = variances.apply(a.var());
                if (formal != Variance.INVARIANT && a.written() != Variance.INVARIANT
                        && a.written().isAtMost(formal)) {
                    n++;
                }
                n += a.inner().uselessWildcards(variances);
            }
            return n;
        }

        @Override
        public int overSpecified(Function<? super Var, Variance> variances) {
            int n = 0;
            for (Argument a : args) {
                Variance formal = variances.apply(a.var());
                if (formal != Variance.INVARIANT && formal != a.written() && a.written().isAtMost(formal)) {
                    n++;
                }
                // VarJ doesn't look inside an unbounded wildcard (its inner type is OTHER).
                n += a.inner().overSpecified(variances);
            }
            return n;
        }

        @Override
        public int typeActuals() {
            int n = args.size();
            for (Argument a : args) {
                n += a.inner().typeActuals();
            }
            return n;
        }
    }

    /**
     * A type argument.
     *
     * @param var     the generic type's parameter at this position
     * @param written the use-site variance written: {@code o} for no
     *                wildcard, {@code +} for {@code ? extends}, {@code -}
     *                for {@code ? super}, {@code *} for {@code ?}
     * @param inner   the argument, or the wildcard's bound ({@link #OTHER}
     *                for {@code ?})
     */
    record Argument(DVar var, Variance written, TypeShape inner) {
    }
}
