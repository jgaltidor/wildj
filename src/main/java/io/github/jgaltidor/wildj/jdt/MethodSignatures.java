package io.github.jgaltidor.wildj.jdt;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.compiler.IProblem;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FileASTRequestor;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.Modifier;

/**
 * Parses Java source files with JDT's standalone {@link ASTParser}, resolves
 * bindings, and lists the signature of each method and constructor declared in
 * them, with generic types written out (for example
 * {@code java.util.Iterator<? extends T>}).
 */
public final class MethodSignatures {

    /** The signatures found, and the errors JDT reported. */
    public record Result(List<String> signatures, List<String> errors) {
    }

    private final String sourceLevel;
    private final List<String> classpath;
    private final boolean useRunningJdk;

    /**
     * @param sourceLevel   the Java version of the sources, such as "11" or "21"
     * @param classpath     jars and class directories the sources use
     * @param useRunningJdk true to resolve the JDK's classes from the JDK
     *                      running wildj; false when the class library is on
     *                      {@code classpath} (for example JDK 7's rt.jar)
     */
    public MethodSignatures(String sourceLevel, List<String> classpath, boolean useRunningJdk) {
        this.sourceLevel = sourceLevel;
        this.classpath = List.copyOf(classpath);
        this.useRunningJdk = useRunningJdk;
    }

    public Result analyze(List<Path> sourceFiles) {
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setResolveBindings(true);
        parser.setBindingsRecovery(true);
        Map<String, String> options = JavaCore.getOptions();
        JavaCore.setComplianceOptions(sourceLevel, options);
        parser.setCompilerOptions(options);
        parser.setEnvironment(classpath.toArray(String[]::new), new String[0], null, useRunningJdk);

        String[] paths = sourceFiles.stream().map(p -> p.toAbsolutePath().toString()).toArray(String[]::new);
        String[] encodings = new String[paths.length];
        Arrays.fill(encodings, "UTF-8");

        List<String> signatures = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        parser.createASTs(paths, encodings, new String[0], new FileASTRequestor() {
            @Override
            public void acceptAST(String sourceFilePath, CompilationUnit unit) {
                for (IProblem problem : unit.getProblems()) {
                    if (problem.isError()) {
                        errors.add(sourceFilePath + ":" + problem.getSourceLineNumber() + ": " + problem.getMessage());
                    }
                }
                unit.accept(new ASTVisitor() {
                    @Override
                    public boolean visit(MethodDeclaration node) {
                        IMethodBinding binding = node.resolveBinding();
                        if (binding != null) {
                            signatures.add(format(binding));
                        }
                        return true;
                    }
                });
            }
        }, null);
        return new Result(signatures, errors);
    }

    /** {@code pkg.Type: modifiers <typeparams> returnType name(paramTypes)}. */
    static String format(IMethodBinding m) {
        StringBuilder sb = new StringBuilder();
        sb.append(typeName(m.getDeclaringClass())).append(": ");
        sb.append(modifiers(m.getModifiers()));
        ITypeBinding[] typeParams = m.getTypeParameters();
        if (typeParams.length > 0) {
            sb.append(Arrays.stream(typeParams).map(MethodSignatures::typeParameter)
                    .collect(Collectors.joining(", ", "<", "> ")));
        }
        if (!m.isConstructor()) {
            sb.append(m.getReturnType().getQualifiedName()).append(' ');
        }
        sb.append(m.getName());
        sb.append(Arrays.stream(m.getParameterTypes()).map(ITypeBinding::getQualifiedName)
                .collect(Collectors.joining(", ", "(", ")")));
        return sb.toString();
    }

    private static String typeName(ITypeBinding type) {
        String name = type.getQualifiedName();
        // Local and anonymous classes have no qualified name.
        return name.isEmpty() ? type.getBinaryName() : type.getErasure().getQualifiedName();
    }

    private static String typeParameter(ITypeBinding tp) {
        ITypeBinding[] bounds = tp.getTypeBounds();
        if (bounds.length == 0) {
            return tp.getName();
        }
        return tp.getName() + " extends " + Arrays.stream(bounds).map(ITypeBinding::getQualifiedName)
                .collect(Collectors.joining(" & "));
    }

    private static String modifiers(int flags) {
        StringBuilder sb = new StringBuilder();
        if (Modifier.isPublic(flags)) sb.append("public ");
        if (Modifier.isProtected(flags)) sb.append("protected ");
        if (Modifier.isPrivate(flags)) sb.append("private ");
        if (Modifier.isAbstract(flags)) sb.append("abstract ");
        if (Modifier.isStatic(flags)) sb.append("static ");
        if (Modifier.isFinal(flags)) sb.append("final ");
        if (Modifier.isDefault(flags)) sb.append("default ");
        return sb.toString();
    }
}
