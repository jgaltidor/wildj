package io.github.jgaltidor.wildj.jdt;

import java.util.ArrayDeque;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.AbstractTypeDeclaration;
import org.eclipse.jdt.core.dom.AnonymousClassDeclaration;
import org.eclipse.jdt.core.dom.ArrayAccess;
import org.eclipse.jdt.core.dom.Assignment;
import org.eclipse.jdt.core.dom.CatchClause;
import org.eclipse.jdt.core.dom.BodyDeclaration;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ConditionalExpression;
import org.eclipse.jdt.core.dom.ConstructorInvocation;
import org.eclipse.jdt.core.dom.EnhancedForStatement;
import org.eclipse.jdt.core.dom.EnumConstantDeclaration;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ExpressionMethodReference;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.IBinding;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.IVariableBinding;
import org.eclipse.jdt.core.dom.Initializer;
import org.eclipse.jdt.core.dom.InstanceofExpression;
import org.eclipse.jdt.core.dom.LambdaExpression;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.MethodReference;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.Name;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.Pattern;
import org.eclipse.jdt.core.dom.PatternInstanceofExpression;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.RecordDeclaration;
import org.eclipse.jdt.core.dom.ReturnStatement;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.SuperConstructorInvocation;
import org.eclipse.jdt.core.dom.SuperFieldAccess;
import org.eclipse.jdt.core.dom.SuperMethodInvocation;
import org.eclipse.jdt.core.dom.SwitchCase;
import org.eclipse.jdt.core.dom.SwitchExpression;
import org.eclipse.jdt.core.dom.SwitchStatement;
import org.eclipse.jdt.core.dom.ThisExpression;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.TypeParameter;
import org.eclipse.jdt.core.dom.VariableDeclarationExpression;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.YieldStatement;

import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.influence.InfluenceGraph;
import io.github.jgaltidor.wildj.influence.InfluenceGraph.Condition;
import io.github.jgaltidor.wildj.influence.InfluenceGraph.Kind;
import io.github.jgaltidor.wildj.influence.InfluenceGraph.UseSite;
import io.github.jgaltidor.wildj.rewrite.SafetyFacts;

/**
 * Builds the influence graph from JDT's AST and bindings, as VarJ's
 * {@code InfluenceAnalysis.jrag} does on ExtendJ's. Use it inside
 * {@code createASTs}' callbacks: {@link #scan} each compilation unit, then
 * {@link #finish} once all have arrived, to add the override edges (which
 * need every source type).
 *
 * <p>ExtendJ's expression trees differ from JDT's, and VarJ's rules follow
 * ExtendJ's: a qualified access {@code a.b.m(x)} is a chain of {@code Dot}
 * nodes whose "nodes affecting the type" are every variable and method
 * accessed anywhere under it, while an unqualified call {@code m(x)} is just
 * {@code m} (and its arguments, for a generic method whose return type
 * depends on them). The comments below say which ExtendJ shape each JDT case
 * stands for.
 */
final class InfluenceEdges {

    private final InfluenceGraph graph;
    private final Consumer<ITypeBinding> generics;
    /** Source parameters: variable key -> node key (VarJ's ParameterDeclaration). */
    private final Map<String, String> parameters = new HashMap<>();
    /** Catch parameters: not influence nodes in VarJ. */
    private final Set<String> catchParameters = new HashSet<>();
    /** Every source class and interface, including local and anonymous ones. */
    private final List<ITypeBinding> sourceTypes = new ArrayList<>();
    /** The source types by supertype, built once all units are scanned. */
    private SourceSubtypes subtypes;
    /** Methods whose overrides still need edges, by node key of their return. */
    private final Map<String, IMethodBinding> methods = new LinkedHashMap<>();
    private final Set<String> methodsDone = new HashSet<>();
    /** Calls to treat as unresolved, as ExtendJ leaves them (cross-checks with VarJ only). */
    private final Predicate<JdtAnalyzer.CallSite> unresolved;
    /** What the rewrite check needs besides the graph. */
    private final SafetyFacts facts = new SafetyFacts();
    /** The methods and constructors declared in the sources, for the overload rule. */
    private final List<IMethodBinding> sourceMethods = new ArrayList<>();
    /** The type variables declared in the sources with more than one bound. */
    private final List<ITypeBinding> intersectionVariables = new ArrayList<>();
    /** Give method parameters use-site variables ({@code --bodies}). */
    private final boolean bodies;
    /** Each node's declared type. */
    private final Map<String, ITypeBinding> declaredTypes = new HashMap<>();
    /** Each parameter node's method (its declaration) and position. */
    private final Map<String, Parameter> parameterNodes = new HashMap<>();
    /** {@link #hierarchy}, by method key. */
    private final Map<String, List<IMethodBinding>> hierarchies = new HashMap<>();
    private org.eclipse.jdt.core.dom.AST ast;
    /** The unit being scanned, and its file. */
    private CompilationUnit unit;
    private Path file;

    /** A method's parameter: the method's declaration, and the parameter's position. */
    record Parameter(IMethodBinding method, int index) {
    }

    InfluenceEdges(InfluenceGraph graph, Consumer<ITypeBinding> generics) {
        this(graph, generics, call -> false, false);
    }

    /**
     * @param unresolved calls to treat as ExtendJ treats a call it can't
     *                   resolve: no destination for its arguments, no edges
     *                   from its qualifier, and its method affects no type.
     *                   Only to compare with VarJ, where ExtendJ fails to
     *                   resolve some calls JDT and javac resolve.
     */
    InfluenceEdges(InfluenceGraph graph, Consumer<ITypeBinding> generics,
            Predicate<JdtAnalyzer.CallSite> unresolved, boolean bodies) {
        this.graph = graph;
        this.generics = generics;
        this.unresolved = unresolved;
        this.bodies = bodies;
    }

    /** A node's declared type, or null for a node not added. */
    ITypeBinding declaredType(String key) {
        return declaredTypes.get(key);
    }

    /** A parameter node's method and position, or null if the key isn't a parameter's. */
    Parameter parameter(String key) {
        return parameterNodes.get(key);
    }

    /**
     * Whether a method parameter gets use-site variables: with
     * {@code --bodies}, a parameter of a method (not a constructor) whose
     * declared type is parameterized (VarJ's {@code collectAnalysisRoots} and
     * {@code isMethodParamType}: not an array of one).
     */
    static boolean hasUseSiteVariables(IMethodBinding m, ITypeBinding declared) {
        return !m.isConstructor() && declared.isParameterizedType();
    }

    /**
     * Whether a call is one to treat as unresolved. VarJ's oracle gives the
     * line of the call's name, or of an enclosing node when ExtendJ gave the
     * call no position, so each of those lines is tried.
     */
    private boolean isUnresolved(ASTNode call, ASTNode name, String methodName) {
        Set<Integer> lines = new LinkedHashSet<>();
        lines.add(unit.getLineNumber(name.getStartPosition()));
        for (ASTNode p = call; p != null; p = p.getParent()) {
            lines.add(unit.getLineNumber(p.getStartPosition()));
            if (p instanceof org.eclipse.jdt.core.dom.Statement || p instanceof BodyDeclaration) {
                break;
            }
        }
        for (int line : lines) {
            if (unresolved.test(new JdtAnalyzer.CallSite(file, line, methodName))) {
                return true;
            }
        }
        return false;
    }

    /** The facts for the rewrite check; complete after {@link #finish}. */
    SafetyFacts facts() {
        return facts;
    }

    /**
     * Whether a call has no method: JDT couldn't resolve it, it's one to
     * treat as unresolved, or it creates an anonymous class whose superclass
     * constructor can't be found ({@link #calledConstructor}).
     */
    private boolean callFails(ASTNode call) {
        IMethodBinding m = binding(call);
        return m == null || m.isRecovered() || isUnresolved(call) || calledConstructor(m) == null;
    }

