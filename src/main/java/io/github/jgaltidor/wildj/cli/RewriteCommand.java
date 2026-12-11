package io.github.jgaltidor.wildj.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.beust.jcommander.Parameter;
import com.beust.jcommander.Parameters;

import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.Edit;

/**
 * {@code wildj rewrite}: writes a copy of every source file, with wildcards
 * added where that makes declarations more general, to the output directory.
 * The sources are never modified.
 *
 * <p>Each copy's path is relative to the input it came from: for
 * {@code wildj src}, src/p/A.java is written to wildj-out/p/A.java; for
 * {@code wildj src/p/A.java}, to wildj-out/A.java.
 */
@Parameters(commandNames = "rewrite", commandDescription = "Write copies of Java sources (files, or directories "
        + "searched for .java files) with wildcards added where that makes declarations more general "
        + "(the default command).")
final class RewriteCommand extends AnalysisCommand {

    static final String DEFAULT_OUTDIR = "wildj-out";
    static final String EDITS_FILE = "wildj-edits.json";

    @Parameter(description = "PATH...")
    List<String> inputs = new ArrayList<>();

    @Parameter(names = {"-d", "--outdir"}, description = "The directory for the rewritten copies.")
    String outdir = DEFAULT_OUTDIR;

    @Parameter(names = {"-n", "--dry-run"}, description = "List the rewrites without writing any files.")
    boolean dryRun;

    @Parameter(names = "--force", description = "Write into the output directory even if it isn't empty.")
    boolean force;

    @Parameter(names = "--edits",
            description = "The file for the list of edits, as JSON (default: <outdir>/" + EDITS_FILE
                    + "; none for a dry run).")
    String editsFile;

    @Parameter(names = "--log",
            description = "Also write the edits to this file in VarJ's rewrite log format (RewriteAllSources -m: "
                    + "file|line|column|endLine|endColumn|old type|new type, a line per edit, and "
                    + "file|-1|-1|-1|-1| |  after each file's), which VarJ's experiment harness compares.")
    String logFile;

    @Parameter(names = "--only", splitter = NoSplitter.class,
            description = "Rewrite only this package, type or member (a qualified name, nested types separated "
                    + "by dots) and what it declares. Can be repeated.")
    List<String> only = new ArrayList<>();

    @Parameter(names = "--exclude", splitter = NoSplitter.class,
            description = "Don't rewrite this package, type or member, nor what it declares. Can be repeated.")
    List<String> exclude = new ArrayList<>();

    RewriteCommand(Analyzer analyzer) {
        super(analyzer);
    }

