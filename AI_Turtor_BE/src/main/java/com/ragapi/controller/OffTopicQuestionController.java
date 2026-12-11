package com.ragapi.controller;

import com.ragapi.harness.entity.OffTopicQuestion;
import com.ragapi.harness.scope.OffTopicQuestionService;
import com.ragapi.service.student.AccessGuardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** Questions the tutor refused as outside the course, for the course teachers to review. */
@RestController
@RequestMapping("/api/teacher/off-topic-questions")
@RequiredArgsConstructor
public class OffTopicQuestionController {
    private final OffTopicQuestionService service;
    private final AccessGuardService accessGuard;

    public record ReviewRequest(String status, String note, String answer) {
    }

    @GetMapping
    public ResponseEntity<?> list(
            @RequestParam String courseId,
            @RequestParam(required = false) String status,
            Authentication authentication) {
        try {
            accessGuard.allowTeacherForCourseOrAdmin(
                    requesterId(authentication), requesterRole(authentication), courseId);
            List<OffTopicQuestion> items = service.list(courseId, status);
            return ResponseEntity.ok(Map.of("count", items.size(), "questions", items));
        } catch (IllegalArgumentException error) {
            return forbiddenOrBad(error);
        }
    }

    @PatchMapping("/{id}")
    public ResponseEntity<?> review(
            @PathVariable String id,
            @RequestBody ReviewRequest request,
            Authentication authentication) {
        try {
            OffTopicQuestion item = service.get(id);
            accessGuard.allowTeacherForCourseOrAdmin(
                    requesterId(authentication), requesterRole(authentication), item.getCourseId());
            if (request == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "request body is required"));
            }
            return ResponseEntity.ok(service.review(
                    id, requesterId(authentication), request.status(), request.note(), request.answer()));
        } catch (NoSuchElementException error) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
        } catch (IllegalArgumentException error) {
            return forbiddenOrBad(error);
        }
    }

    /** The teacher answers to questions placed back in the course, as a CSV data file. */
    @GetMapping("/export")
    public ResponseEntity<?> export(@RequestParam String courseId, Authentication authentication) {
        try {
            accessGuard.allowTeacherForCourseOrAdmin(
                    requesterId(authentication), requesterRole(authentication), courseId);
            byte[] body = ("﻿" + service.exportCsv(courseId)).getBytes(StandardCharsets.UTF_8);
            String fileName = "off-topic-answers-" + courseId.replaceAll("[^A-Za-z0-9_-]", "_") + ".csv";
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                    .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                    .body(body);
        } catch (IllegalArgumentException error) {
            return forbiddenOrBad(error);
        }
    }

    /** Access errors are 403; a missing or wrong field is 400. */
    private static ResponseEntity<?> forbiddenOrBad(IllegalArgumentException error) {
        String message = error.getMessage() == null ? "" : error.getMessage();
        boolean access = message.startsWith("Requester");
        return ResponseEntity.status(access ? HttpStatus.FORBIDDEN : HttpStatus.BAD_REQUEST)
                .body(Map.of("error", message));
    }

    private String requesterId(Authentication authentication) {
        return authentication == null ? null : authentication.getName();
    }

    private String requesterRole(Authentication authentication) {
        if (authentication == null) return null;
        return authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(value -> value != null && value.startsWith("ROLE_"))
                .map(value -> value.substring("ROLE_".length()))
                .findFirst().orElse(null);
    }
}
