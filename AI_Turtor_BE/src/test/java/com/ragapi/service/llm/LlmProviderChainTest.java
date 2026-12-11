package com.ragapi.service.llm;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmProviderChainTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-07-28T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void fallsBackOnQuotaAndPlacesProviderInCooldown() throws Exception {
        AtomicInteger primaryCalls = new AtomicInteger();
        AtomicInteger fallbackCalls = new AtomicInteger();
        LlmProviderChain chain = chain(
                provider("groq", prompt -> {
                    primaryCalls.incrementAndGet();
                    throw new RuntimeException("HTTP 429 rate limit exceeded");
                }),
                provider("primary", prompt -> {
                    fallbackCalls.incrementAndGet();
                    return "ok";
                })
        );

        LlmProviderChain.Result first = chain.generate("question");
        LlmProviderChain.Result second = chain.generate("question 2");

        assertEquals("primary", first.provider());
        assertEquals("primary", second.provider());
        assertEquals(1, primaryCalls.get());
        assertEquals(2, fallbackCalls.get());
        assertTrue(chain.isCoolingDown("groq"));
    }

    @Test
    void fallsBackOnAuthenticationFailureAndDisablesBrokenProvider() throws Exception {
        AtomicInteger fallbackCalls = new AtomicInteger();
        LlmProviderChain chain = chain(
                provider("groq", prompt -> { throw new RuntimeException("HTTP 401 invalid API key"); }),
                provider("primary", prompt -> {
                    fallbackCalls.incrementAndGet();
                    return "must not run";
                })
        );

        assertEquals("primary", chain.generate("question").provider());
        assertEquals(1, fallbackCalls.get());
        assertTrue(chain.isCoolingDown("groq"));
    }

    @Test
    void doesNotFallbackOnBadRequest() {
        AtomicInteger fallbackCalls = new AtomicInteger();
        LlmProviderChain chain = chain(
                provider("groq", prompt -> { throw new RuntimeException("HTTP 400 bad request"); }),
                provider("primary", prompt -> {
                    fallbackCalls.incrementAndGet();
                    return "must not run";
                })
        );

        assertThrows(RuntimeException.class, () -> chain.generate("question"));
        assertEquals(0, fallbackCalls.get());
    }

    @Test
    void fallsBackOnTimeoutAndServerErrors() throws Exception {
        LlmProviderChain chain = chain(
                provider("groq", prompt -> { throw new RuntimeException("request timed out"); }),
                provider("primary", prompt -> { throw new RuntimeException("HTTP 503 unavailable"); }),
                provider("openrouter", prompt -> "answer")
        );

        assertEquals("openrouter", chain.generate("question").provider());
    }

    @Test
    void qualityFallbackSkipsTheProviderThatReturnedAnUnusableSuccess() throws Exception {
        AtomicInteger primaryCalls = new AtomicInteger();
        AtomicInteger fallbackCalls = new AtomicInteger();
        LlmProviderChain chain = chain(
                provider("primary", prompt -> {
                    primaryCalls.incrementAndGet();
                    return "material is insufficient";
                }),
                provider("fallback", prompt -> {
                    fallbackCalls.incrementAndGet();
                    return "grounded answer";
                })
        );

        assertEquals("primary", chain.generate("question").provider());
        LlmProviderChain.Result recovered = chain.generateQualityFallback("recovery question");

        assertEquals("fallback", recovered.provider());
        assertEquals("grounded answer", recovered.text());
        assertEquals(1, primaryCalls.get());
        assertEquals(1, fallbackCalls.get());
    }

    @Test
    void qualityFallbackContinuesAcrossModelsUntilTheAnswerPassesTheQualityGate() throws Exception {
        LlmProviderChain chain = chain(
                provider("primary", prompt -> "initial refusal"),
                provider("fallback-1", prompt -> "another refusal"),
                provider("fallback-2", prompt -> "grounded answer")
        );

        LlmProviderChain.Result recovered = chain.generateQualityFallback(
                "recovery question",
                answer -> !answer.contains("refusal")
        );

        assertEquals("fallback-2", recovered.provider());
        assertEquals("grounded answer", recovered.text());
        assertEquals(1L, chain.snapshot().stream()
                .filter(row -> "fallback-1".equals(row.get("provider")))
                .findFirst().orElseThrow().get("qualityRejections"));
    }

    @Test
    void fallsBackToLocalWhenHostedProvidersAreOutOfQuota() throws Exception {
        LlmProviderChain chain = chain(
                provider("groq", prompt -> { throw new RuntimeException("HTTP 429 tokens per day quota exceeded"); }),
                provider("nvidia", prompt -> { throw new RuntimeException("HTTP 429 rate limit exceeded"); }),
                provider("openrouter", prompt -> { throw new RuntimeException("HTTP 402 insufficient credits"); }),
                provider("ollama", prompt -> "local-answer")
        );

        LlmProviderChain.Result result = chain.generate("question");

        assertEquals("ollama", result.provider());
        assertEquals("local-answer", result.text());
        assertEquals(1L, chain.snapshot().stream()
                .filter(row -> "groq".equals(row.get("provider")))
                .findFirst().orElseThrow().get("quotaFailures"));
    }

    @Test
    void retriesTheSameProviderWithAShorterPromptWhenTheInputExceedsTheTokenLimit() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> retried = new AtomicReference<>();
        String prompt = "COURSE MATERIAL CONTEXT:\n" + "A".repeat(20_000) + "\nSTUDENT QUESTION:\nBài 3: Files";
        LlmProviderChain chain = chain(provider("groq", sent -> {
            if (calls.incrementAndGet() == 1) {
                throw new RuntimeException(
                        "Request too large for model on tokens per minute (TPM): Limit 8000, Requested 9334");
            }
            retried.set(sent);
            return "lesson about files";
        }));

        LlmProviderChain.Result result = chain.generate(prompt);

        assertEquals("lesson about files", result.text());
        assertEquals("groq", result.provider());
        assertEquals(2, calls.get());
        assertTrue(retried.get().length() < prompt.length());
        assertTrue(retried.get().contains("Bài 3: Files"));
        // The result names the prompt the answer actually came from: the shortened one.
        assertEquals(retried.get(), result.prompt());
        assertTrue(chain.snapshot().stream()
                .filter(row -> "groq".equals(row.get("provider")))
                .findFirst().orElseThrow().get("quotaFailures").equals(0L));
    }

    @Test
    void continuesAfterGroqNetworkAccessDeniedInsteadOfAbortingTheChain() throws Exception {
        LlmProviderChain chain = chain(
                provider("groq-2", prompt -> {
                    throw new RuntimeException(
                            "OpenAiHttpException: {\"error\":{\"message\":\"Access denied. Please check your network settings.\"}}");
                }),
                provider("groq-worker1", prompt -> "Câu hỏi: Nút next trỏ tới đâu?\nA. Null\nB. Nút kế\nC. Head\nĐáp án: B\nGiải thích: next trỏ tới nút kế.")
        );

        LlmProviderChain.Result result = chain.generate("quiz");

        assertEquals("groq-worker1", result.provider());
        assertTrue(result.text().contains("Đáp án: B"));
    }

    @Test
    void continuesAfterARetiredModelInsteadOfAbortingTheChain() throws Exception {
        LlmProviderChain chain = chain(
                provider("nvidia", prompt -> {
                    throw new RuntimeException("HTTP 410 Gone: model has reached its end of life");
                }),
                provider("ollama", prompt -> "local-answer")
        );

        LlmProviderChain.Result result = chain.generate("Bài 3: Files");

        assertEquals("ollama", result.provider());
        assertEquals("local-answer", result.text());
    }

    @Test
    void groqOutputTokenLimitFallsBackToLocalInsteadOfAbortingChain() throws Exception {
        String groqOtpm = """
                RuntimeException: dev.ai4j.openai4j.OpenAiHttpException: \
                {"error":{"message":"Request too large for model `qwen/qwen3.6-27b` in organization \
                `org_01kymn2ptjfb3t58js3hweteh2` service tier `on_demand` on output tokens per minute (OTPM): \
                Limit 1000, Requested 2048. The request's expected output tokens exceed the enforced limit; \
                reduce max_tokens (or the request's expected output) and try again.",\
                "type":"tokens","code":"rate_limit_exceeded"}}
                """;
        LlmProviderChain chain = chain(
                provider("groq-2", prompt -> { throw new RuntimeException(groqOtpm); }),
                provider("nvidia", prompt -> { throw new RuntimeException("HTTP 429 rate_limit_exceeded"); }),
                provider("ollama", prompt -> "local-answer")
        );

        LlmProviderChain.Result result = chain.generate("Đào sâu bài 4: cache L2/L3");

        assertEquals("ollama", result.provider());
        assertEquals("local-answer", result.text());
        assertTrue(chain.isCoolingDown("groq-2"));
    }

    @Test
    void rejectsEmptyProviderConfiguration() {
        assertThrows(IllegalArgumentException.class,
                () -> new LlmProviderChain(List.of(), Duration.ofSeconds(60), FIXED_CLOCK));
    }

    @Test
    void handlesThirtyConcurrentStudentRequests() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        LlmProviderChain chain = chain(provider("groq", prompt -> {
            calls.incrementAndGet();
            return "answer:" + prompt;
        }));
        ExecutorService executor = Executors.newFixedThreadPool(10);
        try {
            List<Callable<LlmProviderChain.Result>> requests = java.util.stream.IntStream.range(0, 30)
                    .mapToObj(index -> (Callable<LlmProviderChain.Result>) () -> chain.generate("student-" + index))
                    .toList();
            List<Future<LlmProviderChain.Result>> futures = executor.invokeAll(requests);

            assertEquals(30, calls.get());
            for (int index = 0; index < futures.size(); index++) {
                assertEquals("answer:student-" + index, futures.get(index).get().text());
                assertEquals("groq", futures.get(index).get().provider());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void movesQuotaExhaustedProviderToEndForSubsequentRequests() throws Exception {
        AtomicInteger groqCalls = new AtomicInteger();
        AtomicInteger nvidiaCalls = new AtomicInteger();
        LlmProviderChain chain = new LlmProviderChain(
                List.of(
                        provider("groq", prompt -> {
                            groqCalls.incrementAndGet();
                            throw new RuntimeException("HTTP 429 rate limit exceeded");
                        }),
                        provider("nvidia", prompt -> {
                            nvidiaCalls.incrementAndGet();
                            return "nvidia-answer";
                        })
                ),
                Duration.ofSeconds(60),
                Duration.ofSeconds(30),
                Duration.ofMinutes(15),
                Duration.ofHours(24),
                true,
                FIXED_CLOCK
        );

        assertEquals("nvidia", chain.generate("q1").provider());
        assertEquals("nvidia", chain.generate("q2").provider());
        assertEquals(1, groqCalls.get());
        assertEquals(2, nvidiaCalls.get());
        assertTrue(chain.isCoolingDown("groq"));
    }

    @Test
    void startsCooldownWhenTheFailedAttemptCompletes() throws Exception {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-07-28T00:00:00Z"));
        Clock advancingClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        };
        LlmProviderChain chain = new LlmProviderChain(
                List.of(
                        provider("slow", prompt -> {
                            now.set(now.get().plusSeconds(90));
                            throw new RuntimeException("request timed out");
                        }),
                        provider("fallback", prompt -> "answer")
                ),
                Duration.ofSeconds(60),
                advancingClock
        );

        assertEquals("fallback", chain.generate("question").provider());
        assertTrue(chain.isCoolingDown("slow"));
    }

    @Test
    void exposesProviderLatencyMetrics() throws Exception {
        LlmProviderChain chain = chain(provider("groq", prompt -> "answer"));

        chain.generate("question");

        Map<String, Object> metrics = chain.snapshot().get(0);
        assertTrue(metrics.containsKey("lastLatencyMs"));
        assertTrue(metrics.containsKey("averageLatencyMs"));
        assertTrue(metrics.containsKey("maxLatencyMs"));
        assertTrue((long) metrics.get("lastLatencyMs") >= 0L);
        assertTrue((long) metrics.get("averageLatencyMs") >= 0L);
        assertTrue((long) metrics.get("maxLatencyMs") >= 0L);
    }

    @Test
    void stopsStartingNewProvidersAfterTheGenerationDeadline() {
        AtomicInteger fallbackCalls = new AtomicInteger();
        LlmProviderChain chain = new LlmProviderChain(
                List.of(
                        provider("slow", prompt -> {
                            Thread.sleep(20);
                            throw new RuntimeException("request timed out");
                        }),
                        provider("fallback", prompt -> {
                            fallbackCalls.incrementAndGet();
                            return "too-late";
                        })
                ),
                Duration.ZERO,
                Duration.ZERO,
                Duration.ZERO,
                Duration.ZERO,
                true,
                Duration.ofMillis(5),
                FIXED_CLOCK
        );

        assertThrows(java.util.concurrent.TimeoutException.class, () -> chain.generate("question"));
        assertEquals(0, fallbackCalls.get());
    }

    @Test
    void stillCallsLocalOllamaAfterTheGenerationDeadline() throws Exception {
        LlmProviderChain chain = new LlmProviderChain(
                List.of(
                        provider("slow", prompt -> {
                            Thread.sleep(20);
                            throw new RuntimeException("HTTP 503 Service is overloaded");
                        }),
                        provider("ollama", prompt -> "local-answer")
                ),
                Duration.ZERO,
                Duration.ZERO,
                Duration.ZERO,
                Duration.ZERO,
                true,
                Duration.ofMillis(5),
                FIXED_CLOCK
        );

        LlmProviderChain.Result result = chain.generate("question");

        assertEquals("ollama", result.provider());
        assertEquals("local-answer", result.text());
    }

    @Test
    void preferringModelsTriesPreferredModelFirstThenFallsBack() throws Exception {
        LlmProviderChain chain = new LlmProviderChain(List.of(
                new LlmProviderChain.Provider("slow-first", "model-a", prompt -> {
                    throw new RuntimeException("HTTP 429 rate limit exceeded");
                }),
                new LlmProviderChain.Provider("worker1", "model-b", prompt -> "worker1-answer"),
                new LlmProviderChain.Provider("last", "model-c", prompt -> "last-answer")
        ), Duration.ofSeconds(60), FIXED_CLOCK);

        LlmProviderChain.Result result = chain.generatePreferringModels("question", List.of("model-b", "model-c"));

        assertEquals("worker1-answer", result.text());
        assertEquals("worker1", result.provider());
    }

    @Test
    void preferringModelsFallsBackToChainOrderWhenPreferredFails() throws Exception {
        LlmProviderChain chain = new LlmProviderChain(List.of(
                new LlmProviderChain.Provider("first", "model-a", prompt -> "chain-answer"),
                new LlmProviderChain.Provider("worker1", "model-b", prompt -> {
                    throw new RuntimeException("HTTP 429 rate limit exceeded");
                })
        ), Duration.ofSeconds(60), FIXED_CLOCK);

        LlmProviderChain.Result result = chain.generatePreferringModels("question", List.of("model-b"));

        assertEquals("chain-answer", result.text());
        assertEquals("first", result.provider());
    }

    private LlmProviderChain chain(LlmProviderChain.Provider... providers) {
        return new LlmProviderChain(List.of(providers), Duration.ofSeconds(60), FIXED_CLOCK);
    }

    @Test
    void courseContentNeverReachesAnExcludedRouter() throws Exception {
        AtomicInteger routerCalls = new AtomicInteger();
        LlmProviderChain chain = new LlmProviderChain(List.of(
                new LlmProviderChain.Provider("groq", "openai/gpt-oss-120b", prompt -> {
                    throw new RuntimeException("HTTP 429 rate limit exceeded");
                }),
                new LlmProviderChain.Provider("openrouter-free-router", "openrouter/free", prompt -> {
                    routerCalls.incrementAndGet();
                    return "router-answer";
                }),
                new LlmProviderChain.Provider("nvidia", "nvidia/nemotron-3-super-120b-a12b", prompt -> "fixed-answer")),
                Duration.ZERO, FIXED_CLOCK);
        java.util.Set<String> excluded = java.util.Set.of("openrouter/free");

        assertEquals("nvidia", chain.generateExcluding("q", excluded).provider());
        assertEquals("nvidia", chain.generatePreferringModels("q", List.of("openrouter/free"), excluded).provider());
        assertEquals(0, routerCalls.get());

        // The quality fallback skips the first provider: without the exclusion it would reach the router.
        LlmProviderChain fallback = new LlmProviderChain(List.of(
                new LlmProviderChain.Provider("groq", "openai/gpt-oss-120b", prompt -> "first-answer"),
                new LlmProviderChain.Provider("openrouter-free-router", "openrouter/free", prompt -> {
                    routerCalls.incrementAndGet();
                    return "router-answer";
                }),
                new LlmProviderChain.Provider("nvidia", "nvidia/nemotron-3-super-120b-a12b", prompt -> "fixed-answer")),
                Duration.ZERO, FIXED_CLOCK);
        assertEquals("nvidia", fallback.generateQualityFallback("q", answer -> true, excluded).provider());
        assertEquals(0, routerCalls.get());
    }

    @Test
    void excludingEveryProviderFailsInsteadOfUsingOne() {
        LlmProviderChain chain = new LlmProviderChain(List.of(
                new LlmProviderChain.Provider("openrouter-free-router", "openrouter/free", prompt -> "router-answer")),
                Duration.ZERO, FIXED_CLOCK);

        assertThrows(IllegalStateException.class,
                () -> chain.generateExcluding("q", java.util.Set.of("openrouter/free")));
    }

    /** Groq's TPM message contains "Requested 4011": it is a quota failure, not HTTP 401. */
    @Test
    void aRateLimitWhoseNumbersContainAStatusCodeIsAQuotaFailure() throws Exception {
        LlmProviderChain chain = chain(
                provider("groq-worker1", prompt -> {
                    throw new RuntimeException("{\"error\":{\"message\":\"Rate limit reached for model `openai/gpt-oss-120b` "
                            + "service tier `on_demand` on tokens per minute (TPM): Limit 8000, Used 5758, Requested 4011. "
                            + "Please try again in 13.2675s.\"}}");
                }),
                provider("fallback", prompt -> "ok"));

        assertEquals("fallback", chain.generate("q").provider());
        Map<String, Object> worker1 = chain.snapshot().stream()
                .filter(row -> "groq-worker1".equals(row.get("provider"))).findFirst().orElseThrow();
        assertEquals("QUOTA", worker1.get("lastFailureKind"));
        assertEquals(0L, worker1.get("authFailures"));
    }

    /** A lost network once stopped the chain at its first provider, as if the request itself were bad. */
    @Test
    void aNetworkFailureMovesOnToTheNextProvider() throws Exception {
        LlmProviderChain chain = chain(
                provider("groq-1", prompt -> {
                    throw new RuntimeException(new RuntimeException(new java.net.SocketException("Network is unreachable")));
                }),
                provider("ollama", prompt -> "ok"));

        assertEquals("ollama", chain.generate("q").provider());
        Map<String, Object> groq = chain.snapshot().stream()
                .filter(row -> "groq-1".equals(row.get("provider"))).findFirst().orElseThrow();
        assertEquals("TRANSIENT", groq.get("lastFailureKind"));
    }

    private LlmProviderChain.Provider provider(String name, LlmProviderChain.Generator generator) {
        return new LlmProviderChain.Provider(name, name + "-model", generator);
    }
}
