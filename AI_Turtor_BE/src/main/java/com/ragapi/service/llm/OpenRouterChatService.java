package com.ragapi.service.llm;
import com.ragapi.service.chat.AnswerStreamHub;
import com.ragapi.service.chat.ChatGenerationGate;
import com.ragapi.service.llm.LlmProviderChain.Provider;

import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.harness.util.StudentFacingMessages;
import com.ragapi.util.TextSanitizer;
import com.ragapi.harness.util.VietnameseOutputEnforcer;
import com.ragapi.harness.util.RagStageTimer;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.StreamingResponseHandler;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.model.output.Response;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
public class OpenRouterChatService {

    private final PrivacySanitizer privacySanitizer;
    private final LlmProviderAdminService providerAdminService;
    private final ChatGenerationGate generationGate;
    private AnswerStreamHub answerStreams;

    /** Set only around a student-facing answer: where its tokens are previewed. */
    private static final ThreadLocal<ChatGenerationGate.Owner> STREAM_TARGET = new ThreadLocal<>();

    /**
     * Set only around a student-facing answer: the system message (guardrails.md "System prompt")
     * that limits the model to the data given in the request. Providers run on the calling
     * thread, so every provider attempt of that answer sends it.
     */
    private static final ThreadLocal<String> SYSTEM_PROMPT = new ThreadLocal<>();

    private com.ragapi.harness.scope.HarnessGuardrailsService guardrails;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setGuardrails(com.ragapi.harness.scope.HarnessGuardrailsService guardrails) {
        this.guardrails = guardrails;
    }

