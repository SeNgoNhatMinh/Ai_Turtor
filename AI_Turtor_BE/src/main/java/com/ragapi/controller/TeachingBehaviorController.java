package com.ragapi.controller;

import com.ragapi.harness.behavior.BehaviorAccessDeniedException;
import com.ragapi.harness.behavior.BehaviorActor;
import com.ragapi.harness.behavior.TeachingBehaviorService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Supplier;

/**
 * Read access to the shared teaching-behavior library, used by the per-student
 * teaching panel to pin or block a behavior for one learner. The teacher-wide
 * "Phương pháp giảng dạy AI" configuration flow (create/assign/version/test)
 * was removed: tutoring now adapts per student from the adaptive learning review.
 */
@RestController
@RequestMapping("/api/teacher/teaching-behaviors")
@RequiredArgsConstructor
public class TeachingBehaviorController {
    private final TeachingBehaviorService behaviorService;

    @GetMapping
    public ResponseEntity<?> list(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String courseId,
            @RequestParam(required = false) String domain,
            @RequestParam(required = false) String status,
            @RequestParam(required = false, name = "q") String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        return handle(() -> behaviorService.list(
                scope, courseId, domain, status, keyword, page, size, actor(authentication)));
    }

    static ResponseEntity<?> handle(Supplier<?> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (NoSuchElementException error) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
        } catch (BehaviorAccessDeniedException error) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", error.getMessage()));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(error.getMessage())));
        }
    }

    static BehaviorActor actor(Authentication authentication) {
        if (authentication == null) throw new BehaviorAccessDeniedException("Requester is not authenticated");
        String role = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(value -> value != null && value.startsWith("ROLE_"))
                .map(value -> value.substring("ROLE_".length()))
                .findFirst().orElse(null);
        return new BehaviorActor(authentication.getName(), authentication.getName(), role);
    }
}
