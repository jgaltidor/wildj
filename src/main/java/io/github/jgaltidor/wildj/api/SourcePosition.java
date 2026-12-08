package io.github.jgaltidor.wildj.api;

import java.nio.file.Path;
import java.util.Objects;

/**
 * A position in a source file: the file, as the request or the caller's
 * {@code JdtSources} names it, and an offset in characters (UTF-16 code
 * units), as {@link Edit} counts them.
 */
public record SourcePosition(Path file, int offset) {

    public SourcePosition {
        Objects.requireNonNull(file, "file");
        if (offset < 0) {
            throw new IllegalArgumentException("offset " + offset + " is negative");
        }
    }

    /** Whether this position is in {@code file}, compared as absolute, normalized paths. */
    public boolean isIn(Path file) {
        return this.file.equals(file)
                || this.file.toAbsolutePath().normalize().equals(file.toAbsolutePath().normalize());
    }
}
