package io.github.jgaltidor.wildj.jdt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.eclipse.jdt.core.dom.IBinding;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.IVariableBinding;

import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.influence.InfluenceGraph;
import io.github.jgaltidor.wildj.variance.VExpr;
import io.github.jgaltidor.wildj.variance.VExpr.DVar;
import io.github.jgaltidor.wildj.variance.VExpr.Join;
import io.github.jgaltidor.wildj.variance.VExpr.Meet;
import io.github.jgaltidor.wildj.variance.VExpr.Transform;
import io.github.jgaltidor.wildj.variance.VExpr.UVar;

/**
 * The bounds with {@code --bodies} (VarJ's {@code MethodBodyAnalysis} in
 * {@code AnalyzeMethodBody.jrag}), as functions of JDT bindings and the facts
 * collected from the method bodies ({@link BodyUses}).
 *
 * <p>Each method parameter p whose declared type {@code C<T1, ..., Tn>} is
 * parameterized has a use-site variable {@code UVar(p, i)} per type argument:
 * the most general use-site variance Ti could take, given how the method's
 * body uses p. Its bounds:
 * <ul>
 * <li>for a parameter not in the sources, the use-site variance written;
 * for one whose declared type isn't parameterized (raw, an array, a type
 * variable: possible for a parameter of an overriding or overridden method),
 * {@code o};</li>
 * <li>for each member of C used through p ({@code p.m(...)}, {@code p.f},
 * {@code for (x : p)}, {@code p.new D()}), the member's bounds on C's i-th
 * type parameter X: the method's bounds, the field's type (and its
 * contravariant transform if written), the inner class's bounds. A member
 * declared in another type (inherited) bounds it by {@code DVar(C, X)} instead,
 * which gains nothing;</li>
 * <li>a member access whose value is indexed directly, and whose type is the
 * array type argument Ti, bounds it by {@code o} (VarJ's unsafe rewrite 1);</li>
 * <li>if p's value flows to a declaration of the same generic type, the
 * written use-site variance joined with that declaration's inferred use-site
 * variance at i; to a declaration of another generic type, {@code DVar(C,
 * X)};</li>
 * <li>the same variable of the parameter at the same position in every
 * overriding and overridden method.</li>
 * </ul>
 * A source method whose overriding and overridden methods are all in the
 * sources then bounds its class's variances through these variables: a
 * parameter's type contributes {@code (DVar(C, X) ⊔ vi ⊔ UVar(p, i)) ⊗
 * var(Y; Ti)} instead of {@code (DVar(C, X) ⊔ vi) ⊗ var(Y; Ti)}, if every
 * parameter at its position in the hierarchy has a parameterized type.
 */
final class BodyBounds extends SignatureBounds {

    private final InfluenceEdges influence;
    private final InfluenceGraph graph;
    private final BodyUses uses;

    BodyBounds(Predicate<IBinding> isPrivateThis, InfluenceEdges influence, InfluenceGraph graph, BodyUses uses) {
        super(isPrivateThis);
        this.influence = influence;
        this.graph = graph;
        this.uses = uses;
    }

    /** VarJ's {@code MethodDecl.varBounds(tv, MethodBodyAnalysis)} for a parameter's type. */
    @Override
    protected VExpr parameterExpr(IMethodBinding method, int i, ITypeBinding tv,
            Map<String, ITypeBinding> mentioned) {
        IMethodBinding m = method.getMethodDeclaration();
        ITypeBinding t = m.getParameterTypes()[i];
        if (!allowsUseSiteVariables(m, i)) {
            return super.parameterExpr(method, i, tv, mentioned);
        }
        addGenerics(t, tv, mentioned);
        ITypeBinding generic = t.getTypeDeclaration();
        ITypeBinding[] params = generic.getTypeParameters();
        ITypeBinding[] args = t.getTypeArguments();
        String key = InfluenceEdges.parameterKey(m, i);
        VExpr result = null;
        // (A type JDT couldn't resolve can have fewer parameters than arguments.)
        for (int k = 0; k < args.length && k < params.length; k++) {
            ITypeBinding arg = args[k];
            if (!contains(arg, tv)) {
                continue;
            }
            ITypeBinding inner = arg.isWildcardType() ? arg.getBound() : arg;
            VExpr inferred = new Join(dvar(generic, params[k]), new Join(written(arg), new UVar(key, k)));
            VExpr term = new Transform(inferred, varExpr(inner, tv));
            result = result == null ? term : new Meet(result, term);
        }
        return result == null ? VExpr.BIVARIANT : result;
    }