    /**
     * The method or constructor whose parameters a call's arguments go to.
     * For {@code new C(x) { ... }} and an enum constant with a class body,
     * JDT gives the anonymous class's constructor, which has no declaration
     * in the source: it passes its parameters, in order, to the constructor
     * of {@code C} with the same parameter types (JLS 15.9.5.1), which is
     * returned instead, or null if no constructor of {@code C} has them (a
     * generic one, whose type arguments the anonymous one has inferred).
     * VarJ's unsafe rewrites 17 and 18: the arguments flowed nowhere.
     */
    static IMethodBinding calledConstructor(IMethodBinding m) {
        if (m == null || !m.isConstructor() || !m.getDeclaringClass().isAnonymous()) {
            return m;
        }
        ITypeBinding superclass = m.getDeclaringClass().getSuperclass();
        if (superclass == null) {
            return null;
        }
        for (IMethodBinding c : superclass.getDeclaredMethods()) {
            if (c.isConstructor() && sameParameterTypes(c, m)) {
                return c;
            }
        }
        return null;
    }

    private static boolean sameParameterTypes(IMethodBinding a, IMethodBinding b) {
        ITypeBinding[] x = a.getParameterTypes();
        ITypeBinding[] y = b.getParameterTypes();
        if (x.length != y.length) {
            return false;
        }
        for (int i = 0; i < x.length; i++) {
            if (!x[i].isEqualTo(y[i])) {
                return false;
            }
        }
        return true;
    }

    private boolean isUnresolved(ASTNode call) {
        if (call instanceof MethodInvocation mi) {
            return isUnresolved(mi, mi.getName(), mi.getName().getIdentifier());
        }
        if (call instanceof SuperMethodInvocation mi) {
            return isUnresolved(mi, mi.getName(), mi.getName().getIdentifier());
        }
        return isUnresolved(call, call, "new");
    }

    // ---- node keys ----

    static String returnKey(IMethodBinding m) {
        return "M:" + m.getMethodDeclaration().getKey();
    }

    static String parameterKey(IMethodBinding m, int i) {
        return "P:" + m.getMethodDeclaration().getKey() + "#" + i;
    }

    static String fieldKey(IVariableBinding f) {
        return "F:" + f.getVariableDeclaration().getKey();
    }

    static String localKey(IVariableBinding v) {
        return "L:" + v.getVariableDeclaration().getKey();
    }

    /** The node of a variable (VarJ's {@code asInfluenceNode}), or null: enum constants, catch parameters. */
    String variableKey(IVariableBinding v) {
        v = v.getVariableDeclaration();
        if (v.isEnumConstant()) {
            return null;
        }
        if (v.isField()) {
            if (v.getDeclaringClass() == null) {
                return null; // an array's length
            }
            ensureField(v);
            return fieldKey(v);
        }
        String p = parameters.get(v.getKey());
        if (p != null) {
            return p;
        }
        if (catchParameters.contains(v.getKey()) || v.isParameter()) {
            return null; // catch parameters; lambda parameters (Java 8+, not handled yet)
        }
        return localKey(v);
    }

    // ---- nodes ----

    private InfluenceGraph.Node node(String key, String id, Kind kind, boolean fromSource, ITypeBinding type) {
        return node(key, id, kind, fromSource, type, false);
    }

    /** @param uvars whether the type arguments get use-site variables (a method parameter with {@code --bodies}) */
    private InfluenceGraph.Node node(String key, String id, Kind kind, boolean fromSource, ITypeBinding type,
            boolean uvars) {
        declaredTypes.put(key, type);
        boolean array = type.isArray();
        ITypeBinding e = array ? type.getElementType() : type;
        boolean raw = e.isRawType() && e.getTypeDeclaration().isGenericType();
        List<UseSite> args = new ArrayList<>();
        if (e.isParameterizedType() || raw) {
            ITypeBinding generic = e.getTypeDeclaration();
            generics.accept(generic);
            ITypeBinding[] params = generic.getTypeParameters();
            ITypeBinding[] actuals = e.isParameterizedType() ? e.getTypeArguments() : new ITypeBinding[0];
            for (int i = 0; i < params.length; i++) {
                Variance written = Variance.INVARIANT;
                if (i < actuals.length && actuals[i].isWildcardType()) {
                    written = actuals[i].getBound() == null ? Variance.BIVARIANT
                            : actuals[i].isUpperbound() ? Variance.COVARIANT : Variance.CONTRAVARIANT;
                }
                args.add(new UseSite(SignatureBounds.dvar(generic, params[i]), written,
                        uvars ? new io.github.jgaltidor.wildj.variance.VExpr.UVar(key, i) : null));
            }
        }
        return new InfluenceGraph.Node(key, fromSource ? id : "binary:" + id, kind, fromSource, array,
                e.isTypeVariable(), e.isParameterizedType(), raw, args);
    }

    /** A method's return and parameter nodes, from its binding; its overrides get edges in {@link #finish}. */
    private void ensureMethod(IMethodBinding m) {
        m = m.getMethodDeclaration();
        String key = returnKey(m);
        if (m.isConstructor()) {
            key = "C:" + m.getKey(); // constructors have no return node
        } else if (!graph.hasNode(key)) {
            graph.addNode(node(key, Declarations.memberId(m) + "#return", Kind.RETURN, isFromSource(m),
                    m.getReturnType()));
        }
        ITypeBinding[] params = m.getParameterTypes();
        for (int i = 0; i < params.length; i++) {
            String p = parameterKey(m, i);
            if (!graph.hasNode(p)) {
                parameterNodes.put(p, new Parameter(m, i));
                graph.addNode(node(p, Declarations.memberId(m) + "#param" + i, Kind.PARAMETER, isFromSource(m),
                        params[i], bodies && hasUseSiteVariables(m, params[i])));
            }
        }
        if (!m.isConstructor()) {
            methods.putIfAbsent(key, m);
        }
    }

    private void ensureField(IVariableBinding f) {
        String key = fieldKey(f);
        if (!graph.hasNode(key)) {
            graph.addNode(node(key, SignatureBounds.name(f.getDeclaringClass()) + "#" + f.getName(), Kind.FIELD,
                    f.getDeclaringClass().isFromSource(), f.getType()));
        }
    }

    private static boolean isFromSource(IMethodBinding m) {
        return m.getDeclaringClass().isFromSource();
    }

    // ---- scanning a unit ----

    /** Adds the unit's nodes, and the edges from its expressions. */
    void scan(CompilationUnit unit, Path file) {
        this.unit = unit;
        this.file = file;
        if (ast == null) {
            ast = unit.getAST();
        }
        if (hasSyntaxErrors(unit)) {
            fixAll(unit);
        }
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodDeclaration node) {
                IMethodBinding m = node.resolveBinding();
                if (m != null) {
                    ensureMethod(m);
                    sourceMethods.add(m);
                    signatureFacts(m);
                    List<?> params = node.parameters();
                    for (int i = 0; i < params.size(); i++) {
                        IVariableBinding v = ((SingleVariableDeclaration) params.get(i)).resolveBinding();
                        if (v != null) {
                            parameters.put(v.getKey(), parameterKey(m, i));
                        }
                    }
                    if (node.isCompactConstructor() && node.getParent() instanceof RecordDeclaration r) {
                        compactParameters(node, r, m);
                    }
                }
                return true;
            }

            @Override
            public boolean visit(TypeParameter node) {
                ITypeBinding t = node.resolveBinding();
                if (t != null && node.typeBounds().size() > 1) {
                    intersectionVariables.add(t);
                }
                return true;
            }

            @Override
            public boolean visit(CatchClause node) {
                IVariableBinding v = node.getException().resolveBinding();
                if (v != null) {
                    catchParameters.add(v.getKey());
                }
                return true;
            }

            @Override
            public boolean visit(VariableDeclarationStatement node) {
                locals(node.fragments());
                return true;
            }

            @Override
            public boolean visit(VariableDeclarationExpression node) {
                locals(node.fragments());
                return true;
            }

            @Override
            public boolean visit(EnhancedForStatement node) {
                local(node.getParameter(), node.getParameter().resolveBinding());
                return true;
            }

            @Override
            public boolean visit(TypeDeclaration node) {
                addType(node.resolveBinding());
                return true;
            }

            @Override
            public boolean visit(org.eclipse.jdt.core.dom.EnumDeclaration node) {
                addType(node.resolveBinding());
                return true;
            }

            @Override
            public boolean visit(RecordDeclaration node) {
                addType(node.resolveBinding());
                return true;
            }

            @Override
            public boolean visit(AnonymousClassDeclaration node) {
                addType(node.resolveBinding()); // also an enum constant's body
                return true;
            }

