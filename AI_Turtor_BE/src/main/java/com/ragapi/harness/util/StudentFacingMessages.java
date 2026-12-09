package com.ragapi.harness.util;
import com.ragapi.util.TextSanitizer;

import java.util.Locale;

/**
 * Student-safe wording. Never expose LLM, quota, connection, provider, or infra details.
 */
public final class StudentFacingMessages {

    public static final String GENERATION_BUSY =
            "Tôi chưa soạn xong ý này từ tài liệu. Bạn bấm Thử lại giúp tôi, hoặc hỏi gọn hơn một ý nhé.";

    public static final String GENERATION_UNAVAILABLE =
            "Tôi chưa giảng được phần này lúc này. Bạn thử lại giúp tôi, hoặc gửi mentor nếu cần gấp nhé.";

    public static final String RAG_EMPTY =
            "Tôi chưa tổng hợp được câu trả lời từ tài liệu môn học cho câu hỏi này. Bạn thử diễn đạt lại câu hỏi, hoặc hỏi mentor nếu vẫn chưa rõ nhé.";

    public static final String CODE_MENTOR_BUSY =
            "Tôi chưa phân tích xong phần này. Bạn thử gửi lại đoạn code hoặc lỗi cụ thể hơn, hoặc thử lại sau vài giây nhé.";

    public static String noMatchingStudyUnit() {
        return "Tài liệu môn chưa có chương khớp với phần bạn muốn học. "
                + "Bạn hãy hỏi đúng tên khái niệm trong sách, hoặc chọn một chương từ mục lục môn.";
    }

    public static String dailySessionComplete(String courseId) {
        String course = courseId == null || courseId.isBlank() ? "môn này" : "môn " + courseId.trim();
        return "Phiên học hôm nay của " + course
                + " đã hết. Cảm ơn bạn đã học cùng tôi. Bạn có thể hỏi môn khác, hoặc quay lại vào ngày mai.";
    }

    private StudentFacingMessages() {
    }

    public static boolean isUnavailableMessage(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String normalized = TextSanitizer.normalizeAccentInsensitive(value);
        return looksLikeUnavailable(normalized);
    }

    /**
     * LLM refusals that say the textbook omitted a topic. Do not cache or reuse them
     * after Senior-approved knowledge has been indexed for that course.
     */
    public static boolean isInsufficientMaterialAnswer(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String normalized = normalize(value);
        boolean mentionsMaterial = normalized.contains("tai lieu")
                || normalized.contains("course material")
                || normalized.startsWith("material ")
                || normalized.contains(" material ")
                || normalized.contains("materialid");
        boolean saysMissing = normalized.contains("khong de cap")
                || normalized.contains("khong nhac")
                || normalized.contains("khong bao gom")
                || normalized.contains("khong chua")
                || containsPhrase(normalized, "khong du")
                || normalized.contains("khong cung cap")
                || normalized.contains("khong the cung cap")
                || normalized.contains("khong co thong tin")
                || normalized.contains("khong co noi dung")
                || normalized.contains("khong co phan")
                || normalized.contains("khong co vi du")
                || normalized.contains("khong co mo ta")
                || normalized.contains("khong the tra loi")
                || normalized.contains("khong the trich")
                || normalized.contains("khong the giai thich")
                || normalized.contains("khong mo ta")
                || normalized.contains("does not mention")
                || normalized.contains("does not include")
                || normalized.contains("does not contain")
                || normalized.contains("do not include")
                || normalized.contains("not mentioned")
                || normalized.contains("not enough")
                || normalized.contains("insufficient");
        return mentionsMaterial && saysMissing;
    }

    private static boolean looksLikeUnavailable(String normalized) {
        String text = normalize(normalized);
        return text.equals(normalize(GENERATION_BUSY))
                || text.equals(normalize(GENERATION_UNAVAILABLE))
                || text.equals(normalize(RAG_EMPTY))
                || text.equals(normalize(CODE_MENTOR_BUSY))
                || text.contains("chua soan xong")
                || text.contains("xu ly hoi cham")
                || text.contains("chua tao duoc cau tra loi")
                || text.contains("chua giang duoc phan nay")
                || text.contains("chua phan tich xong");
    }

    /** "không đủ" must stay separate from "không được" and "không đúng". */
    private static boolean containsPhrase(String normalized, String phrase) {
        int from = 0;
        while (from < normalized.length()) {
            int found = normalized.indexOf(phrase, from);
            if (found < 0) {
                return false;
            }
            int end = found + phrase.length();
            boolean leftBoundary = found == 0 || !Character.isLetterOrDigit(normalized.charAt(found - 1));
            boolean rightBoundary = end >= normalized.length()
                    || !Character.isLetterOrDigit(normalized.charAt(end));
            if (leftBoundary && rightBoundary) {
                return true;
            }
            from = found + 1;
        }
        return false;
    }

    private static String normalize(String value) {
        return TextSanitizer.normalizeAccentInsensitive(value).toLowerCase(Locale.ROOT);
    }
}
