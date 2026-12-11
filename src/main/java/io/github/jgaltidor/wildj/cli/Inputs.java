package io.github.jgaltidor.wildj.cli;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/** The Java source files given on the command line, as files or directories. */
final class Inputs {

    private Inputs() {
    }

    /**
     * The .java files in the inputs, sorted, each once (a file named twice,
     * or also inside an input directory, is kept by its first name), except
     * those under {@code skip} (the output directory, which may be inside an
     * input, as with {@code wildj .}).
     */
    static List<Path> sourceFiles(List<String> inputs, Path skip) throws UsageException {
        TreeSet<Path> files = new TreeSet<>();
        for (String input : inputs) {
            Path path = Path.of(input);
            if (Files.isDirectory(path)) {
                try (Stream<Path> walk = Files.walk(path)) {
                    walk.filter(p -> p.toString().endsWith(".java") && Files.isRegularFile(p)).forEach(files::add);
                } catch (IOException | UncheckedIOException e) {
                    throw new UsageException("can't read " + input + ": " + e.getMessage());
                }
            } else if (Files.isRegularFile(path)) {
                if (!input.endsWith(".java")) {
                    throw new UsageException("not a .java file: " + input);
                }
                files.add(path);
            } else if (input.startsWith("-")) {
                throw new UsageException("unknown option: " + input);
            } else {
                throw new UsageException("no such file or directory: " + input);
            }
        }
        if (skip != null) {
            files.removeIf(file -> normalized(file).startsWith(normalized(skip)));
        }
        Set<Path> seen = new HashSet<>();
        files.removeIf(file -> !seen.add(normalized(file)));
        return List.copyOf(files);
    }

    static Path normalized(Path path) {
        return path.toAbsolutePath().normalize();
    }
}
