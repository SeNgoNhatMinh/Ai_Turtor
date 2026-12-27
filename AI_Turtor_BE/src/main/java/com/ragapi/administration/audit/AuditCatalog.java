package com.ragapi.administration.audit;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Which admin requests are written to the audit log, and the label shown for each.
 * Keys are the HTTP method plus the Spring path pattern that served the request.
 */
public final class AuditCatalog {

    public enum TargetType {
        ACCOUNT, PROFILE, MENTOR, ESCALATION, COURSE, CLASS, ENROLLMENT, SEMESTER,
        ANNOUNCEMENT, MATERIAL, AI_SETTING, OTHER
    }

    public record Entry(String action, TargetType target, String label) {
    }

    /** Paths an admin changes data through. Other paths (AI chat, quizzes, sign-in) are not logged. */
    static final List<String> LOGGED_PREFIXES = List.of(
            "/api/admin/", "/api/academic/", "/api/mentors", "/api/courses/", "/api/staff/", "/api/students/");

    /** Requests under the logged paths that change nothing. */
    static final List<String> NOT_LOGGED_PATTERNS = List.of(
            "/api/courses/{courseId}/materials/url-toc",
            "/api/courses/{courseId}/materials/{materialId}/download-ticket",
            "/api/admin/courses/{courseId}/llm-context/test",
            "/api/admin/student-accounts/import/preview");

    private static final Map<String, Entry> ENTRIES = new HashMap<>();

