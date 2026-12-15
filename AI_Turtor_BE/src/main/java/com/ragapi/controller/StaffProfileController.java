package com.ragapi.controller;

import com.ragapi.dto.UpdateStaffProfileRequest;
import com.ragapi.service.staff.StaffProfileService;
import com.ragapi.statistics.StaffWorkSummaryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Supplier;

/** SecurityConfig already limits /api/admin/** to ADMIN; the other paths check the owner here. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Staff Profile", description = "Profile of teachers and senior mentors")
public class StaffProfileController {

    private final StaffProfileService service;
    private final StaffWorkSummaryService workSummaryService;

    @GetMapping("/api/staff/{userId}/profile-details")
    @Operation(summary = "Get the profile of a teacher or senior (the owner or an admin)")
    public ResponseEntity<?> getProfile(@PathVariable String userId, Authentication authentication) {
        return respond(() -> {
            requireSelfOrAdmin(userId, authentication);
            return service.getProfile(userId);
        });
    }

    @PutMapping("/api/staff/{userId}/profile-details")
    @Operation(summary = "Update the profile; the owner may not change the fields managed by the school")
    public ResponseEntity<?> updateProfile(
            @PathVariable String userId,
            @RequestBody UpdateStaffProfileRequest request,
            Authentication authentication
    ) {
        return respond(() -> {
            requireSelfOrAdmin(userId, authentication);
            return service.updateProfile(userId, request, isAdmin(authentication));
        });
    }

    @GetMapping("/api/staff/{userId}/work-summary")
    @Operation(summary = "Classes and answered questions of a teacher, or the review work of a senior")
    public ResponseEntity<?> workSummary(@PathVariable String userId, Authentication authentication) {
        return respond(() -> {
            requireSelfOrAdmin(userId, authentication);
            return workSummaryService.summary(userId);
        });
    }

    @GetMapping("/api/admin/staff-profiles")
    @Operation(summary = "Admin: every teacher and senior account with the main profile fields")
    public ResponseEntity<?> list() {
        return ResponseEntity.ok(Map.of("staff", service.list()));
    }

    @DeleteMapping("/api/admin/staff-profiles/{userId}")
    @Operation(summary = "Admin: delete the stored profile; the account is kept")
    public ResponseEntity<?> delete(@PathVariable String userId, Authentication authentication) {
        return respond(() -> {
            service.delete(userId, authentication == null ? null : authentication.getName());
            return Map.of("userId", userId, "deleted", true);
        });
    }

    private static ResponseEntity<?> respond(Supplier<Object> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (AccessDeniedException e) {
            return error(HttpStatus.FORBIDDEN, e);
        } catch (NoSuchElementException e) {
            return error(HttpStatus.NOT_FOUND, e);
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e);
        }
    }

    private static ResponseEntity<?> error(HttpStatus status, RuntimeException e) {
        return ResponseEntity.status(status).body(Map.of("error", String.valueOf(e.getMessage())));
    }

    /** The principal name is the user id. */
    private static void requireSelfOrAdmin(String userId, Authentication authentication) {
        if (authentication == null || !(userId.equals(authentication.getName()) || isAdmin(authentication))) {
            throw new AccessDeniedException("Requester is not allowed to access this profile");
        }
    }

    private static boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }
}
