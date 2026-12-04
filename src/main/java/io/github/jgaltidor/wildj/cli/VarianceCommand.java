package io.github.jgaltidor.wildj.cli;

import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.beust.jcommander.Parameter;
import com.beust.jcommander.Parameters;

import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.TypeVariances;

/**
 * {@code wildj variance}: prints the inferred variance of each type parameter
 * of the given types, for example
 *
 * <pre>
 * $ wildj variance java.util.Iterator
 * java.util.Iterator&lt;E&gt;
 *   E: + (covariant)
 * </pre>
 *
 * An argument that names an existing file or directory is a source; any other
 * is a fully qualified type name.
 */
@Parameters(commandNames = "variance", commandDescription = "Print the inferred variance (+, -, o or *) of each "
        + "type parameter of the given types: fully qualified names, nested types separated by dots "
        + "(java.util.Map.Entry). For types in your code, also give the sources that declare them.")
final class VarianceCommand extends AnalysisCommand {

    @Parameter(description = "TYPE... [PATH...]")
    List<String> args = new ArrayList<>();

    VarianceCommand(Analyzer analyzer) {
        super(analyzer);
    }

    @Override
    public int run(PrintStream out, PrintStream err) throws UsageException {
        List<String> typeNames = new ArrayList<>();
        List<String> paths = new ArrayList<>();
        for (String arg : args) {
            if (arg.startsWith("-")) {
                throw new UsageException("unknown option: " + arg);
            } else if (Files.exists(Path.of(arg))) {
                paths.add(arg);
            } else if (arg.endsWith(".java") || arg.contains(File.separator)) {
                throw new UsageException("no such file or directory: " + arg);
            } else {
                typeNames.add(arg);
            }
        }
        if (typeNames.isEmpty()) {
            throw new UsageException("no type names given, as in: wildj variance java.util.Iterator");
        }
        AnalysisRequest request = request(Inputs.sourceFiles(paths, null), List.of(), List.of(), err);
        Analyzer.VarianceResult result;
        try {
            result = analyzer.variances(request, typeNames);
        } catch (RuntimeException e) {
            return failed(e, err);
        }
        printProblems(result.problems(), err);
        int status = 0;
        boolean notInferred = false;
        for (String name : typeNames) {
            TypeVariances type = result.types().get(name);
            if (type == null) {
                err.println("wildj: type not found: " + name);
                status = 1;
                continue;
            }
            out.println(type.type());
            if (type.parameters().isEmpty()) {
                out.println("  (not generic)");
            }
            for (TypeVariances.Parameter p : type.parameters()) {
                if (p.variance() == null) {
                    out.println("  " + p.name() + ": ?");
                    notInferred = true;
                } else {
                    out.println("  " + p.name() + ": " + p.variance().symbol() + " (" + p.variance().description()
                            + ")");
                }
            }
        }
        if (notInferred) {
            err.println("Note: this version of wildj doesn't infer variances yet (shown as ?).");
        }
        warnAboutProblems(result.problems(), err);
        return status;
    }
}
