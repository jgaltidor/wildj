package io.github.jgaltidor.wildj.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import org.junit.jupiter.api.Test;

import io.github.jgaltidor.wildj.api.AnalysisCanceledException;
import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.api.Progress;
import io.github.jgaltidor.wildj.api.Stats;

/** Input mode (b): the caller parses, as an IDE does, and wildj runs inside its callbacks. */
class JdtSourcesTest {

    private static final Path USES = Path.of("src/test/resources/inputs/bodies/bodies/Uses.java");
    private static final Path LISTS = Path.of("src/test/resources/inputs/demo/Lists.java");
    private static final List<Path> FILES = List.of(USES, LISTS);
    private static final AnalysisOptions BODIES = AnalysisOptions.DEFAULT.withBodies(true);

    /** Where the "IDE" says each file is: not the path it was parsed from. */
    private static Path workspacePath(Path file) {
        return Path.of("/workspace/project").resolve(file.getFileName());
    }

    /**
     * Sources parsed by the caller's own parser, as an IDE parses its
     * compilation units: one createASTs call, its callbacks forwarded.
     */
    private static final class CallerSources implements JdtSources {
        int parses;

        @Override
        public int size() {
            return FILES.size();
        }

        @Override
        public void parse(String[] bindingKeys, Requestor requestor) {
            parses++;
            ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
            parser.setKind(ASTParser.K_COMPILATION_UNIT);
            parser.setResolveBindings(true);
            parser.setBindingsRecovery(true);
            Map<String, String> options = JavaCore.getOptions();
            JavaCore.setComplianceOptions("11", options);
            parser.setCompilerOptions(options);
            parser.setEnvironment(new String[0], new String[0], null, true);
            // In FILES's order: results list files in the order the units arrive.
            Map<String, Path> byPath = new HashMap<>();
            FILES.forEach(f -> byPath.put(f.toAbsolutePath().toString(), workspacePath(f)));
            String[] paths = FILES.stream().map(f -> f.toAbsolutePath().toString()).toArray(String[]::new);
            String[] encodings = new String[paths.length];
            Arrays.fill(encodings, "UTF-8");
            parser.createASTs(paths, encodings, bindingKeys, new FileASTRequestor() {
                @Override
                public void acceptAST(String sourceFilePath, CompilationUnit unit) {
                    requestor.acceptAST(unit, byPath.get(sourceFilePath));
                }

                @Override
                public void acceptBinding(String bindingKey, IBinding binding) {
                    requestor.acceptBinding(bindingKey, binding);
                }
            }, null);
        }
    }

    private static AnalysisRequest request() {
        return new AnalysisRequest(FILES, List.of(), null, "11", BODIES);
    }

    /** The edits, with each file replaced by its workspace path. */
    private static List<Edit> inWorkspace(List<Edit> edits) {
        return edits.stream().map(e -> new Edit(workspacePath(e.file()), e.offset(), e.length(), e.oldType(),
                e.replacement(), e.explanation())).toList();
    }

    @Test
    void callerParsedSourcesGiveTheSameEdits() {
        JdtAnalyzer analyzer = new JdtAnalyzer();
        Analyzer.RewriteResult fromFiles = analyzer.rewrite(request());
        CallerSources sources = new CallerSources();
        Analyzer.RewriteResult fromCaller = analyzer.rewrite(sources, BODIES, Progress.NONE);
        assertEquals(1, sources.parses);
        assertFalse(fromFiles.edits().isEmpty());
        assertTrue(fromFiles.problems().isEmpty(), fromFiles.problems().toString());
        // Edits name the files as the caller's sources do.
        assertEquals(inWorkspace(fromFiles.edits()), fromCaller.edits());
        assertEquals(List.of(), fromCaller.problems());
    }

