package com.ragapi.controller;

import com.ragapi.harness.aiworker.AiTraceQueryService;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.util.ErrorStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/ai-worker-traces")
public class AdminAiWorkerTraceController {
    private final AiWorkerTraceService traceService;
    private final AiTraceQueryService traceQueryService;

    @GetMapping
    public ResponseEntity<?> recent(@RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(traceService.recent(limit));
    }

    /** One row per AI request (trace), newest first. */
    @GetMapping("/requests")
    public ResponseEntity<?> requests(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        try {
            return ResponseEntity.ok(traceQueryService.listRequests(q, status, page, size));
        } catch (Exception e) {
            log.error("Error listing AI traces", e);
            return ResponseEntity.status(ErrorStatus.of(e)).body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    /** Full timeline of one trace: worker events plus harness routing logs. */
    @GetMapping("/{traceId}")
    public ResponseEntity<?> trace(@PathVariable String traceId) {
        try {
            return ResponseEntity.ok(traceQueryService.getTrace(traceId));
        } catch (Exception e) {
            if (!(e instanceof java.util.NoSuchElementException)) log.error("Error loading AI trace", e);
            return ResponseEntity.status(ErrorStatus.of(e)).body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }
}
