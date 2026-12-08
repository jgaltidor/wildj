package io.github.jgaltidor.wildj.jdt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import org.eclipse.jdt.core.dom.IBinding;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.IVariableBinding;
import org.eclipse.jdt.core.dom.Modifier;

import io.github.jgaltidor.wildj.variance.Bound;
import io.github.jgaltidor.wildj.variance.VExpr;
import io.github.jgaltidor.wildj.variance.VExpr.DVar;
import io.github.jgaltidor.wildj.variance.VExpr.Join;
import io.github.jgaltidor.wildj.variance.VExpr.Meet;
import io.github.jgaltidor.wildj.variance.VExpr.Transform;

/**
 * The signature-only bounds on definition-site variances (VarJ's
 * {@code AnalyzeSig.jrag} and {@code varExpr} in {@code VExprJ.jrag}), as
 * pure functions of JDT bindings.
 *
 * <p>For a type parameter X of a generic type C, each occurrence of X in C's
 * signature bounds X's variance: in a supertype, a type parameter's bound, a
 * field's type (read: covariant; written too unless final), a method's return
 * type (covariant), a parameter's type (contravariant), or a generic method's
 * type parameter bound (contravariant). Static members and private members
 * used only through {@code this} are skipped. Constructors aren't analyzed.
 *
 * <p>{@link BodyBounds} extends these rules for {@code --bodies}, as VarJ's
 * {@code MethodBodyAnalysis} extends {@code OnlySigAnalysis}: a method
 * parameter's type then bounds the variances through its use-site variables
 * ({@link #parameterExpr}).
 */
public class SignatureBounds {

    private final Predicate<IBinding> isPrivateThis;

    /**
     * @param isPrivateThis whether a private field or method of a source type
     *                      is used only through {@code this} (see
     *                      {@link PrivateThisUses}); private members of binary
     *                      types are always treated so, as in VarJ
     */
    public SignatureBounds(Predicate<IBinding> isPrivateThis) {
        this.isPrivateThis = isPrivateThis;
    }

    /** The bounds on each type parameter of a generic type, sorted by origin. */
    public List<Bound> bounds(ITypeBinding genericType) {
        return bounds(genericType, new HashMap<>());
    }

    /**
     * The bounds on each type parameter of a generic type, sorted by origin;
     * adds the generic types whose variables the bounds mention to
     * {@code mentioned}, by name, so their bounds can be computed too.
     */
    public List<Bound> bounds(ITypeBinding genericType, Map<String, ITypeBinding> mentioned) {
        ITypeBinding type = genericType.getTypeDeclaration();
        List<Bound> bounds = new ArrayList<>();
        for (ITypeBinding tv : type.getTypeParameters()) {
            DVar var = dvar(type, tv);
            for (Origin o : varBounds(type, tv, mentioned)) {
                bounds.add(new Bound(var, o.bound(), o.origin()));
            }
        }
        bounds.sort(Comparator.comparing(Bound::origin).thenComparing(b -> b.bound().toString())
                .thenComparing(b -> b.var().toString()));
        return bounds;
    }

    private record Origin(VExpr bound, String origin) {
    }

    /** VarJ's {@code ClassDecl/InterfaceDecl/GenericTypeDecl.varBounds}. */
    private List<Origin> varBounds(ITypeBinding type, ITypeBinding tv, Map<String, ITypeBinding> mentioned) {
        List<Origin> bounds = new ArrayList<>();
        String name = name(type);
        int n = 0;
        for (ITypeBinding superType : superTypes(type)) {
            if (contains(superType, tv)) {
                addGenerics(superType, tv, mentioned);
                bounds.add(new Origin(varExpr(superType, tv), "varBounds(" + name + " [super type " + n++ + "])"));
            }
        }
        for (IVariableBinding field : type.getDeclaredFields()) {
            if (analyzed(type, field)) {
                bounds.addAll(fieldBounds(field, tv, name + "." + field.getName()));
                addGenerics(field.getType(), tv, mentioned);
            }
        }
        for (IMethodBinding method : type.getDeclaredMethods()) {
            if (!method.isConstructor() && !method.isSynthetic() && analyzed(type, method)) {
                bounds.addAll(methodBounds(method, tv, name + "." + method.getName(), mentioned));
            }
        }
        for (ITypeBinding member : type.getDeclaredTypes()) {
            // An inner class's signature can use the enclosing type's parameters.
            if (!Modifier.isStatic(member.getModifiers()) && !type.isInterface()) {
                bounds.addAll(varBounds(member, tv, mentioned));
            }
        }
        // Upper bounds of the class's own type parameters: covariant positions.
        ITypeBinding[] params = type.getTypeParameters();
        for (int j = 0; j < params.length; j++) {
            ITypeBinding[] typeBounds = params[j].getTypeBounds();
            for (int i = 0; i < typeBounds.length; i++) {
                if (contains(typeBounds[i], tv)) {
                    addGenerics(typeBounds[i], tv, mentioned);
                    bounds.add(new Origin(varExpr(typeBounds[i], tv),
                            "varBounds(" + name + " [type arg bound (" + j + ", " + i + ")])"));
                }
            }
        }
        return bounds;
    }

