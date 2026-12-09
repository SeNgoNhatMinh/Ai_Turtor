package com.ragapi.harness.aiworker;

import com.ragapi.entity.User;
import com.ragapi.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Admin view of AI requests: worker events grouped by trace ID, enriched with the
 * request context (student, course, class, route) that the harness log carries.
 */
@Service
@RequiredArgsConstructor
public class AiTraceQueryService {
    private static final String EVENTS = "ai_worker_trace_events";
    private static final String HARNESS_LOGS = "harness_logs";
    /** A trace with no terminal event after this long is reported as incomplete, not running. */
    private static final long STALE_AFTER_MS = 3 * 60 * 1000L;
    private static final List<String> MAIN_WORKERS = List.of("worker-1", "worker-2", "worker-3");
    private static final Set<String> STATUSES = Set.of(
            "SUCCESS", "PARTIAL", "FAILED", "TIMED_OUT", "SKIPPED", "INCOMPLETE", "RUNNING");

    private final MongoTemplate mongoTemplate;
    private final UserRepository userRepository;

    public Map<String, Object> listRequests(String query, String status, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(0, page);
        List<Document> pipeline = new ArrayList<>();
        String prefix = normalizeTracePrefix(query);
        if (prefix != null) {
            pipeline.add(new Document("$match", new Document("traceId",
                    new Document("$regex", "^" + Pattern.quote(prefix)))));
        }
        pipeline.addAll(summaryStages());
        String normalizedStatus = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        // Status counts cover every trace, so the filter tabs keep their numbers.
        Document statusMatch = new Document("$match", STATUSES.contains(normalizedStatus)
                ? new Document("status", normalizedStatus)
                : new Document());
        pipeline.add(new Document("$sort", new Document("startedAt", -1)));
        pipeline.add(new Document("$facet", new Document()
                .append("items", List.of(
                        statusMatch,
                        new Document("$skip", (long) safePage * safeSize),
                        new Document("$limit", safeSize)))
                .append("total", List.of(statusMatch, new Document("$count", "n")))
                .append("byStatus", List.of(new Document("$group",
                        new Document("_id", "$status").append("n", new Document("$sum", 1)))))));

        Document facet = mongoTemplate.getCollection(EVENTS).aggregate(pipeline).allowDiskUse(true).first();
        List<Document> items = facet == null ? List.of() : facet.getList("items", Document.class);
        List<Document> totalDocs = facet == null ? List.of() : facet.getList("total", Document.class);
        long total = totalDocs.isEmpty() ? 0 : ((Number) totalDocs.get(0).get("n")).longValue();
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        if (facet != null) {
            for (Document row : facet.getList("byStatus", Document.class)) {
                statusCounts.put(String.valueOf(row.get("_id")), ((Number) row.get("n")).longValue());
            }
        }

        List<String> traceIds = items.stream().map(item -> item.getString("_id")).toList();
        Map<String, Map<String, String>> workerStatuses = workerStatuses(traceIds);
        Map<String, Map<String, Object>> contexts = contexts(traceIds);

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Document item : items) {
            String traceId = item.getString("_id");
            Map<String, Object> row = summaryRow(item);
            row.put("workers", workerStatuses.getOrDefault(traceId, Map.of()));
            row.putAll(contexts.getOrDefault(traceId, Map.of()));
            rows.add(row);
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("items", rows);
        response.put("total", total);
        response.put("page", safePage);
        response.put("size", safeSize);
        response.put("statusCounts", statusCounts);
        return response;
    }

    public Map<String, Object> getTrace(String traceId) {
        String id = traceId == null ? "" : traceId.trim();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("traceId is required");
        }
        List<Document> pipeline = new ArrayList<>();
        pipeline.add(new Document("$match", new Document("traceId", id)));
        pipeline.addAll(summaryStages());
        Document summary = mongoTemplate.getCollection(EVENTS).aggregate(pipeline).first();
        List<Map<String, Object>> harnessLogs = harnessLogs(id);
        if (summary == null && harnessLogs.isEmpty()) {
            throw new java.util.NoSuchElementException("Trace not found: " + id);
        }

        List<Map<String, Object>> events = new ArrayList<>();
        mongoTemplate.getCollection(EVENTS)
                .find(new Document("traceId", id))
                .sort(new Document("createdAt", 1))
                .forEach(doc -> events.add(eventRow(doc)));

