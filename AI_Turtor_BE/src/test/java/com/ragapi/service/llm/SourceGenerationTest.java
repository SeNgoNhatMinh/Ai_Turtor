package com.ragapi.service.llm;

import com.ragapi.harness.context.ContextOverflowException;
import com.ragapi.harness.context.ContextPack;
import com.ragapi.harness.context.ContextSectionKind;
import com.ragapi.harness.context.ContextUnit;
import com.ragapi.harness.context.ModelTokenCounters;
import com.ragapi.harness.context.PromptSource;
import com.ragapi.harness.context.TokenCounter;
import com.ragapi.harness.gateway.LlmRole;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The provider-attempt loop of the turn pipeline: every attempt renders the immutable source for
 * that provider, so a shrink forced by one provider never reaches the next one.
 */
class SourceGenerationTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T08:00:00Z"), ZoneOffset.UTC);

    private static final String POLICY = "Trả lời bằng tiếng Việt có dấu. Chỉ dùng tài liệu được cung cấp.";
    private static final String PLAN = "Action: HINT. Pending item: msg-7#2 (vòng đời Servlet). Không đưa đáp án.";
    private static final String QUESTION = "Em chưa hiểu vì sao init() chỉ chạy một lần, cho em gợi ý được không?";
    private static final String REQUIRED_EVIDENCE = "[E1] The servlet container calls init() exactly once after loading the servlet.";

    @Test
    void theNextProviderGetsAFreshRenderingNotThePreviousProvidersShrink() throws Exception {
        List<String> sentToSmall = new ArrayList<>();
        List<String> sentToLarge = new ArrayList<>();
        LlmProviderChain.Provider small = provider("groq-1", "openai/gpt-oss-120b", prompt -> {
            sentToSmall.add(prompt);
            throw new RuntimeException("Request too large for model `openai/gpt-oss-120b` on tokens per minute (TPM): "
                    + "Limit 1500, Requested 1900");
        });
        LlmProviderChain.Provider large = provider("openrouter-1", "qwen/qwen3-32b", prompt -> {
            sentToLarge.add(prompt);
            return "Gợi ý: hãy nghĩ xem container tạo bao nhiêu thể hiện Servlet.";
        });
        Map<String, ProviderProfile> profiles = Map.of(
                "groq-1", profile("groq-1", "groq", "openai/gpt-oss-120b", 600, ModelTokenCounters.o200k(96)),
                "openrouter-1", profile("openrouter-1", "openrouter", "qwen/qwen3-32b", 5000,
                        TokenCounter.charRatio(3.0)));

        SourceGeneration.Outcome outcome = generation(chain(small, large), profiles, LlmLimitSettings.defaults(),
                duration -> { })
                .run(request(List.of(small, large), 896, null, null), new SourceGeneration.Progress());

        assertEquals("openrouter-1", outcome.provider().name());
        assertEquals(2, sentToSmall.size(), "one rendering for its budget, one smaller after its own error");
        assertTrue(sentToSmall.get(1).length() < sentToSmall.get(0).length());
        for (String prompt : sentToSmall) {
            assertProtectedPartsPresent(prompt);
            assertFalse(prompt.contains(optionalEvidence(5)), "the small provider cannot take every passage");
        }
        assertEquals(1, sentToLarge.size());
        assertProtectedPartsPresent(sentToLarge.get(0));
        for (int passage = 2; passage <= 5; passage++) {
            assertTrue(sentToLarge.get(0).contains(optionalEvidence(passage)),
                    "passage E" + passage + " dropped for the small provider must come back for the large one");
        }
        assertTrue(outcome.compiled().droppedUnitIds().isEmpty());
        assertEquals("estimate:chars/3.0", outcome.profile().counter().method());
    }

    @Test
    void protectedContextThatFitsNoProviderIsNeverSent() {
        AtomicInteger calls = new AtomicInteger();
        LlmProviderChain.Provider first = provider("groq-1", "openai/gpt-oss-120b", prompt -> {
            calls.incrementAndGet();
            return "x";
        });
        LlmProviderChain.Provider second = provider("groq-2", "openai/gpt-oss-20b", prompt -> {
            calls.incrementAndGet();
            return "x";
        });
        Map<String, ProviderProfile> profiles = Map.of(
                "groq-1", profile("groq-1", "groq", "openai/gpt-oss-120b", 300, ModelTokenCounters.o200k(96)),
                "groq-2", profile("groq-2", "groq", "openai/gpt-oss-20b", 300, ModelTokenCounters.o200k(96)));
        ContextPack huge = ContextPack.builder("writer:HINT")
                .section(ContextSectionKind.CORE_POLICY, "Rules", ContextUnit.required("policy", POLICY))
                .section(ContextSectionKind.EVIDENCE_PACK, "Material",
                        ContextUnit.evidence("E1", "The servlet lifecycle. ".repeat(400), true, 0))
                .section(ContextSectionKind.USER_TURN, "Student", ContextUnit.required("question", QUESTION))
                .build();

        assertThrows(ContextOverflowException.class, () -> generation(chain(first, second), profiles,
                LlmLimitSettings.defaults(), duration -> { })
                .run(new SourceGeneration.Request(LlmRole.WRITER, "writer.hint", "turn-1", List.of(first, second), 0,
                        PromptSource.of(huge), null, 896, null, null, false, null), new SourceGeneration.Progress()));
        assertEquals(0, calls.get());
    }

    @Test
    void aWriterIsNotSentWhenItsMandatoryReviewCannotRunBeforeTheDeadline() {
        AtomicInteger calls = new AtomicInteger();
        LlmProviderChain.Provider writer = provider("groq-1", "openai/gpt-oss-120b", prompt -> {
            calls.incrementAndGet();
            return "answer";
        });
        LlmLimitSettings settings = LlmLimitSettings.of(Map.of(
                "llm.quota.limits.groq-openai-gpt-oss-120b.tpm", "3000"));
        ProviderProfile groq = ProviderProfiles.derive("groq-1", "groq", "openai/gpt-oss-120b", settings);
        Map<String, ProviderProfile> profiles = Map.of("groq-1", groq);
        SourceGeneration.ReviewNeed review = new SourceGeneration.ReviewNeed(List.of(groq), 2048);

        QuotaUnavailableException refused = assertThrows(QuotaUnavailableException.class,
                () -> generation(chain(writer), profiles, settings, duration -> { })
                        .run(request(List.of(writer), 896, CLOCK.instant().plusSeconds(20), review),
                                new SourceGeneration.Progress()));

        assertEquals(0, calls.get(), "the writer must not spend quota on an answer nobody can check");
        assertEquals(List.of("groq:openai/gpt-oss-120b"), refused.groups());
    }

    @Test
    void aShortProviderWaitIsHonouredOnceThenTheSameProviderIsTriedAgain() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        List<Duration> slept = new ArrayList<>();
        LlmProviderChain.Provider groq = provider("groq-1", "openai/gpt-oss-120b", prompt -> {
            if (calls.incrementAndGet() == 1) {
                throw new RuntimeException("HTTP 429 Rate limit reached for model `openai/gpt-oss-120b`. "
                        + "Please try again in 1.5s.");
            }
            return "ok";
        });
        Map<String, ProviderProfile> profiles = Map.of(
                "groq-1", profile("groq-1", "groq", "openai/gpt-oss-120b", 5000, ModelTokenCounters.o200k(96)));
        SourceGeneration.Progress progress = new SourceGeneration.Progress();

        SourceGeneration.Outcome outcome = generation(chain(groq), profiles, LlmLimitSettings.defaults(), slept::add)
                .run(request(List.of(groq), 896, null, null), progress);

        assertEquals("ok", outcome.text());
        assertEquals(2, calls.get());
        assertEquals(List.of(Duration.ofMillis(1500)), slept);
        assertEquals(2, progress.attempts);
    }

    @Test
    void aLongProviderWaitIsNotSleptAndTheCallMovesOn() throws Exception {
        List<Duration> slept = new ArrayList<>();
        LlmProviderChain.Provider limited = provider("groq-1", "openai/gpt-oss-120b", prompt -> {
            throw new RuntimeException("HTTP 429 Rate limit reached. Please try again in 7m12s.");
        });
        LlmProviderChain.Provider other = provider("openrouter-1", "qwen/qwen3-32b", prompt -> "fallback");
        Map<String, ProviderProfile> profiles = Map.of(
                "groq-1", profile("groq-1", "groq", "openai/gpt-oss-120b", 5000, ModelTokenCounters.o200k(96)),
                "openrouter-1", profile("openrouter-1", "openrouter", "qwen/qwen3-32b", 5000,
                        TokenCounter.charRatio(3.0)));

        SourceGeneration.Outcome outcome = generation(chain(limited, other), profiles, LlmLimitSettings.defaults(),
                slept::add).run(request(List.of(limited, other), 896, null, null), new SourceGeneration.Progress());

        assertEquals("openrouter-1", outcome.provider().name());
        assertTrue(slept.isEmpty());
    }

    private static void assertProtectedPartsPresent(String prompt) {
        assertTrue(prompt.contains(POLICY), "core policy");
        assertTrue(prompt.contains(PLAN), "turn plan");
        assertTrue(prompt.contains(QUESTION), "student question");
        assertTrue(prompt.contains(REQUIRED_EVIDENCE), "required evidence");
    }

    private static String optionalEvidence(int passage) {
        return "[E" + passage + "] " + ("Passage " + passage + " explains how the container manages servlet "
                + "instances, threads and the service() method for each request. ").repeat(10).strip();
    }

    private static ContextPack pack() {
        List<ContextUnit> evidence = new ArrayList<>();
        evidence.add(ContextUnit.evidence("E1", REQUIRED_EVIDENCE, true, 0));
        for (int passage = 2; passage <= 5; passage++) {
            evidence.add(ContextUnit.evidence("E" + passage, optionalEvidence(passage), false, 10 - passage));
        }
        return ContextPack.builder("writer:HINT")
                .section(ContextSectionKind.CORE_POLICY, "Rules", ContextUnit.required("policy", POLICY))
                .section(ContextSectionKind.EVIDENCE_PACK, "Material", evidence)
                .section(ContextSectionKind.TURN_PLAN, "This turn", ContextUnit.required("plan:action", PLAN))
                .section(ContextSectionKind.USER_TURN, "Student", ContextUnit.required("question", QUESTION))
                .build();
    }

    private static SourceGeneration.Request request(List<LlmProviderChain.Provider> order, int completion,
                                                    Instant deadline, SourceGeneration.ReviewNeed review) {
        return new SourceGeneration.Request(LlmRole.WRITER, "writer.hint", "turn-1", order, 0,
                PromptSource.of(pack()), null, completion, null, deadline, false, review);
    }

    private static SourceGeneration generation(LlmProviderChain chain, Map<String, ProviderProfile> profiles,
                                               LlmLimitSettings settings, SourceGeneration.Sleeper sleeper) {
        return new SourceGeneration(chain, provider -> profiles.get(provider.name()), new QuotaLedger(CLOCK),
                settings, 8, Duration.ofSeconds(8), CLOCK, sleeper, () -> null, () -> { });
    }

    private static ProviderProfile profile(String id, String family, String model, int appInput, TokenCounter counter) {
        return new ProviderProfile(id, family, model, appInput, 0, 0, 0, 0, family + ":" + model, counter);
    }

    private static LlmProviderChain chain(LlmProviderChain.Provider... providers) {
        return new LlmProviderChain(List.of(providers), Duration.ZERO, CLOCK);
    }

    private interface Reply {
        String answer(String prompt) throws Exception;
    }

    private static LlmProviderChain.Provider provider(String name, String model, Reply reply) {
        return new LlmProviderChain.Provider(name, model, reply::answer, (prompt, maxTokens) -> reply.answer(prompt));
    }
}
