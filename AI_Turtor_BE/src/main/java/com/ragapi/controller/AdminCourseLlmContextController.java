package com.ragapi.controller;

import com.ragapi.harness.scope.CourseLlmContextService;
import com.ragapi.harness.scope.CourseScopeGateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/** Admin editor for the Markdown course context the scope gate gives the LLM. */
@RestController
@RequestMapping("/api/admin/courses/{courseId}/llm-context")
@RequiredArgsConstructor
@Tag(name = "Admin Course LLM Context", description = "Markdown course context that scopes AI Tutor questions")
public class AdminCourseLlmContextController {

    private final CourseLlmContextService contextService;
    private final CourseScopeGateService scopeGateService;

    @GetMapping
    @Operation(summary = "Course context Markdown (saved, or a draft from the syllabus)")
    public ResponseEntity<?> get(@PathVariable String courseId) {
        try {
            return ResponseEntity.ok(contextService.view(courseId));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
    }

    @PutMapping
    @Operation(summary = "Save the course context Markdown")
    public ResponseEntity<?> save(
            @PathVariable String courseId,
            @RequestBody Map<String, String> body,
            Authentication authentication) {
        try {
            String actor = authentication == null ? "admin" : authentication.getName();
            var saved = contextService.save(courseId, body == null ? null : body.get("markdown"), actor);
            scopeGateService.forget(courseId);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
    }

    @DeleteMapping
    @Operation(summary = "Drop the saved context and go back to the generated draft")
    public ResponseEntity<?> reset(@PathVariable String courseId) {
        try {
            var draft = contextService.reset(courseId);
            scopeGateService.forget(courseId);
            return ResponseEntity.ok(draft);
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
    }

    @PostMapping("/test")
    @Operation(summary = "Show how the scope gate reads one question with the saved context")
    public ResponseEntity<?> test(@PathVariable String courseId, @RequestBody Map<String, String> body) {
        String question = body == null ? null : body.get("question");
        if (question == null || question.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "question is required"));
        }
        var decision = scopeGateService.assess(courseId, question.strip(), "");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("verdict", decision.verdict().name());
        result.put("interpretedQuestion", decision.interpretedQuestion());
        result.put("reason", decision.reason());
        result.put("clarification", decision.rewrittenQuestion(question.strip()) == null ? null : decision.clarification());
        return ResponseEntity.ok(result);
    }
}
