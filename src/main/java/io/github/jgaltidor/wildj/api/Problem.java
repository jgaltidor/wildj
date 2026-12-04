package io.github.jgaltidor.wildj.api;

import java.nio.file.Path;

/** A compile error in the analyzed sources. */
public record Problem(Path file, int line, String message) {

    @Override
    public String toString() {
        return file + ":" + line + ": " + message;
    }
}