    private boolean analyzed(ITypeBinding host, IBinding member) {
        int modifiers = member.getModifiers();
        if (Modifier.isStatic(modifiers)) {
            return false;
        }
        if (Modifier.isPrivate(modifiers)) {
            return !(host.isFromSource() ? isPrivateThis.test(member) : true);
        }
        return true;
    }

    /** VarJ's {@code FieldDeclarator.varBounds}. */
    private static List<Origin> fieldBounds(IVariableBinding field, ITypeBinding tv, String name) {
        ITypeBinding t = field.getType();
        if (!contains(t, tv)) {
            return List.of();
        }
        VExpr bound = varExpr(t, tv);
        String origin = "varBounds(" + name + ")";
        if (Modifier.isFinal(field.getModifiers())) {
            return List.of(new Origin(bound, origin));
        }
        return List.of(new Origin(bound, origin), new Origin(new Transform(VExpr.CONTRAVARIANT, bound), origin));
    }

    /**
     * A method's bounds on {@code tv} (VarJ's {@code strategy.varBounds(meth,
     * tv)}), for a use of the method in a body; adds the generic types they
     * mention to {@code mentioned}.
     */
    List<VExpr> methodBounds(IMethodBinding method, ITypeBinding tv, Map<String, ITypeBinding> mentioned) {
        return methodBounds(method, tv, "", mentioned).stream().map(Origin::bound).toList();
    }

    /** VarJ's {@code MethodDecl/GenericMethodDecl.varBounds}. */
    private List<Origin> methodBounds(IMethodBinding method, ITypeBinding tv, String name,
            Map<String, ITypeBinding> mentioned) {
        addGenerics(method.getReturnType(), tv, mentioned);
        for (ITypeBinding typeParam : method.getTypeParameters()) {
            for (ITypeBinding t : typeParam.getTypeBounds()) {
                addGenerics(t, tv, mentioned);
            }
        }
        List<Origin> bounds = new ArrayList<>();
        ITypeBinding returnType = method.getReturnType();
        if (contains(returnType, tv)) {
            bounds.add(new Origin(varExpr(returnType, tv), "boundsFromReturnType(" + name + " [return])"));
        }
        ITypeBinding[] paramTypes = method.getParameterTypes();
        for (int i = 0; i < paramTypes.length; i++) {
            if (contains(paramTypes[i], tv)) {
                bounds.add(new Origin(new Transform(VExpr.CONTRAVARIANT, parameterExpr(method, i, tv, mentioned)),
                        "boundsFromArgTypes(" + name + " [arg " + i + "])"));
            }
        }
        // Upper bounds of a generic method's type parameters: contravariant positions.
        ITypeBinding[] typeParams = method.getTypeParameters();
        for (int i = 0; i < typeParams.length; i++) {
            ITypeBinding[] typeBounds = typeParams[i].getTypeBounds();
            for (int j = 0; j < typeBounds.length; j++) {
                if (contains(typeBounds[j], tv)) {
                    bounds.add(new Origin(new Transform(VExpr.CONTRAVARIANT, varExpr(typeBounds[j], tv)),
                            "varBounds(" + name + " [type arg bound (" + i + ", " + j + ")])"));
                }
            }
        }
        return bounds;
    }

    /**
     * The variance of {@code tv} in the type of a method's parameter i, which
     * contains it: {@code varExpr}. Adds the generic types the result mentions
     * to {@code mentioned}.
     */
    protected VExpr parameterExpr(IMethodBinding method, int i, ITypeBinding tv,
            Map<String, ITypeBinding> mentioned) {
        ITypeBinding t = method.getParameterTypes()[i];
        addGenerics(t, tv, mentioned);
        return varExpr(t, tv);
    }

    private static List<ITypeBinding> superTypes(ITypeBinding type) {
        List<ITypeBinding> superTypes = new ArrayList<>();
        if (type.getSuperclass() != null) {
            superTypes.add(type.getSuperclass());
        }
        superTypes.addAll(List.of(type.getInterfaces()));
        return superTypes;
    }