    @Test
    void callerParsedSourcesGiveTheSameVariancesAndStats() {
        JdtAnalyzer analyzer = new JdtAnalyzer();
        List<String> types = List.of("bodies.Uses", "java.util.Iterator");
        assertEquals(analyzer.variances(request(), types).types(),
                analyzer.variances(new CallerSources(), BODIES, types, Progress.NONE).types());
        Stats fromFiles = analyzer.stats(request()).stats();
        Stats fromCaller = analyzer.stats(new CallerSources(), BODIES, Progress.NONE).stats();
        assertEquals(fromFiles.classes().toJson(), fromCaller.classes().toJson());
        assertEquals(fromFiles.interfaces().toJson(), fromCaller.interfaces().toJson());
        assertEquals(fromFiles.details(), fromCaller.details());
    }

    /** Records what the analysis reports, and cancels after a number of units. */
    private static class Recorder implements Progress {
        final List<String> events = new ArrayList<>();
        int total = -1;
        int worked;
        final int cancelAfter;

        Recorder(int cancelAfter) {
            this.cancelAfter = cancelAfter;
        }

        @Override
        public void begin(String task, int totalWork) {
            events.add("begin " + totalWork);
            total = totalWork;
        }

        @Override
        public void subTask(String name) {
            events.add("unit " + Path.of(name).getFileName());
        }

        @Override
        public void worked(int work) {
            worked += work;
        }

        @Override
        public boolean isCanceled() {
            return worked >= cancelAfter;
        }
    }

    @Test
    void progressCountsEveryUnitAndStep() {
        Recorder progress = new Recorder(Integer.MAX_VALUE);
        new JdtAnalyzer().rewrite(new CallerSources(), BODIES, progress);
        assertEquals(FILES.size() + 3, progress.total);
        assertEquals(progress.total, progress.worked);
        assertEquals("begin 5", progress.events.get(0));
        assertEquals(List.of("unit Lists.java", "unit Uses.java"),
                progress.events.subList(1, progress.events.size()).stream().sorted().toList());

        Recorder variances = new Recorder(Integer.MAX_VALUE);
        new JdtAnalyzer().variances(request(), List.of("bodies.Uses"), variances);
        assertEquals(variances.total, variances.worked);
        Recorder stats = new Recorder(Integer.MAX_VALUE);
        new JdtAnalyzer().stats(request(), stats);
        assertEquals(stats.total, stats.worked);
    }

    @Test
    void cancelingStopsTheAnalysis() {
        // Before anything, after the first unit (inside JDT's callbacks), and after
        // the last step.
        for (int after : new int[] {0, 1, FILES.size() + 2}) {
            Recorder progress = new Recorder(after);
            assertThrows(AnalysisCanceledException.class,
                    () -> new JdtAnalyzer().rewrite(new CallerSources(), BODIES, progress), "after " + after);
            assertEquals(after, progress.worked, "after " + after);
        }
        // The command line's input mode too.
        assertThrows(AnalysisCanceledException.class, () -> new JdtAnalyzer().rewrite(request(), new Recorder(1)));
    }

    /**
     * Once every unit is parsed, the rest of the constraint generation runs in
     * one binding callback (15 s on Guava before it got faster): a cancel
     * then stops it inside the callback, at the overrides, not after it.
     */
    @Test
    void cancelingStopsTheAnalysisInsideTheBindingCallback() {
        Recorder progress = new Recorder(Integer.MAX_VALUE) {
            int checksAfterUnits;

            @Override
            public boolean isCanceled() {
                // The binding callback checks first; the overrides check next.
                return worked == FILES.size() && ++checksAfterUnits == 2;
            }
        };
        AnalysisCanceledException e = assertThrows(AnalysisCanceledException.class,
                () -> new JdtAnalyzer().rewrite(new CallerSources(), BODIES, progress));
        assertEquals(FILES.size(), progress.worked);
        assertTrue(Arrays.stream(e.getStackTrace()).anyMatch(f -> f.getClassName().endsWith(".InfluenceEdges")
                && f.getMethodName().equals("finish")), "thrown from InfluenceEdges.finish");
    }
}
