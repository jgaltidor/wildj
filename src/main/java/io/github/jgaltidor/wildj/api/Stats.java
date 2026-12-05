package io.github.jgaltidor.wildj.api;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The paper's statistics for analyzed sources (VarJ's {@code InferStats}),
 * split into classes (enums included) and interfaces (annotation types
 * included), and the per-item lines the experiment harness compares.
 *
 * <p>Each declaration is counted once, in its innermost top-level or member
 * type; declarations in local and anonymous classes count in the type that
 * encloses them.
 *
 * @param classes     the counts for classes
 * @param interfaces  the counts for interfaces
 * @param details     VarJ's {@code InferStats --details} lines, sorted: one
 *                    per type parameter ({@code variance <TAB> pkg.Type#T <TAB> +|-|*|o})
 *                    and one per declaration with a parameterized type
 *                    ({@code decl <TAB> id <TAB> rewritable|fixed <TAB> declared type <TAB> new type})
 * @param runningTime the analysis time in milliseconds
 */
public record Stats(Counts classes, Counts interfaces, List<String> details, long runningTime) {

    public Stats {
        details = List.copyOf(details);
    }

    /** VarJ's metrics, in the order of its JSON. */
    public enum Metric {
        totalMonoTypes("types that aren't generic"),
        totalInVar("generic types with an invariant type parameter"),
        totalCoVar("generic types with a covariant type parameter"),
        totalContraVar("generic types with a contravariant type parameter"),
        totalBiVar("generic types with a bivariant type parameter"),
        totalInVarParams("invariant type parameters"),
        totalCoVarParams("covariant type parameters"),
        totalContraVarParams("contravariant type parameters"),
        totalBiVarParams("bivariant type parameters"),
        totalUselessWildcards("wildcards the generic type's variance already gives"),
        totalWildCardActuals("wildcards in declared types"),
        totalOverSpecified("method parameters' type arguments that could be more general"),
        totalArgActuals("method parameters' type arguments"),
        totalRecVar("generic types with a recursively bounded type parameter"),
        totalRecVarParams("recursively bounded type parameters"),
        totalParamClosureSize("(always 0, as in VarJ)"),
        totalPDecls("declarations with parameterized types"),
        totalRewritablePDecls("of them, rewritable"),
        totalRewritten("of them, rewritten"),
        totalFlowsTo("declarations their values flow to, summed"),
        totalRewritableFlowsTo("the same, for the rewritable ones"),
        totalVDecls("declarations whose type's generic type is variant"),
        totalRewritableVDecls("of them, rewritable"),
        totalRewrittenVDecls("of them, rewritten");

        private final String description;

        Metric(String description) {
            this.description = description;
        }

        public String description() {
            return description;
        }
    }

    /** The counts for one category: classes or interfaces. */
    public static final class Counts {
        private final Map<Metric, Long> values = new EnumMap<>(Metric.class);

        public Counts() {
            for (Metric m : Metric.values()) {
                values.put(m, 0L);
            }
        }

        public long get(Metric m) {
            return values.get(m);
        }

        public void add(Metric m, long n) {
            values.merge(m, n, Long::sum);
        }

        /** The counts as a JSON object, in VarJ's order. */
        public String toJson() {
            return values.entrySet().stream().map(e -> "\"" + e.getKey().name() + "\":" + e.getValue())
                    .collect(Collectors.joining(",", "{", "}"));
        }
    }

    /** The count for classes and interfaces together. */
    public long total(Metric m) {
        return classes.get(m) + interfaces.get(m);
    }

    /**
     * VarJ's {@code InferStats --json} for one library: an array with one
     * object, named "Total" as VarJ names a single library's.
     */
    public String toJson() {
        return "[{\"Library\":\"Total\",\"clsStats\":" + classes.toJson() + ",\"intStats\":" + interfaces.toJson()
                + ",\"runningTime\":" + runningTime + "}]";
    }
}