    static {
        TargetType t;
        t = TargetType.ACCOUNT;
        put("DELETE", "/api/admin/users/{userId}", "DELETE", t, "Xóa tài khoản");
        put("PATCH", "/api/admin/users/{userId}", "UPDATE", t, "Sửa tài khoản (khóa, mở khóa, vai trò)");
        put("PUT", "/api/admin/users/{userId}/reset-password", "UPDATE", t, "Đặt lại mật khẩu");
        put("PATCH", "/api/admin/teachers/{teacherId}/role", "UPDATE", t, "Đổi vai trò giảng viên");
        put("POST", "/api/admin/student-accounts/import", "CREATE", t, "Tạo tài khoản sinh viên từ Excel");
        put("PUT", "/api/admin/password-reset-requests/{id}/reset", "UPDATE", t, "Đặt lại mật khẩu theo yêu cầu quên mật khẩu");
        put("PUT", "/api/admin/password-reset-requests/{id}/close", "UPDATE", t, "Đóng yêu cầu quên mật khẩu");

        put("POST", "/api/admin/outreach/students/{studentId}/message", "CREATE", t, "Nhắn tin cho sinh viên");

        t = TargetType.PROFILE;
        put("PUT", "/api/students/{userId}/profile-details", "UPDATE", t, "Sửa hồ sơ sinh viên");
        put("DELETE", "/api/admin/student-profiles/{userId}", "DELETE", t, "Xóa hồ sơ sinh viên");
        put("PUT", "/api/staff/{userId}/profile-details", "UPDATE", t, "Sửa hồ sơ giảng viên");
        put("DELETE", "/api/admin/staff-profiles/{userId}", "DELETE", t, "Xóa hồ sơ giảng viên");

        t = TargetType.MENTOR;
        put("POST", "/api/mentors/import", "CREATE", t, "Import giảng viên nhận hỗ trợ từ Excel");
        put("PATCH", "/api/admin/mentors/{mentorId}", "UPDATE", t, "Sửa giảng viên nhận hỗ trợ");
        put("DELETE", "/api/admin/mentors/{mentorId}", "DELETE", t, "Xóa giảng viên nhận hỗ trợ");

        put("DELETE", "/api/admin/mentor-escalations/{escalationId}", "DELETE", TargetType.ESCALATION,
                "Hủy yêu cầu hỗ trợ");
        put("POST", "/api/admin/outreach/questions/{escalationId}/remind", "CREATE", TargetType.ESCALATION,
                "Nhắc giảng viên trả lời");

        t = TargetType.COURSE;
        for (String base : List.of("/api/academic/courses", "/api/admin/courses")) {
            put("POST", base, "CREATE", t, "Tạo môn học");
            put("PUT", base + "/{courseId}", "UPDATE", t, "Sửa môn học");
            put("DELETE", base + "/{courseId}", "DELETE", t, "Xóa môn học");
        }
        put("PATCH", "/api/admin/courses/{courseId}/complete", "UPDATE", t, "Đánh dấu môn học hoàn tất");
        put("PUT", "/api/admin/courses/{courseId}/learning-guide", "UPDATE", t, "Sửa hướng dẫn học của môn");
        put("POST", "/api/admin/courses/{courseId}/learning-guide/approve", "UPDATE", t, "Duyệt hướng dẫn học của môn");
        put("POST", "/api/admin/courses/{courseId}/learning-guide/reject", "UPDATE", t, "Từ chối hướng dẫn học của môn");
        put("POST", "/api/admin/courses/{courseId}/learning-guide/regenerate", "UPDATE", t, "Tạo lại hướng dẫn học của môn");
        put("POST", "/api/admin/courses/learning-guides/regenerate-all", "UPDATE", t, "Tạo lại hướng dẫn học của mọi môn");

        t = TargetType.CLASS;
        put("POST", "/api/academic/class-sections", "CREATE", t, "Tạo hoặc cập nhật lớp học phần");
        put("POST", "/api/admin/class-sections", "CREATE", t, "Tạo hoặc cập nhật lớp học phần");
        put("POST", "/api/admin/courses/{courseId}/class-sections", "CREATE", t, "Tạo hoặc cập nhật lớp học phần");
        for (String base : List.of("/api/academic/courses", "/api/admin/courses")) {
            put("PUT", base + "/{courseId}/class-sections/{classId}", "UPDATE", t, "Sửa lớp học phần");
            put("DELETE", base + "/{courseId}/class-sections/{classId}", "DELETE", t, "Xóa lớp học phần");
        }
        put("PATCH", "/api/admin/courses/{courseId}/class-sections/{classId}/complete", "UPDATE", t,
                "Đánh dấu lớp học phần hoàn tất");

        t = TargetType.ENROLLMENT;
        for (String base : List.of("/api/academic/enrollments", "/api/admin/enrollments")) {
            put("POST", base, "CREATE", t, "Ghi danh sinh viên");
            put("PUT", base + "/{enrollmentId}", "UPDATE", t, "Sửa ghi danh");
            put("DELETE", base + "/{enrollmentId}", "DELETE", t, "Xóa ghi danh");
        }
        for (String base : List.of("/api/admin/class-sections/{courseId}/{classId}/students",
                "/api/courses/{courseId}/class-sections/{classId}/students")) {
            put("POST", base, "CREATE", t, "Thêm sinh viên vào lớp");
            put("POST", base + "/import", "CREATE", t, "Import sinh viên vào lớp từ Excel");
            put("DELETE", base + "/{studentId}", "DELETE", t, "Xóa sinh viên khỏi lớp");
        }

        t = TargetType.SEMESTER;
        put("POST", "/api/admin/semesters", "CREATE", t, "Tạo học kỳ");
        put("PUT", "/api/admin/semesters/{code}", "UPDATE", t, "Sửa học kỳ");
        put("DELETE", "/api/admin/semesters/{code}", "DELETE", t, "Xóa học kỳ");
        put("PUT", "/api/admin/semesters/{code}/classes", "UPDATE", t, "Gán lớp vào học kỳ");

        t = TargetType.ANNOUNCEMENT;
        put("POST", "/api/admin/announcements", "CREATE", t, "Tạo thông báo");
        put("PUT", "/api/admin/announcements/{id}", "UPDATE", t, "Sửa thông báo");
        put("DELETE", "/api/admin/announcements/{id}", "DELETE", t, "Xóa thông báo");

        t = TargetType.MATERIAL;
        put("POST", "/api/courses/{courseId}/materials/upload", "CREATE", t, "Tải lên học liệu");
        put("POST", "/api/courses/{courseId}/materials/import-url", "CREATE", t, "Nhập học liệu từ website");
        put("PUT", "/api/courses/{courseId}/materials/{materialId}", "UPDATE", t, "Sửa học liệu");
        put("DELETE", "/api/courses/{courseId}/materials/{materialId}", "DELETE", t, "Xóa học liệu");
        put("POST", "/api/courses/{courseId}/materials/reindex", "UPDATE", t, "Reindex học liệu của môn");
        put("POST", "/api/courses/{courseId}/materials/{materialId}/reindex", "UPDATE", t, "Reindex một học liệu");

        t = TargetType.AI_SETTING;
        String providers = "/api/admin/llm-providers";
        put("PATCH", providers + "/{providerId}", "UPDATE", t, "Sửa nhà cung cấp AI");
        put("DELETE", providers + "/{providerId}", "DELETE", t, "Xóa nhà cung cấp AI");
        put("POST", providers + "/{providerId}/enable", "UPDATE", t, "Bật nhà cung cấp AI");
        put("POST", providers + "/{providerId}/disable", "UPDATE", t, "Tắt nhà cung cấp AI");
        put("POST", providers + "/{providerId}/restore", "UPDATE", t, "Khôi phục nhà cung cấp AI");
        put("POST", providers + "/reload", "UPDATE", t, "Nạp lại danh sách nhà cung cấp AI");
        put("PUT", "/api/admin/courses/{courseId}/llm-context", "UPDATE", t, "Sửa ngữ cảnh AI của môn");
        put("DELETE", "/api/admin/courses/{courseId}/llm-context", "DELETE", t, "Xóa ngữ cảnh AI của môn");
        put("PUT", "/api/admin/indexed-teaching-notes/{id}", "UPDATE", t, "Sửa kiến thức Senior đã index");
        put("DELETE", "/api/admin/indexed-teaching-notes/{id}", "DELETE", t, "Xóa kiến thức Senior đã index");
        put("POST", "/api/admin/materials/reindex-runs/current/stop", "UPDATE", t, "Dừng reindex học liệu");
    }

