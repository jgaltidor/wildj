package io.github.jgaltidor.wildj.jdt;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.AbstractTypeDeclaration;
import org.eclipse.jdt.core.dom.AnnotationTypeDeclaration;
import org.eclipse.jdt.core.dom.AnonymousClassDeclaration;
import org.eclipse.jdt.core.dom.ArrayType;
import org.eclipse.jdt.core.dom.CatchClause;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.EnhancedForStatement;
import org.eclipse.jdt.core.dom.EnumDeclaration;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.IVariableBinding;
import org.eclipse.jdt.core.dom.Initializer;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.NameQualifiedType;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.PrimitiveType;
import org.eclipse.jdt.core.dom.QualifiedType;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.UnionType;
import org.eclipse.jdt.core.dom.VariableDeclarationExpression;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.WildcardType;

import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.rewrite.Declaration;
import io.github.jgaltidor.wildj.rewrite.TypeTemplate;
import io.github.jgaltidor.wildj.stats.StatsFacts;
import io.github.jgaltidor.wildj.stats.TypeShape;
import io.github.jgaltidor.wildj.variance.VExpr;

/**
 * Finds the declarations whose types contain a parameterized type (VarJ's
 * {@code InfluenceNode}s with {@code isPDecl}) in a compilation unit, with
 * VarJ's IDs ({@code Details.jrag}) and their type templates. Raw types count,
 * as in VarJ (ExtendJ's raw types are parameterized types), but aren't
 * generalized.
 */
final class Declarations {

    private Declarations() {
    }

    /**
     * Adds the unit's declarations to {@code out}, and reports each generic
     * type their types use to {@code generics}, so its variances get solved.
     */
    static void scan(CompilationUnit unit, Path file, List<Declaration> out, Consumer<ITypeBinding> generics) {
        scan(unit, file, out, generics, new StatsFacts());
    }

    /**
     * {@link #scan(CompilationUnit, Path, List, Consumer)}, also adding to
     * {@code stats} the facts the stats need: the types counted, each
     * declaration's counted type and type structure, and the bounds of
     * generic methods' type parameters.
     */
    static void scan(CompilationUnit unit, Path file, List<Declaration> out, Consumer<ITypeBinding> generics,
            StatsFacts stats) {
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                addCountedType(node);
                return true;
            }

            @Override
            public boolean visit(EnumDeclaration node) {
                addCountedType(node);
                return true;
            }

            @Override
            public boolean visit(AnnotationTypeDeclaration node) {
                addCountedType(node);
                return true;
            }

            private void addCountedType(AbstractTypeDeclaration node) {
                ITypeBinding t = node.resolveBinding();
                if (t != null && isCounted(t)) {
                    List<VExpr.DVar> params = new ArrayList<>();
                    for (ITypeBinding tv : t.getTypeParameters()) {
                        params.add(SignatureBounds.dvar(t, tv));
                    }
                    stats.addType(new StatsFacts.CountedType(name(t), t.isInterface(), params));
                }
            }

            @Override
            public boolean visit(FieldDeclaration node) {
                for (Object o : node.fragments()) {
                    VariableDeclarationFragment f = (VariableDeclarationFragment) o;
                    IVariableBinding b = f.resolveBinding();
                    if (b != null) {
                        add(name(b.getDeclaringClass()) + "#" + b.getName(), InfluenceEdges.fieldKey(b),
                                node.getType(), f.getExtraDimensions(), b.getType(), f.getName());
                    }
                }
                return true;
            }

            @Override
            public boolean visit(MethodDeclaration node) {
                IMethodBinding m = node.resolveBinding();
                if (m == null) {
                    return true;
                }
                String member = memberId(m);
                for (ITypeBinding tv : node.isConstructor() ? new ITypeBinding[0] : m.getTypeParameters()) {
                    for (ITypeBinding bound : tv.getTypeBounds()) {
                        stats.addMethodTypeParameterBound(countedType(node), shape(bound, generics));
                    }
                }
                if (!node.isConstructor() && node.getReturnType2() != null) {
                    add(member + "#return", InfluenceEdges.returnKey(m), node.getReturnType2(),
                            node.getExtraDimensions(), m.getReturnType(), null);
                }
                List<?> params = node.parameters();
                for (int i = 0; i < params.size(); i++) {
                    SingleVariableDeclaration p = (SingleVariableDeclaration) params.get(i);
                    IVariableBinding b = p.resolveBinding();
                    if (b != null) {
                        addParameter(member + "#param" + i, InfluenceEdges.parameterKey(m, i), p, b,
                                !node.isConstructor());
                    }
                }
                return true;
            }

