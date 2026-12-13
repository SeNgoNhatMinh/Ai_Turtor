package com.ragapi.statistics;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.NoSuchElementException;

/**
 * A student's own questions and correct rate per course, shown on their profile page.
 * It never returns other students; the statistics page stays ADMIN only.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Student Profile")
public class StudentCourseProgressController {

    private final LearningStatisticsService service;

    @GetMapping("/api/students/{userId}/course-progress")
    @Operation(summary = "Questions and correct rate per course (the student or an admin)")
    public ResponseEntity<?> courseProgress(@PathVariable String userId, Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthorized"));
        }
        if (!userId.equals(authentication.getName()) && !LearningStatisticsController.isAdmin(authentication)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Forbidden"));
        }
        try {
            return ResponseEntity.ok(Map.of("courses", service.courseProgress(userId)));
        } catch (NoSuchElementException error) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
        }
    }
}
