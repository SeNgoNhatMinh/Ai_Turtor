package com.ragapi.statistics;

import com.ragapi.statistics.StatisticsModels.Viewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Read-only learning statistics. The main SecurityConfig only requires a login
 * for this path; the role rules are checked here so the main security setup is
 * not changed:
 * <ul>
 *   <li>/me: any logged-in user, about themselves (the Student page);</li>
 *   <li>/courses, /courses/{id}: Teacher (own classes only), Senior Mentor, Admin;</li>
 *   <li>/overview, /students, /students/{id}, /teachers, /seniors: Admin.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/learning-statistics")
@RequiredArgsConstructor
@Tag(name = "Learning Statistics", description = "Questions, understanding-check answers, correct rate, sessions and levels")
public class LearningStatisticsController {

    private static final Set<String> COURSE_ROLES = Set.of("TEACHER", "MENTOR", "SENIOR_MENTOR", "ADMIN");
    private static final Set<String> FULL_ACCESS_ROLES = Set.of("SENIOR_MENTOR", "ADMIN");

    private final LearningStatisticsService service;

    @GetMapping("/me")
    @Operation(summary = "My own learning statistics, one row per course")
    public ResponseEntity<?> me(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        Viewer viewer = viewer(authentication);
        return handle(viewer, null, () -> service.studentDetail(viewer.userId(), from, to));
    }

    @GetMapping("/courses")
    @Operation(summary = "One row per course: students, questions, correct / wrong answers, correct rate, sessions, levels")
    public ResponseEntity<?> courses(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        Viewer viewer = viewer(authentication);
        return handle(viewer, COURSE_ROLES, () -> Map.of("courses", service.courses(viewer, from, to)));
    }

    @GetMapping("/courses/{courseId}")
    @Operation(summary = "One course with one row per student; classId is optional")
    public ResponseEntity<?> course(
            @PathVariable String courseId,
            @RequestParam(required = false) String classId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        Viewer viewer = viewer(authentication);
        return handle(viewer, COURSE_ROLES, () -> service.courseDetail(viewer, courseId, classId, from, to));
    }

    @GetMapping("/overview")
    @Operation(summary = "Whole-system totals (Admin)")
    public ResponseEntity<?> overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return handle(viewer(authentication), Set.of("ADMIN"), () -> service.overview(from, to));
    }

    @GetMapping("/students")
    @Operation(summary = "Every student with totals over all courses (Admin)")
    public ResponseEntity<?> students(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return handle(viewer(authentication), Set.of("ADMIN"), () -> Map.of("students", service.students(from, to)));
    }

    @GetMapping("/students/{studentId}")
    @Operation(summary = "One student, one row per course (Admin)")
    public ResponseEntity<?> student(
            @PathVariable String studentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return handle(viewer(authentication), Set.of("ADMIN"), () -> service.studentDetail(studentId, from, to));
    }

    @GetMapping("/teachers")
    @Operation(summary = "Every teacher: classes, learning totals of their students, escalations (Admin)")
    public ResponseEntity<?> teachers(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return handle(viewer(authentication), Set.of("ADMIN"), () -> Map.of("teachers", service.teachers(from, to)));
    }

    @GetMapping("/seniors")
    @Operation(summary = "Every Senior Mentor and the review work they did (Admin)")
    public ResponseEntity<?> seniors(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return handle(viewer(authentication), Set.of("ADMIN"), () -> Map.of("seniors", service.seniors(from, to)));
    }

    /** allowedRoles == null: any logged-in user. */
    private ResponseEntity<?> handle(Viewer viewer, Set<String> allowedRoles, Supplier<Object> action) {
        if (viewer.userId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthorized"));
        }
        if (allowedRoles != null && !allowedRoles.contains(viewer.role())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Forbidden"));
        }
        try {
            return ResponseEntity.ok(action.get());
        } catch (NoSuchElementException error) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
        } catch (SecurityException error) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", error.getMessage()));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
    }

    /** The JWT filter sets the user id as name and one ROLE_x authority (plus ROLE_TEACHER for MENTOR). */
    static Viewer viewer(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return new Viewer(null, null, false);
        }
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(value -> value != null && value.startsWith("ROLE_"))
                .map(value -> value.substring("ROLE_".length()))
                .toList();
        String role = roles.stream().filter(FULL_ACCESS_ROLES::contains).findFirst()
                .orElse(roles.isEmpty() ? null : roles.get(0));
        return new Viewer(authentication.getName(), role, role != null && FULL_ACCESS_ROLES.contains(role));
    }
}
