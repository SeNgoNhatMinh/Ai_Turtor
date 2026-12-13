package com.ragapi.service.llm;
import com.ragapi.service.chat.AnswerStreamHub;
import com.ragapi.service.chat.ChatGenerationGate;
import com.ragapi.service.llm.LlmProviderChain.Provider;

import com.ragapi.harness.context.CompiledPrompt;
import com.ragapi.harness.context.ContextOverflowException;
import com.ragapi.harness.context.PromptSource;
import com.ragapi.harness.gateway.CompletionBudgets;
import com.ragapi.harness.gateway.LlmCall;
import com.ragapi.harness.gateway.LlmReply;
import com.ragapi.harness.gateway.LlmRole;
import com.ragapi.harness.util.PromptBudgetExceededException;
import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.harness.util.StudentFacingMessages;
import com.ragapi.util.TextSanitizer;
import com.ragapi.harness.util.VietnameseOutputEnforcer;
import com.ragapi.harness.util.RagStageTimer;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.StreamingResponseHandler;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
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
    private GenerationObserver generationObserver;

    /** Set only around a student-facing answer: where its tokens are previewed. */
    private static final ThreadLocal<ChatGenerationGate.Owner> STREAM_TARGET = new ThreadLocal<>();

    /** The token usage the last blocking provider call on this thread reported. */
    private static final ThreadLocal<TokenUsage> LAST_USAGE = new ThreadLocal<>();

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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setGenerationObserver(GenerationObserver generationObserver) {
        this.generationObserver = generationObserver;
    }

    /** Source of the profile, quota and completion-budget keys (see {@link LlmLimitSettings}). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    /** Records which prompt an answer came from; observability never breaks the answer. */
    private void observe(String operation, LlmProviderChain.Result result) {
        GenerationObserver observer = generationObserver;
        if (observer == null || result == null) {
            return;
        }
        try {
            observer.onAnswerGenerated(operation, result.provider(), result.model(), result.prompt());
        } catch (RuntimeException failed) {
            log.warn("Generation observer failed: {}", failed.getClass().getSimpleName());
        }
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

    /** Characters counted as one token when fitting a prompt; calibrate from the "LLM token usage" log. */
    @Value("${llm.prompt-chars-per-token:3}")
    private double promptCharsPerToken = 3;

    /**
     * The planned turn pipeline. Off: every String entry point behaves as before. On: they also
     * fit the prompt again for each provider attempt, from the original.
     */
    @Value("${tutor.turn-pipeline.enabled:false}")
    private boolean turnPipelineEnabled;

    /** A rate-limited call waits for the provider's "try again in" once, when it is at most this long. */
    @Value("${llm.rate-limit-retry-max-seconds:8}")
    private int rateLimitRetryMaxSeconds = 8;

    @Value("${llm.max-output-tokens:2048}")
    private int maxOutputTokens;

    @Value("${llm.temperature:0.2}")
    private double cloudTemperature;

    /** Preferred models for Worker 1 (main answer), in order, before the rest of the chain. */
    @Value("${ai.worker.worker-1.models:openai/gpt-oss-120b,nvidia/nemotron-3-ultra-550b-a55b:free}")
    private String worker1ModelNames;

    /**
     * Models never used for course content or its grounding check (Worker 1, the recovery retry,
     * quizzes, guided practice and the verifier): routers that pick a different model per call.
     */
    @Value("${llm.grounded-excluded-models:openrouter/free}")
    private String groundedExcludedModelNames = "openrouter/free";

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
    private volatile ProviderProfiles providerProfiles;
    private Environment environment;
    private Clock clock = Clock.systemUTC();
    private QuotaLedger quotaLedger = new QuotaLedger(clock);
    private SourceGeneration.Sleeper sleeper = duration -> Thread.sleep(duration.toMillis());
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
        providerProfiles = ProviderProfiles.build(slots, limitSettings());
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
            long startedNanos = System.nanoTime();
            LlmProviderChain.Result result;
            if (turnPipelineEnabled) {
                String sanitized = privacySanitizer.sanitize(wrapped);
                result = withAnswerStream(() -> renderedLegacy(chain, LlmRole.WRITER, "worker-1-answer", sanitized,
                        chain.attemptOrder(worker1Models(), groundedExcludedModels()), 0, ignored -> true));
            } else {
                String safePrompt = fitPrompt(privacySanitizer.sanitize(wrapped));
                result = withAnswerStream(
                        () -> chain.generatePreferringModels(safePrompt, worker1Models(), groundedExcludedModels()));
            }
            log.info("LLM generation succeeded: operation=worker-1-answer, provider={}, model={}, elapsedMs={}",
                    result.provider(), result.model(), elapsedMillis(startedNanos));
            observe("worker-1-answer", result);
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

    java.util.Set<String> groundedExcludedModels() {
        if (groundedExcludedModelNames == null || groundedExcludedModelNames.isBlank()) {
            return java.util.Set.of();
        }
        return java.util.Arrays.stream(groundedExcludedModelNames.split(","))
                .map(model -> model.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(model -> !model.isEmpty())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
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
                    : withAnswerStream(() -> generateInternalResult(
                            finalPrompt,
                            qualityFallback ? "answer-quality-fallback" : "answer",
                            qualityFallback
                    ));
            observe(qualityFallback ? "answer-quality-fallback" : "answer", result);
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

    /**
     * A utility call that writes or checks course content (quiz, guided practice, grounding check):
     * only fixed models, never the excluded routers. Returns null when no provider answered.
     */
    public String generateGroundedUtility(String prompt) {
        try {
            String answer = generateInternalResult(prompt, "grounded-utility", false, groundedExcludedModels()).text();
            return answer == null ? null : answer.trim();
        } catch (ChatGenerationGate.GenerationCancelledException cancelled) {
            throw cancelled;
        } catch (Exception error) {
            log.warn("Grounded utility generation failed: {}", summarize(error));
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
        // The quality fallback is the recovery retry of a course answer: fixed models only.
        return generateInternalResult(prompt, operation, qualityFallback,
                qualityFallback ? groundedExcludedModels() : java.util.Set.of());
    }

    private LlmProviderChain.Result generateInternalResult(
            String prompt,
            String operation,
            boolean qualityFallback,
            java.util.Set<String> excludedModels
    ) throws Exception {
        if (generationGate != null) generationGate.checkpoint();
        String sanitized = privacySanitizer.sanitize(prompt);
        String safePrompt = turnPipelineEnabled ? sanitized : fitPrompt(sanitized);
        LlmProviderChain chain = providerChain;
        if (chain == null) {
            throw new IllegalStateException("LLM provider chain is not initialized");
        }
        long startedNanos = System.nanoTime();
        try {
            LlmProviderChain.Result result;
            if (turnPipelineEnabled) {
                // Fitted again from the original for each provider attempt.
                result = renderedLegacy(chain, operation.startsWith("answer") ? LlmRole.WRITER : LlmRole.UTILITY,
                        operation, sanitized, chain.attemptOrder(List.of(), excludedModels),
                        qualityFallback ? 1 : 0,
                        qualityFallback ? this::isAcceptableQualityFallback : ignored -> true);
            } else {
                result = qualityFallback
                        ? chain.generateQualityFallback(safePrompt, this::isAcceptableQualityFallback, excludedModels)
                        : excludedModels.isEmpty() ? chain.generate(safePrompt) : chain.generateExcluding(safePrompt, excludedModels);
            }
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
                                generateMaybeStreaming(ollamaStreaming,
                                        () -> generateWithUsage(ollama, slot.providerId(), slot.model(), prompt),
                                        prompt, 0)),
                        // Ollama's output is bounded by num-predict; a sized call is never streamed.
                        (prompt, maxTokens) -> requireStudentReadyOutput(
                                generateWithUsage(ollama, slot.providerId(), slot.model(), prompt))));
                log.info("Ollama chat client ready: model={}, baseUrl={}, timeout=none, numPredict={}, numCtx={}",
                        slot.model(), baseUrl, ollamaNumPredict, ollamaNumCtx);
                continue;
            }
            int timeoutSeconds = slot.timeoutSeconds();
            if (hasOllama && cloudFailoverTimeoutSeconds > 0) {
                timeoutSeconds = Math.min(timeoutSeconds, cloudFailoverTimeoutSeconds);
            }
            boolean nvidiaNim = "nvidia".equalsIgnoreCase(slot.family());
            // NVIDIA NIM slots need thinking turned off (see NimChatModel); they answer without streaming.
            ChatLanguageModel model = cloudModel(slot, nvidiaNim, timeoutSeconds, maxOutputTokens);
            OpenAiStreamingChatModel streamingModel = nvidiaNim ? null : OpenAiStreamingChatModel.builder()
                    .apiKey(slot.apiKey())
                    .baseUrl(slot.baseUrl())
                    .modelName(slot.model())
                    .timeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                    .temperature(cloudTemperature)
                    .maxTokens(Math.max(128, maxOutputTokens))
                    .build();
            int providerTimeoutSeconds = Math.max(5, timeoutSeconds);
            // One model per completion size, built when first asked for (LangChain4j fixes max tokens at build).
            Map<Integer, ChatLanguageModel> sizedModels = new ConcurrentHashMap<>();
            sizedModels.put(Math.max(128, maxOutputTokens), model);
            providers.add(new LlmProviderChain.Provider(
                    slot.providerId(), slot.model(), prompt -> requireStudentReadyOutput(
                            generateMaybeStreaming(streamingModel,
                                    () -> generateWithUsage(model, slot.providerId(), slot.model(), prompt),
                                    prompt, providerTimeoutSeconds)),
                    (prompt, maxTokens) -> requireStudentReadyOutput(generateWithUsage(
                            sizedModels.computeIfAbsent(Math.max(128, maxTokens),
                                    tokens -> cloudModel(slot, nvidiaNim, providerTimeoutSeconds, tokens)),
                            slot.providerId(), slot.model(), prompt))));
        }
        return providers;
    }

    private ChatLanguageModel cloudModel(LlmRuntimeSlot slot, boolean nvidiaNim, int timeoutSeconds, int maxTokens) {
        return nvidiaNim
                ? new NimChatModel(slot.baseUrl(), slot.apiKey(), slot.model(),
                        Duration.ofSeconds(Math.max(5, timeoutSeconds)), cloudTemperature, Math.max(128, maxTokens))
                : OpenAiChatModel.builder()
                .apiKey(slot.apiKey())
                .baseUrl(slot.baseUrl())
                .modelName(slot.model())
                .timeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                .temperature(cloudTemperature)
                .maxTokens(Math.max(128, maxTokens))
                .maxRetries(slot.maxRetries())
                .build();
    }

    /**
     * Same request as ChatLanguageModel.generate(String) (one user message), but keeps the provider's
     * token usage: the log line calibrates llm.prompt-chars-per-token and feeds scripts/eval.
     */
    static String generateWithUsage(ChatLanguageModel model, String providerId, String modelName, String prompt) {
        Response<AiMessage> response = model.generate(UserMessage.from(prompt));
        TokenUsage usage = response.tokenUsage();
        LAST_USAGE.set(usage);
        log.info("LLM token usage: provider={}, model={}, inputTokens={}, outputTokens={}, promptChars={}",
                providerId, modelName,
                usage == null ? null : usage.inputTokenCount(),
                usage == null ? null : usage.outputTokenCount(),
                prompt == null ? 0 : prompt.length());
        return response.content() == null ? null : response.content().text();
    }

    @FunctionalInterface
    private interface BlockingCall {
        String call() throws Exception;
    }

    @FunctionalInterface
    private interface ResultCall {
        LlmProviderChain.Result call() throws Exception;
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
        streamingModel.generate(prompt, new StreamingResponseHandler<AiMessage>() {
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

    /** Units a lesson review is assumed to check when a writer reserves room for it. */
    static final int REVIEW_UNITS_ESTIMATE = 30;

    /**
     * A turn-pipeline call. Each provider attempt renders {@code call.source()} for that
     * provider's own budget; nothing is streamed. A writer also needs quota for its mandatory
     * review before it runs.
     *
     * @return the reply; its text is null when every provider failed
     * @throws ContextOverflowException  the protected context fits no provider: nothing was sent
     * @throws QuotaUnavailableException no group can take the call (and, for a writer, its
     *                                   review) before the deadline: nothing was sent
     */
    public LlmReply call(LlmCall call) {
        if (call == null) {
            throw new IllegalArgumentException("A model call is required");
        }
        if (generationGate != null) generationGate.checkpoint();
        LlmProviderChain chain = providerChain;
        if (chain == null) {
            throw new IllegalStateException("LLM provider chain is not initialized");
        }
        long startedNanos = System.nanoTime();
        LlmRole role = call.role();
        String turnId = call.turnId() != null && !call.turnId().isBlank() ? call.turnId() : currentTraceId();
        SourceGeneration.Progress progress = new SourceGeneration.Progress();
        SourceGeneration.Outcome result = null;
        String outcome = "failed";
        try {
            SourceGeneration.ReviewNeed review = role == LlmRole.WRITER
                    ? new SourceGeneration.ReviewNeed(reviewerProfiles(chain),
                            CompletionBudgets.reviewer(REVIEW_UNITS_ESTIMATE))
                    : null;
            result = sourceGeneration(chain).run(new SourceGeneration.Request(
                    role,
                    call.operation(),
                    turnId,
                    orderFor(chain, role),
                    0,
                    call.source(),
                    finisherFor(role),
                    call.completionTokens() > 0 ? call.completionTokens() : CompletionBudgets.LEGACY_MAX_OUTPUT_TOKENS,
                    ignored -> true,
                    call.deadline() != null ? call.deadline() : chainDeadline(chain),
                    call.deadline() == null,
                    review), progress);
            String text = result.text();
            if (role == LlmRole.WRITER) {
                observe(call.operation(), new LlmProviderChain.Result(
                        text, result.provider().name(), result.provider().model(), result.sentText()));
                text = TextSanitizer.cleanForStudentAnswer(text);
                text = enforceVietnameseDiacritics(text, call.studentQuestion(), result.provider().name());
            } else if (text != null) {
                text = text.trim();
            }
            outcome = "ok";
            TokenUsage usage = result.usage();
            return new LlmReply(text, result.provider().name(), result.provider().model(),
                    result.profile().quotaGroup(), result.compiled(), progress.attempts,
                    usage == null ? null : usage.inputTokenCount(),
                    usage == null ? null : usage.outputTokenCount(),
                    elapsedMillis(startedNanos));
        } catch (ChatGenerationGate.GenerationCancelledException cancelled) {
            outcome = "cancelled";
            throw cancelled;
        } catch (ContextOverflowException overflow) {
            outcome = "overflow";
            throw overflow;
        } catch (PromptBudgetExceededException tooLarge) {
            outcome = "overflow";
            throw new ContextOverflowException(call.source().purpose(), progress.lastSentTokens,
                    progress.lastBudgetTokens, List.of("whole"));
        } catch (QuotaUnavailableException quota) {
            outcome = "quota-unavailable";
            throw quota;
        } catch (Exception error) {
            log.error("Model call failed after provider chain: operation={}, error={}",
                    call.operation(), summarize(error));
            return new LlmReply(null, null, null, null, progress.lastCompiled, progress.attempts, null, null,
                    elapsedMillis(startedNanos));
        } finally {
            LlmCallTelemetry.log(trace(role, call.operation(), turnId, call.stateVersion(), outcome, result,
                    progress, startedNanos));
        }
    }

    /** A String entry point with the pipeline on: the original prompt fitted again for each attempt. */
    private LlmProviderChain.Result renderedLegacy(
            LlmProviderChain chain,
            LlmRole role,
            String operation,
            String sanitizedPrompt,
            List<LlmProviderChain.Provider> order,
            int providersToSkip,
            Predicate<String> acceptable
    ) throws Exception {
        long startedNanos = System.nanoTime();
        String turnId = currentTraceId();
        SourceGeneration.Progress progress = new SourceGeneration.Progress();
        SourceGeneration.Outcome result = null;
        String outcome = "failed";
        try {
            result = sourceGeneration(chain).run(new SourceGeneration.Request(
                    role, operation, turnId, order, providersToSkip,
                    PromptSource.legacy(operation, sanitizedPrompt), null, 0, acceptable,
                    chainDeadline(chain), true, null), progress);
            outcome = "ok";
            return new LlmProviderChain.Result(result.text(), result.provider().name(), result.provider().model(),
                    result.sentText());
        } catch (ChatGenerationGate.GenerationCancelledException cancelled) {
            outcome = "cancelled";
            throw cancelled;
        } catch (ContextOverflowException | PromptBudgetExceededException tooLarge) {
            outcome = "overflow";
            throw tooLarge;
        } catch (QuotaUnavailableException quota) {
            outcome = "quota-unavailable";
            throw quota;
        } finally {
            LlmCallTelemetry.log(trace(role, operation, turnId, 0L, outcome, result, progress, startedNanos));
        }
    }

    private SourceGeneration sourceGeneration(LlmProviderChain chain) {
        return new SourceGeneration(chain, this::profileFor, quotaLedger, limitSettings(),
                Math.max(1, maxProviderAttempts), Duration.ofSeconds(Math.max(0, rateLimitRetryMaxSeconds)),
                clock, sleeper, LAST_USAGE::get, LAST_USAGE::remove);
    }

    /** The order a role's calls try providers in: the same as its String entry point. */
    private List<LlmProviderChain.Provider> orderFor(LlmProviderChain chain, LlmRole role) {
        return switch (role) {
            case WRITER -> chain.attemptOrder(worker1Models(), groundedExcludedModels());
            case REVIEWER, QUIZ -> chain.attemptOrder(List.of(), groundedExcludedModels());
            case PLANNER, UTILITY -> chain.attemptOrder(List.of(), Set.of());
        };
    }

    private List<ProviderProfile> reviewerProfiles(LlmProviderChain chain) {
        try {
            return chain.attemptOrder(List.of(), groundedExcludedModels()).stream().map(this::profileFor).toList();
        } catch (IllegalStateException noFixedModel) {
            return List.of();
        }
    }

    /** A writer's prompt gets the output-language rules when it lacks them; every prompt is privacy-masked. */
    private SourceGeneration.Finisher finisherFor(LlmRole role) {
        if (role == LlmRole.WRITER) {
            boolean ollamaOnly = ollamaOnlyActive;
            return (rendered, provider) -> {
                String wrapped = VietnameseOutputEnforcer.wrapPrompt(rendered);
                if (ollamaOnly) {
                    wrapped = VietnameseOutputEnforcer.wrapOllamaCompleteness(wrapped);
                }
                return privacySanitizer.sanitize(wrapped);
            };
        }
        return (rendered, provider) -> privacySanitizer.sanitize(rendered);
    }

    ProviderProfile profileFor(LlmProviderChain.Provider provider) {
        ProviderProfiles profiles = providerProfiles;
        return profiles != null
                ? profiles.of(provider.name(), provider.model())
                : ProviderProfiles.derive(provider.name(), null, provider.model(), limitSettings());
    }

    LlmLimitSettings limitSettings() {
        Environment env = environment;
        return new LlmLimitSettings(maxInputTokens, promptCharsPerToken, maxOutputTokens, ollamaNumCtx,
                ollamaNumPredict, env == null ? key -> null : env::getProperty);
    }

    private Instant chainDeadline(LlmProviderChain chain) {
        Duration deadline = chain.generationDeadline();
        return deadline == null || deadline.isZero() ? null : clock.instant().plus(deadline);
    }

    private static String currentTraceId() {
        return MDC.get("aiTraceId");
    }

    private LlmCallTrace trace(LlmRole role, String operation, String turnId, long stateVersion, String outcome,
                               SourceGeneration.Outcome result, SourceGeneration.Progress progress,
                               long startedNanos) {
        CompiledPrompt compiled = result != null ? result.compiled() : progress.lastCompiled;
        ProviderProfile profile = result != null ? result.profile() : progress.lastProfile;
        TokenUsage usage = result == null ? null : result.usage();
        Integer sent = result != null ? Integer.valueOf(result.sentTokens())
                : progress.lastSentTokens > 0 ? Integer.valueOf(progress.lastSentTokens) : null;
        Integer budget = result != null ? Integer.valueOf(result.budgetTokens())
                : progress.lastBudgetTokens > 0 ? Integer.valueOf(progress.lastBudgetTokens) : null;
        int completion = result != null ? result.completionTokens() : progress.lastCompletionTokens;
        return new LlmCallTrace(
                turnId,
                role == null ? null : role.name(),
                operation,
                outcome,
                result == null ? null : result.provider().name(),
                result == null ? null : result.provider().model(),
                profile == null ? null : profile.quotaGroup(),
                sent,
                profile == null ? null : profile.counter().method(),
                budget,
                completion,
                usage == null ? null : usage.inputTokenCount(),
                usage == null ? null : usage.outputTokenCount(),
                progress.attempts,
                progress.renderings,
                elapsedMillis(startedNanos),
                stateVersion,
                compiled == null ? List.of() : compiled.evidenceIds(),
                compiled == null ? null : compiled.evidenceHash(),
                compiled == null ? List.of() : compiled.droppedUnitIds(),
                progress.log);
    }

    private String fitPrompt(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return prompt;
        }
        String fitted = PromptTokenBudget.fit(prompt, Math.max(256, maxInputTokens), promptCharsPerToken);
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
