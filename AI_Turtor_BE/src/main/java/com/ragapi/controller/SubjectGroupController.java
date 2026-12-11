package com.ragapi.controller;

import com.ragapi.dto.SubjectGroupRequest;
import com.ragapi.service.course.SubjectGroupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Supplier;

/**
 * Subject groups ("nhóm môn") and their learning statistics.
 * SecurityConfig allows TEACHER, SENIOR_MENTOR and ADMIN; all three have full CRUD.
 */
@RestController
@RequestMapping("/api/subject-groups")
@RequiredArgsConstructor
@Tag(name = "Subject Groups", description = "Subject group CRUD and learning statistics")
public class SubjectGroupController {

    private final SubjectGroupService service;

    @GetMapping
    @Operation(summary = "List subject groups")
    public ResponseEntity<?> list() {
        return ResponseEntity.ok(Map.of("groups", service.list()));
    }

    @GetMapping("/statistics")
    @Operation(summary = "Learning statistics of every subject group (sessions, learners, students per level)")
    public ResponseEntity<?> statisticsForAll(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return handle(() -> ResponseEntity.ok(Map.of("groups", service.statisticsForAll(from, to))));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one subject group")
    public ResponseEntity<?> get(@PathVariable String id) {
        return handle(() -> ResponseEntity.ok(service.get(id)));
    }

    @GetMapping("/{id}/statistics")
    @Operation(summary = "Learning statistics of one subject group, with one row per course")
    public ResponseEntity<?> statistics(
            @PathVariable String id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return handle(() -> ResponseEntity.ok(service.statistics(id, from, to)));
    }

    @PostMapping
    @Operation(summary = "Create a subject group")
    public ResponseEntity<?> create(@RequestBody SubjectGroupRequest request, Authentication authentication) {
        return handle(() -> ResponseEntity.status(HttpStatus.CREATED)
                .body(service.create(request, actor(authentication))));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a subject group")
    public ResponseEntity<?> update(
            @PathVariable String id,
            @RequestBody SubjectGroupRequest request,
            Authentication authentication) {
        return handle(() -> ResponseEntity.ok(service.update(id, request, actor(authentication))));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a subject group (courses and learning data are not touched)")
    public ResponseEntity<?> delete(@PathVariable String id) {
        return handle(() -> {
            service.delete(id);
            return ResponseEntity.ok(Map.of("deleted", true, "id", id));
        });
    }

    private ResponseEntity<?> handle(Supplier<ResponseEntity<?>> action) {
        try {
            return action.get();
        } catch (NoSuchElementException error) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
        } catch (DuplicateKeyException error) {
            return ResponseEntity.badRequest().body(Map.of("error", "Mã nhóm môn đã tồn tại"));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
    }

    private static String actor(Authentication authentication) {
        return authentication == null ? null : authentication.getName();
    }
}