            @Override
            public boolean visit(FieldDeclaration node) {
                List<String> keys = new ArrayList<>();
                for (Object o : node.fragments()) {
                    IVariableBinding f = ((VariableDeclarationFragment) o).resolveBinding();
                    if (f != null) {
                        ensureField(f);
                        keys.add(fieldKey(f));
                    }
                }
                declaredTogether(keys);
                return true;
            }

            private void addType(ITypeBinding t) {
                if (t != null) {
                    sourceTypes.add(t);
                }
            }

            private void locals(List<?> fragments) {
                List<String> keys = new ArrayList<>();
                for (Object o : fragments) {
                    VariableDeclarationFragment f = (VariableDeclarationFragment) o;
                    IVariableBinding v = f.resolveBinding();
                    local(f, v);
                    if (v != null) {
                        keys.add(localKey(v));
                    }
                }
                declaredTogether(keys);
            }

            private void local(ASTNode decl, IVariableBinding v) {
                if (v != null && !graph.hasNode(localKey(v))) {
                    String name = v.getName();
                    String id = Declarations.enclosingMemberId(decl) + "#local:" + name + "@"
                            + unit.getLineNumber(decl.getStartPosition());
                    graph.addNode(node(localKey(v), id, Kind.LOCAL, true, v.getType()));
                }
            }
        });
        Map<ASTNode, Set<String>> accessedMemo = new IdentityHashMap<>();
        unit.accept(new ASTVisitor() {
            @Override
            public void preVisit(ASTNode node) {
                if (node instanceof Expression e && !inAnnotation(e)) {
                    String dest = destination(e);
                    if (dest != null) {
                        for (String x : nodesAffectingType(e, accessedMemo)) {
                            graph.addEdge(x, dest, Condition.BOTH_USEFUL);
                        }
                    }
                }
                if (node instanceof MethodInvocation mi) {
                    qualifiedCall(mi);
                    if (!inAnnotation(mi)) {
                        nestedInference(mi);
                    }
                }
                if (node instanceof ConditionalExpression c && !inAnnotation(c)) {
                    affectsType(c.getThenExpression(), facts::addConditionalBranch, accessedMemo);
                    affectsType(c.getElseExpression(), facts::addConditionalBranch, accessedMemo);
                }
                if (isCall(node) && !inAnnotation(node) && callFails(node)) {
                    unresolvedCall(node, accessedMemo);
                }
                if (node instanceof Assignment a) {
                    qualifiedFieldWrite(a.getLeftHandSide());
                    untrackedArrayStore(a, accessedMemo);
                }
                newerJava(node, accessedMemo);
            }
        });
    }

    /** Edges both ways between variables declared together: they share one written type. */
    private void declaredTogether(List<String> keys) {
        for (String a : keys) {
            for (String b : keys) {
                if (!a.equals(b)) {
                    graph.addEdge(a, b, Condition.DECLARED_TOGETHER);
                }
            }
        }
    }

    private static boolean isCall(ASTNode n) {
        return n instanceof MethodInvocation || n instanceof SuperMethodInvocation
                || n instanceof ClassInstanceCreation || n instanceof ConstructorInvocation
                || n instanceof SuperConstructorInvocation || n instanceof EnumConstantDeclaration;
    }

    // ---- facts for the rewrite check ----

    /**
     * The fixed declarations of a source method's signature: an instance
     * method's return whose type is a type variable (an override may have to
     * keep it; VarJ's {@code MethodDecl.rewriteCheck}); any method's or
     * constructor's parameter whose type is a type variable (VarJ's
     * {@code ParameterDeclaration.rewriteCheck}: an argument's whole type, with
     * its new wildcards, becomes the variable's type argument, so the wildcards
     * land inside the types it appears in, such as the call's result: VarJ's
     * unsafe rewrite 10, docs/nested-type-arguments.md); and a varargs
     * parameter.
     */
    private void signatureFacts(IMethodBinding m) {
        m = m.getMethodDeclaration();
        boolean instance = !m.isConstructor() && !Modifier.isStatic(m.getModifiers());
        if (instance && m.getReturnType().isTypeVariable()) {
            facts.addFixed(returnKey(m), "it's an instance method's return type, and a type variable");
        }
        ITypeBinding[] params = m.getParameterTypes();
        for (int i = 0; i < params.length; i++) {
            if (params[i].isTypeVariable()) {
                facts.addFixed(parameterKey(m, i), "its type is a type variable: an argument's new wildcards"
                        + " would land inside the types the variable appears in");
            }
        }
        if (m.isVarargs()) {
            facts.addFixed(parameterKey(m, params.length - 1), "it's a varargs parameter");
        }
    }

    /**
     * VarJ's unsafe rewrite 14 ({@code NestedInference.jrag}): the return of a
     * generic method called as an argument of a call that infers its type
     * arguments keeps its type. Java 8 infers the two calls together (JLS
     * 18.5.2), and javac can't capture a wildcard in the inner return type
     * while the type arguments are still unknown ("cannot infer
     * type-variable(s)"). This applies to Java 5–7 code too, once compiled as
     * Java 8 or later. The inner call is a poly expression (JLS 15.12: a
     * generic method called without type arguments, whose return type
     * mentions its own type parameters); the outer call, through parentheses
     * and conditional branches, is a generic method or constructor called
     * without type arguments, or a diamond. docs/nested-inference.md.
     */
    private void nestedInference(MethodInvocation mi) {
        IMethodBinding m = mi.resolveMethodBinding();
        if (m == null || m.isRecovered() || !mi.typeArguments().isEmpty()) {
            return;
        }
        IMethodBinding decl = m.getMethodDeclaration();
        if (decl.getTypeParameters().length == 0 || !mentions(decl.getReturnType(), decl.getTypeParameters())) {
            return;
        }
        ASTNode child = mi;
        ASTNode p = mi.getParent();
        while (p instanceof ParenthesizedExpression
                || p instanceof ConditionalExpression c && c.getExpression() != child) {
            child = p;
            p = p.getParent();
        }
        if (isCall(p) && arguments(p).contains(child) && infersTypeArguments(p)) {
            ensureMethod(decl);
            facts.addFixed(returnKey(decl), "a call to it is an argument of a call that infers its type"
                    + " arguments, and Java 8 infers both together");
        }
    }

    /** Whether a call infers type arguments: a generic method or constructor called without any, or a diamond. */
    private static boolean infersTypeArguments(ASTNode call) {
        if (call instanceof ClassInstanceCreation c && c.getType() instanceof ParameterizedType t
                && t.typeArguments().isEmpty()) {
            return true;
        }
        IMethodBinding m = binding(call);
        if (m == null || m.isRecovered() || m.isRawMethod()
                || m.getMethodDeclaration().getTypeParameters().length == 0) {
            return false;
        }
        List<?> typeArguments = List.of();
        if (call instanceof MethodInvocation x) {
            typeArguments = x.typeArguments();
        } else if (call instanceof SuperMethodInvocation x) {
            typeArguments = x.typeArguments();
        } else if (call instanceof ClassInstanceCreation x) {
            typeArguments = x.typeArguments();
        } else if (call instanceof ConstructorInvocation x) {
            typeArguments = x.typeArguments();
        } else if (call instanceof SuperConstructorInvocation x) {
            typeArguments = x.typeArguments();
        }
        return typeArguments.isEmpty();
    }

    /** Whether a type mentions one of the given type variables, anywhere in it. */
    private static boolean mentions(ITypeBinding t, ITypeBinding[] vars) {
        if (t == null) {
            return false;
        }
        if (t.isTypeVariable()) {
            for (ITypeBinding v : vars) {
                if (v.isEqualTo(t)) {
                    return true;
                }
            }
            return false;
        }
        if (t.isArray()) {
            return mentions(t.getElementType(), vars);
        }
        if (t.isWildcardType()) {
            return mentions(t.getBound(), vars);
        }
        for (ITypeBinding a : t.getTypeArguments()) {
            if (mentions(a, vars)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds the declarations that determine an expression's type, unless the
     * type is primitive: no rewrite changes it (VarJ's {@code addBranchNodes}
     * and {@code addNodesAffectingType}).
     */
    private void affectsType(Expression e, Consumer<String> out, Map<ASTNode, Set<String>> memo) {
        ITypeBinding t = e.resolveTypeBinding();
        if (t != null && t.isPrimitive()) {
            return;
        }
        nodesAffectingType(e, memo).forEach(out);
    }

    /** The declarations that determine an unresolved call's arguments and receiver (VarJ's {@code UnresolvedCalls.jrag}). */
    private void unresolvedCall(ASTNode call, Map<ASTNode, Set<String>> memo) {
        for (Object a : arguments(call)) {
            affectsType((Expression) a, facts::addUnresolvedCall, memo);
        }
        if (call instanceof MethodInvocation mi && mi.getExpression() != null) {
            affectsType(mi.getExpression(), facts::addUnresolvedCall, memo);
        }
    }

    /**
     * A value stored into an element of an array that has no declaration
     * ({@code ((Box<T>[]) o)[i] = v}, {@code (c ? a : b)[i] = v}, or a call
     * that can't be resolved): the declarations that determine its type
     * keep their types (VarJ's unsafe rewrite 12, {@code ArrayElementStores.jrag}).
     */
    private void untrackedArrayStore(Assignment a, Map<ASTNode, Set<String>> memo) {
        if (!inAnnotation(a) && a.getLeftHandSide() instanceof ArrayAccess access
                && arrayDecl(access.getArray(), true) == null) {
            affectsType(a.getRightHandSide(), facts::addUntrackedArrayStore, memo);
        }
    }

    private static boolean inAnnotation(ASTNode n) {
        for (ASTNode p = n; p != null; p = p.getParent()) {
            if (p instanceof org.eclipse.jdt.core.dom.Annotation) {
                return true;
            }
            if (p instanceof org.eclipse.jdt.core.dom.Statement || p instanceof AbstractTypeDeclaration) {
                return false;
            }
        }
        return false;
    }

    // ---- Java 8–11 features: docs/java8-guards.md ----

    /**
     * The guards for Java 8–11 features the analysis doesn't model: the
     * declarations whose types such a feature reads keep their types, so
     * nothing that reaches them is rewritten.
     */
    private void newerJava(ASTNode node, Map<ASTNode, Set<String>> memo) {
        if (inAnnotation(node)) {
            return;
        }
        if (node instanceof LambdaExpression l) {
            lambda(l, memo);
        } else if (node instanceof MethodReference r) {
            methodReference(r, memo);
        } else if (node instanceof VariableDeclarationStatement d && d.getType().isVar()) {
            varLocals(d.fragments(), memo);
        } else if (node instanceof VariableDeclarationExpression d && d.getType().isVar()) {
            varLocals(d.fragments(), memo);
        } else if (node instanceof EnhancedForStatement f && f.getParameter().getType().isVar()) {
            String reason = "its type determines a var local's inferred type";
            fixVariable(f.getParameter().resolveBinding());
            affectsType(f.getExpression(), k -> facts.addNewerJava(k, reason), memo);
        // Java 12+ features: docs/java12-guards.md
        } else if (node instanceof PatternInstanceofExpression p) {
            typeTest(p.getLeftOperand(), memo);
        } else if (node instanceof InstanceofExpression i && !isReifiable(i.getRightOperand().resolveBinding())) {
            typeTest(i.getLeftOperand(), memo);
        } else if (node instanceof SwitchStatement s && hasPatterns(s.statements())) {
            typeTest(s.getExpression(), memo);
        } else if (node instanceof SwitchExpression s) {
            switchExpression(s, memo);
        } else if (node instanceof RecordDeclaration r) {
            record(r);
        }
    }

    // ---- Java 12+ features: docs/java12-guards.md ----

    /**
     * Rule P: the declarations that determine the type of an expression a
     * pattern tests (an {@code instanceof} with a pattern, or a {@code switch}
     * with pattern labels), or that an {@code instanceof} tests against a type
     * that isn't reifiable. Javac rejects a test that a generalized operand
     * would make unchecked, and a record pattern's inferred types come from
     * the operand's type.
     */
    private void typeTest(Expression operand, Map<ASTNode, Set<String>> memo) {
        affectsType(operand, k -> facts.addNewerJava(k, "its type determines a pattern's or type test's type"), memo);
    }

    /** Whether a {@code switch}'s labels have a pattern (Java 21). */
    private static boolean hasPatterns(List<?> statements) {
        for (Object o : statements) {
            if (o instanceof SwitchCase c) {
                for (Object e : c.expressions()) {
                    if (e instanceof Pattern) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Whether {@code t} is reifiable: a test against it is checked whatever the operand's type. */
    private static boolean isReifiable(ITypeBinding t) {
        if (t == null) {
            return false;
        }
        if (t.isArray()) {
            return isReifiable(t.getElementType());
        }
        if (t.isParameterizedType()) {
            for (ITypeBinding a : t.getTypeArguments()) {
                if (!a.isWildcardType() || a.getBound() != null) {
                    return false;
                }
            }
            return true;
        }
        return !t.isTypeVariable() && !t.isCapture() && !t.isWildcardType() && !t.isIntersectionType();
    }

    /**
     * Rule S: a switch expression, treated as a lambda is (rule L): the
     * declarations that determine its target type ({@link #fixContext}), and
     * those that determine the type of each value it yields. Javac 21 rejects
     * some switch expressions whose target type is a captured wildcard
     * ({@code out.add(switch ...)} with {@code out} a {@code List<? super T>}),
     * and the method-body analysis doesn't see a switch expression's values
     * used as a receiver. Also rule P, if it has pattern labels.
     */
    private void switchExpression(SwitchExpression s, Map<ASTNode, Set<String>> memo) {
        if (hasPatterns(s.statements())) {
            typeTest(s.getExpression(), memo);
        }
        fixContext(s, "its type determines a switch expression's target type", memo);
        Consumer<String> result = k -> facts.addNewerJava(k, "its type determines the type of a switch expression's value");
        for (Object o : s.statements()) {
            ((ASTNode) o).accept(new ASTVisitor() {
                @Override
                public boolean visit(YieldStatement y) {
                    if (y.getExpression() != null) {
                        affectsType(y.getExpression(), result, memo);
                    }
                    return true;
                }

                // A nested switch expression's, lambda's or class's values are its own.
                @Override
                public boolean visit(SwitchExpression nested) {
                    return false;
                }

                @Override
                public boolean visit(LambdaExpression nested) {
                    return false;
                }

                @Override
                public boolean visit(AnonymousClassDeclaration nested) {
                    return false;
                }

                @Override
                public boolean visit(TypeDeclaration nested) {
                    return false;
                }

                @Override
                public boolean visit(RecordDeclaration nested) {
                    return false;
                }

                @Override
                public boolean visit(org.eclipse.jdt.core.dom.EnumDeclaration nested) {
                    return false;
                }
            });
        }
    }

    /**
     * Rule R: a record's canonical constructor's parameters (implicit, compact
     * or written), its accessors' returns (implicit or written) and its
     * components' fields. They must have exactly the components' types, and
     * the implicit ones have no declaration to rewrite, so values passed to
     * them flow to a type that can't change.
     */
    private void record(RecordDeclaration r) {
        ITypeBinding t = r.resolveBinding();
        if (t == null) {
            return;
        }
        Set<String> components = new HashSet<>();
        for (Object o : r.recordComponents()) {
            components.add(((SingleVariableDeclaration) o).getName().getIdentifier());
        }
        for (IMethodBinding m : t.getDeclaredMethods()) {
            if (m.isConstructor() && m.isCanonicalConstructor()) {
                ensureMethod(m);
                for (int i = 0; i < m.getParameterTypes().length; i++) {
                    facts.addNewerJava(parameterKey(m, i), "it's a record's canonical constructor's parameter");
                }
            } else if (!m.isConstructor() && !Modifier.isStatic(m.getModifiers())
                    && m.getParameterTypes().length == 0 && components.contains(m.getName())) {
                ensureMethod(m);
                facts.addNewerJava(returnKey(m), "it's a record's accessor");
            }
        }
        for (IVariableBinding f : t.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && components.contains(f.getName())) {
                ensureField(f);
                facts.addNewerJava(fieldKey(f), "it's a record's component");
            }
        }
    }

    /**
     * A compact constructor's parameters aren't written: they're the record's
     * components, in order. Maps the bindings its body uses to their
     * parameters, so flows to and from them have edges.
     */
    private void compactParameters(MethodDeclaration node, RecordDeclaration r, IMethodBinding m) {
        List<String> names = new ArrayList<>();
        for (Object o : r.recordComponents()) {
            names.add(((SingleVariableDeclaration) o).getName().getIdentifier());
        }
        if (node.getBody() == null || names.size() != m.getParameterTypes().length) {
            return;
        }
        node.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName n) {
                if (n.resolveBinding() instanceof IVariableBinding v && v.isParameter()
                        && v.getDeclaringMethod() != null && v.getDeclaringMethod().getKey().equals(m.getKey())) {
                    int i = names.indexOf(v.getName());
                    if (i >= 0) {
                        parameters.put(v.getVariableDeclaration().getKey(), parameterKey(m, i));
                    }
                }
                return true;
            }
        });
    }

    /**
     * Rule L: a lambda's target type and its results. The declarations that
     * determine its target type ({@link #fixContext}), and those that
     * determine the type of each expression it returns.
     */
    private void lambda(LambdaExpression l, Map<ASTNode, Set<String>> memo) {
        fixContext(l, "its type determines a lambda's target type", memo);
        functionalMethods(l.resolveTypeBinding());
        Consumer<String> result = k -> facts.addNewerJava(k, "its type determines the type of a lambda's result");
        if (l.getBody() instanceof Expression e) {
            affectsType(e, result, memo);
            return;
        }
        l.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(ReturnStatement r) {
                if (r.getExpression() != null) {
                    affectsType(r.getExpression(), result, memo);
                }
                return true;
            }

            // A nested lambda's or class's returns are its own.
            @Override
            public boolean visit(LambdaExpression nested) {
                return false;
            }

            @Override
            public boolean visit(AnonymousClassDeclaration nested) {
                return false;
            }

            @Override
            public boolean visit(TypeDeclaration nested) {
                return false;
            }

            @Override
            public boolean visit(RecordDeclaration nested) {
                return false;
            }

            @Override
            public boolean visit(org.eclipse.jdt.core.dom.EnumDeclaration nested) {
                return false;
            }
        });
    }

    /**
     * Rule M: a method reference's target type ({@link #fixContext}), the
     * method or constructor it refers to (its return and parameters), and the
     * declarations that determine its qualifier's type
     * ({@code list::add}: {@code list}).
     */
    private void methodReference(MethodReference r, Map<ASTNode, Set<String>> memo) {
        fixContext(r, "its type determines a method reference's target type", memo);
        functionalMethods(r.resolveTypeBinding());
        IMethodBinding m = r.resolveMethodBinding();
        if (m != null) {
            ensureMethod(m);
            String reason = "a method reference refers to its method";
            if (!m.isConstructor()) {
                facts.addNewerJava(returnKey(m), reason);
            }
            for (int i = 0; i < m.getParameterTypes().length; i++) {
                facts.addNewerJava(parameterKey(m, i), reason);
            }
        }
        if (r instanceof ExpressionMethodReference e) {
            affectsType(e.getExpression(),
                    k -> facts.addNewerJava(k, "its type determines the method a method reference refers to"), memo);
        }
    }

    /**
     * Rule F: the parameters of the method a lambda or method reference
     * implements, its target type's function type. An implicitly typed
     * lambda's parameters take their types, an explicitly typed one's must
     * equal them, and a referenced method or constructor must accept them.
     * Every abstract method the function type merges is kept (an interface
     * can inherit one from each of several interfaces, each declared in its
     * own), and so is each component's of an intersection target. Their returns may
     * change: a result only needs to be assignable to the function type's.
     */
    private void functionalMethods(ITypeBinding target) {
        if (target == null) {
            return;
        }
        ITypeBinding[] types = target.isIntersectionType() ? target.getTypeBounds() : new ITypeBinding[] {target};
        for (ITypeBinding t : types) {
            IMethodBinding f = t.getFunctionalInterfaceMethod();
            if (f != null) {
                functionalMethods(t, f, new HashSet<>());
            }
        }
    }

    private void functionalMethods(ITypeBinding t, IMethodBinding f, Set<String> seen) {
        if (!t.isInterface() || !seen.add(t.getKey())) {
            return;
        }
        for (IMethodBinding m : t.getDeclaredMethods()) {
            // By name and arity, not signature: a wildcard-parameterized
            // target's substituted types needn't match, and keeping more is
            // sound (the only other abstract methods a functional interface
            // has are Object's, whose parameters aren't generic).
            if (Modifier.isAbstract(m.getModifiers()) && m.getName().equals(f.getName())
                    && m.getParameterTypes().length == f.getParameterTypes().length) {
                ensureMethod(m);
                for (int i = 0; i < m.getParameterTypes().length; i++) {
                    facts.addNewerJava(parameterKey(m, i), "a lambda or method reference implements its method");
                }
            }
        }
        for (ITypeBinding s : t.getInterfaces()) {
            functionalMethods(s, f, seen);
        }
    }

    /** Rule V: a {@code var} local, and the declarations that determine its initializer's type. */
    private void varLocals(List<?> fragments, Map<ASTNode, Set<String>> memo) {
        for (Object o : fragments) {
            VariableDeclarationFragment f = (VariableDeclarationFragment) o;
            fixVariable(f.resolveBinding());
            if (f.getInitializer() != null) {
                affectsType(f.getInitializer(),
                        k -> facts.addNewerJava(k, "its type determines a var local's inferred type"), memo);
            }
        }
    }

    private void fixVariable(IVariableBinding v) {
        String k = v == null ? null : variableKey(v);
        if (k != null) {
            facts.addNewerJava(k, "it's a var local: its type is inferred from its initializer");
        }
    }

    /**
     * The declarations that determine the target type of a lambda or a method
     * reference {@code e}, by its context:
     * <ul>
     * <li>a variable's initializer or an assignment's right side: the
     * variable;</li>
     * <li>a return in a method: the method's return (in a lambda, the
     * lambda's own rule covers its results);</li>
     * <li>a call's argument: the parameter, and the declarations that
     * determine the types of the call's receiver and of all its arguments,
     * which can determine the parameter's type through the receiver's type
     * arguments or the call's inference; if the call is generic, its own
     * context too.</li>
     * </ul>
     * Parentheses, conditional branches and array initializers pass the
     * context through; a cast gives the target type itself, and any other
     * context gives none.
     */
    private void fixContext(Expression e, String reason, Map<ASTNode, Set<String>> memo) {
        Consumer<String> fix = k -> {
            if (k != null) {
                facts.addNewerJava(k, reason);
            }
        };
        ASTNode child = e;
        for (ASTNode p = e.getParent(); p != null; child = p, p = p.getParent()) {
            ASTNode from = child;
            if (p instanceof ParenthesizedExpression
                    || p instanceof ConditionalExpression c && c.getExpression() != from
                    || p instanceof org.eclipse.jdt.core.dom.ArrayInitializer
                    || p instanceof org.eclipse.jdt.core.dom.ArrayCreation) {
                continue;
            }
            if (p instanceof VariableDeclarationFragment f && f.getInitializer() == from) {
                IVariableBinding v = f.resolveBinding();
                fix.accept(v == null ? null : variableKey(v));
            } else if (p instanceof Assignment a && a.getRightHandSide() == from) {
                fix.accept(destDecl(a.getLeftHandSide(), true));
            } else if (p instanceof ReturnStatement r) {
                fix.accept(returnDestination(r));
            } else if (p instanceof YieldStatement y) {
                // a switch expression's value: its context is the switch expression's
                SwitchExpression s = enclosingSwitch(y);
                if (s != null) {
                    fixContext(s, reason, memo);
                }
            } else if (isCall(p) && arguments(p).contains(from) && !callFails(p)) {
                IMethodBinding m = binding(p);
                int n = m.getParameterTypes().length;
                int i = Math.min(arguments(p).indexOf(from), n - 1);
                fix.accept(i < 0 ? null : argument(m, i, true));
                if (p instanceof MethodInvocation mi && mi.getExpression() != null) {
                    affectsType(mi.getExpression(), fix, memo);
                }
                if (p instanceof ClassInstanceCreation c && c.getExpression() != null) {
                    affectsType(c.getExpression(), fix, memo);
                }
                for (Object a : arguments(p)) {
                    affectsType((Expression) a, fix, memo);
                }
                boolean generic = m.getMethodDeclaration().getTypeParameters().length > 0
                        || p instanceof ClassInstanceCreation c && c.getType().isParameterizedType()
                                && ((org.eclipse.jdt.core.dom.ParameterizedType) c.getType())
                                        .typeArguments().isEmpty();
                if (generic && p instanceof Expression pe) {
                    fixContext(pe, reason, memo);
                }
            }
            return; // otherwise a cast, a receiver, a statement, a lambda's body: no declaration
        }
    }

    /** The switch expression a {@code yield} gives its value to, if any. */
    private static SwitchExpression enclosingSwitch(YieldStatement y) {
        for (ASTNode p = y.getParent(); p != null; p = p.getParent()) {
            if (p instanceof SwitchExpression s) {
                return s;
            }
            if (p instanceof LambdaExpression || p instanceof BodyDeclaration || p instanceof AnonymousClassDeclaration) {
                return null;
            }
        }
        return null;
    }

    private static IMethodBinding binding(ASTNode call) {
        if (call instanceof MethodInvocation mi) {
            return mi.resolveMethodBinding();
        } else if (call instanceof SuperMethodInvocation mi) {
            return mi.resolveMethodBinding();
        } else if (call instanceof ClassInstanceCreation c) {
            return c.resolveConstructorBinding();
        } else if (call instanceof ConstructorInvocation c) {
            return c.resolveConstructorBinding();
        } else if (call instanceof SuperConstructorInvocation c) {
            return c.resolveConstructorBinding();
        } else if (call instanceof EnumConstantDeclaration c) {
            return c.resolveConstructorBinding();
        }
        throw new IllegalArgumentException(call.toString());
    }

    private static List<?> arguments(ASTNode call) {
        if (call instanceof MethodInvocation mi) {
            return mi.arguments();
        } else if (call instanceof SuperMethodInvocation mi) {
            return mi.arguments();
        } else if (call instanceof ClassInstanceCreation c) {
            return c.arguments();
        } else if (call instanceof ConstructorInvocation c) {
            return c.arguments();
        } else if (call instanceof SuperConstructorInvocation c) {
            return c.arguments();
        } else if (call instanceof EnumConstantDeclaration c) {
            return c.arguments();
        }
        return List.of();
    }

    // ---- destinations: VarJ's inherited destinationNode() ----

    /**
     * Where the value of an expression flows: the nearest enclosing call
     * argument, assignment's right side, variable initializer, return or
     * enhanced {@code for} expression. Every other node passes it through,
     * including class bodies: an expression statement in an anonymous class
     * passed as an argument has that parameter as its destination, as in VarJ.
     */
    private String destination(Expression e) {
        return destination(e, false);
    }

    /**
     * {@link #destination(Expression)}; with {@code asDeclared}, a call or
     * field write through a raw type has the declared parameter or field as
     * its destination (VarJ's {@code destinationNode().sourceDecl()}, which
     * the body analysis uses).
     */
    String destination(Expression e, boolean asDeclared) {
        ASTNode child = e;
        for (ASTNode p = e.getParent(); p != null; child = p, p = p.getParent()) {
            if (p instanceof MethodInvocation mi && mi.arguments().contains(child)) {
                return isUnresolved(mi) ? null
                        : argument(mi.resolveMethodBinding(), mi.arguments().indexOf(child), asDeclared);
            }
            if (p instanceof SuperMethodInvocation mi && mi.arguments().contains(child)) {
                return isUnresolved(mi) ? null
                        : argument(mi.resolveMethodBinding(), mi.arguments().indexOf(child), asDeclared);
            }
            if (p instanceof ClassInstanceCreation c && c.arguments().contains(child)) {
                return isUnresolved(c) ? null
                        : argument(calledConstructor(c.resolveConstructorBinding()), c.arguments().indexOf(child),
                                asDeclared);
            }
            if (p instanceof ConstructorInvocation c && c.arguments().contains(child)) {
                return isUnresolved(c) ? null
                        : argument(c.resolveConstructorBinding(), c.arguments().indexOf(child), asDeclared);
            }
            if (p instanceof SuperConstructorInvocation c && c.arguments().contains(child)) {
                return isUnresolved(c) ? null
                        : argument(c.resolveConstructorBinding(), c.arguments().indexOf(child), asDeclared);
            }
            // An enum constant's arguments, ONE(x), go to the enum's constructor,
            // as new E(x)'s would (VarJ's unsafe rewrite 17).
            if (p instanceof EnumConstantDeclaration c && c.arguments().contains(child)) {
                return isUnresolved(c) ? null
                        : argument(calledConstructor(c.resolveConstructorBinding()), c.arguments().indexOf(child),
                                asDeclared);
            }
            if (p instanceof Assignment a && a.getRightHandSide() == child) {
                return destDecl(a.getLeftHandSide(), asDeclared);
            }
            if (p instanceof VariableDeclarationFragment f && f.getInitializer() == child) {
                IVariableBinding v = f.resolveBinding();
                return v == null ? null : variableKey(v);
            }
            if (p instanceof ReturnStatement r && r.getExpression() == child) {
                return returnDestination(r);
            }
            if (p instanceof EnhancedForStatement f && f.getExpression() == child) {
                IVariableBinding v = f.getParameter().resolveBinding();
                return v == null ? null : variableKey(v);
            }
        }
        return null;
    }

    /**
     * The parameter an argument is passed to: VarJ maps argument i to
     * parameter i, if there is one.
     *
     * <p>A call through a raw type of a source class passes the argument to
     * ExtendJ's erased copy of the parameter, and VarJ asks the copy whether
     * it's useful: a parameterized type erased to a raw one never is (a type
     * variable or an array still is). So such a call has no destination.
     */
    private String argument(IMethodBinding m, int i, boolean asDeclared) {
        if (m == null) {
            return null;
        }
        int n = m.getParameterTypes().length;
        if (m.isVarargs() && n > 0 && i >= n - 1) {
            // Every argument from position n-1 on is an element of the varargs
            // array (or, passed as an array, the array itself): VarJ's unsafe
            // rewrite 15.
            i = n - 1;
        }
        if (i >= n) {
            return null;
        }
        IMethodBinding decl = m.getMethodDeclaration();
        if (asDeclared) {
            ensureMethod(m);
            return parameterKey(m, i);
        }
        // (JDT also calls the class of a static method called as C.m(...) raw; ExtendJ doesn't.)
        if (m.getDeclaringClass().isRawType() && isFromSource(decl) && !Modifier.isStatic(m.getModifiers())) {
            ITypeBinding declared = decl.getParameterTypes()[i];
            if (declared.isParameterizedType()) {
                return null;
            }
        }
        ensureMethod(m);
        return parameterKey(m, i);
    }

    /** Whether JDT reported a syntax error in {@code unit}: its parser then recovers with a tree that isn't the source. */
    static boolean hasSyntaxErrors(CompilationUnit unit) {
        for (org.eclipse.jdt.core.compiler.IProblem p : unit.getProblems()) {
            if (p.isError() && (p.getID() & org.eclipse.jdt.core.compiler.IProblem.Syntax) != 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps every declaration of a unit with syntax errors, and so every one
     * that reaches it: VarJ's unsafe rewrite 16 (its parser's recovered tree
     * was rewritten). JDT recovers too.
     */
    private void fixAll(CompilationUnit unit) {
        String reason = "it's in a file with syntax errors";
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodDeclaration node) {
                IMethodBinding m = node.resolveBinding();
                if (m != null) {
                    facts.addFixed(returnKey(m), reason);
                    for (int i = 0; i < m.getParameterTypes().length; i++) {
                        facts.addFixed(parameterKey(m, i), reason);
                    }
                }
                return true;
            }

            @Override
            public boolean visit(VariableDeclarationFragment node) {
                fix(node.resolveBinding());
                return true;
            }

            @Override
            public boolean visit(SingleVariableDeclaration node) {
                fix(node.resolveBinding());
                return true;
            }

            private void fix(IVariableBinding v) {
                if (v != null) {
                    facts.addFixed(v.isField() ? fieldKey(v) : localKey(v), reason);
                }
            }
        });
    }

    /** A method's return node, if the return statement's nearest body is a method (not a constructor or initializer). */
    private String returnDestination(ReturnStatement r) {
        for (ASTNode p = r.getParent(); p != null; p = p.getParent()) {
            if (p instanceof MethodDeclaration md) {
                IMethodBinding m = md.resolveBinding();
                if (m == null || md.isConstructor()) {
                    return null;
                }
                ensureMethod(m);
                return returnKey(m);
            }
            if (p instanceof Initializer || p instanceof LambdaExpression || p instanceof AbstractTypeDeclaration
                    || p instanceof AnonymousClassDeclaration) {
                return null;
            }
        }
        return null;
    }

    /**
     * VarJ's {@code destDecl} of an assignment's left side: the variable, or
     * for an array element the indexed array's declaration (VarJ's unsafe
     * rewrite 12).
     */
    private String destDecl(Expression lhs, boolean asDeclared) {
        if (lhs instanceof ArrayAccess a) {
            return arrayDecl(a.getArray(), asDeclared);
        }
        if (!asDeclared && writesErasedField(lhs)) {
            return null;
        }
        return varDecl(lhs);
    }

    /**
     * Whether an assignment writes a source field through a raw type
     * ({@code Amount result; result._unit = unit;}). As for a call through a
     * raw type ({@link #argument}), ExtendJ's field is then the raw type's
     * erased copy, and a parameterized type erased to a raw one is never
     * useful (nor is an array of one): the assignment has no destination.
     */
    private boolean writesErasedField(Expression lhs) {
        IBinding b;
        if (lhs instanceof QualifiedName q) {
            b = q.getName().resolveBinding();
        } else if (lhs instanceof FieldAccess f) {
            b = f.getName().resolveBinding();
        } else {
            return false;
        }
        if (!(b instanceof IVariableBinding f) || !f.isField() || f.getDeclaringClass() == null) {
            return false;
        }
        IVariableBinding decl = f.getVariableDeclaration();
        return f.getDeclaringClass().isRawType() && decl.getDeclaringClass().isFromSource()
                && !Modifier.isStatic(f.getModifiers())
                && (decl.getType().isArray() ? decl.getType().getElementType() : decl.getType()).isParameterizedType();
    }

    /**
     * The declaration of an indexed array (VarJ's {@code ArrayElementStores.jrag}):
     * the variable in {@code a[i]}, {@code this.a[i]}, {@code x.a[i]},
     * {@code (a)[i]} and {@code a[i][j]}, and the method's return in
     * {@code m()[i]}; null for anything else (a cast, a conditional, a call
     * that can't be resolved). Without {@code asDeclared}, a field read
     * through a raw type has none, as in {@link #writesErasedField}.
     */
    private String arrayDecl(Expression e, boolean asDeclared) {
        if (e instanceof ArrayAccess a) {
            return arrayDecl(a.getArray(), asDeclared);
        }
        if (e instanceof ParenthesizedExpression p) {
            return arrayDecl(p.getExpression(), asDeclared);
        }
        if (e instanceof MethodInvocation || e instanceof SuperMethodInvocation) {
            IMethodBinding m = e instanceof MethodInvocation mi ? mi.resolveMethodBinding()
                    : ((SuperMethodInvocation) e).resolveMethodBinding();
            if (m == null || m.isRecovered() || isUnresolved(e)) {
                return null;
            }
            ensureMethod(m);
            return returnKey(m.getMethodDeclaration());
        }
        if (!asDeclared && writesErasedField(e)) {
            return null;
        }
        return varDecl(e);
    }

    /** ExtendJ's {@code varDecl()}: the variable a name, field access or parenthesized one of them ends in. */
    private String varDecl(Expression e) {
        IBinding b = null;
        if (e instanceof Name n) {
            b = n.resolveBinding();
        } else if (e instanceof FieldAccess f) {
            b = f.getName().resolveBinding();
        } else if (e instanceof SuperFieldAccess f) {
            b = f.getName().resolveBinding();
        } else if (e instanceof ParenthesizedExpression p) {
            return varDecl(p.getExpression());
        }
        return b instanceof IVariableBinding v ? variableKey(v) : null;
    }

    // ---- what affects an expression's type: VarJ's nodesAffectingType() ----

    private Set<String> nodesAffectingType(Expression e, Map<ASTNode, Set<String>> memo) {
        if (e instanceof MethodInvocation mi && mi.getExpression() == null) {
            // An unqualified call (ExtendJ's MethodAccess): the method, and the
            // arguments' types if a generic method's return type depends on them.
            IMethodBinding m = mi.resolveMethodBinding();
            if (m == null || isUnresolved(mi)) {
                return Set.of();
            }
            ensureMethod(m);
            Set<String> nodes = new LinkedHashSet<>();
            nodes.add(returnKey(m));
            if (returnTypeDependsOnParam(m.getMethodDeclaration())) {
                for (Object a : mi.arguments()) {
                    nodes.addAll(nodesAffectingType((Expression) a, memo));
                }
            }
            return nodes;
        }
        if (e instanceof ClassInstanceCreation c && c.getExpression() == null) {
            return Set.of(); // ExtendJ's ClassInstanceExpr
        }
        if (e instanceof SimpleName n) {
            if (n.isDeclaration() || !(n.resolveBinding() instanceof IVariableBinding v)) {
                return Set.of();
            }
            String k = variableKey(v);
            return k == null ? Set.of() : Set.of(k);
        }
        // Qualified accesses (ExtendJ's Dot chains) and every other expression:
        // all the variables and methods accessed under it.
        return accessed(e, memo);
    }

    /** VarJ's {@code accessedINodes}: every variable read and method called in the subtree. */
    private Set<String> accessed(ASTNode root, Map<ASTNode, Set<String>> memo) {
        Set<String> cached = memo.get(root);
        if (cached != null) {
            return cached;
        }
        Set<String> nodes = new LinkedHashSet<>();
        root.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName n) {
                if (!n.isDeclaration() && n.resolveBinding() instanceof IVariableBinding v) {
                    String k = variableKey(v);
                    if (k != null) {
                        nodes.add(k);
                    }
                }
                return false;
            }

            @Override
            public boolean visit(MethodInvocation mi) {
                if (!isUnresolved(mi)) {
                    method(mi.resolveMethodBinding());
                }
                return true;
            }

            @Override
            public boolean visit(SuperMethodInvocation mi) {
                if (!isUnresolved(mi)) {
                    method(mi.resolveMethodBinding());
                }
                return true;
            }

            private void method(IMethodBinding m) {
                if (m != null) {
                    ensureMethod(m);
                    nodes.add(returnKey(m));
                }
            }
        });
        memo.put(root, nodes);
        return nodes;
    }

    /**
     * VarJ's {@code returnTypeDependsOnParam}: a generic method one of whose
     * type parameters occurs in a parameter type and in the return type.
     */
    static boolean returnTypeDependsOnParam(IMethodBinding m) {
        if (m.getParameterTypes().length == 0) {
            return false;
        }
        for (ITypeBinding t : m.getTypeParameters()) {
            boolean inParam = false;
            for (ITypeBinding p : m.getParameterTypes()) {
                if (mentions(p, t)) {
                    inParam = true;
                    break;
                }
            }
            if (inParam && mentions(m.getReturnType(), t)) {
                return true;
            }
        }
        return false;
    }

    /** VarJ's {@code structurallyContains}: the type mentions the type variable anywhere. */
    static boolean mentions(ITypeBinding type, ITypeBinding var) {
        if (type == null) {
            return false;
        }
        if (type.isTypeVariable() || type.isCapture()) {
            return type.isEqualTo(var);
        }
        if (type.isArray()) {
            return mentions(type.getElementType(), var);
        }
        if (type.isWildcardType()) {
            return mentions(type.getBound(), var);
        }
        if (type.isParameterizedType()) {
            for (ITypeBinding a : type.getTypeArguments()) {
                if (mentions(a, var)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ---- calls and field writes through a qualifier ----

    /**
     * A call {@code q.m(...)} to an instance method, where {@code q} is the
     * access just before {@code m} in its chain: an edge from {@code q}'s node
     * to each of {@code m}'s parameters. As in ExtendJ, only the last access of
     * a chain has a qualifier ({@code a.m().n()}: {@code n}'s is {@code m}).
     */
    private void qualifiedCall(MethodInvocation mi) {
        if (mi.getExpression() == null || !lastInChain(mi)) {
            return;
        }
        IMethodBinding m = mi.resolveMethodBinding();
        if (m == null || Modifier.isStatic(m.getModifiers()) || isUnresolved(mi)) {
            return;
        }
        String q = referred(mi.getExpression());
        if (q == null) {
            return;
        }
        ensureMethod(m);
        for (int i = 0; i < m.getParameterTypes().length; i++) {
            graph.addEdge(q, parameterKey(m, i), Condition.FROM_USEFUL_TO_PROMOTABLE);
        }
    }

    /** A write {@code q.f = ...} to an instance field: an edge from {@code q}'s node to {@code f}'s. */
    private void qualifiedFieldWrite(Expression lhs) {
        Expression qualifier;
        IBinding b;
        if (lhs instanceof QualifiedName q) {
            qualifier = q.getQualifier();
            b = q.getName().resolveBinding();
        } else if (lhs instanceof FieldAccess f) {
            qualifier = f.getExpression();
            b = f.getName().resolveBinding();
        } else {
            return;
        }
        if (!(b instanceof IVariableBinding f) || !f.isField() || Modifier.isStatic(f.getModifiers())) {
            return;
        }
        String q = referred(qualifier);
        String target = variableKey(f);
        if (q != null && target != null) {
            graph.addEdge(q, target, Condition.FROM_USEFUL_TO_PROMOTABLE);
        }
    }

    /** Whether a call ends its access chain (no {@code .x}, {@code .m()} or {@code [i]} follows it). */
    private static boolean lastInChain(Expression e) {
        ASTNode p = e.getParent();
        return !(p instanceof MethodInvocation mi && mi.getExpression() == e)
                && !(p instanceof FieldAccess f && f.getExpression() == e)
                && !(p instanceof ArrayAccess a && a.getArray() == e)
                && !(p instanceof ClassInstanceCreation c && c.getExpression() == e);
    }

    /** ExtendJ's {@code referredDecl()} of a qualifier: its last access's variable or method. */
    private String referred(Expression q) {
        if (q instanceof MethodInvocation mi) {
            IMethodBinding m = mi.resolveMethodBinding();
            if (m == null) {
                return null;
            }
            ensureMethod(m);
            return returnKey(m);
        }
        if (q instanceof SuperMethodInvocation mi) {
            IMethodBinding m = mi.resolveMethodBinding();
            if (m == null) {
                return null;
            }
            ensureMethod(m);
            return returnKey(m);
        }
        if (q instanceof ThisExpression) {
            return null;
        }
        return varDecl(q);
    }

    // ---- overrides ----

    /**
     * The edges between related methods, once every source type is known
     * (VarJ's {@code VirtualMethods.jrag}): each method's overridden methods
     * (in its supertypes) and overriding methods (in the source types that are
     * its subtypes, including local and anonymous classes).
     * <ul>
     * <li>a method's return to each overridden method's return, always;</li>
     * <li>a parameter to the same parameter of each related method, always;</li>
     * <li>from each related method (return and parameters) to the method, if
     * both are useful and the method is in the sources (in VarJ, only source
     * methods contribute these edges).</li>
     * </ul>
     * Methods found along the way (overridden methods in the class library)
     * are added and get their own edges.
     *
     * @param checkpoint run before each method; it may throw to stop (a cancel)
     */
    void finish(Runnable checkpoint) {
        Deque<IMethodBinding> work = new ArrayDeque<>(methods.values());
        while (!work.isEmpty()) {
            checkpoint.run();
            IMethodBinding m = work.pop();
            String key = returnKey(m);
            if (!methodsDone.add(key)) {
                continue;
            }
            List<IMethodBinding> overridden = overridden(m);
            List<IMethodBinding> overriding = overriding(m);
            Set<IMethodBinding> related = new LinkedHashSet<>(overridden);
            related.addAll(overriding);
            int n = m.getParameterTypes().length;
            for (IMethodBinding o : overridden) {
                graph.addEdge(key, returnKey(o), Condition.ALWAYS);
            }
            for (IMethodBinding r : related) {
                if (returnKey(r).equals(key)) {
                    continue;
                }
                ensureMethod(r);
                if (!methodsDone.contains(returnKey(r))) {
                    work.push(r.getMethodDeclaration());
                }
                boolean contributes = isFromSource(m);
                if (contributes) {
                    graph.addEdge(returnKey(r), key, Condition.BOTH_USEFUL);
                }
                for (int i = 0; i < n && i < r.getParameterTypes().length; i++) {
                    graph.addEdge(parameterKey(m, i), parameterKey(r, i), Condition.ALWAYS);
                    if (contributes) {
                        graph.addEdge(parameterKey(r, i), parameterKey(m, i), Condition.BOTH_USEFUL);
                    }
                }
            }
            for (IMethodBinding added : new ArrayList<>(methods.values())) {
                if (!methodsDone.contains(returnKey(added))) {
                    work.push(added);
                }
            }
        }
        if (ast != null) {
            Overloads overloads = new Overloads(subtypes(), intersectionVariables, ast);
            for (IMethodBinding m : sourceMethods) {
                checkpoint.run();
                int n = m.getParameterTypes().length;
                IMethodBinding blocking = n > 0 ? overloads.blockingOverload(m) : null;
                if (blocking != null) {
                    String reason = "the overload " + Declarations.memberId(blocking.getMethodDeclaration())
                            + " isn't more specific than its method or constructor";
                    for (int i = 0; i < n; i++) {
                        facts.addFixed(parameterKey(m, i), reason);
                    }
                }
            }
        }
    }

    /**
     * A method's overridden and overriding methods, and the method itself
     * (VarJ's {@code hierarchyMethods}), as declarations. Use it after
     * {@link #finish}: the overriding methods are found among all the source
     * types.
     */
    List<IMethodBinding> hierarchy(IMethodBinding m) {
        IMethodBinding decl = m.getMethodDeclaration();
        return hierarchies.computeIfAbsent(decl.getKey(), k -> {
            List<IMethodBinding> out = new ArrayList<>();
            out.add(decl);
            for (IMethodBinding r : overridden(decl)) {
                if (out.stream().noneMatch(x -> x.isEqualTo(r))) {
                    out.add(r);
                }
            }
            for (IMethodBinding r : overriding(decl)) {
                if (out.stream().noneMatch(x -> x.isEqualTo(r))) {
                    out.add(r);
                }
            }
            return out;
        });
    }

    /**
     * Whether a overrides b, or hides it: VarJ finds related methods by
     * signature, so a static method is related to the static methods it hides.
     */
    private static boolean overridesOrHides(IMethodBinding a, IMethodBinding b) {
        if (Modifier.isStatic(a.getModifiers()) || Modifier.isStatic(b.getModifiers())) {
            return Modifier.isStatic(a.getModifiers()) && Modifier.isStatic(b.getModifiers())
                    && !Modifier.isPrivate(b.getModifiers()) && a.isSubsignature(b);
        }
        return a.overrides(b);
    }

    /** The methods m overrides or hides, in all its supertypes (VarJ's {@code overriddenMethods}). */
    static List<IMethodBinding> overridden(IMethodBinding m) {
        List<IMethodBinding> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Deque<ITypeBinding> types = new ArrayDeque<>();
        supertypes(m.getDeclaringClass(), types);
        while (!types.isEmpty()) {
            ITypeBinding t = types.pop();
            if (!seen.add(t.getKey())) {
                continue;
            }
            for (IMethodBinding om : t.getDeclaredMethods()) {
                if (overridesOrHides(m, om)) {
                    IMethodBinding d = om.getMethodDeclaration();
                    if (out.stream().noneMatch(x -> x.isEqualTo(d))) {
                        out.add(d);
                    }
                }
            }
            supertypes(t, types);
        }
        return out;
    }

    private static void supertypes(ITypeBinding t, Deque<ITypeBinding> out) {
        if (t.getSuperclass() != null) {
            out.add(t.getSuperclass());
        }
        for (ITypeBinding i : t.getInterfaces()) {
            out.add(i);
        }
    }

    /** The methods in source subtypes of m's class that override m (VarJ's {@code overridingMethods}). */
    private List<IMethodBinding> overriding(IMethodBinding m) {
        List<IMethodBinding> out = new ArrayList<>();
        ITypeBinding host = m.getDeclaringClass().getErasure();
        for (ITypeBinding t : subtypes().of(host)) {
            if (t.isEqualTo(host)) {
                continue;
            }
            for (IMethodBinding lm : t.getDeclaredMethods()) {
                if (overridesOrHides(lm, m)) {
                    out.add(lm.getMethodDeclaration());
                }
            }
        }
        return out;
    }

    /** The index of the source types by supertype, rebuilt if a unit was scanned since. */
    private SourceSubtypes subtypes() {
        if (subtypes == null || !subtypes.indexes(sourceTypes.size())) {
            subtypes = new SourceSubtypes(sourceTypes);
        }
        return subtypes;
    }
}
