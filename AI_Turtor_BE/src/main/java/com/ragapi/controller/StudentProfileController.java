package com.ragapi.controller;

import com.ragapi.dto.UpdateStudentProfileRequest;
import com.ragapi.service.student.AccessGuardService;
import com.ragapi.service.student.StudentProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/students/{userId}/profile-details")
@Tag(name = "Student Profile", description = "Extended student record: identity, academic, contact, ID card, parent, health insurance")
public class StudentProfileController {

    private final StudentProfileService studentProfileService;
    private final AccessGuardService accessGuard;

    @GetMapping
    @Operation(summary = "Get the extended profile of a student (the student or an admin)")
    public ResponseEntity<?> getProfile(@PathVariable String userId, Authentication authentication) {
        try {
            requireSelfOrAdmin(userId, authentication);
            return ResponseEntity.ok(studentProfileService.getProfile(userId));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping
    @Operation(summary = "Update the extended profile; a student may change only their own personal fields")
    public ResponseEntity<?> updateProfile(
            @PathVariable String userId,
            @RequestBody UpdateStudentProfileRequest request,
            Authentication authentication
    ) {
        try {
            requireSelfOrAdmin(userId, authentication);
            boolean admin = accessGuard.isAdmin(role(authentication));
            return ResponseEntity.ok(studentProfileService.updateProfile(userId, request, admin));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private void requireSelfOrAdmin(String userId, Authentication authentication) {
        if (authentication == null) {
            throw new AccessDeniedException("Unauthorized");
        }
        if (accessGuard.isAdmin(role(authentication)) || userId.equals(authentication.getName())) {
            return;
        }
        throw new AccessDeniedException("Requester is not allowed to access this student profile");
    }

    private String role(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(value -> value != null && value.startsWith("ROLE_"))
                .map(value -> value.substring("ROLE_".length()))
                .findFirst().orElse("");
    }
}
