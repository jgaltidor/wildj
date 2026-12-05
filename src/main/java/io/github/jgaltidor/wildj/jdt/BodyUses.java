package io.github.jgaltidor.wildj.jdt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.ArrayAccess;
import org.eclipse.jdt.core.dom.Assignment;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.EnhancedForStatement;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.IVariableBinding;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.PostfixExpression;
import org.eclipse.jdt.core.dom.PrefixExpression;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;

/**
 * How a method's body uses each of its parameters whose types get use-site
 * variables (VarJ's {@code getMemberAccesses} in {@code AnalyzeMethodBody.jrag}):
 * the members accessed through the parameter, and where its value flows.
 * Collected from JDT's AST while bindings are live, one compilation unit at a
 * time; {@link BodyBounds} turns them into bounds once every unit is scanned.
 *
 * <p>Where VarJ's rule looks for the parameter as a qualifier ({@code p.m()}),
 * a parenthesized parameter ({@code (p).m()}) counts too: VarJ misses it, and
 * then nothing bounds the use-site variable by that member.
 */
final class BodyUses {

    /** A use of a parameter p in its method's body. */
    sealed interface Use {
    }

    /**
     * {@code p.m(...)} (VarJ's {@code MethodInvkAccess}), or an enhanced
     * {@code for} over p, which calls {@code iterator()}
     * ({@code EnhancedForIteratorAccess}; then {@code method} is null and the
     * bounds find it).
     *
     * @param indexed the call's type, if its value is indexed directly
     *                ({@code p.m()[i]}) and m's declared return type is a type
     *                variable; else null ({@code IndexedArrayAccess})
     */
    record Call(IMethodBinding method, ITypeBinding indexed) implements Use {
    }

    /**
     * {@code p.f}, an instance field (VarJ's {@code FieldAccess}).
     *
     * @param write   whether it's written ({@code p.f = x}; for a compound
     *                assignment or {@code ++}, {@code read} is true too)
     * @param read    whether it's read
     * @param indexed as for {@link Call}
     */
    record Field(IVariableBinding field, boolean write, boolean read, ITypeBinding indexed) implements Use {
    }

    /** {@code p.new Inner(...)} (VarJ's {@code InnerClassAccess}). */
    record Inner(ITypeBinding type) implements Use {
    }

    /** p's value flows to a declaration (VarJ's {@code AssigningVar}): its influence-graph node key. */
    record Flow(String destination) implements Use {
    }

    private final InfluenceEdges influence;
    /** Uses by parameter node key. */
    private final Map<String, List<Use>> uses = new HashMap<>();

    BodyUses(InfluenceEdges influence) {
        this.influence = influence;
    }

    /** The uses of a parameter in its method's body; empty for a method without a body. */
    List<Use> uses(String parameterKey) {
        return uses.getOrDefault(parameterKey, List.of());
    }

    /** Collects the uses in a unit's methods, after {@link InfluenceEdges#scan} of the unit. */
    void scan(CompilationUnit unit) {
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodDeclaration node) {
                IMethodBinding m = node.resolveBinding();
                if (m == null || node.getBody() == null) {
                    return true;
                }
                Map<IVariableBinding, String> params = new HashMap<>();
                List<?> decls = node.parameters();
                for (int i = 0; i < decls.size(); i++) {
                    IVariableBinding v = ((SingleVariableDeclaration) decls.get(i)).resolveBinding();
                    ITypeBinding declared = m.getMethodDeclaration().getParameterTypes()[i];
                    if (v != null && InfluenceEdges.hasUseSiteVariables(m, declared)) {
                        params.put(v.getVariableDeclaration(), InfluenceEdges.parameterKey(m, i));
                    }
                }
                if (!params.isEmpty()) {
                    collect(node, params);
                }
                return true;
            }
        });
    }

    private void collect(MethodDeclaration method, Map<IVariableBinding, String> params) {
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName n) {
                if (n.isDeclaration() || !(n.resolveBinding() instanceof IVariableBinding v)) {
                    return false;
                }
                String key = params.get(v.getVariableDeclaration());
                if (key != null) {
                    use(n, key);
                }
                return false;
            }
        });
    }

    /** A use of the parameter whose node is {@code key}, at the name {@code n}. */
    private void use(SimpleName n, String key) {
        Expression e = n;
        while (e.getParent() instanceof ParenthesizedExpression p) {
            e = p;
        }
        ASTNode parent = e.getParent();
        List<Use> out = uses.computeIfAbsent(key, k -> new ArrayList<>());
        if (parent instanceof MethodInvocation mi && mi.getExpression() == e) {
            IMethodBinding m = mi.resolveMethodBinding();
            if (m != null) {
                IMethodBinding decl = m.getMethodDeclaration();
                out.add(new Call(decl, indexed(mi, decl.getReturnType(), mi.resolveTypeBinding())));
            }
        } else if (parent instanceof QualifiedName q && q.getQualifier() == e) {
            field(q, q.getName(), out);
        } else if (parent instanceof FieldAccess f && f.getExpression() == e) {
            field(f, f.getName(), out);
        } else if (parent instanceof ClassInstanceCreation c && c.getExpression() == e) {
            ITypeBinding t = c.resolveTypeBinding();
            if (t != null) {
                out.add(new Inner(t.getTypeDeclaration()));
            }
        } else if (parent instanceof EnhancedForStatement f && f.getExpression() == e) {
            // Only the iterator() call. VarJ also counts the loop variable as p's
            // destination and compares its type with p's, which keeps p's type arguments
            // as written unless the loop variable has p's generic type. The loop variable
            // receives an element, not p: an element of Iterable<? extends E> is an E.
            out.add(new Call(null, null));
        } else {
            // Not a qualifier: the value itself is used (VarJ's !isQualifier() && hasDestinationNode()).
            String dest = influence.destination(n, true);
            if (dest != null) {
                out.add(new Flow(dest));
            }
        }
    }

    private static void field(Expression access, SimpleName name, List<Use> out) {
        if (!(name.resolveBinding() instanceof IVariableBinding f) || !f.isField()
                || Modifier.isStatic(f.getModifiers())) {
            return;
        }
        IVariableBinding decl = f.getVariableDeclaration();
        boolean write = false;
        boolean read = true;
        ASTNode parent = access.getParent();
        if (parent instanceof Assignment a && a.getLeftHandSide() == access) {
            write = true;
            read = a.getOperator() != Assignment.Operator.ASSIGN;
        } else if (parent instanceof PostfixExpression
                || parent instanceof PrefixExpression p && (p.getOperator() == PrefixExpression.Operator.INCREMENT
                        || p.getOperator() == PrefixExpression.Operator.DECREMENT)) {
            write = true;
        }
        out.add(new Field(decl, write, read, indexed(access, decl.getType(), access.resolveTypeBinding())));
    }

    /**
     * VarJ's {@code indexesArrayTypeArg}, before the type argument is known:
     * the access's type, if the access is indexed directly, its member's
     * declared type is a type variable and its type is an array; else null.
     */
    private static ITypeBinding indexed(Expression access, ITypeBinding declared, ITypeBinding type) {
        if (access.getParent() instanceof ArrayAccess a && a.getArray() == access && declared.isTypeVariable()
                && type != null && type.isArray()) {
            return type;
        }
        return null;
    }
}
