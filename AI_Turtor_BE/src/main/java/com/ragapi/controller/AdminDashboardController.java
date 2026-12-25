package com.ragapi.controller;

import com.ragapi.util.ErrorStatus;

import com.ragapi.dto.AdminMentorUpdateRequest;
import com.ragapi.dto.AdminTeacherRoleUpdateRequest;
import com.ragapi.dto.AdminUserUpdateRequest;
import com.ragapi.entity.Mentor;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.entity.User;
import com.ragapi.service.admin.AdminDashboardService;
import com.ragapi.service.llm.AdminAiLogService;
import com.ragapi.service.notification.RealtimeEventService;
import com.ragapi.service.student.UserService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/admin")
@AllArgsConstructor
public class AdminDashboardController {
    private final AdminDashboardService adminDashboardService;
    private final AdminAiLogService adminAiLogService;
    private final RealtimeEventService realtimeEvents;
    private final UserService userService;

    @GetMapping("/ai-logs")
    public ResponseEntity<?> listAiLogs(@RequestParam(value = "studentId", required = false) String studentId,
            @RequestParam(value = "courseId", required = false) String courseId,
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size) {
        var logs = adminAiLogService.list(studentId, courseId, query, from, to);
        int safeSize = size == null ? logs.size() : Math.min(Math.max(size, 1), 100);
        int lastPage = logs.isEmpty() || safeSize == 0 ? 0 : (logs.size() - 1) / safeSize;
        int safePage = page == null ? 0 : Math.min(Math.max(page, 0), lastPage);
        int fromIndex = Math.min(safePage * safeSize, logs.size());
        int toIndex = size == null ? logs.size() : Math.min(fromIndex + safeSize, logs.size());
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("count", logs.size());
        body.put("totalElements", logs.size());
        body.put("page", safePage);
        body.put("size", size == null ? logs.size() : safeSize);
        body.put("summary", adminAiLogService.summary(logs));
        body.put("logs", new java.util.ArrayList<>(logs.subList(fromIndex, toIndex)));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/dashboard/stats")
    public ResponseEntity<?> getDashboardStats() {
        try {
            return ResponseEntity.ok(adminDashboardService.getDashboardStats());
        } catch (Exception e) {
            log.error("Error fetching dashboard stats", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/users")
    public ResponseEntity<?> listUsers(
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "role", required = false) String role,
            @RequestParam(value = "active", required = false) Boolean active,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size) {
        try {
            if (page != null || size != null) {
                return ResponseEntity.ok(adminDashboardService.pageUsers(
                        query,
                        role,
                        active,
                        page == null ? 0 : page,
                        size == null ? 20 : size));
            }
            List<User> users = adminDashboardService.filterUsers(query, role, active);
            return ResponseEntity.ok(Map.of("count", users.size(), "users", users));
        } catch (Exception e) {
            log.error("Error listing users", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/users/{userId}")
    public ResponseEntity<?> deleteUser(@PathVariable String userId,
                                        @RequestParam(value = "reason", required = false) String reason,
                                        Authentication authentication) {
        try {
            adminDashboardService.deleteUser(userId, authentication == null ? null : authentication.getName(), reason);
            realtimeEvents.publishToRoles(
                    List.of("ADMIN"),
                    // Keep the existing realtime event contract so open admin
                    // pages refresh; the payload exposes the new safe semantics.
                    "USER_DELETED",
                    "USER",
                    userId,
                    "DEACTIVATED",
                    Map.of("academicDataPreserved", true, "deletionMode", "TOMBSTONE")
            );
            return ResponseEntity.ok(Map.of(
                    "status", "DEACTIVATED",
                    "userId", userId,
                    "academicDataPreserved", true,
                    "message", "Account access and PII were revoked; learning and teaching records were preserved"
            ));
        } catch (Exception e) {
            log.error("Error deleting user", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    /** Sets a temporary password; the admin hands it over and the user changes it after signing in. */
    @PutMapping("/users/{userId}/reset-password")
    public ResponseEntity<?> resetUserPassword(@PathVariable String userId) {
        try {
            String temporaryPassword = userService.resetPasswordByAdmin(userId);
            return ResponseEntity.ok(Map.of(
                    "userId", userId,
                    "temporaryPassword", temporaryPassword,
                    "message", "Temporary password set; the user should change it after signing in"
            ));
        } catch (Exception e) {
            log.error("Error resetting password for user {}", userId, e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @PatchMapping("/users/{userId}")
    public ResponseEntity<?> updateUser(@PathVariable String userId, @RequestBody AdminUserUpdateRequest request,
                                        Authentication authentication) {
        try {
            User user = adminDashboardService.updateUser(userId, request,
                    authentication == null ? null : authentication.getName());
            return ResponseEntity.ok(user);
        } catch (Exception e) {
            log.error("Error updating user", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/mentors")
    public ResponseEntity<?> listMentors(
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "active", required = false) Boolean active,
            @RequestParam(value = "verified", required = false) Boolean verified,
            @RequestParam(value = "city", required = false) String city) {
        try {
            List<Mentor> mentors = adminDashboardService.filterMentors(query, active, verified, city);
            return ResponseEntity.ok(Map.of("count", mentors.size(), "mentors", mentors));
        } catch (Exception e) {
            log.error("Error listing mentors", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/mentors/{mentorId}")
    public ResponseEntity<?> deleteMentor(@PathVariable String mentorId) {
        try {
            adminDashboardService.deleteMentor(mentorId);
            return ResponseEntity.ok(Map.of("status", "DELETED", "mentorId", mentorId));
        } catch (Exception e) {
            log.error("Error deleting mentor", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @PatchMapping("/mentors/{mentorId}")
    public ResponseEntity<?> updateMentor(@PathVariable String mentorId,
                                              @RequestBody AdminMentorUpdateRequest request) {
        try {
            Mentor mentor = adminDashboardService.updateMentor(mentorId, request);
            return ResponseEntity.ok(mentor);
        } catch (Exception e) {
            log.error("Error updating mentor", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @PatchMapping("/teachers/{teacherId}/role")
    public ResponseEntity<?> updateTeacherRole(
            @PathVariable String teacherId,
            @RequestBody AdminTeacherRoleUpdateRequest request) {
        try {
            return ResponseEntity.ok(adminDashboardService.updateTeacherRole(teacherId, request));
        } catch (Exception e) {
            log.error("Error updating teacher role", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/mentor-escalations")
    public ResponseEntity<?> listMentorEscalations(
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "userId", required = false) String userId,
            @RequestParam(value = "mentorId", required = false) String mentorId,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        try {
            List<QuestionEscalation> escalations = adminDashboardService
                    .filterMentorEscalations(status, userId, mentorId, from, to);
            return ResponseEntity.ok(Map.of("count", escalations.size(), "escalations", escalations));
        } catch (Exception e) {
            log.error("Error listing escalations", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/mentor-escalations/{escalationId}")
    public ResponseEntity<?> deleteMentorEscalation(
            @PathVariable String escalationId,
            Authentication authentication
    ) {
        try {
            adminDashboardService.archiveMentorEscalation(
                    escalationId,
                    authentication == null ? null : authentication.getName()
            );
            return ResponseEntity.ok(Map.of(
                    "status", "ARCHIVED",
                    "escalationId", escalationId,
                    "linkedDataPreserved", true
            ));
        } catch (Exception e) {
            log.error("Error deleting mentor escalation", e);
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", e.getMessage()));
        }
    }

}