    /**
     * Whether a parameter's type bounds variances through its use-site
     * variables: the method is in the sources, so are its overriding and
     * overridden methods, the parameter's type is parameterized, and so is
     * the type of the parameter at its position in each of them.
     */
    private boolean allowsUseSiteVariables(IMethodBinding m, int i) {
        if (!m.getDeclaringClass().isFromSource()
                || !InfluenceEdges.hasUseSiteVariables(m, m.getParameterTypes()[i])) {
            return false;
        }
        for (IMethodBinding r : influence.hierarchy(m)) {
            if (!r.getDeclaringClass().isFromSource()) {
                return false;
            }
            ITypeBinding[] types = r.getParameterTypes();
            if (i >= types.length || !types[i].isParameterizedType()) {
                return false;
            }
        }
        return true;
    }

    /** VarJ's {@code MethodBodyAnalysis.varBounds(UVar)}; adds the generic types they mention to {@code mentioned}. */
    List<VExpr> uvarBounds(UVar u, Map<String, ITypeBinding> mentioned) {
        InfluenceEdges.Parameter p = influence.parameter(u.parameter());
        if (p == null) {
            return List.of(VExpr.INVARIANT);
        }
        IMethodBinding m = p.method();
        ITypeBinding t = m.getParameterTypes()[p.index()];
        if (!t.isParameterizedType() || u.index() >= t.getTypeArguments().length) {
            return List.of(VExpr.INVARIANT);
        }
        ITypeBinding arg = t.getTypeArguments()[u.index()];
        if (!m.getDeclaringClass().isFromSource()) {
            return List.of(written(arg));
        }
        ITypeBinding generic = t.getTypeDeclaration();
        if (u.index() >= generic.getTypeParameters().length) {
            return List.of(VExpr.INVARIANT); // a type JDT couldn't resolve
        }
        ITypeBinding tv = generic.getTypeParameters()[u.index()];
        DVar dvar = dvar(generic, tv);
        mentioned.putIfAbsent(name(generic), generic);
        List<VExpr> bounds = new ArrayList<>();
        for (BodyUses.Use use : uses.uses(u.parameter())) {
            if (use instanceof BodyUses.Call c) {
                IMethodBinding method = c.method() != null ? c.method() : iteratorMethod(t);
                if (method == null) {
                    bounds.add(dvar);
                } else if (declaredIn(method.getDeclaringClass(), generic)) {
                    bounds.addAll(methodBounds(method, tv, mentioned));
                } else {
                    bounds.add(dvar);
                }
                if (indexesTypeArgument(c.indexed(), arg)) {
                    bounds.add(VExpr.INVARIANT);
                }
            } else if (use instanceof BodyUses.Field f) {
                bounds.addAll(fieldBounds(f.field(), f.write(), f.read(), tv, generic, dvar, mentioned));
                if (indexesTypeArgument(f.indexed(), arg)) {
                    bounds.add(VExpr.INVARIANT);
                }
            } else if (use instanceof BodyUses.Inner) {
                // VarJ uses the inner class's bounds on X when it's a member of C. An inner
                // class created through a parameter is rare; DVar(C, X) is the safe bound.
                bounds.add(dvar);
            } else if (use instanceof BodyUses.Flow fl) {
                bounds.addAll(flowBounds(fl.destination(), arg, generic, u.index(), dvar, mentioned));
            }
        }
        for (IMethodBinding r : influence.hierarchy(m)) {
            if (!r.isEqualTo(m) && p.index() < r.getParameterTypes().length) {
                bounds.add(new UVar(InfluenceEdges.parameterKey(r, p.index()), u.index()));
            }
        }
        return bounds;
    }

