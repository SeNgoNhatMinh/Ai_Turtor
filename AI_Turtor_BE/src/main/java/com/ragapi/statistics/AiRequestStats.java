package com.ragapi.statistics;

import com.ragapi.statistics.StatisticsModels.AiCompletion;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * How many AI tutor requests each course had and how many the AI answered. Read-only.
 *
 * A request is one AI trace (ai_worker_trace_events grouped by traceId); its course comes from
 * harness_logs. The status rule is the one of the admin AI trace page (AiTraceQueryService):
 * FAILED, PARTIAL, TIMED_OUT, SUCCESS, SKIPPED, INCOMPLETE, else RUNNING.
 * Answered = SUCCESS, PARTIAL or SKIPPED, as in the dashboard's "Trả lời được".
 * RUNNING requests are not counted yet.
 */
@Component
@RequiredArgsConstructor
public class AiRequestStats {

    private static final String EVENTS = "ai_worker_trace_events";
    private static final String HARNESS_LOGS = "harness_logs";
    private static final long STALE_AFTER_MS = 3 * 60 * 1000L;
    static final Set<String> ANSWERED = Set.of("SUCCESS", "PARTIAL", "SKIPPED");

    private final MongoTemplate mongoTemplate;

    /** courseIds == null means every course. start / end may be null (open range). */
    public Map<String, AiCompletion> byCourse(Collection<String> courseIds, LocalDateTime start, LocalDateTime end) {
        // The two reads do not depend on each other: run them side by side (the database may be far away).
        CompletableFuture<List<Document>> traces = CompletableFuture.supplyAsync(() -> traceStatuses(start, end));
        Map<String, String> courseOfTrace = courseOfTrace(courseIds);
        Map<String, long[]> counts = new HashMap<>();
        if (courseOfTrace.isEmpty()) return Map.of();
        for (Document trace : join(traces)) {
            String courseId = courseOfTrace.get(trace.getString("_id"));
            String status = trace.getString("status");
            if (courseId == null || "RUNNING".equals(status)) continue;
            long[] count = counts.computeIfAbsent(courseId, key -> new long[2]);
            count[0]++;
            if (ANSWERED.contains(status)) count[1]++;
        }
        Map<String, AiCompletion> result = new HashMap<>();
        counts.forEach((courseId, count) -> result.put(courseId, completion(count[0], count[1])));
        return result;
    }

    /**
     * One AI tutor request: its course (null when the request had none), status, start time and
     * processing time in seconds (first to last trace event). RUNNING requests are left out.
     */
    public record Request(String traceId, String courseId, String status, LocalDateTime startedAt, Double seconds) {
        public boolean answered() {
            return ANSWERED.contains(status);
        }
    }

    /** Every finished AI tutor request that started in the range, with or without a course. */
    public List<Request> requests(LocalDateTime start, LocalDateTime end) {
        CompletableFuture<List<Document>> traces = CompletableFuture.supplyAsync(() -> traceStatuses(start, end));
        Map<String, String> courseOfTrace = courseOfTrace(null);
        List<Request> result = new ArrayList<>();
        for (Document trace : join(traces)) {
            String status = trace.getString("status");
            if (status == null || "RUNNING".equals(status)) continue;
            Date startedAt = trace.getDate("startedAt");
            Date endedAt = trace.getDate("endedAt");
            Double seconds = startedAt == null || endedAt == null
                    ? null : Math.max(0, endedAt.getTime() - startedAt.getTime()) / 1000.0;
            result.add(new Request(trace.getString("_id"), courseOfTrace.get(trace.getString("_id")), status,
                    startedAt == null ? null : LocalDateTime.ofInstant(startedAt.toInstant(), ZoneId.systemDefault()),
                    seconds));
        }
        return result;
    }

