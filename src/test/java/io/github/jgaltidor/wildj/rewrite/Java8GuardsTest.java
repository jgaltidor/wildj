package io.github.jgaltidor.wildj.rewrite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.DeclarationFilter;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * The guards for Java 8–11 features (docs/java8-guards.md), on their examples,
 * which are VarJ's (its unsafe rewrite 11: varj/src/test/resources/knownissues/
 * lambdas/, methodrefs/, varlocals/): each guarded declaration isn't rewritten,
 * for the rule's reason, and the rewritten sources compile with javac at Java
 * 11, as the originals do. Without the guards, four of the rewrites don't
 * compile (Lambdas' result, blockResult and replace, MethodRefs' supplier).
 * Rule F's example is VarJ's unsafe rewrite 13 (knownissues/functionalmethods/):
 * without it, four lambdas and references don't compile.
 */
class Java8GuardsTest {

    private static final Path KNOWN_ISSUES = Path.of("varj/src/test/resources/knownissues");
    private static final Path LAMBDAS = KNOWN_ISSUES.resolve("lambdas");
    private static final Path METHOD_REFERENCES = KNOWN_ISSUES.resolve("methodrefs");
    private static final Path VAR_LOCALS = KNOWN_ISSUES.resolve("varlocals");
    private static final Path FUNCTIONAL_METHODS = KNOWN_ISSUES.resolve("functionalmethods");
    private static final Path PARSE_ERRORS = KNOWN_ISSUES.resolve("parseerrors");

    @TempDir
    Path tmp;

    private static List<Path> files(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    private static AnalysisRequest request(Path root, boolean bodies) throws IOException {
        return new AnalysisRequest(files(root), List.of(), null, "11", AnalysisOptions.DEFAULT.withBodies(bodies));
    }

    /** Why a declaration isn't rewritable (null if it is), by its ID. */
    private static String whyNot(JdtAnalyzer.Candidates c, Rewrites r, String id) {
        Declaration d = c.declarations().stream().filter(x -> x.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("no declaration " + id));
        return r.whyNotRewritable(d.node());
    }

    private static void assertReason(JdtAnalyzer.Candidates c, Rewrites r, String id, String reason) {
        String why = whyNot(c, r, id);
        assertNotNull(why, id + " is rewritable");
        assertTrue(why.contains(reason), id + ": " + why);
    }

    @Test
    void lambdas() throws IOException {
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = candidates(LAMBDAS, bodies);
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            assertReason(c, r, "lambdas.Lambdas#result(lambdas.Box)#param0", "a lambda's result");
            assertReason(c, r, "lambdas.Lambdas#blockResult(lambdas.Box)#param0", "a lambda's result");
            assertReason(c, r, "lambdas.Lambdas#replace(lambdas.Box,java.util.List)#param0", "a lambda's");
            assertReason(c, r, "lambdas.Lambdas#target()#local:size@36", "a lambda's target type");
            assertNull(whyNot(c, r, "lambdas.Lambdas#plain(lambdas.Box)#param0"));
        }
        // Only result's return type and plain's parameter change.
        assertEquals(2, compilesAfterRewriting(LAMBDAS));
    }

