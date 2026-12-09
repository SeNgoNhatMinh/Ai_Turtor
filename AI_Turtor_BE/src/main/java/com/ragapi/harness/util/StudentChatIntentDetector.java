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

    private static String normalize(String question) {
        return TextSanitizer.normalizeAccentInsensitive(question == null ? "" : question.trim())
                .replace('đ', 'd')
                .replace('Đ', 'd')
                .toLowerCase(Locale.ROOT);
    }
}
