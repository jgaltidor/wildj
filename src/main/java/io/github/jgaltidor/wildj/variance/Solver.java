package io.github.jgaltidor.wildj.variance;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.jgaltidor.wildj.api.Variance;

/**
 * Solves a constraint system: the greatest assignment of variances such that
 * each variable is at most each of its bounds (VarJ's circular
 * {@code VVar.eval()} in {@code ConstraintSystem.jrag}).
 *
 * <p>A worklist algorithm: every variable starts at {@code *} (bivariant),
 * the top of the lattice; a variable's new value is the meet of its bounds
 * evaluated with the current values; when it changes, the variables whose
 * bounds mention it are evaluated again, until nothing changes. The operators
 * are monotone, so values only go down; the lattice has three levels, so each
 * variable changes at most twice and the loop ends.
 *
 * <p>A variable with no bounds is {@code *}: its type parameter isn't used. A
 * variable mentioned in a bound but missing from the system (its type
 * couldn't be analyzed) is taken as {@code o}, the safe choice: a type
 * argument's wildcard then counts as written, with no help from the generic
 * type's own variance.
 */
public final class Solver {

    private Solver() {
    }

    /**
     * @param bounds each variable's bounds; every variable to solve for must
     *               be a key, even with no bounds
     * @return the value of every key
     */
    public static Map<VExpr.DVar, Variance> solve(Map<VExpr.DVar, List<VExpr>> bounds) {
        Map<VExpr.DVar, Variance> values = new HashMap<>();
        Map<VExpr.DVar, Set<VExpr.DVar>> dependents = new HashMap<>();
        for (Map.Entry<VExpr.DVar, List<VExpr>> entry : bounds.entrySet()) {
            values.put(entry.getKey(), Variance.BIVARIANT);
            Set<VExpr.DVar> mentioned = new HashSet<>();
            entry.getValue().forEach(e -> e.addVars(mentioned));
            for (VExpr.DVar var : mentioned) {
                dependents.computeIfAbsent(var, v -> new HashSet<>()).add(entry.getKey());
            }
        }
        Deque<VExpr.DVar> worklist = new ArrayDeque<>(bounds.keySet());
        Set<VExpr.DVar> queued = new LinkedHashSet<>(bounds.keySet());
        while (!worklist.isEmpty()) {
            VExpr.DVar var = worklist.removeFirst();
            queued.remove(var);
            Variance value = Variance.BIVARIANT;
            for (VExpr bound : bounds.get(var)) {
                value = value.meet(bound.eval(v -> values.getOrDefault(v, Variance.INVARIANT)));
                if (value == Variance.INVARIANT) {
                    break;
                }
            }
            if (value != values.get(var)) {
                values.put(var, value);
                for (VExpr.DVar dependent : dependents.getOrDefault(var, Set.of())) {
                    if (queued.add(dependent)) {
                        worklist.addLast(dependent);
                    }
                }
            }
        }
        return values;
    }
}
