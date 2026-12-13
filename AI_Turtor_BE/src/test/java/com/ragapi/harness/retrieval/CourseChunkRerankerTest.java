package com.ragapi.harness.retrieval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CourseChunkRerankerTest {

    private static RetrievedCourseChunk chunk(String content, String sourceType) {
        return new RetrievedCourseChunk(content, 0.5, "m1", "PRJ301", null, null, null, sourceType,
                "m1", "c1", null, "s1", null, content, 0, "CHUNK");
    }

    private static CourseChunkReranker reranker(String baseUrl) {
        CourseChunkReranker reranker = new CourseChunkReranker(new ObjectMapper());
        ReflectionTestUtils.setField(reranker, "enabled", true);
        ReflectionTestUtils.setField(reranker, "apiKey", "test-key");
        ReflectionTestUtils.setField(reranker, "model", "nvidia/nemotron-3.5-rerank-1b");
        ReflectionTestUtils.setField(reranker, "baseUrl", baseUrl);
        ReflectionTestUtils.setField(reranker, "timeoutSeconds", 5);
        ReflectionTestUtils.setField(reranker, "maxPassages", 40);
        ReflectionTestUtils.setField(reranker, "passageChars", 2000);
        return reranker;
    }

    @Test
    void reordersByRelevanceAndKeepsAPinnedExcerptFirst() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> path = new AtomicReference<>();
        server.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            byte[] body = "{\"rankings\":[{\"index\":2,\"logit\":3.1},{\"index\":0,\"logit\":0.2},{\"index\":1,\"logit\":-4}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/retrieval";
            List<RetrievedCourseChunk> result = reranker(base).rerank("Servlet là gì", List.of(
                    chunk("Chapter excerpt", "CHAPTER_EXCERPT"),
                    chunk("JVM class files", "PDF"),
                    chunk("Cover page", "PDF"),
                    chunk("A servlet handles HTTP requests", "PDF")));

            assertThat(result).extracting(RetrievedCourseChunk::content).containsExactly(
                    "Chapter excerpt", "A servlet handles HTTP requests", "JVM class files", "Cover page");
            assertThat(path.get()).isEqualTo("/v1/retrieval/nvidia/nemotron-3.5-rerank-1b/reranking");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aFailingServiceKeepsTheRetrievalOrder() {
        List<RetrievedCourseChunk> chunks = List.of(chunk("first", "PDF"), chunk("second", "PDF"));
        // Nothing listens on port 9: the call fails and the order stays.
        assertThat(reranker("http://127.0.0.1:9/v1/retrieval").rerank("q", chunks)).isEqualTo(chunks);
    }

    @Test
    void offWithoutAKey() {
        CourseChunkReranker reranker = reranker("http://127.0.0.1:9");
        ReflectionTestUtils.setField(reranker, "apiKey", "");
        List<RetrievedCourseChunk> chunks = List.of(chunk("first", "PDF"), chunk("second", "PDF"));
        assertThat(reranker.isActive()).isFalse();
        assertThat(reranker.rerank("q", chunks)).isSameAs(chunks);
    }
}
