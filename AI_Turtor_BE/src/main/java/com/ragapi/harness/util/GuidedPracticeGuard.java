package com.ragapi.harness.util;

import com.ragapi.harness.answer.generation.SupportLevelPrompt;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps at most one usable guided exercise and removes answer-revealing hints.
 * A missing or rejected exercise is omitted; no assessment is invented from lesson prose.
 */
public final class GuidedPracticeGuard {

    private static final Pattern PRACTICE_HEADING = Pattern.compile(
            "(?imu)^#{1,6}\\s*(?:\\*\\*|__)?\\s*(?:\\d+[.)]\\s*)?bài tập có hướng dẫn\\s*:?\\s*(?:\\*\\*|__)?\\s*$");
    private static final Pattern ANY_HEADING = Pattern.compile("(?m)^#{1,6}\\s+\\S");
    private static final Pattern SOURCES_HEADING = Pattern.compile(
            "(?imu)^#{1,6}\\s*(?:\\d+\\.\\s*)?nguồn tài liệu(?: đã dùng)?\\s*$");
    private static final Pattern BLANK = Pattern.compile("_{3,}");
    private static final Pattern LESSON_PREFIX = Pattern.compile(
            "(?iu)^\\s*(?:bắt đầu|đào sâu)\\s+bài\\s+\\d+\\s*[:：-]\\s*");
    /** Wording of the curriculum starter suggestions around the actual topic. */
    private static final Pattern REQUEST_PREFIX = Pattern.compile(
            "(?iu)^\\s*(?:tôi muốn tìm hiểu(?: về)?|giải thích(?: cho tôi)?(?: về)?|hướng dẫn tôi thực hành"
                    + "|cho tôi bài tập luyện tập về|kiểm tra kiến thức của tôi về|nay mình học|mình muốn học"
                    + "|em muốn học|ôn tập phần)\\s+");
    private static final Pattern NUMBERED_LESSON = Pattern.compile("(?iu)^\\s*(?:bài|chương|chapter)\\s+\\d+\\s*[:：.-]\\s*");
    private static final Pattern REQUEST_SUFFIX = Pattern.compile("(?iu)\\s+bằng ví dụ đơn giản\\s*$");
    private static final int MAX_TOPIC_LENGTH = 80;

    private GuidedPracticeGuard() {
    }

    public static boolean hasUsablePractice(String markdown) {
        String section = firstSection(markdown);
        return section != null && BLANK.matcher(section).find();
    }

    /**
     * Keeps the first usable practice section and drops duplicates or blank-less copies.
     */
    public static String ensure(String markdown, String question, SupportLevelPrompt level) {
        return ensure(markdown, question, level, null);
    }

    /**
     * Same, with a checked exercise written for this lesson when the answer has none.
     */
    public static String ensure(String markdown, String question, SupportLevelPrompt level, String writtenPractice) {
        if (markdown == null || markdown.isBlank()) {
            return markdown;
        }
        boolean usable = hasUsablePractice(markdown);
        String kept = usable ? firstSection(markdown) : null;
        String body = removeAllSections(markdown);
        String written = hasUsablePractice(writtenPractice) ? firstSection(writtenPractice).trim() : null;
        if (!usable && written == null) {
            // A plausible generic fill-in template is not a verified assessment.
            // Leave the lesson without an exercise when no checked one exists.
            return body.trim();
        }
        // Preserve the answer's exercise or the checked separate exercise, removing
        // hints that state the expected answer.
        String practice = usable ? withoutAnswerHints(kept.trim())
                : withoutAnswerHints(written);

        Matcher sources = SOURCES_HEADING.matcher(body);
        if (sources.find()) {
            return (body.substring(0, sources.start()).trim()
                    + "\n\n" + practice + "\n\n"
                    + body.substring(sources.start()).trim()).trim();
        }
        return body.trim() + "\n\n" + practice;
    }

