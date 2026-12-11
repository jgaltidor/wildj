package io.github.jgaltidor.wildj.cli;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.github.jgaltidor.wildj.api.Edit;

/**
 * A source file's text and the edits to it. A UTF-8 byte-order mark at the
 * start of the file isn't part of the text: JDT skips it, so the edits'
 * offsets count from after it. The copy keeps it.
 */
final class SourceEdits {

    private static final char BYTE_ORDER_MARK = '\uFEFF';

    /**
     * An edit with the text it replaces and where that text is: the line and
     * column of its first and last characters (from 1; a tab is one column).
     */
    record Located(Edit edit, int line, int column, int endLine, int endColumn, String oldText) {
    }

    final Path file;
    final String text;
    final List<Located> edits;
    private final boolean byteOrderMark;

    private SourceEdits(Path file, String text, boolean byteOrderMark, List<Located> edits) {
        this.file = file;
        this.text = text;
        this.byteOrderMark = byteOrderMark;
        this.edits = edits;
    }

    /**
     * Reads the file and locates its edits, sorted by offset.
     *
     * @throws IllegalStateException if edits overlap or fall outside the file
     */
    static SourceEdits read(Path file, List<Edit> edits) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        boolean byteOrderMark = !text.isEmpty() && text.charAt(0) == BYTE_ORDER_MARK;
        if (byteOrderMark) {
            text = text.substring(1);
        }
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
            int last = Math.max(edit.offset(), end - 1);
            located.add(new Located(edit, lineOf(text, edit.offset()), columnOf(text, edit.offset()),
                    lineOf(text, last), columnOf(text, last), text.substring(edit.offset(), end)));
        }
        return new SourceEdits(file, text, byteOrderMark, located);
    }

    /** The text with the edits applied, after the file's byte-order mark if it has one. */
    String edited() {
        StringBuilder sb = new StringBuilder();
        if (byteOrderMark) {
            sb.append(BYTE_ORDER_MARK);
        }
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

    private static int columnOf(String text, int offset) {
        return offset - (text.lastIndexOf('\n', offset - 1) + 1) + 1;
    }
}
