package com.ragapi.harness.memory;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Tells learning evidence apart from text that only looks like it, so the
 * course memory (and every view built from it) holds what the student did.
 *
 * <ul>
 *   <li>Questions: the web and mobile apps send some messages on the student's
 *       behalf (quiz reviews, practice checks). Those are not questions the
 *       student asked.</li>
 *   <li>Topics: "Hôm nay tôi muốn học bài X" is how a lesson was requested; the
 *       topic is X. Plan titles and summaries are not topics at all.</li>
 * </ul>
 */
public final class LearningMemoryText {

    private static final int MAX_TOPIC_LENGTH = 80;

    /** Openings of messages the apps send for the student (see the chat controllers). */
    private static final List<String> APP_PROMPT_PREFIXES = List.of(
            "ôn lại sau câu",
            "học sinh đã ",
            "mình điền bài tập có hướng dẫn",
            "hãy chấm:",
            "nhờ kiểm tra phần mình điền",
            "em đã chọn:"
    );
    private static final Pattern APP_PROMPT_MARKERS = Pattern.compile(
            "các lựa chọn:|em đã chọn:", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern LESSON_PREFIX = Pattern.compile(
            "^(?:đào sâu(?:\\s+bài\\s+\\d+)?|bài\\s+\\d+)\\s*[:.\\-]\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern STUDY_REQUEST_PREFIX = Pattern.compile(
            "^(?:hôm nay\\s+)?(?:tôi|mình|em)\\s+(?:muốn|cần)\\s+(?:học|tìm hiểu|ôn)(?:\\s+(?:bài|về|lại))*\\s*[:\\-]?\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Plan titles, summaries and default labels that were stored as if they were topics. */
    private static final List<Pattern> NOT_A_TOPIC = List.of(
            Pattern.compile("improvement plan", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^ai learning", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^tóm tắt", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("câu hỏi gần đây", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("^code mentor:", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(cải thiện|nắm vững|ôn tập|luyện tập)\\s", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            // Older Code Mentor turns stored this as a default, not from evidence of a weakness.
            Pattern.compile("^code debugging$", Pattern.CASE_INSENSITIVE)
    );

    private LearningMemoryText() {
    }

    /** True for a message an app sent on the student's behalf. */
    public static boolean isAppGeneratedPrompt(String text) {
        if (text == null || text.isBlank()) return false;
        String lower = text.strip().toLowerCase(Locale.ROOT);
        return APP_PROMPT_PREFIXES.stream().anyMatch(lower::startsWith)
                || APP_PROMPT_MARKERS.matcher(text).find();
    }

    /**
     * True when the tutor may hand this message to a teacher on its own. App prompts
     * (exercise submissions, quiz reviews) and "teach me X" requests from study
     * suggestions are for the AI to handle, not questions that stumped it.
     */
    public static boolean canAutoEscalate(String text) {
        if (text == null || text.isBlank() || isAppGeneratedPrompt(text)) return false;
        return !STUDY_REQUEST_PREFIX.matcher(text.strip()).lookingAt();
    }

    /**
     * The question as the student meant it, or {@code null} when the text is an
     * app-generated prompt. A lesson request keeps its topic ("Đào sâu: X" -> "X").
     */
    public static String studentQuestion(String text) {
        if (text == null || text.isBlank() || isAppGeneratedPrompt(text)) return null;
        String question = LESSON_PREFIX.matcher(text.strip()).replaceFirst("").strip();
        return question.isEmpty() ? null : question;
    }

    /**
     * The topic a stored value names, or {@code null} when it is not a topic
     * (plan title, summary, default label, or a whole sentence).
     */
    public static String studyTopic(String text) {
        if (text == null) return null;
        String original = text.replaceAll("\\s+", " ").strip();
        if (original.isEmpty() || isAppGeneratedPrompt(original)) return null;
        String topic = STUDY_REQUEST_PREFIX.matcher(LESSON_PREFIX.matcher(original).replaceFirst(""))
                .replaceFirst("").strip();
        if (topic.length() < 2 || topic.length() > MAX_TOPIC_LENGTH) return null;
        for (Pattern pattern : NOT_A_TOPIC) {
            if (pattern.matcher(topic).find()) return null;
        }
        // Re-capitalize only what was mid-sentence; names like "jsp" stay as written.
        if (!topic.equals(original)) {
            topic = topic.substring(0, 1).toUpperCase(Locale.forLanguageTag("vi")) + topic.substring(1);
        }
        return topic;
    }
}
