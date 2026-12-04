package io.github.jgaltidor.wildj.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FileASTRequestor;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;

import org.junit.jupiter.api.Test;

/**
 * The JDT type API facts the analysis relies on (Phase 2's spike), checked on
 * demo/Lists.java's {@code addAll(Iterator<? extends T> src, Collection<? super T> dest)}.
 */
class JdtTypeApiTest {

    private record Facts(ITypeBinding srcType, ITypeBinding destType, ITypeBinding methodTypeParam,
            ITypeBinding nextCallType) {
    }

    /** Collects the facts inside the requestor, while the bindings are live. */
    private static Facts facts() {
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setResolveBindings(true);
        var options = JavaCore.getOptions();
        JavaCore.setComplianceOptions("11", options);
        parser.setCompilerOptions(options);
        parser.setEnvironment(new String[0], new String[0], null, true);
        List<Facts> facts = new ArrayList<>();
        String file = Path.of("src/test/resources/inputs/demo/Lists.java").toAbsolutePath().toString();
        parser.createASTs(new String[] {file}, new String[] {"UTF-8"}, new String[0], new FileASTRequestor() {
            @Override
            public void acceptAST(String path, CompilationUnit unit) {
                unit.accept(new ASTVisitor() {
                    @Override
                    public boolean visit(MethodDeclaration node) {
                        if (node.getName().getIdentifier().equals("addAll")) {
                            ITypeBinding[] params = node.resolveBinding().getParameterTypes();
                            ITypeBinding[] next = new ITypeBinding[1];
                            node.accept(new ASTVisitor() {
                                @Override
                                public boolean visit(MethodInvocation call) {
                                    if (call.getName().getIdentifier().equals("next")) {
                                        next[0] = call.resolveTypeBinding();
                                    }
                                    return true;
                                }
                            });
                            facts.add(new Facts(params[0], params[1], node.resolveBinding().getTypeParameters()[0],
                                    next[0]));
                        }
                        return true;
                    }
                });
            }
        }, null);
        return facts.get(0);
    }

    @Test
    void wildcardsInSignatures() {
        Facts f = facts();
        ITypeBinding extendsT = f.srcType().getTypeArguments()[0];
        assertTrue(extendsT.isWildcardType() && extendsT.isUpperbound());
        ITypeBinding superT = f.destType().getTypeArguments()[0];
        assertTrue(superT.isWildcardType() && !superT.isUpperbound());
        // The wildcard's bound is the method's type variable itself: isEqualTo
        // identifies type variables.
        assertTrue(extendsT.getBound().isEqualTo(f.methodTypeParam()));
        // The generic type and its parameters, from a parameterized type.
        assertEquals("java.util.Iterator", f.srcType().getTypeDeclaration().getQualifiedName());
        assertEquals("E", f.srcType().getTypeDeclaration().getTypeParameters()[0].getName());
    }

    /** Capture conversion appears in expression types, not in signatures. */
    @Test
    void captureInExpressionTypes() {
        Facts f = facts();
        assertFalse(f.srcType().getTypeArguments()[0].isCapture());
        ITypeBinding next = f.nextCallType();
        assertNotNull(next);
        assertTrue(next.isCapture(), next.toString());
        // A capture leads back to its wildcard, and so to the declared bound.
        ITypeBinding wildcard = next.getWildcard();
        assertTrue(wildcard.isWildcardType() && wildcard.isUpperbound());
        assertTrue(wildcard.getBound().isEqualTo(f.methodTypeParam()));
    }
}
