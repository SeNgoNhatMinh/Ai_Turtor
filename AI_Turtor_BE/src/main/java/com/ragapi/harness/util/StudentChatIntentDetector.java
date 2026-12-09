package com.ragapi.harness.util;
import com.ragapi.util.TextSanitizer;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Distinguishes student chat intents for routing: greetings, off-topic policy,
 * study-start, and question-shaped academic asks. Topic names are not listed here.
 */
public final class StudentChatIntentDetector {

    /**
     * Weather and identity small talk. These must not enter course RAG or create a mentor ticket.
     * Kept separate from class logistics so the reply does not tell the student to ask a teacher.
     */
    /**
     * "Nay mình học Java Servlet" — start a topic path, not a definition dump.
     * Requires a start phrase plus "học", and must not be a definition question.
     */
    private static final Pattern TOPIC_STUDY_START = Pattern.compile(
            "(?:^|\\s)(?:nay|hom nay)(?:\\s+(?:minh|em|toi|to))?(?:\\s+muon)?\\s+hoc(?!\\s+(?:gi|cham|khong|voi)\\b)"
                    + "|(?:^|\\s)(?:minh|em|toi|to)\\s+muon\\s+hoc\\b"
                    + "|(?:^|\\s)bat dau\\s+hoc\\b"
                    + "|(?:^|\\s)hoc\\s+(?:ve|phan|chuong|bai)\\b"
    );

    /**
     * Lead-in of a study request that still needs a subject. Longer phrases come first.
     */
    private static final Pattern TOPICLESS_STUDY_LEAD = Pattern.compile(
            "^(?:(?:hom nay|nay)(?: minh| em| toi| to)?(?: muon)? hoc"
                    + "|(?:minh|em|toi|to) muon hoc"
                    + "|(?:minh|em|toi|to) muon on"
                    + "|bat dau hoc"
                    + "|bat dau phien hoc"
                    + "|hoc ve"
                    + "|hoc phan"
                    + "|hoc chuong"
                    + "|hoc bai"
                    + "|hoc di"
                    + "|day minh"
                    + "|day em"
                    + "|giang bai"
                    + "|on bai"
                    + "|cho minh hoc"
                    + "|cho em hoc)\\b"
    );
    private static final Set<String> STUDY_TOPIC_FILLERS = Set.of(
            "ve", "phan", "chuong", "bai", "mot", "chut", "cai", "gi", "do", "nay",
            "nhe", "voi", "minh", "em", "toi", "di", "nao", "giup", "cach", "tao",
            "hom", "muon", "hoc", "ban", "oi", "thoi", "tiep", "cho"
    );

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

    /**
     * Short, context-dependent turns. No course topic names — only how the student continues.
     */
    private static final Pattern DEPENDENT_FOLLOW_UP = Pattern.compile(
            "con .{0,40}thi sao"
                    + "|the con\\b"
                    + "|roi sao\\b"
                    + "|(?:co\\s+)?vi\\s+du(?:\\s+(?:ko|khong|di|nhe|voi|duoc\\s+khong|giup(?:\\s+(?:minh|em))?))?\\s*[?!.]*$"
                    + "|cho(?:\\s+mot)?\\s+vi\\s+du"
                    + "|them\\s+vi\\s+du"
                    + "|vi\\s+du\\s*[?!.]*$"
                    + "|(?:^|\\s)(?:phan do|cai do|cho do)\\b"
                    + "|(?:^|\\s)tiep(?:\\s+di|\\s+tuc)?$"
                    + "|chua hieu"
                    + "|chua ro"
                    + "|giai thich lai"
                    + "|giai thich them"
                    + "|noi ro hon"
                    + "|chi tiet hon"
                    + "|tung\s+phuong\s+phap"
                    + "|ca\s+hai\s+(?:cach|phuong\s+phap)"
                    + "|hieu roi"
                    + "|sang bai"
                    + "|bai tiep"
    );

    private static final String[] THIN_FOLLOW_UP_FILLERS = {
            "co", "ko", "khong", "di", "nhe", "voi", "minh", "em", "cho", "them", "mot",
            "cai", "do", "nay", "the", "sao", "thi", "roi", "va", "hay", "duoc", "giup",
            "ve", "phan", "nua", "ah", "uhm", "ok", "pls", "please", "nha", "hoi", "da",
            "a", "la", "gi", "cua", "nao", "nhe", "duoc", "khong"
    };

