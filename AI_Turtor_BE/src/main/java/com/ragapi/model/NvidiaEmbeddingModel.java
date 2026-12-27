package com.ragapi.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** NVIDIA NIM embedding adapter with the required query/passage distinction. */
public final class NvidiaEmbeddingModel implements EmbeddingModel {

    public static final String QUERY = "query";
    public static final String PASSAGE = "passage";

    private final String apiKey;
    private final String endpoint;
    private final String model;
    private final Duration timeout;
    private final int maxRetries;
    private final Duration queryTimeout;
    private final int queryMaxRetries;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public NvidiaEmbeddingModel(
            String apiKey,
            String baseUrl,
            String model,
            Duration timeout,
            int maxRetries,
            ObjectMapper objectMapper
    ) {
        this(apiKey, baseUrl, model, timeout, maxRetries, timeout, maxRetries, objectMapper);
    }

    public NvidiaEmbeddingModel(
            String apiKey,
            String baseUrl,
            String model,
            Duration timeout,
            int maxRetries,
            Duration queryTimeout,
            int queryMaxRetries,
            ObjectMapper objectMapper
    ) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("NVIDIA embedding API key is required");
        }
        this.apiKey = apiKey.trim();
        this.endpoint = stripTrailingSlash(baseUrl) + "/embeddings";
        this.model = model;
        this.timeout = timeout;
        this.maxRetries = Math.max(0, maxRetries);
        this.queryTimeout = queryTimeout;
        this.queryMaxRetries = Math.max(0, queryMaxRetries);
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    public Embedding embedQuery(String text) {
        return embedAll(List.of(text), QUERY, queryTimeout, queryMaxRetries).get(0);
    }

    public Embedding embedPassage(String text) {
        return embedAll(List.of(text), PASSAGE).get(0);
    }

    public List<Embedding> embedPassages(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        try {
            return embedAll(texts, PASSAGE);
        } catch (IllegalStateException failure) {
            if (isStatus(failure, 500) && texts.size() > 1) {
                List<Embedding> embeddings = new ArrayList<>(texts.size());
                for (String text : texts) {
                    embeddings.addAll(embedPassages(List.of(text)));
                }
                return embeddings;
            }
            if (isStatus(failure, 422)) {
                if (texts.size() == 1) {
                    List<Embedding> skipped = new ArrayList<>(1);
                    skipped.add(null);
                    return skipped;
                }
                int mid = texts.size() / 2;
                List<Embedding> embeddings = new ArrayList<>(texts.size());
                embeddings.addAll(embedPassages(texts.subList(0, mid)));
                embeddings.addAll(embedPassages(texts.subList(mid, texts.size())));
                return embeddings;
            }
            throw failure;
        }
    }

    private List<Embedding> embedAll(List<String> texts, String inputType) {
        return embedAll(texts, inputType, timeout, maxRetries);
    }

    private List<Embedding> embedAll(List<String> texts, String inputType,
                                     Duration requestTimeout, int retries) {
        try {
            byte[] body = objectMapper.writeValueAsBytes(Map.of(
                    "input", texts,
                    "model", model,
                    "input_type", inputType,
                    "modality", "text",
                    "encoding_format", "float",
                    "truncate", "END"
            ));
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(requestTimeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            HttpResponse<String> response = null;
            for (int attempt = 0; attempt <= retries; attempt++) {
                try {
                    response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                } catch (IOException networkError) {
                    if (attempt == retries) {
                        throw new IllegalStateException(
                                "NVIDIA embedding request failed: " + networkError.getMessage(), networkError);
                    }
                    Thread.sleep(backoff(attempt));
                    continue;
                }
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    break;
                }
                boolean retryable = response.statusCode() == 429 || response.statusCode() >= 500;
                if (!retryable || attempt == retries) {
                    throw new IllegalStateException(
                            "NVIDIA embedding HTTP " + response.statusCode() + ": " + excerpt(response.body()));
                }
                Thread.sleep(backoff(attempt));
            }
            if (response == null) {
                throw new IllegalStateException("NVIDIA embedding returned no response");
            }
            JsonNode data = objectMapper.readTree(response.body()).path("data");
            if (!data.isArray() || data.size() != texts.size()) {
                throw new IllegalStateException("NVIDIA embedding response vector count mismatch");
            }
            List<Embedding> embeddings = new ArrayList<>(data.size());
            for (JsonNode item : data) {
                JsonNode embeddingNode = item.path("embedding");
                if (!embeddingNode.isArray() || embeddingNode.isEmpty()) {
                    throw new IllegalStateException("NVIDIA embedding response did not contain a vector");
                }
                float[] vector = new float[embeddingNode.size()];
                for (int i = 0; i < embeddingNode.size(); i++) {
                    vector[i] = (float) embeddingNode.get(i).asDouble();
                }
                embeddings.add(Embedding.from(vector));
            }
            return embeddings;
        } catch (IllegalStateException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("NVIDIA embedding request interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("NVIDIA embedding request failed: " + e.getMessage(), e);
        }
    }

    private static boolean isStatus(IllegalStateException failure, int status) {
        String message = failure.getMessage();
        return message != null && message.contains("HTTP " + status);
    }

    private static long backoff(int attempt) {
        return Math.min(8_000L, 1_000L << attempt);
    }

    @Override
    public Response<List<Embedding>> embedAll(List<TextSegment> textSegments) {
        List<Embedding> embeddings = new ArrayList<>(textSegments.size());
        for (TextSegment segment : textSegments) {
            embeddings.add(embedQuery(segment.text()));
        }
        return Response.from(embeddings);
    }

    @Override
    public int dimension() {
        return 2048;
    }

    private static String excerpt(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        String compact = body.replaceAll("\\s+", " ").trim();
        return compact.length() <= 240 ? compact : compact.substring(0, 240);
    }

    private static String stripTrailingSlash(String value) {
        String safe = value == null || value.isBlank() ? "https://integrate.api.nvidia.com/v1" : value.trim();
        while (safe.endsWith("/")) {
            safe = safe.substring(0, safe.length() - 1);
        }
        return safe;
    }
}
