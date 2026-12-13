package com.ragapi.service.chat;

import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;

/**
 * Stops an in-flight student chat generation: the stop button marks the
 * harness trace, running workers are cancelled, and the request must not
 * save an answer afterwards.
 */
@Service
public class ChatGenerationGate {
    private static final String TRACE_MDC = "aiTraceId";

    private final ConcurrentHashMap<String, Run> runs = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> pendingCancels = new ConcurrentHashMap<>();
    private AnswerStreamHub answerStreams;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setAnswerStreams(AnswerStreamHub answerStreams) {
        this.answerStreams = answerStreams;
    }

    /**
     * Records the rest of this request under {@code traceId}. Only a student's generation can be
     * stopped, so only a student's run is registered for {@link #cancel}.
     */
    public void bind(String traceId, String studentId) {
        if (traceId == null || traceId.isBlank()) return;
        String safeTrace = traceId.trim();
        if (studentId == null || studentId.isBlank()) {
            MDC.put(TRACE_MDC, safeTrace);
            return;
        }
        String safeStudent = studentId.trim();
        String pendingOwner = pendingCancels.remove(safeTrace);
        if (safeStudent.equals(pendingOwner)) {
            throw new GenerationCancelledException(safeTrace);
        }
        MDC.put(TRACE_MDC, safeTrace);
        runs.put(safeTrace, new Run(safeTrace, safeStudent, Thread.currentThread()));
    }

    public void release(String traceId) {
        if (traceId == null || traceId.isBlank()) return;
        runs.remove(traceId.trim());
        // The answer of record is on its way to the student: close the live draft.
        if (answerStreams != null) answerStreams.complete(traceId.trim());
        String current = MDC.get(TRACE_MDC);
        if (traceId.trim().equals(current)) {
            MDC.remove(TRACE_MDC);
        }
        Thread.interrupted();
    }

    /** @return true when this student owned the trace (or pre-cancelled it). */
    public boolean cancel(String traceId, String studentId) {
        if (traceId == null || traceId.isBlank() || studentId == null || studentId.isBlank()) return false;
        String safeTrace = traceId.trim();
        String safeStudent = studentId.trim();
        Run run = runs.get(safeTrace);
        if (run == null) {
            pendingCancels.put(safeTrace, safeStudent);
            return true;
        }
        if (!safeStudent.equals(run.studentId)) return false;
        run.cancelled = true;
        for (Future<?> future : run.futures) {
            future.cancel(true);
        }
        if (run.worker != null) {
            run.worker.interrupt();
        }
        return true;
    }

    public void track(CompletableFuture<?> future) {
        Run run = currentRun();
        if (run != null && future != null) {
            run.futures.add(future);
            if (run.cancelled) future.cancel(true);
        }
    }

    public void checkpoint() {
        Run run = currentRun();
        if (run != null && run.cancelled) {
            throw new GenerationCancelledException(run.traceId);
        }
        if (Thread.currentThread().isInterrupted()) {
            String traceId = run == null ? MDC.get(TRACE_MDC) : run.traceId;
            if (traceId != null) throw new GenerationCancelledException(traceId);
        }
    }

    /** Trace and student of the generation running on this thread, or null outside one. */
    public Owner currentOwner() {
        Run run = currentRun();
        return run == null ? null : new Owner(run.traceId, run.studentId);
    }

    public record Owner(String traceId, String studentId) {}

    private Run currentRun() {
        String traceId = MDC.get(TRACE_MDC);
        if (traceId == null || traceId.isBlank()) return null;
        return runs.get(traceId);
    }

    private static final class Run {
        private final String traceId;
        private final String studentId;
        private final Thread worker;
        private final Set<Future<?>> futures = ConcurrentHashMap.newKeySet();
        private volatile boolean cancelled;

        private Run(String traceId, String studentId, Thread worker) {
            this.traceId = traceId;
            this.studentId = studentId;
            this.worker = worker;
        }
    }

    public static class GenerationCancelledException extends RuntimeException {
        public GenerationCancelledException(String traceId) {
            super("Generation cancelled: " + traceId);
        }
    }
}