    /** VarJ's {@code FieldAccess.varBounds}. */
    private static List<VExpr> fieldBounds(IVariableBinding field, boolean write, boolean read, ITypeBinding tv,
            ITypeBinding generic, DVar dvar, Map<String, ITypeBinding> mentioned) {
        if (!declaredIn(field.getDeclaringClass(), generic)) {
            return List.of(dvar);
        }
        ITypeBinding t = field.getType();
        if (!contains(t, tv)) {
            return List.of();
        }
        addGenerics(t, tv, mentioned);
        VExpr bound = varExpr(t, tv);
        List<VExpr> bounds = new ArrayList<>();
        if (read) {
            bounds.add(bound);
        }
        if (write) {
            bounds.add(new Transform(VExpr.CONTRAVARIANT, bound));
        }
        return bounds;
    }

    /**
     * VarJ's {@code AssigningVar.varBounds}: p's value flows to the
     * declaration {@code destination}. For one of the same generic type, the
     * written use-site variance joined with the destination's inferred one;
     * for another parameterized type, {@code DVar(C, X)}; nothing for a raw
     * type or a type variable. For an array (p stored into an element, or
     * passed as a varargs argument), its element type's (VarJ's unsafe
     * rewrite 12).
     */
    private List<VExpr> flowBounds(String destination, ITypeBinding arg, ITypeBinding generic, int index,
            DVar dvar, Map<String, ITypeBinding> mentioned) {
        ITypeBinding destType = influence.declaredType(destination);
        if (destType != null && destType.isArray()) {
            destType = destType.getElementType();
        }
        if (destType == null || !destType.isParameterizedType()) {
            return List.of();
        }
        ITypeBinding destGeneric = destType.getTypeDeclaration();
        InfluenceGraph.Node node = graph.nodes().get(destination);
        if (!destGeneric.isEqualTo(generic) || node == null || index >= node.args().size()) {
            return List.of(dvar);
        }
        mentioned.putIfAbsent(name(destGeneric), destGeneric);
        InfluenceGraph.UseSite site = node.args().get(index);
        VExpr inferred = new Join(site.var(), new VExpr.Value(site.written()));
        if (site.uvar() != null) {
            inferred = new Join(inferred, site.uvar());
        }
        return List.of(new Join(written(arg), inferred));
    }

    /**
     * Whether an access indexed directly ({@link BodyUses.Call#indexed}) has
     * the array type argument {@code arg} as its type (VarJ's
     * {@code indexesArrayTypeArg}).
     */
    private static boolean indexesTypeArgument(ITypeBinding indexed, ITypeBinding arg) {
        return indexed != null && indexed.isEqualTo(arg);
    }

    /** Whether a member's declaring class is the generic type (VarJ's {@code inSameHostType}). */
    private static boolean declaredIn(ITypeBinding declaringClass, ITypeBinding generic) {
        return declaringClass != null && declaringClass.getTypeDeclaration().isEqualTo(generic);
    }

    /**
     * The {@code iterator()} method an enhanced {@code for} over a value of
     * type {@code t} calls: the first found in t or its supertypes, as a
     * declaration (VarJ's {@code memberMethods("iterator")}).
     */
    private static IMethodBinding iteratorMethod(ITypeBinding t) {
        Deque<ITypeBinding> types = new ArrayDeque<>();
        types.add(t);
        Set<String> seen = new HashSet<>();
        while (!types.isEmpty()) {
            ITypeBinding x = types.removeFirst();
            if (!seen.add(x.getErasure().getKey())) {
                continue;
            }
            for (IMethodBinding m : x.getDeclaredMethods()) {
                if (m.getName().equals("iterator") && m.getParameterTypes().length == 0) {
                    return m.getMethodDeclaration();
                }
            }
            if (x.getSuperclass() != null) {
                types.add(x.getSuperclass());
            }
            types.addAll(List.of(x.getInterfaces()));
        }
        return null;
    }

    /** The use-site variance written for a type argument: {@code o}, {@code +}, {@code -} or {@code *}. */
    private static VExpr.Value written(ITypeBinding arg) {
        if (!arg.isWildcardType()) {
            return VExpr.INVARIANT;
        }
        if (arg.getBound() == null) {
            return VExpr.BIVARIANT;
        }
        return new VExpr.Value(arg.isUpperbound() ? Variance.COVARIANT : Variance.CONTRAVARIANT);
    }
}