    @Override
    public int run(PrintStream out, PrintStream err) throws UsageException {
        if (inputs.isEmpty()) {
            throw new UsageException("no source files or directories given");
        }
        Path outPath = Path.of(outdir);
        checkOutdir(outPath);
        List<Path> files = Inputs.sourceFiles(inputs, outPath);
        if (files.isEmpty()) {
            throw new UsageException("no .java files in " + String.join(", ", inputs));
        }
        if (!dryRun) {
            checkCopiesDontCollide(files);
        }
        AnalysisRequest request = request(files, only, exclude, err);

        Analyzer.RewriteResult result;
        List<SourceEdits> sources = new ArrayList<>();
        try {
            result = analyzer.rewrite(request);
            Map<Path, List<Edit>> byFile = new LinkedHashMap<>();
            files.forEach(f -> byFile.put(f, new ArrayList<>()));
            for (Edit edit : result.edits()) {
                List<Edit> edits = byFile.get(edit.file());
                if (edits == null) {
                    throw new IllegalStateException("edit to a file that wasn't analyzed: " + edit.file());
                }
                edits.add(edit);
            }
            for (Map.Entry<Path, List<Edit>> entry : byFile.entrySet()) {
                sources.add(SourceEdits.read(entry.getKey(), entry.getValue()));
            }
        } catch (IOException e) {
            err.println("wildj: " + e.getMessage());
            return 1;
        } catch (RuntimeException e) {
            return failed(e, err);
        }
        printProblems(result.problems(), err);

        List<SourceEdits.Located> allEdits = sources.stream().flatMap(s -> s.edits.stream()).toList();
        long changedFiles = sources.stream().filter(s -> !s.edits.isEmpty()).count();
        String changes = allEdits.size() + (allEdits.size() == 1 ? " change" : " changes");
        try {
            if (editsFile != null || !dryRun) {
                Path edits = editsFile != null ? Path.of(editsFile) : outPath.resolve(EDITS_FILE);
                EditsFile.write(edits, allEdits);
                editsFile = edits.toString();
            }
            if (logFile != null) {
                List<SourceEdits> sorted = new ArrayList<>(sources);
                sorted.sort(Comparator.comparing(source -> source.file.toString()));
                EditsFile.writeLog(Path.of(logFile), sorted);
            }
            if (dryRun) {
                for (SourceEdits.Located e : allEdits) {
                    out.printf("%s:%d: %s -> %s%n", e.edit().file(), e.line(), e.oldText(), e.edit().replacement());
                }
                out.printf("%s in %d of %d files (dry run: no copies written)%n", changes, changedFiles,
                        sources.size());
                if (editsFile != null) {
                    out.println("The list of edits is in " + editsFile);
                }
            } else {
                for (SourceEdits source : sources) {
                    Path copy = outPath.resolve(outputPath(source.file));
                    Files.createDirectories(copy.toAbsolutePath().getParent());
                    Files.writeString(copy, source.edited(), StandardCharsets.UTF_8);
                    if (!source.edits.isEmpty()) {
                        out.printf("  %s: %d %s%n", outputPath(source.file), source.edits.size(),
                                source.edits.size() == 1 ? "change" : "changes");
                    }
                }
                out.printf("%s in %d of %d files. Copies of all %d files are in %s%n", changes, changedFiles,
                        sources.size(), sources.size(), outPath);
                out.println("The list of edits is in " + editsFile);
                if (inputs.size() == 1 && !allEdits.isEmpty()) {
                    Path input = Path.of(inputs.get(0));
                    out.println("To see the changes: " + (Files.isDirectory(input)
                            ? "diff -r -x " + EDITS_FILE + " " + input + " " + outPath
                            : "diff " + input + " " + outPath.resolve(outputPath(input))));
                }
            }
        } catch (IOException e) {
            err.println("wildj: can't write " + e.getMessage());
            return 1;
        }
        warnAboutProblems(result.problems(), err);
        return 0;
    }

    private void checkOutdir(Path outPath) throws UsageException {
        if (Files.isRegularFile(outPath)) {
            throw new UsageException("the output directory " + outPath + " is a file");
        }
        for (String input : inputs) {
            if (Inputs.normalized(Path.of(input)).startsWith(Inputs.normalized(outPath))) {
                throw new UsageException("the output directory " + outPath + " contains the input " + input
                        + "; choose another with -d");
            }
        }
        if (!dryRun && !force && Files.isDirectory(outPath)) {
            try (Stream<Path> contents = Files.list(outPath)) {
                if (contents.findAny().isPresent()) {
                    throw new UsageException("the output directory " + outPath + " isn't empty; choose another "
                            + "with -d, or pass --force to write into it");
                }
            } catch (IOException e) {
                throw new UsageException("can't read " + outPath + ": " + e.getMessage());
            }
        }
    }

    /**
     * Fails if two source files would be copied to the same path in the
     * output directory (two files with the same name given as files, or the
     * same relative path in two input directories): the second copy would
     * replace the first.
     */
    private void checkCopiesDontCollide(List<Path> files) throws UsageException {
        Map<Path, Path> byCopy = new HashMap<>();
        for (Path file : files) {
            Path other = byCopy.putIfAbsent(outputPath(file), file);
            if (other != null) {
                throw new UsageException(other + " and " + file + " would both be copied to "
                        + Path.of(outdir).resolve(outputPath(file)) + "; give their common directory instead");
            }
        }
    }

    /**
     * The path of a source file's copy in the output directory: relative to
     * the innermost input directory that contains it, or its name if it was
     * given as a file.
     */
    Path outputPath(Path sourceFile) {
        Path source = Inputs.normalized(sourceFile);
        Path best = null;
        for (String input : inputs) {
            Path in = Inputs.normalized(Path.of(input));
            if (source.equals(in)) {
                return source.getFileName();
            }
            if (Files.isDirectory(in) && source.startsWith(in)
                    && (best == null || in.getNameCount() > best.getNameCount())) {
                best = in;
            }
        }
        return best != null ? best.relativize(source) : source.getFileName();
    }
}
