package io.github.jgaltidor.wildj.api;

import java.nio.file.Path;

/**
 * A text edit to a source file (one of the request's {@code sourceFiles}, as
 * given there): replace {@code length} characters at {@code offset} with
 * {@code replacement}. {@code explanation} says what the edit generalizes and
 * why it is safe.
 */
public record Edit(Path file, int offset, int length, String replacement, String explanation) {
}
