package com.ragapi.service.llm;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenRouterChatServiceTest {

    @Test
    void keepsOllamaAsTheLastFallbackWhenTheProviderChainIsCapped() {
        List<LlmRuntimeSlot> available = List.of(
                cloud("groq-4"),
                cloud("nvidia-1"),
                cloud("openrouter-primary"),
                cloud("openrouter-fallback"),
                cloud("openrouter-free-router"),
                ollama()
        );

        List<LlmRuntimeSlot> selected = OpenRouterChatService.selectRuntimeSlots(available, 5);

        assertEquals(
                List.of("groq-4", "nvidia-1", "openrouter-primary", "openrouter-fallback", "ollama"),
                selected.stream().map(LlmRuntimeSlot::providerId).toList()
        );
    }

    @Test
    void usesOllamaWhenOnlyOneAttemptIsAllowed() {
        List<LlmRuntimeSlot> selected = OpenRouterChatService.selectRuntimeSlots(
                List.of(cloud("groq-4"), ollama()),
                1
        );

        assertEquals(List.of("ollama"), selected.stream().map(LlmRuntimeSlot::providerId).toList());
    }

    @Test
    void preservesConfiguredOrderWhenTheChainDoesNotNeedCapping() {
        List<LlmRuntimeSlot> available = List.of(cloud("groq-4"), ollama());

        assertEquals(available, OpenRouterChatService.selectRuntimeSlots(available, 5));
    }

    private LlmRuntimeSlot cloud(String providerId) {
        return new LlmRuntimeSlot(
                providerId,
                "cloud",
                providerId,
                providerId + "-model",
                "https://example.test/v1",
                "key",
                15,
                0,
                LlmRuntimeSlot.LlmRuntimeSlotKind.OPENAI_COMPAT
        );
    }

    private LlmRuntimeSlot ollama() {
        return new LlmRuntimeSlot(
                "ollama",
                "ollama",
                "Ollama local fallback",
                "gemma3:4b",
                "http://localhost:11434",
                "",
                120,
                0,
                LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA
        );
    }

    private static final String GROUNDED_PROMPT = "COURSE MATERIAL CONTEXT:\nServlets override doGet. Contact admin@example.com.\n"
            + "STUDENT QUESTION:\nServlet là gì?";

    private static OpenRouterChatService serviceAnswering(String answer) {
        OpenRouterChatService service = new OpenRouterChatService(new PrivacySanitizer(true), null, null);
        ReflectionTestUtils.setField(service, "maxInputTokens", 5000);
        ReflectionTestUtils.setField(service, "providerChain", new LlmProviderChain(
                List.of(new LlmProviderChain.Provider("groq-worker1", "openai/gpt-oss-120b", sent -> answer)),
                Duration.ofSeconds(60), Clock.fixed(Instant.parse("2026-12-11T00:00:00Z"), ZoneOffset.UTC)));
        return service;
    }

    @Test
    void tellsTheObserverWhichPromptWorkerOneWasActuallySent() {
        OpenRouterChatService service = serviceAnswering("Servlet là lớp Java xử lý yêu cầu HTTP.");
        List<String> observed = new ArrayList<>();
        service.setGenerationObserver((operation, provider, model, sentPrompt) ->
                observed.add(operation + "|" + provider + "|" + model + "|" + sentPrompt));

        service.generateWorker1Answer(GROUNDED_PROMPT, "Servlet là gì?");

        assertEquals(1, observed.size());
        String seen = observed.get(0);
        assertTrue(seen.startsWith("worker-1-answer|groq-worker1|openai/gpt-oss-120b|"), seen);
        assertTrue(seen.contains("Servlets override doGet."), seen);
        // What the model read is the privacy-masked prompt, not the original.
        assertFalse(seen.contains("admin@example.com"), seen);
    }

    @Test
    void aFailingObserverNeverCostsTheStudentTheAnswer() {
        OpenRouterChatService service = serviceAnswering("Servlet là lớp Java xử lý yêu cầu HTTP.");
        service.setGenerationObserver((operation, provider, model, sentPrompt) -> {
            throw new IllegalStateException("trace store down");
        });

        assertEquals("Servlet là lớp Java xử lý yêu cầu HTTP.",
                service.generateWorker1Answer(GROUNDED_PROMPT, "Servlet là gì?"));
    }
}
