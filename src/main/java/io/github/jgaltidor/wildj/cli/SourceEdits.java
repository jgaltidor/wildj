package io.github.jgaltidor.wildj.cli;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.github.jgaltidor.wildj.api.Edit;

/** A source file's text and the edits to it. */
final class SourceEdits {

    /** An edit with its line number and the text it replaces. */
    record Located(Edit edit, int line, String oldText) {
    }

    final Path file;
    final String text;
    final List<Located> edits;

    private SourceEdits(Path file, String text, List<Located> edits) {
        this.file = file;
        this.text = text;
        this.edits = edits;
    }

    /**
     * Reads the file and locates its edits, sorted by offset.
     *
     * @throws IllegalStateException if edits overlap or fall outside the file
     */
    static SourceEdits read(Path file, List<Edit> edits) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        List<Edit> sorted = new ArrayList<>(edits);
        sorted.sort(Comparator.comparingInt(Edit::offset).thenComparingInt(Edit::length));
        List<Located> located = new ArrayList<>();
        int end = 0;
        for (Edit edit : sorted) {
            if (edit.offset() < end || edit.offset() + edit.length() > text.length()) {
                throw new IllegalStateException("bad edit to " + file + " at offset " + edit.offset()
                        + ": it overlaps another edit or falls outside the file");
            }
            end = edit.offset() + edit.length();
            located.add(new Located(edit, lineOf(text, edit.offset()),
                    text.substring(edit.offset(), end)));
        }
        return new SourceEdits(file, text, located);
    }

    /** The text with the edits applied. */
    String edited() {
        StringBuilder sb = new StringBuilder();
        int pos = 0;
        for (Located e : edits) {
            sb.append(text, pos, e.edit().offset()).append(e.edit().replacement());
            pos = e.edit().offset() + e.edit().length();
        }
        return sb.append(text.substring(pos)).toString();
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        for (int i = 0; i < offset; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }
}
