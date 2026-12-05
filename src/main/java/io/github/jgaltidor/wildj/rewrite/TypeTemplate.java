package io.github.jgaltidor.wildj.rewrite;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.variance.VExpr.DVar;
import io.github.jgaltidor.wildj.variance.VExpr.UVar;
import io.github.jgaltidor.wildj.variance.VExpr.Var;

/**
 * A declared type's text and the structure needed to generalize it: its
 * outermost parameterized type (through array dimensions) and, for each type
 * argument, the variable for the generic type's parameter and the use-site
 * variance as written. Built from JDT's AST while bindings are live; rendered
 * once the variances are solved. No JDT here.
 *
 * <p>Only the outermost type arguments get wildcards, as in VarJ's
 * {@code ParTypeAccess.wildString}: {@code List<List<T>>} can become
 * {@code List<? extends List<T>>}, never {@code List<List<? extends T>>}.
 */
public sealed interface TypeTemplate {

    /** The type as written (VarJ's {@code prettyPrint}: arguments separated by ", "). */
    String oldText();

    /** The generalized type, with the variances {@code variances} gives. */
    String newText(Function<? super Var, Variance> variances);

    /** A type that isn't generalized: not parameterized, or raw. */
    record Fixed(String text) implements TypeTemplate {
        @Override
        public String oldText() {
            return text;
        }

        @Override
        public String newText(Function<? super Var, Variance> variances) {
            return text;
        }
    }

    /**
     * {@code base<args...>} followed by {@code dims} array dimensions.
     *
     * @param base the generic type as written, such as {@code Map.Entry}
     */
    record Parameterized(String base, List<Argument> args, int dims) implements TypeTemplate {

        public Parameterized {
            args = List.copyOf(args);
        }

        @Override
        public String oldText() {
            return base + args.stream().map(Argument::oldText).collect(Collectors.joining(", ", "<", ">"))
                    + "[]".repeat(dims);
        }

        @Override
        public String newText(Function<? super Var, Variance> variances) {
            return base + args.stream().map(a -> a.newText(variances)).collect(Collectors.joining(", ", "<", ">"))
                    + "[]".repeat(dims);
        }

        /**
         * This type, as a method parameter's with {@code --bodies}: each type
         * argument gets the parameter's use-site variable at its position.
         *
         * @param parameter the parameter's influence-graph node key
         */
        public Parameterized withUseSiteVariables(String parameter) {
            List<Argument> withVars = new java.util.ArrayList<>();
            for (int i = 0; i < args.size(); i++) {
                Argument a = args.get(i);
                withVars.add(new Argument(a.var(), a.written(), a.inner(), a.containsMethodTypeVariable(),
                        new UVar(parameter, i)));
            }
            return new Parameterized(base, withVars, dims);
        }
    }

    /**
     * A type argument.
     *
     * @param var                      the generic type's parameter at this position
     * @param written                  the use-site variance as written: {@code o}
     *                                 for no wildcard, {@code +} for {@code ? extends},
     *                                 {@code -} for {@code ? super}, {@code *} for {@code ?}
     * @param inner                    the type inside the wildcard, or the argument
     *                                 itself; null for {@code ?}
     * @param containsMethodTypeVariable whether {@code inner} mentions a generic
     *                                 method's type parameter
     * @param uvar                     the use-site variable of a method parameter's
     *                                 type argument ({@code --bodies}), or null
     */
    record Argument(DVar var, Variance written, String inner, boolean containsMethodTypeVariable, UVar uvar) {

        public Argument(DVar var, Variance written, String inner, boolean containsMethodTypeVariable) {
            this(var, written, inner, containsMethodTypeVariable, null);
        }

        /**
         * VarJ's {@code inferredUseSite}: the generic type's variance joined
         * with the use-site variance written, and with the use-site variable
         * if there is one ({@code MethodBodyAnalysis.inferredUseSite}).
         */
        public Variance inferred(Function<? super Var, Variance> variances) {
            Variance v = variances.apply(var).join(written);
            return uvar == null ? v : v.join(variances.apply(uvar));
        }

        String oldText() {
            return text(written);
        }

        /**
         * The text with the {@link #inferred} use-site variance. A {@code ?}
         * would erase a method type parameter (VarJ keeps what's written then).
         */
        String newText(Function<? super Var, Variance> variances) {
            Variance useSite = inferred(variances);
            if (useSite == Variance.BIVARIANT && containsMethodTypeVariable) {
                useSite = written;
            }
            return text(useSite);
        }

        /** VarJ's {@code inferredTypeKeepsMethodVars} for this argument. */
        boolean keepsMethodVariables(Function<? super Var, Variance> variances) {
            return !(containsMethodTypeVariable && inferred(variances) == Variance.BIVARIANT);
        }

        private String text(Variance useSite) {
            if (inner == null) {
                return "?";
            }
            return switch (useSite) {
                case BIVARIANT -> "?";
                case COVARIANT -> "? extends " + inner;
                case CONTRAVARIANT -> "? super " + inner;
                case INVARIANT -> inner;
            };
        }
    }
}
