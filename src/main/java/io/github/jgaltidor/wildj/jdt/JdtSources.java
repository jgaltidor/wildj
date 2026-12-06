package io.github.jgaltidor.wildj.jdt;

import java.nio.file.Path;

import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.IBinding;

/**
 * The sources to analyze, as JDT compilation units with bindings, parsed by
 * the caller: how an IDE gives wildj its own compilation units (with the
 * project's classpath, source level and unsaved editors), so they aren't
 * parsed twice. {@link JdtAnalyzer} calls {@link #parse} once per analysis.
 *
 * <p>In Eclipse, implement it with an {@code ASTParser} set up for the project
 * and one {@code createASTs} call over its {@code ICompilationUnit}s,
 * forwarding the requestor's callbacks:
 *
 * <pre>{@code
 * public void parse(String[] bindingKeys, Requestor requestor) {
 *     ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
 *     parser.setProject(javaProject);
 *     parser.setResolveBindings(true);
 *     parser.setBindingsRecovery(true);
 *     parser.createASTs(units, bindingKeys, new ASTRequestor() {
 *         public void acceptAST(ICompilationUnit source, CompilationUnit ast) {
 *             requestor.acceptAST(ast, pathOf(source));
 *         }
 *         public void acceptBinding(String key, IBinding binding) {
 *             requestor.acceptBinding(key, binding);
 *         }
 *     }, monitor);
 * }
 * }</pre>
 *
 * <p>Why a callback, not a list of compilation units: the analysis is
 * whole-program, so every unit must come from one parse, whose bindings are
 * shared, and it walks bindings while JDT's lookup environment is open, which
 * is only inside {@code createASTs}'s callbacks.
 */
public interface JdtSources {

    /** The number of compilation units {@link #parse} delivers, for progress. */
    int size();

    /**
     * Parses every compilation unit with bindings, in one environment (one
     * {@code ASTParser.createASTs} call): first passes each unit to
     * {@link Requestor#acceptAST}, then resolves each of {@code bindingKeys}
     * and passes it to {@link Requestor#acceptBinding}, all before returning.
     * Bindings recovery should be on, as the CLI's parser has it. Results
     * list files in the order their units arrive, so a fixed order of units
     * gives results that can be compared run to run.
     */
    void parse(String[] bindingKeys, Requestor requestor);

    /** Receives what {@link #parse} delivers. */
    interface Requestor {

        /**
         * A compilation unit with bindings, and the file it comes from: the
         * file edits and compile errors name.
         */
        void acceptAST(CompilationUnit unit, Path file);

        /** A requested binding, null if it wasn't found. */
        void acceptBinding(String bindingKey, IBinding binding);
    }
}
