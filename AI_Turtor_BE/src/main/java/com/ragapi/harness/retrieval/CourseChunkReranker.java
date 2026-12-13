package com.ragapi.harness.retrieval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ragapi.harness.model.RetrievedCourseChunk;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reorders retrieved textbook chunks with an NVIDIA reranking model (cross-encoder), so the
 * passages that best answer the question come first and survive the context budget. It only
 * reorders: no chunk is added or dropped. Any failure keeps the retrieval order.
 */
@Slf4j
@Service
public class CourseChunkReranker {

    /** Chunks the retrieval pins in front (a stored chapter excerpt) keep their place. */
    private static final Set<String> PINNED_TYPES = Set.of("CHAPTER_EXCERPT", "INDEXED_CHAPTER");

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    @Value("${rag.rerank.enabled:false}")
    private boolean enabled;

    @Value("${rag.rerank.api-key:}")
    private String apiKey;

    @Value("${rag.rerank.model:nvidia/nemotron-3.5-rerank-1b}")
    private String model;

    @Value("${rag.rerank.base-url:https://ai.api.nvidia.com/v1/retrieval}")
    private String baseUrl;

    @Value("${rag.rerank.timeout-seconds:6}")
    private int timeoutSeconds;

    @Value("${rag.rerank.max-passages:40}")
    private int maxPassages;

    @Value("${rag.rerank.passage-chars:2000}")
    private int passageChars;

    public CourseChunkReranker(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean isActive() {
        return enabled && apiKey != null && !apiKey.isBlank() && model != null && !model.isBlank();
    }

    /** The chunks reordered by relevance to the question; the input order when reranking is off or fails. */
    public List<RetrievedCourseChunk> rerank(String question, List<RetrievedCourseChunk> chunks) {
        if (!isActive() || question == null || question.isBlank() || chunks == null || chunks.size() < 2) {
            return chunks;
        }
        List<RetrievedCourseChunk> pinned = new ArrayList<>();
        List<RetrievedCourseChunk> ranked = new ArrayList<>();
        for (RetrievedCourseChunk chunk : chunks) {
            boolean pin = ranked.isEmpty() && PINNED_TYPES.contains(chunk.sourceType());
            (pin ? pinned : ranked).add(chunk);
        }
        int limit = Math.min(ranked.size(), Math.max(2, maxPassages));
        List<RetrievedCourseChunk> scored = ranked.subList(0, limit);
        if (scored.size() < 2) {
            return chunks;
        }
        try {
            List<Integer> order = requestOrder(question, scored);
            if (order == null) {
                return chunks;
            }
            List<RetrievedCourseChunk> result = new ArrayList<>(pinned);
            Set<Integer> placed = new LinkedHashSet<>();
            for (Integer index : order) {
                if (index != null && index >= 0 && index < scored.size() && placed.add(index)) {
                    result.add(scored.get(index));
                }
            }
            for (int index = 0; index < scored.size(); index++) {
                if (!placed.contains(index)) {
                    result.add(scored.get(index));
                }
            }
            result.addAll(ranked.subList(limit, ranked.size()));
            log.info("Reranked {} retrieved chunk(s) with {}", scored.size(), model);
            return result;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return chunks;
        } catch (Exception error) {
            log.warn("Reranking failed; keeping retrieval order ({})", error.getClass().getSimpleName());
            return chunks;
        }
    }

    private List<Integer> requestOrder(String question, List<RetrievedCourseChunk> chunks) throws Exception {
        List<Map<String, String>> passages = chunks.stream()
                .map(chunk -> Map.of("text", cut(chunk.content())))
                .toList();
        byte[] body = objectMapper.writeValueAsBytes(Map.of(
                "model", model,
                "query", Map.of("text", cut(question)),
                "passages", passages,
                "truncate", "END"));
        String endpoint = baseUrl.replaceAll("/+$", "") + "/" + model + "/reranking";
        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(Math.max(1, timeoutSeconds)))
                .header("Authorization", "Bearer " + apiKey.trim())
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn("Reranking returned HTTP {}; keeping retrieval order", response.statusCode());
            return null;
        }
        return parseOrder(objectMapper.readTree(response.body()));
    }

    /** {"rankings":[{"index":3,"logit":2.1},...]} in descending relevance. */
    static List<Integer> parseOrder(JsonNode root) {
        JsonNode rankings = root == null ? null : root.path("rankings");
        if (rankings == null || !rankings.isArray() || rankings.isEmpty()) {
            return null;
        }
        List<Integer> order = new ArrayList<>();
        for (JsonNode ranking : rankings) {
            if (ranking.path("index").isInt()) {
                order.add(ranking.path("index").asInt());
            }
        }
        return order.isEmpty() ? null : order;
    }

    private String cut(String text) {
        String value = text == null ? "" : text.strip();
        int max = Math.max(200, passageChars);
        return value.length() <= max ? value : value.substring(0, max);
    }
}
