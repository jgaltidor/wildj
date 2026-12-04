package io.github.jgaltidor.wildj.cli;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.beust.jcommander.Parameter;
import com.beust.jcommander.Parameters;

import io.github.jgaltidor.wildj.jdt.ClassLibrary;
import io.github.jgaltidor.wildj.jdt.MethodSignatures;

/**
 * {@code wildj signatures}: prints each declared method's signature from JDT
 * bindings. Temporary: it showed what the devcontainer needs, and goes once
 * {@code wildj variance} infers variances.
 */
@Parameters(commandNames = "signatures",
        commandDescription = "Print the signature of each method declared in the given Java sources (temporary).")
final class SignaturesCommand implements Command {

    @Parameter(names = {"-h", "--help"}, help = true, description = "Show this command's options.")
    boolean help;

    @Parameter(description = "PATH...")
    List<String> inputs = new ArrayList<>();

    @Parameter(names = "--source", description = "The Java version of the sources.")
    String source = "11";

    @Parameter(names = {"-cp", "--classpath"}, splitter = NoSplitter.class,
            description = "Jars and class directories the sources use. Can be repeated.")
    List<String> classpath = new ArrayList<>();

    @Parameter(names = "--jdk", description = "The class library: a JDK home, or a jar such as JDK 7's rt.jar.")
    String jdk;

    @Override
    public boolean help() {
        return help;
    }

    @Override
    public int run(PrintStream out, PrintStream err) throws UsageException {
        if (inputs.isEmpty()) {
            throw new UsageException("no source files or directories given");
        }
        List<Path> files = Inputs.sourceFiles(inputs, null);
        CommonOptions options = new CommonOptions();
        options.classpath = classpath;
        ClassLibrary library;
        try {
            library = ClassLibrary.of(jdk == null ? null : Path.of(jdk), source);
        } catch (IllegalArgumentException e) {
            throw new UsageException(e.getMessage());
        }
        List<String> entries = new ArrayList<>(library.entries());
        options.classpathEntries().forEach(p -> entries.add(p.toString()));
        MethodSignatures.Result result = new MethodSignatures(source, entries, library.useRunningJdk())
                .analyze(files);
        result.signatures().forEach(out::println);
        result.errors().forEach(e -> err.println("error: " + e));
        return result.errors().isEmpty() ? 0 : 1;
    }
}
