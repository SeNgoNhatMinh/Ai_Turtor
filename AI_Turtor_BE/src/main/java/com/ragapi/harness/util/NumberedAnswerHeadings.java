package com.ragapi.harness.util;
import com.ragapi.util.TextSanitizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Puts 1. 2. 3. on the section titles the student sees. Quiz and lesson-path
 * headings stay exact because the chat UI finds them by those words.
 */
public final class NumberedAnswerHeadings {

    private static final Pattern FENCE = Pattern.compile("^\\s*```");
    private static final Pattern HEADING = Pattern.compile("^(#{2,3})[ \\t]+(.+?)\\s*$");
    private static final Pattern WRAPPED = Pattern.compile("^(\\*\\*|__|\\*|_)(.+)\\1$");
    private static final Pattern LEADING_NUMBER = Pattern.compile("^\\d+(?:\\.\\d+)*[.)]\\s+");
    private static final Set<String> UNNUMBERED = Set.of(
            "kiem tra hieu",
            "understanding check",
            "quiz tu luyen",
            "hoc chuyen sau",
            "hoc tiep phan nay",
            "bai tiep theo",
            "nguon tai lieu da dung",
            "lo trinh hoc",
            "bat dau the nao"
    );

    private NumberedAnswerHeadings() {
    }

    public static String number(String markdown) {
        if (markdown == null || markdown.isBlank()) return markdown;
        String[] lines = markdown.split("\\R", -1);
        boolean[] insideFence = fenceMask(lines);
        List<String> kept = new ArrayList<>();
        for (int lineIndex = 0; lineIndex < lines.length; lineIndex++) {
            String line = lines[lineIndex];
            Matcher heading = HEADING.matcher(line);
            if (!insideFence[lineIndex]
                    && heading.matches()
                    && !unnumbered(heading.group(2))
                    && !hasBody(lines, insideFence, lineIndex)) {
                continue;
            }
            kept.add(line);
        }
        StringBuilder out = new StringBuilder();
        boolean inFence = false;
        int index = 0;
        for (int lineIndex = 0; lineIndex < kept.size(); lineIndex++) {
            String line = kept.get(lineIndex);
            if (FENCE.matcher(line).find()) inFence = !inFence;
            if (!inFence) {
                Matcher heading = HEADING.matcher(line);
                if (heading.matches() && "##".equals(heading.group(1))) {
                    // The model's own numbers (also inside **bold**) are dropped; the count is ours.
                    String title = title(heading.group(2));
                    if (unnumbered(title)) {
                        line = heading.group(1) + " " + title;
                    } else {
                        index++;
                        line = heading.group(1) + " " + index + ". " + title;
                    }
                }
            }
            if (lineIndex > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    private static boolean[] fenceMask(String[] lines) {
        boolean[] inside = new boolean[lines.length];
        boolean inFence = false;
        for (int index = 0; index < lines.length; index++) {
            inside[index] = inFence;
            if (FENCE.matcher(lines[index]).find()) inFence = !inFence;
        }
        return inside;
    }

    /** A heading is empty when the next content line is another heading, or the answer ends. */
    private static boolean hasBody(String[] lines, boolean[] insideFence, int headingIndex) {
        Matcher parent = HEADING.matcher(lines[headingIndex]);
        int parentLevel = parent.matches() ? parent.group(1).length() : 2;
        for (int index = headingIndex + 1; index < lines.length; index++) {
            if (FENCE.matcher(lines[index]).find()) return true;
            if (insideFence[index] || lines[index].isBlank()) continue;
            Matcher nextHeading = HEADING.matcher(lines[index]);
            if (nextHeading.matches()) {
                if (nextHeading.group(1).length() > parentLevel) continue;
                return false;
            }
            return true;
        }
        return false;
    }

    private static boolean unnumbered(String title) {
        return UNNUMBERED.contains(key(title));
    }

    /** Heading text without wrapping bold/italic markers and without leading "1." / "2.1." / "3)" numbers. */
    public static String title(String raw) {
        String title = raw == null ? "" : raw.trim();
        String previous;
        do {
            previous = title;
            Matcher wrapped = WRAPPED.matcher(title);
            if (wrapped.matches()) title = wrapped.group(2).trim();
            title = LEADING_NUMBER.matcher(title).replaceFirst("").trim();
        } while (!title.equals(previous));
        return title;
    }

    /** Accent-free, lower-case form of a heading title, for comparing section names. */
    public static String key(String title) {
        return TextSanitizer.normalizeAccentInsensitive(title(title))
                .replace('đ', 'd')
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .replaceAll("[:：]\\s*$", "")
                .trim();
    }
}
