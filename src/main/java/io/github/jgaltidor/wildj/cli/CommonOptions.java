package io.github.jgaltidor.wildj.cli;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.beust.jcommander.Parameter;

/** The options every analysis command takes. */
final class CommonOptions {

    @Parameter(names = {"-h", "--help"}, help = true, description = "Show this command's options.")
    boolean help;

    @Parameter(names = {"-cp", "--classpath"}, splitter = NoSplitter.class,
            description = "Jars and class directories the sources use, separated by ':' (';' on Windows). "
                    + "Can be repeated.")
    List<String> classpath = new ArrayList<>();

    @Parameter(names = "--source", description = "The Java version of the sources, such as 7 or 11.")
    String source = "11";

    @Parameter(names = "--jdk", description = "The class library: a JDK home, or a jar such as JDK 7's rt.jar "
            + "(only with --source 8 or lower). Default: the JDK running wildj.")
    String jdk;

    @Parameter(names = "--bodies", description = "Also analyze method bodies.")
    boolean bodies;

    @Parameter(names = "--all-private", description = "Also analyze private instance members.")
    boolean allPrivate;

    @Parameter(names = {"-v", "--verbose"},
            description = "How much to print: 1 (the default), 2 also lists the files analyzed, "
                    + "3 also prints stack traces.")
    int verbosity = 1;

    /** The -cp entries, each checked to exist. */
    List<Path> classpathEntries() throws UsageException {
        List<Path> entries = new ArrayList<>();
        for (String option : classpath) {
            for (String entry : option.split(File.pathSeparator)) {
                if (entry.isEmpty()) {
                    continue;
                }
                Path path = Path.of(entry);
                if (!Files.exists(path)) {
                    throw new UsageException("-cp: no such file or directory: " + entry);
                }
                entries.add(path);
            }
        }
        return entries;
    }

    /** The --jdk path, or null. */
    Path jdkPath() {
        return jdk == null ? null : Path.of(jdk);
    }
}
