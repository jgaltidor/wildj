package io.github.jgaltidor.wildj.jdt;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.IBinding;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.IVariableBinding;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.ThisExpression;

/**
 * Which private fields and methods are used through something other than
 * {@code this} (VarJ's {@code quantifiesWithNonThis}), as in
 * {@code other.f} or {@code other.m()}. A private member used only through
 * {@code this} (unqualified, {@code this.f}, or {@code Outer.this.f}) can't
 * be reached from a value whose type has wildcards, so its signature doesn't
 * bound the variance.
 *
 * <p>VarJ looks only inside the member's declaring type; this looks at whole
 * compilation units, which also counts uses from sibling nested types (Java
 * allows them): sound, and the same on code without such uses.
 */
public final class PrivateThisUses implements Predicate<IBinding> {

    private final Set<String> usedThroughOthers = new HashSet<>();

    /** Records the uses in a compilation unit with bindings. */
    public void scan(CompilationUnit unit) {
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(FieldAccess node) {
                record(node.resolveFieldBinding(), node.getExpression());
                return true;
            }

            @Override
            public boolean visit(QualifiedName node) {
                if (node.resolveBinding() instanceof IVariableBinding field && field.isField()) {
                    usedThroughOthers.add(declarationKey(field));
                }
                return true;
            }

            @Override
            public boolean visit(MethodInvocation node) {
                record(node.resolveMethodBinding(), node.getExpression());
                return true;
            }
        });
    }

    private void record(IBinding member, Expression qualifier) {
        if (member != null && qualifier != null && !(qualifier instanceof ThisExpression)
                && Modifier.isPrivate(member.getModifiers())) {
            usedThroughOthers.add(declarationKey(member));
        }
    }

    /** Whether this private member is used only through {@code this}. */
    @Override
    public boolean test(IBinding member) {
        return !usedThroughOthers.contains(declarationKey(member));
    }

    private static String declarationKey(IBinding member) {
        if (member instanceof IVariableBinding v) {
            return v.getVariableDeclaration().getKey();
        }
        if (member instanceof IMethodBinding m) {
            return m.getMethodDeclaration().getKey();
        }
        return member.getKey();
    }
}
