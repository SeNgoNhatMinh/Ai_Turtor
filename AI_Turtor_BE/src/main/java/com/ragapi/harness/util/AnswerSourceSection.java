package com.ragapi.harness.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The "Nguồn tài liệu đã dùng" section is written by the backend, never by the model:
 * the model's version is removed and replaced with the course materials that were
 * actually retrieved, so an answer can never cite a source outside the course RAG.
 */
public final class AnswerSourceSection {

    public static final String HEADING = "## Nguồn tài liệu đã dùng";
    private static final String KEY = "nguon tai lieu da dung";

    private static final Pattern MARKDOWN_HEADING = Pattern.compile("^\\s*#{1,6}\\s+(.+?)\\s*$");
    /** A title written only in bold on its own line, e.g. "**4. Nguồn tài liệu đã dùng**". */
    private static final Pattern BOLD_LINE = Pattern.compile("^\\s*(\\*\\*|__)(.+?)\\1\\s*:?\\s*$");

    private AnswerSourceSection() {
    }

    public static String replace(String markdown, List<String> sourceLabels) {
        String body = remove(markdown);
        List<String> labels = sourceLabels == null ? List.of() : sourceLabels.stream()
                .filter(label -> label != null && !label.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if (labels.isEmpty()) {
            return body;
        }
        StringBuilder out = new StringBuilder(body.stripTrailing());
        if (!out.isEmpty()) out.append("\n\n");
        out.append(HEADING).append('\n');
        for (String label : labels) {
            out.append("- ").append(label).append('\n');
        }
        return out.toString().stripTrailing();
    }

    /** Drops every section the model titled "Nguồn tài liệu đã dùng", up to the next heading. */
    public static String remove(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return markdown == null ? "" : markdown;
        }
        List<String> kept = new ArrayList<>();
        boolean skipping = false;
        boolean inFence = false;
        for (String line : markdown.split("\\R", -1)) {
            if (line.trim().startsWith("```")) {
                inFence = !inFence;
            }
            String title = inFence ? null : titleOf(line);
            if (title != null) {
                skipping = KEY.equals(NumberedAnswerHeadings.key(title));
                if (skipping) continue;
            }
            if (!skipping) {
                kept.add(line);
            }
        }
        return String.join("\n", kept).replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static String titleOf(String line) {
        Matcher heading = MARKDOWN_HEADING.matcher(line);
        if (heading.matches()) return heading.group(1);
        Matcher bold = BOLD_LINE.matcher(line);
        return bold.matches() ? bold.group(2) : null;
    }
}
