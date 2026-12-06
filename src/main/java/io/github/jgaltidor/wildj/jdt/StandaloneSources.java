package io.github.jgaltidor.wildj.jdt;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FileASTRequestor;
import org.eclipse.jdt.core.dom.IBinding;

/**
 * Source files parsed by JDT in standalone mode (no Eclipse workspace), with
 * a classpath, a class library and a source level: the command line's input
 * mode. Units and edits name the files as given.
 */
final class StandaloneSources implements JdtSources {

    private final List<Path> files;
    private final List<Path> classpath;
    private final ClassLibrary library;
    private final String sourceLevel;

    /** @param sourceLevel as JDT names it ({@link JdtAnalyzer#jdtVersion}) */
    StandaloneSources(List<Path> files, List<Path> classpath, ClassLibrary library, String sourceLevel) {
        this.files = List.copyOf(files);
        this.classpath = List.copyOf(classpath);
        this.library = library;
        this.sourceLevel = sourceLevel;
    }

    @Override
    public int size() {
        return files.size();
    }

    @Override
    public void parse(String[] bindingKeys, Requestor requestor) {
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setResolveBindings(true);
        parser.setBindingsRecovery(true);
        Map<String, String> options = JavaCore.getOptions();
        JavaCore.setComplianceOptions(sourceLevel, options);
        parser.setCompilerOptions(options);
        List<String> entries = new ArrayList<>(library.entries());
        classpath.forEach(p -> entries.add(p.toString()));
        parser.setEnvironment(entries.toArray(String[]::new), new String[0], null, library.useRunningJdk());

        String[] paths = files.stream().map(p -> p.toAbsolutePath().toString()).toArray(String[]::new);
        Map<String, Path> givenPaths = new HashMap<>();
        for (Path file : files) {
            givenPaths.put(file.toAbsolutePath().toString(), file);
        }
        String[] encodings = new String[paths.length];
        Arrays.fill(encodings, "UTF-8");

        parser.createASTs(paths, encodings, bindingKeys, new FileASTRequestor() {
            @Override
            public void acceptAST(String sourceFilePath, CompilationUnit unit) {
                requestor.acceptAST(unit, givenPaths.getOrDefault(sourceFilePath, Path.of(sourceFilePath)));
            }

            @Override
            public void acceptBinding(String bindingKey, IBinding binding) {
                requestor.acceptBinding(bindingKey, binding);
            }
        }, null);
    }
}