    /** A quoted term: “x”, "x" or 'x'. */
    private static final String QUOTED = "[“\"'‘][^”\"'’\\n]{1,60}[”\"'’]";
    /** ", ví dụ: “prevention”" inside a blank's instruction hands over the answer. */
    private static final String EXAMPLE_LEAD = "(?:ví dụ|vd|chẳng hạn|e\\.g\\.)\\s*[:：]?\\s*(?:như\\s+)?";
    private static final Pattern EXAMPLE_ANSWER_PARENS = Pattern.compile(
            "(?iu)\\s*\\(\\s*" + EXAMPLE_LEAD + QUOTED + "\\s*\\)");
    private static final Pattern EXAMPLE_ANSWER = Pattern.compile(
            "(?iu)[,;]?\\s*" + EXAMPLE_LEAD + QUOTED);
    /** "(gợi ý: “circular wait” ...)" quotes the expected word. */
    private static final Pattern QUOTED_HINT_PARENS = Pattern.compile(
            "(?iu)\\s*\\*?\\(\\s*(?:gợi ý|hint)[^()\\n]*" + QUOTED + "[^()\\n]*\\)\\*?");
    /** From "gợi ý"/"hint" to the end of the line, when that tail quotes a term. */
    private static final Pattern QUOTED_HINT_TAIL = Pattern.compile(
            "(?iu)[\\s(*\\-–—]*(?:gợi ý|hint)\\b.*" + QUOTED + ".*$");
    /**
     * Drops hints and examples that state the expected answer. A hint may say where to look,
     * never what to write: the 2026-12-08 deadlock exercise said "ví dụ: “prevention”" next to
     * the blank whose answer was prevention, and quoted “circular wait” in its hint line.
     */
    static String withoutAnswerHints(String section) {
        StringBuilder out = new StringBuilder();
        for (String line : section.split("\\R", -1)) {
            String cleaned = QUOTED_HINT_PARENS.matcher(line).replaceAll("");
            cleaned = EXAMPLE_ANSWER_PARENS.matcher(cleaned).replaceAll("");
            cleaned = EXAMPLE_ANSWER.matcher(cleaned).replaceAll("");
            Matcher hint = QUOTED_HINT_TAIL.matcher(cleaned);
            if (hint.find()) {
                cleaned = cleaned.substring(0, hint.start());
                // A line that was only the hint ("*(Gợi ý ...)*") disappears with it.
                if (cleaned.replaceAll("[\\s*_()\\-–—]", "").isEmpty()) continue;
            }
            out.append(cleaned.stripTrailing()).append('\n');
        }
        return out.toString().replaceAll("\\n{3,}", "\n\n").trim();
    }

    static String topicOf(String question) {
        if (question == null || question.isBlank()) {
            return "Khái niệm vừa học";
        }
        String firstLine = question.strip().split("\\R", 2)[0];
        String topic = LESSON_PREFIX.matcher(firstLine).replaceFirst("");
        topic = REQUEST_PREFIX.matcher(topic).replaceFirst("");
        topic = NUMBERED_LESSON.matcher(topic).replaceFirst("")
                .replaceAll("[?？!.。]+$", "");
        topic = REQUEST_SUFFIX.matcher(topic).replaceFirst("")
                .replaceAll("[`*_#\"“”]", "")
                .trim();
        if (topic.isEmpty() || topic.length() > MAX_TOPIC_LENGTH) {
            return "Khái niệm vừa học";
        }
        return "\"" + topic + "\"";
    }

    private static String firstSection(String markdown) {
        if (markdown == null) {
            return null;
        }
        Matcher heading = PRACTICE_HEADING.matcher(markdown);
        if (!heading.find()) {
            return null;
        }
        int end = sectionEnd(markdown, heading.end());
        return markdown.substring(heading.start(), end);
    }

    private static String removeAllSections(String markdown) {
        String result = markdown;
        Matcher heading = PRACTICE_HEADING.matcher(result);
        while (heading.find()) {
            int end = sectionEnd(result, heading.end());
            result = (result.substring(0, heading.start()) + result.substring(end)).replaceAll("\\n{3,}", "\n\n");
            heading = PRACTICE_HEADING.matcher(result);
        }
        return result;
    }

    /** Next heading outside a code fence, or end of text. */
    private static int sectionEnd(String markdown, int from) {
        boolean inFence = false;
        int index = from;
        for (String line : markdown.substring(from).split("(?<=\\n)")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                inFence = !inFence;
            } else if (!inFence && index > from && ANY_HEADING.matcher(trimmed).lookingAt()) {
                return index;
            }
            index += line.length();
        }
        return markdown.length();
    }
}