    /**
     * var(X; T), the variance of type variable {@code tv} in type {@code t}
     * (VarJ's {@code varExpr}). For {@code C<v1 T1, ..., vn Tn>} it's the meet,
     * over the type arguments that contain X, of
     * {@code (DVar(C, i) ⊔ vi) ⊗ var(X; Ti)}, where vi is the use-site
     * variance ({@code +} for {@code ? extends}, {@code -} for
     * {@code ? super}, {@code o} for no wildcard).
     */
    public static VExpr varExpr(ITypeBinding t, ITypeBinding tv) {
        if (t.isTypeVariable()) {
            return t.isEqualTo(tv) ? VExpr.COVARIANT : VExpr.BIVARIANT;
        }
        if (t.isArray()) {
            return new Transform(VExpr.INVARIANT, varExpr(t.getComponentType(), tv));
        }
        if (t.isWildcardType()) {
            return t.getBound() == null ? VExpr.BIVARIANT : varExpr(t.getBound(), tv);
        }
        if (t.isParameterizedType()) {
            ITypeBinding generic = t.getTypeDeclaration();
            ITypeBinding[] params = generic.getTypeParameters();
            ITypeBinding[] args = t.getTypeArguments();
            VExpr result = null;
            // (A type JDT couldn't resolve can have fewer parameters than arguments.)
            for (int i = 0; i < args.length && i < params.length; i++) {
                ITypeBinding arg = args[i];
                if (!contains(arg, tv)) {
                    continue;
                }
                VExpr useSite = !arg.isWildcardType() ? VExpr.INVARIANT
                        : arg.isUpperbound() ? VExpr.COVARIANT : VExpr.CONTRAVARIANT;
                VExpr term = new Transform(new Join(dvar(generic, params[i]), useSite), varExpr(arg, tv));
                result = result == null ? term : new Meet(result, term);
            }
            return result == null ? VExpr.BIVARIANT : result;
        }
        return VExpr.BIVARIANT;
    }

    /**
     * Adds the generic types whose variables {@code varExpr(t, tv)} mentions:
     * those of the parameterized types on the way to {@code tv}.
     */
    static void addGenerics(ITypeBinding t, ITypeBinding tv, Map<String, ITypeBinding> mentioned) {
        if (t.isArray()) {
            addGenerics(t.getComponentType(), tv, mentioned);
        } else if (t.isWildcardType() && t.getBound() != null) {
            addGenerics(t.getBound(), tv, mentioned);
        } else if (t.isParameterizedType()) {
            boolean any = false;
            for (ITypeBinding arg : t.getTypeArguments()) {
                if (contains(arg, tv)) {
                    any = true;
                    addGenerics(arg, tv, mentioned);
                }
            }
            if (any) {
                mentioned.putIfAbsent(name(t.getTypeDeclaration()), t.getTypeDeclaration());
            }
        }
    }

    /** Whether {@code tv} occurs in {@code t} (VarJ's {@code structurallyContains}). */
    public static boolean contains(ITypeBinding t, ITypeBinding tv) {
        if (t.isEqualTo(tv)) {
            return true;
        }
        if (t.isArray()) {
            return contains(t.getComponentType(), tv);
        }
        if (t.isWildcardType()) {
            return t.getBound() != null && contains(t.getBound(), tv);
        }
        if (t.isParameterizedType()) {
            for (ITypeBinding arg : t.getTypeArguments()) {
                if (contains(arg, tv)) {
                    return true;
                }
            }
        }
        return false;
    }

    static DVar dvar(ITypeBinding generic, ITypeBinding tv) {
        return new DVar(name(generic), tv.getName());
    }

    /**
     * VarJ's {@code fullName}: the qualified name, nested types separated by
     * dots; a local class is named inside its enclosing type
     * ({@code pkg.Outer.Local}), and an anonymous class is
     * {@code pkg.Outer.#Anonymous}. As in ExtendJ, primitive types are
     * {@code @primitive.int}, and an array type is its element type's simple
     * name with {@code []} per dimension ({@code Object[]}, {@code Entry[]},
     * {@code double[]}).
     */
    static String name(ITypeBinding type) {
        if (type.isArray()) {
            // ExtendJ names an array type by its element's simple name: Object[], Entry[], double[].
            return type.getElementType().getErasure().getName() + "[]".repeat(type.getDimensions());
        }
        ITypeBinding t = type.getErasure();
        if (t.isPrimitive()) {
            return "@primitive." + t.getName(); // ExtendJ's fullName for primitive types
        }
        if (t.isTypeVariable()) {
            return t.getName();
        }
        if (t.isAnonymous()) {
            return name(t.getDeclaringClass()) + ".#Anonymous";
        }
        if (t.isLocal() || t.isMember()) {
            return name(t.getDeclaringClass()) + "." + t.getName();
        }
        return t.getQualifiedName();
    }
}
