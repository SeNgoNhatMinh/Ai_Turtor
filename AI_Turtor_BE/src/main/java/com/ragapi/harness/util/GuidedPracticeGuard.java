package com.ragapi.harness.util;

import com.ragapi.harness.answer.generation.SupportLevelPrompt;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guarantees exactly one "## Bài tập có hướng dẫn" section with fillable ____ blanks in a taught answer,
 * at every support level. The web client waits for this exercise and the quiz before it asks for a review.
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
     * Keeps the first usable practice section, drops duplicates or blank-less copies, and inserts a
     * level-appropriate fill-in exercise (before the sources heading) when the model wrote none.
     */
    public static String ensure(String markdown, String question, SupportLevelPrompt level) {
        return ensure(markdown, question, level, null);
    }

    /**
     * Same, with an exercise written for this lesson to use when the answer has none; the
     * generic template is used only when that is missing too.
     */
    public static String ensure(String markdown, String question, SupportLevelPrompt level, String writtenPractice) {
        if (markdown == null || markdown.isBlank()) {
            return markdown;
        }
        SupportLevelPrompt support = level == null ? SupportLevelPrompt.STANDARD : level;
        boolean usable = hasUsablePractice(markdown);
        String kept = usable ? firstSection(markdown) : null;
        String body = removeAllSections(markdown);
        String written = hasUsablePractice(writtenPractice) ? firstSection(writtenPractice).trim() : null;
        // Order: the answer's own exercise, then one written for this lesson, then one built from
        // the lesson's bold terms, then the generic template. Model-written exercises lose any hint
        // that states the expected answer.
        String practice = usable ? withoutAnswerHints(kept.trim())
                : written != null ? withoutAnswerHints(written)
                : fallback(question, support, body);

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
    /** "- **Mutual exclusion**: tài nguyên chỉ ..." taught in the explanation. */
    private static final Pattern TERM_DEFINITION = Pattern.compile(
            "(?mu)^\\s*(?:[-*+]|\\d+[.)])\\s+\\*\\*([^*\\n]{2,60})\\*\\*\\s*[:：–—-]\\s*(\\S[^\\n]{9,})$");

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

    static String fallback(String question, SupportLevelPrompt level) {
        return fallback(question, level, "");
    }

    /**
     * Without a model exercise, the lesson's own bold terms become a fill-in exercise
     * ("____: tài nguyên chỉ được một tiến trình nắm giữ"). Only when the lesson
     * names no terms does a generic topic exercise remain.
     */
    static String fallback(String question, SupportLevelPrompt level, String lesson) {
        String fromLesson = termExercise(lesson, level);
        if (fromLesson != null) {
            return fromLesson;
        }
        String topic = topicOf(question);
        StringBuilder lines = new StringBuilder();
        switch (level) {
            case HIGH_SUPPORT -> {
                lines.append("1. Ý chính của ").append(topic).append(": ____   (gợi ý: xem lại câu mở đầu phần giải thích)\n");
                lines.append("2. Ví dụ trong bài cho thấy ").append(topic).append(" giúp ____   (gợi ý: đọc lại từng dòng của ví dụ)\n");
            }
            case CHALLENGE -> {
                lines.append("1. Ý chính của ").append(topic).append(": ____\n");
                lines.append("2. Trường hợp áp dụng ").append(topic).append(": ____\n");
                lines.append("3. Một lỗi dễ mắc với ").append(topic).append(" là ____, vì ____\n");
                lines.append("4. Điểm khác giữa ").append(topic).append(" và khái niệm gần nhất trong bài: ____\n");
            }
            case STANDARD -> {
                lines.append("1. Ý chính của ").append(topic).append(": ____\n");
                lines.append("2. Trường hợp áp dụng ").append(topic).append(": ____\n");
                lines.append("3. Một lỗi dễ mắc với ").append(topic).append(" là ____   (gợi ý: xem lại phần giải thích ở trên)\n");
            }
        }
        return "## Bài tập có hướng dẫn\n\n"
                + "Điền vào các chỗ trống dựa trên phần vừa học.\n\n"
                + "```\n" + lines.toString().trim() + "\n```";
    }

    private static String termExercise(String lesson, SupportLevelPrompt level) {
        if (lesson == null || lesson.isBlank()) {
            return null;
        }
        java.util.Map<String, String> terms = new java.util.LinkedHashMap<>();
        Matcher matcher = TERM_DEFINITION.matcher(lesson);
        while (matcher.find()) {
            String term = matcher.group(1).trim();
            String definition = matcher.group(2).replaceAll("[*_`]+", "").trim();
            String key = term.toLowerCase(java.util.Locale.ROOT);
            // A definition that repeats its own term would show the answer.
            if (definition.toLowerCase(java.util.Locale.ROOT).contains(key) || terms.containsKey(key)) {
                continue;
            }
            if (definition.length() > 160) {
                definition = definition.substring(0, 157).trim() + "...";
            }
            terms.put(key, term + "\u0000" + definition);
        }
        int wanted = switch (level) {
            case HIGH_SUPPORT -> 2;
            case STANDARD -> 3;
            case CHALLENGE -> 4;
        };
        if (terms.size() < 2) {
            return null;
        }
        StringBuilder lines = new StringBuilder();
        int number = 0;
        for (String entry : terms.values()) {
            if (number == wanted) break;
            String[] parts = entry.split("\u0000", 2);
            number++;
            lines.append(number).append(". ____: ").append(parts[1]);
            if (level == SupportLevelPrompt.HIGH_SUPPORT) {
                // Unquoted on purpose: withoutAnswerHints drops hints that quote a term.
                lines.append("   (gợi ý: bắt đầu bằng chữ ")
                        .append(parts[0].substring(0, 1).toUpperCase(java.util.Locale.ROOT)).append(")");
            }
            lines.append('\n');
        }
        return "## Bài tập có hướng dẫn\n\n"
                + "Điền tên khái niệm đúng với từng mô tả trong phần vừa học.\n\n"
                + "```\n" + lines.toString().trim() + "\n```";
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
