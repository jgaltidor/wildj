package io.github.jgaltidor.wildj.cli;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Writes the list of edits as JSON, one edit per line, sorted by file and offset. */
final class EditsFile {

    private EditsFile() {
    }

    static void write(Path file, List<SourceEdits.Located> edits) throws IOException {
        StringBuilder json = new StringBuilder("{\"edits\": [");
        for (int i = 0; i < edits.size(); i++) {
            SourceEdits.Located e = edits.get(i);
            json.append(i == 0 ? "\n" : ",\n").append("  {")
                    .append("\"file\": ").append(quote(e.edit().file().toString()))
                    .append(", \"line\": ").append(e.line())
                    .append(", \"offset\": ").append(e.edit().offset())
                    .append(", \"length\": ").append(e.edit().length())
                    .append(", \"old\": ").append(quote(e.oldText()))
                    .append(", \"replacement\": ").append(quote(e.edit().replacement()))
                    .append(", \"explanation\": ").append(quote(e.edit().explanation()))
                    .append('}');
        }
        json.append(edits.isEmpty() ? "]}\n" : "\n]}\n");
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(file, json, StandardCharsets.UTF_8);
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
