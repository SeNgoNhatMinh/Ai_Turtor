package com.ragapi.statistics;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Supplier;

/**
 * Read-only learning statistics for the Admin statistics page. Only ADMIN may call
 * these APIs. The main SecurityConfig only requires a login for this path; the
 * ADMIN check is done here so the main security setup is not changed.
 */
@RestController
@RequestMapping("/api/learning-statistics")
@RequiredArgsConstructor
@Tag(name = "Learning Statistics", description = "Admin: use of the AI tutor, answer quality, sessions and support levels")
public class LearningStatisticsController {

    private final LearningStatisticsService service;
    private final LearningInsightsService insightsService;
    private final PracticeStatisticsService practiceService;
    private final ClassComparisonService classComparisonService;
    private final StudentTimelineService timelineService;
    private final ReplyTimeService replyTimeService;

    @GetMapping("/overview")
    @Operation(summary = "Whole-system totals")
    public ResponseEntity<?> overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> service.overview(from, to));
    }

    @GetMapping("/courses")
    @Operation(summary = "One row per course: students, questions, correct / wrong answers, correct rate, sessions, levels")
    public ResponseEntity<?> courses(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> Map.of("courses", service.courses(from, to)));
    }

    @GetMapping("/courses/{courseId}")
    @Operation(summary = "One course with one row per student; classId is optional")
    public ResponseEntity<?> course(
            @PathVariable String courseId,
            @RequestParam(required = false) String classId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> service.courseDetail(courseId, classId, from, to));
    }

    @GetMapping("/courses/{courseId}/classes")
    @Operation(summary = "The classes of one course side by side: students, use of the AI tutor, support levels, progress, quizzes")
    public ResponseEntity<?> courseClasses(
            @PathVariable String courseId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> classComparisonService.classes(courseId, from, to));
    }

    @GetMapping("/students")
    @Operation(summary = "Every student with totals over all courses")
    public ResponseEntity<?> students(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> Map.of("students", service.students(from, to)));
    }

    @GetMapping("/students/{studentId}")
    @Operation(summary = "One student, one row per course")
    public ResponseEntity<?> student(
            @PathVariable String studentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> service.studentDetail(studentId, from, to));
    }

    @GetMapping("/students/{studentId}/timeline")
    @Operation(summary = "One student course by course: sessions with their support level, quizzes, questions per day, questions sent to a teacher")
    public ResponseEntity<?> studentTimeline(
            @PathVariable String studentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> timelineService.timeline(studentId, from, to));
    }

    @GetMapping("/teachers")
    @Operation(summary = "Every teacher: classes, learning totals of their students, escalations")
    public ResponseEntity<?> teachers(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> Map.of("teachers", service.teachers(from, to)));
    }

    @GetMapping("/insights")
    @Operation(summary = "Use of the AI tutor by day, AI answer quality, student ratings and support-level progress")
    public ResponseEntity<?> insights(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> insightsService.insights(from, to));
    }

    @GetMapping("/seniors")
    @Operation(summary = "Every Senior Mentor and the review work they did")
    public ResponseEntity<?> seniors(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> Map.of("seniors", service.seniors(from, to)));
    }

    @GetMapping("/quizzes")
    @Operation(summary = "Self-practice quizzes: attempts, scores, unfinished quizzes, by week and by course")
    public ResponseEntity<?> quizzes(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> practiceService.quizzes(from, to));
    }

    @GetMapping("/attention")
    @Operation(summary = "Students who need a look: high support, support level got worse, low quiz scores, inactive, never used the AI tutor")
    public ResponseEntity<?> attention(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> practiceService.attention(from, to));
    }

    @GetMapping("/unused-classes")
    @Operation(summary = "Active classes with students where nobody has ever asked the AI tutor")
    public ResponseEntity<?> unusedClasses(Authentication authentication) {
        return adminOnly(authentication, classComparisonService::unusedClasses);
    }

    @GetMapping("/reply-times")
    @Operation(summary = "How long students wait for a teacher's first reply after picking the teacher, by teacher, the questions still waiting, and how many have no teacher yet")
    public ResponseEntity<?> replyTimes(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        return adminOnly(authentication, () -> replyTimeService.replyTimes(from, to));
    }

    private ResponseEntity<?> adminOnly(Authentication authentication, Supplier<Object> action) {
        if (authentication == null || authentication.getName() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthorized"));
        }
        if (!isAdmin(authentication)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Forbidden"));
        }
        try {
            return ResponseEntity.ok(action.get());
        } catch (NoSuchElementException error) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
    }

    static boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }
}
