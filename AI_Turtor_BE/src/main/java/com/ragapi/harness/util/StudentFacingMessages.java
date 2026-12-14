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

    /** The question asks about code names that no material of the course mentions. */
    public static String namesNotInMaterial(String courseId, java.util.List<String> names) {
        String course = courseId == null || courseId.isBlank() ? "môn này" : "môn " + courseId.trim();
        String listed = names.stream().map(name -> "`" + name + "`")
                .collect(java.util.stream.Collectors.joining(", "));
        return "Tài liệu " + course + " không nhắc đến " + listed + ". "
                + "Có thể tên này chưa đúng hoặc không thuộc nội dung môn, nên mình không giải thích "
                + "để tránh đưa thông tin sai. Bạn kiểm tra lại tên, hoặc hỏi về khái niệm liên quan có trong tài liệu nhé.";
    }

    public static final String PREMISE_NOT_IN_MATERIAL =
            "Lưu ý: tài liệu môn học không nói như câu hỏi đang giả định. "
                    + "Dưới đây là những gì tài liệu thực sự trình bày về chủ đề này.";

    /** Puts the premise correction above a lesson, unless its opening already corrects it. */
    public static String withPremiseCorrection(String lesson) {
        if (lesson == null || lesson.isBlank()) {
            return lesson;
        }
        String opening = normalize(lesson.substring(0, Math.min(lesson.length(), 400)));
        if (opening.contains("tai lieu khong") || opening.contains("tai lieu chua")
                || opening.contains("giao trinh khong")) {
            return lesson;
        }
        return "> " + PREMISE_NOT_IN_MATERIAL + "\n\n" + lesson.stripLeading();
    }

    /** The question cites a chapter number the course does not have. */
    public static String chapterNotInMaterial(String courseId, int chapter, int highest) {
        String course = courseId == null || courseId.isBlank() ? "môn này" : "môn " + courseId.trim();
        return "Lưu ý: giáo trình " + course + " không có chương " + chapter
                + " (các chương được đánh số đến chương " + highest + "). "
                + "Dưới đây là nội dung tài liệu về chủ đề bạn hỏi.";
    }

    /** The question names code that no material of the course mentions, yet a related lesson exists. */
    public static String namesNotInMaterialNote(String courseId, java.util.List<String> names) {
        String course = courseId == null || courseId.isBlank() ? "môn này" : "môn " + courseId.trim();
        String listed = names.stream().map(name -> "`" + name + "`")
                .collect(java.util.stream.Collectors.joining(", "));
        return "Lưu ý: tài liệu " + course + " không nhắc đến " + listed
                + ". Dưới đây là nội dung gần nhất có trong tài liệu.";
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
     * What the grounded tutor replies, and nothing else, when the course material does not
     * let it teach the question. A protocol token, so the escalation never depends on wording.
     */
    public static final String NOT_IN_MATERIAL_MARKER = "[[NOT_IN_MATERIAL]]";

    public static boolean isInsufficientMaterialAnswer(String value) {
        return value != null && value.contains(NOT_IN_MATERIAL_MARKER);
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

    private static String normalize(String value) {
        return TextSanitizer.normalizeAccentInsensitive(value).toLowerCase(Locale.ROOT);
    }
}