    /**
     * Question-shape markers only. Course topic names (servlet, SQL, OOP, …) must not
     * appear here — those are answered by RAG after intent is known.
     */
    private static final String[] QUESTION_SHAPE_MARKERS = {
            "la gi", "what is", "what are", "explain", "giai thich", "define", "definition",
            "khai niem", "dinh nghia", "concept",
            "khac nhau", "khac gi", "so sanh", "compare", "difference",
            "vi du", "example",
            "khi nao dung", "duoc dung khi nao", "dung de lam gi", "vai tro cua", "muc dich",
            "vong doi", "lifecycle", "gom cac", "gom nhung", "ham nao", "phuong thuc nao",
            "method nao", "hoat dong nhu the nao", "lam viec nhu the nao",
            "giup minh hieu", "giup em hieu", "hieu khai niem",
            "theo tai lieu", "trong mon", "course material", "bai giang", "chapter", "slide"
    };

    private StudentChatIntentDetector() {
    }

    public static boolean isStudyPlanningInteraction(String question) {
        return matchesStudyPlanningPhrase(normalize(question));
    }

    /**
     * Student wants to begin studying a topic and should receive a numbered lesson path
     * grounded in course materials, not a single definition dump.
     */
    public static boolean isTopicStudyStart(String question) {
        String normalized = normalize(question);
        if (normalized.isBlank()
                || isLessonDeepPath(normalized)
                || isLessonDeepTeach(normalized)
                || isLessonStart(normalized)
                || hasDefinitionAsk(normalized)) {
            return false;
        }
        return TOPIC_STUDY_START.matcher(normalized).find();
    }

    /**
     * A study-start with no subject, such as "Hôm nay mình muốn học".
     * This is not a missing-material case and must not be escalated to a mentor.
     */
    public static boolean isTopiclessStudyRequest(String question) {
        String normalized = normalize(question);
        if (normalized.isBlank() || normalized.length() > 80) {
            return false;
        }
        if (isLessonStart(normalized)
                || isLessonDeepPath(normalized)
                || isLessonDeepTeach(normalized)
                || hasDefinitionAsk(normalized)) {
            return false;
        }
        Matcher lead = TOPICLESS_STUDY_LEAD.matcher(normalized);
        if (!lead.lookingAt()) {
            return false;
        }
        return !hasStudyTopic(normalized.substring(lead.end()));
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

    /**
     * A turn that only makes sense with the previous lesson (e.g. "còn response thì sao?").
     * Never used to override greetings, schedule/grade policy, or an explicit new topic.
     */
    public static boolean isDependentFollowUp(String question) {
        String normalized = normalize(question);
        if (normalized.isBlank() || normalized.length() > 100) {
            return false;
        }
        if (isTopicStudyStart(question)
                || isLessonDeepPath(question)
                || isLessonDeepTeach(question)
                || isLessonStart(question)
                || isStudyPlanningInteraction(question)) {
            return false;
        }
        return DEPENDENT_FOLLOW_UP.matcher(normalized).find() || isThinContextAsk(normalized);
    }

    /**
     * Short asks whose only content is "example / explain that" — they need the previous
     * student question for retrieval (e.g. "có ví dụ ko?" after Servlet Specification).
     */
    private static boolean isThinContextAsk(String normalized) {
        if (normalized.length() > 80) {
            return false;
        }
        String stripped = normalized;
        for (String marker : QUESTION_SHAPE_MARKERS) {
            stripped = stripped.replace(marker, " ");
        }
        for (String filler : THIN_FOLLOW_UP_FILLERS) {
            stripped = stripped.replaceAll("(?<![\\p{L}\\p{N}])" + Pattern.quote(filler) + "(?![\\p{L}\\p{N}])", " ");
        }
        stripped = stripped.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        if (stripped.isBlank()) {
            return true;
        }
        for (String token : stripped.split("\\s+")) {
            if (token.length() >= 3) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasStudyTopic(String remainder) {
        if (remainder == null || remainder.isBlank()) {
            return false;
        }
        for (String token : remainder.trim().split("\\s+")) {
            String word = token.replaceAll("^[^a-z0-9]+|[^a-z0-9]+$", "");
            if (word.length() >= 3 && !STUDY_TOPIC_FILLERS.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasDefinitionAsk(String normalized) {
        return containsAny(normalized,
                "la gi", "giai thich", "what is", "what are", "explain", "define",
                "khac nhau", "so sanh", "compare", "difference");
    }

    private static boolean matchesStudyPlanningPhrase(String normalized) {
        return containsWholePhrase(normalized, "nen hoc gi")
                || containsWholePhrase(normalized, "hoc gi tiep")
                || containsWholePhrase(normalized, "on gi")
                || containsWholePhrase(normalized, "minh yeu mon nay")
                || containsWholePhrase(normalized, "khong biet bat dau");
    }

    private static boolean containsWholePhrase(String text, String phrase) {
        return Pattern.compile(
                "(?<![\\p{L}\\p{N}])" + Pattern.quote(phrase) + "(?![\\p{L}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
        ).matcher(text).find();
    }

    private static String normalize(String question) {
        return TextSanitizer.normalizeAccentInsensitive(question == null ? "" : question.trim())
                .replace('đ', 'd')
                .replace('Đ', 'd')
                .toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}
