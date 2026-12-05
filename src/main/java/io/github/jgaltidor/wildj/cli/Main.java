package io.github.jgaltidor.wildj.cli;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.beust.jcommander.JCommander;
import com.beust.jcommander.ParameterException;
import com.beust.jcommander.Parameters;

import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * The {@code wildj} command.
 *
 * <pre>
 * wildj [rewrite] [options] PATH...           write rewritten copies of the sources
 * wildj variance [options] TYPE... [PATH...]  print the inferred variances
 * wildj stats [options] PATH...               print the paper's statistics
 * wildj --help                                the commands; wildj COMMAND --help for its options
 * </pre>
 *
 * JCommander has no default command, so if the first argument isn't a command
 * (or --help), "rewrite" is put in front of the arguments.
 *
 * <p>Exit status: 0 on success (compile errors in the sources are warnings),
 * 1 if the analysis failed, a type wasn't found or a file couldn't be written,
 * 2 for a command-line mistake.
 */
public final class Main {

    static final String DEFAULT_COMMAND = "rewrite";

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Runs the command and returns its exit status. */
    public static int run(String[] argv, PrintStream out, PrintStream err) {
        return run(argv, out, err, new JdtAnalyzer());
    }

    static int run(String[] argv, PrintStream out, PrintStream err, Analyzer analyzer) {
        Map<String, Command> commands = new LinkedHashMap<>();
        commands.put("rewrite", new RewriteCommand(analyzer));
        commands.put("variance", new VarianceCommand(analyzer));
        commands.put("stats", new StatsCommand(analyzer));

        if (argv.length == 0 || Arrays.asList("-h", "--help").contains(argv[0])) {
            printCommands(argv.length == 0 ? err : out);
            return argv.length == 0 ? 2 : 0;
        }
        List<String> args = new ArrayList<>(Arrays.asList(argv));
        if (!commands.containsKey(args.get(0))) {
            // An option before the command name would go to no command.
            for (String arg : args) {
                if (commands.containsKey(arg) && !Files.exists(Path.of(arg))) {
                    err.println("wildj: put the command first, then its options: wildj " + arg + " [options] ...");
                    return 2;
                }
            }
            args.add(0, DEFAULT_COMMAND);
        }
        String name = args.get(0);
        Command command = commands.get(name);
        JCommander.Builder builder = JCommander.newBuilder().programName("wildj");
        commands.values().forEach(builder::addCommand);
        JCommander jc = builder.build();
        JCommander commandJc = jc.getCommands().get(name);
        commandJc.setProgramName("wildj " + name);
        try {
            jc.parse(args.toArray(String[]::new));
            if (command.help()) {
                StringBuilder usage = new StringBuilder();
                Parameters annotation = command.getClass().getAnnotation(Parameters.class);
                if (annotation != null) {
                    usage.append(wrap(annotation.commandDescription(), 80)).append("\n\n");
                }
                commandJc.getUsageFormatter().usage(usage);
                out.print(usage);
                return 0;
            }
            return command.run(out, err);
        } catch (ParameterException | UsageException e) {
            err.println("wildj: " + e.getMessage());
            err.println("Run 'wildj " + name + " --help' to see its options.");
            return 2;
        }
    }

    /** The text with its lines broken at spaces, at most {@code width} characters long. */
    static String wrap(String text, int width) {
        StringBuilder sb = new StringBuilder();
        int lineLength = 0;
        for (String word : text.split(" ")) {
            if (lineLength > 0 && lineLength + 1 + word.length() > width) {
                sb.append('\n');
                lineLength = 0;
            } else if (lineLength > 0) {
                sb.append(' ');
                lineLength++;
            }
            sb.append(word);
            lineLength += word.length();
        }
        return sb.toString();
    }

    private static void printCommands(PrintStream out) {
        out.println("Usage: wildj COMMAND [options] ARGS...");
        out.println();
        out.println("Commands:");
        out.println("  rewrite PATH...     Write copies of Java sources (files or directories) with wildcards");
        out.println("                      added where that makes declarations more general.");
        out.println("                      The default: wildj PATH... is wildj rewrite PATH...");
        out.println("  variance TYPE...    Print the inferred variance of each type parameter of the given");
        out.println("                      types, as in wildj variance java.util.Iterator. For types in your");
        out.println("                      code, also give the sources: wildj variance com.example.Box src/");
        out.println("  stats PATH...       Print statistics on the sources' generic types, wildcards and");
        out.println("                      declarations that can be rewritten (--json and --details write them");
        out.println("                      in the formats of VarJ's experiment harness).");
        out.println();
        out.println("Run 'wildj COMMAND --help' to see a command's options.");
    }
}