    @Test
    void methodReferences() throws IOException {
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = candidates(METHOD_REFERENCES, bodies);
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            assertReason(c, r, "methodrefs.MethodRefs#boxed()#return", "a method reference refers to its method");
            assertReason(c, r, "methodrefs.MethodRefs#size(methodrefs.Box)#param0",
                    "a method reference refers to its method");
            assertReason(c, r, "methodrefs.MethodRefs#getter(methodrefs.Box)#param0",
                    "the method a method reference refers to");
            assertReason(c, r, "methodrefs.MethodRefs#getter(methodrefs.Box)#return",
                    "a method reference's target type");
        }
        assertEquals(0, compilesAfterRewriting(METHOD_REFERENCES));
    }

    @Test
    void functionalInterfaceMethods() throws IOException {
        String reason = "a lambda or method reference implements its method";
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = candidates(FUNCTIONAL_METHODS, bodies);
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            assertReason(c, r, "functionalmethods.Listener#on(functionalmethods.Box)#param0", reason);
            assertReason(c, r, "functionalmethods.Named#on(functionalmethods.Box)#param0", reason);
            assertReason(c, r, "functionalmethods.Factory#make(functionalmethods.Box)#param0", reason);
            // Left.on and Right.on are also overloads in Both, neither more
            // specific, so the overload rule keeps them first; Printer.on
            // overrides Listener.on.
            assertNotNull(whyNot(c, r, "functionalmethods.Left#on(functionalmethods.Box)#param0"));
            assertNotNull(whyNot(c, r, "functionalmethods.Right#on(functionalmethods.Box)#param0"));
            assertNotNull(whyNot(c, r, "functionalmethods.Printer#on(functionalmethods.Box)#param0"));
            assertNull(whyNot(c, r, "functionalmethods.Maker#make()#return"));
        }
        // Only Maker.make's return changes.
        assertEquals(1, compilesAfterRewriting(FUNCTIONAL_METHODS));
    }

    /**
     * VarJ's unsafe rewrite 16 (knownissues/parseerrors/): VarJ can't parse
     * Annotated.java's type annotation, so it keeps that file's declarations
     * and Clean.passes. JDT parses it: wildj keeps only the annotated type
     * (TypeAnnotationsTest) and rewrites the other three, which compile.
     */
    @Test
    void typeAnnotationsInVarjsParseErrorsExample() throws IOException {
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = candidates(PARSE_ERRORS, bodies);
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            assertNull(whyNot(c, r, "parseerrors.Annotated#plain(java.util.Iterator)#param0"));
            assertNull(whyNot(c, r, "parseerrors.Clean#passes(java.util.Iterator)#param0"));
        }
        assertEquals(3, compilesAfterRewriting(PARSE_ERRORS));
    }

    @Test
    void varLocals() throws IOException {
        for (boolean bodies : new boolean[] {false, true}) {
            JdtAnalyzer.Candidates c = candidates(VAR_LOCALS, bodies);
            Rewrites r = c.rewrites(DeclarationFilter.ALL);
            assertReason(c, r, "varlocals.Vars#field", "a var local's inferred type");
            assertReason(c, r, "varlocals.Vars#local(varlocals.Box)#param0", "a var local's inferred type");
            assertTrue(c.declarations().stream().noneMatch(d -> d.id().contains("#local:b@")
                    || d.id().contains("#local:q@")), "a var local's type isn't written: nothing to rewrite");
        }
        assertEquals(0, compilesAfterRewriting(VAR_LOCALS));
    }

    private static JdtAnalyzer.Candidates candidates(Path root, boolean bodies) throws IOException {
        JdtAnalyzer.Candidates c = new JdtAnalyzer().candidates(request(root, bodies), call -> false);
        assertTrue(c.problems().isEmpty(), c.problems().toString());
        return c;
    }

    /**
     * Rewrites the example in both modes, checks that the original and the
     * rewritten copies compile with no errors at Java 11, and returns the
     * number of edits from signatures (the same with --bodies).
     */
    private int compilesAfterRewriting(Path root) throws IOException {
        List<Path> files = files(root);
        assertEquals(List.of(), javacErrors(files, tmp.resolve("original-classes")));
        int signatureEdits = -1;
        for (boolean bodies : new boolean[] {false, true}) {
            List<Edit> edits = new JdtAnalyzer().rewrite(request(root, bodies)).edits();
            if (signatureEdits < 0) {
                signatureEdits = edits.size();
            }
            assertEquals(signatureEdits, edits.size(), "--bodies changes the edits");
            Path out = tmp.resolve(root.getFileName() + (bodies ? "-bodies" : "-signatures"));
            assertEquals(List.of(), javacErrors(write(root, files, edits, out), out.resolve("classes")));
        }
        return signatureEdits;
    }

    /** Applies the edits to copies of the inputs under out. */
    private static List<Path> write(Path root, List<Path> files, List<Edit> edits, Path out) throws IOException {
        Map<Path, List<Edit>> byFile = new TreeMap<>();
        for (Edit e : edits) {
            byFile.computeIfAbsent(e.file(), f -> new ArrayList<>()).add(e);
        }
        List<Path> copies = new ArrayList<>();
        for (Path file : files) {
            StringBuilder s = new StringBuilder(Files.readString(file, StandardCharsets.UTF_8));
            List<Edit> mine = new ArrayList<>(byFile.getOrDefault(file, List.of()));
            mine.sort(Comparator.comparingInt(Edit::offset).reversed());
            for (Edit e : mine) {
                s.replace(e.offset(), e.offset() + e.length(), e.replacement());
            }
            Path copy = out.resolve(root.relativize(file).toString());
            Files.createDirectories(copy.getParent());
            Files.writeString(copy, s, StandardCharsets.UTF_8);
            copies.add(copy);
        }
        return copies;
    }

    /** javac's errors, compiling at Java 11 with the running JDK's javac. */
    private static List<String> javacErrors(List<Path> sources, Path classes) throws IOException {
        Files.createDirectories(classes);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fm = javac.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            javac.getTask(null, fm, diagnostics, List.of("--release", "11", "-d", classes.toString()), null,
                    fm.getJavaFileObjectsFromPaths(sources)).call();
        }
        return diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                .map(d -> d.getSource().getName() + ":" + d.getLineNumber() + ": " + d.getMessage(null)).toList();
    }
}
