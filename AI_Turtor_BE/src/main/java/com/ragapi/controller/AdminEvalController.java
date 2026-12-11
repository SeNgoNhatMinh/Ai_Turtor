package com.ragapi.controller;

import com.ragapi.harness.eval.EvalSnapshotService;
import com.ragapi.util.ErrorStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Admin-only evaluation seams used by scripts/eval/run_eval.py. The routes exist only when
 * app.eval.endpoints.enabled=true (default false), on a local or staging backend.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/eval")
@ConditionalOnProperty(name = "app.eval.endpoints.enabled", havingValue = "true")
public class AdminEvalController {
    private final EvalSnapshotService evalSnapshotService;

    /** Retrieval snapshot for one question: ranked chunk ids and the context Worker 1 would read. */
    @PostMapping("/retrieval")
    public ResponseEntity<?> retrieval(@RequestBody EvalSnapshotService.EvalQuestion query) {
        try {
            return ResponseEntity.ok(evalSnapshotService.captureRetrieval(query));
        } catch (Exception e) {
            log.warn("Eval retrieval snapshot failed: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(ErrorStatus.of(e)).body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    /** Production generation stage on stored material; the answer cache is bypassed. */
    @PostMapping("/frozen-answer")
    public ResponseEntity<?> frozenAnswer(@RequestBody EvalSnapshotService.FrozenMaterialRequest frozen) {
        try {
            return ResponseEntity.ok(evalSnapshotService.answerFromFrozenMaterial(frozen));
        } catch (Exception e) {
            log.warn("Eval frozen-material answer failed: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(ErrorStatus.of(e)).body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }
}