            @Override
            public boolean visit(VariableDeclarationStatement node) {
                addLocals(node.getType(), node.fragments());
                return true;
            }

            @Override
            public boolean visit(VariableDeclarationExpression node) {
                addLocals(node.getType(), node.fragments());
                return true;
            }

            @Override
            public boolean visit(EnhancedForStatement node) {
                addLocal(node.getParameter());
                return true;
            }

            @Override
            public boolean visit(CatchClause node) {
                addLocal(node.getException());
                return true;
            }

            private void addLocals(Type type, List<?> fragments) {
                for (Object o : fragments) {
                    VariableDeclarationFragment f = (VariableDeclarationFragment) o;
                    IVariableBinding b = f.resolveBinding();
                    if (b != null) {
                        add(localId(f, f.getName().getIdentifier()), InfluenceEdges.localKey(b), type,
                                f.getExtraDimensions(), b.getType(), f.getName());
                    }
                }
            }

            private void addLocal(SingleVariableDeclaration d) {
                IVariableBinding b = d.resolveBinding();
                if (b != null) {
                    addParameter(localId(d, d.getName().getIdentifier()), InfluenceEdges.localKey(b), d, b, false);
                }
            }

            private void addParameter(String id, String key, SingleVariableDeclaration d, IVariableBinding b,
                    boolean methodParameter) {
                // A varargs parameter's type is an array, but its written type (VarJ's type
                // access, and the text an edit replaces) is the element type, without the "...".
                // Its stats count its type, the array: VarJ's type() (never a variant type).
                add(id, key, d.getType(), d.getExtraDimensions(), d.isVarargs() ? b.getType().getComponentType()
                        : b.getType(), b.getType(), methodParameter, d.getName());
            }

            private String localId(ASTNode decl, String name) {
                return enclosingMemberId(decl) + "#local:" + name + "@" + unit.getLineNumber(decl.getStartPosition());
            }

            private void add(String id, String key, Type typeNode, int extraDims, ITypeBinding type,
                    SimpleName name) {
                add(id, key, typeNode, extraDims, type, type, false, name);
            }

