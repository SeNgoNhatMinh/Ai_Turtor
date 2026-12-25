package com.ragapi.harness.util;
import com.ragapi.util.TextSanitizer;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Recognises the app's own lesson protocol messages, the texts the chat UI sends when a
 * student clicks a numbered lesson ("Bắt đầu bài 2: …", "Đào sâu bài 2: …").
 * What a free-text message means is decided by the course context layer, not here.
 */
public final class StudentChatIntentDetector {

    private static final Pattern LESSON_START = Pattern.compile(
            "bat dau\\s+bai\\s+\\d+"
                    + "|hoc ngay\\s+bai\\s+\\d+"
                    + "|(?:^|\\s)bai\\s+\\d+\\b"
                    + "|on tap\\s+phan\\b"
    );

    /** Student asked for deeper angles of the current numbered lesson, not the next Bài. */
    private static final Pattern LESSON_DEEP_PATH = Pattern.compile(
            "(?:goi y\\s+)?hoc\\s+chuyen\\s+sau\\s+bai\\s+\\d+"
    );

    /** Student picked one deeper angle of the current numbered lesson. */
    private static final Pattern LESSON_DEEP_TEACH = Pattern.compile(
            "dao\\s+sau\\s+bai\\s+\\d+"
    );

    private static final Pattern PRACTICE_REQUEST = Pattern.compile(
            "(?:^|\\b)(?:cho(?:\\s+(?:toi|minh|em))?|tao|ra|lam|xin|muon|can)\\s+"
                    + "(?:(?:mot|vai|nhung|them)\\s+)?(?:bai\\s+tap|cau\\s+hoi|quiz|trac\\s+nghiem)\\b"
                    + "|(?:^|\\b)(?:luyen\\s+tap|kiem\\s+tra\\s+kien\\s+thuc|practice\\s+(?:questions|exercises)|quiz\\s+me|give\\s+me\\s+(?:practice\\s+)?(?:questions|exercises|a\\s+quiz))\\b"
    );
    private static final Pattern PRACTICE_TOPIC = Pattern.compile(
            "(?iu)(?:\\bvề\\b|\\bve\\b|\\babout\\b|\\bon\\b|\\bchủ\\s+đề\\b)\\s+(.+)$"
    );
    private static final Pattern LEARNING_PATH_REQUEST = Pattern.compile(
            "(?:\\blo trinh\\b|\\bke hoach hoc\\b|\\bdanh sach bai\\b"
                    + "|\\broadmap\\b|\\blearning path\\b|\\bstudy plan\\b)"
    );

    private StudentChatIntentDetector() {
    }

    /**
     * Student wants deeper sub-topics of the current numbered lesson, not a new roadmap
     * and not the next Bài.
     */
    public static boolean isLessonDeepPath(String question) {
        String normalized = normalize(question);
        if (normalized.isBlank() || isLessonDeepTeach(normalized)) {
            return false;
        }
        return LESSON_DEEP_PATH.matcher(normalized).find();
    }

    /**
     * Student picked one deeper angle ("Đào sâu bài N: …") of the current numbered lesson.
     */
    public static boolean isLessonDeepTeach(String question) {
        String normalized = normalize(question);
        if (normalized.isBlank()) {
            return false;
        }
        return LESSON_DEEP_TEACH.matcher(normalized).find();
    }

    /**
     * Student picked a numbered lesson ("Bắt đầu bài 1: …") and should be taught that lesson.
     */
    public static boolean isLessonStart(String question) {
        String normalized = normalize(question);
        if (normalized.isBlank() || isLessonDeepPath(normalized) || isLessonDeepTeach(normalized)) {
            return false;
        }
        return LESSON_START.matcher(normalized).find();
    }

    /** An exercise request must never be converted into a course roadmap. */
    public static boolean isPracticeRequest(String question) {
        return PRACTICE_REQUEST.matcher(normalize(question)).find();
    }

    /** A topic explicitly supplied with the exercise request, if any. */
    public static String explicitPracticeTopic(String question) {
        if (!isPracticeRequest(question)) return null;
        java.util.regex.Matcher matcher = PRACTICE_TOPIC.matcher(question == null ? "" : question.strip());
        return matcher.find() && !matcher.group(1).isBlank() ? matcher.group(1).strip() : null;
    }

    /** An explicit request for a course path, rather than a lesson on a named topic. */
    public static boolean isLearningPathRequest(String question) {
        return LEARNING_PATH_REQUEST.matcher(normalize(question)).find();
    }

    private static String normalize(String question) {
        return TextSanitizer.normalizeAccentInsensitive(question == null ? "" : question.trim())
                .replace('đ', 'd')
                .replace('Đ', 'd')
                .toLowerCase(Locale.ROOT);
    }
}
