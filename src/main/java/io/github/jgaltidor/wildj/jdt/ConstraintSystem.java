package io.github.jgaltidor.wildj.jdt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jdt.core.dom.ITypeBinding;

import io.github.jgaltidor.wildj.variance.Bound;
import io.github.jgaltidor.wildj.variance.VExpr;

/**
 * Builds the constraint system for some generic types: their bounds, and
 * those of every generic type the bounds mention, transitively (VarJ
 * computes them on demand). Use it inside JDT's callbacks, while bindings
 * resolve; the result is plain {@link VExpr}s, for {@link
 * io.github.jgaltidor.wildj.variance.Solver}.
 */
final class ConstraintSystem {

    private final SignatureBounds rules;
    private final Map<VExpr.DVar, List<VExpr>> bounds = new LinkedHashMap<>();
    private final Map<String, List<VExpr.DVar>> varsByType = new HashMap<>();

    ConstraintSystem(SignatureBounds rules) {
        this.rules = rules;
    }

    /**
     * Adds a type and everything its bounds depend on.
     *
     * @return the type's variables, in type parameter order (empty if it isn't generic)
     */
    List<VExpr.DVar> addType(ITypeBinding type) {
        Deque<ITypeBinding> worklist = new ArrayDeque<>();
        worklist.add(type.getTypeDeclaration());
        while (!worklist.isEmpty()) {
            ITypeBinding generic = worklist.removeFirst();
            String name = SignatureBounds.name(generic);
            if (varsByType.containsKey(name)) {
                continue;
            }
            List<VExpr.DVar> vars = new ArrayList<>();
            for (ITypeBinding tv : generic.getTypeParameters()) {
                VExpr.DVar var = SignatureBounds.dvar(generic, tv);
                vars.add(var);
                bounds.put(var, new ArrayList<>());
            }
            varsByType.put(name, vars);
            Map<String, ITypeBinding> mentioned = new LinkedHashMap<>();
            for (Bound bound : rules.bounds(generic, mentioned)) {
                bounds.get(bound.var()).add(bound.bound());
            }
            worklist.addAll(mentioned.values());
        }
        return varsByType.get(SignatureBounds.name(type.getTypeDeclaration()));
    }

    /** Every variable added, with its bounds. */
    Map<VExpr.DVar, List<VExpr>> bounds() {
        return bounds;
    }
}
