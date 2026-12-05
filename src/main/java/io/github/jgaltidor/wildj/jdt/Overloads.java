package io.github.jgaltidor.wildj.jdt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.Modifier;

/**
 * VarJ's overload rule (unsafe rewrites 3 and 5, {@code Overloads.jrag}): a
 * parameter of an overloaded method or constructor may be generalized only if
 * every competing overload is strictly more specific than it, judged on the
 * original signatures. Then only the least specific method of an overload set
 * can change, and no call that compiled resolves to another method afterwards.
 *
 * <ul>
 * <li>A competing overload is another method with the same name that a call
 * sees together with this one: in its declaring type, in a source subtype of
 * it, or in a source type variable with an intersection bound whose members
 * include it; that isn't in its family (itself, the methods it overrides and
 * those overriding it); and that could take the same arguments (see
 * {@link #mayTakeSameArguments}). A constructor's competitors are the other
 * constructors of its class.</li>
 * <li>Strictly more specific: JLS 15.12.2.5 as ExtendJ implements it
 * ({@code moreSpecificThan}), with JDT's subtype test; between a fixed-arity
 * and a varargs method, the fixed-arity one. Where Java needs inference
 * (the less specific method is generic), only simple cases are decided
 * ({@link #fitsGeneric}); the others answer no, which keeps the parameters
 * fixed: sound, and ExtendJ can't decide most of those either.</li>
 * </ul>
 *
 * Use it inside {@code createASTs}' callbacks, once every source type is known.
 */
final class Overloads {

    private final List<ITypeBinding> sourceTypes;
    private final List<ITypeBinding> intersectionVariables;
    private final AST ast;
    private final Map<String, List<IMethodBinding>> membersCache = new HashMap<>();

    /**
     * @param sourceTypes           every class and interface declared in the
     *                              sources, including local and anonymous ones
     * @param intersectionVariables the type variables declared in the sources
     *                              with more than one bound
     * @param ast                   for the box classes of primitive types
     */
    Overloads(List<ITypeBinding> sourceTypes, List<ITypeBinding> intersectionVariables, AST ast) {
        this.sourceTypes = sourceTypes;
        this.intersectionVariables = intersectionVariables;
        this.ast = ast;
    }

    /** A competing overload that isn't strictly more specific than m, or null if there's none. */
    IMethodBinding blockingOverload(IMethodBinding m) {
        m = m.getMethodDeclaration();
        if (m.isConstructor()) {
            return constructorMayGeneralize(m);
        }
        ITypeBinding host = m.getDeclaringClass();
        List<ITypeBinding> scopes = new ArrayList<>();
        scopes.add(host);
        for (ITypeBinding t : sourceTypes) {
            if (!t.getErasure().isEqualTo(host.getErasure()) && isSubtype(t, host.getErasure())) {
                scopes.add(t);
            }
        }
        scopes.addAll(intersectionVariables);
        for (ITypeBinding scope : scopes) {
            List<IMethodBinding> members = members(scope, m.getName());
            IMethodBinding view = null;
            for (IMethodBinding c : members) {
                if (sameFamily(m, c)) {
                    view = c;
                    break;
                }
            }
            if (view == null) {
                if (scope.isTypeVariable()) {
                    continue; // this type variable doesn't see m
                }
                view = m;
            }
            for (IMethodBinding c : members) {
                if (c == view || sameFamily(m, c) || !mayTakeSameArguments(m, c)) {
                    continue;
                }
                if (!beats(c, view)) {
                    return c;
                }
            }
        }
        return null;
    }

    private IMethodBinding constructorMayGeneralize(IMethodBinding m) {
        for (IMethodBinding c : m.getDeclaringClass().getDeclaredMethods()) {
            if (!c.isConstructor() || c.isEqualTo(m) || !mayTakeSameArguments(m, c)) {
                continue;
            }
            if (!beats(c, m)) {
                return c;
            }
        }
        return null;
    }