    public OpenRouterChatService(
            PrivacySanitizer privacySanitizer,
            LlmProviderAdminService providerAdminService,
            ChatGenerationGate generationGate
    ) {
        this.privacySanitizer = privacySanitizer;
        this.providerAdminService = providerAdminService;
        this.generationGate = generationGate;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setAnswerStreams(AnswerStreamHub answerStreams) {
        this.answerStreams = answerStreams;
    }

    @Value("${llm.answer-streaming.enabled:false}")
    private boolean answerStreamingEnabled;

    @Value("${llm.cooldown-seconds:60}")
    private int providerCooldownSeconds;

    @Value("${llm.quota-cooldown-seconds:900}")
    private int quotaCooldownSeconds;

    @Value("${llm.quota-soft-cooldown-seconds:120}")
    private int quotaSoftCooldownSeconds;

    @Value("${llm.daily-quota-cooldown-seconds:86400}")
    private int dailyQuotaCooldownSeconds;

    @Value("${llm.provider-reorder-on-quota:true}")
    private boolean providerReorderOnQuota;

    @Value("${llm.skip-diacritics-for-english-questions:true}")
    private boolean skipDiacriticsForEnglishQuestions;

    @Value("${llm.diacritics-correction-enabled:true}")
    private boolean diacriticsCorrectionEnabled;

    @Value("${llm.skip-diacritics-for-ollama:true}")
    private boolean skipDiacriticsForOllama;

    @Value("${llm.cloud-failover-timeout-seconds:12}")
    private int cloudFailoverTimeoutSeconds;

    @Value("${llm.max-provider-attempts:5}")
    private int maxProviderAttempts;

    @Value("${llm.generation-deadline-seconds:180}")
    private int generationDeadlineSeconds;

    @Value("${llm.max-input-tokens:5000}")
    private int maxInputTokens;

    @Value("${llm.max-output-tokens:2048}")
    private int maxOutputTokens;

    @Value("${llm.temperature:0.2}")
    private double cloudTemperature;

    /** Preferred models for Worker 1 (main answer), in order, before the rest of the chain. */
    @Value("${ai.worker.worker-1.models:openai/gpt-oss-120b,nvidia/nemotron-3-ultra-550b-a55b:free}")
    private String worker1ModelNames;

    @Value("${ollama.chat.temperature:0.2}")
    private double ollamaTemperature;

    @Value("${ollama.chat.top-k:40}")
    private int ollamaTopK;

    @Value("${ollama.chat.num-predict:768}")
    private int ollamaNumPredict;

    @Value("${ollama.chat.num-ctx:4096}")
    private int ollamaNumCtx;

    @Value("${ollama.chat.max-retries:0}")
    private int ollamaMaxRetries;

    private volatile LlmProviderChain providerChain;
    private volatile boolean ollamaOnlyActive;
    private volatile boolean ollamaActive;
    private volatile String resolvedOllamaBaseUrl;

    @PostConstruct
    void init() {
        reloadProviderChain(true);
    }

    public synchronized void reloadProviderChain() {
        reloadProviderChain(false);
    }

    private synchronized void reloadProviderChain(boolean failIfEmpty) {
        List<LlmRuntimeSlot> availableSlots = providerAdminService.activeRuntimeSlots();
        List<LlmRuntimeSlot> slots = selectRuntimeSlots(availableSlots, maxProviderAttempts);
        if (availableSlots.size() > slots.size()) {
            log.warn("Provider chain capped at {} attempts; {} lower-priority slots are excluded",
                    slots.size(), availableSlots.size() - slots.size());
        }
        ollamaActive = slots.stream().anyMatch(slot -> slot.kind() == LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA);
        ollamaOnlyActive = ollamaActive && slots.stream()
                .allMatch(slot -> slot.kind() == LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA);
        List<LlmProviderChain.Provider> providers = buildProviders(slots);
        if (providers.isEmpty()) {
            if (failIfEmpty) {
                throw new IllegalStateException("No LLM provider is configured. Set at least one provider API key or enable Ollama chat");
            }
            providerChain = null;
            log.warn("LLM provider chain reloaded with zero active providers");
            return;
        }
        LlmProviderChain chain = new LlmProviderChain(providers,
                Duration.ofSeconds(Math.max(0, providerCooldownSeconds)),
                Duration.ofSeconds(Math.max(0, quotaSoftCooldownSeconds)),
                Duration.ofSeconds(Math.max(0, quotaCooldownSeconds)),
                Duration.ofSeconds(Math.max(0, dailyQuotaCooldownSeconds)),
                providerReorderOnQuota,
                Duration.ofSeconds(Math.max(1, generationDeadlineSeconds)),
                java.time.Clock.systemUTC());
        if (generationGate != null) {
            chain.setCancelCheck(generationGate::checkpoint);
        }
        providerChain = chain;
        log.info("LLM provider chain reloaded: ollamaOnly={}, providers={}",
                ollamaOnlyActive,
                providers.stream().map(provider -> provider.name() + "/" + provider.model()).toList());
    }

    static List<LlmRuntimeSlot> selectRuntimeSlots(List<LlmRuntimeSlot> availableSlots, int maxProviderAttempts) {
        int limit = Math.max(1, maxProviderAttempts);
        if (availableSlots.size() <= limit) {
            return List.copyOf(availableSlots);
        }

        LlmRuntimeSlot localFallback = availableSlots.stream()
                .filter(slot -> slot.kind() == LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA)
                .findFirst()
                .orElse(null);
        if (localFallback == null) {
            return availableSlots.stream().limit(limit).toList();
        }

        List<LlmRuntimeSlot> selected = availableSlots.stream()
                .filter(slot -> slot.kind() != LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA)
                .limit(Math.max(0, limit - 1L))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        selected.add(localFallback);
        return List.copyOf(selected);
    }

    public boolean isOllamaOnlyActive() {
        return ollamaOnlyActive;
    }

    public boolean isOllamaActive() {
        return ollamaActive;
    }

    public String resolvedOllamaBaseUrl() {
        return resolvedOllamaBaseUrl;
    }

    public String generate(String prompt) {
        return generate(prompt, null);
    }

    public String generate(String prompt, String studentQuestion) {
        return generate(prompt, studentQuestion, false);
    }

    public String generateQualityFallback(String prompt, String studentQuestion) {
        return generate(prompt, studentQuestion, true);
    }

    /**
     * Worker 1 (main answer generator): tries the configured Worker 1 models
     * first (dedicated Groq key with llama-3.3-70b-versatile, then Nemotron
     * Ultra free, then GPT-OSS 120B) before the rest of the provider chain.
     */
    public String generateWorker1Answer(String prompt, String studentQuestion) {
        String wrapped = VietnameseOutputEnforcer.wrapPrompt(prompt);
        if (ollamaOnlyActive) {
            wrapped = VietnameseOutputEnforcer.wrapOllamaCompleteness(wrapped);
        }
        try {
            LlmProviderChain chain = providerChain;
            if (chain == null) {
                throw new IllegalStateException("LLM provider chain is not initialized");
            }
            String safePrompt = fitPrompt(privacySanitizer.sanitize(wrapped));
            long startedNanos = System.nanoTime();
            LlmProviderChain.Result result = withAnswerStream(() -> withSystemPrompt(
                    () -> chain.generatePreferringModels(safePrompt, worker1Models())));
            log.info("LLM generation succeeded: operation=worker-1-answer, provider={}, model={}, elapsedMs={}",
                    result.provider(), result.model(), elapsedMillis(startedNanos));
            String answer = TextSanitizer.cleanForStudentAnswer(result.text());
            answer = enforceVietnameseDiacritics(answer, studentQuestion, result.provider());
            if (StudentFacingMessages.isUnavailableMessage(answer)) {
                return answer;
            }
            return answer == null || answer.isBlank()
                    ? StudentFacingMessages.GENERATION_UNAVAILABLE
                    : answer;
        } catch (Exception error) {
            log.error("Worker 1 generation failed after provider chain: {}", summarize(error));
            return StudentFacingMessages.GENERATION_UNAVAILABLE;
        }
    }

    private List<String> worker1Models() {
        if (worker1ModelNames == null || worker1ModelNames.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(worker1ModelNames.split(","))
                .map(String::trim)
                .filter(model -> !model.isEmpty())
                .toList();
    }

    private String generate(String prompt, String studentQuestion, boolean qualityFallback) {
        String wrapped = VietnameseOutputEnforcer.wrapPrompt(prompt);
        if (ollamaOnlyActive) {
            wrapped = VietnameseOutputEnforcer.wrapOllamaCompleteness(wrapped);
        }
        try {
            String finalPrompt = wrapped;
            LlmProviderChain.Result result = studentQuestion == null
                    ? generateInternalResult(finalPrompt, "answer", qualityFallback)
                    : withAnswerStream(() -> withSystemPrompt(() -> generateInternalResult(
                            finalPrompt,
                            qualityFallback ? "answer-quality-fallback" : "answer",
                            qualityFallback
                    )));
            if (ollamaOnlyActive) {
                String raw = result.text() == null ? "" : result.text();
                log.info("Ollama generation size: promptChars={}, answerChars={}",
                        wrapped.length(), raw.length());
            }
            String answer = TextSanitizer.cleanForStudentAnswer(result.text());
            answer = enforceVietnameseDiacritics(answer, studentQuestion, result.provider());
            if (StudentFacingMessages.isUnavailableMessage(answer)) {
                return answer;
            }
            return answer == null || answer.isBlank()
                    ? StudentFacingMessages.GENERATION_UNAVAILABLE
                    : answer;
        } catch (Exception error) {
            log.error("Student-facing generation failed after provider chain: {}", summarize(error));
            return StudentFacingMessages.GENERATION_UNAVAILABLE;
        }
    }

    /**
     * Executes internal utility prompts (for example retrieval-query translation)
     * without forcing a Vietnamese student-facing answer format.
     */
    public String generateUtility(String prompt) {
        try {
            String answer = generateInternalResult(prompt, "utility").text();
            return answer == null ? null : answer.trim();
        } catch (Exception error) {
            log.warn("Utility generation failed: {}", summarize(error));
            return null;
        }
    }

    public List<Map<String, Object>> providerStats() {
        LlmProviderChain chain = providerChain;
        return chain == null ? List.of() : chain.snapshot();
    }

    private String enforceVietnameseDiacritics(String answer, String studentQuestion, String providerId) {
        if (!diacriticsCorrectionEnabled) {
            return answer;
        }
        if (skipDiacriticsForOllama && "ollama".equalsIgnoreCase(providerId)) {
            return answer;
        }
        if (skipDiacriticsForEnglishQuestions
                && studentQuestion != null
                && VietnameseOutputEnforcer.isEnglishPrimary(studentQuestion)) {
            return answer;
        }
        if (answer == null || answer.isBlank() || !VietnameseOutputEnforcer.needsDiacriticsCorrection(answer)) {
            return answer;
        }
        log.info("LLM answer missing Vietnamese diacritics — running correction pass");
        try {
            String correctionPrompt = VietnameseOutputEnforcer.buildCorrectionPrompt(answer);
            String corrected = TextSanitizer.cleanForStudentAnswer(
                    generateInternalResult(correctionPrompt, "diacritics-correction").text());
            if (corrected == null || corrected.isBlank()) {
                return answer;
            }
            if (!VietnameseOutputEnforcer.needsDiacriticsCorrection(corrected)) {
                return corrected;
            }
            if (VietnameseOutputEnforcer.diacriticsScore(corrected) > VietnameseOutputEnforcer.diacriticsScore(answer)) {
                return corrected;
            }
        } catch (Exception correctionError) {
            log.warn("Vietnamese diacritics correction pass failed: {}", summarize(correctionError));
        }
        return answer;
    }

    private LlmProviderChain.Result generateInternalResult(String prompt, String operation) throws Exception {
        return generateInternalResult(prompt, operation, false);
    }

    private LlmProviderChain.Result generateInternalResult(
            String prompt,
            String operation,
            boolean qualityFallback
    ) throws Exception {
        if (generationGate != null) generationGate.checkpoint();
        String safePrompt = fitPrompt(privacySanitizer.sanitize(prompt));
        LlmProviderChain chain = providerChain;
        if (chain == null) {
            throw new IllegalStateException("LLM provider chain is not initialized");
        }
        long startedNanos = System.nanoTime();
        try {
            LlmProviderChain.Result result = qualityFallback
                    ? chain.generateQualityFallback(safePrompt, this::isAcceptableQualityFallback)
                    : chain.generate(safePrompt);
            log.info("LLM generation succeeded: operation={}, provider={}, model={}, elapsedMs={}",
                    operation, result.provider(), result.model(), elapsedMillis(startedNanos));
            return result;
        } catch (Exception error) {
            log.error("All eligible LLM providers failed: operation={}, elapsedMs={}, error={}",
                    operation, elapsedMillis(startedNanos), summarize(error));
            throw error;
        } finally {
            if (operation.startsWith("answer")) {
                RagStageTimer.record("T11_FINAL_GENERATION", startedNanos);
            }
        }
    }

    private long elapsedMillis(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
    }

    private boolean isAcceptableQualityFallback(String rawAnswer) {
        String answer = TextSanitizer.cleanForStudentAnswer(rawAnswer);
        return answer != null
                && !answer.isBlank()
                && !StudentFacingMessages.isUnavailableMessage(answer)
                && !StudentFacingMessages.isInsufficientMaterialAnswer(answer);
    }

    private List<LlmProviderChain.Provider> buildProviders(List<LlmRuntimeSlot> slots) {
        List<LlmProviderChain.Provider> providers = new ArrayList<>();
        boolean hasOllama = slots.stream().anyMatch(slot -> slot.kind() == LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA);
        for (LlmRuntimeSlot slot : slots) {
            if (slot.kind() == LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA) {
                String baseUrl = OllamaEndpointResolver.resolve(slot.baseUrl());
                resolvedOllamaBaseUrl = baseUrl;
                OllamaChatModel ollama = OllamaChatModel.builder()
                        .baseUrl(baseUrl)
                        .modelName(slot.model())
                        .timeout(Duration.ZERO)
                        .temperature(ollamaTemperature)
                        .topK(Math.max(1, ollamaTopK))
                        .numPredict(Math.max(64, ollamaNumPredict))
                        .numCtx(Math.max(1024, ollamaNumCtx))
                        .maxRetries(Math.max(0, ollamaMaxRetries))
                        .build();
                OllamaStreamingChatModel ollamaStreaming = OllamaStreamingChatModel.builder()
                        .baseUrl(baseUrl)
                        .modelName(slot.model())
                        .timeout(Duration.ofMinutes(10))
                        .temperature(ollamaTemperature)
                        .topK(Math.max(1, ollamaTopK))
                        .numPredict(Math.max(64, ollamaNumPredict))
                        .numCtx(Math.max(1024, ollamaNumCtx))
                        .build();
                providers.add(new LlmProviderChain.Provider(
                        slot.providerId(), slot.model(), prompt -> requireStudentReadyOutput(
                                generateMaybeStreaming(ollamaStreaming, () -> blockingGenerate(ollama, prompt), prompt, 0))));
                log.info("Ollama chat client ready: model={}, baseUrl={}, timeout=none, numPredict={}, numCtx={}",
                        slot.model(), baseUrl, ollamaNumPredict, ollamaNumCtx);
                continue;
            }
            int timeoutSeconds = slot.timeoutSeconds();
            if (hasOllama && cloudFailoverTimeoutSeconds > 0) {
                timeoutSeconds = Math.min(timeoutSeconds, cloudFailoverTimeoutSeconds);
            }
            OpenAiChatModel model = OpenAiChatModel.builder()
                    .apiKey(slot.apiKey())
                    .baseUrl(slot.baseUrl())
                    .modelName(slot.model())
                    .timeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                    .temperature(cloudTemperature)
                    .maxTokens(Math.max(128, maxOutputTokens))
                    .maxRetries(slot.maxRetries())
                    .build();
            OpenAiStreamingChatModel streamingModel = OpenAiStreamingChatModel.builder()
                    .apiKey(slot.apiKey())
                    .baseUrl(slot.baseUrl())
                    .modelName(slot.model())
                    .timeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                    .temperature(cloudTemperature)
                    .maxTokens(Math.max(128, maxOutputTokens))
                    .build();
            int providerTimeoutSeconds = Math.max(5, timeoutSeconds);
            providers.add(new LlmProviderChain.Provider(
                    slot.providerId(), slot.model(), prompt -> requireStudentReadyOutput(
                            generateMaybeStreaming(streamingModel, () -> blockingGenerate(model, prompt), prompt,
                                    providerTimeoutSeconds))));
        }
        return providers;
    }

    @FunctionalInterface
    private interface BlockingCall {
        String call() throws Exception;
    }

    @FunctionalInterface
    private interface ResultCall {
        LlmProviderChain.Result call() throws Exception;
    }

    /** Runs one student-facing generation with the grounding system message set. */
    private LlmProviderChain.Result withSystemPrompt(ResultCall call) throws Exception {
        String previous = SYSTEM_PROMPT.get();
        SYSTEM_PROMPT.set(guardrails == null
                ? com.ragapi.harness.scope.HarnessGuardrailsService.defaultSystemPrompt()
                : guardrails.systemPrompt());
        try {
            return call.call();
        } finally {
            if (previous == null) SYSTEM_PROMPT.remove();
            else SYSTEM_PROMPT.set(previous);
        }
    }

    /** System message (when set) + the prompt as the user message; the prompt alone otherwise. */
    static List<dev.langchain4j.data.message.ChatMessage> messagesFor(String prompt) {
        String system = SYSTEM_PROMPT.get();
        if (system == null || system.isBlank()) {
            return List.of(dev.langchain4j.data.message.UserMessage.from(prompt));
        }
        return List.of(
                dev.langchain4j.data.message.SystemMessage.from(system),
                dev.langchain4j.data.message.UserMessage.from(prompt));
    }

    private static String blockingGenerate(dev.langchain4j.model.chat.ChatLanguageModel model, String prompt) {
        if (SYSTEM_PROMPT.get() == null) {
            return model.generate(prompt);
        }
        Response<AiMessage> response = model.generate(messagesFor(prompt));
        AiMessage message = response == null ? null : response.content();
        return message == null ? null : message.text();
    }

    /**
     * Runs a student-facing generation with its tokens previewed on the answer
     * stream of the current chat trace (no-op outside a bound student request).
     */
    private LlmProviderChain.Result withAnswerStream(ResultCall call) throws Exception {
        ChatGenerationGate.Owner owner = answerStreamingEnabled && answerStreams != null && generationGate != null
                ? generationGate.currentOwner()
                : null;
        if (owner == null || owner.studentId() == null || owner.studentId().isBlank()) {
            return call.call();
        }
        ChatGenerationGate.Owner previous = STREAM_TARGET.get();
        STREAM_TARGET.set(owner);
        try {
            return call.call();
        } catch (Exception failed) {
            answerStreams.discard(owner.traceId(), owner.studentId());
            throw failed;
        } finally {
            if (previous == null) STREAM_TARGET.remove();
            else STREAM_TARGET.set(previous);
        }
    }

    /**
     * One provider attempt. With a stream target, tokens go to the student's live
     * draft as they arrive and the full text is returned once the model finishes;
     * otherwise this is the plain blocking call.
     */
    private String generateMaybeStreaming(
            StreamingChatLanguageModel streamingModel,
            BlockingCall blocking,
            String prompt,
            int timeoutSeconds
    ) throws Exception {
        ChatGenerationGate.Owner target = STREAM_TARGET.get();
        if (target == null || streamingModel == null || answerStreams == null) {
            return blocking.call();
        }
        answerStreams.begin(target.traceId(), target.studentId());
        CompletableFuture<String> finished = new CompletableFuture<>();
        StringBuilder streamed = new StringBuilder();
        AtomicBoolean anyToken = new AtomicBoolean();
        streamingModel.generate(messagesFor(prompt), new StreamingResponseHandler<AiMessage>() {
            @Override
            public void onNext(String token) {
                if (token == null || token.isEmpty() || finished.isDone()) return;
                anyToken.set(true);
                synchronized (streamed) {
                    streamed.append(token);
                }
                answerStreams.append(target.traceId(), token);
            }

            @Override
            public void onComplete(Response<AiMessage> response) {
                AiMessage message = response == null ? null : response.content();
                String text = message == null ? null : message.text();
                if (text == null || text.isBlank()) {
                    synchronized (streamed) {
                        text = streamed.toString();
                    }
                }
                finished.complete(text);
            }

            @Override
            public void onError(Throwable error) {
                finished.completeExceptionally(error);
            }
        });
        try {
            return awaitStream(finished, timeoutSeconds);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause() == null ? failed : failed.getCause();
            // A provider that cannot stream (no token ever arrived, and not a quota or
            // key problem) still answers through the blocking call.
            if (!anyToken.get() && LlmProviderChain.isStreamingFallbackCandidate(cause)) {
                log.info("Streaming attempt failed before the first token; retrying without streaming: {}",
                        LlmProviderChain.summarize(cause));
                answerStreams.begin(target.traceId(), target.studentId());
                return blocking.call();
            }
            if (cause instanceof Exception exception) throw exception;
            throw new IllegalStateException(cause);
        } finally {
            finished.cancel(true);
        }
    }

    /** Waits for the stream, honouring the student's stop button and the provider timeout. */
    private String awaitStream(CompletableFuture<String> finished, int timeoutSeconds) throws Exception {
        long deadline = timeoutSeconds > 0
                ? System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.max(timeoutSeconds, 30L) * 3L)
                : Long.MAX_VALUE;
        while (true) {
            if (generationGate != null) generationGate.checkpoint();
            try {
                return finished.get(250, TimeUnit.MILLISECONDS);
            } catch (TimeoutException waiting) {
                if (System.nanoTime() > deadline) {
                    throw new TimeoutException("Streaming generation timed out");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                ChatGenerationGate.Owner target = STREAM_TARGET.get();
                throw new ChatGenerationGate.GenerationCancelledException(target == null ? "" : target.traceId());
            }
        }
    }

    private String fitPrompt(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return prompt;
        }
        String fitted = PromptTokenBudget.fit(prompt, Math.max(256, maxInputTokens));
        if (fitted.length() < prompt.length()) {
            log.info("Fitted tutor prompt to the provider token budget: chars {} -> {}",
                    prompt.length(), fitted.length());
        }
        return fitted;
    }

    private String requireStudentReadyOutput(String raw) {
        String cleaned = TextSanitizer.cleanForStudentAnswer(raw);
        if (cleaned == null || cleaned.isBlank()) {
            throw new IllegalStateException("Invalid provider output: reasoning-only or empty response");
        }
        return cleaned;
    }

    private String summarize(Exception error) {
        return error == null ? "unknown" : LlmProviderChain.summarize(error);
    }
}
