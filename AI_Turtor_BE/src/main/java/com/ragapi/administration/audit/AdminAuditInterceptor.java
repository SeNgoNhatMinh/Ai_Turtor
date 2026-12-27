package com.ragapi.administration.audit;

import com.ragapi.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Writes one audit row for every change an ADMIN makes under the admin management paths. */
@Component
public class AdminAuditInterceptor implements HandlerInterceptor {

    static final String TARGET_NAME = AdminAuditInterceptor.class.getName() + ".targetName";
    private static final List<String> PERSON_VARIABLES = List.of("userId", "studentId", "teacherId");
    /** Path variables shown as the target, in this order. */
    private static final List<String> TARGET_VARIABLES = List.of(
            "code", "courseId", "classId", "enrollmentId", "userId", "studentId", "teacherId", "mentorId",
            "escalationId", "materialId", "providerId", "id");
    private static final Pattern SECRET_QUERY = Pattern.compile("(?i)(password|token|secret)[^&]*");

    private final AdminAuditWriter writer;
    private final Clock clock;

    public AdminAuditInterceptor(AdminAuditWriter writer, Clock clock) {
        this.writer = writer;
        this.clock = clock;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (logged(request)) {
            Map<String, String> variables = variables(request);
            for (String name : PERSON_VARIABLES) {
                String userId = variables.get(name);
                if (userId != null) {
                    writer.person(userId).map(AdminAuditInterceptor::display)
                            .ifPresent(display -> request.setAttribute(TARGET_NAME, display));
                    break;
                }
            }
            String pattern = pattern(request);
            if (request.getAttribute(TARGET_NAME) == null && pattern != null && pattern.startsWith("/api/admin/announcements/")) {
                writer.announcementTitle(variables.get("id")).ifPresent(title -> request.setAttribute(TARGET_NAME, title));
            }
            if (request.getAttribute(TARGET_NAME) == null && pattern != null
                    && pattern.startsWith("/api/admin/password-reset-requests/")) {
                writer.passwordResetUserId(variables.get("id")).flatMap(writer::person)
                        .map(AdminAuditInterceptor::display)
                        .ifPresent(display -> request.setAttribute(TARGET_NAME, display));
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception ex) {
        if (!logged(request)) return;
        String pattern = pattern(request);
        AuditCatalog.Entry entry = AuditCatalog.describe(request.getMethod(), pattern);
        int status = ex != null && response.getStatus() < 400 ? 500 : response.getStatus();
        Object targetName = request.getAttribute(TARGET_NAME);
        writer.write(AdminAuditLog.builder()
                .id(UUID.randomUUID().toString())
                .at(LocalDateTime.now(clock))
                .actorId(authentication().getName())
                .action(entry.action())
                .targetType(entry.target().name())
                .label(entry.label())
                .targetId(targetId(variables(request)))
                .targetName(targetName == null ? null : targetName.toString())
                .method(request.getMethod())
                .path(request.getRequestURI())
                .query(safeQuery(request.getQueryString()))
                .statusCode(status)
                .success(status < 400)
                .build());
    }

    private boolean logged(HttpServletRequest request) {
        return AuditCatalog.isWrite(request.getMethod())
                && isAdmin(authentication())
                && AuditCatalog.isLoggedPath(request.getRequestURI(), pattern(request));
    }

    private static Authentication authentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    static boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private static String pattern(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? null : pattern.toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> variables(HttpServletRequest request) {
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        return variables instanceof Map<?, ?> map ? (Map<String, String>) map : Map.of();
    }

    static String targetId(Map<String, String> variables) {
        List<String> parts = new ArrayList<>();
        for (String name : TARGET_VARIABLES) {
            String value = variables.get(name);
            if (value != null && !value.isBlank()) parts.add(value);
        }
        return parts.isEmpty() ? null : String.join(" / ", parts);
    }

    static String safeQuery(String query) {
        if (query == null || query.isBlank()) return null;
        String safe = SECRET_QUERY.matcher(query).replaceAll("$1=***");
        return safe.length() > 300 ? safe.substring(0, 300) : safe;
    }

    private static String display(User user) {
        String name = user.getFullName() == null || user.getFullName().isBlank() ? null : user.getFullName();
        String code = user.getStudentCode();
        if (name == null) return user.getEmail();
        return code == null ? name : name + " (" + code + ")";
    }
}
