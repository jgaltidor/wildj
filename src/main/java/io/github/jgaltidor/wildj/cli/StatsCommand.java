package io.github.jgaltidor.wildj.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.beust.jcommander.Parameter;
import com.beust.jcommander.Parameters;

import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.Stats;

/**
 * {@code wildj stats}: prints the paper's statistics for the sources, as
 * VarJ's {@code InferStats} computes them, and writes them as VarJ's JSON
 * ({@code --json}) and the per-item lines ({@code --details}), which VarJ's
 * experiment harness compares.
 */
@Parameters(commandNames = "stats", commandDescription = "Print statistics on the sources' generic types and "
        + "declarations: the variances of the type parameters, the wildcards, and the declarations that can "
        + "be rewritten (the paper's Figures 7 and 8).")
final class StatsCommand extends AnalysisCommand {

    @Parameter(description = "PATH...")
    List<String> inputs = new ArrayList<>();

    @Parameter(names = "--json", description = "Also write the totals to this file, in VarJ's JSON format "
            + "(InferStats --json).")
    String jsonFile;

    @Parameter(names = "--details", description = "Also write the per-item results to this file: a sorted line "
            + "per type parameter (its variance) and per declaration with a parameterized type (rewritable or "
            + "fixed, its type and its new type), as InferStats --details does.")
    String detailsFile;

    StatsCommand(Analyzer analyzer) {
        super(analyzer);
    }

    @Override
    public int run(PrintStream out, PrintStream err) throws UsageException {
        if (inputs.isEmpty()) {
            throw new UsageException("no source files or directories given");
        }
        List<Path> files = Inputs.sourceFiles(inputs, null);
        if (files.isEmpty()) {
            throw new UsageException("no .java files in " + String.join(", ", inputs));
        }
        AnalysisRequest request = request(files, List.of(), List.of(), err);
        Analyzer.StatsResult result;
        try {
            result = analyzer.stats(request);
        } catch (RuntimeException e) {
            return failed(e, err);
        }
        printProblems(result.problems(), err);
        Stats stats = result.stats();
        out.printf("%-24s %9s %10s %9s  %s%n", "metric", "classes", "interfaces", "total", "");
        for (Stats.Metric m : Stats.Metric.values()) {
            if (m == Stats.Metric.totalParamClosureSize) {
                continue;
            }
            out.printf("%-24s %9d %10d %9d  %s%n", m.name(), stats.classes().get(m), stats.interfaces().get(m),
                    stats.total(m), m.description());
        }
        try {
            if (jsonFile != null) {
                write(Path.of(jsonFile), stats.toJson() + "\n");
            }
            if (detailsFile != null) {
                write(Path.of(detailsFile), String.join("\n", stats.details()) + "\n");
            }
        } catch (IOException e) {
            err.println("wildj: couldn't write " + e.getMessage());
            return 1;
        }
        warnAboutProblems(result.problems(), err);
        return 0;
    }

    private static void write(Path file, String text) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }
}
