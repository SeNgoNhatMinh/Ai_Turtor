package com.ragapi.controller;

import com.ragapi.service.student.AdminStudentProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.NoSuchElementException;

/**
 * SecurityConfig already limits /api/admin/** to ADMIN. Viewing and editing one profile use
 * /api/students/{userId}/profile-details, which also accepts an admin.
 */
@RestController
@RequestMapping("/api/admin/student-profiles")
@RequiredArgsConstructor
@Tag(name = "Admin Student Profiles", description = "Admin: list students with their profile and delete a profile")
public class AdminStudentProfileController {

    private final AdminStudentProfileService service;

    @GetMapping
    @Operation(summary = "Every student account with the main fields of the stored profile")
    public ResponseEntity<?> list() {
        return ResponseEntity.ok(Map.of("students", service.list()));
    }

    @DeleteMapping("/{userId}")
    @Operation(summary = "Delete the stored profile of a student; the account is kept")
    public ResponseEntity<?> delete(@PathVariable String userId, Authentication authentication) {
        try {
            service.delete(userId, authentication == null ? null : authentication.getName());
            return ResponseEntity.ok(Map.of("userId", userId, "deleted", true));
        } catch (NoSuchElementException error) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
    }
}
