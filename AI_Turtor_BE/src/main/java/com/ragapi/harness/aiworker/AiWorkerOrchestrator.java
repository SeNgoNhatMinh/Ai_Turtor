package com.ragapi.harness.aiworker;

import lombok.extern.slf4j.Slf4j;
import com.ragapi.service.chat.ChatGenerationGate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.slf4j.MDC;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Runs independent in-process AI tasks concurrently with bounded capacity,
 * per-task timeout, and partial-success semantics. This component deliberately
 * does not perform RAG retrieval or alter existing answer-generation behavior.
 */
@Slf4j
@Service
public class AiWorkerOrchestrator {

    private final Executor executor;
    private final AiWorkerTraceService traceService;
    private ChatGenerationGate generationGate;

    public AiWorkerOrchestrator(@Qualifier("aiWorkerExecutor") Executor executor, AiWorkerTraceService traceService) {
        this.executor = executor;
        this.traceService = traceService;
    }

    @Autowired(required = false)
    void setGenerationGate(ChatGenerationGate generationGate) {
        this.generationGate = generationGate;
    }

    public void checkCancellation() {
        if (generationGate != null) generationGate.checkpoint();
    }

    public <T> Map<String, AiWorkerResult<T>> executeParallel(
            Map<String, ? extends Supplier<T>> workers,
            Duration timeout
    ) {
        Objects.requireNonNull(workers, "workers must not be null");
        Objects.requireNonNull(timeout, "timeout must not be null");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("Worker timeout must be positive");
        }

        Map<String, CompletableFuture<AiWorkerResult<T>>> futures = new LinkedHashMap<>();
        for (Map.Entry<String, ? extends Supplier<T>> entry : workers.entrySet()) {
            checkCancellation();
            String workerName = entry.getKey();
            Supplier<T> task = entry.getValue();
            long started = System.nanoTime();
            String traceId = traceService.currentTraceId();
            traceService.record(traceId, workerName, displayName(workerName), stageName(workerName), "STARTED", null, 0L, "Worker started");

            try {
                java.util.Map<String, String> context = MDC.getCopyOfContextMap();
                CompletableFuture<AiWorkerResult<T>> future = CompletableFuture
                        .supplyAsync(() -> {
                            if (context != null) MDC.setContextMap(context);
                            try {
                                checkCancellation();
                                return task.get();
                            } finally {
                                MDC.clear();
                            }
                        }, executor)
                        .orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                        .handle((value, failure) -> {
                            long elapsedMs = elapsedMs(started);
                            if (failure == null) {
                                traceService.record(traceId, workerName, displayName(workerName), stageName(workerName), "SUCCESS", null, elapsedMs, "Worker completed");
                                return AiWorkerResult.success(value, elapsedMs);
                            }
                            Throwable cause = unwrap(failure);
                            if (cause instanceof ChatGenerationGate.GenerationCancelledException cancelled) {
                                traceService.record(traceId, workerName, displayName(workerName), stageName(workerName),
                                        "CANCELLED", null, elapsedMs, "Generation cancelled");
                                throw cancelled;
                            }
                            if (cause instanceof TimeoutException) {
                                log.warn("AI worker {} timed out after {} ms", workerName, elapsedMs);
                                traceService.record(traceId, workerName, displayName(workerName), stageName(workerName), "TIMED_OUT", null, elapsedMs, "Worker timed out");
                                return AiWorkerResult.timedOut(elapsedMs);
                            }
                            log.warn("AI worker {} failed: {}", workerName, cause.getClass().getSimpleName());
                            traceService.record(traceId, workerName, displayName(workerName), stageName(workerName), "FAILED", null, elapsedMs, cause.getClass().getSimpleName());
                            return AiWorkerResult.failed(cause.getClass().getSimpleName(), elapsedMs);
                        });
                if (generationGate != null) generationGate.track(future);
                futures.put(workerName, future);
            } catch (RejectedExecutionException rejected) {
                log.warn("AI worker {} rejected because the bounded pool is saturated", workerName);
                traceService.record(traceId, workerName, displayName(workerName), stageName(workerName), "REJECTED", null, elapsedMs(started), "Worker pool is saturated");
                futures.put(workerName, CompletableFuture.completedFuture(
                        AiWorkerResult.rejected("AI worker pool is saturated")));
            }
        }

        Map<String, AiWorkerResult<T>> results = new LinkedHashMap<>();
        try {
            futures.forEach((name, future) -> results.put(name, future.join()));
        } catch (CancellationException cancelled) {
            checkCancellation();
            throw cancelled;
        }
        return results;
    }

    private static String displayName(String workerId) {
        return switch (workerId) {
            case "worker-1" -> "Worker 1 · Answer Generator";
            case "worker-2" -> "Worker 2 · Quiz Generator";
            case "worker-3" -> "Worker 3 · Deep Study Titles";
            case "guided-practice" -> "Guided practice";
            default -> workerId;
        };
    }

    private static String stageName(String workerId) {
        return switch (workerId) {
            case "worker-1" -> "GENERATE_ANSWER";
            case "worker-2" -> "GENERATE_QUIZ";
            case "worker-3" -> "GENERATE_DEEP_STUDY";
            case "guided-practice" -> "GENERATE_GUIDED_PRACTICE";
            default -> "WORKER_TASK";
        };
    }
    private static long elapsedMs(long startedNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    }

    private static Throwable unwrap(Throwable failure) {
        Throwable current = failure;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }
}
