package io.github.jgaltidor.wildj.api;

import java.nio.file.Path;

/**
 * A text edit to a source file (one of the request's {@code sourceFiles}, as
 * given there): replace {@code length} characters at {@code offset} with
 * {@code replacement}. Offsets count characters (UTF-16 code units) of the
 * file read as UTF-8, and the edits of one result don't overlap.
 * {@code oldType} is the replaced type as VarJ prints it
 * (its rewrite log's old text: {@code Map<K, V>}, whatever the source's
 * spacing). {@code explanation} says what the edit generalizes and why it is
 * safe.
 */
public record Edit(Path file, int offset, int length, String oldType, String replacement, String explanation) {
}
