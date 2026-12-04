package io.github.jgaltidor.wildj.cli;

import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.beust.jcommander.JCommander;
import com.beust.jcommander.Parameter;
import com.beust.jcommander.ParameterException;
import com.beust.jcommander.Parameters;

import io.github.jgaltidor.wildj.jdt.MethodSignatures;

/** The {@code wildj} command. */
public final class Main {

    @Parameter(names = {"-h", "--help"}, help = true, description = "Show this help.")
    private boolean help;

    @Parameters(commandNames = "signatures",
            commandDescription = "Print the signature of each method declared in the given Java sources.")
    static final class SignaturesCommand {
        @Parameter(description = "FILE_OR_DIR...", required = true)
        List<String> inputs = new ArrayList<>();

        @Parameter(names = "--source", description = "Java version of the sources.")
        String source = "11";

        @Parameter(names = {"-cp", "--classpath"}, description = "Jars and class directories the sources use, "
                + "separated by the path separator (':', or ';' on Windows).")
        String classpath = "";

        @Parameter(names = "--bootclasspath",
                description = "The class library to resolve JDK classes from (for example JDK 7's rt.jar), "
                        + "instead of the JDK running wildj. A jar like rt.jar works only with --source 8 or lower.")
        String bootclasspath;
    }

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Runs the command and returns its exit status. */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        Main main = new Main();
        SignaturesCommand signatures = new SignaturesCommand();
        JCommander jc = JCommander.newBuilder().programName("wildj").addObject(main)
                .addCommand(signatures).build();
        try {
            jc.parse(args);
        } catch (ParameterException e) {
            err.println("wildj: " + e.getMessage());
            err.println("Run 'wildj --help' for usage.");
            return 2;
        }
        if (main.help || jc.getParsedCommand() == null) {
            StringBuilder usage = new StringBuilder();
            jc.getUsageFormatter().usage(usage);
            (main.help ? out : err).print(usage);
            return main.help ? 0 : 2;
        }
        return runSignatures(signatures, out, err);
    }

    private static int runSignatures(SignaturesCommand cmd, PrintStream out, PrintStream err) {
        List<Path> files = new ArrayList<>();
        for (String input : cmd.inputs) {
            Path path = Path.of(input);
            if (Files.isDirectory(path)) {
                try (Stream<Path> walk = Files.walk(path)) {
                    walk.filter(p -> p.toString().endsWith(".java")).sorted().forEach(files::add);
                } catch (java.io.IOException e) {
                    err.println("wildj: can't read " + input + ": " + e.getMessage());
                    return 1;
                }
            } else if (Files.isRegularFile(path)) {
                files.add(path);
            } else {
                err.println("wildj: no such file or directory: " + input);
                return 2;
            }
        }
        List<String> classpath = new ArrayList<>();
        if (cmd.bootclasspath != null) {
            for (String entry : cmd.bootclasspath.split(File.pathSeparator)) {
                if (!Files.exists(Path.of(entry))) {
                    err.println("wildj: --bootclasspath: no such file or directory: " + entry);
                    return 2;
                }
                classpath.add(entry);
            }
        }
        if (!cmd.classpath.isEmpty()) {
            classpath.addAll(List.of(cmd.classpath.split(File.pathSeparator)));
        }
        MethodSignatures.Result result;
        try {
            result = new MethodSignatures(cmd.source, classpath, cmd.bootclasspath == null).analyze(files);
        } catch (IllegalStateException e) {
            // JDT's "Missing system library": for source level 9 and later it
            // needs a modular JDK class library, not a jar like rt.jar.
            err.println("wildj: JDT found no class library for --source " + cmd.source + " (" + e.getMessage()
                    + "). A jar like JDK 7's rt.jar works only with --source 8 or lower.");
            return 2;
        }
        result.signatures().forEach(out::println);
        result.errors().forEach(e -> err.println("error: " + e));
        return result.errors().isEmpty() ? 0 : 1;
    }
}