    private AuditCatalog() {
    }

    private static void put(String method, String pattern, String action, TargetType target, String label) {
        ENTRIES.put(method + " " + pattern, new Entry(action, target, label));
    }

    public static boolean isWrite(String method) {
        return "POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method) || "DELETE".equals(method);
    }

    public static boolean isLoggedPath(String path, String pattern) {
        if (path == null) return false;
        if (pattern != null && NOT_LOGGED_PATTERNS.contains(pattern)) return false;
        if (path.startsWith("/api/students/")) {
            return path.endsWith("/profile-details");
        }
        return LOGGED_PREFIXES.stream().anyMatch(path::startsWith);
    }

    /** A known request gets its own label; any other admin change under the logged paths is still kept. */
    public static Entry describe(String method, String pattern) {
        return Optional.ofNullable(ENTRIES.get(method + " " + pattern)).orElseGet(() -> new Entry(
                switch (method) {
                    case "POST" -> "CREATE";
                    case "DELETE" -> "DELETE";
                    default -> "UPDATE";
                },
                guessTarget(pattern),
                "Thao tác khác"));
    }

    static TargetType guessTarget(String pattern) {
        String p = pattern == null ? "" : pattern;
        if (p.contains("/llm") || p.contains("/indexed-teaching-notes") || p.contains("reindex")) return TargetType.AI_SETTING;
        if (p.contains("/materials") || p.contains("material-import")) return TargetType.MATERIAL;
        if (p.contains("/semesters")) return TargetType.SEMESTER;
        if (p.contains("/announcements")) return TargetType.ANNOUNCEMENT;
        if (p.contains("/enrollments") || p.contains("/students")) return TargetType.ENROLLMENT;
        if (p.contains("/class-sections")) return TargetType.CLASS;
        if (p.contains("/courses")) return TargetType.COURSE;
        if (p.contains("/users")) return TargetType.ACCOUNT;
        return TargetType.OTHER;
    }

    static int size() {
        return ENTRIES.size();
    }
}