    /**
     * The methods named {@code name} that a call on {@code scope} sees: those
     * of the type and its supertypes, as members of it (JDT substitutes the
     * type arguments of parameterized supertypes), less the overridden ones
     * and private ones of supertypes. For a type variable, its bounds' members.
     */
    private List<IMethodBinding> members(ITypeBinding scope, String name) {
        String cacheKey = scope.getKey() + "#" + name;
        List<IMethodBinding> cached = membersCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        List<IMethodBinding> all = new ArrayList<>();
        Set<String> seenTypes = new HashSet<>();
        Set<String> seenMethods = new HashSet<>();
        Deque<ITypeBinding> work = new ArrayDeque<>();
        if (scope.isTypeVariable()) {
            for (ITypeBinding b : scope.getTypeBounds()) {
                work.add(b);
            }
        } else {
            work.add(scope);
        }
        while (!work.isEmpty()) {
            ITypeBinding t = work.poll();
            if (!seenTypes.add(t.getKey())) {
                continue;
            }
            boolean inherited = !t.isEqualTo(scope);
            for (IMethodBinding mb : t.getDeclaredMethods()) {
                if (mb.isConstructor() || !mb.getName().equals(name)
                        || (inherited && Modifier.isPrivate(mb.getModifiers()))) {
                    continue;
                }
                if (seenMethods.add(mb.getKey())) {
                    all.add(mb);
                }
            }
            if (t.getSuperclass() != null) {
                work.add(t.getSuperclass());
            }
            for (ITypeBinding i : t.getInterfaces()) {
                work.add(i);
            }
        }
        List<IMethodBinding> members = new ArrayList<>();
        for (IMethodBinding a : all) {
            boolean overridden = false;
            for (IMethodBinding b : all) {
                if (b != a && !b.getDeclaringClass().isEqualTo(a.getDeclaringClass()) && b.overrides(a)) {
                    overridden = true;
                    break;
                }
            }
            if (!overridden) {
                members.add(a);
            }
        }
        membersCache.put(cacheKey, members);
        return members;
    }

    /**
     * Whether c is m (or a substituted copy of it), overrides it, or is
     * overridden by it: the same method, not an overload. (VarJ's
     * {@code inSameMethodFamily}.)
     */
    private static boolean sameFamily(IMethodBinding m, IMethodBinding c) {
        IMethodBinding cd = c.getMethodDeclaration();
        if (cd.isEqualTo(m)) {
            return true;
        }
        for (IMethodBinding o : InfluenceEdges.overridden(c)) {
            if (o.isEqualTo(m)) {
                return true;
            }
        }
        for (IMethodBinding o : InfluenceEdges.overridden(m)) {
            if (o.isEqualTo(cd)) {
                return true;
            }
        }
        return false;
    }

    /**
     * False if no call can have both methods applicable: their numbers of
     * parameters differ (and neither is varargs), or at some position before
     * any varargs parameter one parameter is primitive and the other a
     * reference type that the primitive's box class isn't a subtype of
     * (compared by erasure, which a wildcard doesn't change).
     */
    boolean mayTakeSameArguments(IMethodBinding a, IMethodBinding b) {
        ITypeBinding[] pa = a.getParameterTypes();
        ITypeBinding[] pb = b.getParameterTypes();
        if (pa.length != pb.length && !a.isVarargs() && !b.isVarargs()) {
            return false;
        }
        int fixed = Math.min(a.isVarargs() ? pa.length - 1 : pa.length, b.isVarargs() ? pb.length - 1 : pb.length);
        for (int i = 0; i < fixed; i++) {
            if (cannotTakeSameArgument(pa[i], pb[i])) {
                return false;
            }
        }
        return true;
    }

    private boolean cannotTakeSameArgument(ITypeBinding p, ITypeBinding q) {
        if (p.isPrimitive() == q.isPrimitive()) {
            return false;
        }
        ITypeBinding primitive = p.isPrimitive() ? p : q;
        ITypeBinding reference = p.isPrimitive() ? q : p;
        ITypeBinding box = box(primitive);
        if (box == null) {
            return false;
        }
        ITypeBinding target = reference.getErasure();
        Deque<ITypeBinding> work = new ArrayDeque<>();
        work.add(box);
        Set<String> seen = new HashSet<>();
        while (!work.isEmpty()) {
            ITypeBinding t = work.poll().getErasure();
            if (!seen.add(t.getKey())) {
                continue;
            }
            if (t.isEqualTo(target)) {
                return false;
            }
            if (t.getSuperclass() != null) {
                work.add(t.getSuperclass());
            }
            for (ITypeBinding i : t.getInterfaces()) {
                work.add(i);
            }
        }
        return true;
    }

    private ITypeBinding box(ITypeBinding primitive) {
        String name = switch (primitive.getName()) {
            case "boolean" -> "java.lang.Boolean";
            case "byte" -> "java.lang.Byte";
            case "char" -> "java.lang.Character";
            case "short" -> "java.lang.Short";
            case "int" -> "java.lang.Integer";
            case "long" -> "java.lang.Long";
            case "float" -> "java.lang.Float";
            case "double" -> "java.lang.Double";
            default -> null; // void
        };
        return name == null ? null : ast.resolveWellKnownType(name);
    }

    /** Whether c wins over m wherever both apply. */
    static boolean beats(IMethodBinding c, IMethodBinding m) {
        if (c.isVarargs() != m.isVarargs()) {
            return !c.isVarargs(); // the fixed-arity method is chosen first
        }
        return moreSpecific(c, m);
    }