    private static <T> T join(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException error) {
            if (error.getCause() instanceof RuntimeException cause) throw cause;
            throw error;
        }
    }

    static AiCompletion completion(long requests, long answered) {
        return new AiCompletion(requests, answered, ActivityIndex.rate(answered, requests));
    }

    static AiCompletion sum(Collection<AiCompletion> parts) {
        long requests = 0;
        long answered = 0;
        for (AiCompletion part : parts) {
            requests += part.requestCount();
            answered += part.answeredCount();
        }
        return completion(requests, answered);
    }

    private Map<String, String> courseOfTrace(Collection<String> courseIds) {
        Document match = new Document("traceId", new Document("$ne", null))
                .append("courseId", courseIds == null
                        ? new Document("$nin", Arrays.asList(null, ""))
                        : new Document("$in", new ArrayList<>(courseIds)));
        List<Document> pipeline = List.of(
                new Document("$match", match),
                new Document("$sort", new Document("createdAt", 1)),
                new Document("$group", new Document("_id", "$traceId").append("courseId", new Document("$first", "$courseId"))));
        Map<String, String> result = new HashMap<>();
        mongoTemplate.getCollection(HARNESS_LOGS).aggregate(pipeline).allowDiskUse(true)
                .forEach(doc -> result.put(doc.getString("_id"), doc.getString("courseId")));
        return result;
    }

    private List<Document> traceStatuses(LocalDateTime start, LocalDateTime end) {
        Date staleBefore = new Date(System.currentTimeMillis() - STALE_AFTER_MS);
        Document group = new Document("_id", "$traceId")
                .append("startedAt", new Document("$min", "$createdAt"))
                .append("endedAt", new Document("$max", "$createdAt"))
                .append("failed", flag(new Document("$in", List.of("$status", List.of("FAILED", "REJECTED", "ERROR")))))
                .append("timedOut", flag(new Document("$eq", List.of("$status", "TIMED_OUT"))))
                .append("requestDone", flag(stageStatus("SUCCESS")))
                .append("requestSkipped", flag(stageStatus("SKIPPED")));
        Document status = new Document("$switch", new Document()
                .append("branches", List.of(
                        branch(new Document("$eq", List.of("$failed", 1)), "FAILED"),
                        branch(new Document("$and", List.of(
                                new Document("$eq", List.of("$timedOut", 1)),
                                new Document("$eq", List.of("$requestDone", 1)))), "PARTIAL"),
                        branch(new Document("$eq", List.of("$timedOut", 1)), "TIMED_OUT"),
                        branch(new Document("$eq", List.of("$requestDone", 1)), "SUCCESS"),
                        branch(new Document("$eq", List.of("$requestSkipped", 1)), "SKIPPED"),
                        branch(new Document("$lt", List.of("$endedAt", staleBefore)), "INCOMPLETE")))
                .append("default", "RUNNING"));
        List<Document> pipeline = new ArrayList<>();
        pipeline.add(new Document("$match", new Document("traceId", new Document("$ne", null))));
        pipeline.add(new Document("$group", group));
        Document range = new Document();
        if (start != null) range.append("$gte", toDate(start));
        if (end != null) range.append("$lte", toDate(end));
        if (!range.isEmpty()) pipeline.add(new Document("$match", new Document("startedAt", range)));
        pipeline.add(new Document("$project", new Document("status", status)
                .append("startedAt", 1).append("endedAt", 1)));
        List<Document> result = new ArrayList<>();
        mongoTemplate.getCollection(EVENTS).aggregate(pipeline).allowDiskUse(true).forEach(result::add);
        return result;
    }

    private static Date toDate(LocalDateTime time) {
        return Date.from(time.atZone(ZoneId.systemDefault()).toInstant());
    }

    private static Document flag(Document condition) {
        return new Document("$max", new Document("$cond", List.of(condition, 1, 0)));
    }

    private static Document stageStatus(String status) {
        return new Document("$and", List.of(
                new Document("$eq", List.of("$stage", "REQUEST")),
                new Document("$eq", List.of("$status", status))));
    }

    private static Document branch(Document condition, String value) {
        return new Document("case", condition).append("then", value);
    }
}
