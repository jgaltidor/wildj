package io.github.jgaltidor.wildj.stats;

import static io.github.jgaltidor.wildj.api.Stats.Metric.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import io.github.jgaltidor.wildj.api.Stats;
import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.influence.InfluenceGraph;
import io.github.jgaltidor.wildj.rewrite.Declaration;
import io.github.jgaltidor.wildj.rewrite.Rewrites;
import io.github.jgaltidor.wildj.variance.VExpr;
import io.github.jgaltidor.wildj.variance.VExpr.DVar;
import io.github.jgaltidor.wildj.variance.VExpr.Var;

/**
 * Computes the paper's statistics (VarJ's {@code Stats.jrag} and
 * {@code ComputeStats}) and the per-item lines ({@code Details.jrag}) from
 * the analysis results. No JDT here.
 */
public final class StatsCollector {

    private StatsCollector() {
    }

    /**
     * @param facts        the counted types and the declarations' facts
     * @param declarations the declarations with parameterized types
     * @param rewrites     the rewrite check for the solution
     * @param variances    the solution
     * @param bounds       every variable's bounds (for recursive bounds)
     * @param runningTime  the analysis time in milliseconds
     */
    public static Stats collect(StatsFacts facts, List<Declaration> declarations, Rewrites rewrites,
            Function<? super Var, Variance> variances, Map<? extends Var, List<VExpr>> bounds, long runningTime) {
        Map<String, StatsFacts.CountedType> types = new LinkedHashMap<>();
        for (StatsFacts.CountedType t : facts.types()) {
            types.putIfAbsent(t.name(), t);
        }
        Stats.Counts classes = new Stats.Counts();
        Stats.Counts interfaces = new Stats.Counts();
        List<String> details = new ArrayList<>();
        RecursiveBounds recursive = new RecursiveBounds(bounds);
        InfluenceGraph.Evaluated graph = rewrites.graph();

        for (StatsFacts.CountedType t : types.values()) {
            Stats.Counts c = t.isInterface() ? interfaces : classes;
            for (TypeShape bound : facts.methodTypeParameterBounds(t.name())) {
                c.add(totalUselessWildcards, bound.uselessWildcards(variances));
                c.add(totalWildCardActuals, bound.wildcards());
            }
            if (t.parameters().isEmpty()) {
                c.add(totalMonoTypes, 1);
                continue;
            }
            Set<Variance> seen = new HashSet<>();
            boolean recursivelyBounded = false;
            for (DVar v : t.parameters()) {
                Variance variance = variances.apply(v);
                seen.add(variance);
                c.add(switch (variance) {
                    case INVARIANT -> totalInVarParams;
                    case COVARIANT -> totalCoVarParams;
                    case CONTRAVARIANT -> totalContraVarParams;
                    case BIVARIANT -> totalBiVarParams;
                }, 1);
                if (recursive.test(v)) {
                    recursivelyBounded = true;
                    c.add(totalRecVarParams, 1);
                }
                details.add("variance\t" + v.type() + "#" + v.parameter() + "\t" + variance.symbol());
            }
            c.add(totalInVar, seen.contains(Variance.INVARIANT) ? 1 : 0);
            c.add(totalCoVar, seen.contains(Variance.COVARIANT) ? 1 : 0);
            c.add(totalContraVar, seen.contains(Variance.CONTRAVARIANT) ? 1 : 0);
            c.add(totalBiVar, seen.contains(Variance.BIVARIANT) ? 1 : 0);
            c.add(totalRecVar, recursivelyBounded ? 1 : 0);
        }

        for (Declaration d : declarations) {
            StatsFacts.Decl f = facts.decl(d.node());
            StatsFacts.CountedType t = f == null ? null : types.get(f.countedIn());
            if (t == null) {
                throw new IllegalStateException("no counted type for " + d.id());
            }
            Stats.Counts c = t.isInterface() ? interfaces : classes;
            TypeShape shape = f.shape();
            c.add(totalUselessWildcards, shape.uselessWildcards(variances));
            c.add(totalWildCardActuals, shape.wildcards());
            if (f.methodParameter()) {
                c.add(totalOverSpecified, shape.overSpecified(variances));
                c.add(totalArgActuals, shape.typeActuals());
            }
            boolean rewritable = rewrites.isRewritable(d.node());
            InfluenceGraph.Node n = graph.node(d.node());
            boolean rewritten = rewritable && n != null && InfluenceGraph.mayPromoteWildcard(n, variances);
            long reached = graph.reachable(d.node()).size();
            boolean variant = shape.isVariantType(variances);
            c.add(totalPDecls, 1);
            c.add(totalRewritablePDecls, rewritable ? 1 : 0);
            c.add(totalRewritten, rewritten ? 1 : 0);
            c.add(totalFlowsTo, reached);
            c.add(totalRewritableFlowsTo, rewritable ? reached : 0);
            if (variant) {
                c.add(totalVDecls, 1);
                c.add(totalRewritableVDecls, rewritable ? 1 : 0);
                c.add(totalRewrittenVDecls, rewritten ? 1 : 0);
            }
            String oldText = d.type().oldText();
            details.add("decl\t" + d.id() + "\t" + (rewritable ? "rewritable" : "fixed") + "\t" + oldText + "\t"
                    + (rewritten ? d.type().newText(variances) : oldText));
        }
        Collections.sort(details);
        return new Stats(classes, interfaces, details, runningTime);
    }

    /**
     * VarJ's {@code isRecursivelyBounded}: whether a variable is in the
     * closure of the variables its bounds mention.
     */
    private static final class RecursiveBounds {
        private final Map<? extends Var, List<VExpr>> bounds;
        private final Map<Var, Boolean> memo = new HashMap<>();

        RecursiveBounds(Map<? extends Var, List<VExpr>> bounds) {
            this.bounds = bounds;
        }

        boolean test(Var v) {
            return memo.computeIfAbsent(v, this::reachesItself);
        }

        private boolean reachesItself(Var start) {
            Set<Var> visited = new HashSet<>();
            Deque<Var> work = new ArrayDeque<>(mentioned(start));
            while (!work.isEmpty()) {
                Var v = work.pop();
                if (v.equals(start)) {
                    return true;
                }
                if (visited.add(v)) {
                    work.addAll(mentioned(v));
                }
            }
            return false;
        }

        private Set<Var> mentioned(Var v) {
            Set<Var> vars = new java.util.LinkedHashSet<>();
            for (VExpr b : bounds.getOrDefault(v, List.of())) {
                b.addVars(vars);
            }
            return vars;
        }
    }
}
