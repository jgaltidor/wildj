package io.github.jgaltidor.wildj.cli;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.beust.jcommander.ParametersDelegate;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.InvalidRequestException;
import io.github.jgaltidor.wildj.api.Problem;

/** A command that analyzes sources: the common options and shared steps. */
abstract class AnalysisCommand implements Command {

    @ParametersDelegate
    final CommonOptions common = new CommonOptions();

    final Analyzer analyzer;

    AnalysisCommand(Analyzer analyzer) {
        this.analyzer = analyzer;
    }

    @Override
    public boolean help() {
        return common.help;
    }

    /** The request for these sources, checked by the analyzer. */
    AnalysisRequest request(List<Path> sourceFiles, List<String> only, List<String> exclude, PrintStream err)
            throws UsageException {
        if (common.jdk != null && !Files.exists(Path.of(common.jdk))) {
            throw new UsageException("--jdk: no such file or directory: " + common.jdk);
        }
        AnalysisRequest request = new AnalysisRequest(sourceFiles, common.classpathEntries(), common.jdkPath(),
                common.source, new AnalysisOptions(common.bodies, common.allPrivate, only, exclude));
        try {
            analyzer.check(request);
        } catch (InvalidRequestException e) {
            throw new UsageException(e.getMessage());
        }
        if (common.verbosity >= 2) {
            sourceFiles.forEach(f -> err.println("analyzing " + f));
        }
        return request;
    }

    /** Prints the compile errors, if any. */
    void printProblems(List<Problem> problems, PrintStream err) {
        problems.forEach(p -> err.println("error: " + p));
    }

    /** After the results: a warning if there were compile errors. */
    void warnAboutProblems(List<Problem> problems, PrintStream err) {
        if (!problems.isEmpty()) {
            err.printf("Warning: %d compile %s (above), so some declarations may not have been analyzed. "
                    + "If types are missing, pass your dependencies with -cp, or the class library with --jdk.%n",
                    problems.size(), problems.size() == 1 ? "error" : "errors");
        }
    }

    /** Reports an analysis failure (exit status 1), with the stack trace at -v 3. */
    int failed(RuntimeException e, PrintStream err) {
        err.println("wildj: the analysis failed: " + e);
        if (common.verbosity >= 3) {
            e.printStackTrace(err);
        } else {
            err.println("Run with -v 3 to see the stack trace.");
        }
        return 1;
    }
}