            /** {@code name} is the variable's, or null for a return type. */
            private void add(String id, String key, Type typeNode, int extraDims, ITypeBinding type,
                    ITypeBinding declaredType, boolean methodParameter, SimpleName name) {
                if (type == null || !containsParameterizedType(type) || typeNode.isVar()) {
                    return; // a var local's type isn't written: there is nothing to rewrite
                }
                TypeTemplate template = template(typeNode, extraDims, type, generics);
                out.add(new Declaration(id, key, template, file, typeNode.getStartPosition(), typeNode.getLength(),
                        name == null ? null : name.getIdentifier(), name == null ? -1 : name.getStartPosition()));
                stats.addDecl(key, new StatsFacts.Decl(countedType(typeNode), shape(declaredType, generics),
                        methodParameter));
            }
        });
    }

    /**
     * VarJ's {@code containsParameterizedType}: parameterized or raw, through
     * arrays. A raw type counts only if the type itself is generic: JDT also
     * calls a non-generic inner class of a raw type raw
     * ({@code WeakInterner.InternReference}), ExtendJ doesn't.
     */
    static boolean containsParameterizedType(ITypeBinding t) {
        if (t.isArray()) {
            return containsParameterizedType(t.getElementType());
        }
        return t.isParameterizedType() || (t.isRawType() && t.getTypeDeclaration().isGenericType());
    }

    /**
     * Whether the stats count a type: top-level, or a member of a counted
     * type (VarJ's {@code ProgramQuery.getTypes}); not local or anonymous.
     */
    static boolean isCounted(ITypeBinding t) {
        return t.isTopLevel() || t.isMember() && t.getDeclaringClass() != null && isCounted(t.getDeclaringClass());
    }

    /**
     * The counted type a declaration is counted in: the innermost type
     * around it, or for one in a local or anonymous class, the counted type
     * that encloses the class.
     */
    static String countedType(ASTNode node) {
        ITypeBinding t = hostType(node);
        while (t != null && !isCounted(t)) {
            t = t.getDeclaringClass();
        }
        if (t == null) {
            throw new IllegalStateException("no counted type around " + node);
        }
        return name(t);
    }

    /**
     * A type's structure for the stats: its parameterized types at every
     * depth. Reports each generic type in it to {@code generics}, so its
     * variances get solved.
     */
    static TypeShape shape(ITypeBinding t, Consumer<ITypeBinding> generics) {
        if (t.isArray()) {
            return new TypeShape.Array(shape(t.getElementType(), generics));
        }
        if (t.isParameterizedType()) {
            ITypeBinding generic = t.getTypeDeclaration();
            generics.accept(generic);
            ITypeBinding[] params = generic.getTypeParameters();
            ITypeBinding[] args = t.getTypeArguments();
            List<TypeShape.Argument> shapes = new ArrayList<>();
            for (int i = 0; i < args.length && i < params.length; i++) {
                VExpr.DVar var = SignatureBounds.dvar(generic, params[i]);
                ITypeBinding a = args[i];
                if (a.isWildcardType()) {
                    ITypeBinding bound = a.getBound();
                    shapes.add(bound == null ? new TypeShape.Argument(var, Variance.BIVARIANT, TypeShape.OTHER)
                            : new TypeShape.Argument(var, a.isUpperbound() ? Variance.COVARIANT
                                    : Variance.CONTRAVARIANT, shape(bound, generics)));
                } else {
                    shapes.add(new TypeShape.Argument(var, Variance.INVARIANT, shape(a, generics)));
                }
            }
            return new TypeShape.Parameterized(shapes);
        }
        if (t.isRawType() && t.getTypeDeclaration().isGenericType()) {
            ITypeBinding generic = t.getTypeDeclaration();
            generics.accept(generic);
            List<VExpr.DVar> params = new ArrayList<>();
            for (ITypeBinding tv : generic.getTypeParameters()) {
                params.add(SignatureBounds.dvar(generic, tv));
            }
            return new TypeShape.Raw(params);
        }
        return TypeShape.OTHER;
    }

    /** pkg.Type#m(erased param types), or pkg.Type#&lt;init&gt;(...) for a constructor. */
    static String memberId(IMethodBinding m) {
        String params = java.util.Arrays.stream(m.getParameterTypes()).map(t -> name(t.getErasure()))
                .collect(Collectors.joining(",", "(", ")"));
        return name(m.getDeclaringClass()) + "#" + (m.isConstructor() ? "<init>" : m.getName()) + params;
    }

    /**
     * VarJ's {@code enclosingMemberId}: the innermost method, constructor,
     * initializer or field around a node.
     */
    static String enclosingMemberId(ASTNode node) {
        for (ASTNode n = node.getParent(); n != null; n = n.getParent()) {
            if (n instanceof MethodDeclaration m && m.resolveBinding() != null) {
                return memberId(m.resolveBinding());
            }
            if (n instanceof Initializer i) {
                ITypeBinding host = hostType(i);
                return name(host) + (Modifier.isStatic(i.getModifiers()) ? "#<static-init>" : "#<instance-init>");
            }
            if (n instanceof VariableDeclarationFragment f && f.getParent() instanceof FieldDeclaration
                    && f.resolveBinding() != null) {
                return name(f.resolveBinding().getDeclaringClass()) + "#" + f.getName().getIdentifier();
            }
            if (n instanceof AbstractTypeDeclaration || n instanceof AnonymousClassDeclaration) {
                return name(typeOf(n));
            }
        }
        return "";
    }

    private static ITypeBinding hostType(ASTNode node) {
        for (ASTNode n = node.getParent(); n != null; n = n.getParent()) {
            if (n instanceof AbstractTypeDeclaration || n instanceof AnonymousClassDeclaration) {
                return typeOf(n);
            }
        }
        throw new IllegalStateException("no enclosing type");
    }

    private static ITypeBinding typeOf(ASTNode typeDecl) {
        return typeDecl instanceof AbstractTypeDeclaration t ? t.resolveBinding()
                : ((AnonymousClassDeclaration) typeDecl).resolveBinding();
    }

    private static String name(ITypeBinding type) {
        return SignatureBounds.name(type);
    }

    /** The template for a declared type: its AST node, extra dimensions and binding. */
    static TypeTemplate template(Type node, int extraDims, ITypeBinding type, Consumer<ITypeBinding> generics) {
        int dims = extraDims;
        Type element = node;
        if (node instanceof ArrayType a) {
            dims += a.getDimensions();
            element = a.getElementType();
        }
        ITypeBinding elementType = type.isArray() ? type.getElementType() : type;
        if (element instanceof ParameterizedType p && elementType.isParameterizedType()) {
            ITypeBinding generic = elementType.getTypeDeclaration();
            generics.accept(generic);
            ITypeBinding[] params = generic.getTypeParameters();
            ITypeBinding[] argTypes = elementType.getTypeArguments();
            List<?> argNodes = p.typeArguments();
            if (elementType.isRecovered() || params.length != argNodes.size() || argTypes.length != argNodes.size()) {
                // JDT couldn't resolve the type (a missing class library or
                // dependency): nothing to generalize, and nothing to index.
                return new TypeTemplate.Fixed(print(node) + "[]".repeat(extraDims));
            }
            if (hasTypeAnnotations(p)) {
                // A replacement is printed without type annotations
                // (List<@Nullable T> would become List<? extends T>), which
                // changes the type nullness checkers see: given up
                // (docs/newer-libraries.md, "Also found").
                return new TypeTemplate.Fixed(print(node) + "[]".repeat(extraDims));
            }
            List<TypeTemplate.Argument> args = new ArrayList<>();
            for (int i = 0; i < argNodes.size(); i++) {
                args.add(argument(SignatureBounds.dvar(generic, params[i]), (Type) argNodes.get(i), argTypes[i]));
            }
            return new TypeTemplate.Parameterized(print(p.getType()), args, dims);
        }
        return new TypeTemplate.Fixed(print(node) + "[]".repeat(extraDims));
    }

    /** Whether a type annotation is written anywhere in {@code type}, as in {@code List<@Nullable T>}. */
    static boolean hasTypeAnnotations(Type type) {
        boolean[] found = {false};
        type.accept(new org.eclipse.jdt.core.dom.ASTVisitor() {
            @Override
            public void preVisit(ASTNode n) {
                if (n instanceof org.eclipse.jdt.core.dom.Annotation) {
                    found[0] = true;
                }
            }
        });
        return found[0];
    }

    private static TypeTemplate.Argument argument(io.github.jgaltidor.wildj.variance.VExpr.DVar var, Type node,
            ITypeBinding type) {
        if (node instanceof WildcardType w) {
            if (w.getBound() == null) {
                return new TypeTemplate.Argument(var, Variance.BIVARIANT, null, false);
            }
            ITypeBinding bound = type.getBound();
            return new TypeTemplate.Argument(var, w.isUpperBound() ? Variance.COVARIANT : Variance.CONTRAVARIANT,
                    print(w.getBound()), bound != null && containsMethodTypeVariable(bound));
        }
        return new TypeTemplate.Argument(var, Variance.INVARIANT, print(node), containsMethodTypeVariable(type));
    }

    /** VarJ's {@code containsMethodTypeVariable}: mentions a type parameter declared by a method. */
    static boolean containsMethodTypeVariable(ITypeBinding t) {
        if (t.isTypeVariable()) {
            return t.getDeclaringMethod() != null;
        }
        if (t.isArray()) {
            return containsMethodTypeVariable(t.getElementType());
        }
        if (t.isWildcardType()) {
            return t.getBound() != null && containsMethodTypeVariable(t.getBound());
        }
        if (t.isParameterizedType()) {
            for (ITypeBinding arg : t.getTypeArguments()) {
                if (containsMethodTypeVariable(arg)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A type as written, in VarJ's {@code prettyPrint} style: type arguments separated by ", ". */
    static String print(Type t) {
        if (t instanceof PrimitiveType p) {
            return p.getPrimitiveTypeCode().toString();
        }
        if (t instanceof SimpleType s) {
            return s.getName().getFullyQualifiedName();
        }
        if (t instanceof QualifiedType q) {
            return print(q.getQualifier()) + "." + q.getName().getIdentifier();
        }
        if (t instanceof NameQualifiedType n) {
            return n.getQualifier().getFullyQualifiedName() + "." + n.getName().getIdentifier();
        }
        if (t instanceof ParameterizedType p) {
            return print(p.getType()) + ((List<?>) p.typeArguments()).stream().map(a -> print((Type) a))
                    .collect(Collectors.joining(", ", "<", ">"));
        }
        if (t instanceof WildcardType w) {
            return w.getBound() == null ? "?" : (w.isUpperBound() ? "? extends " : "? super ") + print(w.getBound());
        }
        if (t instanceof ArrayType a) {
            return print(a.getElementType()) + "[]".repeat(a.getDimensions());
        }
        if (t instanceof UnionType u) {
            return ((List<?>) u.types()).stream().map(x -> print((Type) x)).collect(Collectors.joining(" | "));
        }
        return t.toString();
    }
}