    /** ExtendJ's {@code moreSpecificThan}: m is less specific than a, and a isn't less specific than m. */
    static boolean moreSpecific(IMethodBinding a, IMethodBinding m) {
        if (!lessSpecific(m, a)) {
            return false;
        }
        if (m.isGenericMethod()) {
            return fitsGeneric(a, m);
        }
        return !lessSpecific(a, m);
    }

    /**
     * Whether a's parameter types fit the generic method m's, for the cases
     * where Java's inference of m's type arguments (JLS 15.12.2.5, 15.12.2.7)
     * is simple: both fixed-arity, and each of m's type parameters is the
     * whole type of at most one parameter and is mentioned nowhere else, with
     * bounds that don't mention m's type parameters. Then the inferred type
     * argument is a's parameter type, which fits if it's a subtype of the
     * bounds. Otherwise no: not decided, which keeps the parameters fixed
     * (sound; ExtendJ can't decide most generic pairs either).
     */
    private static boolean fitsGeneric(IMethodBinding a, IMethodBinding m) {
        ITypeBinding[] pa = a.getParameterTypes();
        ITypeBinding[] pm = m.getParameterTypes();
        if (a.isVarargs() || m.isVarargs() || pa.length != pm.length) {
            return false;
        }
        ITypeBinding[] vars = m.getTypeParameters();
        for (ITypeBinding v : vars) {
            int wholeUses = 0;
            for (ITypeBinding p : pm) {
                if (p.isEqualTo(v)) {
                    wholeUses++;
                } else if (InfluenceEdges.mentions(p, v)) {
                    return false;
                }
            }
            if (wholeUses > 1) {
                return false;
            }
            for (ITypeBinding b : v.getTypeBounds()) {
                for (ITypeBinding w : vars) {
                    if (InfluenceEdges.mentions(b, w)) {
                        return false;
                    }
                }
            }
        }
        for (int i = 0; i < pa.length; i++) {
            ITypeBinding var = null;
            for (ITypeBinding v : vars) {
                if (pm[i].isEqualTo(v)) {
                    var = v;
                }
            }
            if (var == null) {
                if (!pa[i].isSubTypeCompatible(pm[i])) {
                    return false;
                }
            } else {
                if (pa[i].isPrimitive()) {
                    return false;
                }
                for (ITypeBinding b : var.getTypeBounds()) {
                    if (!pa[i].isSubTypeCompatible(b)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * ExtendJ's {@code lessSpecificThan}: some parameter of a isn't a subtype
     * of the corresponding parameter of b (for two varargs methods, with the
     * varargs parameters' element types filling the shorter list).
     */
    static boolean lessSpecific(IMethodBinding a, IMethodBinding b) {
        ITypeBinding[] pa = a.getParameterTypes();
        ITypeBinding[] pb = b.getParameterTypes();
        if (!a.isVarargs() || !b.isVarargs()) {
            if (pa.length != pb.length) {
                return false;
            }
            for (int i = 0; i < pa.length; i++) {
                if (!pa[i].isSubTypeCompatible(pb[i])) {
                    return true;
                }
            }
            return false;
        }
        int numA = pa.length;
        int numB = pb.length;
        int num = Math.min(numA, numB);
        for (int i = 0; i < num - 1; i++) {
            if (!pa[i].isSubTypeCompatible(pb[i])) {
                return true;
            }
        }
        ITypeBinding lastA = pa[numA - 1].getComponentType();
        ITypeBinding lastB = pb[numB - 1].getComponentType();
        if (numA <= numB) {
            for (int i = num - 1; i < numB - 1; i++) {
                if (!lastA.isSubTypeCompatible(pb[i])) {
                    return true;
                }
            }
        } else {
            for (int i = num - 1; i < numA - 1; i++) {
                if (!pa[i].isSubTypeCompatible(lastB)) {
                    return true;
                }
            }
        }
        return !lastA.isSubTypeCompatible(lastB);
    }

    static boolean isSubtype(ITypeBinding t, ITypeBinding superType) {
        Deque<ITypeBinding> types = new ArrayDeque<>();
        types.add(t);
        Set<String> seen = new LinkedHashSet<>();
        while (!types.isEmpty()) {
            ITypeBinding x = types.pop().getErasure();
            if (!seen.add(x.getKey())) {
                continue;
            }
            if (x.isEqualTo(superType)) {
                return true;
            }
            if (x.getSuperclass() != null) {
                types.add(x.getSuperclass());
            }
            for (ITypeBinding i : x.getInterfaces()) {
                types.add(i);
            }
        }
        return false;
    }
}