        Map<String, Object> response = new LinkedHashMap<>();
        if (summary != null) {
            response.putAll(summaryRow(summary));
        } else {
            response.put("traceId", id);
            response.put("status", "UNKNOWN");
        }
        response.put("workers", workerStatuses(List.of(id)).getOrDefault(id, Map.of()));
        response.putAll(contexts(List.of(id)).getOrDefault(id, Map.of()));
        response.put("events", events);
        response.put("harnessLogs", harnessLogs);
        return response;
    }

    private List<Document> summaryStages() {
        Date staleBefore = new Date(System.currentTimeMillis() - STALE_AFTER_MS);
        Document group = new Document("_id", "$traceId")
                .append("startedAt", new Document("$min", "$createdAt"))
                .append("endedAt", new Document("$max", "$createdAt"))
                .append("eventCount", new Document("$sum", 1))
                .append("failed", flag(new Document("$in", List.of("$status", List.of("FAILED", "REJECTED", "ERROR")))))
                .append("timedOut", flag(new Document("$eq", List.of("$status", "TIMED_OUT"))))
                .append("requestDone", flag(stageStatus("REQUEST", "SUCCESS")))
                .append("requestSkipped", flag(stageStatus("REQUEST", "SKIPPED")))
                .append("requestDurationMs", new Document("$max", new Document("$cond", java.util.Arrays.asList(
                        new Document("$eq", List.of("$stage", "REQUEST")), "$durationMs", null))));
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
        return List.of(
                new Document("$group", group),
                new Document("$addFields", new Document("status", status)));
    }

    private static Document flag(Document condition) {
        return new Document("$max", new Document("$cond", List.of(condition, 1, 0)));
    }

    private static Document stageStatus(String stage, String status) {
        return new Document("$and", List.of(
                new Document("$eq", List.of("$stage", stage)),
                new Document("$eq", List.of("$status", status))));
    }

    private static Document branch(Document condition, String value) {
        return new Document("case", condition).append("then", value);
    }

    private Map<String, Object> summaryRow(Document item) {
        Date startedAt = item.getDate("startedAt");
        Date endedAt = item.getDate("endedAt");
        Number requestDuration = (Number) item.get("requestDurationMs");
        Long durationMs = requestDuration != null && requestDuration.longValue() > 0
                ? Long.valueOf(requestDuration.longValue())
                : startedAt != null && endedAt != null ? Long.valueOf(endedAt.getTime() - startedAt.getTime()) : null;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("traceId", item.getString("_id"));
        row.put("status", item.getString("status"));
        row.put("startedAt", iso(startedAt));
        row.put("endedAt", iso(endedAt));
        row.put("durationMs", durationMs);
        row.put("eventCount", item.get("eventCount"));
        return row;
    }

    /** Final status of each worker: its last event that is not an output excerpt. */
    private Map<String, Map<String, String>> workerStatuses(List<String> traceIds) {
        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        if (traceIds.isEmpty()) return result;
        mongoTemplate.getCollection(EVENTS)
                .find(new Document("traceId", new Document("$in", traceIds))
                        .append("status", new Document("$ne", "OUTPUT")))
                .projection(new Document("traceId", 1).append("workerId", 1).append("status", 1).append("createdAt", 1))
                .sort(new Document("createdAt", 1))
                .forEach(doc -> {
                    String workerId = doc.getString("workerId");
                    if (workerId == null) return;
                    result.computeIfAbsent(doc.getString("traceId"), key -> new LinkedHashMap<>())
                            .put(workerId, doc.getString("status"));
                });
        // Keep a stable order: the three main workers first, then guards.
        result.replaceAll((key, workers) -> {
            Map<String, String> ordered = new LinkedHashMap<>();
            MAIN_WORKERS.forEach(worker -> { if (workers.containsKey(worker)) ordered.put(worker, workers.get(worker)); });
            workers.forEach(ordered::putIfAbsent);
            return ordered;
        });
        return result;
    }

    private Map<String, Map<String, Object>> contexts(List<String> traceIds) {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        if (traceIds.isEmpty()) return result;
        mongoTemplate.getCollection(HARNESS_LOGS)
                .find(new Document("traceId", new Document("$in", traceIds)))
                .projection(new Document("traceId", 1).append("studentId", 1).append("courseId", 1)
                        .append("classId", 1).append("conversationId", 1).append("sessionId", 1)
                        .append("mode", 1).append("metadata", 1).append("createdAt", 1))
                .sort(new Document("createdAt", 1))
                .forEach(doc -> {
                    Map<String, Object> context = result.computeIfAbsent(doc.getString("traceId"), key -> new LinkedHashMap<>());
                    putIfMissing(context, "studentId", doc.getString("studentId"));
                    putIfMissing(context, "courseId", doc.getString("courseId"));
                    putIfMissing(context, "classId", doc.getString("classId"));
                    putIfMissing(context, "conversationId", doc.getString("conversationId"));
                    putIfMissing(context, "sessionId", doc.getString("sessionId"));
                    putIfMissing(context, "mode", doc.getString("mode"));
                    Document metadata = doc.get("metadata", Document.class);
                    if (metadata != null) {
                        putIfMissing(context, "subIntent", metadata.get("subIntent"));
                    }
                });

        Set<String> studentIds = new HashSet<>();
        result.values().forEach(context -> {
            Object studentId = context.get("studentId");
            if (studentId != null) studentIds.add(String.valueOf(studentId));
        });
        if (!studentIds.isEmpty()) {
            Map<String, User> users = new LinkedHashMap<>();
            userRepository.findAllById(studentIds).forEach(user -> users.put(user.getId(), user));
            result.values().forEach(context -> {
                User user = users.get(String.valueOf(context.get("studentId")));
                if (user != null) {
                    putIfMissing(context, "studentCode", user.getStudentCode());
                    putIfMissing(context, "studentName", user.getFullName());
                }
            });
        }
        return result;
    }

    private List<Map<String, Object>> harnessLogs(String traceId) {
        List<Map<String, Object>> logs = new ArrayList<>();
        mongoTemplate.getCollection(HARNESS_LOGS)
                .find(new Document("traceId", traceId))
                // Payloads and stack traces stay out of the admin timeline.
                .projection(new Document("requestPayload", 0).append("responsePayload", 0).append("errorStack", 0))
                .sort(new Document("createdAt", 1))
                .forEach(doc -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", String.valueOf(doc.get("_id")));
                    row.put("nodeName", doc.getString("nodeName"));
                    row.put("workflowName", doc.getString("workflowName"));
                    row.put("eventType", doc.getString("eventType"));
                    row.put("status", doc.getString("status"));
                    row.put("mode", doc.getString("mode"));
                    row.put("errorType", doc.getString("errorType"));
                    row.put("errorMessage", doc.getString("errorMessage"));
                    row.put("metadata", doc.get("metadata"));
                    row.put("createdAt", iso(doc.getDate("createdAt")));
                    logs.add(row);
                });
        return logs;
    }

    private Map<String, Object> eventRow(Document doc) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", String.valueOf(doc.get("_id")));
        row.put("workerId", doc.getString("workerId"));
        row.put("workerName", doc.getString("workerName"));
        row.put("stage", doc.getString("stage"));
        row.put("status", doc.getString("status"));
        row.put("model", doc.getString("model"));
        row.put("durationMs", doc.get("durationMs"));
        row.put("detail", doc.getString("detail"));
        row.put("outputPreview", doc.getString("outputPreview"));
        // Events written before the full output was stored only have the 1200-character preview.
        String fullOutput = doc.getString("output");
        row.put("output", fullOutput != null ? fullOutput : doc.getString("outputPreview"));
        row.put("outputTruncated", fullOutput != null
                ? Boolean.TRUE.equals(doc.getBoolean("outputTruncated"))
                : doc.getString("outputPreview") != null && doc.getString("outputPreview").endsWith("[truncated]"));
        row.put("createdAt", iso(doc.getDate("createdAt")));
        return row;
    }

    private static void putIfMissing(Map<String, Object> target, String key, Object value) {
        if (value == null || (value instanceof String text && text.isBlank())) return;
        target.putIfAbsent(key, value);
    }

    private static String iso(Date date) {
        return date == null ? null : Instant.ofEpochMilli(date.getTime()).toString();
    }

    /** Accepts a full or partial trace ID, with or without surrounding noise. */
    static String normalizeTracePrefix(String query) {
        if (query == null) return null;
        String value = query.trim().toLowerCase(Locale.ROOT).replaceAll("[^0-9a-f-]", "");
        return value.length() < 4 ? null : value;
    }
}
